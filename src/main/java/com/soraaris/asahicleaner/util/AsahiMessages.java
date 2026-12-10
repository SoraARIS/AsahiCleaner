package com.soraaris.asahicleaner.util;

import com.soraaris.asahicleaner.config.AsahiCleanerConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;

/**
 * Formats server-side literal chat components (supporting '&' color codes) so clients without extra lang files
 * always render styled messages cleanly.
 */
public final class AsahiMessages {

    private AsahiMessages() {
    }

    public static MutableComponent prefixed(String message, ChatFormatting defaultBodyColor) {
        String rawPrefix = AsahiCleanerConfig.MESSAGE_PREFIX.get();
        MutableComponent root = Component.empty();
        if (rawPrefix != null && !rawPrefix.isBlank()) {
            String coloredPrefix = MessageTemplates.translateColorCodes(rawPrefix.trim());
            if (coloredPrefix.indexOf('\u00A7') >= 0) {
                root.append(Component.literal(coloredPrefix + " "));
            } else {
                root.append(Component.literal(coloredPrefix + " ").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
            }
        }

        // '&' codes inside the body override the default color; '&r' resets back to the default body color
        String coloredBody = MessageTemplates.translateColorCodes(message == null ? "" : message);
        root.append(Component.literal(coloredBody).withStyle(defaultBodyColor));
        return root;
    }

    public static void broadcast(MinecraftServer server, String message, ChatFormatting defaultBodyColor) {
        if (server == null || message == null || message.isBlank()) {
            return;
        }
        server.getPlayerList().broadcastSystemMessage(prefixed(message, defaultBodyColor), false);
    }
}
