package com.soraaris.asahicleaner.scheduler;

import com.soraaris.asahicleaner.config.AsahiCleanerConfig;
import com.soraaris.asahicleaner.filter.ProtectionFilter;
import com.soraaris.asahicleaner.trash.TrashBinManager;
import com.soraaris.asahicleaner.util.AnnouncementSelector;
import com.soraaris.asahicleaner.util.AsahiMessages;
import com.soraaris.asahicleaner.util.MessageTemplates;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Tick-driven cleanup and trash-emptying scheduler running on MinecraftServer
 * (supports both Singleplayer IntegratedServer and DedicatedServer).
 */
public final class CleanupManager {

    public record ItemCleanupResult(
            int removedEntities,
            int removedItemPieces,
            int storedIntoTrashPieces,
            int protectedEntities
    ) {
    }

    public record EntityCleanupResult(
            boolean triggered,
            int totalEligibleBefore,
            int threshold,
            int removedEntities,
            String targetEntityName
    ) {
    }

    public record WorldEntitySnapshot(
            int cleanableItems,
            int protectedItems,
            int eligibleLivingEntities,
            int protectedLivingEntities
    ) {
    }

    /**
     * Caches the sanitized warning set so we don't allocate a stream/list every single server tick.
     * ConfigValue#get returns the same list instance until the config is reloaded, so identity comparison is enough.
     */
    private static final class WarningCache {
        private List<? extends Integer> source;
        private int interval = -1;
        private Set<Integer> values = Set.of();

        Set<Integer> get(List<? extends Integer> src, int currentInterval) {
            if (src != source || currentInterval != interval) {
                values = Set.copyOf(CleanupScheduleMath.sanitizeWarningTicks(src, currentInterval));
                source = src;
                interval = currentInterval;
            }
            return values;
        }
    }

    private final ProtectionFilter protectionFilter;
    private final TrashBinManager trashBinManager;
    private final AnnouncementSelector announcementSelector;
    private final Logger logger;
    private final WarningCache itemWarningCache = new WarningCache();
    private final WarningCache trashWarningCache = new WarningCache();

    private int itemTickCounter = 0;
    private int entityTickCounter = 0;
    private boolean paused = false;
    private long lastOverworldGameTime = Long.MIN_VALUE;

    public CleanupManager(
            ProtectionFilter protectionFilter,
            TrashBinManager trashBinManager,
            AnnouncementSelector announcementSelector,
            Logger logger
    ) {
        this.protectionFilter = protectionFilter;
        this.trashBinManager = trashBinManager;
        this.announcementSelector = announcementSelector;
        this.logger = logger;
    }

    public TrashBinManager getTrashBinManager() {
        return trashBinManager;
    }

    public AnnouncementSelector getAnnouncementSelector() {
        return announcementSelector;
    }

    /**
     * Called when a (dedicated or integrated) server starts: resets transient timers and loads the persistent trash bin.
     */
    public void onServerStarting(MinecraftServer server) {
        resetTransientState();
        trashBinManager.attach(server);
    }

    /**
     * Called after the server has fully stopped (world data already saved).
     */
    public void onServerStopped() {
        resetTransientState();
        trashBinManager.detach();
    }

    private void resetTransientState() {
        this.itemTickCounter = 0;
        this.entityTickCounter = 0;
        this.paused = false;
        this.lastOverworldGameTime = Long.MIN_VALUE;
        this.announcementSelector.reset();
    }

    public void resetItemTimer() {
        this.itemTickCounter = 0;
    }

    public void resetTrashTimer() {
        trashBinManager.setEmptyTickCounter(0);
    }

    public void resetEntityTimer() {
        this.entityTickCounter = 0;
    }

    public boolean isPaused() {
        return paused;
    }

    public void setPaused(boolean paused) {
        this.paused = paused;
    }

    public int getRemainingItemTicks() {
        int interval = Math.max(1, AsahiCleanerConfig.ITEM_CLEAR_INTERVAL_TICKS.get());
        return Math.max(0, interval - itemTickCounter);
    }

    public int getRemainingTrashTicks() {
        int interval = Math.max(1, AsahiCleanerConfig.TRASH_EMPTY_INTERVAL_TICKS.get());
        return Math.max(0, interval - trashBinManager.getEmptyTickCounter());
    }

    public int getRemainingEntityTicks() {
        int interval = Math.max(1, AsahiCleanerConfig.ENTITY_CHECK_INTERVAL_TICKS.get());
        return Math.max(0, interval - entityTickCounter);
    }

    /**
     * Called on every ServerTickEvent.Post.
     * Automatically skips advancing counters when Singleplayer is paused on the ESC screen or ticks are frozen.
     */
    public void onServerTick(MinecraftServer server) {
        if (paused || server == null) {
            return;
        }
        ServerLevel overworld = server.overworld();
        if (overworld != null) {
            long currentGameTime = overworld.getGameTime();
            if (currentGameTime == lastOverworldGameTime) {
                return;
            }
            lastOverworldGameTime = currentGameTime;
        }

        tickItemCleaner(server);
        tickTrashBin(server);
        tickEntityCleaner(server);
    }

    private void tickItemCleaner(MinecraftServer server) {
        if (!AsahiCleanerConfig.ITEM_CLEANER_ENABLED.get()) {
            return;
        }
        int interval = Math.max(1, AsahiCleanerConfig.ITEM_CLEAR_INTERVAL_TICKS.get());
        itemTickCounter++;

        int remaining = interval - itemTickCounter;
        if (remaining > 0) {
            if (itemWarningCache.get(AsahiCleanerConfig.ITEM_WARNING_TICKS.get(), interval).contains(remaining)) {
                pickTemplate("item_warning", AsahiCleanerConfig.MSG_POOL_ITEM_WARNING.get())
                        .ifPresent(tpl -> {
                            String formattedTime = CleanupScheduleMath.formatDurationTicks(remaining);
                            String text = MessageTemplates.formatItemWarning(tpl, formattedTime);
                            AsahiMessages.broadcast(server, text, ChatFormatting.YELLOW);
                        });
            }
            return;
        }

        executeItemCleanup(server, false);
    }

    private void tickTrashBin(MinecraftServer server) {
        // Keep counting down while disabled if items are left over, so they are not stuck in the bin forever.
        if (!AsahiCleanerConfig.TRASH_BIN_ENABLED.get() && trashBinManager.isEmpty()) {
            return;
        }
        int interval = Math.max(1, AsahiCleanerConfig.TRASH_EMPTY_INTERVAL_TICKS.get());
        int counter = trashBinManager.incrementEmptyTickCounter();

        int remaining = interval - counter;
        if (remaining > 0) {
            if (trashWarningCache.get(AsahiCleanerConfig.TRASH_WARNING_TICKS.get(), interval).contains(remaining)) {
                TrashBinManager.TrashStats stats = trashBinManager.getStats();
                if (stats.occupiedSlots() > 0 || AsahiCleanerConfig.BROADCAST_ZERO_TRASH_EMPTY.get()) {
                    pickTemplate("trash_warning", AsahiCleanerConfig.MSG_POOL_TRASH_WARNING.get())
                            .ifPresent(tpl -> {
                                String formattedTime = CleanupScheduleMath.formatDurationTicks(remaining);
                                String text = MessageTemplates.formatTrashWarning(
                                        tpl,
                                        formattedTime,
                                        stats.occupiedSlots(),
                                        stats.totalItemPieces()
                                );
                                AsahiMessages.broadcast(server, text, ChatFormatting.YELLOW);
                            });
                }
            }
            return;
        }

        executeTrashEmpty(server, false);
    }

    private void tickEntityCleaner(MinecraftServer server) {
        if (!AsahiCleanerConfig.ENTITY_CLEANER_ENABLED.get()) {
            return;
        }
        int interval = Math.max(1, AsahiCleanerConfig.ENTITY_CHECK_INTERVAL_TICKS.get());
        entityTickCounter++;

        if (entityTickCounter >= interval) {
            executeEntityCleanup(server, false);
        }
    }

    /**
     * Scans all loaded dimensions, deposits eligible dropped items into the temporary trash bin (if enabled),
     * and discards the world {@link ItemEntity} instances.
     */
    public ItemCleanupResult executeItemCleanup(MinecraftServer server, boolean forceBroadcast) {
        this.itemTickCounter = 0;
        int removedEntities = 0;
        int removedPieces = 0;
        int storedPieces = 0;
        int protectedEntities = 0;
        boolean storeInTrash = AsahiCleanerConfig.TRASH_BIN_ENABLED.get();

        for (ServerLevel level : server.getAllLevels()) {
            List<ItemEntity> toDiscard = new ArrayList<>();
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof ItemEntity itemEntity && !itemEntity.isRemoved()) {
                    if (protectionFilter.isItemProtected(itemEntity)) {
                        protectedEntities++;
                    } else {
                        toDiscard.add(itemEntity);
                    }
                }
            }
            for (ItemEntity itemEntity : toDiscard) {
                if (!itemEntity.isRemoved()) {
                    ItemStack stack = itemEntity.getItem();
                    int count = stack.getCount();
                    if (storeInTrash && !stack.isEmpty()) {
                        storedPieces += trashBinManager.deposit(stack);
                    }
                    itemEntity.discard();
                    removedEntities++;
                    removedPieces += count;
                }
            }
        }

        if (forceBroadcast || removedEntities > 0 || AsahiCleanerConfig.BROADCAST_ZERO_ITEM_CLEANUP.get()) {
            int currentTrashStacks = trashBinManager.getStats().occupiedSlots();
            int finalRemovedEntities = removedEntities;
            int finalRemovedPieces = removedPieces;
            int finalProtectedEntities = protectedEntities;
            int finalStoredPieces = storedPieces;
            // Use a dedicated pool when the trash bin is off, so players aren't told to look in a non-existent bin
            Optional<String> template = storeInTrash
                    ? pickTemplate("item_cleared", AsahiCleanerConfig.MSG_POOL_ITEM_CLEARED.get())
                    : pickTemplate("item_cleared_no_trash", AsahiCleanerConfig.MSG_POOL_ITEM_CLEARED_NO_TRASH.get());
            template.ifPresent(tpl -> {
                String message = MessageTemplates.formatItemCleared(
                        tpl,
                        finalRemovedEntities,
                        finalRemovedPieces,
                        finalProtectedEntities,
                        finalStoredPieces,
                        currentTrashStacks
                );
                AsahiMessages.broadcast(server, message, ChatFormatting.GREEN);
            });
        }

        logger.debug(
                "[Asahi Cleaner] Item cleanup complete: entities={}, pieces={}, storedInTrash={}, protected={}",
                removedEntities, removedPieces, storedPieces, protectedEntities
        );
        return new ItemCleanupResult(removedEntities, removedPieces, storedPieces, protectedEntities);
    }

    /**
     * Permanently empties all items temporarily stored in the trash bin and broadcasts the announcement.
     */
    public TrashBinManager.TrashEmptyResult executeTrashEmpty(MinecraftServer server, boolean forceBroadcast) {
        trashBinManager.setEmptyTickCounter(0);
        TrashBinManager.TrashEmptyResult result = trashBinManager.emptyAll(this::getRemainingTrashTicks);

        if (forceBroadcast || result.clearedStacks() > 0 || AsahiCleanerConfig.BROADCAST_ZERO_TRASH_EMPTY.get()) {
            pickTemplate("trash_emptied", AsahiCleanerConfig.MSG_POOL_TRASH_EMPTIED.get())
                    .ifPresent(tpl -> {
                        String message = MessageTemplates.formatTrashEmptied(
                                tpl,
                                result.clearedStacks(),
                                result.clearedItemPieces()
                        );
                        AsahiMessages.broadcast(server, message, ChatFormatting.AQUA);
                    });
        }

        logger.info(
                "[Asahi Cleaner] Trash bin emptied: clearedStacks={}, clearedItemPieces={}",
                result.clearedStacks(), result.clearedItemPieces()
        );
        return result;
    }

    /**
     * Checks eligible living entities across all loaded dimensions, and if >= maxEntities (or forced),
     * removes {@code removeRatio} of the single most populated {@link EntityType}.
     */
    public EntityCleanupResult executeEntityCleanup(MinecraftServer server, boolean forceBelowThreshold) {
        this.entityTickCounter = 0;
        int threshold = Math.max(1, AsahiCleanerConfig.ENTITY_MAX_THRESHOLD.get());
        double ratio = AsahiCleanerConfig.ENTITY_REMOVE_RATIO.get();

        Map<EntityType<?>, List<LivingEntity>> grouped = new LinkedHashMap<>();
        int totalEligible = 0;

        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof LivingEntity living && !living.isRemoved() && living.isAlive()) {
                    if (!protectionFilter.isLivingEntityProtected(living)) {
                        grouped.computeIfAbsent(living.getType(), k -> new ArrayList<>()).add(living);
                        totalEligible++;
                    }
                }
            }
        }

        if (totalEligible == 0 || (!forceBelowThreshold && totalEligible < threshold)) {
            return new EntityCleanupResult(false, totalEligible, threshold, 0, null);
        }

        Comparator<EntityType<?>> tieBreaker = Comparator.comparing(
                type -> String.valueOf(BuiltInRegistries.ENTITY_TYPE.getKey(type))
        );
        Optional<EntityType<?>> mostPopulatedOpt = CleanupScheduleMath.selectMostPopulatedGroup(grouped, tieBreaker);
        if (mostPopulatedOpt.isEmpty()) {
            return new EntityCleanupResult(false, totalEligible, threshold, 0, null);
        }

        EntityType<?> targetType = mostPopulatedOpt.get();
        List<LivingEntity> candidates = new ArrayList<>(grouped.get(targetType));
        Collections.shuffle(candidates);

        int toRemoveCount = CleanupScheduleMath.computeProportionalRemovalCount(candidates.size(), ratio);
        int actuallyRemoved = 0;
        for (int i = 0; i < toRemoveCount && i < candidates.size(); i++) {
            LivingEntity target = candidates.get(i);
            if (!target.isRemoved()) {
                target.discard();
                actuallyRemoved++;
            }
        }

        String entityDisplayName = targetType.getDescription().getString();
        if (actuallyRemoved > 0) {
            int finalTotal = totalEligible;
            int finalRemoved = actuallyRemoved;
            pickTemplate("entity_cleared", AsahiCleanerConfig.MSG_POOL_ENTITY_CLEARED.get())
                    .ifPresent(tpl -> {
                        String message = MessageTemplates.formatEntityCleared(
                                tpl,
                                finalTotal,
                                finalRemoved,
                                entityDisplayName
                        );
                        AsahiMessages.broadcast(server, message, ChatFormatting.AQUA);
                    });
        }

        logger.info(
                "[Asahi Cleaner] Living entity cleanup triggered (total={}, threshold={}, forced={}): removed {}/{} of {}",
                totalEligible, threshold, forceBelowThreshold, actuallyRemoved, candidates.size(),
                BuiltInRegistries.ENTITY_TYPE.getKey(targetType)
        );
        return new EntityCleanupResult(true, totalEligible, threshold, actuallyRemoved, entityDisplayName);
    }

    /**
     * Collects a live read-only count of items and living entities across all loaded dimensions for /asahicleaner status.
     */
    public WorldEntitySnapshot inspectWorldEntities(MinecraftServer server) {
        int cleanableItems = 0;
        int protectedItems = 0;
        int eligibleLiving = 0;
        int protectedLiving = 0;

        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity.isRemoved()) {
                    continue;
                }
                if (entity instanceof ItemEntity itemEntity) {
                    if (protectionFilter.isItemProtected(itemEntity)) {
                        protectedItems++;
                    } else {
                        cleanableItems++;
                    }
                } else if (entity instanceof LivingEntity living && living.isAlive()) {
                    if (protectionFilter.isLivingEntityProtected(living)) {
                        protectedLiving++;
                    } else {
                        eligibleLiving++;
                    }
                }
            }
        }

        return new WorldEntitySnapshot(cleanableItems, protectedItems, eligibleLiving, protectedLiving);
    }

    private Optional<String> pickTemplate(String categoryKey, List<? extends String> pool) {
        return announcementSelector.select(
                categoryKey,
                pool,
                AsahiCleanerConfig.RANDOM_ANNOUNCEMENTS.get()
        );
    }
}
