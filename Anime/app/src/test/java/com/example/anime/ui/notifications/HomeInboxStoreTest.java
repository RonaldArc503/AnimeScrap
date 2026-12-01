package com.example.anime.ui.notifications;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class HomeInboxStoreTest {
    @Test public void validatesPlayableSourceAndEpisodeBeforeOpeningNotice() {
        assertEquals("https://jkanime.net/demo/9/", HomeInboxStore.safeEpisodeUrl("https://jkanime.net/demo/9/?ref=inbox", 9));
        assertEquals("https://animeav1.com/media/demo/9", HomeInboxStore.safeEpisodeUrl("https://animeav1.com/media/demo/9", 9));
        assertEquals("https://animev1.com/ver/demo-9", HomeInboxStore.safeEpisodeUrl("https://animev1.com/ver/demo-9", 9));
        assertEquals("https://latinoyt.com/anime/demo-capitulo-9/", HomeInboxStore.safeEpisodeUrl("https://latinoyt.com/anime/demo-capitulo-9/", 9));
        assertEquals("", HomeInboxStore.safeEpisodeUrl("https://jkanime.net/demo/8/", 9));
        assertEquals("", HomeInboxStore.safeEpisodeUrl("https://jkanime.net.other.example/demo/9/", 9));
        assertEquals("", HomeInboxStore.safeEpisodeUrl("https://jkanime.net@other.example/demo/9/", 9));
    }
}
