package com.soraaris.asahicleaner.util;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

/**
 * Pure Java selector that picks an announcement template from a configured list of messages.
 * Supports non-repeating random selection (when pool has >= 2 messages) as well as sequential round-robin.
 */
public final class AnnouncementSelector {

    private final Map<String, Integer> lastIndexByCategory = new ConcurrentHashMap<>();
    private final RandomGenerator random;

    public AnnouncementSelector() {
        this(null);
    }

    public AnnouncementSelector(RandomGenerator customRandom) {
        this.random = customRandom;
    }

    /**
     * Picks the next non-blank template from {@code pool} for {@code categoryKey}.
     * Returns {@link Optional#empty()} if the pool is null or contains no non-blank strings (muted).
     */
    public Optional<String> select(String categoryKey, List<? extends String> pool, boolean randomMode) {
        Objects.requireNonNull(categoryKey, "categoryKey");
        if (pool == null || pool.isEmpty()) {
            return Optional.empty();
        }
        List<String> valid = pool.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        if (valid.isEmpty()) {
            return Optional.empty();
        }
        if (valid.size() == 1) {
            lastIndexByCategory.put(categoryKey, 0);
            return Optional.of(valid.get(0));
        }

        Integer prev = lastIndexByCategory.get(categoryKey);
        int chosenIndex;
        if (randomMode) {
            RandomGenerator rng = this.random != null ? this.random : ThreadLocalRandom.current();
            if (prev == null || prev < 0 || prev >= valid.size()) {
                chosenIndex = rng.nextInt(valid.size());
            } else {
                // Pick uniformly among all indices EXCEPT prev to prevent back-to-back duplicate lines
                int offset = 1 + rng.nextInt(valid.size() - 1);
                chosenIndex = (prev + offset) % valid.size();
            }
        } else {
            chosenIndex = (prev == null || prev < 0) ? 0 : (prev + 1) % valid.size();
        }

        lastIndexByCategory.put(categoryKey, chosenIndex);
        return Optional.of(valid.get(chosenIndex));
    }

    public void reset() {
        lastIndexByCategory.clear();
    }
}
