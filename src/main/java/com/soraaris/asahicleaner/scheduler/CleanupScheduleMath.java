package com.soraaris.asahicleaner.scheduler;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure scheduling, countdown formatting, and proportional entity selection utilities.
 */
public final class CleanupScheduleMath {

    public static final int TICKS_PER_SECOND = 20;

    private CleanupScheduleMath() {
    }

    /**
     * Filters warning tick thresholds so only positive values strictly smaller than {@code clearIntervalTicks}
     * remain, sorted in descending order and deduplicated.
     */
    public static List<Integer> sanitizeWarningTicks(Collection<? extends Integer> rawWarnings, int clearIntervalTicks) {
        if (rawWarnings == null || rawWarnings.isEmpty() || clearIntervalTicks <= 1) {
            return List.of();
        }
        return rawWarnings.stream()
                .filter(Objects::nonNull)
                .map(Integer::intValue)
                .filter(ticks -> ticks > 0 && ticks < clearIntervalTicks)
                .distinct()
                .sorted(Comparator.reverseOrder())
                .toList();
    }

    /**
     * Computes default warning ticks (10% of clearTicks, minimum 1 tick) when omitted in clearItems command.
     */
    public static int defaultSingleWarningTicks(int clearIntervalTicks) {
        if (clearIntervalTicks <= 1) {
            return 0;
        }
        return Math.max(1, clearIntervalTicks / 10);
    }

    /**
     * Formats a tick duration into concise human-readable Chinese text (assuming 20 ticks = 1 second).
     */
    public static String formatDurationTicks(int ticks) {
        if (ticks <= 0) {
            return "0秒";
        }
        if (ticks < TICKS_PER_SECOND) {
            return ticks + " Ticks";
        }
        int totalSeconds = ticks / TICKS_PER_SECOND;
        if (totalSeconds <= 60) {
            return totalSeconds + "秒";
        }
        if (totalSeconds < 3600) {
            int minutes = totalSeconds / 60;
            int remainingSeconds = totalSeconds % 60;
            if (remainingSeconds == 0) {
                return minutes + "分钟";
            }
            return minutes + "分" + remainingSeconds + "秒";
        }
        int hours = totalSeconds / 3600;
        int remainingMinutes = (totalSeconds % 3600) / 60;
        int remainingSeconds = totalSeconds % 60;
        if (remainingMinutes == 0 && remainingSeconds == 0) {
            return hours + "小时";
        }
        if (remainingSeconds == 0) {
            return hours + "小时" + remainingMinutes + "分";
        }
        return hours + "小时" + remainingMinutes + "分" + remainingSeconds + "秒";
    }

    /**
     * Calculates how many entities should be removed from the largest entity group.
     * Guaranteed to be within [1, groupSize] whenever groupSize > 0 and ratio > 0.
     */
    public static int computeProportionalRemovalCount(int groupSize, double removeRatio) {
        if (groupSize <= 0 || removeRatio <= 0.0D) {
            return 0;
        }
        double clampedRatio = Math.min(1.0D, removeRatio);
        long rounded = Math.round(groupSize * clampedRatio);
        return (int) Math.max(1L, Math.min(groupSize, rounded));
    }

    /**
     * Selects the key whose candidate list has the highest count.
     * Ties are broken deterministically using {@code keyTieBreaker}.
     */
    public static <K, V> Optional<K> selectMostPopulatedGroup(
            Map<K, ? extends Collection<V>> groupedCandidates,
            Comparator<K> keyTieBreaker
    ) {
        if (groupedCandidates == null || groupedCandidates.isEmpty()) {
            return Optional.empty();
        }
        Objects.requireNonNull(keyTieBreaker, "keyTieBreaker");

        K bestKey = null;
        int bestSize = 0;

        for (Map.Entry<K, ? extends Collection<V>> entry : groupedCandidates.entrySet()) {
            Collection<V> values = entry.getValue();
            int size = values == null ? 0 : values.size();
            if (size <= 0) {
                continue;
            }
            if (bestKey == null
                    || size > bestSize
                    || (size == bestSize && keyTieBreaker.compare(entry.getKey(), bestKey) < 0)) {
                bestKey = entry.getKey();
                bestSize = size;
            }
        }
        return Optional.ofNullable(bestKey);
    }
}
