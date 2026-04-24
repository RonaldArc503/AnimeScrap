package com.example.anime.database;

import android.content.Context;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import com.example.anime.database.entities.CachedAnimeDetail;
import com.example.anime.database.entities.CachedEpisodeList;
import com.example.anime.database.entities.CachedSchedule;
import com.example.anime.database.entities.CachedSearchResult;
import com.example.anime.database.dao.CachedAnimeDetailDao;
import com.example.anime.database.dao.CachedEpisodeListDao;
import com.example.anime.database.dao.CachedSearchResultDao;
import com.example.anime.database.dao.CachedScheduleDao;

@Database(
    entities = {
        CachedAnimeDetail.class,
        CachedEpisodeList.class,
        CachedSearchResult.class,
        CachedSchedule.class
    },
    version = 1,
    exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {
    
    public static final String DATABASE_NAME = "anime_app_db";
    
    private static volatile AppDatabase INSTANCE;
    
    // DAOs
    public abstract CachedAnimeDetailDao cachedAnimeDetailDao();
    public abstract CachedEpisodeListDao cachedEpisodeListDao();
    public abstract CachedSearchResultDao cachedSearchResultDao();
    public abstract CachedScheduleDao cachedScheduleDao();
    
    /**
     * Get singleton instance of AppDatabase
     * Thread-safe implementation using double-checked locking
     */
    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                            context.getApplicationContext(),
                            AppDatabase.class,
                            DATABASE_NAME
                        )
                        .fallbackToDestructiveMigration() // Allow destructive migrations in dev
                        .build();
                }
            }
        }
        return INSTANCE;
    }
    
    /**
     * Clear all cached data from all tables
     */
    public void clearAllCache() {
        cachedAnimeDetailDao().deleteAll();
        cachedEpisodeListDao().deleteAll();
        cachedSearchResultDao().deleteAll();
        cachedScheduleDao().deleteAll();
    }
    
    /**
     * Clear only expired entries from all tables
     * Should be called periodically (e.g., on app startup)
     */
    public void clearExpiredCache() {
        cachedAnimeDetailDao().deleteExpired();
        cachedEpisodeListDao().deleteExpired();
        cachedSearchResultDao().deleteExpired();
        cachedScheduleDao().deleteExpired();
    }
}
