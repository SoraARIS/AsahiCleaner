package com.soraaris.asahicleaner.filter;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WhitelistEntriesTest {

    @Test
    void parsesExactIdsTagsDefaultNamespacesAndRejectsInvalid() {
        List<String> invalidCollected = new ArrayList<>();
        WhitelistEntries parsed = WhitelistEntries.parse(
                List.of(
                        "minecraft:nether_star",
                        " diamond ",
                        "#minecraft:shulker_boxes",
                        "#c:ores/diamond",
                        "MODID:Custom_Item",
                        "invalid::id",
                        "bad space:item",
                        "#",
                        "   "
                ),
                invalidCollected::add
        );

        assertEquals(
                Set.of("minecraft:nether_star", "minecraft:diamond", "modid:custom_item"),
                parsed.exactIds()
        );
        assertEquals(
                Set.of("minecraft:shulker_boxes", "c:ores/diamond"),
                parsed.tagIds()
        );
        assertEquals(
                List.of("invalid::id", "bad space:item", "#"),
                invalidCollected
        );

        assertTrue(parsed.matchesId("minecraft:diamond"));
        assertTrue(parsed.matchesId("MINECRAFT:NETHER_STAR"));
        assertFalse(parsed.matchesId("minecraft:cobblestone"));
    }

    @Test
    void normalizeEntryPreservesTagPrefixAndAddsDefaultNamespace() {
        assertEquals("minecraft:totem_of_undying", WhitelistEntries.normalizeEntry("totem_of_undying"));
        assertEquals("minecraft:elytra", WhitelistEntries.normalizeEntry("  MINECRAFT:ELYTRA "));
        assertEquals("#minecraft:shulker_boxes", WhitelistEntries.normalizeEntry("#shulker_boxes"));
        assertEquals("#c:bosses", WhitelistEntries.normalizeEntry(" #C:Bosses "));
        assertNull(WhitelistEntries.normalizeEntry(""));
        assertNull(WhitelistEntries.normalizeEntry("#"));
        assertNull(WhitelistEntries.normalizeEntry("foo:bar:baz"));
    }
}
