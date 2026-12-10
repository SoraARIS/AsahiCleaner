package com.soraaris.asahicleaner.trash;

import com.mojang.logging.LogUtils;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

/**
 * Per-world persistent storage of the temporary trash bin (pages, FIFO cursor and empty countdown).
 * Saved to {@code <world>/data/asahicleaner_trash_bin.dat} so items survive server restarts / singleplayer reloads.
 */
public final class TrashBinSavedData extends SavedData {

    public static final String DATA_NAME = "asahicleaner_trash_bin";

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String TAG_PAGES = "Pages";
    private static final String TAG_ITEMS = "Items";
    private static final String TAG_SLOT = "Slot";
    private static final String TAG_FIFO = "FifoCursor";
    private static final String TAG_EMPTY_TICKS = "EmptyTickCounter";

    private final List<SimpleContainer> pages = new ArrayList<>();
    private int fifoCursor = 0;
    private int emptyTickCounter = 0;

    public TrashBinSavedData() {
        ensureAtLeastOnePage();
    }

    public static SavedData.Factory<TrashBinSavedData> factory() {
        return new SavedData.Factory<>(TrashBinSavedData::new, TrashBinSavedData::load, null);
    }

    public static TrashBinSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        TrashBinSavedData data = new TrashBinSavedData();
        data.pages.clear();

        ListTag pageList = tag.getList(TAG_PAGES, Tag.TAG_COMPOUND);
        for (int p = 0; p < pageList.size(); p++) {
            CompoundTag pageTag = pageList.getCompound(p);
            SimpleContainer page = new SimpleContainer(TrashBinManager.SLOTS_PER_PAGE);
            ListTag items = pageTag.getList(TAG_ITEMS, Tag.TAG_COMPOUND);
            for (int i = 0; i < items.size(); i++) {
                CompoundTag itemTag = items.getCompound(i);
                int slot = itemTag.getByte(TAG_SLOT) & 255;
                if (slot >= TrashBinManager.SLOTS_PER_PAGE) {
                    continue;
                }
                ItemStack stack = ItemStack.parseOptional(registries, itemTag);
                if (!stack.isEmpty()) {
                    page.setItem(slot, stack);
                }
            }
            data.pages.add(page);
        }

        data.ensureAtLeastOnePage();
        data.fifoCursor = Math.max(0, tag.getInt(TAG_FIFO));
        data.emptyTickCounter = Math.max(0, tag.getInt(TAG_EMPTY_TICKS));
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag pageList = new ListTag();
        for (SimpleContainer page : pages) {
            ListTag items = new ListTag();
            for (int slot = 0; slot < TrashBinManager.SLOTS_PER_PAGE; slot++) {
                ItemStack stack = page.getItem(slot);
                if (stack.isEmpty()) {
                    continue;
                }
                try {
                    CompoundTag itemTag = new CompoundTag();
                    itemTag.putByte(TAG_SLOT, (byte) slot);
                    items.add(stack.save(registries, itemTag));
                } catch (Exception e) {
                    // Never let one broken modded stack abort the whole world save
                    LOGGER.warn("[Asahi Cleaner] Skipping unsavable trash bin item {}: {}", stack, e.toString());
                }
            }
            CompoundTag pageTag = new CompoundTag();
            pageTag.put(TAG_ITEMS, items);
            pageList.add(pageTag);
        }
        tag.put(TAG_PAGES, pageList);
        tag.putInt(TAG_FIFO, fifoCursor);
        tag.putInt(TAG_EMPTY_TICKS, emptyTickCounter);
        return tag;
    }

    /**
     * Trash contents are mutated through many paths (GUI slots, merges, FIFO overwrite), so always persist on save.
     * The payload is tiny (at most a few hundred stacks).
     */
    @Override
    public boolean isDirty() {
        return true;
    }

    void ensureAtLeastOnePage() {
        if (pages.isEmpty()) {
            pages.add(new SimpleContainer(TrashBinManager.SLOTS_PER_PAGE));
        }
    }

    List<SimpleContainer> pages() {
        return pages;
    }

    int getFifoCursor() {
        return fifoCursor;
    }

    void setFifoCursor(int fifoCursor) {
        this.fifoCursor = Math.max(0, fifoCursor);
    }

    int getEmptyTickCounter() {
        return emptyTickCounter;
    }

    void setEmptyTickCounter(int emptyTickCounter) {
        this.emptyTickCounter = Math.max(0, emptyTickCounter);
    }
}
