package com.example.anime.network;

import org.junit.Test;
import static org.junit.Assert.*;

public class ArtworkSelectionTest {
    @Test public void wideBannerAloneCannotBeUsedAsCarouselPoster() {
        assertEquals("", new AniListApiClient.Artwork("https://image.test/banner", "").getBestCarouselImage());
        AniListApiClient.AniListMedia media = new AniListApiClient.AniListMedia();
        media.bannerImage = "https://image.test/banner";
        assertEquals("", media.getBestCarouselImage());
    }

    @Test public void aniListCoverRemainsThePortraitWhileItsBannerIsSeparate() {
        AniListApiClient.Artwork art = new AniListApiClient.Artwork("https://image.test/banner", "https://image.test/poster");
        assertEquals("https://image.test/poster", art.getBestCarouselImage());
        assertEquals("https://image.test/banner", art.bannerImage);
    }
}
