package com.example.anime.network;

import com.example.anime.models.Server;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.Test;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

public class JKAnimeEpisodeServerParserTest {
    private static final String PAGE = "https://jkanime.net/series/1/";
    // Minimal, synthetic version of the observed markup. No signed production URLs.
    private static final String INTERNAL =
            "<div class='bg-servers'><a class='servers' data-id='0'>Desu</a>"
            + "<a class='servers' data-id='1'>Magi</a></div>"
            + "<script>var video=[]; video[0]='<iframe src=\"https://jkanime.net/jkplayer/um?e=first\"></iframe>';"
            + "video[1]='<iframe src=\"https://jkanime.net/jkplayer/umv?e=first\"></iframe>';</script>";

    private static Document doc(String html) { return Jsoup.parse(html, PAGE); }
    private static String entry(String name, String url, String lang, int append) {
        return "{\"server\":\"" + name + "\",\"remote\":\""
                + Base64.getEncoder().encodeToString(url.getBytes(StandardCharsets.UTF_8))
                + "\",\"lang\":\"" + lang + "\",\"append\":" + append + "}";
    }
    private static String block(String... entries) {
        return "<script>var servers = [" + String.join(",", entries) + "]; var remote='synthetic';</script>";
    }

    /** Runs the same metadata pipeline as the scraper without requesting pages or video files. */
    static List<Server> parse(Document doc) throws Exception {
        List<Server> servers = new ArrayList<>();
        Method video = JKAnimeScraper.class.getDeclaredMethod("extractVideoArrayServers", String.class, Map.class, List.class);
        video.setAccessible(true);
        video.invoke(null, doc.html(), JKAnimeEpisodeServerParser.readNames(doc), servers);
        JKAnimeEpisodeServerParser.appendExternalServers(doc, servers);
        JKAnimeEpisodeServerParser.removeExcludedServers(doc, servers);
        return servers;
    }

    @Test public void currentMarkupPreservesNamesAndInternalUrls() throws Exception {
        List<Server> servers = parse(doc(INTERNAL));
        assertEquals(2, servers.size());
        assertEquals("Desu (Sub)", servers.get(0).getNombre());
        assertEquals("Magi (Sub)", servers.get(1).getNombre());
        assertEquals("https://jkanime.net/jkplayer/um?e=first", servers.get(0).getEmbedUrl());
    }

    @Test public void externalServersAreAddedEvenWhenInternalPlayersExist() throws Exception {
        List<Server> servers = parse(doc(INTERNAL + block(
                entry("Streamwish", "https://hgcloud.to/e/first", "1", 0),
                entry("Filemoon", "https://bysekoze.com/e/second/", "1", 0),
                entry("Mp4upload", "https://www.mp4upload.com/embed-third.html", "1", 0))));
        assertEquals(5, servers.size());
        assertEquals("Streamwish (Sub)", servers.get(2).getNombre());
        assertEquals("Filemoon (Sub)", servers.get(3).getNombre());
        assertEquals("https://www.mp4upload.com/embed-third.html", servers.get(4).getEmbedUrl());
    }

    @Test public void internalVersionsWithSamePathAndDifferentQueriesAreNotLost() throws Exception {
        String versions = "<a class='servers' data-id='2'>Desuka</a><script>"
                + "video[2]='<iframe src=\"https://jkanime.net/jkplayer/um?e=other\"></iframe>';</script>";
        List<Server> servers = parse(doc(INTERNAL + versions));
        assertEquals(3, servers.size());
        assertEquals("Desuka (Sub)", servers.get(2).getNombre());
    }

    @Test public void repeatedInternalUrlIsRemovedButCaseSensitiveQueryIsPreserved() throws Exception {
        String versions = "<script>video[2]='https://jkanime.net/jkplayer/um?e=first';"
                + "video[3]='https://jkanime.net/jkplayer/um?e=FIRST';</script>";
        assertEquals(3, parse(doc(INTERNAL + versions)).size());
    }

    @Test public void unrelatedAndTemplatedDataIdsAreIgnored() {
        Map<Integer, String> names = JKAnimeEpisodeServerParser.readNames(doc(
                "<div data-id='0'>Advertisement</div><a data-id='3'>Profile</a>"
                + "<a class='servers' data-id='index'>Template</a>" + INTERNAL));
        assertEquals(2, names.size());
        assertEquals("Desu", names.get(0));
    }

    @Test public void legacyDataServerButtonsRemainSupported() throws Exception {
        String html = "<div class='tab-video'><button data-server='0'>Old Desu</button></div>"
                + "<script>video[0]='https://jkdesu.com/embed/first';</script>";
        assertEquals("Old Desu (Sub)", parse(doc(html)).get(0).getNombre());
    }

    @Test public void existingLanguageSuffixIsNotDuplicated() throws Exception {
        List<Server> servers = parse(doc(INTERNAL.replace(">Desu<", ">Desu (Sub)<")
                + block(entry("VOE (Sub)", "https://voe.sx/e/first", "1", 0))));
        assertEquals("Desu (Sub)", servers.get(0).getNombre());
        assertEquals("VOE (Sub)", servers.get(2).getNombre());
    }

    @Test public void downloadAndMegaEntriesAreExcludedByNameOrHost() throws Exception {
        List<Server> servers = parse(doc(INTERNAL + block(
                entry("Mega", "https://example.test/e/one", "1", 0),
                entry("Other", "https://mega.nz/embed/two#key", "1", 0),
                entry("Mediafire", "https://example.test/file/three", "1", 0),
                entry("Other", "https://www.mediafire.com/file/four", "1", 0),
                entry("1Fichier", "https://1fichier.com/?five", "1", 0),
                entry("VOE", "https://voe.sx/e/six", "1", 0))));
        assertEquals(3, servers.size());
        assertEquals("VOE (Sub)", servers.get(2).getNombre());
    }

    @Test public void legacyFallbackMegaIsAlsoExcludedOnlyOnJkPage() throws Exception {
        String html = "<script>video[0]='https://mega.nz/embed/one#key';</script>";
        assertTrue(parse(doc(html)).isEmpty());
        assertEquals(1, parse(Jsoup.parse(html, "https://animeav1.com/media/series/1")).size());
    }

    @Test public void externalDuplicatesPreserveDistinctQueriesAndUrlCase() throws Exception {
        List<Server> servers = parse(doc(block(
                entry("VOE", "https://voe.sx/e/first", "1", 0),
                entry("VOE", "https://voe.sx/e/first", "1", 0),
                entry("Alt", "https://video.test/player?id=one", "1", 0),
                entry("Alt", "https://video.test/player?id=two", "1", 0),
                entry("Alt", "https://video.test/player?id=TWO", "1", 0))));
        assertEquals(4, servers.size());
    }

    @Test public void externalCopyOfAnInternalUrlDoesNotDuplicateIt() throws Exception {
        assertEquals(2, parse(doc(INTERNAL + block(
                entry("Desu", "https://jkanime.net/jkplayer/um?e=first", "1", 0)))).size());
    }

    @Test public void prependMatchesWebsiteOrderingWithoutLosingInternalPlayers() throws Exception {
        List<Server> servers = parse(doc(INTERNAL + block(
                entry("First", "https://video.test/e/one", "1", 1),
                entry("Second", "https://video.test/e/two", "1", 1),
                entry("Last", "https://video.test/e/three", "1", 0))));
        assertEquals("Second (Sub)", servers.get(0).getNombre());
        assertEquals("First (Sub)", servers.get(1).getNombre());
        assertEquals("Desu (Sub)", servers.get(2).getNombre());
        assertEquals("Last (Sub)", servers.get(4).getNombre());
    }

    @Test public void malformedEntryDoesNotDiscardValidSiblings() throws Exception {
        List<Server> servers = parse(doc(INTERNAL + block("null", "7", "{}",
                "{\"server\":\"Broken\",\"remote\":\"@@@\"}",
                entry("VOE", "https://voe.sx/e/valid", "1", 0))));
        assertEquals(3, servers.size());
    }

    @Test public void invalidOptionalBlockDoesNotRemoveInternalPlayers() throws Exception {
        assertEquals(2, parse(doc(INTERNAL + "<script>var servers=[{broken:];</script>")).size());
    }

    @Test public void jsonArrayMayContainClosingBracketsInsideStrings() throws Exception {
        List<Server> servers = parse(doc(block(entry("Host ]; valid", "https://video.test/e/valid", "1", 0))));
        assertEquals(1, servers.size());
        assertEquals("Host ]; valid (Sub)", servers.get(0).getNombre());
    }

    @Test public void languagesUsePageLabelsAndDoNotInventUnknownSuffixes() throws Exception {
        String options = "<select id='deflang'><option value='2'>Español latino</option></select>";
        List<Server> servers = parse(doc(options + block(
                entry("Dub", "https://video.test/e/one", "2", 0),
                entry("Unknown", "https://video.test/e/two", "99", 0),
                entry("Absent", "https://video.test/e/three", "", 0))));
        assertEquals("Dub (Latino)", servers.get(0).getNombre());
        assertEquals("es", servers.get(0).getLanguage().getCode());
        assertEquals("Unknown", servers.get(1).getNombre());
        assertNull(servers.get(1).getLanguage());
        assertNull(servers.get(2).getLanguage());
    }

    @Test public void invalidSchemesCredentialsAndMissingHostsAreRejected() throws Exception {
        assertTrue(parse(doc(block(
                entry("Bad", "javascript:alert(1)", "1", 0),
                entry("Bad", "file:///video.mp4", "1", 0),
                entry("Bad", "https://user:secret@video.test/e/one", "1", 0),
                entry("Bad", "/relative", "1", 0)))).isEmpty());
    }

    @Test public void domainsAreMatchedByHostBoundaryNotSubstring() throws Exception {
        String payload = block(entry("VOE", "https://voe.sx/e/first", "1", 0));
        assertTrue(parse(Jsoup.parse(payload, "https://jkanime.net.evil.test/series/1/")).isEmpty());
        assertTrue(parse(Jsoup.parse(payload, "https://evil.test/?next=jkanime.net")).isEmpty());
        assertEquals(1, parse(Jsoup.parse(payload, "https://www.jkanime.net/series/1/")).size());
        assertEquals(1, parse(doc(block(entry("Valid", "https://mega.nz.example.test/e/first", "1", 0)))).size());
    }

    @Test public void av1AndOtherPagesDoNotConsumeJkMetadataOrNewDataIds() throws Exception {
        String payload = "<a class='servers' data-id='0'>Desu</a>" + block(entry("VOE", "https://voe.sx/e/first", "1", 0));
        for (String page : new String[]{"https://animeav1.com/media/series/1", "https://animev1.com/series/1",
                "https://latinoyt.com/series/1"}) {
            Document other = Jsoup.parse(payload, page);
            assertTrue(JKAnimeEpisodeServerParser.readNames(other).isEmpty());
            assertTrue(parse(other).isEmpty());
        }
    }
}
