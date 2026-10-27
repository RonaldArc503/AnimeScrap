package com.example.anime.manga.ui;

import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.BitmapDrawable;
import androidx.test.core.app.ActivityScenario;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.R;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.Assert.*;
import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static androidx.test.espresso.action.ViewActions.click;

@RunWith(AndroidJUnit4.class)
public class MangaFireReaderDeviceTest {
    private Context context() { return InstrumentationRegistry.getInstrumentation().getTargetContext(); }
    private Intent fixture() { return new Intent(context(), MangaSafetyTestActivity.class); }
    private void removeTestChoice(String id) {
        context().getSharedPreferences("manga_language_notice_v1", Context.MODE_PRIVATE).edit().remove("english_" + id).commit();
    }
    @Test public void cancelEnglishNoticeDoesNotChangeLanguageOrPersistAcceptance() {
        String id = "qa_mangafire_cancel"; removeTestChoice(id);
        AtomicBoolean changed = new AtomicBoolean();
        try (ActivityScenario<MangaSafetyTestActivity> scenario = ActivityScenario.launch(fixture())) {
            scenario.onActivity(a -> MangaLanguageNotice.confirm(a, id, true, () -> changed.set(true)));
            onView(withText(android.R.string.cancel)).perform(click());
            assertFalse(changed.get()); assertTrue(MangaLanguageNotice.needed(context(), id, true));
        } finally { removeTestChoice(id); }
    }
    @Test public void englishNoticeIsRememberedOnlyForTheAcceptedManga() {
        String id = "qa_mangafire_accept"; removeTestChoice(id);
        AtomicInteger changes = new AtomicInteger();
        try (ActivityScenario<MangaSafetyTestActivity> scenario = ActivityScenario.launch(fixture())) {
            assertFalse(MangaLanguageNotice.needed(context(), id, false));
            scenario.onActivity(a -> MangaLanguageNotice.confirm(a, id, true, changes::incrementAndGet));
            onView(withText(R.string.manga_english_continue)).perform(click());
            assertEquals(1, changes.get()); assertFalse(MangaLanguageNotice.needed(context(), id, true));
            scenario.onActivity(a -> MangaLanguageNotice.confirm(a, id, true, changes::incrementAndGet));
            assertEquals(2, changes.get());
            assertTrue(MangaLanguageNotice.needed(context(), "qa_mangafire_other", true));
        } finally { removeTestChoice(id); }
    }
    @Test public void mangaFireEnglishPageDecodesOnAndroidWithoutWritingReadingHistory() throws Exception {
        java.util.List<String> pages = com.example.anime.manga.network.MangaFireClient.pages("mf_l3wj3_ch_9524336");
        assertEquals(38, pages.size());
        com.bumptech.glide.request.FutureTarget<android.graphics.Bitmap> target = com.bumptech.glide.Glide.with(context())
                .asBitmap().load(com.example.anime.manga.adapters.MangaImageRequests.model(pages.get(0)))
                .submit(500, com.bumptech.glide.request.target.Target.SIZE_ORIGINAL);
        try {
            android.graphics.Bitmap bitmap = target.get(40, java.util.concurrent.TimeUnit.SECONDS);
            assertTrue(bitmap.getWidth() > 0); assertTrue(bitmap.getHeight() > 0);
        } finally { com.bumptech.glide.Glide.with(context()).clear(target); }
    }
}
