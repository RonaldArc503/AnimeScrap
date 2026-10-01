package com.example.anime.database;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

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
    version = 2,
    exportSchema = false
)
public abstract class CacheDatabase extends RoomDatabase {
    
    public static final String DATABASE_NAME = "anime_app_db";
    
    private static volatile CacheDatabase INSTANCE;

    static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE cached_anime_details ADD COLUMN cacheVersion INTEGER NOT NULL DEFAULT 1");
            database.execSQL("ALTER TABLE cached_episode_lists ADD COLUMN cacheVersion INTEGER NOT NULL DEFAULT 1");
            database.execSQL("ALTER TABLE cached_search_results ADD COLUMN cacheVersion INTEGER NOT NULL DEFAULT 1");
            database.execSQL("ALTER TABLE cached_schedules ADD COLUMN cacheVersion INTEGER NOT NULL DEFAULT 1");
        }
    };
    
    // DAOs
    public abstract CachedAnimeDetailDao cachedAnimeDetailDao();
    public abstract CachedEpisodeListDao cachedEpisodeListDao();
    public abstract CachedSearchResultDao cachedSearchResultDao();
    public abstract CachedScheduleDao cachedScheduleDao();
    
    /**
     * Get singleton instance of CacheDatabase
     * Thread-safe implementation using double-checked locking
     */
    public static CacheDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (CacheDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                            context.getApplicationContext(),
                            CacheDatabase.class,
                            DATABASE_NAME
                        )
                        .addMigrations(MIGRATION_1_2)
                        .fallbackToDestructiveMigration()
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
