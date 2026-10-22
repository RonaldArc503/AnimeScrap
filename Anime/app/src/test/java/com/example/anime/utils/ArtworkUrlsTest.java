package com.example.anime.utils;

import java.time.Instant;
import org.junit.Test;
import static org.junit.Assert.*;

public class ArtworkUrlsTest {
    private static final String SIGNED = "https://kitsu-production-media.s3.us-west-002.backblazeb2.com/anime/50021/poster_image/a.jpg"
            + "?X-Amz-Date=20261021T172108Z&X-Amz-Expires=900&X-Amz-Signature=example";
    private static final long START = Instant.parse("2026-10-21T17:21:08Z").toEpochMilli();

    @Test public void signatureExpiresWithMarginEvenWhenItsContainingCacheIsFresh() {
        assertTrue(ArtworkUrls.isUsable(SIGNED, START));
        assertTrue(ArtworkUrls.isUsable(SIGNED, START + 869_999L));
        assertFalse(ArtworkUrls.isUsable(SIGNED, START + 870_000L));
        assertFalse(ArtworkUrls.isUsable(SIGNED, START + 901_000L));
        assertEquals("50021", ArtworkUrls.kitsuAnimeId(SIGNED));
        assertTrue(ArtworkUrls.isTemporary(SIGNED));
        assertEquals("", ArtworkUrls.permanentOrEmpty(SIGNED));
    }

    @Test public void malformedOrOverflowingSignaturesAreNeverTreatedAsPermanent() {
        assertFalse(ArtworkUrls.isUsable(SIGNED.replace("900", "broken"), START));
        assertFalse(ArtworkUrls.isUsable(SIGNED.replace("900", "9223372036854775807"), START));
        assertFalse(ArtworkUrls.isUsable(SIGNED.replace("20261021", "20261399"), START));
        assertFalse(ArtworkUrls.isUsable("https://images.test/a.jpg?X-Amz-Signature=a", START));
    }

    @Test public void permanentImagesAndUnrelatedQueryParametersRemainUsable() {
        String stable = "https://images.test/poster.jpg?width=1000";
        assertTrue(ArtworkUrls.isUsable(stable, START));
        assertFalse(ArtworkUrls.isTemporary(stable));
        assertEquals(stable, ArtworkUrls.permanentOrEmpty(stable));
        assertEquals(stable, ArtworkUrls.firstUsable(SIGNED, stable));
        assertFalse(ArtworkUrls.isUsable(null));
        assertFalse(ArtworkUrls.isUsable("file:///poster.jpg"));
    }

    @Test public void exactKitsuIdentityCannotBeExtractedFromAnotherHostOrBanner() {
        assertEquals("", ArtworkUrls.kitsuAnimeId("https://evil.test/anime/50021/poster_image/a.jpg"));
        assertEquals("", ArtworkUrls.kitsuAnimeId("https://media.kitsu.app/anime/50021/cover_image/a.jpg"));
        assertEquals("50021", ArtworkUrls.kitsuAnimeId("https://media.kitsu.app/anime/50021/poster_image/a.jpg"));
    }
}
