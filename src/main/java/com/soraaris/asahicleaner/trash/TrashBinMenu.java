package com.soraaris.asahicleaner.trash;

import com.soraaris.asahicleaner.config.AsahiCleanerConfig;
import com.soraaris.asahicleaner.scheduler.CleanupScheduleMath;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;
import java.util.function.IntSupplier;

/**
 * Vanilla-compatible 6-row chest menu (MenuType.GENERIC_9x6):
 * - Slots 0..44 : Shared page container (45 item slots)
 * - Slots 45..53: Read-only navigation & live status bar
 * - Slots 54..89: Player inventory & hotbar
 */
public final class TrashBinMenu extends AbstractContainerMenu {

    private static final int ITEM_SLOTS = TrashBinManager.SLOTS_PER_PAGE; // 45
    private static final int NAV_START = 45;
    private static final int NAV_END = 54;
    private static final int SLOT_PREV_PAGE = 45;
    private static final int SLOT_INFO_REFRESH = 49;
    private static final int SLOT_NEXT_PAGE = 53;
    private static final int PLAYER_INV_START = 54;
    private static final int PLAYER_INV_END = 90;

    private final TrashBinManager manager;
    private final SimpleContainer pageContainer;
    private final int pageIndex;
    private final IntSupplier remainingEmptyTicksSupplier;
    private final SimpleContainer navContainer = new SimpleContainer(9);

    public TrashBinMenu(
            int containerId,
            Inventory playerInventory,
            TrashBinManager manager,
            SimpleContainer pageContainer,
            int pageIndex,
            IntSupplier remainingEmptyTicksSupplier
    ) {
        super(MenuType.GENERIC_9x6, containerId);
        this.manager = manager;
        this.pageContainer = pageContainer;
        this.pageIndex = pageIndex;
        this.remainingEmptyTicksSupplier = remainingEmptyTicksSupplier;

        pageContainer.startOpen(playerInventory.player);

        // Rows 0..4 (Slots 0..44): Shared Trash Page Slots
        for (int row = 0; row < 5; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new TrashItemSlot(pageContainer, col + row * 9, 8 + col * 18, 18 + row * 18));
            }
        }

        // Row 5 (Slots 45..53): Navigation Bar Slots
        for (int col = 0; col < 9; col++) {
            this.addSlot(new NavSlot(navContainer, col, 8 + col * 18, 18 + 5 * 18));
        }

        // Player Inventory (Slots 54..80)
        int yOffset = (6 - 4) * 18;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                this.addSlot(new Slot(playerInventory, col + row * 9 + 9, 8 + col * 18, 103 + row * 18 + yOffset));
            }
        }

        // Player Hotbar (Slots 81..89)
        for (int col = 0; col < 9; col++) {
            this.addSlot(new Slot(playerInventory, col, 8 + col * 18, 161 + yOffset));
        }

        refreshNavigation();
    }

    public int getPageIndex() {
        return pageIndex;
    }

    public IntSupplier getRemainingEmptyTicksSupplier() {
        return remainingEmptyTicksSupplier;
    }

    public void refreshNavigation() {
        ItemStack filler = createIcon(
                Items.GRAY_STAINED_GLASS_PANE,
                Component.literal(" "),
                List.of()
        );
        for (int i = 0; i < 9; i++) {
            navContainer.setItem(i, filler.copy());
        }

        int activePages = manager.getActivePageCount();
        TrashBinManager.TrashStats stats = manager.getStats();
        String remainingTime = CleanupScheduleMath.formatDurationTicks(remainingEmptyTicksSupplier.getAsInt());

        // Previous Page Button (local index 0 -> menu slot 45)
        if (pageIndex > 0) {
            navContainer.setItem(0, createIcon(
                    Items.ARROW,
                    Component.literal("« 上一页 (第 " + pageIndex + " 页)")
                            .withStyle(s -> s.withColor(ChatFormatting.YELLOW).withItalic(false)),
                    List.of(
                            Component.literal("点击翻到上一页")
                                    .withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(false))
                    )
            ));
        }

        // Status & Refresh Button (local index 4 -> menu slot 49)
        navContainer.setItem(4, createIcon(
                Items.CAULDRON,
                Component.literal("垃圾桶状态 (点击刷新)")
                        .withStyle(s -> s.withColor(ChatFormatting.GOLD).withBold(true).withItalic(false)),
                List.of(
                        Component.literal("当前页码: 第 " + (pageIndex + 1) + " / " + activePages + " 页 (最大 " + stats.maxPages() + " 页)")
                                .withStyle(s -> s.withColor(ChatFormatting.AQUA).withItalic(false)),
                        Component.literal("暂存物品: " + stats.occupiedSlots() + " 格 (共 " + stats.totalItemPieces() + " 件)")
                                .withStyle(s -> s.withColor(ChatFormatting.GREEN).withItalic(false)),
                        Component.literal("下次倾倒清空: " + remainingTime)
                                .withStyle(s -> s.withColor(ChatFormatting.YELLOW).withItalic(false))
                )
        ));

        // Next Page Button (local index 8 -> menu slot 53)
        if (pageIndex + 1 < activePages) {
            navContainer.setItem(8, createIcon(
                    Items.ARROW,
                    Component.literal("下一页 (第 " + (pageIndex + 2) + " 页) »")
                            .withStyle(s -> s.withColor(ChatFormatting.YELLOW).withItalic(false)),
                    List.of(
                            Component.literal("点击翻到下一页")
                                    .withStyle(s -> s.withColor(ChatFormatting.GRAY).withItalic(false))
                    )
            ));
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (slotId >= NAV_START && slotId < NAV_END) {
            if (player instanceof ServerPlayer serverPlayer) {
                if (slotId == SLOT_PREV_PAGE && pageIndex > 0) {
                    manager.openTrashMenu(serverPlayer, pageIndex - 1, remainingEmptyTicksSupplier);
                    return;
                }
                if (slotId == SLOT_INFO_REFRESH) {
                    refreshNavigation();
                    broadcastChanges();
                    return;
                }
                if (slotId == SLOT_NEXT_PAGE && pageIndex + 1 < manager.getActivePageCount()) {
                    manager.openTrashMenu(serverPlayer, pageIndex + 1, remainingEmptyTicksSupplier);
                    return;
                }
            }
            broadcastChanges();
            return;
        }
        super.clicked(slotId, button, clickType, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index >= NAV_START && index < NAV_END) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (slot == null || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }

        ItemStack stackInSlot = slot.getItem();
        ItemStack originalCopy = stackInSlot.copy();

        if (index < ITEM_SLOTS) {
            // Shift-click from trash bin -> player inventory
            if (!this.moveItemStackTo(stackInSlot, PLAYER_INV_START, PLAYER_INV_END, true)) {
                return ItemStack.EMPTY;
            }
        } else if (index >= PLAYER_INV_START && index < PLAYER_INV_END) {
            // Shift-click from player inventory -> trash bin (if allowed)
            if (!AsahiCleanerConfig.TRASH_ALLOW_PLAYER_DEPOSIT.get()) {
                return ItemStack.EMPTY;
            }
            if (!this.moveItemStackTo(stackInSlot, 0, ITEM_SLOTS, false)) {
                return ItemStack.EMPTY;
            }
        } else {
            return ItemStack.EMPTY;
        }

        if (stackInSlot.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return originalCopy;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.index < NAV_START || slot.index >= NAV_END;
    }

    /**
     * Auto-closes the menu if the page it shows is no longer part of the trash bin
     * (e.g. after the server detached or the page was trimmed), so items can never be put into an orphan container.
     */
    @Override
    public boolean stillValid(Player player) {
        return player.isAlive() && manager.isLivePage(pageContainer);
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        pageContainer.stopOpen(player);
    }

    private static ItemStack createIcon(Item item, Component customName, List<Component> loreLines) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.CUSTOM_NAME, customName);
        if (loreLines != null && !loreLines.isEmpty()) {
            stack.set(DataComponents.LORE, new ItemLore(loreLines));
        }
        return stack;
    }

    private static final class TrashItemSlot extends Slot {
        TrashItemSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return AsahiCleanerConfig.TRASH_ALLOW_PLAYER_DEPOSIT.get();
        }
    }

    private static final class NavSlot extends Slot {
        NavSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }
    }
}
