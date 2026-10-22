package com.example.anime.home;

import com.example.anime.utils.ArtworkUrls;
import com.example.anime.utils.DetailArtworkState;
import java.util.LinkedHashSet;
import java.util.Set;

/** One renewal per card/visit; every returned alternative is tried at most once. */
final class CarouselPosterState {
    private final Set<String> candidates = new LinkedHashSet<>();
    private final Set<String> failed = new LinkedHashSet<>();
    private boolean recoveryStarted;
    private String saved = "";

    void offer(String url) {
        if (DetailArtworkState.isPosterUrl(url)) candidates.add(url.trim());
    }

    void reject(String url) { failed.add(url); }

    String next(long nowMs) {
        for (String url : candidates) {
            if (!failed.contains(url) && ArtworkUrls.isUsable(url, nowMs)) return url;
        }
        return "";
    }

    boolean beginRecovery() {
        if (recoveryStarted) return false;
        recoveryStarted = true;
        return true;
    }

    boolean confirm(String url) {
        if ((!recoveryStarted && failed.isEmpty()) || url.equals(saved)) return false;
        saved = url;
        return true;
    }
}
