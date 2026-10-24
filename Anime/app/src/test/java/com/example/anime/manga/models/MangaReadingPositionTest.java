package com.example.anime.manga.models;

import com.google.gson.Gson;
import org.junit.Test;

import static org.junit.Assert.*;

public class MangaReadingPositionTest {
    @Test public void restoresTheSamePanelAfterTheImageChangesWidth() {
        double offset = MangaReadingPosition.offsetFromTop(-3750, 10000, 0);
        assertEquals(0.375, offset, 0.00001);
        assertEquals(-3750, MangaReadingPosition.scrollOffset(offset, 10000));
        assertEquals(-6000, MangaReadingPosition.scrollOffset(offset, 16000));
    }

    @Test public void accountsForViewportPaddingAndShortImages() {
        assertEquals(0.5, MangaReadingPosition.offsetFromTop(-480, 1000, 20), 0.00001);
        assertEquals(0d, MangaReadingPosition.offsetFromTop(100, 500, 0), 0d);
        assertEquals(0d, MangaReadingPosition.offsetFromTop(-100, 0, 0), 0d);
        assertEquals(1d, MangaReadingPosition.offsetFromTop(-2000, 1000, 0), 0d);
    }

    @Test public void existingProgressWithoutAnOffsetResumesAtItsSavedPage() {
        MangaProgress progress = new Gson().fromJson(
                "{\"mangaId\":\"example\",\"chapterId\":\"chapter-8\",\"currentPage\":17,\"totalPages\":30}",
                MangaProgress.class);
        assertEquals("chapter-8", progress.getChapterId());
        assertEquals(17, progress.getCurrentPage());
        assertEquals(0d, progress.getVerticalPageOffset(), 0d);
    }

    @Test public void localJsonRoundTripPreservesTheExactImageAnchor() {
        MangaProgress original = new MangaProgress("manga", "Title", "", "chapter", "8", "", 17, 30);
        original.setVerticalPageOffset(0.6732);
        Gson gson = new Gson();
        MangaProgress restored = gson.fromJson(gson.toJson(original), MangaProgress.class);
        assertEquals(17, restored.getCurrentPage());
        assertEquals(0.6732, restored.getVerticalPageOffset(), 0.000001);
        assertEquals(-6732, MangaReadingPosition.scrollOffset(restored.getVerticalPageOffset(), 10000));
    }

    @Test public void invalidOffsetsCannotProduceAnInvalidScroll() {
        for (double invalid : new double[] {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -0.5}) {
            MangaProgress progress = new MangaProgress();
            progress.setVerticalPageOffset(invalid);
            assertEquals(0, MangaReadingPosition.scrollOffset(progress.getVerticalPageOffset(), 10000));
        }
        assertEquals(-10000, MangaReadingPosition.scrollOffset(1.5, 10000));
        assertEquals(0, MangaReadingPosition.scrollOffset(0.5, -100));
    }
}
