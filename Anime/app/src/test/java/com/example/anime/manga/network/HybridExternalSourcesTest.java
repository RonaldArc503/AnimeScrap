package com.example.anime.manga.network;
import com.example.anime.manga.models.MangaChapter;
import com.example.anime.manga.models.MangaItem;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;
public class HybridExternalSourcesTest {
    static class Gateway implements HybridMangaRepository.SourceGateway {
        final List<Integer> searches = new ArrayList<>(), reads = new ArrayList<>();
        boolean failFirst, emptyFirst, ambiguous;
        public void search(int source, String query, HybridMangaRepository.Callback<List<MangaItem>> cb) {
            searches.add(source);
            if (failFirst && source == 0) { cb.onError(new RuntimeException("offline")); return; }
            String prefix = new String[]{"onf_", "lat_", "tmo_"}[source];
            List<MangaItem> items = new ArrayList<>(); items.add(new MangaItem(prefix + "test", "Test Manga", "", ""));
            if (ambiguous && source == 0) items.add(new MangaItem(prefix + "edition", "Test Manga", "", ""));
            cb.onSuccess(items);
        }
        public void chapters(int source, String id, HybridMangaRepository.Callback<List<MangaChapter>> cb) {
            reads.add(source);
            if (emptyFirst && source == 0) { cb.onSuccess(Collections.emptyList()); return; }
            MangaChapter ch = new MangaChapter(); ch.setId(id + "_ch_" + (source + 1)); ch.setChapterNumber(String.valueOf(source + 1));
            cb.onSuccess(Collections.singletonList(ch));
        }
    }
    static class Result implements HybridMangaRepository.Callback<List<MangaChapter>> {
        List<MangaChapter> chapters; Exception error; boolean current = true; int choices;
        public void onSuccess(List<MangaChapter> value) { chapters = value; }
        public void onError(Exception error) { this.error = error; }
        public boolean isCurrent() { return current; }
        public void onCandidates(String source, List<MangaItem> candidates, java.util.function.Consumer<MangaItem> selection) {
            choices++; selection.accept(candidates.get(1));
        }
    }
    @Test public void catalogIdReadsOnlyThreeExternalSourcesAndCachesResult() {
        Gateway gateway = new Gateway(); HybridMangaRepository repo = new HybridMangaRepository(gateway, Runnable::run);
        Result result = new Result(); repo.getHybridChapters("dex-uuid", "Test Manga", null, result);
        assertNull(result.error); assertEquals(3, result.chapters.size()); assertEquals(Arrays.asList(0,1,2), gateway.reads);
        for (MangaChapter chapter : result.chapters) { assertNotEquals(MangaChapter.SOURCE_MANGADEX, chapter.getSource()); assertEquals("es", chapter.getTranslatedLanguage()); }
        repo.getHybridChapters("dex-uuid", "Test Manga", null, new Result()); assertEquals(3, gateway.reads.size());
        repo.invalidateCache("dex-uuid"); repo.getHybridChapters("dex-uuid", "Test Manga", null, new Result()); assertEquals(6, gateway.reads.size());
    }
    @Test public void unavailableOrEmptyPrimaryStillAllowsOtherSources() {
        for (boolean fail : new boolean[]{true,false}) {
            Gateway gateway = new Gateway(); gateway.failFirst = fail; gateway.emptyFirst = !fail;
            Result result = new Result(); new HybridMangaRepository(gateway, Runnable::run).getHybridChapters("uuid", "Test Manga", null, result);
            assertNull(result.error); assertEquals(2, result.chapters.size());
        }
    }
    @Test public void ambiguousEditionsRequireChoiceBeforeLoadingChapters() {
        Gateway gateway = new Gateway(); gateway.ambiguous = true; Result result = new Result();
        new HybridMangaRepository(gateway, Runnable::run).getHybridChapters("uuid", "Test Manga", null, result);
        assertEquals(1, result.choices); assertTrue(result.chapters.get(0).getId().contains("edition"));
    }
    @Test public void obsoleteRequestNeverStartsSourceCalls() {
        Gateway gateway = new Gateway(); Result result = new Result(); result.current = false;
        new HybridMangaRepository(gateway, Runnable::run).getHybridChapters("uuid", "Test Manga", null, result);
        assertTrue(gateway.searches.isEmpty()); assertNull(result.chapters);
    }
    @Test public void englishComplementsMissingChaptersWhileSpanishWinsDuplicates() {
        Gateway gateway = new Gateway() {
            @Override public void english(String id, String title, List<String> aliases, HybridMangaRepository.Callback<List<MangaChapter>> callback) {
                List<MangaChapter> chapters = new ArrayList<>();
                for (int i = 1; i <= 5; i++) { MangaChapter c = new MangaChapter(); c.setId("mf_test_ch_" + i); c.setChapterNumber("" + i); c.setTranslatedLanguage("en"); c.setSource(MangaChapter.SOURCE_MANGAFIRE); chapters.add(c); }
                callback.onSuccess(chapters);
            }
        };
        Result result = new Result(); new HybridMangaRepository(gateway, Runnable::run).getHybridChapters("uuid", "Test Manga", null, result);
        assertEquals(5, result.chapters.size()); assertEquals("es", result.chapters.get(2).getTranslatedLanguage());
        assertEquals("en", result.chapters.get(3).getTranslatedLanguage());
    }
    @Test public void englishFailureDoesNotDiscardSpanishChapters() {
        Gateway gateway = new Gateway() {
            @Override public void english(String id, String title, List<String> aliases, HybridMangaRepository.Callback<List<MangaChapter>> callback) { callback.onError(new RuntimeException("verification")); }
        };
        Result result = new Result(); new HybridMangaRepository(gateway, Runnable::run).getHybridChapters("uuid", "Test Manga", null, result);
        assertNull(result.error); assertEquals(3, result.chapters.size());
    }
}
