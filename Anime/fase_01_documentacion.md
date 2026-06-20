# FASE 1: Infraestructura y Capa de Datos Unificada

## 🌟 Objetivo
Crear toda la base técnica del nuevo sistema de persistencia sin modificar el código existente. Esto asegura que las fases posteriores puedan migrar gradualmente usando estos nuevos servicios.

## 📁 Archivos creados (nuevos)

### 1.1 Dependencias (modificado)
- **`app/build.gradle`**: Se agregaron:
  - `firebase-firestore:25.0.0` - Cliente de Cloud Firestore
  - `work-runtime:2.9.0` - WorkManager para background sync

### 1.2 Modelos de datos remotos (`data/models/`)
| Archivo | Propósito |
|---------|-----------|
| `UserProfile.java` | Perfil de usuario + preferencias (audioLanguage, ultraStableWebView, autoPlay, autoNextEpisode) |
| `FavoriteAnime.java` | Anime favorito con animeId como PK normalizado |
| `WatchHistoryEntry.java` | **UNIFICACIÓN** de historial + progreso exacto + posición. Tiene: progressMs, durationMs, progressPercent, completed |
| `ContinueWatchingEntry.java` | "Continuar viendo" con episodeUrl, progressMs, durationMs, hasNewEpisode |

### 1.3 Servicio remoto (`data/remote/`)
| Archivo | Propósito |
|---------|-----------|
| `FirestoreService.java` | Singleton que centraliza TODAS las operaciones Firestore. Incluye batch writes atómicos, CRUD por colección (favorites, watchHistory, continueWatching), listeners en tiempo real, y normalizeUrlToId() |

### 1.4 Entidades Room (`data/local/entity/`)
| Archivo | Tabla SQL |
|---------|-----------|
| `FavoriteAnimeEntity.java` | `favorite_anime` |
| `WatchHistoryEntity.java` | `watch_history` |
| `ContinueWatchingEntity.java` | `continue_watching` |
| `WatchedEpisodeEntity.java` | `watched_episodes` |

### 1.5 DAOs Room (`data/local/dao/`)
| Archivo | Queries principales |
|---------|-------------------|
| `FavoriteAnimeDao.java` | getAll, getById, exists, insert, deleteById |
| `WatchHistoryDao.java` | getAll, getInProgress, getCompleted, getProgress, insert, update, delete |
| `ContinueWatchingDao.java` | getAll, getById, getWithNewEpisodes, insert, update, delete |
| `WatchedEpisodeDao.java` | getAll, getByUrl, isWatched, getByAnime, insert, deleteByUrl |

### 1.6 Base de datos local (`data/local/`)
| Archivo | Propósito |
|---------|-----------|
| `AppDatabase.java` | Singleton Room Database con version 1, fallbackToDestructiveMigration |
| `LocalPersistenceManager.java` | Fachada unificada que REEMPLAZARÁ a: FavoritesManager, WatchedManager, WatchedHistoryManager, CompletedManager, ProgressManager, ContinueWatchingManager, PositionRestorer, WatchProgressManager |

### 1.7 Sincronización (`data/sync/`)
| Archivo | Propósito |
|---------|-----------|
| `SyncManager.java` | Orquestador de sync con debounce por tipo de dato (favoritos: 0ms, progreso: 5s, historial: 2s, continue: 3s), network-aware, flush forzado post-login |

## 🔄 Flujo de datos (nuevo)

```
UI (Fragment/Activity)
  │
  ▼
LocalPersistenceManager (Room, transacciones atómicas)
  │
  ├──> Guardar en SQLite local (instantáneo, sin race conditions)
  │
  └──> SyncManager.enqueueXxx() (debounce + cola)
        │
        └──> FirestoreService.saveXxx() (Firestore batch writes)
```

## ✅ Estado de la Fase 1: COMPLETADA

## 📋 Pendiente para Fase 2
- Modificar `FirebaseAuthService.java` para usar `FirestoreService` en lugar de Realtime Database
- Reemplazar `User.java` por `UserProfile.java`
- Actualizar `ProfileFragment.java` y `LoginActivity.java`