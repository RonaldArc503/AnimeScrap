package com.example.anime.data.local;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.example.anime.data.local.dao.ContinueWatchingDao;
import com.example.anime.data.local.dao.FavoriteAnimeDao;
import com.example.anime.data.local.dao.WatchHistoryDao;
import com.example.anime.data.local.dao.WatchedEpisodeDao;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;
import com.example.anime.data.sync.SyncOperation;
import com.example.anime.data.sync.SyncQueue;

@Database(
    entities = {
        FavoriteAnimeEntity.class,
        WatchHistoryEntity.class,
        ContinueWatchingEntity.class,
        WatchedEpisodeEntity.class,
        SyncOperation.class,
        com.example.anime.data.local.entity.WatchTrackingEntity.class
    },
    version = 10,
    exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {

    private static final String DB_NAME = "anime_app_v2.db";
    private static volatile AppDatabase INSTANCE;

    public abstract FavoriteAnimeDao favoriteAnimeDao();
    public abstract WatchHistoryDao watchHistoryDao();
    public abstract ContinueWatchingDao continueWatchingDao();
    public abstract WatchedEpisodeDao watchedEpisodeDao();
    public abstract SyncQueue syncQueue();
    public abstract com.example.anime.data.local.dao.WatchTrackingDao watchTrackingDao();

    public static final Migration MIGRATION_9_10 = new Migration(9, 10) {
        @Override public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS watch_tracking (animeId TEXT NOT NULL PRIMARY KEY, title TEXT, poster TEXT, detailUrl TEXT, source TEXT, stateJson TEXT, updatedAt INTEGER NOT NULL)");
        }
    };

    static final Migration MIGRATION_7_8 = new Migration(7, 8) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("CREATE TABLE IF NOT EXISTS `sync_queue` (" +
                    "`id` TEXT NOT NULL, " +
                    "`dataType` TEXT NOT NULL, " +
                    "`action` TEXT NOT NULL, " +
                    "`entityId` TEXT NOT NULL, " +
                    "`jsonPayload` TEXT, " +
                    "`priority` INTEGER NOT NULL DEFAULT 0, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "`retryCount` INTEGER NOT NULL DEFAULT 0, " +
                    "`lastError` TEXT, " +
                    "`nextRetryAt` INTEGER NOT NULL DEFAULT 0, " +
                    "PRIMARY KEY(`id`))");

            database.execSQL("ALTER TABLE `favorite_anime` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE `favorite_anime` ADD COLUMN `version` INTEGER NOT NULL DEFAULT 1");
            database.execSQL("ALTER TABLE `watch_history` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE `watch_history` ADD COLUMN `version` INTEGER NOT NULL DEFAULT 1");
            database.execSQL("ALTER TABLE `continue_watching` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE `continue_watching` ADD COLUMN `version` INTEGER NOT NULL DEFAULT 1");
            database.execSQL("ALTER TABLE `continue_watching` ADD COLUMN `progressPercent` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE `watched_episodes` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE `watched_episodes` ADD COLUMN `version` INTEGER NOT NULL DEFAULT 1");
            database.execSQL("ALTER TABLE `watched_episodes` ADD COLUMN `progressPercent` INTEGER NOT NULL DEFAULT 0");
        }
    };

    static final Migration MIGRATION_8_9 = new Migration(8, 9) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE `continue_watching` ADD COLUMN `broadcastDay` TEXT");
            database.execSQL("ALTER TABLE `continue_watching` ADD COLUMN `lastWeeklyEpisodeDetectedAt` INTEGER NOT NULL DEFAULT 0");
        }
    };

    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                            context.getApplicationContext(),
                            AppDatabase.class,
                            DB_NAME
                    )
                    .addMigrations(MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10)
                    .fallbackToDestructiveMigration()
                    .fallbackToDestructiveMigrationOnDowngrade()
                    .build();
                }
            }
        }
        return INSTANCE;
    }
}
