package com.soraaris.asahicleaner.util;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class AnnouncementSelectorTest {

    @Test
    void returnsEmptyForNullOrBlankPools() {
        AnnouncementSelector selector = new AnnouncementSelector(new Random(42L));
        assertTrue(selector.select("cat", null, true).isEmpty());
        assertTrue(selector.select("cat", List.of(), true).isEmpty());
        assertTrue(selector.select("cat", List.of("  ", "\t"), true).isEmpty());
    }

    @Test
    void singleMessagePoolAlwaysReturnsThatMessage() {
        AnnouncementSelector selector = new AnnouncementSelector(new Random(42L));
        for (int i = 0; i < 5; i++) {
            assertEquals(Optional.of("唯一公告"), selector.select("single", List.of(" 唯一公告 "), true));
        }
    }

    @Test
    void randomModeNeverRepeatsConsecutiveAnnouncementWhenPoolHasMultipleEntries() {
        AnnouncementSelector selector = new AnnouncementSelector(new Random(12345L));
        List<String> pool = List.of("公告A", "公告B", "公告C");

        String previous = null;
        for (int i = 0; i < 60; i++) {
            String current = selector.select("random_pool", pool, true).orElseThrow();
            assertNotEquals(previous, current, "Consecutive random announcements should not repeat back-to-back");
            previous = current;
        }
    }

    @Test
    void sequentialModeCyclesInOrder() {
        AnnouncementSelector selector = new AnnouncementSelector();
        List<String> pool = List.of("第一条", "第二条", "第三条");

        assertEquals(Optional.of("第一条"), selector.select("seq", pool, false));
        assertEquals(Optional.of("第二条"), selector.select("seq", pool, false));
        assertEquals(Optional.of("第三条"), selector.select("seq", pool, false));
        assertEquals(Optional.of("第一条"), selector.select("seq", pool, false));
    }
}
