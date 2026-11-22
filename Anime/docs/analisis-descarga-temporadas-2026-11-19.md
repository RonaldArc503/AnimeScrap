# Viabilidad de descargar temporadas

Fecha: 2026-11-19. Análisis inicial y decisión implementada localmente. El usuario eligió dos espacios: temporada de hasta 15 episodios o bloque de 12, con un máximo de 30 episodios.

## Implementación tras la decisión

El icono de descarga, con descripción **Descargar temporada**, ya está en el extremo derecho de la barra superior del detalle. Usa el catálogo completo, sin limitarse a la página visible de 24 episodios. Las temporadas de hasta 15 se ofrecen completas; las mayores se dividen en bloques de 12 y el último puede tener menos. Una serie de 1000 episodios ofrece 84 bloques, pero solo se encola el bloque seleccionado.

Cada temporada o bloque, para una cuenta e idioma, ocupa un espacio offline. El límite del dispositivo cuenta también trabajos pendientes, pausados y fallidos y reserva el espacio antes de enviar los trabajos al servicio. Descargar otro idioma ocupa otro espacio. Dos temporadas de 15 alcanzan 30 episodios; dos bloques largos, 24. Los episodios individuales del mismo paquete e idioma comparten su espacio y se omiten los que ya están disponibles o en cola.

Después de elegir temporada o bloque se selecciona idioma y se confirma con **Descargar ahora**. El gestor sigue probando servidores automáticamente para cada episodio, de uno en uno. Desde el rediseño del 20 de noviembre, **Descargas** muestra tarjetas plegables por anime con sus episodios ordenados, sin el texto de espacios ocupados. Sus menús permiten eliminar el anime o un paquete concreto si hay varios. Se conserva la gestión individual.

**Ajustes → Conservar descargas** permite 7 o 14 días; el valor inicial es 14. El plazo de cada episodio completo cuenta desde su finalización; los trabajos incompletos abandonados se limpian desde su inicio. Cambiar a 7 días puede eliminar inmediatamente descargas anteriores que ya vencieron. La limpieza conserva historial y progreso de reproducción. Se ejecuta al abrir/retomar la app, con un temporizador mientras el proceso vive y mediante WorkManager cada 6 horas sin requisito de red. Android puede aplazar el trabajo en reposo; no se promete una hora exacta de borrado en segundo plano. [Referencia oficial](https://developer.android.com/reference/androidx/work/PeriodicWorkRequest).

La validación actual y los detalles de almacenamiento están en [Descargas offline](descargas-offline-2026-11-19.md). El análisis original siguiente describe las dependencias de las fuentes y del sistema operativo; las propuestas de controles y agrupación ya se implementaron como se detalla arriba.

## Resultado

La descarga por temporada es viable para AnimeAV1 y JKAnime reutilizando el gestor actual. Sería un lote de trabajos individuales, cada uno con su estado, idioma, selección automática de servidor y archivos locales. No exige mantener abierto el detalle del anime.

La viabilidad de cada episodio sigue dependiendo de que exista un servidor descargable en el idioma solicitado. La selección de una temporada no permite descargar episodios futuros ni convertir un vídeo a otro idioma.

## Flujo propuesto

1. Botón **Descargar temporada** en el extremo derecho de la barra superior del detalle, frente al botón de regresar.
2. Si hay varias temporadas, elegir una mostrando su nombre y cantidad de episodios. Con una sola, usarla directamente.
3. Elegir español latino o japonés subtitulado. Mostrar un resumen: disponibles, ya descargados, ya en cola y pendientes de añadir.
4. **Descargar ahora** guarda los trabajos pendientes en la cola. Las descargas existentes del mismo episodio e idioma se omiten.
5. Mostrar progreso agregado, por ejemplo **Temporada 1 · 4 de 12**, conservando el detalle y el error de cada episodio. Un episodio fallido no debe impedir continuar con los restantes.

Pausar o cancelar toda la temporada requeriría identificar sus trabajos como grupo. La eliminación de archivos debe permanecer separada de cancelar los pendientes para conservar lo ya descargado.

## Base existente en el código

- `Season.getEpisodes()` conserva la lista de episodios. `DetailEpisodeRows` y `EpisodePagination` presentan ventanas de 24; el lote debe usar el catálogo completo, no las filas de la página visible.
- `AnimeDetailActivity.loadAdditionalSeasons()` incorpora temporadas de manera asíncrona. Antes de confirmar se debe garantizar que la temporada elegida terminó de cargar y eliminar duplicados del catálogo.
- La barra fija de `AnimeDetailActivity` tiene el botón de regresar anclado a `Gravity.START`. Un control al extremo contrario es viable, reservando espacio para el título al hacer scroll y para el tamaño de texto del dispositivo.
- `OfflineDownloads` utiliza un índice persistente y `setMaxParallelDownloads(1)`. Ya permite múltiples trabajos en espera y un episodio descargándose a la vez. Este límite es adecuado para un primer lote y evita multiplicar el consumo de red al navegar o reproducir.
- `AutomaticEpisodeDownloader` descubre y resuelve los servidores cuando empieza cada trabajo. La temporada no necesita guardar de antemano todos los enlaces temporales.
- `EpisodeDownloadService` es un servicio en primer plano de tipo `dataSync`, con notificación. Los intentos no pertenecen al ciclo de vida de la pantalla del detalle.

La integración añadida forma trabajos con metadatos de paquete en el índice persistente, devuelve un resumen de añadidos/omitidos/errores y agrupa el progreso. El servicio gestiona los trabajos después de salir de la Activity.

## Comportamiento fuera de la app

| Situación | Comportamiento previsto con el servicio actual |
| --- | --- |
| Navegar dentro de la app | La cola continúa en segundo plano. |
| Ir a Inicio, usar otra app o bloquear la pantalla | Puede continuar con su servicio en primer plano y notificación, mientras la red y el sistema lo permitan. |
| Quitar la pantalla de recientes | La versión instalada de `DownloadService` no detiene automáticamente la cola en `onTaskRemoved`; no equivale a forzar la detención. Aun así, no se puede prometer ejecución ininterrumpida en todos los dispositivos. |
| Detener la app desde los controles del sistema o apagar el teléfono | Interrumpe la ejecución. La cola y los datos guardados permiten una reanudación posterior; no se garantiza un reinicio automático inmediato. |
| Perder la red permitida | Los requisitos del gestor condicionan la continuidad. La preferencia actual evita redes medidas por defecto. |

La [documentación de descargas de Media3](https://developer.android.com/media/media3/exoplayer/downloading-media) confirma que `DownloadService` mantiene el gestor trabajando en segundo plano y que `DownloadIndex` persiste sus estados.

## Límites que debe cubrir la implementación

- **Tiempo en segundo plano:** la app usa `targetSdk 36` y `dataSync`. En Android 15 o superior existe un límite de seis horas acumuladas en 24 horas para este tipo de servicio, compartido por la app. Al volver la app al primer plano, Android reinicia ese temporizador. `EpisodeDownloadService.onTimeout()` ya pausa el gestor y se detiene; el lote no puede prometer ejecución ilimitada. [Límites oficiales de servicios](https://developer.android.com/develop/background-work/services/fgs/timeout).
- **Detención explícita:** el botón Detener del administrador de apps activas de Android puede cerrar toda la app y retirar su notificación. No debe presentarse como una descarga que el sistema o el usuario nunca puedan interrumpir. [Comportamiento oficial](https://developer.android.com/develop/background-work/services/fgs/handle-user-stopping).
- **Almacenamiento:** una temporada puede ocupar varios GB. El control actual de 100 MB libres por alta no reserva espacio para un lote entero. Hay que estimar el tamaño, mostrar el espacio disponible y pausar antes de agotar el dispositivo. En HLS, la estimación puede cambiar al resolver cada episodio.
- **Disponibilidad e idioma:** un episodio sin servidor compatible en el idioma elegido debe quedar como fallido, conservando el idioma solicitado y permitiendo reintento individual.
- **Interrupciones:** al cambiar de servidor se reinicia el porcentaje de ese intento. Debe conservarse el progreso de los demás episodios.
- **Catálogo completo:** la paginación, temporadas adicionales en carga y entradas repetidas no deben producir lotes incompletos ni duplicados.

## Verificación pendiente

Las pruebas unitarias cubren temporadas de 12 a 15, 25 y 1000 episodios, límites con reservas pendientes y caducidad. El emulador validó los diálogos, descarga automática con fallos intermedios, reproducción local y limpieza real sin servidor. La continuidad prolongada de una temporada real, navegación, Inicio, pantalla bloqueada, cambios de red, falta de espacio y recuperación tras detener el proceso en un teléfono físico siguen pendientes. Las muestras controladas no sustituyen esa comprobación.
