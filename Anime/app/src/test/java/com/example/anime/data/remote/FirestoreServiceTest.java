package com.example.anime.data.remote;

import org.junit.Test;

import static org.junit.Assert.*;

public class FirestoreServiceTest {

    @Test
    public void normalizeUrlToId_removesProtocol() {
        String result = FirestoreService.normalizeUrlToId("https://animeav1.com/media/test/");
        assertFalse(result.contains("://"));
        assertFalse(result.contains("//"));
    }

    @Test
    public void normalizeUrlToId_replacesSlashesWithUnderscore() {
        String result = FirestoreService.normalizeUrlToId("https://animeav1.com/media/test-anime/5/");
        assertFalse(result.contains("/"));
    }

    @Test
    public void normalizeUrlToId_producesValidFirestoreId() {
        String url = "https://animeav1.com/media/android-wa-keiken-ninzuu-ni-hairimasu-ka/5/";
        String result = FirestoreService.normalizeUrlToId(url);
        assertTrue(result.matches("[a-zA-Z0-9_]+"));
    }

    @Test
    public void normalizeUrlToId_lowercasesResult() {
        String result = FirestoreService.normalizeUrlToId("HTTPS://ANIMEAV1.COM/Media/Test/");
        assertEquals(result, result.toLowerCase());
    }

    @Test
    public void normalizeUrlToId_stripsQueryParams() {
        String url = "https://example.com/path?query=value&other=123";
        String result = FirestoreService.normalizeUrlToId(url);
        assertFalse(result.contains("query"));
        assertFalse(result.contains("?"));
    }

    @Test
    public void normalizeUrlToId_truncatesOver150Chars() {
        StringBuilder sb = new StringBuilder("https://example.com/");
        sb.append("a".repeat(200));
        String result = FirestoreService.normalizeUrlToId(sb.toString());
        assertTrue(result.length() <= 150);
    }

    @Test
    public void normalizeUrlToId_null_returnsEmpty() {
        assertEquals("", FirestoreService.normalizeUrlToId(null));
    }

    @Test
    public void normalizeUrlToId_empty_returnsEmpty() {
        assertEquals("", FirestoreService.normalizeUrlToId(""));
    }

    @Test
    public void normalizeUrlToId_knownUrl() {
        String url = "https://animeav1.com/media/android-wa-keiken-ninzuu-ni-hairimasu-ka/5/";
        String expected = "animeav1_com_media_android_wa_keiken_ninzuu_ni_hairimasu_ka_5";
        assertEquals(expected, FirestoreService.normalizeUrlToId(url));
    }
}
