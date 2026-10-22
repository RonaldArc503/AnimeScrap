# Calendario semanal con AniList

Fecha: 22 de octubre de 2026.

## Resultado

El calendario obtiene el horario semanal mediante la API GraphQL de AniList. Ya no necesita descargar `/horario` de JKAnime ni ejecutar su respaldo WebView.

- Presenta una tarjeta por anime y día, identificada por el ID de AniList. Un estreno de diez episodios juntos aparece una sola vez.
- Las tarjetas muestran el anime, su portada y la hora local de emisión prevista. No muestran números de episodio.
- Mantiene las pestañas, los gestos, el regreso a Hoy y la navegación al detalle.
- La emisión prevista no confirma que el episodio ya esté disponible en el proveedor.
- Resuelve el enlace real del catálogo al abrir una tarjeta o agregar un favorito. Compara títulos oficiales alternativos, conserva los números de temporada y rechaza coincidencias ambiguas.
- Al quitar un favorito usa el registro guardado, aunque su título o proveedor sea distinto del que aparece en AniList.

## Carga y caché

`AniListScheduleClient` descarga todas las páginas de la semana, desde el lunes local hasta el siguiente lunes exclusivo. Si falla una página, no devuelve una semana parcial.

`ScheduleRepository` conserva la última respuesta completa en Room con la clave `schedule_week_anilist_v1`. La nueva caché queda excluida de la limpieza automática de registros antiguos. La caché anterior de JKAnime se conserva como respaldo durante la migración.

La comprobación de frescura no implica una descarga: el intervalo normal es de seis horas, con quince minutos de espera después de un fallo. Un cambio de semana o zona horaria solicita un horario nuevo, respetando la espera después de fallos. La actualización en segundo plano no depende de una Activity ni cambia el día seleccionado o su scroll.

## Validación

- `:app:assembleDebug`: correcto.
- `:app:minifyReleaseWithR8`: correcto, incluyendo compilación Java de release.
- 43 pruebas específicas: correctas. Cubren paginación, fallo de una página posterior, respuestas inválidas, límites de semana, zonas horarias y cambio de horario, serialización, coincidencias de temporadas, gestos, agrupación de estrenos por lotes, indexación de favoritos y resolución por identidad de MyAnimeList.
- El cliente Java real descargó una semana completa con 128 registros de emisión y conservó los 128 al serializar y restaurar la respuesta.
- La agrupación genera 117 tarjetas repartidas en los siete días, sin repetir un anime dentro de un mismo día.

| Día | Registros de la API | Animes del día |
|---|---:|---:|
| Lunes | 7 | 7 |
| Martes | 22 | 13 |
| Miércoles | 10 | 10 |
| Jueves | 12 | 12 |
| Viernes | 21 | 21 |
| Sábado | 28 | 28 |
| Domingo | 28 | 26 |

El caso del martes era `Cyberpunk: Edgerunners 2` (AniList ID 195539): diez registros, correspondientes a los episodios 1 a 10. Ahora se presenta una sola tarjeta de ese anime.

Se actualizó la instalación debug existente del Redmi Note 9 Pro conservando los datos. Se verificaron la carga visual, las siete pestañas, el regreso desde Inicio a Hoy y la apertura de `Koori no Jouheki 2nd Season` en el detalle, con su lista de cuatro episodios. Después de la corrección de agrupación, el encabezado del martes muestra `Martes • 13 animes`.

Se comprobó la recuperación de la caché tras detener y reiniciar el proceso con un proxy HTTP temporal inaccesible: el calendario siguió mostrando las tarjetas guardadas. Se restauró la configuración de proxy anterior. Esto comprueba el arranque desde disco; no sustituye una prueba con Wi-Fi y datos móviles físicamente desconectados.

La instalación y comprobación visual fueron con debug. Se validó la compilación y R8 de release, pero no se instaló una nueva APK release ni se reemplazó `app/release/app-release.apk`.

## Navegación entre días y eliminación del toast

Se eliminó el toast de inicio `Buscando disponibilidad en el catálogo…`.

El análisis del código y el perfilado del proceso en el Redmi identificaron trabajo repetido al navegar:

- Cada enlace de tarjeta recorría los favoritos y normalizaba títulos. Ahora se prepara un índice de IDs fuera del hilo principal; el enlace de cada tarjeta consulta ese conjunto directamente.
- Se reconstruían los objetos de presentación al volver a un día. Ahora se reutilizan hasta recibir un horario nuevo, creando el formateador de hora una vez por lote.
- Se superponían animaciones de transparencia y traslación de toda la cuadrícula. Se eliminaron esas animaciones; se conservan la navegación, el indicador de pestaña y el gesto de borde.
- El mensaje del gesto volvía a aplicar parámetros de layout en cada movimiento. Ahora solo cambia los parámetros y el texto cuando son distintos.
- El pool predeterminado conservaba cinco tarjetas, mientras la cuadrícula muestra seis en este teléfono. El perfilado observó creación repetida de vistas. El pool ahora admite doce y el botón de favoritos solo recarga su recurso y tinte cuando cambia el estado.
- Las actualizaciones de favoritos usan un payload del adaptador: no vuelven a cargar el póster ni el título.

Una prueba breve alternando doce veces entre las posiciones fijas de Lunes y Martes, con las imágenes precargadas, comparó el estado anterior a ampliar el pool con el estado final:

| Métrica de gfxinfo | Antes del ajuste final | Después |
|---|---:|---:|
| Cuadros registrados | 81 | 93 |
| Cuadros fuera de plazo | 9 (11,11 %) | 5 (5,38 %) |
| Percentil 95 | 38 ms | 27 ms |
| Percentil 99 | 109 ms | 93 ms |
| Cuadros con hilo principal lento | 4 | 2 |

En el muestreo de métodos posterior no se observaron llamadas a `onCreateViewHolder` durante los cambios de día, frente a las once entradas observadas previamente. La medición es exploratoria y se hizo en debug: todavía existen cuadros lentos, por lo que no demuestra ausencia total de saltos ni sustituye una prueba de rendimiento de release.

La versión final quedó instalada en el Redmi, con `Martes • 13 animes` y subtítulos `Emisión • HH:mm`, sin números de episodio.

## Coincidencias con títulos largos en AnimeAV1

El caso de `Kyouran Reijou Nia Liston` fallaba porque AniList usa ese título corto y AnimeAV1 publica `Kyouran Reijou Nia Liston: Byoujaku Reijou ni Tensei shita Kamigoroshi no Bujin no Karei Naru Musouroku`. La búsqueda devolvía la ficha correcta, pero la comparación exacta de títulos la rechazaba.

Cuando los títulos oficiales no permiten resolver el enlace, ahora se verifica el ID de MyAnimeList de la ficha real del proveedor. El ID debe pertenecer al slug solicitado y coincidir con el del calendario. Se rechazan IDs de categorías, de otras fichas o ambiguos; no se acepta una coincidencia solo por compartir el comienzo del título.

La verificación se limita a dos fichas únicas entre un máximo de dos búsquedas de títulos alternativos y se ejecuta al abrir una tarjeta o usar su favorito. No añade peticiones al cambiar de día. El enlace verificado se guarda durante siete días junto con los IDs de AniList y MyAnimeList. El índice de favoritos también reconoce esa identidad guardada y se prepara fuera del hilo principal.

Validación del caso real en el Redmi Note 9 Pro: se tocó la tarjeta del martes, el resolver confirmó AniList `206949` / MyAnimeList `63382` y se abrió `AnimeDetailActivity`. Se verificaron el enlace guardado y el detalle persistido con el título completo y tres episodios. La instalación debug conservó los datos. Las 43 pruebas específicas y las tareas `assembleDebug` y `minifyReleaseWithR8` finalizaron correctamente; release no se instaló.

## Referencias

- [Horarios de AniList](https://docs.anilist.co/reference/object/airingschedule)
- [Consultas y paginación](https://docs.anilist.co/reference/object/page)
- [Límites de consultas](https://docs.anilist.co/guide/rate-limiting)
