# Análisis de Perfil: Terminados y tamaño de tarjetas

Fecha: 22 de octubre de 2026. Alcance: revisión del código; sin cambios funcionales ni de diseño.

Nota posterior: la implementación autorizada y su validación están documentadas en [Correcciones de Perfil: Terminados y tarjetas](correcciones-perfil-terminados-2026-10-22.md). Este archivo conserva el diagnóstico previo.

## Regla requerida

Un anime solo pertenece a Terminados cuando su estado está confirmado como **Finalizado** y **todos sus episodios están marcados como vistos**. Ver los tres episodios disponibles de una serie en emisión no cumple esa regla. Un estado desconocido o un catálogo incompleto no deben producir un alta nueva.

## Hallazgos confirmados

### Caso concreto: Ao no Hako Season 2

El usuario identificó el anime durante esta revisión. No indicó la fuente utilizada.

La consulta pública de [AnimeAV1](https://animeav1.com/media/ao-no-hako-season-2) muestra En emisión y los episodios 1, 2 y 3. Una petición HTTP directa devolvió 200 y el HTML contiene `status:2` y `episodesCount:3`. La expresión de estado que usa el scraper (`AnimeAV1Scraper.java:44,305-311`) encuentra actualmente un solo resultado: `2`, que se interpreta correctamente como En emisión. No se reprodujo un estado erróneo con esa respuesta actual.

Sí se confirmó una pérdida de identidad en la búsqueda de AniList: `CLEAN_TAGS_PATTERN` elimina el sufijo Season 2 (`AniListApiClient.java:39-40,162-166`). La misma limpieza se usa para consultar metadatos y para su clave de caché (`:564-572`), por lo que la primera y segunda temporada terminan consultándose como `Ao no Hako`.

Se ejecutaron consultas de lectura al endpoint público `https://graphql.anilist.co` y se obtuvo:

| Consulta | ID | Título devuelto | Estado | Episodios informados |
| --- | --- | --- | --- | --- |
| `Ao no Hako` | 170942 | Ao no Hako | FINISHED | 25 |
| `Ao no Hako Season 2` | 189123 | Ao no Hako Season 2 | RELEASING | 12 |

La expresión extraída del código también se evaluó con el título del usuario y produjo `Ao no Hako`. La respuesta equivocada de temporada es, por tanto, verificable en la ruta de consulta. `mapStatus()` convierte FINISHED en Finalizado (`AniListApiClient.java:547-551`), y la consulta de metadatos no solicita ID ni título para verificar que el resultado corresponde a la temporada pedida (`:614-623`).

**Condición necesaria:** `AnimeDetailActivity.java:2201-2210` solo aplica ese estado de AniList cuando el proveedor no aportó un estado válido. No puede sobrescribir directamente un En emisión válido con este código. Una caché o carga anterior sin estado puede haber incorporado el Finalizado de la primera temporada; el registro incorrecto después permanece por los problemas de revocación descritos abajo. Es una explicación compatible con el caso, pero el origen exacto del registro del teléfono sigue pendiente de verificar.

La identidad canónica principal conserva Season 2 (`CanonicalAnimeUtil.java:75-94,187-198`). El defecto demostrado aquí está en la consulta de metadatos; no se ha probado una mezcla del historial de ambas temporadas.

### 1. El alta actual ya comprueba ambas condiciones, pero no invalida registros anteriores

`AnimeDetailActivity.java:1479-1510` verifica el estado y recorre los episodios cargados con `WatchedManager.isWatched()`. Si el estado es En emisión, devuelve el control sin agregar nada. Por tanto, no hay evidencia para afirmar que el código actual complete cualquier anime simplemente por alcanzar el último episodio disponible.

La comprobación solo sirve para agregar: si el anime ya estaba guardado y el estado pasa a En emisión, o aparecen episodios pendientes, las salidas de `maybeMarkCompleted()` no revocan ese registro. Además, examina el catálogo cargado; no acredita por sí sola que la descarga de temporadas y episodios esté completa.

Al abrir un detalle se inicia la resolución asíncrona de metadatos (`AnimeDetailActivity.java:1089,1093`) y se llama a la comprobación de completado (`:1119`). Firestore puede corregir después un estado Finalizado a En emisión (`:2273-2278`), pero la actualización resultante cambia la etiqueta y la caché (`:2346-2358`), sin retirar el registro de Terminados. Es una secuencia posible comprobable en el código; no se ha demostrado que fuera la secuencia del anime reportado.

### 2. Perfil confía en la lista persistida

`ProfileFragment.java:502` lee `CompletedManager.getCompleted()` y `:632` copia directamente esos elementos a la lista de Terminados. No comprueba estado actual ni episodios pendientes.

`CompletedManager.java:28-50` agrega el elemento y lo puentea a Room. El registro serializado guarda título, imagen, URL y etiqueta, sin evidencia del estado o del catálogo que justificó el completado (`:168-179`). `WatchHistoryEntity.java:19-36` conserva el booleano `completed`, pero no el estado de emisión ni el total del catálogo.

Resultado: un registro obsoleto o incorrecto sigue siendo visible aunque el detalle muestre En emisión.

### 3. La persistencia y sincronización pueden conservar o restaurar el error

- `CompletedManager.removeCompleted()` solo elimina del JSON local (`CompletedManager.java:83-90`); no revoca directamente el completado en Room ni sincroniza esa revocación.
- Desmarcar visto llama a esa eliminación local (`AnimeDetailActivity.java:1371-1373`). La eliminación del episodio visto en Room (`LocalPersistenceManager.java:1430-1442`) tampoco revoca por sí misma el completado del anime. Guardar después Continuar viendo puede desmarcarlo en Room (`:1199-1206`), pero esa corrección depende de que ocurra esa otra operación.
- `LocalPersistenceManager.saveProgress()` conserva un `completed=true` anterior (`:593-595,621-624`).
- `ConflictResolver.resolveWatchHistory()` favorece `completed=true` frente a `false` antes de comparar el resto de los datos (`ConflictResolver.java:26-37`). Una corrección local puede perder frente a un registro remoto antiguo todavía completado.
- Tras sincronizar, `SyncPreferencesRestorer.java:63,199-215` reconstruye la lista local desde los registros Room completados. La consulta solo filtra `completed=1` (`WatchHistoryDao.java:29-30`).

Esto explica por qué quitar o corregir únicamente la tarjeta no soluciona de forma estable el problema. También puede afectar a Continuar viendo: su restauración excluye los animes con ese booleano (`SyncPreferencesRestorer.java:222-226,245`).

### 4. Terminados usa una tarjeta inadecuada para esta grilla

Perfil usa una grilla de dos columnas (`ProfileFragment.java:219`). Favoritos utiliza `FavoritesAdapter` (`:192`), mientras Terminados utiliza `AnimeAdapter` (`:224`).

| Propiedad | Terminados | Favoritos |
| --- | --- | --- |
| Layout | `item_anime.xml` | `item_favorite.xml` |
| Ancho | Fijo: 168 dp | `match_parent` |
| Alto | Fijo: 260 dp | `wrap_content` |
| Margen | 6 dp | 6 dp |
| Imagen | Ocupa la tarjeta con texto superpuesto | 160 dp, texto debajo |

Evidencia: `item_anime.xml:7-9`, `item_favorite.xml:7-9,25,67-76`, `AnimeAdapter.java:93-95` y `FavoritesAdapter.java:62`.

La lista tiene 16 dp de padding a cada lado (`fragment_profile.xml:442-443`). Dos tarjetas de 168 dp con sus márgenes requieren aproximadamente **392 dp** de ancho total: `32 + 2 × (168 + 12)`. Por debajo de ese espacio disponible, el ancho fijo puede invadir la columna contigua o quedar recortado. En 360 dp, cada columna dispone de 164 dp contando márgenes, frente a los 180 dp pedidos por cada tarjeta. Este desajuste está confirmado en el layout; el solapamiento visual exacto queda pendiente de reproducir en el dispositivo.

## Corrección propuesta

Antes de usar AniList para decidir Terminados, conservar la temporada y parte en la consulta y en la clave de caché, validar la identidad del resultado y evitar usar una búsqueda abreviada de otra temporada como evidencia de estado. Revisar la caché de metadatos y los completados existentes afectados. En este caso, los 12 episodios informados por AniList sirven además como indicio de que una lista de tres episodios disponibles no representa el catálogo completo.

1. Centralizar la elegibilidad: estado normalizado y confirmado como Finalizado, catálogo válido y completo, al menos un episodio válido y todos vistos usando la identidad canónica existente. Comprobar cada episodio; no inferir el completado por el número del último episodio o por el porcentaje de reproducción.
2. Reconciliar tanto altas como revocaciones cuando se obtiene el detalle válido, cambia el estado, se actualiza el catálogo o se desmarca un episodio. Corregir los registros existentes confirmados como inválidos conservando historial, vistos y favoritos. Un fallo temporal de red no debe borrar registros ya validados.
3. Aplicar la revocación a preferencias, Room y sincronización, evitando que un `completed=true` antiguo tenga prioridad absoluta. La solución debe respetar cuenta, generación de reproducción y resolución de conflictos vigentes.
4. Revisar registros legacy al disponer de metadatos suficientes. El booleano antiguo no constituye prueba suficiente para certificar el estado. Evitar consultas de red por tarjeta durante el enlace o en el hilo principal.
5. Reutilizar el layout adaptable de Favoritos para Terminados mediante un componente de presentación compartido o un modo explícito de tarjeta. No conectar directamente la acción de quitar de `FavoritesAdapter`: actualmente ejecuta `FavoritesManager.removeFavorite()` (`FavoritesAdapter.java:87-94`). Compartir el diseño exige separar las acciones para no eliminar favoritos desde Terminados.
6. Mantener el cambio limitado a Terminados y al componente compartido necesario. No modificar globalmente `item_anime.xml`, usado por otras pantallas, para resolver este caso local.

## Validación necesaria al implementar

| Caso | Resultado esperado |
| --- | --- |
| En emisión, 3 de 3 disponibles vistos | No aparece en Terminados |
| Finalizado, todos vistos | Aparece una sola vez |
| Finalizado, falta un episodio visto | No aparece |
| Estado desconocido, catálogo vacío o incompleto | No se produce un alta nueva |
| Finalizado cambia a En emisión | Se revoca y no reaparece tras sincronizar |
| Se desmarca visto un episodio de un terminado | Se revoca localmente y en la cuenta |
| Revocación offline y reconexión con remoto antiguo completado | No resucita el registro inválido |
| Tarjetas en 320, 360 y 393 dp y títulos largos | Dos columnas sin invasión ni recortes |
| Se entra a Perfil y se cambia entre las tres secciones | Navegación estable y contadores coherentes |
| Se pulsa una acción de Terminados | No elimina favoritos |

## Límites de esta revisión

Se identificó Ao no Hako Season 2, se comprobó la respuesta pública actual de AnimeAV1 y se contrastaron ambas consultas de AniList. No se ha confirmado la fuente usada por el usuario ni inspeccionado su registro local/remoto. Quedan por confirmar el estado original recibido, la versión instalada y si el registro vino de caché, una versión anterior o sincronización. No se atribuye un error de scraping a la respuesta actual de AnimeAV1, que devuelve correctamente En emisión.

No se compiló ni instaló una APK: este trabajo es análisis estático y propuesta. No se modificó código de la app ni datos de usuario.
