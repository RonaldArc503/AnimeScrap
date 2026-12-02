package com.example.anime.qa;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.withId;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Context;

import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.anime.FavoritesManager;
import com.example.anime.MainActivity;
import com.example.anime.R;
import com.example.anime.WatchedManager;
import com.example.anime.auth.FirebaseAuthService;
import com.example.anime.auth.LocalAccountData;
import com.example.anime.data.local.LocalPersistenceManager;
import com.example.anime.data.models.ContinueWatchingEntry;
import com.example.anime.data.models.FavoriteAnime;
import com.example.anime.data.models.WatchHistoryEntry;
import com.example.anime.data.models.WatchedEpisode;
import com.example.anime.data.sync.SyncManager;
import com.example.anime.manga.managers.MangaFavoritesManager;
import com.example.anime.manga.managers.MangaProgressManager;
import com.example.anime.manga.models.MangaFavorite;
import com.example.anime.manga.models.MangaProgress;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.FirebaseApp;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.Source;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(AndroidJUnit4.class)
public class AccountSwitchDeviceTest {
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Test
    public void eachAccountRestoresOnlyItsOwnAnimeAndManga() throws Exception {
        assumeTrue("Use the isolated Firebase Auth and Firestore emulators",
                "true".equals(InstrumentationRegistry.getArguments().getString("accountSwitchEmulators")));
        assertEquals(AnimeTestRunner.DEMO_PROJECT, FirebaseApp.getInstance().getOptions().getProjectId());
        FirebaseAuth auth = FirebaseAuth.getInstance();
        FirebaseFirestore firestore = FirebaseFirestore.getInstance();
        String password = "isolated-test-password";
        String suffix = UUID.randomUUID().toString();
        String emailA = "a-" + suffix + "@example.test";
        String emailB = "b-" + suffix + "@example.test";

        awaitReady();
        assertEmptyLibrary();
        String uidA = await(auth.createUserWithEmailAndPassword(emailA, password)).getUser().getUid();
        awaitReady();
        seed(firestore, uidA, "a");
        syncLibrary();
        assertLibrary("a", "b");

        String localOnlyUrl = "https://jkanime.net/local-test-anime/1/";
        WatchedManager.replaceWatchedUrls(context, java.util.Collections.singleton(localOnlyUrl));
        assertTrue(WatchedManager.getWatchedUrls(context).contains(localOnlyUrl));
        try (ActivityScenario<MainActivity> activity = ActivityScenario.launch(MainActivity.class)) {
            onView(withId(R.id.nav_profile)).perform(click());
            onView(withId(R.id.btnLogout)).perform(click());
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click());
        }
        awaitReady();
        assertEmptyLibrary();
        assertFalse(WatchedManager.getWatchedUrls(context).contains(localOnlyUrl));

        String uidB = await(auth.createUserWithEmailAndPassword(emailB, password)).getUser().getUid();
        awaitReady();
        syncLibrary();
        assertEmptyLibrary();
        assertTrue(await(animeFavorites(firestore, uidB).collection("items").get(Source.SERVER)).isEmpty());
        seed(firestore, uidB, "b");
        logout();
        await(auth.signInWithEmailAndPassword(emailB, password));
        awaitReady();
        assertEmptyLibrary();
        syncLibrary();
        assertLibrary("b", "a");

        logout();
        await(auth.signInWithEmailAndPassword(emailA, password));
        awaitReady();
        assertEmptyLibrary();
        syncLibrary();
        assertLibrary("a", "b");
        assertTrue(await(animeFavorites(firestore, uidA).collection("items").document("anime-a")
                .get(Source.SERVER)).exists());
        assertTrue(await(firestore.collection("users").document(uidA).collection("manga_favorites")
                .document("manga-a").get(Source.SERVER)).exists());
        logout();
    }

    private static <T> T await(Task<T> task) throws Exception {
        return Tasks.await(task, 15, TimeUnit.SECONDS);
    }

    private void logout() throws Exception {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                FirebaseAuthService.getInstance(context).logout());
        awaitReady();
    }

    private void awaitReady() throws Exception {
        CountDownLatch ready = new CountDownLatch(1);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() ->
                LocalAccountData.whenReady(context, ready::countDown));
        assertTrue("Local account transition completed", ready.await(30, TimeUnit.SECONDS));
    }

    private void syncLibrary() throws Exception {
        CountDownLatch loaded = new CountDownLatch(3);
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            SyncManager.getInstance(context).syncOnLogin(loaded::countDown);
            MangaFavoritesManager.getInstance(context).syncFromFirestore(loaded::countDown);
            MangaProgressManager.getInstance(context).syncFromFirestore(loaded::countDown);
        });
        assertTrue("Anime and manga synchronization completed", loaded.await(30, TimeUnit.SECONDS));
    }

    private void assertEmptyLibrary() {
        assertTrue(LocalPersistenceManager.getInstance(context).getFavorites().isEmpty());
        assertTrue(LocalPersistenceManager.getInstance(context).getWatchHistory().isEmpty());
        assertTrue(LocalPersistenceManager.getInstance(context).getContinueWatching().isEmpty());
        assertTrue(LocalPersistenceManager.getInstance(context).getWatchedEpisodes().isEmpty());
        assertEquals(0, FavoritesManager.count(context));
        assertTrue(MangaFavoritesManager.getInstance(context).getAllFavorites().isEmpty());
        assertTrue(MangaProgressManager.getInstance(context).getAllProgress().isEmpty());
        assertFalse(MangaProgressManager.getInstance(context).isChapterRead("manga-a", "chapter-a"));
    }

    private void assertLibrary(String own, String other) {
        LocalPersistenceManager local = LocalPersistenceManager.getInstance(context);
        assertEquals(1, local.getFavorites().size());
        assertEquals("anime-" + own, local.getFavorites().get(0).getAnimeId());
        assertEquals(1, FavoritesManager.count(context));
        assertEquals("Anime " + own, FavoritesManager.getFavorites(context).get(0).getTitulo());
        assertEquals(1, local.getWatchHistory().size());
        assertEquals("anime-" + own, local.getWatchHistory().get(0).getAnimeId());
        assertEquals(1, local.getContinueWatching().size());
        assertEquals(125000L, local.getContinueWatching().get(0).getProgressMs());
        assertEquals(1, local.getWatchedEpisodes().size());
        assertTrue(WatchedManager.getWatchedUrls(context).contains("https://jkanime.net/anime-" + own + "/1/"));
        assertFalse(WatchedManager.getWatchedUrls(context).contains("https://jkanime.net/anime-" + other + "/1/"));
        MangaFavoritesManager favorites = MangaFavoritesManager.getInstance(context);
        assertEquals(1, favorites.getFavoritesCount());
        assertTrue(favorites.isFavorite("manga-" + own));
        assertFalse(favorites.isFavorite("manga-" + other));
        MangaProgressManager progress = MangaProgressManager.getInstance(context);
        assertNotNull(progress.getProgress("manga-" + own));
        assertEquals(1, progress.getAllProgress().size());
        assertTrue(progress.isChapterRead("manga-" + own, "chapter-" + own));
        assertFalse(progress.isChapterRead("manga-" + other, "chapter-" + other));
    }

    private static DocumentReference animeFavorites(FirebaseFirestore firestore, String uid) {
        return firestore.collection("users").document(uid).collection("data").document("favorites");
    }

    private static void seed(FirebaseFirestore firestore, String uid, String tag) throws Exception {
        String animeId = "anime-" + tag;
        String mangaId = "manga-" + tag;
        String chapterId = "chapter-" + tag;
        String title = "Anime " + tag;
        String detailUrl = "https://jkanime.net/" + animeId + "/";
        await(animeFavorites(firestore, uid).collection("items").document(animeId).set(
                new FavoriteAnime(animeId, title, "", detailUrl, "", "")));
        DocumentReference user = firestore.collection("users").document(uid);
        WatchHistoryEntry history = new WatchHistoryEntry(animeId, title, "", detailUrl, "jkanime");
        history.setLastEpisodeUrl(detailUrl + "2/");
        history.setLastEpisodeNumber(2);
        history.setProgressMs(125000L);
        history.setDurationMs(1400000L);
        await(user.collection("data").document("watchHistory").collection("items").document(animeId).set(history));
        ContinueWatchingEntry continuation = new ContinueWatchingEntry(animeId, title, "", detailUrl, "jkanime");
        continuation.setEpisodeUrl(detailUrl + "2/");
        continuation.setEpisodeNumber(2);
        continuation.setProgressMs(125000L);
        continuation.setDurationMs(1400000L);
        await(user.collection("data").document("continueWatching").collection("items").document(animeId).set(continuation));
        WatchedEpisode watched = new WatchedEpisode(detailUrl + "1/", detailUrl, 1, uid);
        watched.setAnimeTitle(title);
        await(user.collection("data").document("watchedEpisodes").collection("items").document(animeId).set(watched));
        await(user.collection("manga_favorites").document(mangaId)
                .set(new MangaFavorite(mangaId, "Manga " + tag, "", "", "")));
        await(user.collection("manga_continue_reading").document(mangaId)
                .set(new MangaProgress(mangaId, "Manga " + tag, "", chapterId, "1", "", 3, 12)));
        await(user.collection("manga_read_chapters").document(mangaId + "_" + chapterId)
                .set(Map.of("mangaId", mangaId, "chapterId", chapterId, "readAt", System.currentTimeMillis())));
    }
}
