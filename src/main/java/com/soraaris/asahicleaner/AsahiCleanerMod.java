package com.soraaris.asahicleaner;

import com.mojang.logging.LogUtils;
import com.soraaris.asahicleaner.command.AsahiCleanerCommands;
import com.soraaris.asahicleaner.config.AsahiCleanerConfig;
import com.soraaris.asahicleaner.filter.ProtectionFilter;
import com.soraaris.asahicleaner.scheduler.CleanupManager;
import com.soraaris.asahicleaner.trash.TrashBinManager;
import com.soraaris.asahicleaner.util.AnnouncementSelector;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/**
 * Main entrypoint for Asahi Cleaner (Minecraft 1.21.1 NeoForge).
 * Named after Ogura Asahi (小仓朝日). Runs seamlessly in both Singleplayer (Integrated Server)
 * and Dedicated Server environments.
 */
@Mod(AsahiCleanerMod.MOD_ID)
public final class AsahiCleanerMod {

    public static final String MOD_ID = "asahicleaner";
    private static final Logger LOGGER = LogUtils.getLogger();

    private final ProtectionFilter protectionFilter;
    private final TrashBinManager trashBinManager;
    private final AnnouncementSelector announcementSelector;
    private final CleanupManager cleanupManager;

    public AsahiCleanerMod(IEventBus modEventBus, ModContainer modContainer) {
        this.protectionFilter = new ProtectionFilter(LOGGER);
        this.trashBinManager = new TrashBinManager(LOGGER);
        this.announcementSelector = new AnnouncementSelector();
        this.cleanupManager = new CleanupManager(
                this.protectionFilter,
                this.trashBinManager,
                this.announcementSelector,
                LOGGER
        );

        // Register COMMON config (config/asahicleaner-common.toml) for both Singleplayer and Dedicated Server
        modContainer.registerConfig(ModConfig.Type.COMMON, AsahiCleanerConfig.SPEC);

        // Reload whitelist caches whenever config is loaded or edited on disk
        modEventBus.addListener(this::onConfigLoading);
        modEventBus.addListener(this::onConfigReloading);

        // Register server lifecycle, tick, and command listeners (active on both IntegratedServer & DedicatedServer)
        IEventBus gameBus = NeoForge.EVENT_BUS;
        gameBus.addListener(this::onServerStarting);
        gameBus.addListener(this::onServerStopped);
        gameBus.addListener(this::onServerTickPost);
        gameBus.addListener(this::onRegisterCommands);

        LOGGER.info("[Asahi Cleaner] Initialized for Singleplayer and Server environments.");
    }

    private void onConfigLoading(ModConfigEvent.Loading event) {
        if (event.getConfig().getSpec() == AsahiCleanerConfig.SPEC) {
            protectionFilter.reloadFromConfig();
            announcementSelector.reset();
        }
    }

    private void onConfigReloading(ModConfigEvent.Reloading event) {
        if (event.getConfig().getSpec() == AsahiCleanerConfig.SPEC) {
            protectionFilter.reloadFromConfig();
            announcementSelector.reset();
            LOGGER.info("[Asahi Cleaner] Configuration reloaded.");
        }
    }

    private void onServerStarting(ServerStartingEvent event) {
        protectionFilter.reloadFromConfig();
        cleanupManager.onServerStarting(event.getServer());
    }

    /**
     * Detach only AFTER the server stopped: the world save (which persists the trash bin) runs after
     * ServerStoppingEvent, so clearing state there would wipe the trash bin before it is written to disk.
     */
    private void onServerStopped(ServerStoppedEvent event) {
        cleanupManager.onServerStopped();
    }

    private void onServerTickPost(ServerTickEvent.Post event) {
        cleanupManager.onServerTick(event.getServer());
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        AsahiCleanerCommands.register(event.getDispatcher(), cleanupManager, protectionFilter);
    }
}
