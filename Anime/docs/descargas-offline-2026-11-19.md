# Descargas de episodios y acceso offline

Fecha: 2026-11-19. Implementación local en `develop`, sin publicación ni cambios de versión.

## Comportamiento

- **Detalle del anime → tres puntos del episodio → Descargar episodio → idioma → Descargar ahora**. El idioma preferido aparece seleccionado; cambiarlo no inicia la descarga. El botón confirma la selección actual, incluso sin volver a tocar el idioma. Cancelar cierra el diálogo sin encolar nada. Se retiró el botón de descarga del reproductor.
- El sistema descubre los servidores de F1/F2 y prueba solo los del idioma elegido. Avanza al siguiente cuando falla la extracción, la preparación o la descarga real. No cambia de idioma para completar la descarga.
- La calidad utiliza la preferencia guardada en Ajustes; Automático usa 720p y la opción histórica 420p se traduce al límite de 480p ya usado por el reproductor. No aparece un selector de servidores ni de calidad.
- La lista de episodios muestra Preparando descarga, Descargando o Disponible sin conexión. Cuando está completo, el menú ofrece **Ver sin conexión** y **Descargar otro idioma**. El selector de idioma indica las descargas existentes; confirmar un idioma ya disponible abre la copia local.
- Las descargas completas o pendientes del mismo episodio e idioma se detectan para evitar duplicados, incluso si cambió la preferencia de calidad. Las acciones de descarga y reproducción local no activan el menú Marcar como visto.
- El mismo gestor admite enlaces HLS y MP4 de AnimeAV1 (F1) y JKAnime (F2). Se reutilizan los extractores actuales. Los enlaces HLS relativos al protocolo de JKAnime conservan sus parámetros de firma.
- **Descargas** está disponible desde Ajustes y desde el menú del episodio. Incluye progreso, pausa, reanudación, reintento, reproducción y eliminación.
- Por defecto se evitan redes con límite de datos mediante `Requirements.NETWORK_UNMETERED`. Esto admite Wi-Fi no medida y otras redes no medidas; una Wi-Fi marcada como medida queda en espera. El usuario puede cambiar esa preferencia.
- Sin internet, un episodio completo y disponible de la cuenta actual permite abrir la biblioteca offline. No se habilita la navegación por el catálogo online.
- Sin episodios completos disponibles, se mantiene la pantalla **404 / Sin conexión a Internet**. Una descarga parcial, fallida, eliminada o de otra cuenta no habilita acceso.
- Eliminar la última descarga disponible estando sin conexión vuelve a la pantalla 404.
- El reproductor local usa los controles y el almacenamiento de progreso existentes. Anterior/siguiente solo navegan a episodios descargados de la misma ruta de episodios e idioma.

## Temporadas, bloques y conservación

- El icono de descarga aparece arriba a la derecha en el detalle del anime, frente a Regresar, con el mismo estilo circular y área táctil de 48 dp. Su descripción accesible y tooltip son **Descargar temporada**. Permite elegir una temporada de hasta 15 episodios o, en series más largas, un bloque de 12. El último bloque puede ser menor. Se utiliza el catálogo completo y se eliminan entradas repetidas antes de dividirlo; no se inventan episodios ausentes.
- Tras seleccionar el paquete se elige idioma y se confirma con **Descargar ahora**. Cada episodio conserva su búsqueda automática de servidor y estado independiente. Se descarga un episodio a la vez, sin depender de mantener el detalle abierto.
- Se admiten **dos espacios offline en el dispositivo**, con hasta 15 episodios cada uno y un máximo total de 30. Cada paquete e idioma ocupa un espacio; la cuota cuenta también pendientes, parciales, pausados y fallidos. Se reserva antes de enviar trabajos al servicio para evitar que pulsaciones rápidas añadan un tercer paquete. Los episodios individuales de un paquete e idioma comparten el espacio.
- Una serie de 1000 episodios ofrece 84 bloques (83 de 12 y uno de 4); nunca se encola el catálogo entero desde ese control. Dos temporadas de 15 suman 30; dos bloques de 12 suman 24. La validación del gestor rechaza peticiones directas de más de 15 episodios.
- **Descargas** agrupa los episodios en tarjetas plegables por anime, ordenadas por título. Cada tarjeta muestra portada, disponibles, tamaño total y progreso o errores cuando corresponde. Dentro se separan temporadas/bloques e idiomas y se ordenan los episodios por número. Se retiró el resumen de espacios y conservación de esta pantalla. Las opciones de red están en el menú superior; la conservación sigue en Ajustes. Los menús de cada anime permiten eliminar sus descargas o un paquete concreto si hay varios, y cada episodio conserva reproducción, pausa/reanudación, reintento, detalles y eliminación.
- **Ajustes → Conservar descargas** ofrece una y dos semanas, con dos semanas por defecto y confirmación Guardar. El plazo se calcula por episodio desde su finalización; los trabajos incompletos caducan desde su inicio. Cambiar el plazo se aplica también a los datos existentes, sin reiniciar su antigüedad.
- Al vencer se impide la reproducción local y se eliminan archivos, índice y petición de medios. La limpieza no elimina historial, marcas de visto ni progreso. Si vence el último episodio disponible sin conexión se vuelve al 404.
- La limpieza corre al iniciar/retomar la app, al alcanzar la fecha mientras el proceso vive y con un trabajo periódico cada seis horas sin restricción de red. Android puede aplazarlo por ahorro de batería; al volver a la app se revisa de nuevo. [WorkManager y ejecución periódica](https://developer.android.com/reference/androidx/work/PeriodicWorkRequest).
- La cuota se aplica a todo el dispositivo para no multiplicar almacenamiento al alternar cuentas; la biblioteca solo muestra las descargas de la cuenta actual. Las descargas anteriores que ya superaban la cuota se conservan hasta borrarlas o vencer, pero bloquean nuevas altas.

## Integración

`offline/OfflineDownloads` mantiene una única instancia de Media3 `DownloadManager` y `SimpleCache`, con un índice dedicado. `EpisodeDownloadService` gestiona el trabajo en segundo plano y su notificación; incluye scheduler y manejo del límite de servicios `dataSync` de Android 15+.

Los vídeos se guardan en `noBackupFilesDir/episodes`, con `NoOpCacheEvictor`. El índice Media3 queda excluido de las copias y transferencias de Android. No se modificó la base Room de historial ni se suben archivos de vídeo a Firebase.

Los metadatos conservan la identidad original del episodio, cuenta, servidor, idioma y preferencia de calidad. La reproducción local recibe un identificador `offline:` y usa `CacheDataSource` sin fuente de red. Se evitan la carga de servidores, la precarga online del siguiente episodio, los reintentos web y los cambios de fuente durante esa reproducción.

`AutomaticEpisodeDownloader` mantiene el descubrimiento y los intentos dentro del mismo trabajo de descarga y servicio en primer plano. Pausar o cancelar interrumpe también la preparación y las peticiones del scraper. La búsqueda de otro servidor se detiene si se pierde la conexión, cambia la cuenta o falta espacio.

La URL real y las pistas seleccionadas se conservan de forma atómica en `noBackupFilesDir/episode_requests`, separadas de la identidad estable del trabajo. Esto permite reanudar y reproducir la copia local después de recrear el proceso. Las descargas anteriores que guardaban la URL directamente siguen siendo compatibles. Los servidores de páginas JKAnime explícitamente dobladas se etiquetan sin modificar los objetos de su caché compartida; cuando corresponde se busca la versión latino equivalente.

Al iniciar se comprueba la integridad de las descargas completas con el descargador de Media3 y una fuente sin red. Un archivo local ausente o una lectura fallida impiden considerarla reproducible. La disponibilidad también se filtra por la cuenta actual; las tareas de otras cuentas se detienen al cambiar de sesión.

El monitor global de `AnimeApp`, `SplashActivity` y `NoInternetActivity` esperan a que el índice esté listo antes de decidir entre biblioteca y 404. Los bloqueos existentes de cuenta y mantenimiento se conservan.

`OfflineStoragePolicy` concentra los límites y los plazos; `OfflineSeasonPackages` construye las opciones del catálogo. `OfflineCleanupWorker` espera la finalización de las eliminaciones locales, con reintento si no terminan. No arranca un servicio en primer plano para limpiar archivos desde segundo plano.

Las nuevas peticiones aíslan las claves de caché por identificador de descarga (`offline-media-v1:`). Esto permite borrar un paquete vencido sin invalidar otro que use la misma URL. Las peticiones previas sin este aislamiento conservan temporalmente los recursos compartidos mientras quede otra descarga antigua vigente; se eliminan los recursos antiguos sobrantes cuando desaparece la última petición antigua. Las nuevas descargas no dependen de esta limpieza de compatibilidad.

## Validación

- `testDebugUnitTest`: 1,053 casos, 1,047 aprobados, 6 omitidos, 0 fallos y 0 errores. Los nueve casos nuevos validan bloques, deduplicación, reservas de cuota, límite de 30 y caducidad de descargas completas e incompletas.
- Paquetes y retención: 14 pruebas instrumentadas aprobadas en emulador Android 15 (3 del descargador automático, 8 de menús/idioma/retención, 2 de MP4/HLS y 1 del Worker de almacenamiento). El Worker eliminó físicamente una descarga vencida con el servidor apagado, conservó una segunda descarga de la misma URL y mantuvo una marca de progreso. No se utilizó una cuenta real ni se descargaron episodios reales.
- Ajuste del selector: 5 pruebas de `EpisodeDownloadMenuDeviceTest` aprobadas en emulador Android 15. Comprueban la confirmación de español preseleccionado, la selección de japonés sin inicio automático, la cancelación y las dos regresiones previas de menú/feedback. El backend de descarga no cambió en este ajuste.
- Validación anterior de la descarga automática: 7 pruebas aprobadas en un emulador Android 15 temporal, iniciado sin guardar cambios:
  - `AutomaticEpisodeDownloaderDeviceTest` (3): falla de preparación y HTTP 403 seguida de descarga española válida; restauración de la petición real sin red; agotamiento de servidores sin bucles ni falsos completados; cancelación sin avanzar a otro servidor.
  - `EpisodeDownloadMenuDeviceTest` (2): estado disponible/en descarga visible, acciones Ver sin conexión/Descargar y Marcar como visto independientes.
  - `OfflineMediaDeviceTest` (2): reproducción completa MP4 y HLS después de apagar el servidor; rechazo de la descarga HLS tras eliminar un segmento.
- Las muestras de cuatro segundos se derivan del vídeo de prueba ya existente del proyecto. Los archivos nuevos están en `androidTest/assets/offline-fixture` y no forman parte del APK de producción.
- Comprobación de interfaz con el APK debug: arranque sin Wi-Fi/datos y sin descargas disponibles dirige a `NoInternetActivity`; se observó el texto 404 y Sin conexión a Internet.
- `lintDebug`: 0 errores, 899 advertencias del proyecto.
- `assembleDebug` y `assembleRelease`: aprobadas; release utiliza R8. Se conserva el DTO de descargas en ProGuard para mantener la persistencia JSON y el nombre de `StreamKey` que aparece en las peticiones guardadas mediante Parcel.

## Límites y comprobaciones pendientes

- No se ha validado en un teléfono físico ni se han descargado episodios completos reales de F1/F2 con esta implementación. Las comprobaciones previas de las fuentes verificaron sus manifiestos, no una reproducción offline completa.
- Un enlace firmado puede caducar durante una interrupción larga. Se intenta el siguiente servidor del mismo idioma cuando falla la descarga con conexión disponible. **Reintentar** vuelve a descubrir los servidores del episodio; cambiar de servidor elimina los datos de ese intento y reinicia su porcentaje.
- La calidad es una preferencia: depende de las pistas o del archivo que ofrezca el servidor; no se convierte ni recomprime el vídeo.
- Los reproductores que no exponen un enlace compatible se indican como no disponibles para descarga. Los streams adaptativos con DRM detectado se rechazan.
- Las portadas siguen usando el mecanismo de imágenes existente. Su disponibilidad offline depende de esa caché; la biblioteca utiliza los títulos y metadatos locales.
- Se comprueba espacio libre antes de añadir una descarga. Si el disco se llena después, la tarea puede fallar y requerir liberar espacio y reintentar.
- Cerrar sesión oculta las descargas de esa cuenta; desinstalar o borrar los datos de la app elimina los vídeos guardados.

## Artefactos locales

- Debug: `app/build/outputs/apk/debug/app-debug.apk`.
- Release: `app/build/outputs/apk/release/app-release.apk`.
- No se instaló en un dispositivo físico, no se publicó, no se hizo commit ni push. Los archivos previamente modificados de `.idea` y `app/release` se conservaron.
