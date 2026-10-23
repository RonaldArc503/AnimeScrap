package com.example.anime;

import android.content.Context;
import android.view.ContextThemeWrapper;
import android.view.View;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import com.example.anime.adapters.FavoritesAdapter;
import com.example.anime.models.AnimeItem;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ProfileCardsLayoutTest {
    @Test public void sharedProfileCardsFitTwoColumnsAtNarrowAndNormalWidths() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
            Context context = new ContextThemeWrapper(InstrumentationRegistry.getInstrumentation().getTargetContext(), R.style.Theme_Anime);
            float density = context.getResources().getDisplayMetrics().density;
            for (int widthDp : new int[] {320, 360, 393}) {
                for (int count : new int[] {0, 1, 4}) {
                    RecyclerView grid = new RecyclerView(context);
                    grid.setLayoutManager(new GridLayoutManager(context, 2));
                    int padding = Math.round(16 * density);
                    grid.setPadding(padding, 0, padding, 0);
                    List<AnimeItem> items = new ArrayList<>();
                    for (int i = 0; i < count; i++) items.add(new AnimeItem("Ao no Hako Season 2 — un título suficientemente largo para dos líneas", "", "", "https://animeav1.com/media/test-" + i, 0));
                    grid.setAdapter(new FavoritesAdapter(context, items, null));
                    int width = Math.round(widthDp * density);
                    grid.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                            View.MeasureSpec.makeMeasureSpec(Math.round(900 * density), View.MeasureSpec.EXACTLY));
                    grid.layout(0, 0, width, grid.getMeasuredHeight());
                    assertEquals(count, grid.getChildCount());
                    if (count > 1) {
                        View left = grid.getChildAt(0), right = grid.getChildAt(1);
                        assertTrue("Overlap at " + widthDp + "dp", left.getRight() <= right.getLeft());
                        assertTrue(left.getLeft() >= padding); assertTrue(right.getRight() <= width - padding);
                        assertTrue(grid.getChildAt(2).getTop() >= Math.max(left.getBottom(), right.getBottom()));
                    }
                }
            }
        });
    }
}
