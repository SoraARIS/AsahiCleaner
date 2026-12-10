package com.soraaris.asahicleaner.trash;

import com.soraaris.asahicleaner.config.AsahiCleanerConfig;
import com.soraaris.asahicleaner.util.MessageTemplates;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.IntSupplier;

/**
 * Multi-page shared temporary storage for swept dropped items.
 * Backed by per-world {@link TrashBinSavedData} while a server is running, so contents survive restarts.
 * Merges stackable items automatically and uses bounded FIFO slot overwrite if maxPages is reached.
 */
public final class TrashBinManager {

    public static final int SLOTS_PER_PAGE = 45; // 5 rows x 9 columns (row 6 is navigation)

    public record TrashStats(int occupiedSlots, int totalItemPieces, int activePages, int maxPages) {
    }

    public record TrashEmptyResult(int clearedStacks, int clearedItemPieces) {
    }

    private final Logger logger;
    private TrashBinSavedData data = new TrashBinSavedData(); // detached in-memory fallback
    private MinecraftServer server;

    public TrashBinManager(Logger logger) {
        this.logger = logger;
    }

    /**
     * Binds the trash bin to the persistent data of the starting server's overworld.
     */
    public void attach(MinecraftServer server) {
        this.server = server;
        this.data = server.overworld().getDataStorage().computeIfAbsent(
                TrashBinSavedData.factory(),
                TrashBinSavedData.DATA_NAME
        );
        this.data.ensureAtLeastOnePage();
        enforcePageLimit();
        TrashStats stats = getStats();
        logger.info("[Asahi Cleaner] Trash bin loaded: {} stacks ({} items) across {} page(s).",
                stats.occupiedSlots(), stats.totalItemPieces(), stats.activePages());
    }

    /**
     * Unbinds from the stopped server (data has already been saved by the world save).
     */
    public void detach() {
        this.server = null;
        this.data = new TrashBinSavedData();
    }

    private List<SimpleContainer> pages() {
        data.ensureAtLeastOnePage();
        return data.pages();
    }

    public int getMaxPages() {
        return Math.max(1, AsahiCleanerConfig.TRASH_MAX_PAGES.get());
    }

    public int getActivePageCount() {
        return Math.min(pages().size(), getMaxPages());
    }

    public int getEmptyTickCounter() {
        return data.getEmptyTickCounter();
    }

    public void setEmptyTickCounter(int value) {
        data.setEmptyTickCounter(value);
    }

    public int incrementEmptyTickCounter() {
        int next = data.getEmptyTickCounter() + 1;
        data.setEmptyTickCounter(next);
        return next;
    }

    /**
     * Whether {@code container} is still one of the live pages (used to auto-close stale menus).
     */
    public boolean isLivePage(Container container) {
        List<SimpleContainer> pages = pages();
        int active = Math.min(pages.size(), getMaxPages());
        for (int i = 0; i < active; i++) {
            if (pages.get(i) == container) {
                return true;
            }
        }
        return false;
    }

    public boolean isEmpty() {
        for (SimpleContainer page : pages()) {
            if (!page.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    public SimpleContainer getOrCreatePage(int pageIndex) {
        List<SimpleContainer> pages = pages();
        int clampedIndex = Math.max(0, Math.min(pageIndex, getMaxPages() - 1));
        while (pages.size() <= clampedIndex) {
            pages.add(new SimpleContainer(SLOTS_PER_PAGE));
        }
        return pages.get(clampedIndex);
    }

    /**
     * If maxPages was lowered in the config, moves items from pages beyond the limit back into the visible pages
     * (instead of leaving them hidden and unreachable) and moves viewers of removed pages back to a valid page.
     */
    private void enforcePageLimit() {
        List<SimpleContainer> pages = pages();
        int max = getMaxPages();
        if (pages.size() <= max) {
            return;
        }

        List<SimpleContainer> overflow = new ArrayList<>(pages.subList(max, pages.size()));
        pages.subList(max, pages.size()).clear();

        for (SimpleContainer page : overflow) {
            for (int slot = 0; slot < SLOTS_PER_PAGE; slot++) {
                ItemStack stack = page.removeItemNoUpdate(slot);
                if (!stack.isEmpty()) {
                    depositInternal(stack);
                }
            }
        }

        if (server != null) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player.containerMenu instanceof TrashBinMenu menu && menu.getPageIndex() >= max) {
                    openTrashMenu(player, max - 1, menu.getRemainingEmptyTicksSupplier());
                }
            }
        }
        logger.info("[Asahi Cleaner] Trash bin maxPages lowered to {}; overflow pages were merged.", max);
    }

    /**
     * Deposits a copy of {@code incoming} into the temporary trash bin.
     *
     * @return number of item pieces deposited
     */
    public int deposit(ItemStack incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return 0;
        }
        enforcePageLimit();
        ItemStack copy = incoming.copy();
        int total = copy.getCount();
        depositInternal(copy);
        return total;
    }

    private void depositInternal(ItemStack remaining) {
        List<SimpleContainer> pages = pages();
        int maxPages = getMaxPages();
        int activePages = Math.min(pages.size(), maxPages);

        // Pass 1: Merge into existing partial stacks with matching item & components
        for (int p = 0; p < activePages && !remaining.isEmpty(); p++) {
            SimpleContainer page = pages.get(p);
            for (int slot = 0; slot < SLOTS_PER_PAGE && !remaining.isEmpty(); slot++) {
                ItemStack existing = page.getItem(slot);
                if (!existing.isEmpty() && ItemStack.isSameItemSameComponents(existing, remaining)) {
                    int maxStack = Math.min(page.getMaxStackSize(), existing.getMaxStackSize());
                    int space = maxStack - existing.getCount();
                    if (space > 0) {
                        int move = Math.min(space, remaining.getCount());
                        existing.grow(move);
                        remaining.shrink(move);
                        page.setChanged();
                    }
                }
            }
        }

        // Pass 2: Fill empty slots in existing pages
        for (int p = 0; p < activePages && !remaining.isEmpty(); p++) {
            fillEmptySlots(pages.get(p), remaining);
        }

        // Pass 3: Allocate new pages up to maxPages if needed
        while (!remaining.isEmpty() && pages.size() < maxPages) {
            SimpleContainer newPage = new SimpleContainer(SLOTS_PER_PAGE);
            pages.add(newPage);
            fillEmptySlots(newPage, remaining);
        }

        // Pass 4: Bounded FIFO overwrite if all maxPages are completely full
        int totalCapacitySlots = maxPages * SLOTS_PER_PAGE;
        int overwrittenPieces = 0;
        while (!remaining.isEmpty()) {
            int globalSlot = Math.floorMod(data.getFifoCursor(), totalCapacitySlots);
            data.setFifoCursor((globalSlot + 1) % totalCapacitySlots);

            SimpleContainer page = getOrCreatePage(globalSlot / SLOTS_PER_PAGE);
            int slotIdx = globalSlot % SLOTS_PER_PAGE;
            overwrittenPieces += page.getItem(slotIdx).getCount();

            int maxStack = Math.min(page.getMaxStackSize(), remaining.getMaxStackSize());
            page.setItem(slotIdx, remaining.split(Math.min(maxStack, remaining.getCount())));
        }
        if (overwrittenPieces > 0) {
            logger.debug("[Asahi Cleaner] Trash bin full, overwrote {} oldest item pieces (FIFO).", overwrittenPieces);
        }
    }

    private static void fillEmptySlots(SimpleContainer page, ItemStack remaining) {
        for (int slot = 0; slot < SLOTS_PER_PAGE && !remaining.isEmpty(); slot++) {
            if (page.getItem(slot).isEmpty()) {
                int maxStack = Math.min(page.getMaxStackSize(), remaining.getMaxStackSize());
                page.setItem(slot, remaining.split(Math.min(maxStack, remaining.getCount())));
            }
        }
    }

    /**
     * Computes live occupancy stats across all active trash bin pages.
     */
    public TrashStats getStats() {
        List<SimpleContainer> pages = pages();
        int maxPages = getMaxPages();
        int activePages = Math.min(pages.size(), maxPages);
        int occupiedSlots = 0;
        int totalPieces = 0;

        for (int p = 0; p < activePages; p++) {
            SimpleContainer page = pages.get(p);
            for (int slot = 0; slot < SLOTS_PER_PAGE; slot++) {
                ItemStack stack = page.getItem(slot);
                if (!stack.isEmpty()) {
                    occupiedSlots++;
                    totalPieces += stack.getCount();
                }
            }
        }
        return new TrashStats(occupiedSlots, totalPieces, activePages, maxPages);
    }

    /**
     * Permanently empties all pages in the trash bin and safely updates any players currently viewing it.
     */
    public TrashEmptyResult emptyAll(IntSupplier remainingEmptyTicksSupplier) {
        List<SimpleContainer> pages = pages();
        int clearedStacks = 0;
        int clearedPieces = 0;

        for (SimpleContainer page : pages) {
            for (int slot = 0; slot < SLOTS_PER_PAGE; slot++) {
                ItemStack stack = page.getItem(slot);
                if (!stack.isEmpty()) {
                    clearedStacks++;
                    clearedPieces += stack.getCount();
                }
            }
            page.clearContent();
        }

        if (pages.size() > 1) {
            pages.subList(1, pages.size()).clear();
        }
        data.setFifoCursor(0);

        if (server != null) {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player.containerMenu instanceof TrashBinMenu openMenu) {
                    if (openMenu.getPageIndex() > 0) {
                        openTrashMenu(player, 0, remainingEmptyTicksSupplier);
                    } else {
                        openMenu.refreshNavigation();
                        openMenu.broadcastChanges();
                    }
                }
            }
        }

        return new TrashEmptyResult(clearedStacks, clearedPieces);
    }

    /**
     * Opens the server-side 6x9 chest GUI for the given page index on {@code player}.
     * Works for both Singleplayer and unmodded Dedicated Server clients.
     */
    public void openTrashMenu(ServerPlayer player, int requestedPageIndex, IntSupplier remainingEmptyTicksSupplier) {
        enforcePageLimit();
        int activePages = getActivePageCount();
        int safePage = Math.max(0, Math.min(requestedPageIndex, activePages - 1));
        SimpleContainer pageContainer = getOrCreatePage(safePage);

        String rawTitle = AsahiCleanerConfig.TRASH_GUI_TITLE.get();
        String formattedTitle = MessageTemplates.translateColorCodes(
                MessageTemplates.applyPlaceholders(rawTitle, Map.of(
                        "page", Integer.toString(safePage + 1),
                        "max_pages", Integer.toString(activePages)
                ))
        );

        player.openMenu(new SimpleMenuProvider(
                (containerId, playerInventory, p) -> new TrashBinMenu(
                        containerId,
                        playerInventory,
                        this,
                        pageContainer,
                        safePage,
                        remainingEmptyTicksSupplier
                ),
                Component.literal(formattedTitle)
        ));
    }
}
