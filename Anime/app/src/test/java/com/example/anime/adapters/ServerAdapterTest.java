package com.example.anime.adapters;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ServerAdapterTest {
    @Test public void compactsLanguageLabelsFromBothSources() {
        assertEquals("HLS (Lat)", ServerAdapter.compactServerName("HLS (Espanol Latino)"));
        assertEquals("HLS (Lat)", ServerAdapter.compactServerName("HLS (ESPAÑOL LATINO)"));
        assertEquals("Desu (Lat)", ServerAdapter.compactServerName("Desu (Latino)"));
        assertEquals("HLS (Sub)", ServerAdapter.compactServerName("HLS (Japones Subtitulado)"));
        assertEquals("VOE (Sub)", ServerAdapter.compactServerName("VOE (Sub. Español)"));
        assertEquals("Fembed (Lat/Sub)", ServerAdapter.compactServerName("Fembed (Latino/Sub)"));
    }

    @Test public void keepsProviderNamesAndNonLanguageQualifiers() {
        assertEquals("JKLatino (Lat)", ServerAdapter.compactServerName("JKLatino (Latino)"));
        assertEquals("Streamwish (Sub)", ServerAdapter.compactServerName("Streamwish (Sub)"));
        assertEquals("VOE (HD)", ServerAdapter.compactServerName("VOE (HD)"));
        assertEquals("HLS Direct", ServerAdapter.compactServerName("HLS Direct"));
    }
}
