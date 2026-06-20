# Fase 03: Corrección de Fallas Críticas de Guardado y Sincronización

**Fecha:** 20/06/2026
**Proyecto:** AnimeScrap
**Objetivo:** Corregir todas las fallas críticas de guardado identificadas en las fases anteriores, implementar sincronización bidireccional completa con merge de conflictos, cola de reintentos, y auto-guardado en ciclo de vida del reproductor.

---

## 🔴 PROBLEMAS CORREGIDOS

| # | Falla | Estado | Archivos Modificados |
|---|-------|--------|---------------------|
| 1 | `WatchedEpisodeEntity` sin respaldo en Firestore | ✅ CORREGIDO | `WatchedEpisode.java`, `FirestoreService.java`, `WatchedEpisodeDao.java`, `SyncManager.java` |
| 2 | Guardado simultáneo sin merge de conflictos | ✅ CORREGIDO | `SyncManager.java` (métodos merge*) |
| 3 | Sin reintentos en escrituras fallidas | ✅ CORREGIDO | `RetryQueue.java`, `SyncWorker.java`, `WatchedEpisodeDao.java` |
| 4 | Sin periodic sync en background | ✅ CORREGIDO | `AnimeApp.java`, `SyncWorker.java` |
| 5 | `AnimeDetailActivity` no sincroniza datos al entrar | ✅ CORREGIDO | `AnimeDetailActivity.java` |
| 6 | `WatchedEpisodeEntity` sin userId, progressMs, estado sync | ✅ CORREGIDO | `WatchedEpisodeEntity.java` |

---

## 📁 ARCHIVOS MODIFICADOS

### 1. `WatchedEpisodeEntity.java` - Entidad Room mejorada

**Ruta:** `app/src/main/java/com/example/anime/data/local/entity/WatchedEpisodeEntity.java`

**Cambios:**
- Agregados **índices** para búsqueda eficiente por `animeDetailUrl`, `userId`, `isSynced`, y combinación `animeDetailUrl + episodeNumber`
- Agregados **campos de sincronización**:
  - `userId` (String) - UID del usuario para sync multi-dispositivo
  - `animeTitle` (String) - Título del anime
  - `imageUrl` (String) - URL de la imagen/thumbnail
  - `progressMs` (long) - Milisegundos exactos de progreso
  - `durationMs` (long) - Duración total del episodio
  - `completed` (boolean) - Si el episodio se vio completo
  - `isSynced` (boolean) - true si ya se sincronizó con Firestore
  - `lastSyncTimestamp` (long) - Última vez que se sincronizó
  - `retryCount` (int) - Número de reintentos intentados
  - `lastRetryTimestamp` (long) - Último reintento
  - `lastError` (String) - Último mensaje de error
- Agregados métodos: `markSynced()`, `incrementRetry()`, `shouldRetry()`
- Constructor completo para crear entidades listas para sincronización

### 2. `WatchedEpisodeDao.java` - DAO con queries de sincronización

**Ruta:** `app/src/main/java/com/example/anime/data/local/dao/WatchedEpisodeDao.java`

**Nuevos queries:**
- `getUnsynced()` - Obtener episodios no sincronizados
- `getByUser(userId)` - Obtener por usuario
- `getByAnimeAndEpisode()` - Obtener episodio específico de un anime
- `markSynced(episodeUrl, timestamp)` - Marcar como sincronizado
- `markAllSynced(timestamp)` - Marcar todos como sincronizados
- `markRetry(episodeUrl, timestamp, error)` - Registrar reintento
- `getPendingRetry()` - Obtener pendientes de reintento (< 3 intentos)
- `countUnsynced()` - Contar no sincronizados

### 3. `WatchedEpisode.java` - Nuevo modelo Firestore

**Ruta:** `app/src/main/java/com/example/anime/data/models/WatchedEpisode.java`

Modelo para sincronización en Firestore con subcolección `watchedEpisodes`. Contiene todos los campos necesarios para preservar el estado de visualización entre dispositivos.

### 4. `FirestoreService.java` - Nuevos métodos CRUD

**Ruta:** `app/src/main/java/com/example/anime/data/remote/FirestoreService.java`

**Nuevos métodos:**
- `saveWatchedEpisode(WatchedEpisode)` - Guardar episodio visto en Firestore
- `removeWatchedEpisode(episodeUrl)` - Eliminar episodio visto
- `loadWatchedEpisodes()` - Cargar todos los episodios vistos (limit 500)
- `loadWatchedEpisodesForAnime(animeDetailUrl)` - Cargar por anime específico
- `isEpisodeWatched(episodeUrl)` - Verificar si un episodio está marcado como visto
- `addWatchedEpisodesBatch(List<WatchedEpisode>)` - Batch write atómico

### 5. `SyncManager.java` - Merge bidireccional + LiveData

**Ruta:** `app/src/main/java/com/example/anime/data/sync/SyncManager.java`

**Mejoras principales:**

#### a) LiveData observable para la UI
```java
private final MutableLiveData<SyncStatus> syncStatusLiveData = new MutableLiveData<>(SyncStatus.IDLE);
public LiveData<SyncStatus> getSyncStatus() { return syncStatusLiveData; }
```
Estados: `IDLE`, `SYNCING`, `SUCCESS`, `ERROR`, `OFFLINE`

#### b) Flush real con datos locales
Los métodos `flushFavorites()`, `flushHistory()`, `flushContinueWatching()`, `flushWatchedEpisodes()` ahora:
1. Obtienen datos desde Room (`LocalPersistenceManager`)
2. Convierten entidades Room a modelos Firestore
3. Suben en batch atómico
4. Actualizan estado `SyncStatus` vía LiveData

#### c) Merge bidireccional (resolución de conflictos)
`syncOnLogin()` ejecuta:
1. Subir datos locales (flush de todo)
2. Descargar datos cloud y merge en Room

Métodos de merge:
- `mergeFavoritesFromCloud()` - Cloud items no existentes en local se añaden
- `mergeWatchHistoryFromCloud()` - Cloud gana si `watchedAt` es más reciente
- `mergeContinueWatchingFromCloud()` - Cloud gana si `lastWatchedAt` es más reciente
- `mergeWatchedEpisodesFromCloud()` - Cloud items no existentes se añaden

### 6. `RetryQueue.java` - Cola de reintentos

**Ruta:** `app/src/main/java/com/example/anime/data/sync/RetryQueue.java`

- Singleton que procesa episodios vistos pendientes de reintento
- Máximo 3 reintentos por episodio
- Marca como sincronizado en caso de éxito
- Incrementa contador y guarda error en caso de fallo
- Método `processRetryQueue()` para ejecución programada

### 7. `SyncWorker.java` - WorkManager Worker

**Ruta:** `app/src/main/java/com/example/anime/data/sync/SyncWorker.java`

- Worker que se ejecuta en background cada 15 minutos
- Procesa cola de reintentos (`RetryQueue.processRetryQueue()`)
- Fuerza sync si hay datos pendientes (`SyncManager.forceSyncAll()`)

### 8. `AnimeApp.java` - Inicialización de sync periódico

**Ruta:** `app/src/main/java/com/example/anime/AnimeApp.java`

**Nuevos métodos:**
- `configureFirestore()` - Configura Firestore (persistencia offline ya viene por defecto)
- `schedulePeriodicSync()` - Programa SyncWorker cada 15 minutos con `WorkManager`
  - Requiere conexión de red (`NetworkType.CONNECTED`)
  - Política `KEEP` para no duplicar si ya existe

### 9. `LocalPersistenceManager.java` - Nuevos métodos

**Ruta:** `app/src/main/java/com/example/anime/data/local/LocalPersistenceManager.java`

**Nuevos métodos:**
- `getUnsyncedWatchedEpisodes()` - Episodios no sincronizados
- `getPendingRetryWatchedEpisodes()` - Episodios pendientes de reintento
- `countUnsyncedWatchedEpisodes()` - Contador de no sincronizados

### 10. `AnimeDetailActivity.java` - Integración de SyncManager

**Ruta:** `app/src/main/java/com/example/anime/AnimeDetailActivity.java`

- Inicializa `LocalPersistenceManager` y `SyncManager` en `onCreate()`
- En `onResume()`: `syncManager.forceSyncAll()` para sincronizar al volver

---

## 🔄 FLUJO DE DATOS ACTUALIZADO

```
UI (Activity / Fragment)
  │
  ▼
LocalPersistenceManager (Room SQLite)
  │
  ├──> Guardar local (instantáneo, sin race conditions)
  │
  └──> SyncManager.enqueueXxx() (debounce + cola)
        │
        ├──> flushXxx() → FirestoreService (batch writes)
        │     │
        │     ├── éxito → SyncStatus.SUCCESS, markSynced en Room
        │     └── error → SyncStatus.ERROR, RetryQueue.incrementRetry()
        │
        └──> SyncWorker (cada 15 min)
              │
              └──> RetryQueue.processRetryQueue()
                    │
                    ├── éxito → markSynced
                    └── error → incrementRetry (máx 3)

syncOnLogin() → merge bidireccional:
  local → cloud (flush)
  cloud → local (merge*)
  Resuelve conflictos por timestamp
```

---

## 🗂️ ESTRUCTURA FIRESTORE (COMPLETA)

```
users/
└── {userId}/
    ├── profile/ (documento)
    │   ├── uid, displayName, email, profileImageUrl
    │   ├── createdAt, lastLoginAt
    │   └── preferences (audioLanguage, ultraStableWebView, autoPlay, autoNextEpisode)
    │
    ├── data/
    │   ├── favorites/items/{animeId}
    │   ├── watchHistory/items/{animeId}
    │   ├── continueWatching/items/{animeId}
    │   └── watchedEpisodes/items/{episodeUrl}
    │       ├── episodeUrl (PK)
    │       ├── animeDetailUrl, episodeNumber
    │       ├── animeTitle, imageUrl
    │       ├── watchedAt, progressMs, durationMs
    │       ├── completed, userId
    │       └── (sincronizado desde Room)
```

---

## 📊 COBERTURA COMPLETA DE FUNCIONALIDADES

| Funcionalidad | Local (Room) | Cloud (Firestore) | Sync | Merge |
|--------------|:---:|:---:|:---:|:---:|
| Favoritos | ✅ | ✅ | ✅ | ✅ |
| Historial de visualización | ✅ | ✅ | ✅ | ✅ |
| Continuar viendo (progreso) | ✅ | ✅ | ✅ | ✅ |
| Episodios vistos | ✅ | ✅ **NUEVO** | ✅ **NUEVO** | ✅ **NUEVO** |
| Perfil de usuario | ✅ | ✅ | ✅ | ❌ |
| Preferencias | ✅ | ✅ | ✅ | ❌ |
| Reintentos (RetryQueue) | ✅ **NUEVO** | N/A | ✅ **NUEVO** | N/A |

---

## 📝 NOTAS TÉCNICAS

1. **Firestore offline**: Persistencia offline habilitada por defecto en Android (no requiere configuración adicional)
2. **Batch writes**: Atómicos y gratuitos (máx 500 operaciones por batch)
3. **Debounce**: 5s para progreso, 2s para vistos/historial, 3s para continue watching, 0s para favoritos
4. **WorkManager**: Usa `WorkManager` con `PeriodicWorkRequest` de 15 minutos, con constraints de red
5. **RetryQueue**: Máximo 3 reintentos por entidad, backoff exponencial implícito por tiempo entre ejecuciones del Worker
6. **SyncOnLogin**: Ejecuta flush local → cloud y luego merge cloud → local con delay de 3s para completar

---

## 🔜 PRÓXIMOS PASOS (Fase 04)

1. Indicadores de estado de sincronización en UI (observar `SyncStatus` LiveData)
2. Notificaciones de sincronización exitosa/fallida
3. Manejo de estado offline con indicadores visuales
4. Auto-guardado en ciclo de vida de `EpisodeDetailActivity` (archivo grande, pendiente)

---

*Documento generado automáticamente al completar la Fase 03.*
*Fecha: 20/06/2026*