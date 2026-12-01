package com.example.anime.utils;

import com.example.anime.models.AnimeItem;
import org.junit.Test;
import static org.junit.Assert.*;

public class DetailArtworkStateTest {
    private static final String FIRST = "https://cdn.test/first.jpg";
    private static final String SECOND = "https://cdn.test/second.jpg";

    @Test public void expiredPosterIsSkippedAndDoesNotDisplaceAUsableCandidate() {
        DetailArtworkState state = new DetailArtworkState();
        String expired = FIRST + "?X-Amz-Date=20261021T172108Z&X-Amz-Expires=900&X-Amz-Signature=a";
        assertEquals("", state.offerPoster(expired));
        assertEquals(SECOND, state.offerPoster(SECOND));
        assertEquals(SECOND, state.offerPoster(expired));
    }

    @Test public void intentPosterSurvivesCacheNetworkAndMetadataCandidates() {
        DetailArtworkState state = new DetailArtworkState();
        assertEquals(FIRST, state.offerPoster(FIRST));
        assertEquals(FIRST, state.offerPoster(SECOND));
        assertEquals(FIRST, state.offerPoster("https://cdn.test/hd.jpg"));
    }

    @Test public void smallProviderCoverCanUpgradeButNeverDowngradesOrBecomesABanner() {
        DetailArtworkState state = new DetailArtworkState();
        String low = "https://cdn.animeav1.com/covers/4477.jpg";
        String hd = "https://cdn.anilist.co/media/anime/cover/large/4477.jpg";
        String banner = "https://cdn.anilist.co/media/anime/banner/4477.jpg";
        assertEquals(low, state.offerPoster(low));
        assertEquals(low, state.offerPoster(banner));
        assertEquals(hd, state.offerPoster(hd));
        assertEquals(hd, state.offerPoster(low));
        assertEquals(banner, state.offerBanner(banner));
        assertEquals(hd, state.poster()); assertEquals(banner, state.hero());
    }

    @Test public void rejectedHdCandidateCannotDisplaceAWorkingSourceCover() {
        DetailArtworkState state = new DetailArtworkState();
        state.offerPoster(FIRST); state.failPoster(FIRST);
        String low = "https://cdn.animeav1.com/covers/4477.jpg";
        assertEquals(low, state.offerPoster(low));
        assertEquals(low, state.offerPoster(FIRST));
    }

    @Test public void failedPosterCanUseTheNextCandidateButLateFailureCannotReplaceIt() {
        DetailArtworkState state = new DetailArtworkState();
        state.offerPoster(FIRST); state.offerPoster(SECOND);
        assertEquals(SECOND, state.failPoster(FIRST));
        assertEquals(SECOND, state.failPoster(FIRST));
        assertEquals(SECOND, state.offerPoster(FIRST));
    }

    @Test public void posterCanArriveAfterAnInitialFailureWithoutLoopingOnTheRejectedUrl() {
        DetailArtworkState state = new DetailArtworkState();
        state.offerPoster(FIRST);
        assertEquals("", state.failPoster(FIRST));
        assertEquals("", state.offerPoster(FIRST));
        assertEquals(SECOND, state.offerPoster(SECOND));
    }

    @Test public void knownBannersAndEpisodeCapturesCannotBecomePosters() {
        DetailArtworkState state = new DetailArtworkState();
        assertEquals("", state.offerPoster("https://media.kitsu.app/anime/1/cover_image/original.jpg"));
        assertEquals("", state.offerPoster("https://cdn.anilist.co/media/anime/banner/1.jpg"));
        assertEquals("", state.offerPoster("https://cdn.animeav1.com/screenshots/1/2.jpg"));
        assertEquals(FIRST, state.offerPoster(FIRST));
    }

    @Test public void explicitAnimePosterIsUsedInsteadOfAnEpisodePreviewOrCarouselBanner() {
        AnimeItem item = new AnimeItem("Anime", "", "https://kitsu.app/anime/1/cover_image/banner.jpg", "", 0);
        item.setAnimePosterUrl(FIRST);
        assertEquals(FIRST, DetailArtworkState.posterFor(item));
        item.setAnimePosterUrl(null);
        assertEquals("", DetailArtworkState.posterFor(item));
        item.setImagenUrl(SECOND); item.setEpisodeThumbnailUrl(SECOND);
        assertEquals("", DetailArtworkState.posterFor(item));
        item.setAnimePosterUrl(SECOND);
        assertEquals("", DetailArtworkState.posterFor(item));
    }

    @Test public void aLegacyJkEpisodePreviewIsNeverAValidPoster() {
        String preview = "https://cdn.jkdesa.com/assets/images/animes/video/image_thumb/episode.jpg";
        AnimeItem item = new AnimeItem("Anime", "Episodio 1", preview, "", 0);
        assertEquals("", DetailArtworkState.posterFor(item));
        item.setAnimePosterUrl(preview);
        assertEquals("", DetailArtworkState.posterFor(item));
    }

    @Test public void changingTheRequestOrBoundDetailInvalidatesOldEnrichmentButKeepsThePoster() {
        DetailArtworkState state = new DetailArtworkState();
        Object cached = new Object(), fresh = new Object();
        state.offerPoster(FIRST);
        long first = state.beginRequest(); state.bind(cached);
        assertTrue(state.isCurrent(first, cached));
        state.bind(fresh);
        assertFalse(state.isCurrent(first, cached));
        assertTrue(state.isCurrent(first, fresh));
        state.finishRequest(first);
        long second = state.beginRequest();
        assertFalse(state.isCurrent(first, fresh));
        assertTrue(state.isCurrent(second, fresh));
        assertEquals(FIRST, state.poster());
        state.close();
        assertFalse(state.isCurrent(second, fresh));
    }

    @Test public void resumeDuringInitialLoadDoesNotInvalidateThePendingResult() {
        DetailArtworkState state = new DetailArtworkState();
        long initial = state.beginRequest();
        Object detail = new Object();
        state.bind(detail);

        assertTrue(initial > 0L);
        assertTrue(state.isRequestInFlight());
        assertEquals(0L, state.beginRequest());
        assertTrue(state.isCurrent(initial, detail));
        assertEquals(initial, state.requestId());

        state.finishRequest(initial);
        assertFalse(state.isRequestInFlight());
        assertTrue(state.isCurrent(initial, detail));
    }

    @Test public void completedOrFailedLoadAllowsRetryButLateCompletionCannotReleaseIt() {
        DetailArtworkState state = new DetailArtworkState();
        long first = state.beginRequest();
        state.finishRequest(first);

        long retry = state.beginRequest();
        assertTrue(retry > first);
        assertFalse(state.isCurrent(first));
        state.finishRequest(first);
        assertTrue(state.isRequestInFlight());
        assertEquals(0L, state.beginRequest());

        state.finishRequest(retry);
        assertFalse(state.isRequestInFlight());
    }

    @Test public void destroyedScreenRejectsFurtherLoadsAndLateResults() {
        DetailArtworkState state = new DetailArtworkState();
        long request = state.beginRequest();
        state.close();
        state.finishRequest(request);

        assertFalse(state.isCurrent(request));
        assertFalse(state.isRequestInFlight());
        assertEquals(0L, state.beginRequest());
    }

    @Test public void bannerAndPosterHaveIndependentSelectionsAndFallbacks() {
        DetailArtworkState state = new DetailArtworkState();
        state.offerPoster(FIRST);
        assertEquals("", state.offerBanner(FIRST));
        assertEquals("", state.offerBanner("https://media.kitsu.app/anime/1/poster_image/original.jpg"));
        assertEquals(SECOND, state.offerBanner(SECOND));
        assertEquals(SECOND, state.hero());
        assertEquals(FIRST, state.poster());
        state.failBanner(SECOND);
        assertEquals(FIRST, state.hero());
    }

    @Test public void imageDimensionsRejectUnknownWideAndSquareImages() {
        assertTrue(DetailArtworkState.isPortrait(425, 600));
        assertTrue(DetailArtworkState.isPortrait(550, 780));
        assertFalse(DetailArtworkState.isPortrait(3360, 800));
        assertFalse(DetailArtworkState.isPortrait(500, 500));
        assertFalse(DetailArtworkState.isPortrait(-1, -1));
    }

    @Test public void cachedItemsKeepPosterAndBannerSeparateAcrossJsonRoundTrip() {
        AnimeItem item = new AnimeItem("Anime", "", FIRST, "https://anime.test/a", 0);
        item.setAnimePosterUrl(FIRST); item.setAnimeBannerUrl(SECOND);
        com.google.gson.Gson gson = new com.google.gson.Gson();
        AnimeItem restored = gson.fromJson(gson.toJson(item), AnimeItem.class);
        assertEquals(FIRST, DetailArtworkState.posterFor(restored));
        assertEquals(SECOND, restored.getAnimeBannerUrl());
    }
}
