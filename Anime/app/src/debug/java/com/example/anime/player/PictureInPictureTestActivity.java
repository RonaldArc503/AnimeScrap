package com.example.anime.player;

import android.os.Bundle;
import android.os.Handler;
import com.example.anime.activities.EpisodeDetailActivity;
import java.lang.reflect.Field;

/** Production player screen with the queued remote episode lookup removed for local-video tests. */
@androidx.media3.common.util.UnstableApi
public class PictureInPictureTestActivity extends EpisodeDetailActivity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            Field field = EpisodeDetailActivity.class.getDeclaredField("mainHandler"); field.setAccessible(true);
            ((Handler)field.get(this)).removeCallbacksAndMessages(null);
        } catch (Exception e) { throw new AssertionError(e); }
    }
}
