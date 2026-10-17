package com.example.anime.data.local.dao;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.example.anime.data.local.entity.WatchTrackingEntity;
import java.util.List;

@Dao
public interface WatchTrackingDao {
    @Query("SELECT * FROM watch_tracking") List<WatchTrackingEntity> getAll();
    @Query("SELECT * FROM watch_tracking WHERE animeId = :id LIMIT 1") WatchTrackingEntity get(String id);
    @Insert(onConflict = OnConflictStrategy.REPLACE) void save(WatchTrackingEntity entity);
    @Query("DELETE FROM watch_tracking") void clear();
}
