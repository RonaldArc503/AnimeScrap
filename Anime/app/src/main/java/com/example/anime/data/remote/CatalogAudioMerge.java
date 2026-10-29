package com.example.anime.data.remote;

import com.example.anime.home.DubbedCatalogCards;
import com.example.anime.utils.ArtworkUrls;
import java.util.HashMap;
import java.util.Map;

/** Applied inside a transaction: discovery never downgrades a dub and card enrichment is write-once. */
public final class CatalogAudioMerge {
    private CatalogAudioMerge() { }

    public static Map<String, Object> updates(Map<String, Object> existing, Map<String, Object> incoming) {
        if (existing == null) return new HashMap<>(incoming);
        Map<String, Object> changes = new HashMap<>();
        if (!hasDub(existing) && hasDub(incoming)) changes.putAll(incoming);
        if (hasDub(incoming)) {
            String url = DubbedCatalogCards.safeDetailUrl(string(incoming.get("detailUrl")));
            String poster = ArtworkUrls.permanentOrEmpty(string(incoming.get("poster")));
            if (DubbedCatalogCards.safeDetailUrl(string(existing.get("detailUrl"))).isEmpty() && !url.isEmpty()) changes.put("detailUrl", url);
            if (ArtworkUrls.permanentOrEmpty(string(existing.get("poster"))).isEmpty() && !poster.isEmpty()) changes.put("poster", poster);
            // Bring legacy badges into alignment with the boolean used by the paginated query.
            if (hasDub(existing) && !Boolean.TRUE.equals(existing.get("hasDub"))) changes.put("hasDub", true);
        }
        return changes;
    }

    private static boolean hasDub(Map<String, Object> data) {
        return Boolean.TRUE.equals(data.get("hasDub")) || "Dob".equals(data.get("audioBadgeText"))
                || "Dob | Sub".equals(data.get("audioBadgeText"));
    }
    private static String string(Object value) { return value instanceof String ? (String) value : ""; }
}
