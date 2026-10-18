**Análisis de seguimiento de Inicio e historial de Perfil**

Fecha: 17 de octubre de 2026. Alcance: revisión del código local de Anime. No se modificó la implementación ni se consultaron datos personales de Firebase o del dispositivo.

**Conclusión**

Los síntomas tienen varias causas concretas. El seguimiento no mantiene una identidad y un estado únicos de anime/episodio a través de todas las fuentes. Inicio, DetalleAnime, la validación del siguiente episodio y la sincronización aplican reglas distintas. Abrir DetalleAnime puede provocar consultas y escrituras que Inicio no hace, por lo que funciona como una actualización accidental.

«En emisión» describe la serie; «Nuevo» intenta describir un estreno pendiente para ese usuario. Actualmente no son equivalentes. Hay comportamientos intencionales —un episodio antiguo pendiente puede ser «Continuar» aunque la serie siga en emisión— y defectos que clasifican estrenos reales como continuación.

**1. Cómo circulan los datos**

| Capa | Qué representa y cómo se utiliza |
|---|---|
| WatchedManager | Episodios marcados como vistos, por URL y claves canónicas. Sirve para calcular qué episodio sigue. |
| WatchedHistoryManager / WatchHistoryEntity | Historial y progreso por anime. Conserva un registro representativo de la serie, no una bitácora de todas las reproducciones. Perfil lo lee desde Room. |
| ContinueWatchingHistoryManager / ContinueWatchingEntity | Episodio propuesto para continuar, progreso, fuente y booleano de novedad. Se escribe en SharedPreferences y Room y se sincroniza con Firestore. |
| ContinueWatchingTracker | Reúne candidatos desde continuar, favoritos e historial; consulta episodios y propone el siguiente. También procesa los recientes de la portada. |
| AnimeDetailActivity | Carga detalle, revalida caché y puede agregar directamente el siguiente episodio a continuar. |
| NextEpisodeValidator | Comprueba la URL del siguiente episodio; distingue entre disponible inmediatamente y pendiente que apareció después. |
| HomeFragment | Combina Room y preferencias y construye las tarjetas. |
| ProfileFragment | Consulta historial desde Room al reanudarse. |

Referencias: [WatchedHistoryManager.java:58](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/WatchedHistoryManager.java:58>), [data/ContinueWatchingHistoryManager.java:158](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/data/ContinueWatchingHistoryManager.java:158>), [HomeFragment.java:317](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/HomeFragment.java:317>), [ProfileFragment.java:324](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ProfileFragment.java:324>).

Abrir un episodio también registra historial parcial, incluso con progreso cero, antes de abrir la pantalla de reproducción. Por eso aparecer en Perfil no prueba que el episodio se haya terminado. Continuar exige novedad, al menos 15 segundos de progreso o que sea el siguiente consecutivo. Referencias: [ContinueWatchingManager.java:310](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingManager.java:310>), [data/ContinueWatchingHistoryManager.java:174](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/data/ContinueWatchingHistoryManager.java:174>).

**2. P1 — El rastreador consulta una sola fuente y puede perder el progreso entre AV1 y JKAnime**

Hallazgo confirmado en código:

- Calcula el máximo visto agrupando las URLs por su base completa, incluido el dominio.
- Selecciona candidatos en orden: continuar, favoritos, historial y datos legacy.
- Agrupa esos candidatos por identidad canónica; cuando ya existe uno, solo mejora la imagen y retorna. No incorpora otras fuentes ni el máximo visto ni la fecha más reciente del candidato posterior.
- Para el candidato seleccionado obtiene el máximo visto de su URL concreta. Si queda en cero, no lo escanea.
- El fetch consulta el scraper de esa fuente. No resuelve el mismo anime en la otra fuente para comparar disponibilidad.

Referencias: [ContinueWatchingTracker.java:264](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:264>), [ContinueWatchingTracker.java:281](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:281>), [ContinueWatchingTracker.java:392](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:392>), [ContinueWatchingTracker.java:410](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:410>), [ContinueWatchingTracker.java:480](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:480>), [ContinueWatchingTracker.java:872](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:872>).

Escenario A: el seguimiento guarda AV1, pero el episodio 6 aparece primero en JKAnime. El rastreo de detalle consulta AV1 y no ve el 6.

Escenario B: hay episodios vistos en AV1, pero el primer candidato guardado para la misma identidad apunta a JKAnime. El máximo por esa base puede ser cero. El candidato posterior de AV1 se descarta al deduplicar y el anime queda fuera del escaneo.

Existe una excepción: los recientes de Inicio llegan de JKAnime y pueden detectar el episodio de otra fuente por coincidencia canónica. Sin embargo, requieren máximo visto mayor que cero y exactamente el siguiente episodio. No compensan todos los casos, especialmente los que ya quedan excluidos por el cálculo anterior. Referencias: [HomeFragment.java:848](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/HomeFragment.java:848>), [ContinueWatchingTracker.java:720](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:720>).

**3. P1 — El contador «anterior» se actualiza antes de decidir si hay estreno**

En la carga de red de DetalleAnime se guarda el máximo recién obtenido en known_episodes_count antes de llamar a bindDetail. Después, la detección del siguiente episodio lee ese contador como previousKnownEpisodes y exige que el total actual sea mayor.

Referencias: [AnimeDetailActivity.java:609](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/AnimeDetailActivity.java:609>), [AnimeDetailActivity.java:619](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/AnimeDetailActivity.java:619>), [AnimeDetailActivity.java:1234](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/AnimeDetailActivity.java:1234>).

Ejemplo lógico:

| Momento | Vistos | Total disponible | Contador almacenado |
|---|---:|---:|---:|
| Antes del estreno | 5 | 5 | 5 |
| Respuesta de red con estreno | 5 | 6 | 6, escrito antes de clasificar |
| Clasificación | 5 | 6 | Compara 6 > 6: falso |

Resultado: el 6 puede guardarse con isNew=false aunque acaba de aparecer y el usuario estaba al día.

El mismo contador también se incrementa al procesar recientes, antes de clasificar los candidatos, y desde metadatos de catálogo. En particular, invalidar caché ya modifica el dato que debería permitir detectar el crecimiento. Referencias: [ContinueWatchingTracker.java:687](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:687>), [ContinueWatchingTracker.java:798](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:798>), [AnimeDetailActivity.java:2041](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/AnimeDetailActivity.java:2041>).

La vía rápida de recientes marca directamente «Nuevo» cuando consigue insertar el episodio; puede ocultar este defecto. Si no inserta —URL ya existente, fuente/progreso no conciliados, episodio no consecutivo—, el contador ya incrementado puede perjudicar una evaluación posterior.

No se debe interpretar esto como que siempre se borra la etiqueta visible: Room preserva un true anterior, como se explica más adelante. El resultado depende del estado persistido y de qué ruta llegó primero.

**4. P1 — Una carga desde caché puede impedir reevaluar el detalle fresco**

bindDetail ejecuta la detección una sola vez mediante continueWatchingCheckDone. Si primero muestra un detalle viejo y luego llega el resultado de red con más episodios, el segundo bind ya no ejecuta esa detección. No hay reinicio del flag entre esas dos cargas.

Referencias: [AnimeDetailActivity.java:464](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/AnimeDetailActivity.java:464>), [AnimeDetailActivity.java:541](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/AnimeDetailActivity.java:541>), [AnimeDetailActivity.java:621](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/AnimeDetailActivity.java:621>), [AnimeDetailActivity.java:860](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/AnimeDetailActivity.java:860>).

Volver desde reproducción sí llama otra vez a checkAndAddNextEpisodeToContinueWatching desde onResume. Esto explica que ciertas entradas se reparen al navegar y no al llegar la respuesta fresca. Referencia: [AnimeDetailActivity.java:1632](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/AnimeDetailActivity.java:1632>).

DetalleAnime además revalida series no finalizadas tras cinco minutos y usa pistas de episodios conocidos. Su cálculo de episodios vistos reconoce claves canónicas, mientras el rastreador usa su mapa por URL. Esas diferencias explican por qué abrir detalle puede producir un resultado distinto. Referencias: [AnimeDetailActivity.java:414](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/AnimeDetailActivity.java:414>), [AnimeDetailActivity.java:438](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/AnimeDetailActivity.java:438>), [WatchedManager.java:474](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/WatchedManager.java:474>).

La lógica de fallback de DetalleAnime tampoco garantiza comparar AV1 y JKAnime: está condicionada a la entrada y reutiliza la URL original en parte del fallback. No debe asumirse que esa pantalla ya resuelve correctamente cualquier cambio de fuente.

**5. P1 — Perfil no se actualiza de forma reactiva al volver a su pestaña**

MainActivity conserva los fragments y alterna hide/show. Perfil carga datos en onResume, pero no implementa onHiddenChanged ni observa el historial de Room ni escucha la finalización de sincronizaciones.

Referencias: [MainActivity.java:206](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/MainActivity.java:206>), [ProfileFragment.java:177](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ProfileFragment.java:177>), [ProfileFragment.java:324](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ProfileFragment.java:324>).

Mostrar de nuevo un fragment ya reanudado mediante show no equivale a reanudar la Activity. Una modificación realizada desde Inicio —por ejemplo, marcar como visto— puede llegar a Room sin que Perfil vuelva a consultar. También puede quedar mostrando la consulta anterior si una escritura asíncrona o sincronización termina después de su lectura.

Inicio sí tiene observador y listeners. Por ello, aumentar notifyDataSetChanged de las tarjetas no resolvería el conjunto del problema: parte del dato nunca se detecta o se clasifica mal, y Perfil tiene su propio problema de actualización.

**6. P2 — La UI siempre muestra «CONTINUAR»**

El XML tiene tvContinueBadge visible por defecto y texto fijo «▶ CONTINUAR». El adapter solo cambia la visibilidad de tvNewBadge según item.isNewEpisode(). No oculta el primero cuando aparece «NUEVO».

Referencias: [item_continue_watching.xml:39](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/res/layout/item_continue_watching.xml:39>), [adapters/ContinueWatchingAdapter.java:170](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/adapters/ContinueWatchingAdapter.java:170>).

Por tanto, hoy las etiquetas son acumulativas. Un episodio correctamente marcado como nuevo puede mostrar ambas. La expectativa de ver una etiqueta en lugar de la otra requiere definirlas como estados excluyentes.

**7. P1/P2 — No existe una regla única de «Nuevo»**

| Ruta | Regla actual |
|---|---|
| Rastreo de detalle | Crecimiento respecto al contador previo, usuario al día y siguiente igual al máximo disponible. |
| DetalleAnime | Regla parecida, afectada por la escritura anticipada del contador. |
| Recientes de Inicio | Coincidencia con serie seguida y episodio exactamente máximo visto + 1; lo marca nuevo. |
| Siguiente episodio disponible al terminar reproducción | Lo crea con isNew=false. |
| Episodio antes pendiente que posteriormente existe | Lo crea con isNew=true. |

Referencias: [ContinueWatchingTracker.java:571](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:571>), [ContinueWatchingTracker.java:730](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:730>), [utils/NextEpisodeValidator.java:119](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/utils/NextEpisodeValidator.java:119>), [utils/NextEpisodeValidator.java:166](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/utils/NextEpisodeValidator.java:166>).

Dos usuarios, o dos secuencias de navegación del mismo usuario, pueden acabar con distinta etiqueta para el mismo episodio. El estado «En emisión» no participa directamente en estas decisiones.

Además, el rastreador y la sincronización rápida hacen continue cuando la URL ya está en continuar. Eso impide corregir una entrada existente clasificada incorrectamente. Referencias: [ContinueWatchingTracker.java:547](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:547>), [ContinueWatchingTracker.java:709](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:709>).

Un caso legítimo de «Continuar»: la serie está en emisión, hay ocho episodios disponibles y el usuario va por el tercero. El cuarto no es automáticamente un estreno pendiente. Conviene conservar esa distinción.

**8. P2 — El booleano de novedad tiene reglas incompatibles entre preferencias, Room y nube**

- SharedPreferences caduca las marcas de nuevo tras 24 horas.
- Home considera nuevo si lo dicen las preferencias **o** Room.
- Guardar en Room preserva true si lo tenía el registro anterior, incluso al cambiar de episodio.
- El resolvedor de conflictos de nube hace el mismo OR entre local y remoto.
- Abrir un episodio limpia la marca de preferencias y pone false en el item, pero estas operaciones no garantizan limpiar el true preservado en Room.

Referencias: [data/ContinueWatchingHistoryManager.java:50](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/data/ContinueWatchingHistoryManager.java:50>), [HomeFragment.java:546](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/HomeFragment.java:546>), [data/local/LocalPersistenceManager.java:950](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/data/local/LocalPersistenceManager.java:950>), [data/sync/ConflictResolver.java:140](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/data/sync/ConflictResolver.java:140>), [ContinueWatchingManager.java:320](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingManager.java:320>).

Esto causa también el síntoma inverso: «Nuevo» puede quedarse pegado, sobrevivir a la caducidad o heredarse del episodio anterior. No basta con corregir el cálculo inicial: hay que definir cuándo nace, cuándo se consume y a qué episodio pertenece.

La detección de escrituras sin cambios solo considera una activación del flag, no su desactivación; además consulta por un ID derivado de URL mientras el bridge suele guardar por ID canónico de título. Es otro punto de inconsistencia. Referencia: [data/ContinueWatchingHistoryManager.java:425](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/data/ContinueWatchingHistoryManager.java:425>).

**9. Restricciones de actualización que agravan el retraso**

El rastreo tiene TTL global e individual de 15 minutos. Si conoce el día de emisión, normalmente solo consulta durante una ventana de 32 horas desde las 04:00 locales de ese día y deja de comprobar cuando considera detectado el episodio semanal.

Referencias: [ContinueWatchingTracker.java:65](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:65>), [ContinueWatchingTracker.java:483](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:483>), [utils/BroadcastScheduleResolver.java:110](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/utils/BroadcastScheduleResolver.java:110>).

Consecuencias: una publicación retrasada fuera de la ventana, una fecha incorrecta o varios estrenos en la misma semana pueden quedar sin revisar por esa ruta. El día usa la zona horaria del dispositivo. Los recientes y pendientes tienen vías distintas, por lo que este bloqueo no afecta necesariamente a todas las detecciones.

Solo selecciona los primeros 20 candidatos, sin rotación visible, y excluye historial de más de 45 días. El límite se aplica antes de comprobar cuáles realmente serán escaneados; candidatos que después se omiten pueden consumir cupos. Los duplicados tampoco fusionan la fecha de reproducción más reciente. Referencia: [ContinueWatchingTracker.java:314](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:314>).

El gesto de refrescar Inicio está desactivado. Aunque existe runTrackingForce, no encontré llamadas desde la UI al método forzado. Los ciclos de 60 segundos de Home siguen sujetos al TTL. Referencias: [HomeFragment.java:264](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/HomeFragment.java:264>), [HomeFragment.java:988](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/HomeFragment.java:988>).

**10. Otras inconsistencias relevantes de Inicio e historial**

**Identidad en Inicio.** addSequentialContinueCandidate agrupa por URL base, no por identidad canónica. Si Room conserva una fuente y preferencias otra, pueden quedar dos candidatos para el mismo anime. La limpieza canónica durante escrituras reduce el problema, pero no protege todas las lecturas o estados heredados. Referencia: [HomeFragment.java:582](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/HomeFragment.java:582>).

**Progreso parcialmente visto.** El rastreador elige el siguiente posterior al máximo marcado visto y no prioriza explícitamente el episodio parcialmente reproducido. Si hay varias alternativas entre fuentes, no hay una decisión central que preserve siempre el episodio en curso.

**Historial y número/URL.** En saveProgress, cuando el registro existente tiene un episodio mayor, se conserva su episodeNumber y progreso, pero en esa rama no se conserva lastEpisodeUrl ni lastEpisodeNumber. Puede quedar el número del episodio mayor con la URL de uno menor. Perfil muestra episodeNumber y abre lastEpisodeUrl. Es un defecto potencialmente observable al guardar un episodio anterior con el mismo ID; no demuestra que haya ocurrido en tu cuenta. Referencias: [data/local/LocalPersistenceManager.java:620](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/data/local/LocalPersistenceManager.java:620>), [ProfileFragment.java:370](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ProfileFragment.java:370>).

**Historial no equivale a seguimiento.** Recibir un estreno debería actualizar disponibilidad y continuar, sin fingir una reproducción en Perfil. Hoy algunos timestamps de continuar se asignan al detectar novedad, por lo que lastWatchedAt mezcla actividad del usuario con detección. Referencia: [ContinueWatchingTracker.java:619](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/ContinueWatchingTracker.java:619>).

**Identidad aproximada.** La utilidad canónica combina títulos, slugs y coincidencia difusa. Es útil para deduplicar, pero no constituye un catálogo estable de equivalencias entre fuentes. Alias distintos pueden no coincidir y títulos de temporadas parecidas pueden fusionarse incorrectamente. Esto es un riesgo a verificar con ejemplos reales, no una explicación confirmada de un anime concreto. Referencia: [utils/CanonicalAnimeUtil.java:234](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/src/main/java/com/example/anime/utils/CanonicalAnimeUtil.java:234>).

**11. Corrección propuesta, en orden**

1. Unificar el estado por anime y episodio, con enlaces de fuente separados. Fusionar máximo visto, progreso y fechas de todos los candidatos antes de seleccionar y limitar.
2. Resolver disponibilidad en las fuentes vinculadas al anime; conservar la fuente elegida y una alternativa explícita. No construir una URL y asumir que existe.
3. Separar el máximo disponible conocido del evento de estreno y del último estado al día del usuario. Comparar el estado anterior antes de actualizarlo.
4. Centralizar la clasificación usada por tracker, detalle, recientes y pendientes. Permitir reevaluar una entrada existente sin duplicarla.
5. Hacer la novedad específica del episodio, con fecha de detección y de consumo. Evitar OR perpetuo y limpiar de manera coherente en local y nube.
6. Recalcular tras recibir detalle fresco; no bloquearlo con un flag de una carga vieja.
7. Hacer Perfil reactivo a Room y cargar al mostrarse cuando proceda. En Inicio, agrupar también por identidad canónica.
8. Usar la ventana de emisión para priorizar, con revisión de recuperación fuera de ella; rotar candidatos y habilitar actualización explícita.
9. Mostrar «Nuevo» o «Continuar» según un único estado. Mantener «En emisión» como dato independiente.
10. Corregir la coherencia entre número, URL y progreso del historial y separar fecha de reproducción de fecha de detección.

No recomiendo empezar cambiando solo el texto o forzando más recargas: eso dejaría los defectos de datos y clasificación activos.

**12. Validación requerida antes de dar una corrección por terminada**

| Escenario | Resultado esperado |
|---|---|
| Vistos 1–5 en AV1; 6 solo en JKAnime | Detectar 6 desde Inicio sin abrir detalle; una sola tarjeta. |
| Vistos 1–5 en JKAnime; 6 solo en AV1 | Mismo resultado en sentido inverso. |
| Favorito en una fuente e historial en otra | Fusionar progreso; no omitir el anime por máximo visto cero. |
| Caché con 5; red devuelve 6 | Recalcular al recibir red y mantener la clasificación correcta. |
| Contador previo 5; aparece 6 | Preservar el evento de estreno aunque se abra detalle. |
| Serie en emisión con varios episodios atrasados | «Continuar» para el pendiente antiguo, según la regla acordada. |
| URL ya en continuar pero mal clasificada | Actualizar su estado sin exigir quitarla ni abrir detalle. |
| Abrir y comenzar un episodio nuevo | Consumir la novedad coherentemente; no reaparecer tras sincronizar. |
| Publicación fuera de la ventana / más de 20 series | Detectar mediante recuperación/rotación. |
| Marcar visto en Inicio y pasar a Perfil ya creado | Historial actualizado al mostrarlo. |
| Guardar progreso de un episodio menor | Número, URL y progreso de historial coherentes. |
| Cambio de fuente con episodio parcial | Preservar el episodio y minuto correctos sin duplicar tarjetas. |
| Reinicio y sincronización entre dispositivos | No resucitar flags viejos ni sobrescribir reproducción con detección. |

**13. Evidencia y límites de esta auditoría**

Se revisaron las rutas de Inicio, DetalleAnime, Perfil, reproducción, vistos, validación de pendientes, Room, sincronización y conflictos, así como el layout y las pruebas existentes.

Se intentó ejecutar ContinueWatchingTrackerTest, CanonicalAnimeUtilTest y EpisodeProgressSyncCoordinatorTest. No llegaron a ejecutarse: el wrapper intentó descargar Gradle sin resolución de red; usando la distribución local aparecieron errores de biblioteca nativa y posteriormente «Unable to establish loopback connection». No se presenta ninguna prueba como aprobada.

La inspección de ContinueWatchingTrackerTest muestra que parte de sus casos reproduce fórmulas en el propio test sin ejercitar el flujo real entre almacenamiento y pantallas. Su prueba de orden también usa fecha antes que novedad, mientras Home actualmente prioriza novedad. Aunque pasaran, no certificarían los escenarios de esta auditoría.

No se validó la APK instalada ni el estado de tu cuenta o fuentes en vivo. Los defectos descritos están respaldados por el código local; asignar a un anime concreto cuál de ellos se activó requiere capturar su fuente, URLs, episodios vistos, contador previo, flags y timestamps. Único entregable añadido: este informe.

