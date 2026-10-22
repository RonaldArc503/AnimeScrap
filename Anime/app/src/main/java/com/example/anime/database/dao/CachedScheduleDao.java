package com.example.anime.database.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import com.example.anime.database.entities.CachedSchedule;
import java.util.List;

@Dao
public interface CachedScheduleDao {
    
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insert(CachedSchedule schedule);
    
    @Query("SELECT * FROM cached_schedules WHERE scheduleKey = :key LIMIT 1")
    CachedSchedule findByKey(String key);
    
    @Query("SELECT * FROM cached_schedules WHERE source = :source LIMIT 1")
    CachedSchedule findBySource(String source);
    
    @Query("SELECT * FROM cached_schedules")
    List<CachedSchedule> getAll();
    
    @Query("DELETE FROM cached_schedules WHERE scheduleKey = :key")
    void deleteByKey(String key);
    
    @Delete
    void delete(CachedSchedule schedule);
    
    @Query("DELETE FROM cached_schedules")
    void deleteAll();
    
    // The weekly calendar keeps its last successful snapshot for offline stale-while-revalidate.
    @Query("DELETE FROM cached_schedules WHERE scheduleKey NOT IN ('schedule_week_jkanime', 'schedule_week_anilist_v1') AND (strftime('%s', 'now') * 1000 - cachedAt) > (3 * 24 * 60 * 60 * 1000)")
    void deleteExpired();
    
    @Query("SELECT COUNT(*) FROM cached_schedules")
    int getCount();
}
