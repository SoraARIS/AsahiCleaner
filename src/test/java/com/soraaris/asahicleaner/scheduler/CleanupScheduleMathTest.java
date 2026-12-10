package com.soraaris.asahicleaner.scheduler;

import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class CleanupScheduleMathTest {

    @Test
    void sanitizeWarningTicksFiltersOutOfRangeAndSortsDescending() {
        List<Integer> sanitized = CleanupScheduleMath.sanitizeWarningTicks(
                List.of(60, 1200, 6000, 7000, -10, 0, 200, 200),
                6000
        );
        assertEquals(List.of(1200, 200, 60), sanitized);
    }

    @Test
    void defaultSingleWarningTicksReturnsTenPercentMinimumOne() {
        assertEquals(600, CleanupScheduleMath.defaultSingleWarningTicks(6000));
        assertEquals(1, CleanupScheduleMath.defaultSingleWarningTicks(5));
        assertEquals(0, CleanupScheduleMath.defaultSingleWarningTicks(1));
    }

    @Test
    void formatDurationTicksProducesHumanReadableStrings() {
        assertEquals("0秒", CleanupScheduleMath.formatDurationTicks(0));
        assertEquals("15 Ticks", CleanupScheduleMath.formatDurationTicks(15));
        assertEquals("3秒", CleanupScheduleMath.formatDurationTicks(60));
        assertEquals("10秒", CleanupScheduleMath.formatDurationTicks(200));
        assertEquals("60秒", CleanupScheduleMath.formatDurationTicks(1200));
        assertEquals("1分30秒", CleanupScheduleMath.formatDurationTicks(1800));
        assertEquals("5分钟", CleanupScheduleMath.formatDurationTicks(6000));
        assertEquals("3小时", CleanupScheduleMath.formatDurationTicks(216000));
        assertEquals("3小时5分", CleanupScheduleMath.formatDurationTicks(222000));
        assertEquals("1小时2分3秒", CleanupScheduleMath.formatDurationTicks(74460));
    }

    @Test
    void computeProportionalRemovalCountClampsProperly() {
        assertEquals(0, CleanupScheduleMath.computeProportionalRemovalCount(0, 0.8));
        assertEquals(0, CleanupScheduleMath.computeProportionalRemovalCount(100, 0.0));
        assertEquals(80, CleanupScheduleMath.computeProportionalRemovalCount(100, 0.8));
        assertEquals(1, CleanupScheduleMath.computeProportionalRemovalCount(1, 0.01));
        assertEquals(50, CleanupScheduleMath.computeProportionalRemovalCount(50, 1.5));
    }

    @Test
    void selectMostPopulatedGroupFindsMaxAndBreaksTiesDeterministically() {
        Map<String, List<Integer>> groups = new LinkedHashMap<>();
        groups.put("minecraft:zombie", List.of(1, 2, 3));
        groups.put("minecraft:skeleton", List.of(1, 2, 3, 4, 5));
        groups.put("minecraft:creeper", List.of(1, 2, 3, 4, 5));

        Optional<String> chosen = CleanupScheduleMath.selectMostPopulatedGroup(groups, Comparator.naturalOrder());
        assertEquals(Optional.of("minecraft:creeper"), chosen);
    }
}
