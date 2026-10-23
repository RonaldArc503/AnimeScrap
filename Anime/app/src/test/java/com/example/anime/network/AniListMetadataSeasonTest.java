package com.example.anime.network;

import com.google.gson.JsonParser;
import org.junit.Test;
import static org.junit.Assert.*;

public class AniListMetadataSeasonTest {
    @Test public void firstSeasonResponseCannotSupplySecondSeasonStatus() {
        assertFalse(AniListApiClient.metadataMatchesSeason("Ao no Hako Season 2",
                JsonParser.parseString("{\"id\":170942,\"title\":{\"romaji\":\"Ao no Hako\",\"english\":\"Blue Box\"},\"status\":\"FINISHED\"}").getAsJsonObject()));
    }
    @Test public void exactSecondSeasonResponseIsAccepted() {
        assertTrue(AniListApiClient.metadataMatchesSeason("Ao no Hako Season 2",
                JsonParser.parseString("{\"id\":189123,\"title\":{\"romaji\":\"Ao no Hako Season 2\"},\"status\":\"RELEASING\"}").getAsJsonObject()));
    }
    @Test public void exactAliasRetainsSeasonIdentity() {
        assertTrue(AniListApiClient.metadataMatchesSeason("Blue Box Season 2",
                JsonParser.parseString("{\"title\":{\"romaji\":\"Ao no Hako Season 2\"},\"synonyms\":[\"Blue Box Season 2\"]}").getAsJsonObject()));
        assertFalse(AniListApiClient.metadataMatchesSeason("Blue Box Season 2",
                JsonParser.parseString("{\"title\":{\"romaji\":\"Ao no Hako\"},\"synonyms\":[\"Blue Box\"]}").getAsJsonObject()));
    }
}
