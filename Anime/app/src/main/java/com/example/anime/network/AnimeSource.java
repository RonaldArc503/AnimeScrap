package com.example.anime.network;

import com.example.anime.models.AnimeDetail;
import com.example.anime.models.AnimeItem;

import java.io.IOException;
import java.util.List;

/**
 * Contrato común para scrapers/fuentes de anime.
 */
public interface AnimeSource {
    List<AnimeItem> fetchByGenre(String genre, int page) throws IOException;
    AnimeDetail getDetail(String url) throws IOException;
    SourceEpisodeData getEpisode(String url) throws IOException;
    List<AnimeItem> search(String query) throws IOException;
}
