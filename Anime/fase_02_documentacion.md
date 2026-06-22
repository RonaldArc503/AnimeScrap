# FASE 2: Migración de Auth y Perfil de Usuario

## 🌟 Objetivo
Migrar la autenticación y el perfil de usuario de Firebase Realtime Database a Cloud Firestore, manteniendo compatibilidad con el código existente.

## 📁 Archivos modificados

### 2.1 `models/User.java` (modificado)
- Se agregó `@Deprecated` para indicar que debe migrarse a `UserProfile`
- Se agregaron métodos de conversión:
  - `toUserProfile()` → Convierte User legacy → UserProfile de Firestore
  - `User.fromUserProfile(profile)` → Construye User desde UserProfile
- Se mantienen los campos y métodos originales para compatibilidad

### 2.2 `auth/FirebaseAuthService.java` (REESCRITO)
**Cambios principales:**
- Se eliminaron TODAS las referencias a `FirebaseDatabase`, `DatabaseReference`, `DataSnapshot`, `ServerValue`
- En su lugar se usa `FirestoreService` para persistencia
- El auth (Firebase Auth) sigue igual

**Métodos reemplazados:**
| Antes (Realtime DB) | Ahora (Firestore) |
|-------------------|-------------------|
| `saveUserToDatabase()` | `saveUserToFirestore()` → `FirestoreService.saveProfile()` |
| `loadUserFromDatabase()` | `loadUserFromFirestore()` → `FirestoreService.loadProfile()` |
| `updateUserLastLogin()` | `FirestoreService.updateLastLogin()` |
| `updateUserProfile()` | `FirestoreService.saveProfile()` con SetOptions.merge() |

**Métodos marcados como @Deprecated (se mantienen para compatibilidad):**
- `synchronizeUserData()` → Usar `SyncManager.syncOnLogin()`
- `syncAppDataFromLocal()` → Usar `SyncManager.enqueueXxx()`
- `syncAppDataFromLocalImmediate()` → Eliminado
- `hasPendingAppDataSync()` → Siempre retorna false
- `getLastSuccessfulSyncAt()` → Delega en `SyncManager.getLastSyncAt()`
- `retryPendingAppDataSync()` → Delega en `SyncManager.forceSyncAll()`

**Estructura Firestore del perfil:**
```
users/{uid}/
├── uid: string
├── displayName: string
├── email: string
├── profileImageUrl: string
├── createdAt: long
├── lastLoginAt: long
└── preferences (map)
    ├── audioLanguage: "dub" | "sub"
    ├── ultraStableWebView: boolean
    ├── autoPlay: boolean
    └── autoNextEpisode: boolean
```

## ✅ Cambios realizados
- [x] `User.java` ahora es puente entre legacy y `UserProfile`
- [x] `FirebaseAuthService.java` usa `FirestoreService` en lugar de Realtime Database
- [x] Los métodos legacy de sync están marcados `@Deprecated`
- [x] Compatibilidad hacia atrás garantizada (login/register/funciones existentes no se rompen)

## 📋 Pendiente para Fase 3
- Reescribir `FavoritesManager.java` para usar `LocalPersistenceManager` + Room en lugar de SharedPreferences
- Reescribir `CompletedManager.java` para usar `WatchHistoryEntity.completed` en lugar de colección separada
- Las llamadas a `syncAppDataFromLocal()` se reemplazan por `SyncManager.enqueueFavoriteSync()`