package com.example.anime.network;

import org.junit.Test;
import java.util.regex.Matcher;
import static org.junit.Assert.*;

public class OfflineStreamUrlTest {
    @Test public void jkProtocolRelativeHlsRetainsItsSignature() {
        Matcher matcher = DirectVideoStreamExtractor.PATTERN_M3U8_URL.matcher(
                "<source src='//nika.playmudos.com/episode.m3u8?st=signature&e=123' type='application/x-mpegURL'>");
        assertTrue(matcher.find());
        assertEquals("https://nika.playmudos.com/episode.m3u8?st=signature&e=123",
                DirectVideoStreamExtractor.toPlayableVideoUrl(matcher.group(1)));
    }
}
