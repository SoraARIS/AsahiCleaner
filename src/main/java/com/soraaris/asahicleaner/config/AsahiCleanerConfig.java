package com.soraaris.asahicleaner.config;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

/**
 * Common configuration for Asahi Cleaner (works in both Singleplayer and Dedicated Server).
 * Stored at config/asahicleaner-common.toml.
 */
public final class AsahiCleanerConfig {

    public static final ModConfigSpec SPEC;

    // ==================== General ====================
    public static final ModConfigSpec.ConfigValue<String> MESSAGE_PREFIX;
    public static final ModConfigSpec.IntValue COMMAND_PERMISSION_LEVEL;
    public static final ModConfigSpec.BooleanValue ALLOW_SINGLEPLAYER_WITHOUT_CHEATS;

    // ==================== Item Cleaner ====================
    public static final ModConfigSpec.BooleanValue ITEM_CLEANER_ENABLED;
    public static final ModConfigSpec.IntValue ITEM_CLEAR_INTERVAL_TICKS;
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> ITEM_WARNING_TICKS;
    public static final ModConfigSpec.BooleanValue BROADCAST_ZERO_ITEM_CLEANUP;

    // Item Protections
    public static final ModConfigSpec.IntValue MIN_ITEM_AGE_TICKS;
    public static final ModConfigSpec.BooleanValue PROTECT_NAMED_ITEMS;
    public static final ModConfigSpec.BooleanValue PROTECT_SHULKER_BOXES;
    public static final ModConfigSpec.BooleanValue PROTECT_UNBREAKABLE_AND_FIREPROOF;
    public static final ModConfigSpec.BooleanValue PROTECT_UNLIMITED_LIFETIME_ITEMS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ITEM_WHITELIST;

    // ==================== Trash Bin (3-Hour Temporary Storage) ====================
    public static final ModConfigSpec.BooleanValue TRASH_BIN_ENABLED;
    public static final ModConfigSpec.IntValue TRASH_EMPTY_INTERVAL_TICKS;
    public static final ModConfigSpec.ConfigValue<List<? extends Integer>> TRASH_WARNING_TICKS;
    public static final ModConfigSpec.IntValue TRASH_MAX_PAGES;
    public static final ModConfigSpec.IntValue TRASH_OPEN_PERMISSION_LEVEL;
    public static final ModConfigSpec.BooleanValue TRASH_ALLOW_PLAYER_DEPOSIT;
    public static final ModConfigSpec.BooleanValue BROADCAST_ZERO_TRASH_EMPTY;
    public static final ModConfigSpec.ConfigValue<String> TRASH_GUI_TITLE;

    // ==================== Entity Cleaner ====================
    public static final ModConfigSpec.BooleanValue ENTITY_CLEANER_ENABLED;
    public static final ModConfigSpec.IntValue ENTITY_CHECK_INTERVAL_TICKS;
    public static final ModConfigSpec.IntValue ENTITY_MAX_THRESHOLD;
    public static final ModConfigSpec.DoubleValue ENTITY_REMOVE_RATIO;

    // Entity Protections
    public static final ModConfigSpec.BooleanValue PROTECT_NAMED_ENTITIES;
    public static final ModConfigSpec.BooleanValue PROTECT_TAMED_ENTITIES;
    public static final ModConfigSpec.BooleanValue PROTECT_LEASHED_ENTITIES;
    public static final ModConfigSpec.BooleanValue PROTECT_PERSISTENCE_REQUIRED_ENTITIES;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ENTITY_WHITELIST;

    // ==================== Customizable & Random Announcement Pools ====================
    public static final ModConfigSpec.BooleanValue RANDOM_ANNOUNCEMENTS;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MSG_POOL_ITEM_WARNING;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MSG_POOL_ITEM_CLEARED;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MSG_POOL_ITEM_CLEARED_NO_TRASH;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MSG_POOL_TRASH_WARNING;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MSG_POOL_TRASH_EMPTIED;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> MSG_POOL_ENTITY_CLEARED;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();

        builder.comment(
                "Asahi Cleaner Configuration / Asahi Cleaner 配置文件",
                "Named after Ogura Asahi (小仓朝日). Works in both Singleplayer and Dedicated Servers.",
                "20 Ticks = 1 Second | 6000 Ticks = 5 Minutes | 216000 Ticks = 3 Hours."
        ).push("general");

        MESSAGE_PREFIX = builder
                .comment(
                        "Prefix shown before broadcast messages. Supports '&' color codes (e.g. '&6&l[Asahi Cleaner]&r').",
                        "全服广播消息前缀，支持 '&' 颜色格式代码（设为空字符串可隐藏前缀）。"
                )
                .define("messagePrefix", "&6&l[Asahi Cleaner]&r");

        COMMAND_PERMISSION_LEVEL = builder
                .comment("Required OP permission level for /asahicleaner admin subcommands (0-4). / 管理员子指令所需的 OP 权限等级。")
                .defineInRange("commandPermissionLevel", 2, 0, 4);

        ALLOW_SINGLEPLAYER_WITHOUT_CHEATS = builder
                .comment("Allow the local host player in Singleplayer to use /asahicleaner admin commands even if cheats are disabled. / 单人模式下即使未开启作弊也允许房主使用管理指令。")
                .define("allowSingleplayerWithoutCheats", true);

        builder.pop();

        // -------------------- Item Cleaner --------------------
        builder.comment(
                "Periodic Dropped Item Cleanup Settings / 掉落物定时清理设置"
        ).push("itemCleaner");

        ITEM_CLEANER_ENABLED = builder
                .comment("Enable automatic periodic cleanup of dropped item entities. / 是否启用掉落物自动定时清理。")
                .define("enabled", true);

        ITEM_CLEAR_INTERVAL_TICKS = builder
                .comment("Interval in ticks between dropped item cleanups. Default: 6000 (5 minutes). / 掉落物清理周期（单位：Tick，默认 6000 即 5 分钟）。")
                .defineInRange("clearIntervalTicks", 6000, 20, Integer.MAX_VALUE);

        ITEM_WARNING_TICKS = builder
                .comment(
                        "List of ticks before cleanup to broadcast countdown warnings to all players.",
                        "Default: [1200, 200, 60] (60s, 10s, 3s before cleanup). Any value >= clearIntervalTicks is ignored.",
                        "清理前广播倒计时提醒的时间节点（单位：Tick）。默认提前 60秒(1200)、10秒(200)、3秒(60) 提醒；设为空列表 [] 可关闭提前提醒。"
                )
                .defineListAllowEmpty(
                        "warningTicks",
                        List.of(1200, 200, 60),
                        () -> 200,
                        obj -> obj instanceof Integer value && value > 0
                );

        BROADCAST_ZERO_ITEM_CLEANUP = builder
                .comment("Whether to still broadcast the completion message when 0 items were removed. / 当本次清理数量为 0 时是否仍然发送清理完成广播。")
                .define("broadcastWhenZeroRemoved", true);

        MIN_ITEM_AGE_TICKS = builder
                .comment(
                        "Minimum age in ticks an item must exist on the ground before it can be cleaned.",
                        "Default: 100 (5 seconds) so freshly dropped items are never instantly wiped.",
                        "刚掉落保护时长（单位：Tick）。存在时间小于该值的掉落物不会被本次清理（默认 100 Tick 即 5 秒，设为 0 关闭）。"
                )
                .defineInRange("minItemAgeTicks", 100, 0, 72000);

        PROTECT_NAMED_ITEMS = builder
                .comment("Protect items that have a custom name (e.g., renamed on an anvil). / 保护带有自定义名称（如铁砧改名）的物品。")
                .define("protectNamedItems", true);

        PROTECT_SHULKER_BOXES = builder
                .comment("Protect all Shulker Boxes from being cleaned. / 保护所有潜影盒不被清理。")
                .define("protectShulkerBoxes", true);

        PROTECT_UNBREAKABLE_AND_FIREPROOF = builder
                .comment("Protect fire-resistant items (e.g., Netherite gear / Ancient Debris) or items with the Unbreakable component. / 保护防火抗火物品（如下界合金装备/远古残骸）及带有无法破坏属性的物品。")
                .define("protectFireproofOrUnbreakableItems", false);

        PROTECT_UNLIMITED_LIFETIME_ITEMS = builder
                .comment("Protect special showcase/map items with unlimited lifetime (age == -32768). / 保护无限寿命（如商店展示物、地图装饰物）的特殊掉落物实体。")
                .define("protectUnlimitedLifetimeItems", true);

        ITEM_WHITELIST = builder
                .comment(
                        "Item whitelist: matching items will NEVER be cleaned.",
                        "Supports exact item IDs (e.g., 'minecraft:nether_star') and item tags prefixed with '#' (e.g., '#c:shulker_boxes').",
                        "掉落物白名单：支持物品注册名（如 'minecraft:nether_star'）以及 '#' 开头的物品标签。"
                )
                .defineListAllowEmpty(
                        "whitelist",
                        List.of(
                                "minecraft:nether_star",
                                "minecraft:totem_of_undying",
                                "minecraft:dragon_egg",
                                "minecraft:elytra",
                                "minecraft:heavy_core"
                        ),
                        () -> "minecraft:diamond",
                        obj -> obj instanceof String s && !s.isBlank()
                );

        builder.pop();

        // -------------------- Trash Bin --------------------
        builder.comment(
                "Temporary Trash Bin Settings / 公共临时垃圾桶设置",
                "Cleaned dropped items are temporarily stored here so players can recover accidentally lost items via '/asahicleaner trash',",
                "and the trash bin is automatically emptied on a regular schedule (default: every 3 hours = 216000 ticks)."
        ).push("trashBin");

        TRASH_BIN_ENABLED = builder
                .comment("Store cleaned dropped items into the temporary trash bin instead of deleting them immediately. / 是否启用临时垃圾桶（开启后被扫除的掉落物会暂存入垃圾桶）。")
                .define("enabled", true);

        TRASH_EMPTY_INTERVAL_TICKS = builder
                .comment("Interval in ticks between automatic trash bin emptyings. Default: 216000 (3 hours). / 自动倒垃圾桶的周期（单位：Tick，默认 216000 即 3 小时）。")
                .defineInRange("emptyIntervalTicks", 216000, 200, Integer.MAX_VALUE);

        TRASH_WARNING_TICKS = builder
                .comment(
                        "Countdown warning ticks before the trash bin is permanently emptied.",
                        "Default: [6000, 1200, 200] (5 minutes, 60 seconds, 10 seconds before emptying).",
                        "倒垃圾桶前的预告时间节点（单位：Tick）。默认提前 5分钟(6000)、60秒(1200)、10秒(200) 发送全服公告。"
                )
                .defineListAllowEmpty(
                        "warningTicks",
                        List.of(6000, 1200, 200),
                        () -> 1200,
                        obj -> obj instanceof Integer value && value > 0
                );

        TRASH_MAX_PAGES = builder
                .comment(
                        "Maximum number of pages in the trash bin (45 item slots per page). Default: 20 pages (900 stacks).",
                        "When completely full, oldest slots are overwritten first (FIFO) to prevent memory overflow.",
                        "垃圾桶最大页数（每页 45 格，默认 20 页共 900 组容量；装满后自动按先进先出覆盖最旧物品，防止内存溢出）。"
                )
                .defineInRange("maxPages", 20, 1, 200);

        TRASH_OPEN_PERMISSION_LEVEL = builder
                .comment("Required permission level to open the trash bin with '/asahicleaner trash' (0 = all players, 2 = OP only). / 打开垃圾桶界面所需的权限等级（默认 0，所有普通玩家均可打开认领失物）。")
                .defineInRange("openPermissionLevel", 0, 0, 4);

        TRASH_ALLOW_PLAYER_DEPOSIT = builder
                .comment("Allow players to manually place/shift-click unwanted items from their inventory into the trash bin GUI. / 是否允许玩家手动把背包里不要的垃圾物品丢进垃圾桶界面。")
                .define("allowPlayerDeposit", true);

        BROADCAST_ZERO_TRASH_EMPTY = builder
                .comment("Whether to still broadcast the trash-emptied announcement even if the trash bin was already empty. / 垃圾桶本身为空时到点倒垃圾是否仍然发送全服公告。")
                .define("broadcastWhenEmpty", true);

        TRASH_GUI_TITLE = builder
                .comment("Title pattern of the Trash Bin chest GUI. Placeholders: {page}, {max_pages}. / 垃圾桶箱子界面标题模板。")
                .define("guiTitle", "朝日的临时垃圾桶 (第 {page}/{max_pages} 页)");

        builder.pop();

        // -------------------- Entity Cleaner --------------------
        builder.comment(
                "Excess Living Entity Cleanup Settings / 生物超限按比例清理设置",
                "Players, Armor Stands, and Bosses are ALWAYS excluded from counting and removal."
        ).push("entityCleaner");

        ENTITY_CLEANER_ENABLED = builder
                .comment("Enable periodic check and proportional removal of overcrowded living entities. / 是否启用生物超限自动按比例清理。")
                .define("enabled", true);

        ENTITY_CHECK_INTERVAL_TICKS = builder
                .comment("Interval in ticks between living entity count checks. Default: 6000 (5 minutes). / 生物总数检测周期（单位：Tick，默认 6000 即 5 分钟）。")
                .defineInRange("executeIntervalTicks", 6000, 20, Integer.MAX_VALUE);

        ENTITY_MAX_THRESHOLD = builder
                .comment("Trigger cleanup when total eligible living entities across all loaded dimensions reach this limit. Default: 3000. / 全维度可清理生物总数达到该阈值时触发清理（默认 3000）。")
                .defineInRange("maxEntities", 3000, 1, Integer.MAX_VALUE);

        ENTITY_REMOVE_RATIO = builder
                .comment("Ratio (0.01 - 1.0) of the MOST populated entity type to remove when triggered. Default: 0.8 (80%). / 触发超限清理时，对当前数量最多的那类生物执行清除的比例（默认 0.8 即 80%）。")
                .defineInRange("removeRatio", 0.8D, 0.01D, 1.0D);

        PROTECT_NAMED_ENTITIES = builder
                .comment("Protect living entities with a custom name (e.g., Name Tag). / 保护带有自定义名称（命名牌）的生物。")
                .define("protectNamedEntities", true);

        PROTECT_TAMED_ENTITIES = builder
                .comment("Protect tamed pets and mounts (wolves, cats, parrots, horses, etc.). / 保护已驯服的宠物与坐骑。")
                .define("protectTamedEntities", true);

        PROTECT_LEASHED_ENTITIES = builder
                .comment("Protect leashed mobs. / 保护拴绳拴住的生物。")
                .define("protectLeashedEntities", true);

        PROTECT_PERSISTENCE_REQUIRED_ENTITIES = builder
                .comment("Protect mobs marked with PersistenceRequired (e.g. mobs holding picked-up items). Disabled by default because item-holding zombies can cause lag. / 是否保护带有 PersistenceRequired 标签的生物（默认关闭，避免捡起物品的僵尸堆积卡服）。")
                .define("protectPersistenceRequired", false);

        ENTITY_WHITELIST = builder
                .comment(
                        "Entity whitelist: matching living entities are excluded from both threshold counting and removal.",
                        "Supports exact entity IDs (e.g., 'minecraft:villager') and entity tags prefixed with '#' (e.g., '#c:bosses').",
                        "生物白名单：支持实体 ID 或 '#' 开头的实体标签。匹配的生物既不计入超限统计，也不会被清理。"
                )
                .defineListAllowEmpty(
                        "whitelist",
                        List.of(
                                "minecraft:villager",
                                "minecraft:wandering_trader",
                                "minecraft:iron_golem",
                                "minecraft:snow_golem",
                                "minecraft:allay",
                                "minecraft:sniffer"
                        ),
                        () -> "minecraft:villager",
                        obj -> obj instanceof String s && !s.isBlank()
                );

        builder.pop();

        // -------------------- Customizable & Random Announcements --------------------
        builder.comment(
                "Customizable & Random Broadcast Announcement Pools / 自定义与随机广播公告池",
                "Each event accepts a list of 1 or more message templates:",
                "  - Put 1 line if you want a fixed announcement.",
                "  - Put multiple lines to randomly pick one (or cycle sequentially if randomSelection = false)!",
                "  - Put an empty list [] to mute announcements for that specific event.",
                "Supports '&' Minecraft color/style codes (&0-&9, &a-&f, &l bold, &o italic, &n underline, &r reset).",
                "Available placeholders:",
                "  - itemWarningMessages  : {time} = remaining time",
                "  - itemClearedMessages  : {count} = swept item entities, {items} = total item pieces, {protected} = protected items, {stored} = items stored into trash bin, {stacks} = current stacks in trash bin",
                "  - itemClearedNoTrashMessages: same placeholders as itemClearedMessages, used instead when the trash bin is disabled",
                "  - trashWarningMessages : {time} = remaining time before emptying, {stacks} = current occupied slots in trash bin, {items} = total item pieces in trash bin",
                "  - trashEmptiedMessages : {stacks} = cleared stacks, {items} = permanently destroyed item pieces",
                "  - entityClearedMessages: {total} = eligible mobs before cleanup, {count} = removed count, {entity} = mob name"
        ).push("announcements");

        RANDOM_ANNOUNCEMENTS = builder
                .comment("Pick randomly from each message pool (avoiding immediate repeat when pool size >= 2). If false, cycles in order. / 是否从公告列表中随机抽取（关闭则按列表顺序轮播）。")
                .define("randomSelection", true);

        MSG_POOL_ITEM_WARNING = builder
                .comment("Countdown announcements before sweeping dropped items. / 掉落物清扫前的倒计时预告文本池。")
                .defineListAllowEmpty(
                        "itemWarningMessages",
                        List.of(
                                "&e朝日提醒您：距离地面掉落物例行清扫还有 &6{time}&e，请留意脚下的贵重物品哦！",
                                "&e女仆清扫时间快到啦！还有 &6{time}&e 开始整理地面，被扫走的物品可输入 &b/asahicleaner trash &e找回~",
                                "&e请注意，&6{time}&e 后将开始打扫各个维度的地面掉落物，请及时拾取重要物品！"
                        ),
                        () -> "&e距离地面掉落物清扫还有 &6{time}&e！",
                        obj -> obj instanceof String s && !s.isBlank()
                );

        MSG_POOL_ITEM_CLEARED = builder
                .comment("Announcements after dropped items are swept (and placed into the trash bin). / 掉落物清扫完成（暂存入垃圾桶）后的公告文本池。")
                .defineListAllowEmpty(
                        "itemClearedMessages",
                        List.of(
                                "&a地面清扫完成！本次共整理了 &f{count}&a 处掉落物（共 &f{items}&a 件已暂存入垃圾桶，保护跳过 &f{protected}&a 处）。输入 &b/asahicleaner trash &a可领回失物~",
                                "&a呼~ 打扫干净啦！&f{count}&a 处散落物品已为您收纳进临时垃圾桶（当前桶内共 &f{stacks}&a 格），误丢物品记得及时去翻翻看哦！",
                                "&a例行整理结束：共收走 &f{count}&a 处地面物品（已保护 &f{protected}&a 处重要物品），需要找回请使用 &b/asahicleaner trash&a。"
                        ),
                        () -> "&a本次共清扫 &f{count}&a 处掉落物并存入垃圾桶。",
                        obj -> obj instanceof String s && !s.isBlank()
                );

        MSG_POOL_ITEM_CLEARED_NO_TRASH = builder
                .comment("Announcements after dropped items are swept while the trash bin is DISABLED (items are deleted directly). / 关闭垃圾桶时（掉落物直接删除）使用的清扫完成公告文本池。")
                .defineListAllowEmpty(
                        "itemClearedNoTrashMessages",
                        List.of(
                                "&a地面清扫完成！本次共清理了 &f{count}&a 处掉落物（共 &f{items}&a 件，保护跳过 &f{protected}&a 处）。",
                                "&a呼~ 打扫干净啦！共清理 &f{count}&a 处散落物品，世界又恢复整洁了~"
                        ),
                        () -> "&a本次共清扫 &f{count}&a 处掉落物。",
                        obj -> obj instanceof String s && !s.isBlank()
                );

        MSG_POOL_TRASH_WARNING = builder
                .comment("Countdown announcements before emptying the temporary trash bin. / 准备倾倒清空垃圾桶前的倒计时预告文本池。")
                .defineListAllowEmpty(
                        "trashWarningMessages",
                        List.of(
                                "&c[倒垃圾预告] &e临时垃圾桶将在 &6{time}&e 后彻底倾倒清空（当前桶内有 &f{stacks}&e 格物品），若有遗落物品请尽快用 &b/asahicleaner trash &e取回！",
                                "&c[倒垃圾预告] &e朝日准备在 &6{time}&e 后去倒垃圾桶啦！桶里的 &f{items}&e 件暂存物品即将永久销毁，最后确认一下有没有误丢的宝贝吧~",
                                "&c[倒垃圾预告] &e距离垃圾桶定时清空仅剩 &6{time}&e！需要抢救失物的玩家请立即输入 &b/asahicleaner trash&e。"
                        ),
                        () -> "&e垃圾桶将在 &6{time}&e 后彻底清空！",
                        obj -> obj instanceof String s && !s.isBlank()
                );

        MSG_POOL_TRASH_EMPTIED = builder
                .comment("Announcements after the temporary trash bin has been permanently emptied. / 垃圾桶彻底倾倒清空完成后的公告文本池。")
                .defineListAllowEmpty(
                        "trashEmptiedMessages",
                        List.of(
                                "&b垃圾桶倾倒完毕！本次共彻底销毁了 &f{stacks}&b 格（总计 &f{items}&b 件）无人认领的暂存物品，空间已焕然一新~",
                                "&b例行倒垃圾完成！&f{items}&b 件过期暂存物品已全部清理干净，感谢大家维护整洁的世界！",
                                "&b呼，把积攒的 &f{stacks}&b 格垃圾全部倒掉啦！新一轮临时收纳已就绪~"
                        ),
                        () -> "&b垃圾桶已清空，共销毁 &f{stacks}&b 格（&f{items}&b 件）物品。",
                        obj -> obj instanceof String s && !s.isBlank()
                );

        MSG_POOL_ENTITY_CLEARED = builder
                .comment("Announcements after overcrowded living entities are trimmed. / 生物密度超限按比例清理后的公告文本池。")
                .defineListAllowEmpty(
                        "entityClearedMessages",
                        List.of(
                                "&b生物密度过高（达 &f{total}&b 只），朝日已按比例疏散了 &f{count}&b 只数量最多的 &e[{entity}]&b。",
                                "&b为维持世界流畅运行（当前统计生物 &f{total}&b 只），已清理 &f{count}&b 只最拥挤的 &e[{entity}]&b！"
                        ),
                        () -> "&b生物超限（{total} 只），已清理 {count} 只 [{entity}]。",
                        obj -> obj instanceof String s && !s.isBlank()
                );

        builder.pop();

        SPEC = builder.build();
    }

    private AsahiCleanerConfig() {
    }
}
