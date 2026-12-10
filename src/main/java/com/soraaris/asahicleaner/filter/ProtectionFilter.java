package com.soraaris.asahicleaner.filter;

import com.soraaris.asahicleaner.config.AsahiCleanerConfig;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.neoforged.neoforge.common.Tags;
import org.slf4j.Logger;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Evaluates whether an {@link ItemEntity} or {@link LivingEntity} should be protected from cleanup.
 */
public final class ProtectionFilter {

    private static final int UNLIMITED_ITEM_AGE = Short.MIN_VALUE; // -32768 in vanilla ItemEntity

    private final Logger logger;

    private volatile WhitelistEntries itemWhitelist = WhitelistEntries.empty();
    private volatile Set<TagKey<Item>> itemTags = Set.of();

    private volatile WhitelistEntries entityWhitelist = WhitelistEntries.empty();
    private volatile Set<TagKey<EntityType<?>>> entityTags = Set.of();

    public ProtectionFilter(Logger logger) {
        this.logger = logger;
    }

    /**
     * Reloads and caches parsed whitelist IDs and TagKeys from the active configuration.
     */
    public void reloadFromConfig() {
        List<? extends String> rawItems = AsahiCleanerConfig.ITEM_WHITELIST.get();
        WhitelistEntries parsedItems = WhitelistEntries.parse(
                rawItems,
                bad -> logger.warn("[Asahi Cleaner] Ignoring invalid item whitelist entry: '{}'", bad)
        );
        Set<TagKey<Item>> resolvedItemTags = parsedItems.tagIds().stream()
                .map(ResourceLocation::tryParse)
                .filter(rl -> rl != null)
                .map(rl -> TagKey.create(Registries.ITEM, rl))
                .collect(Collectors.toUnmodifiableSet());

        List<? extends String> rawEntities = AsahiCleanerConfig.ENTITY_WHITELIST.get();
        WhitelistEntries parsedEntities = WhitelistEntries.parse(
                rawEntities,
                bad -> logger.warn("[Asahi Cleaner] Ignoring invalid entity whitelist entry: '{}'", bad)
        );
        Set<TagKey<EntityType<?>>> resolvedEntityTags = parsedEntities.tagIds().stream()
                .map(ResourceLocation::tryParse)
                .filter(rl -> rl != null)
                .map(rl -> TagKey.create(Registries.ENTITY_TYPE, rl))
                .collect(Collectors.toUnmodifiableSet());

        this.itemWhitelist = parsedItems;
        this.itemTags = resolvedItemTags;
        this.entityWhitelist = parsedEntities;
        this.entityTags = resolvedEntityTags;
    }

    /**
     * Returns true if the given dropped {@link ItemEntity} is protected and must NOT be removed.
     */
    public boolean isItemProtected(ItemEntity itemEntity) {
        if (itemEntity == null || itemEntity.isRemoved()) {
            return true;
        }
        ItemStack stack = itemEntity.getItem();
        if (stack.isEmpty()) {
            return true;
        }

        // 1 & 2. Unlimited lifetime items (age == -32768) vs. minimum ground age protection.
        // Unlimited items must be handled separately: their negative age would otherwise always satisfy
        // "age < minAge" and make the protectUnlimitedLifetimeItems toggle impossible to turn off.
        int age = itemEntity.getAge();
        if (age == UNLIMITED_ITEM_AGE) {
            if (AsahiCleanerConfig.PROTECT_UNLIMITED_LIFETIME_ITEMS.get()) {
                return true;
            }
        } else {
            int minAge = AsahiCleanerConfig.MIN_ITEM_AGE_TICKS.get();
            if (minAge > 0 && age < minAge) {
                return true;
            }
        }

        // 3. Custom named item or custom named ItemEntity
        if (AsahiCleanerConfig.PROTECT_NAMED_ITEMS.get()) {
            if (itemEntity.hasCustomName() || stack.has(DataComponents.CUSTOM_NAME)) {
                return true;
            }
        }

        // 4. Shulker boxes protection
        if (AsahiCleanerConfig.PROTECT_SHULKER_BOXES.get()) {
            if (Block.byItem(stack.getItem()) instanceof ShulkerBoxBlock) {
                return true;
            }
        }

        // 5. Optional fireproof / unbreakable protection
        if (AsahiCleanerConfig.PROTECT_UNBREAKABLE_AND_FIREPROOF.get()) {
            if (stack.has(DataComponents.FIRE_RESISTANT) || stack.has(DataComponents.UNBREAKABLE)) {
                return true;
            }
        }

        // 6. Item ID & Item Tag whitelist
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (itemId != null && itemWhitelist.matchesId(itemId.toString())) {
            return true;
        }
        for (TagKey<Item> tagKey : itemTags) {
            if (stack.is(tagKey)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns true if the given {@link LivingEntity} is excluded from overcrowded living entity counting & removal.
     */
    public boolean isLivingEntityProtected(LivingEntity entity) {
        if (entity == null || entity.isRemoved() || !entity.isAlive()) {
            return true;
        }

        // Hard exclusions: Players, ArmorStands, and Bosses are NEVER eligible for cleanup
        if (entity instanceof Player || entity instanceof ArmorStand) {
            return true;
        }
        if (entity instanceof EnderDragon || entity instanceof WitherBoss || entity.getType().is(Tags.EntityTypes.BOSSES)) {
            return true;
        }
        // Mounts / vehicles carrying a player anywhere in their passenger stack (e.g. horse ridden by a player)
        for (Entity passenger : entity.getIndirectPassengers()) {
            if (passenger instanceof Player) {
                return true;
            }
        }

        // 1. Custom named entities (Name Tag)
        if (AsahiCleanerConfig.PROTECT_NAMED_ENTITIES.get() && entity.hasCustomName()) {
            return true;
        }

        // 2. Tamed pets and mounts
        if (AsahiCleanerConfig.PROTECT_TAMED_ENTITIES.get()) {
            if (entity instanceof OwnableEntity ownable && ownable.getOwnerUUID() != null) {
                return true;
            }
            if (entity instanceof AbstractHorse horse && horse.isTamed()) {
                return true;
            }
        }

        // 3. Leashed mobs
        if (AsahiCleanerConfig.PROTECT_LEASHED_ENTITIES.get()) {
            if (entity instanceof Mob mob && mob.isLeashed()) {
                return true;
            }
        }

        // 4. Optional PersistenceRequired protection
        if (AsahiCleanerConfig.PROTECT_PERSISTENCE_REQUIRED_ENTITIES.get()) {
            if (entity instanceof Mob mob && mob.isPersistenceRequired()) {
                return true;
            }
        }

        // 5. Entity ID & Entity Tag whitelist
        ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (entityId != null && entityWhitelist.matchesId(entityId.toString())) {
            return true;
        }
        for (TagKey<EntityType<?>> tagKey : entityTags) {
            if (entity.getType().is(tagKey)) {
                return true;
            }
        }

        return false;
    }

    public WhitelistEntries getItemWhitelist() {
        return itemWhitelist;
    }

    public WhitelistEntries getEntityWhitelist() {
        return entityWhitelist;
    }
}
