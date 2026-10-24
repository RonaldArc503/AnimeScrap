package com.example.anime.home;

import com.example.anime.models.AnimeItem;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class HomeItemSnapshotTest {
    private AnimeItem item() { return new AnimeItem("Naruto", "1", "poster", "https://example/anime/naruto", 0); }
    @Test public void equalDataDoesNotRequireSameObject() {
        assertEquals(HomeItemSnapshot.capture(Arrays.asList(item())), HomeItemSnapshot.capture(Arrays.asList(item())));
    }
    @Test public void mutationOfSharedItemOrSeasonListIsDetected() {
        AnimeItem value = item(); value.setSeasonUrls(new ArrayList<>(Arrays.asList("season1")));
        List<HomeItemSnapshot> before = HomeItemSnapshot.capture(Arrays.asList(value));
        value.setSinopsis("Changed"); value.getSeasonUrls().add("season2");
        assertNotEquals(before, HomeItemSnapshot.capture(Arrays.asList(value)));
    }
    @Test public void sameTitleFromDifferentSourceIsNotSameIdentity() {
        AnimeItem a = item(), b = item(); a.setFuente("animeav1"); b.setFuente("jkanime");
        assertNotEquals(HomeItemSnapshot.capture(Arrays.asList(a)).get(0).identity,
                HomeItemSnapshot.capture(Arrays.asList(b)).get(0).identity);
    }
}
