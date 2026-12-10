package com.soraaris.asahicleaner.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.soraaris.asahicleaner.AsahiCleanerMod;
import com.soraaris.asahicleaner.config.AsahiCleanerConfig;
import com.soraaris.asahicleaner.filter.ProtectionFilter;
import com.soraaris.asahicleaner.filter.WhitelistEntries;
import com.soraaris.asahicleaner.scheduler.CleanupManager;
import com.soraaris.asahicleaner.scheduler.CleanupScheduleMath;
import com.soraaris.asahicleaner.trash.TrashBinManager;
import com.soraaris.asahicleaner.util.AsahiMessages;
import com.soraaris.asahicleaner.util.MessageTemplates;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Registers all /asahicleaner commands for both Singleplayer and Dedicated Servers.
 */
public final class AsahiCleanerCommands {

    private AsahiCleanerCommands() {
    }

    private static final List<String> ANNOUNCEMENT_TYPES = List.of(
            "itemWarning",
            "itemCleared",
            "itemClearedNoTrash",
            "trashWarning",
            "trashEmptied",
            "entityCleared"
    );

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_ITEMS_AND_TAGS = (context, builder) -> {
        Stream<String> itemIds = BuiltInRegistries.ITEM.keySet().stream().map(ResourceLocation::toString);
        Stream<String> itemTags = BuiltInRegistries.ITEM.getTagNames().map(tag -> "#" + tag.location());
        return SharedSuggestionProvider.suggest(Stream.concat(itemIds, itemTags), builder);
    };

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_CONFIGURED_WHITELIST = (context, builder) -> {
        List<? extends String> current = AsahiCleanerConfig.ITEM_WHITELIST.get();
        List<String> normalized = new ArrayList<>();
        for (String entry : current) {
            String norm = WhitelistEntries.normalizeEntry(entry);
            if (norm != null) {
                normalized.add(norm);
            }
        }
        return SharedSuggestionProvider.suggest(normalized, builder);
    };

    private static final SuggestionProvider<CommandSourceStack> SUGGEST_ANNOUNCEMENT_TYPES = (context, builder) ->
            SharedSuggestionProvider.suggest(ANNOUNCEMENT_TYPES, builder);

    public static void register(
            CommandDispatcher<CommandSourceStack> dispatcher,
            CleanupManager cleanupManager,
            ProtectionFilter protectionFilter
    ) {
        dispatcher.register(
                Commands.literal(AsahiCleanerMod.MOD_ID)
                        // /asahicleaner trash [<page>|empty|interval ...]
                        // Openable by all players by default (openPermissionLevel = 0), while 'empty' & 'interval' require admin
                        .then(Commands.literal("trash")
                                .requires(AsahiCleanerCommands::hasTrashOpenPermission)
                                .executes(ctx -> executeOpenTrash(ctx, cleanupManager, 1))
                                .then(Commands.argument("page", IntegerArgumentType.integer(1))
                                        .executes(ctx -> executeOpenTrash(
                                                ctx,
                                                cleanupManager,
                                                IntegerArgumentType.getInteger(ctx, "page")
                                        )))
                                .then(Commands.literal("empty")
                                        .requires(AsahiCleanerCommands::hasAdminPermission)
                                        .executes(ctx -> executeEmptyTrashNow(ctx, cleanupManager)))
                                .then(Commands.literal("interval")
                                        .requires(AsahiCleanerCommands::hasAdminPermission)
                                        .then(Commands.argument("emptyTicks", IntegerArgumentType.integer(200))
                                                .executes(ctx -> executeConfigureTrashInterval(
                                                        ctx,
                                                        cleanupManager,
                                                        IntegerArgumentType.getInteger(ctx, "emptyTicks"),
                                                        null
                                                ))
                                                .then(Commands.argument("tipsTicks", IntegerArgumentType.integer(0))
                                                        .executes(ctx -> executeConfigureTrashInterval(
                                                                ctx,
                                                                cleanupManager,
                                                                IntegerArgumentType.getInteger(ctx, "emptyTicks"),
                                                                IntegerArgumentType.getInteger(ctx, "tipsTicks")
                                                        ))))))
                        // /asahicleaner status
                        .then(Commands.literal("status")
                                .requires(AsahiCleanerCommands::hasAdminPermission)
                                .executes(ctx -> executeStatus(ctx, cleanupManager)))
                        // /asahicleaner pause
                        .then(Commands.literal("pause")
                                .requires(AsahiCleanerCommands::hasAdminPermission)
                                .executes(ctx -> executeSetPaused(ctx, cleanupManager, true)))
                        // /asahicleaner resume
                        .then(Commands.literal("resume")
                                .requires(AsahiCleanerCommands::hasAdminPermission)
                                .executes(ctx -> executeSetPaused(ctx, cleanupManager, false)))
                        // /asahicleaner reload
                        .then(Commands.literal("reload")
                                .requires(AsahiCleanerCommands::hasAdminPermission)
                                .executes(ctx -> executeReload(ctx, cleanupManager, protectionFilter)))
                        // /asahicleaner testAnnouncement <type>
                        .then(Commands.literal("testAnnouncement")
                                .requires(AsahiCleanerCommands::hasAdminPermission)
                                .then(Commands.argument("type", StringArgumentType.word())
                                        .suggests(SUGGEST_ANNOUNCEMENT_TYPES)
                                        .executes(ctx -> executeTestAnnouncement(
                                                ctx,
                                                cleanupManager,
                                                StringArgumentType.getString(ctx, "type")
                                        ))))
                        // /asahicleaner now [items|trash|entities|all]
                        .then(Commands.literal("now")
                                .requires(AsahiCleanerCommands::hasAdminPermission)
                                .executes(ctx -> executeNowItems(ctx, cleanupManager))
                                .then(Commands.literal("items")
                                        .executes(ctx -> executeNowItems(ctx, cleanupManager)))
                                .then(Commands.literal("trash")
                                        .executes(ctx -> executeEmptyTrashNow(ctx, cleanupManager)))
                                .then(Commands.literal("entities")
                                        .executes(ctx -> executeNowEntities(ctx, cleanupManager, false))
                                        .then(Commands.literal("force")
                                                .executes(ctx -> executeNowEntities(ctx, cleanupManager, true))))
                                .then(Commands.literal("all")
                                        .executes(ctx -> executeNowAll(ctx, cleanupManager))))
                        // /asahicleaner clearItems <clearTicks> [<tipsTicks>]
                        .then(Commands.literal("clearItems")
                                .requires(AsahiCleanerCommands::hasAdminPermission)
                                .then(Commands.argument("clearTicks", IntegerArgumentType.integer(20))
                                        .executes(ctx -> executeConfigureClearItems(
                                                ctx,
                                                cleanupManager,
                                                IntegerArgumentType.getInteger(ctx, "clearTicks"),
                                                null
                                        ))
                                        .then(Commands.argument("tipsTicks", IntegerArgumentType.integer(0))
                                                .executes(ctx -> executeConfigureClearItems(
                                                        ctx,
                                                        cleanupManager,
                                                        IntegerArgumentType.getInteger(ctx, "clearTicks"),
                                                        IntegerArgumentType.getInteger(ctx, "tipsTicks")
                                                )))))
                        // /asahicleaner clearEntities <executeTicks> [<maxEntities>] [<removeRatio>]
                        .then(Commands.literal("clearEntities")
                                .requires(AsahiCleanerCommands::hasAdminPermission)
                                .then(Commands.argument("executeTicks", IntegerArgumentType.integer(20))
                                        .executes(ctx -> executeConfigureClearEntities(
                                                ctx,
                                                cleanupManager,
                                                IntegerArgumentType.getInteger(ctx, "executeTicks"),
                                                null,
                                                null
                                        ))
                                        .then(Commands.argument("maxEntities", IntegerArgumentType.integer(1))
                                                .executes(ctx -> executeConfigureClearEntities(
                                                        ctx,
                                                        cleanupManager,
                                                        IntegerArgumentType.getInteger(ctx, "executeTicks"),
                                                        IntegerArgumentType.getInteger(ctx, "maxEntities"),
                                                        null
                                                ))
                                                .then(Commands.argument("removeRatio", DoubleArgumentType.doubleArg(0.01D, 1.0D))
                                                        .executes(ctx -> executeConfigureClearEntities(
                                                                ctx,
                                                                cleanupManager,
                                                                IntegerArgumentType.getInteger(ctx, "executeTicks"),
                                                                IntegerArgumentType.getInteger(ctx, "maxEntities"),
                                                                DoubleArgumentType.getDouble(ctx, "removeRatio")
                                                        ))))))
                        // /asahicleaner whitelist <list|add|remove>
                        .then(Commands.literal("whitelist")
                                .requires(AsahiCleanerCommands::hasAdminPermission)
                                .then(Commands.literal("list")
                                        .executes(ctx -> executeWhitelistList(ctx, protectionFilter)))
                                .then(Commands.literal("add")
                                        .then(Commands.argument("entry", StringArgumentType.greedyString())
                                                .suggests(SUGGEST_ITEMS_AND_TAGS)
                                                .executes(ctx -> executeWhitelistAdd(
                                                        ctx,
                                                        protectionFilter,
                                                        StringArgumentType.getString(ctx, "entry")
                                                ))))
                                .then(Commands.literal("remove")
                                        .then(Commands.argument("entry", StringArgumentType.greedyString())
                                                .suggests(SUGGEST_CONFIGURED_WHITELIST)
                                                .executes(ctx -> executeWhitelistRemove(
                                                        ctx,
                                                        protectionFilter,
                                                        StringArgumentType.getString(ctx, "entry")
                                                )))))
        );
    }

    private static boolean hasTrashOpenPermission(CommandSourceStack source) {
        int required = AsahiCleanerConfig.TRASH_OPEN_PERMISSION_LEVEL.get();
        if (required <= 0 || source.hasPermission(required)) {
            return true;
        }
        return isSingleplayerHostAllowed(source);
    }

    private static boolean hasAdminPermission(CommandSourceStack source) {
        int requiredLevel = AsahiCleanerConfig.COMMAND_PERMISSION_LEVEL.get();
        if (source.hasPermission(requiredLevel)) {
            return true;
        }
        return isSingleplayerHostAllowed(source);
    }

    private static boolean isSingleplayerHostAllowed(CommandSourceStack source) {
        if (AsahiCleanerConfig.ALLOW_SINGLEPLAYER_WITHOUT_CHEATS.get()) {
            MinecraftServer server = source.getServer();
            if (server != null && server.isSingleplayer() && source.getEntity() instanceof ServerPlayer player) {
                return server.isSingleplayerOwner(player.getGameProfile());
            }
        }
        return false;
    }

    private static int executeOpenTrash(
            CommandContext<CommandSourceStack> ctx,
            CleanupManager cleanupManager,
            int oneBasedPage
    ) throws CommandSyntaxException {
        // Still allow retrieving leftovers after an admin disabled the trash bin
        if (!AsahiCleanerConfig.TRASH_BIN_ENABLED.get() && cleanupManager.getTrashBinManager().isEmpty()) {
            ctx.getSource().sendFailure(AsahiMessages.prefixed("临时垃圾桶功能当前已被管理员关闭。", ChatFormatting.RED));
            return 0;
        }
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        cleanupManager.getTrashBinManager().openTrashMenu(
                player,
                oneBasedPage - 1,
                cleanupManager::getRemainingTrashTicks
        );
        return 1;
    }

    private static int executeEmptyTrashNow(CommandContext<CommandSourceStack> ctx, CleanupManager cleanupManager) {
        TrashBinManager.TrashEmptyResult res = cleanupManager.executeTrashEmpty(ctx.getSource().getServer(), true);
        return res.clearedStacks();
    }

    private static int executeConfigureTrashInterval(
            CommandContext<CommandSourceStack> ctx,
            CleanupManager cleanupManager,
            int emptyTicks,
            Integer tipsTicksOrNull
    ) {
        if (tipsTicksOrNull != null && tipsTicksOrNull >= emptyTicks) {
            ctx.getSource().sendFailure(AsahiMessages.prefixed(
                    "参数错误：预告时间 tipsTicks (" + tipsTicksOrNull + ") 必须小于倾倒周期 emptyTicks (" + emptyTicks + ")！",
                    ChatFormatting.RED
            ));
            return 0;
        }

        List<Integer> updatedWarnings;
        if (tipsTicksOrNull == null) {
            List<Integer> validExisting = CleanupScheduleMath.sanitizeWarningTicks(
                    AsahiCleanerConfig.TRASH_WARNING_TICKS.get(),
                    emptyTicks
            );
            if (!validExisting.isEmpty()) {
                updatedWarnings = validExisting;
            } else {
                int fallback = CleanupScheduleMath.defaultSingleWarningTicks(emptyTicks);
                updatedWarnings = fallback > 0 ? List.of(fallback) : List.of();
            }
        } else if (tipsTicksOrNull == 0) {
            updatedWarnings = List.of();
        } else {
            updatedWarnings = List.of(tipsTicksOrNull);
        }

        AsahiCleanerConfig.TRASH_BIN_ENABLED.set(true);
        AsahiCleanerConfig.TRASH_EMPTY_INTERVAL_TICKS.set(emptyTicks);
        AsahiCleanerConfig.TRASH_WARNING_TICKS.set(updatedWarnings);
        AsahiCleanerConfig.SPEC.save();

        cleanupManager.resetTrashTimer();

        String intervalStr = CleanupScheduleMath.formatDurationTicks(emptyTicks);
        String warningsStr = updatedWarnings.isEmpty()
                ? "无提前预告"
                : updatedWarnings.stream().map(CleanupScheduleMath::formatDurationTicks).reduce((a, b) -> a + " / " + b).orElse("");

        ctx.getSource().sendSuccess(() -> AsahiMessages.prefixed(
                String.format(
                        Locale.ROOT,
                        "已更新垃圾桶倾倒周期为 %d Ticks（%s），提前预告：%s，并已保存至配置文件。",
                        emptyTicks, intervalStr, warningsStr
                ),
                ChatFormatting.GREEN
        ), true);
        return 1;
    }

    private static int executeStatus(CommandContext<CommandSourceStack> ctx, CleanupManager cleanupManager) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        CleanupManager.WorldEntitySnapshot snapshot = cleanupManager.inspectWorldEntities(server);
        TrashBinManager.TrashStats trashStats = cleanupManager.getTrashBinManager().getStats();

        String runState = cleanupManager.isPaused() ? "已暂停 (Paused)" : "运行中 (Running)";
        String itemInterval = CleanupScheduleMath.formatDurationTicks(AsahiCleanerConfig.ITEM_CLEAR_INTERVAL_TICKS.get());
        String itemRemaining = CleanupScheduleMath.formatDurationTicks(cleanupManager.getRemainingItemTicks());
        String trashInterval = CleanupScheduleMath.formatDurationTicks(AsahiCleanerConfig.TRASH_EMPTY_INTERVAL_TICKS.get());
        String trashRemaining = CleanupScheduleMath.formatDurationTicks(cleanupManager.getRemainingTrashTicks());
        String entityInterval = CleanupScheduleMath.formatDurationTicks(AsahiCleanerConfig.ENTITY_CHECK_INTERVAL_TICKS.get());
        String entityRemaining = CleanupScheduleMath.formatDurationTicks(cleanupManager.getRemainingEntityTicks());
        int threshold = AsahiCleanerConfig.ENTITY_MAX_THRESHOLD.get();
        int ratioPercent = (int) Math.round(AsahiCleanerConfig.ENTITY_REMOVE_RATIO.get() * 100.0D);

        source.sendSuccess(() -> AsahiMessages.prefixed(
                "当前调度状态：" + runState,
                cleanupManager.isPaused() ? ChatFormatting.YELLOW : ChatFormatting.GREEN
        ), false);
        source.sendSuccess(() -> AsahiMessages.prefixed(
                String.format(
                        Locale.ROOT,
                        "掉落物清扫：%s | 周期 %s | 距离下次 %s | 当前地面可清理 %d 个（受保护 %d 个）",
                        AsahiCleanerConfig.ITEM_CLEANER_ENABLED.get() ? "开启" : "关闭",
                        itemInterval,
                        itemRemaining,
                        snapshot.cleanableItems(),
                        snapshot.protectedItems()
                ),
                ChatFormatting.WHITE
        ), false);
        source.sendSuccess(() -> AsahiMessages.prefixed(
                String.format(
                        Locale.ROOT,
                        "临时垃圾桶：%s | 倾倒周期 %s | 距离下次倒垃圾 %s | 当前桶内暂存 %d 格（%d 件物品，共 %d/%d 页）",
                        AsahiCleanerConfig.TRASH_BIN_ENABLED.get() ? "开启" : "关闭",
                        trashInterval,
                        trashRemaining,
                        trashStats.occupiedSlots(),
                        trashStats.totalItemPieces(),
                        trashStats.activePages(),
                        trashStats.maxPages()
                ),
                ChatFormatting.WHITE
        ), false);
        source.sendSuccess(() -> AsahiMessages.prefixed(
                String.format(
                        Locale.ROOT,
                        "生物超限清理：%s | 周期 %s | 距离下次检测 %s | 当前可统计生物 %d/%d（清除比例 %d%%，受保护 %d 只）",
                        AsahiCleanerConfig.ENTITY_CLEANER_ENABLED.get() ? "开启" : "关闭",
                        entityInterval,
                        entityRemaining,
                        snapshot.eligibleLivingEntities(),
                        threshold,
                        ratioPercent,
                        snapshot.protectedLivingEntities()
                ),
                ChatFormatting.WHITE
        ), false);
        return 1;
    }

    private static int executeSetPaused(CommandContext<CommandSourceStack> ctx, CleanupManager cleanupManager, boolean pause) {
        cleanupManager.setPaused(pause);
        String msg = pause
                ? "已暂停自动清理与定时倒垃圾调度。输入 /asahicleaner resume 可恢复。"
                : "已恢复自动清理与定时倒垃圾调度。";
        ctx.getSource().sendSuccess(
                () -> AsahiMessages.prefixed(msg, pause ? ChatFormatting.YELLOW : ChatFormatting.GREEN),
                true
        );
        return 1;
    }

    private static int executeReload(
            CommandContext<CommandSourceStack> ctx,
            CleanupManager cleanupManager,
            ProtectionFilter protectionFilter
    ) {
        protectionFilter.reloadFromConfig();
        cleanupManager.getAnnouncementSelector().reset();
        ctx.getSource().sendSuccess(() -> AsahiMessages.prefixed(
                String.format(
                        Locale.ROOT,
                        "白名单缓存与随机公告池已刷新（随机模式：%s）。",
                        AsahiCleanerConfig.RANDOM_ANNOUNCEMENTS.get() ? "开启" : "顺序轮播"
                ),
                ChatFormatting.GREEN
        ), true);
        return 1;
    }

    private static int executeTestAnnouncement(
            CommandContext<CommandSourceStack> ctx,
            CleanupManager cleanupManager,
            String type
    ) {
        boolean randomMode = AsahiCleanerConfig.RANDOM_ANNOUNCEMENTS.get();
        Optional<String> preview;
        ChatFormatting defaultColor;

        switch (type) {
            case "itemWarning" -> {
                defaultColor = ChatFormatting.YELLOW;
                preview = cleanupManager.getAnnouncementSelector()
                        .select("item_warning_preview", AsahiCleanerConfig.MSG_POOL_ITEM_WARNING.get(), randomMode)
                        .map(tpl -> MessageTemplates.formatItemWarning(tpl, "60秒"));
            }
            case "itemCleared" -> {
                defaultColor = ChatFormatting.GREEN;
                preview = cleanupManager.getAnnouncementSelector()
                        .select("item_cleared_preview", AsahiCleanerConfig.MSG_POOL_ITEM_CLEARED.get(), randomMode)
                        .map(tpl -> MessageTemplates.formatItemCleared(tpl, 18, 256, 2, 256, 5));
            }
            case "itemClearedNoTrash" -> {
                defaultColor = ChatFormatting.GREEN;
                preview = cleanupManager.getAnnouncementSelector()
                        .select("item_cleared_no_trash_preview", AsahiCleanerConfig.MSG_POOL_ITEM_CLEARED_NO_TRASH.get(), randomMode)
                        .map(tpl -> MessageTemplates.formatItemCleared(tpl, 18, 256, 2, 0, 0));
            }
            case "trashWarning" -> {
                defaultColor = ChatFormatting.YELLOW;
                preview = cleanupManager.getAnnouncementSelector()
                        .select("trash_warning_preview", AsahiCleanerConfig.MSG_POOL_TRASH_WARNING.get(), randomMode)
                        .map(tpl -> MessageTemplates.formatTrashWarning(tpl, "5分钟", 12, 640));
            }
            case "trashEmptied" -> {
                defaultColor = ChatFormatting.AQUA;
                preview = cleanupManager.getAnnouncementSelector()
                        .select("trash_emptied_preview", AsahiCleanerConfig.MSG_POOL_TRASH_EMPTIED.get(), randomMode)
                        .map(tpl -> MessageTemplates.formatTrashEmptied(tpl, 12, 640));
            }
            case "entityCleared" -> {
                defaultColor = ChatFormatting.AQUA;
                preview = cleanupManager.getAnnouncementSelector()
                        .select("entity_cleared_preview", AsahiCleanerConfig.MSG_POOL_ENTITY_CLEARED.get(), randomMode)
                        .map(tpl -> MessageTemplates.formatEntityCleared(tpl, 3200, 800, "僵尸"));
            }
            default -> {
                ctx.getSource().sendFailure(AsahiMessages.prefixed(
                        "未知公告类型：" + type + "（可选：" + String.join(", ", ANNOUNCEMENT_TYPES) + "）",
                        ChatFormatting.RED
                ));
                return 0;
            }
        }

        if (preview.isEmpty()) {
            ctx.getSource().sendSuccess(() -> AsahiMessages.prefixed(
                    "该公告类型当前配置为空列表 []（静默状态）。",
                    ChatFormatting.YELLOW
            ), false);
            return 0;
        }

        String text = preview.get();
        ctx.getSource().sendSuccess(() -> AsahiMessages.prefixed(text, defaultColor), false);
        return 1;
    }

    private static int executeNowItems(CommandContext<CommandSourceStack> ctx, CleanupManager cleanupManager) {
        CleanupManager.ItemCleanupResult result = cleanupManager.executeItemCleanup(ctx.getSource().getServer(), true);
        return result.removedEntities();
    }

    private static int executeNowEntities(
            CommandContext<CommandSourceStack> ctx,
            CleanupManager cleanupManager,
            boolean forceBelowThreshold
    ) {
        CleanupManager.EntityCleanupResult result = cleanupManager.executeEntityCleanup(
                ctx.getSource().getServer(),
                forceBelowThreshold
        );
        if (!result.triggered()) {
            String msg = result.totalEligibleBefore() == 0
                    ? "当前没有可清理的普通生物。"
                    : String.format(
                            Locale.ROOT,
                            "当前可统计生物共 %d 只，未达到触发阈值 %d 只（如需强制按比例清理最多的一类，请用 /asahicleaner now entities force）。",
                            result.totalEligibleBefore(),
                            result.threshold()
                    );
            ctx.getSource().sendSuccess(() -> AsahiMessages.prefixed(msg, ChatFormatting.YELLOW), false);
            return 0;
        }
        return result.removedEntities();
    }

    private static int executeNowAll(CommandContext<CommandSourceStack> ctx, CleanupManager cleanupManager) {
        MinecraftServer server = ctx.getSource().getServer();
        CleanupManager.ItemCleanupResult itemRes = cleanupManager.executeItemCleanup(server, true);
        CleanupManager.EntityCleanupResult entityRes = cleanupManager.executeEntityCleanup(server, false);
        if (!entityRes.triggered()) {
            ctx.getSource().sendSuccess(() -> AsahiMessages.prefixed(
                    String.format(
                            Locale.ROOT,
                            "生物检测完成：当前生物 %d/%d 只，无需触发超限清理。",
                            entityRes.totalEligibleBefore(),
                            entityRes.threshold()
                    ),
                    ChatFormatting.GRAY
            ), false);
        }
        return itemRes.removedEntities() + entityRes.removedEntities();
    }

    private static int executeConfigureClearItems(
            CommandContext<CommandSourceStack> ctx,
            CleanupManager cleanupManager,
            int clearTicks,
            Integer tipsTicksOrNull
    ) {
        if (tipsTicksOrNull != null && tipsTicksOrNull >= clearTicks) {
            ctx.getSource().sendFailure(AsahiMessages.prefixed(
                    "参数错误：提醒时间 tipsTicks (" + tipsTicksOrNull + ") 必须小于清理周期 clearTicks (" + clearTicks + ")！",
                    ChatFormatting.RED
            ));
            return 0;
        }

        List<Integer> updatedWarnings;
        if (tipsTicksOrNull == null) {
            List<Integer> validExisting = CleanupScheduleMath.sanitizeWarningTicks(
                    AsahiCleanerConfig.ITEM_WARNING_TICKS.get(),
                    clearTicks
            );
            if (!validExisting.isEmpty()) {
                updatedWarnings = validExisting;
            } else {
                int fallback = CleanupScheduleMath.defaultSingleWarningTicks(clearTicks);
                updatedWarnings = fallback > 0 ? List.of(fallback) : List.of();
            }
        } else if (tipsTicksOrNull == 0) {
            updatedWarnings = List.of();
        } else {
            updatedWarnings = List.of(tipsTicksOrNull);
        }

        AsahiCleanerConfig.ITEM_CLEANER_ENABLED.set(true);
        AsahiCleanerConfig.ITEM_CLEAR_INTERVAL_TICKS.set(clearTicks);
        AsahiCleanerConfig.ITEM_WARNING_TICKS.set(updatedWarnings);
        AsahiCleanerConfig.SPEC.save();

        cleanupManager.resetItemTimer();

        String intervalStr = CleanupScheduleMath.formatDurationTicks(clearTicks);
        String warningsStr = updatedWarnings.isEmpty()
                ? "无提前提醒"
                : updatedWarnings.stream().map(CleanupScheduleMath::formatDurationTicks).reduce((a, b) -> a + " / " + b).orElse("");

        ctx.getSource().sendSuccess(() -> AsahiMessages.prefixed(
                String.format(
                        Locale.ROOT,
                        "已更新掉落物清扫周期为 %d Ticks（%s），提前提醒：%s，并已保存至配置文件。",
                        clearTicks, intervalStr, warningsStr
                ),
                ChatFormatting.GREEN
        ), true);
        return 1;
    }

    private static int executeConfigureClearEntities(
            CommandContext<CommandSourceStack> ctx,
            CleanupManager cleanupManager,
            int executeTicks,
            Integer maxEntitiesOrNull,
            Double removeRatioOrNull
    ) {
        int newMax = maxEntitiesOrNull != null ? maxEntitiesOrNull : AsahiCleanerConfig.ENTITY_MAX_THRESHOLD.get();
        double newRatio = removeRatioOrNull != null ? removeRatioOrNull : AsahiCleanerConfig.ENTITY_REMOVE_RATIO.get();

        AsahiCleanerConfig.ENTITY_CLEANER_ENABLED.set(true);
        AsahiCleanerConfig.ENTITY_CHECK_INTERVAL_TICKS.set(executeTicks);
        AsahiCleanerConfig.ENTITY_MAX_THRESHOLD.set(newMax);
        AsahiCleanerConfig.ENTITY_REMOVE_RATIO.set(newRatio);
        AsahiCleanerConfig.SPEC.save();

        cleanupManager.resetEntityTimer();

        ctx.getSource().sendSuccess(() -> AsahiMessages.prefixed(
                String.format(
                        Locale.ROOT,
                        "已更新生物超限检测周期为 %d Ticks（%s），触发上限：%d 只，清除比例：%.0f%%，并已保存至配置文件。",
                        executeTicks,
                        CleanupScheduleMath.formatDurationTicks(executeTicks),
                        newMax,
                        newRatio * 100.0D
                ),
                ChatFormatting.GREEN
        ), true);
        return 1;
    }

    private static int executeWhitelistList(CommandContext<CommandSourceStack> ctx, ProtectionFilter protectionFilter) {
        WhitelistEntries entries = protectionFilter.getItemWhitelist();
        Set<String> combined = new LinkedHashSet<>(entries.exactIds());
        for (String tag : entries.tagIds()) {
            combined.add("#" + tag);
        }

        if (combined.isEmpty()) {
            ctx.getSource().sendSuccess(() -> AsahiMessages.prefixed("当前掉落物白名单为空。", ChatFormatting.YELLOW), false);
        } else {
            ctx.getSource().sendSuccess(() -> AsahiMessages.prefixed(
                    "当前掉落物白名单（共 " + combined.size() + " 项）：" + String.join(", ", combined),
                    ChatFormatting.AQUA
            ), false);
        }
        return combined.size();
    }

    private static int executeWhitelistAdd(
            CommandContext<CommandSourceStack> ctx,
            ProtectionFilter protectionFilter,
            String rawEntry
    ) {
        String normalized = WhitelistEntries.normalizeEntry(rawEntry);
        if (normalized == null) {
            ctx.getSource().sendFailure(AsahiMessages.prefixed(
                    "格式无效：请输入合法的物品 ID（如 minecraft:diamond）或物品标签（如 #minecraft:shulker_boxes）。",
                    ChatFormatting.RED
            ));
            return 0;
        }

        if (!normalized.startsWith("#")) {
            ResourceLocation itemId = ResourceLocation.tryParse(normalized);
            if (itemId == null || !BuiltInRegistries.ITEM.containsKey(itemId)) {
                ctx.getSource().sendFailure(AsahiMessages.prefixed(
                        "未找到已注册的物品 ID：" + normalized,
                        ChatFormatting.RED
                ));
                return 0;
            }
        }

        List<String> updated = new ArrayList<>();
        for (String existing : AsahiCleanerConfig.ITEM_WHITELIST.get()) {
            String normExisting = WhitelistEntries.normalizeEntry(existing);
            if (normExisting != null) {
                if (normExisting.equals(normalized)) {
                    ctx.getSource().sendFailure(AsahiMessages.prefixed(
                            "该条目已在掉落物白名单中：" + normalized,
                            ChatFormatting.YELLOW
                    ));
                    return 0;
                }
                updated.add(normExisting);
            }
        }
        updated.add(normalized);

        AsahiCleanerConfig.ITEM_WHITELIST.set(updated);
        AsahiCleanerConfig.SPEC.save();
        protectionFilter.reloadFromConfig();

        ctx.getSource().sendSuccess(() -> AsahiMessages.prefixed(
                "已将 " + normalized + " 加入掉落物白名单并保存！",
                ChatFormatting.GREEN
        ), true);
        return 1;
    }

    private static int executeWhitelistRemove(
            CommandContext<CommandSourceStack> ctx,
            ProtectionFilter protectionFilter,
            String rawEntry
    ) {
        String normalized = WhitelistEntries.normalizeEntry(rawEntry);
        if (normalized == null) {
            ctx.getSource().sendFailure(AsahiMessages.prefixed("条目格式无效：" + rawEntry, ChatFormatting.RED));
            return 0;
        }

        List<String> updated = new ArrayList<>();
        boolean removed = false;
        for (String existing : AsahiCleanerConfig.ITEM_WHITELIST.get()) {
            String normExisting = WhitelistEntries.normalizeEntry(existing);
            if (normalized.equals(normExisting)) {
                removed = true;
            } else if (normExisting != null) {
                updated.add(normExisting);
            }
        }

        if (!removed) {
            ctx.getSource().sendFailure(AsahiMessages.prefixed(
                    "白名单中不存在该条目：" + normalized,
                    ChatFormatting.YELLOW
            ));
            return 0;
        }

        AsahiCleanerConfig.ITEM_WHITELIST.set(updated);
        AsahiCleanerConfig.SPEC.save();
        protectionFilter.reloadFromConfig();

        ctx.getSource().sendSuccess(() -> AsahiMessages.prefixed(
                "已从掉落物白名单移除 " + normalized + " 并保存！",
                ChatFormatting.GREEN
        ), true);
        return 1;
    }
}
