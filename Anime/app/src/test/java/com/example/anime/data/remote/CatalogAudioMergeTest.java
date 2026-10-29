package com.example.anime.data.remote;

import org.junit.Test;
import java.util.HashMap;
import java.util.Map;
import static org.junit.Assert.*;

public class CatalogAudioMergeTest {
    private Map<String, Object> audio(boolean dub) {
        Map<String, Object> result = new HashMap<>();
        result.put("title", "Bleach"); result.put("hasDub", dub); result.put("hasSub", true);
        result.put("audioBadgeText", dub ? "Dob | Sub" : "Sub"); result.put("updatedAt", 100L);
        return result;
    }
    @Test public void lateSubResultCannotOverwriteAnotherUsersDub() {
        assertTrue(CatalogAudioMerge.updates(audio(true), audio(false)).isEmpty());
    }
    @Test public void enrichmentWritesOnlyMissingCardFieldsAndThenBecomesNoOp() {
        Map<String, Object> existing = audio(true), incoming = audio(true);
        incoming.put("detailUrl", "https://animeav1.com/media/bleach"); incoming.put("poster", "https://img.test/bleach.jpg");
        Map<String, Object> changes = CatalogAudioMerge.updates(existing, incoming);
        assertEquals(2, changes.size()); assertFalse(changes.containsKey("updatedAt"));
        existing.putAll(changes);
        for (int i = 0; i < 200; i++) assertTrue(CatalogAudioMerge.updates(existing, incoming).isEmpty());
    }
    @Test public void promotionDoesNotLoseExistingExactLinkOrPoster() {
        Map<String, Object> existing = audio(false), incoming = audio(true);
        existing.put("detailUrl", "https://jkanime.net/bleach/"); existing.put("poster", "https://img.test/old.jpg");
        Map<String, Object> changes = CatalogAudioMerge.updates(existing, incoming);
        existing.putAll(changes);
        assertEquals(true, existing.get("hasDub")); assertEquals("https://jkanime.net/bleach/", existing.get("detailUrl"));
        assertEquals("https://img.test/old.jpg", existing.get("poster"));
    }
    @Test public void legacyBadgeCanBeIncludedByBooleanQueryAfterEnrichment() {
        Map<String, Object> existing = audio(true); existing.remove("hasDub");
        assertEquals(true, CatalogAudioMerge.updates(existing, audio(true)).get("hasDub"));
    }
}
