package com.example.anime.completion;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/** Persisted catalog observation, independent from playback progress or the last episode number. */
public final class CompletionEvidence {
    public enum Verdict { COMPLETE, NOT_COMPLETE, UNKNOWN }
    public final String status;
    public final String source;
    public final long checkedAt;
    public final int expectedEpisodes;
    public final boolean catalogComplete;
    public final List<String> episodeUrls;

    public CompletionEvidence(String status, String source, long checkedAt, int expectedEpisodes,
                              boolean catalogComplete, List<String> episodeUrls) {
        this.status = normalizeStatus(status);
        this.source = source == null ? "" : source;
        this.checkedAt = checkedAt;
        this.expectedEpisodes = expectedEpisodes;
        List<String> urls = episodeUrls == null ? Collections.emptyList() : episodeUrls;
        this.episodeUrls = Collections.unmodifiableList(new ArrayList<>(new LinkedHashSet<>(urls)));
        this.catalogComplete = catalogComplete && urls.size() == this.episodeUrls.size();
    }

    public static String normalizeStatus(String raw) {
        String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
        switch (value) {
            case "finalizado": case "terminado": case "concluido": case "finished": return "Finalizado";
            case "en emisión": case "en emision": case "releasing": return "En emisión";
            case "próximamente": case "proximamente": case "por estrenar": case "not_yet_released": return "Próximamente";
            case "cancelado": case "cancelled": return "Cancelado";
            case "en pausa": case "hiatus": return "En pausa";
            default: return "";
        }
    }

    public Verdict evaluate(Predicate<String> watched) {
        if (checkedAt <= 0 || !("animeav1".equals(source) || source.startsWith("anilist:")) || status.isEmpty()) {
            return Verdict.UNKNOWN;
        }
        if (!"Finalizado".equals(status)) return Verdict.NOT_COMPLETE;
        if (!catalogComplete || expectedEpisodes <= 0 || episodeUrls.size() != expectedEpisodes) return Verdict.UNKNOWN;
        for (String url : episodeUrls) {
            if (url == null || url.trim().isEmpty()) return Verdict.UNKNOWN;
        }
        for (String url : episodeUrls) {
            if (!watched.test(url)) return Verdict.NOT_COMPLETE;
        }
        return Verdict.COMPLETE;
    }

    public String toJson() {
        try {
            JSONObject obj = new JSONObject();
            obj.put("version", 1);
            obj.put("status", status);
            obj.put("source", source);
            obj.put("checkedAt", checkedAt);
            obj.put("expectedEpisodes", expectedEpisodes);
            obj.put("catalogComplete", catalogComplete);
            obj.put("episodeUrls", new JSONArray(episodeUrls));
            return obj.toString();
        } catch (Exception invalid) { return ""; }
    }

    public static CompletionEvidence fromJson(String json) {
        try {
            JSONObject obj = new JSONObject(json);
            if (obj.optInt("version") != 1) return null;
            JSONArray arr = obj.optJSONArray("episodeUrls");
            List<String> urls = new ArrayList<>();
            if (arr != null) for (int i = 0; i < arr.length(); i++) urls.add(arr.optString(i, ""));
            return new CompletionEvidence(obj.optString("status"), obj.optString("source"),
                    obj.optLong("checkedAt"), obj.optInt("expectedEpisodes"), obj.optBoolean("catalogComplete"), urls);
        } catch (Exception invalid) { return null; }
    }
}
