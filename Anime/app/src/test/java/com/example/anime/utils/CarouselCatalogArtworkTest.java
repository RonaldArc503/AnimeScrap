package com.example.anime.utils;

import com.example.anime.models.AnimeItem;
import java.util.Collections;
import org.junit.Test;
import static org.junit.Assert.*;

public class CarouselCatalogArtworkTest {
    @Test public void detailMetadataOmitsSignedArtworkAndCanReplaceAnOlderTemporaryPoster() {
        String temporary = "https://images.test/a.jpg?X-Amz-Date=20261021T172108Z&X-Amz-Expires=900&X-Amz-Signature=a";
        com.example.anime.models.CatalogAnimeMetadata meta = new com.example.anime.models.CatalogAnimeMetadata();
        meta.setPoster(temporary);
        meta.setCover(temporary);
        assertFalse(meta.toMap().containsKey("poster"));
        assertFalse(meta.toMap().containsKey("cover"));
        String stable = "https://images.test/stable.jpg";
        assertTrue(ArtworkUrls.needsPermanentReplacement(temporary, stable));
        assertFalse(ArtworkUrls.needsPermanentReplacement(stable, temporary));
        assertFalse(ArtworkUrls.needsPermanentReplacement(stable, "https://images.test/other.jpg"));
        meta.setPoster(stable);
        assertEquals(stable, meta.toMap().get("poster"));
    }

    @Test public void sharedCatalogKeepsIdentityWithoutPublishingTemporaryUrlsOrMutatingLiveItems() {
        String signed = "https://media.kitsu.app/anime/50021/poster_image/a.jpg"
                + "?X-Amz-Date=20261021T172108Z&X-Amz-Expires=900&X-Amz-Signature=a";
        AnimeItem live = new AnimeItem("Kusuriya 3rd Season", "DESTACADO", signed,
                "https://animeav1.com/media/kusuriya-no-hitorigoto-3rd-season", 0);
        live.setAnimePosterUrl(signed);
        live.setAnimeBannerUrl("https://images.test/banner.jpg");
        AnimeItem shared = CarouselCatalogArtwork.forSharing(Collections.singletonList(live)).get(0);
        assertEquals("50021", shared.getKitsuAnimeId());
        assertEquals("", shared.getImagenUrl());
        assertEquals("", shared.getAnimePosterUrl());
        assertEquals(live.getDetailUrl(), shared.getDetailUrl());
        assertEquals(live.getAnimeBannerUrl(), shared.getAnimeBannerUrl());
        assertEquals(signed, live.getImagenUrl());
        assertEquals("", live.getKitsuAnimeId());
        AnimeItem restored = CarouselCatalogArtwork.forSharing(Collections.singletonList(shared)).get(0);
        assertEquals("50021", restored.getKitsuAnimeId());
    }
}
