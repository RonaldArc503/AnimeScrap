package com.example.anime.data.local.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;

import com.example.anime.data.local.entity.FavoriteAnimeEntity;

import java.util.List;

@Dao
public interface FavoriteAnimeDao {

    @Query("SELECT * FROM favorite_anime ORDER BY addedAt DESC")
    List<FavoriteAnimeEntity> getAll();

    @Query("SELECT * FROM favorite_anime WHERE animeId = :animeId LIMIT 1")
    FavoriteAnimeEntity getById(String animeId);

    @Query("SELECT COUNT(*) > 0 FROM favorite_anime WHERE animeId = :animeId")
    boolean exists(String animeId);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(FavoriteAnimeEntity entity);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertAll(List<FavoriteAnimeEntity> entities);

    @Delete
    void delete(FavoriteAnimeEntity entity);

    @Query("DELETE FROM favorite_anime WHERE animeId = :animeId")
    void deleteById(String animeId);

    @Query("DELETE FROM favorite_anime")
    void deleteAll();

    @Query("SELECT COUNT(*) FROM favorite_anime")
    int count();
}