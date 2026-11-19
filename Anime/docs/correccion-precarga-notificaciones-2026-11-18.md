# Corrección de seguimiento, notificaciones y precarga de Inicio

Fecha: 18 de noviembre de 2026, El Salvador.

Se corrigió el flujo que podía anunciar un episodio antes de preparar sus datos locales. Los cambios están en Android; se reutilizan el backend y el catálogo compartido existentes. No se publicó una actualización ni se instaló en un teléfono físico.

**Comportamiento aplicado**

1. FCM persiste el evento por cuenta y programa un trabajo duradero antes de intentar aplicarlo localmente. La ruta inmediata no consulta páginas de proveedores.
2. El seguimiento confirma las URLs, aplica el estado y guarda la tarjeta correspondiente en Room. Devuelve únicamente los episodios preparados; un fallo mantiene el evento pendiente.
3. Los episodios preparados se incorporan a una lista persistente de novedades de Recientes. La notificación se publica después de guardar esos datos. Se conserva el reintento y la deduplicación de publicación.
4. Si falta una URL o un episodio intermedio, `EpisodePushWorker` realiza la consulta dirigida y reintenta con WorkManager. La consulta ya no depende de que Inicio permanezca abierto ni de una tarea sin ciclo de vida duradero.
5. Inicio observa los cambios de Room y de la caché de Recientes. Tocar el aviso solicita releer ambos bloques desde el almacenamiento local. Las preparaciones anteriores se invalidan para evitar que una lista vieja sustituya la nueva.

El episodio parcialmente visto sigue teniendo prioridad en Continuar viendo. Se mantienen las validaciones de cuenta, URL, vistos, completados y descartados. Una cuenta que deja de estar activa durante la preparación no debe publicar ni consumir el evento.

**Coherencia de Recientes**

- JKAnime sigue proporcionando el catálogo base. Los episodios verificados que generan avisos, incluidos los de AnimeAV1, se incorporan conservando su fuente.
- Las novedades se ordenan por su detección y se deduplican por anime/episodio. Cuando el catálogo base ya contiene el episodio, se utiliza su entrada sin duplicarlo.
- Se conservan hasta 30 novedades durante 24 horas. Una entrega repetida no renueva su fecha original.
- Las novedades se guardan separadamente del catálogo base: sobreviven a la pérdida de memoria del proceso y a una descarga anterior, sin renovar la vigencia de toda la lista.
- El catálogo compartido conserva su `updatedAt` al guardarse. Una copia remota anterior no reemplaza una copia local más reciente. Una fecha futura inválida tampoco impide recuperar datos después de corregir el reloj.
- Bootstrap y la carga normal usan el mismo repositorio de Recientes. El trabajador periódico prepara Recientes cuando su catálogo vence y conserva datos utilizables si falla la fuente.
- La consulta de JKAnime se limita a los 30 elementos que usa Inicio, en lugar de obtener hasta 120 para descartar después la mayoría.

**Recuperación y reproducción**

El trabajo por cuenta usa reintentos persistentes y ejecución acelerada en Android 12 o posterior cuando está disponible. Los mensajes nuevos se encadenan para no perder observaciones recibidas mientras termina un trabajo anterior. Inicio puede aplicar pendientes locales como respaldo.

`onDeletedMessages()` programa una recuperación que fuerza la revisión de episodios y Recientes aunque sus tiempos de caché sigan vigentes. Si hay reproducción activa, esa recuperación se reintenta posteriormente. Las consultas pesadas de seguimiento continúan aplazándose durante reproducción.

La ruta del rastreador local también guarda explícitamente el candidato en Room antes de incorporarlo al lote de avisos.

**Archivos principales**

| Área | Archivos |
| --- | --- |
| Recepción y recuperación | `EpisodeMessagingService.java`, `EpisodePushInbox.java`, nuevo `EpisodePushWorker.java` |
| Preparación y publicación | `WatchTrackingRepository.java`, `ContinueWatchingTracker.java`, `EpisodeNotificationStore.java` |
| Inicio y almacenamiento | `HomeFragment.java`, `HomeRecentsRepository.java`, `LocalJsonCacheManager.java` |
| Catálogo y segundo plano | `FirebaseCatalogService.java`, `HomeDataBootstrapper.java`, `SyncWorker.java`, `JKAnimeScraper.java` |

**Verificación final**

- `:app:testDebugUnitTest`: 1.033 pruebas registradas, 0 fallos, 0 errores y 6 omitidas.
- Se añadieron siete pruebas JVM de mezcla, orden, caducidad, deduplicación, aislamiento de modelos y límite de novedades.
- En el emulador API 35 pasaron 12 pruebas: tres de bandeja/publicación, tres de persistencia de Recientes, dos de presentación de Recientes, tres de preparación de Continuar viendo y una de reintento/deduplicación de notificaciones.
- Las pruebas nuevas comprueban que no se publique antes de preparar, que un fallo conserve el evento, que otra cuenta permanezca aislada y que un cambio de cuenta detenga la publicación. Usan almacenamiento aislado y un preparador controlado; no simulan la entrega de Firebase ni una cuenta real.
- `:app:lintDebug`: completado sin errores; permanecen advertencias del proyecto.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` y `:app:assembleRelease`: completados. Release incluye minificación con R8 y la configuración de firma existente.

En el primer intento instrumentado se incluyó una prueba de navegación que exige una sesión QA y otra que necesitaba el permiso de notificaciones. La primera no pudo validarse sin una sesión iniciada. Tras conceder el permiso en el emulador, la prueba de publicación pasó; la ejecución final de las 12 pruebas disponibles terminó sin fallos. No se modificó la prueba de navegación para omitir su requisito.

Resultados JVM: `app/build/test-results/testDebugUnitTest/`. Ejecución instrumentada final: `app/build/reports/notification-preload/emulator-instrumentation.txt`.

APK release: `app/build/outputs/apk/release/app-release.apk`. APK debug: `app/build/outputs/apk/debug/app-debug.apk`. Se conserva la versión configurada del proyecto: 1.0.1, código 13; no se cambió la versión para publicar.

**Validación pendiente**

Quedan pendientes la entrega FCM real y el toque inmediato en un teléfono con sesión iniciada, incluyendo app en segundo plano y proceso cerrado sin forzar detención. También falta verificar las políticas de ahorro de batería del fabricante y la revisión del backend actualmente desplegada. La preparación local previa al aviso no implica una garantía de entrega instantánea de FCM ni ejecución exacta de los trabajos de Android.

Los cambios se dejaron locales, sin commit, push ni despliegue. Los archivos que ya estaban modificados de Android Studio y `app/release` se conservaron.
