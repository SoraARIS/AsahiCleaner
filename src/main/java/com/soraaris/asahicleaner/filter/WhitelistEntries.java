package com.soraaris.asahicleaner.filter;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Pure, testable parser & holder for whitelist entries supporting both exact IDs ("minecraft:diamond")
 * and tag keys prefixed with '#' ("#minecraft:shulker_boxes").
 * Entries without a namespace default to "minecraft:".
 */
public final class WhitelistEntries {

    private static final String DEFAULT_NAMESPACE = "minecraft";

    private final Set<String> exactIds;
    private final Set<String> tagIds;
    private final Set<String> invalidEntries;

    private WhitelistEntries(Set<String> exactIds, Set<String> tagIds, Set<String> invalidEntries) {
        this.exactIds = Collections.unmodifiableSet(exactIds);
        this.tagIds = Collections.unmodifiableSet(tagIds);
        this.invalidEntries = Collections.unmodifiableSet(invalidEntries);
    }

    public static WhitelistEntries empty() {
        return new WhitelistEntries(Set.of(), Set.of(), Set.of());
    }

    public static WhitelistEntries parse(List<? extends String> rawEntries, Consumer<String> invalidConsumer) {
        Objects.requireNonNull(rawEntries, "rawEntries");
        Set<String> ids = new LinkedHashSet<>();
        Set<String> tags = new LinkedHashSet<>();
        Set<String> invalid = new LinkedHashSet<>();

        for (String raw : rawEntries) {
            if (raw == null) {
                continue;
            }
            String trimmed = raw.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            boolean isTag = trimmed.startsWith("#");
            String body = isTag ? trimmed.substring(1).trim() : trimmed;
            String normalized = normalizeResourceId(body);
            if (normalized == null) {
                invalid.add(trimmed);
                if (invalidConsumer != null) {
                    invalidConsumer.accept(trimmed);
                }
                continue;
            }
            if (isTag) {
                tags.add(normalized);
            } else {
                ids.add(normalized);
            }
        }

        return new WhitelistEntries(ids, tags, invalid);
    }

    /**
     * Normalizes an ID or tag body (without leading '#') to "namespace:path",
     * returning null if invalid according to Minecraft ResourceLocation character rules.
     */
    public static String normalizeResourceId(String rawBody) {
        if (rawBody == null) {
            return null;
        }
        String lower = rawBody.trim().toLowerCase(Locale.ROOT);
        if (lower.isEmpty()) {
            return null;
        }

        String namespace;
        String path;
        int colonIdx = lower.indexOf(':');
        if (colonIdx < 0) {
            namespace = DEFAULT_NAMESPACE;
            path = lower;
        } else {
            if (lower.indexOf(':', colonIdx + 1) >= 0) {
                return null;
            }
            namespace = lower.substring(0, colonIdx);
            path = lower.substring(colonIdx + 1);
        }

        if (namespace.isEmpty() || path.isEmpty()) {
            return null;
        }
        if (!isValidNamespace(namespace) || !isValidPath(path)) {
            return null;
        }
        return namespace + ":" + path;
    }

    /**
     * Normalizes a user-supplied entry (either "namespace:id", "id", or "#namespace:tag").
     * Preserves leading '#' for tags. Returns null if invalid.
     */
    public static String normalizeEntry(String rawEntry) {
        if (rawEntry == null) {
            return null;
        }
        String trimmed = rawEntry.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        boolean isTag = trimmed.startsWith("#");
        String body = isTag ? trimmed.substring(1).trim() : trimmed;
        String normalizedId = normalizeResourceId(body);
        if (normalizedId == null) {
            return null;
        }
        return isTag ? "#" + normalizedId : normalizedId;
    }

    public boolean matchesId(String resourceId) {
        if (resourceId == null) {
            return false;
        }
        return exactIds.contains(resourceId.toLowerCase(Locale.ROOT));
    }

    public Set<String> exactIds() {
        return exactIds;
    }

    public Set<String> tagIds() {
        return tagIds;
    }

    public Set<String> invalidEntries() {
        return invalidEntries;
    }

    private static boolean isValidNamespace(String namespace) {
        for (int i = 0; i < namespace.length(); i++) {
            char c = namespace.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '_' || c == '-' || c == '.';
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidPath(String path) {
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '_' || c == '-' || c == '.' || c == '/';
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}
