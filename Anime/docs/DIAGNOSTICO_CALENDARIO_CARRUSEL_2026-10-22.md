# Diagnóstico de calendario vacío e imágenes del carrusel

Fecha: 22 de octubre de 2026. Inspección del registro adjunto, código actual y datos locales del Redmi Note 9 Pro. La inspección inicial fue de solo lectura; después el usuario autorizó la corrección descrita al final.

## Resultado principal: proxy de prueba persistente

La consulta de todas las claves globales de proxy del teléfono devuelve:

```text
global_http_proxy_host=127.0.0.1
global_http_proxy_port=9
global_http_proxy_exclusion_list=
global_proxy_pac_url=
```

La clave antigua `http_proxy` no aparece, pero eso no significa que el proxy esté desactivado: siguen persistidos el host y el puerto.

Este destino coincide con el proxy temporal usado por el agente en la prueba anterior de arranque sin red. La restauración reportada fue incompleta: se comprobó `http_proxy`, sin comprobar las claves derivadas del host y el puerto. Es un residuo de esa prueba que debe retirarse.

El registro confirma el efecto en conexiones reales:

- Línea 120: Firestore informa `Failed trying to connect with proxy`, con destino `127.0.0.1`, puerto `9`, y `ECONNREFUSED`.
- Línea 164: Firestore pasa a funcionamiento sin conexión.
- Las consultas de AniList y Kitsu fallan con `Failed to connect to /127.0.0.1:9` y luego aparecen sus pausas locales, por ejemplo líneas 756–777.
- `CatalogHttp.java:62` ejecuta esas consultas y `CatalogHttp.java:65` impone una pausa de 30 segundos tras errores de conexión. La pausa es una consecuencia del fallo, no evidencia de que las APIs estén caídas.

No se encontró un proxy `127.0.0.1:9` codificado en las fuentes de la aplicación.

## Calendario

La tabla `cached_schedules` del teléfono existe y no contiene filas: no hay una semana guardada que mostrar mientras falla la descarga. Las preferencias del calendario sí contienen un `attempt_at`.

`ScheduleRepository.java:95` registra el intento y después llama a `AniListScheduleClient.fetchWeek`. Ese cliente usa el mismo `CatalogHttp` de las consultas de catálogo (`AniListScheduleClient.java:48`). Por tanto, el problema de conexión observado impide también obtener el horario; sin caché, la pantalla queda vacía. El adjunto no contiene una traza directa de `ScheduleRepository`, por lo que la asociación se sustenta en la configuración actual, el estado local y la ruta de carga del código.

Después de un intento fallido, `ScheduleRefreshPolicy.java:20` bloquea nuevos intentos durante 15 minutos. Retirar el proxy y reiniciar la app puede no bastar para obtener el calendario inmediatamente, porque `attempt_at` persiste. El fragmento comprueba la frescura cada minuto mientras está activo (`CalendarFragment.java:90`).

## Carrusel: calidad y selección de imagen

Se verificó en la caché local `home_carousel_portraits_v2`:

- Ocho animes guardados, con TTL de 3.600.000 ms, equivalente a una hora.
- Los tres primeros usan `/covers/4477.jpg`, `/covers/4474.jpg` y `/covers/4473.jpg` de `cdn.animeav1.com`, sin `animeBannerUrl`.
- La primera imagen, correspondiente a `Chii Fuyo`, mide realmente **260 × 369 píxeles**. Se comprobó leyendo su cabecera, sin guardar la imagen.

Esto es consistente con el respaldo de AnimeAV1 cuando no se puede obtener el arte de AniList/Kitsu. `HomeCarouselRepository.java:267` carga ese respaldo e intenta enriquecerlo; si el arte no está disponible conserva la portada de la fuente. `saveFresh` guarda también esos resultados durante una hora (`HomeCarouselRepository.java:144`). `readCache` acepta esa lista como vigente y puede posponer otra consulta de mayor calidad (`HomeCarouselRepository.java:124`).

La separación de imágenes del código es deliberada: el usuario confirmó que el carrusel debe usar el póster vertical y el detalle del anime debe usar el banner horizontal:

- `CarouselBannerAdapter.java:87` carga exclusivamente `anime.getImagenUrl()`. No usa `animeBannerUrl`, aunque el dato exista.
- `AniListApiClient.java:130` y `:145` devuelven la portada `coverExtraLarge` para el carrusel, no el banner horizontal.
- La validación de caché y la recuperación están orientadas a portadas. `DetailArtworkState.java:93` excluye rutas de banners y de `cover_image`.
- El adaptador amplía y recorta con `centerCrop` (`CarouselBannerAdapter.java:103`). Usar ARGB de 32 bits no aumenta la resolución de una imagen de 260 × 369.
- La recuperación de imagen se inicia cuando una URL falla. Una portada pequeña que carga correctamente no dispara por sí misma una mejora de calidad.

El defecto es que el arte no se renueva por el fallo de conexión y la caché. Usar el póster vertical en el carrusel es el comportamiento solicitado y se conserva.

## Orden de corrección propuesto

1. Retirar por completo el proxy temporal, comprobando tanto la clave antigua como host, puerto y proxy efectivo del sistema. Reiniciar el proceso de la app para descartar clientes que conservaron la configuración anterior.
2. Permitir un nuevo intento del calendario tras recuperar la conexión, sin borrar favoritos, historial ni datos de usuario. No depender de que transcurran los 15 minutos del fallo previo.
3. Renovar únicamente la caché regenerable del carrusel y distinguir un respaldo de baja resolución de un resultado con arte completo; no tratar ambos como definitivos durante una hora.
4. Conservar el póster vertical en el carrusel y el banner horizontal en el detalle. Permitir que una portada pequeña del proveedor se sustituya por la del catálogo cuando esté disponible.
5. Validar en el Redmi el calendario completo, la actualización del arte, las dimensiones reales de la imagen elegida y el regreso entre módulos. La recuperación después de retirar el proxy todavía no se ha probado en este análisis.

## Corrección autorizada y validada

- Se desactivó el proxy temporal y se eliminaron sus claves antigua, host, puerto, exclusiones y PAC. Una nueva consulta de las claves globales confirma que no quedan entradas de proxy.
- El calendario conserva la ruta de conexión usada en cada intento (red y proxy efectivo). Si hay un fallo pendiente y la ruta validada cambia, permite reintentar sin esperar los 15 minutos. Los fallos repetidos en la misma ruta mantienen su espera normal. Las preferencias anteriores sin ruta registrada reciben una primera comprobación con la conexión actual.
- Las portadas pequeñas de AnimeAV1 y los enlaces de imagen no utilizables reciben una espera de un minuto para renovación, tanto en memoria como en disco, incluso si una caché anterior los marcaba como vigentes por una hora. Las imágenes guardadas siguen disponibles mientras se actualizan.
- El carrusel comprueba esos resultados pendientes mientras está visible y al volver a Inicio. Evita solicitudes de datos simultáneas, conserva la posición y detiene sus temporizadores cuando Inicio queda oculto.
- El detalle puede sustituir una portada pequeña del proveedor por una imagen de catálogo válida, sin degradar después a la portada pequeña ni aceptar un banner como póster. La selección de imágenes verticales del carrusel se conserva.

La compilación debug y la minificación de release con R8 terminaron correctamente. Pasaron 189 pruebas seleccionadas, incluyendo calendario, repositorio/controlador del carrusel, estado del arte del detalle, URLs de imágenes y respaldo de detalle de JKAnime.

Comprobación real en el Redmi:

- El calendario descargó 128 registros de emisión y mostró `Jueves (Hoy) • 12 animes`.
- La caché del carrusel pasó de ocho portadas de respaldo a seis fichas del catálogo, con póster y banner separados. Entre ellas: Cyberpunk: Edgerunners 2, One Piece y Tensei shitara Slime Datta Ken 3rd Season.
- Se comprobó visualmente el póster vertical en Inicio y el banner horizontal en el detalle de One Piece. Sus imágenes del catálogo miden 460 × 690 y 1900 × 400 píxeles, respectivamente; se usa el tamaño suministrado por la fuente, sin prometer una resolución fija para todos los animes.
- La actualización debug se instaló conservando los datos. No se reemplazó `app/release/app-release.apk` ni se instaló release.

Las capturas de verificación están en la carpeta de visualizaciones de esta conversación: `calendar-restored-2026-10-22.png`, `carousel-portrait-restored-2026-10-22.png` y `detail-horizontal-restored-2026-10-22.png`.
