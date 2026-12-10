package com.soraaris.asahicleaner.util;

import java.util.Locale;
import java.util.Map;

/**
 * Pure Java template placeholder substitution and '&' Minecraft color/format code translator.
 */
public final class MessageTemplates {

    private static final String VALID_FORMAT_CODES = "0123456789abcdefklmnor";

    private MessageTemplates() {
    }

    /**
     * Translates '&' color/style codes (e.g. "&6&lHello &aWorld") into Minecraft '§' formatting codes.
     * Supports "&&" followed by a valid format char to escape a literal '&' (e.g. "&&a" -> "&a"),
     * and leaves standalone '&' (e.g. "A & B") untouched.
     */
    public static String translateColorCodes(String input) {
        if (input == null || input.isEmpty() || input.indexOf('&') < 0) {
            return safe(input);
        }
        StringBuilder sb = new StringBuilder(input.length());
        int len = input.length();
        for (int i = 0; i < len; i++) {
            char c = input.charAt(i);
            if (c == '&' && i + 1 < len) {
                char next = input.charAt(i + 1);
                if (next == '&' && i + 2 < len && isFormatCode(input.charAt(i + 2))) {
                    // Escaped "&&a" -> literal "&a"
                    sb.append('&');
                    i++; // skip second '&', loop will process format char literally next iteration
                    continue;
                }
                char lowerNext = Character.toLowerCase(next);
                if (VALID_FORMAT_CODES.indexOf(lowerNext) >= 0) {
                    sb.append('\u00A7').append(lowerNext);
                    i++;
                    continue;
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }

    public static String applyPlaceholders(String template, Map<String, String> placeholders) {
        String result = safe(template);
        if (placeholders == null || placeholders.isEmpty() || result.isEmpty()) {
            return result;
        }
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            String key = entry.getKey();
            if (key != null && !key.isEmpty()) {
                result = result.replace("{" + key + "}", safe(entry.getValue()));
            }
        }
        return result;
    }

    public static String formatItemWarning(String template, String formattedTime) {
        return applyPlaceholders(template, Map.of("time", safe(formattedTime)));
    }

    public static String formatItemCleared(
            String template,
            int removedEntities,
            int removedItemPieces,
            int protectedEntities,
            int storedPieces,
            int currentTrashStacks
    ) {
        return applyPlaceholders(template, Map.of(
                "count", Integer.toString(removedEntities),
                "items", Integer.toString(removedItemPieces),
                "protected", Integer.toString(protectedEntities),
                "stored", Integer.toString(storedPieces),
                "stacks", Integer.toString(currentTrashStacks)
        ));
    }

    public static String formatTrashWarning(String template, String formattedTime, int occupiedStacks, int totalPieces) {
        return applyPlaceholders(template, Map.of(
                "time", safe(formattedTime),
                "stacks", Integer.toString(occupiedStacks),
                "items", Integer.toString(totalPieces)
        ));
    }

    public static String formatTrashEmptied(String template, int clearedStacks, int clearedItemPieces) {
        return applyPlaceholders(template, Map.of(
                "stacks", Integer.toString(clearedStacks),
                "items", Integer.toString(clearedItemPieces)
        ));
    }

    public static String formatEntityCleared(String template, int totalCount, int removedCount, String entityName) {
        return applyPlaceholders(template, Map.of(
                "total", Integer.toString(totalCount),
                "count", Integer.toString(removedCount),
                "entity", entityName == null ? "Unknown" : entityName
        ));
    }

    private static boolean isFormatCode(char c) {
        return VALID_FORMAT_CODES.indexOf(Character.toLowerCase(c)) >= 0;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
