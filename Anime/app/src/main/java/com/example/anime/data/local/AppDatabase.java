package com.example.anime.data.local;

import android.content.Context;

import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;

import com.example.anime.data.local.dao.ContinueWatchingDao;
import com.example.anime.data.local.dao.FavoriteAnimeDao;
import com.example.anime.data.local.dao.WatchHistoryDao;
import com.example.anime.data.local.dao.WatchedEpisodeDao;
import com.example.anime.data.local.entity.ContinueWatchingEntity;
import com.example.anime.data.local.entity.FavoriteAnimeEntity;
import com.example.anime.data.local.entity.WatchHistoryEntity;
import com.example.anime.data.local.entity.WatchedEpisodeEntity;

/**
 * Base de datos Room local que reemplaza gradualmente SharedPreferences
 * para persistencia estructurada.
 *
 * Ventajas sobre SharedPreferences:
 * - Transacciones atómicas (sin race conditions)
 * - Queries con filtros y ordenamiento
 * - LiveData/Flow para UI reactiva
 * - Type safety
 */
@Database(
    entities = {
        FavoriteAnimeEntity.class,
        WatchHistoryEntity.class,
        ContinueWatchingEntity.class,
        WatchedEpisodeEntity.class
    },
    version = 7,
    exportSchema = false
)
public abstract class AppDatabase extends RoomDatabase {

    private static final String DB_NAME = "anime_app_db";
    private static volatile AppDatabase INSTANCE;

    public abstract FavoriteAnimeDao favoriteAnimeDao();
    public abstract WatchHistoryDao watchHistoryDao();
    public abstract ContinueWatchingDao continueWatchingDao();
    public abstract WatchedEpisodeDao watchedEpisodeDao();

    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                            context.getApplicationContext(),
                            AppDatabase.class,
                            DB_NAME
                    )
                    .fallbackToDestructiveMigration()
                    .allowMainThreadQueries()
                    .build();
                }
            }
        }
        return INSTANCE;
    }
}