package com.example.anime.home;

import org.junit.Test;
import static org.junit.Assert.*;

public class CarouselPosterStateTest {
    @Test public void repeatedHolderFailuresCauseOnlyOneRenewalAndEachAlternativeIsTriedOnce() {
        CarouselPosterState state = new CarouselPosterState();
        String first = "https://images.test/a.jpg", next = "https://images.test/b.jpg";
        state.offer(first);
        state.reject(first);
        assertTrue(state.beginRecovery());
        assertFalse(state.beginRecovery());
        state.offer(first);
        state.offer(next);
        assertEquals(next, state.next(System.currentTimeMillis()));
        assertTrue(state.confirm(next));
        assertFalse(state.confirm(next));
        state.reject(next);
        assertEquals("", state.next(System.currentTimeMillis()));
        assertFalse(state.beginRecovery());
    }

    @Test public void expiredDownloadsAndBannersCannotReplaceThePoster() {
        CarouselPosterState state = new CarouselPosterState();
        state.offer("https://images.test/a.jpg?X-Amz-Date=20261021T172108Z&X-Amz-Expires=900&X-Amz-Signature=a");
        state.offer("https://media.kitsu.app/anime/50021/cover_image/a.jpg");
        state.offer("https://images.test/stable.jpg");
        assertEquals("https://images.test/stable.jpg", state.next(Long.MAX_VALUE / 2));
    }
}
