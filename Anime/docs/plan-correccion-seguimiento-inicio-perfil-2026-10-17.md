**Plan de corrección del seguimiento, Continuar viendo e historial de Perfil**

Fecha: 17 de octubre de 2026.
Estado: propuesta de implementación; ninguna fase de código se ejecutó al generar este documento.
Base: [análisis completo](<C:/Users/HP VICTUS/AndroidStudioProjects/Anime/docs/analisis-seguimiento-inicio-perfil-2026-10-17.md>).

**Resultado esperado**

Inicio debe detectar el siguiente episodio disponible en AV1 o JKAnime sin que el usuario entre a DetalleAnime. Debe conservar el progreso y presentar una sola tarjeta por anime/temporada. Perfil debe reflejar la actividad guardada al cambiar de pestaña y al terminar una sincronización. Las etiquetas deben tener el mismo significado en cualquier ruta de entrada.

La implementación mantendrá Java, Room, los scrapers y la sincronización existentes. Los cambios se concentrarán en seguimiento, historial y sus adaptadores. Los componentes nuevos que se mencionan son propuestas de responsabilidad, no dependencias externas.

**Reglas funcionales propuestas**

| Situación | Decisión |
|---|---|
| Episodio iniciado, no visto por completo | Priorizar reanudar ese episodio; etiqueta «Continuar». |
| Usuario al día y aparece un episodio disponible que estaba esperando | Mostrar el primer episodio pendiente de esa publicación con «Nuevo». |
| Serie en emisión con capítulos antiguos pendientes | «Continuar» para el siguiente pendiente antiguo. |
| Serie al día sin siguiente episodio disponible | Mantener el seguimiento interno; no inventar una tarjeta reproducible. |
| Varios episodios publicados juntos | Registrar cada episodio disponible; ofrecer el primero pendiente, sin saltar al último. |
| Episodio marcado visto | Excluirlo de continuar; evaluar el siguiente real. |
| Anime retirado de continuar por el usuario | Respetar el descarte; la reparación no debe reinsertarlo automáticamente. |
| Registro sin evidencia histórica suficiente | No inventar fecha de estreno: conservar evidencia fiable y clasificar lo incierto conservadoramente. |

«En emisión» seguirá siendo una propiedad de la serie, independiente del estado de la tarjeta.

Para limitar cambios de comportamiento, se propone conservar la caducidad actual de 24 horas para «Nuevo», pero aplicarla de forma uniforme. La marca se consumirá al marcar visto o alcanzar progreso significativo —15 segundos, umbral existente—, no solo por abrir una pantalla. Al caducar, el episodio pendiente seguirá accesible como «Continuar». Son reglas de producto propuestas para esta corrección, no una descripción de lo que hoy funciona.

La fecha de detección no equivale a la fecha real de publicación. Cuando la fuente no aporta fecha fiable, se utilizará el cambio observado de disponibilidad respecto al estado anterior del usuario. El mero descubrimiento de un anime antiguo no debe generar estrenos.

**Cobertura de cada problema**

| Problema del análisis | Acción | Fase |
|---|---|---|
| Consulta exclusiva de la fuente guardada | Resolver fuentes equivalentes verificadas y consultar disponibilidad por fuente | 2 |
| Progreso perdido al cambiar AV1/JKAnime | Fusionar vistos y progreso mediante identidad estable | 1–2 |
| Duplicados que descartan máximo visto y fecha | Consolidar candidatos completos antes de limitar | 1–2 |
| Contador actualizado antes de clasificar | Leer estado anterior, calcular transición y persistir en una transacción | 3 |
| Caché vieja bloquea reevaluación fresca | Sustituir el flag de una sola ejecución por revisión de datos | 3 |
| Perfil no refresca con hide/show | Observar Room y recuperar datos al mostrarse | 5 |
| «CONTINUAR» siempre visible | Un solo estado de etiqueta por tarjeta | 5 |
| Reglas diferentes según la ruta | Un evaluador compartido para todas las entradas | 3 |
| URL existente impide corregir clasificación | Actualización idempotente por episodio, sin descarte anticipado por URL | 3 |
| Novedad persistente por OR local/nube | Eventos de novedad y consumo ligados al episodio | 4 |
| TTL distinto en Room y preferencias | Una política y una proyección de compatibilidad | 4 |
| Comparación de cambios no detecta true → false | Comparar el estado completo e identidad consistente | 4 |
| Ventana semanal impide recuperar publicaciones | Prioridad de emisión más revisión fuera de ventana | 6 |
| Límite de 20 y antigüedad excluyen series | Filtrar antes de limitar, rotar y conservar seguimiento activo | 6 |
| No existe actualización manual efectiva | Botón explícito en el bloque con estado visible | 6 |
| Inicio deduplica por dominio/URL | Agrupar por identidad estable y temporada | 5 |
| Episodio parcial desplazado por estreno | Separar disponibilidad de selección del episodio a reproducir | 3 |
| Número, URL y progreso de historial incoherentes | Guardar una referencia de episodio completa y coherente | 4 |
| Fecha de detección sustituye fecha de reproducción | Campos y eventos separados | 1, 3–4 |
| Coincidencias aproximadas fusionan o separan mal series | Alias verificados; no fusionar temporadas por similitud textual sola | 1–2 |
| Pruebas copian fórmulas y no ejercitan el flujo | Pruebas sobre producción, Room y rutas integradas | 0, 7 |

**Fase 0 — Preparar una verificación reproducible**

Prioridad: requisito para cerrar cualquier fase. Dependencias: ninguna.

Acciones:

- Restaurar la ejecución de Gradle/JDK y la conexión local que falló en la auditoría, sin cambiar versiones de dependencias por conveniencia.
- Capturar el comportamiento inicial con datos de prueba aislados: dos fuentes para una serie, vistas 1–5, caché de cinco episodios, episodio 6 recién disponible, progreso parcial y duplicados legacy.
- Añadir pruebas de caracterización solo para las rutas que se van a modificar. Sustituir gradualmente los tests que copian fórmulas por llamadas a los componentes reales.
- Preparar reloj y proveedor de disponibilidad sustituibles en pruebas, para comprobar TTL, retrasos y orden de respuestas sin depender de sitios en vivo.
- Registrar en pruebas el resultado esperado del producto, especialmente la prioridad del episodio parcial y el orden de tarjetas.

Entregable: ejecución de referencia y casos que reproducen los defectos. Si Gradle o el dispositivo siguen bloqueados, esa validación permanece pendiente; no se da por aprobada por inspección.

**Fase 1 — Identidad y persistencia de seguimiento**

Prioridad: alta. Depende de fase 0.

Archivos principales: CanonicalAnimeUtil, WatchedManager, LocalPersistenceManager, AppDatabase, entidades/DAO de seguimiento y modelos de sincronización.

Acciones:

- Introducir un estado persistente de seguimiento que sobreviva cuando el usuario queda al día y desaparece la tarjeta de continuar.
- Mantener una identidad estable por serie/temporada. Conservar IDs canónicos existentes cuando sean válidos y asociar sus URLs de fuente como alias; no recalcular toda la identidad al cambiar un título.
- Separar la identidad del episodio de su URL reproducible. Incluir temporada/parte cuando la numeración se reinicia.
- Conservar por separado: episodios realmente vistos, episodio parcial, última reproducción, disponibilidad por fuente y última comprobación exitosa.
- Preparar campos para la novedad por episodio: primera detección fiable, consumo y caducidad. hasNewEpisode quedará como proyección de compatibilidad.
- Diseñar una migración aditiva desde la versión actual de Room, 9, a la siguiente disponible al implementar. Preservar favoritos, vistos, progreso, descartes e historial.
- Importar preferencias antiguas una sola vez con marcador de migración. No deducir fechas de estreno ni consumos que los datos antiguos no permiten conocer.
- En casos de identidad ambigua, conservar los registros sin fusionarlos hasta disponer de equivalencia fiable.

Aceptación: migrar una base con datos legacy no pierde registros ni progreso; AV1 y JKAnime pueden representar el mismo episodio sin dos identidades de seguimiento; temporadas diferentes permanecen separadas.

**Fase 2 — Detección entre fuentes y consolidación de candidatos**

Prioridad: alta. Depende de fase 1.

Archivos principales: ContinueWatchingTracker, managers/AnimeSourceResolver, CanonicalAnimeUtil, CacheRepository y adaptadores de los scrapers existentes.

Acciones:

- Construir un candidato por identidad, fusionando todas sus fuentes, episodios vistos, progreso y última reproducción. Aplicar el límite del ciclo después de consolidar y descartar los no elegibles.
- Calcular vistos con el conjunto canónico; no exigir que la fuente elegida contenga una URL ya marcada.
- Reutilizar alias verificados. Si falta la correspondencia de fuente, resolverla con los mecanismos existentes, verificar título/temporada y persistir el resultado. Cachear búsquedas fallidas con plazo de reintento.
- No aceptar la misma ruta de slug en otro dominio como prueba de equivalencia ni disponibilidad.
- Consultar la fuente preferida; si falta el siguiente episodio, consultar la alternativa vinculada cuando corresponda por frescura. Incorporar también observaciones válidas de recientes.
- Conservar la preferencia del usuario. Si el episodio está disponible solo en otra fuente, mostrar esa fuente de forma visible en la tarjeta o el acceso; no simular que proviene de la preferida.
- Distinguir «no disponible», «error al consultar» y «fuente sin resolver». Un timeout no debe reducir disponibilidad ni borrar progreso.
- Impedir que una respuesta antigua haga retroceder el estado obtenido por una respuesta más reciente.

Aceptación: AV1 → JKAnime y JKAnime → AV1 detectan el siguiente episodio desde Inicio; favorito e historial en fuentes distintas no anulan el rastreo; no se duplican tarjetas ni se mezclan temporadas.

**Fase 3 — Una decisión común de siguiente episodio y novedad**

Prioridad: alta. Depende de fases 1–2.

Archivos principales: ContinueWatchingTracker, AnimeDetailActivity, NextEpisodeValidator, ContinueWatchingHistoryManager y coordinadores de reproducción. Extraer un evaluador compartido y una operación de reconciliación del seguimiento.

Acciones:

- Convertir red, caché, recientes y validación de pendientes en observaciones de disponibilidad. Todas pasan por el mismo evaluador.
- Leer la disponibilidad anterior y el estado de reproducción; calcular el resultado; persistir disponibilidad y resultado de manera atómica. Invalidar caché dejará de alterar por su cuenta la referencia anterior.
- Separar conteo total anunciado de episodios realmente reproducibles. Un metadato de «12 episodios» no prueba que el 12 ya exista.
- Priorizar un episodio parcialmente reproducido sobre un estreno posterior. Registrar el estreno sin reemplazar el episodio en curso.
- Elegir el primer episodio pendiente válido. No inferir que todos los anteriores al máximo están vistos ni seleccionar el máximo de una publicación múltiple.
- Reevaluar registros ya existentes. El mismo evento repetido no renueva la fecha de «Nuevo», no duplica notificaciones y no causa escrituras sin cambios.
- Reemplazar continueWatchingCheckDone por control de revisión del detalle. Una respuesta fresca distinta debe reconciliarse aunque ya se haya mostrado caché.
- Aplicar el mismo tratamiento al siguiente episodio encontrado al terminar reproducción y al que antes estaba pendiente.
- Mantener descartes y completados explícitos. «Al día con una serie en emisión» será un estado de seguimiento, no «serie completada».

Aceptación: cinco vistos/cinco conocidos más un sexto disponible produce «Nuevo» cualquiera que sea la ruta; caché antigua seguida de red fresca se actualiza sin salir de detalle; una segunda consulta no cambia la clasificación ni la fecha original.

**Fase 4 — Historial coherente, consumo de novedad y sincronización**

Prioridad: alta. Depende de fases 1 y 3.

Archivos principales: LocalPersistenceManager, ContinueWatchingHistoryManager, ContinueWatchingManager, WatchedHistoryManager, EpisodeProgressSnapshot, EpisodeProgressSyncCoordinator, ContinueWatchingEntry, SyncEngine, ConflictResolver y FirestoreService.

Acciones:

- Eliminar el OR perpetuo de hasNewEpisode. Resolver novedades por identidad del episodio y evento: consumido o caducado no puede reactivarse por una copia antigua.
- Preservar el consumo aunque se quite la tarjeta; al publicar el siguiente episodio, este tendrá un evento distinto.
- Aplicar el plazo de 24 horas y el umbral de consumo en una sola política. No transferir la novedad entre episodios.
- Detectar true → false, cambio de fuente, episodio, duración y progreso como cambios reales. Usar la misma identidad al buscar y guardar.
- Convertir preferencias legacy en una proyección del estado persistente; evitar que una marca vieja en preferencias domine una decisión nueva de Room.
- Al guardar historial, mantener juntos identidad, número, URL, fuente, duración y progreso del episodio seleccionado. Separar máximo avanzado de última reproducción cuando ambos difieran.
- Actualizar watchedAt solo con actividad de reproducción o marcado manual. La detección de un estreno modifica su propia fecha.
- Extender DTOs y operaciones de nube de forma compatible. La ausencia de un campo en un documento antiguo no equivale a borrar un estado nuevo.
- Probar dispositivos desactualizados: sus booleanos no deben reactivar eventos consumidos en el modelo nuevo. Verificar tanto escrituras como borrados y recreaciones, no solo lectura de campos extra.
- Mantener cola offline, reintentos y separación de datos por usuario. Revisar las reglas de Firestore si el esquema necesita nuevas rutas; cualquier cambio necesario deberá estar identificado y probado antes de usarlo.

Aceptación: marcar o reproducir un episodio elimina su novedad coherentemente; no vuelve al reiniciar o sincronizar; el episodio siguiente no hereda el flag; Perfil abre exactamente el episodio que muestra.

**Fase 5 — Inicio y Perfil reactivos y etiquetas claras**

Prioridad: alta para Perfil; media para presentación. Depende de fases 3–4.

Archivos principales: HomeFragment, ProfileFragment, WatchHistoryDao, LocalPersistenceManager, ContinueWatchingAdapter, WatchedHistoryAdapter e item_continue_watching.xml.

Acciones:

- Añadir observación de historial mediante LiveData de Room y vincularla al ciclo de vida de la vista de Perfil.
- Manejar la recuperación al mostrar Perfil mediante onHiddenChanged cuando haga falta. Evitar registros duplicados de observadores o consultas cada vez que una vista se redibuja.
- Construir Inicio a partir del estado consolidado de Room, consumiendo los datos emitidos o una proyección actualizada; no mezclar arbitrariamente una emisión nueva con caché de memoria antigua.
- Agrupar por identidad estable de anime/temporada.
- Presentar exactamente una etiqueta principal: «Nuevo» o «Continuar». Reservar posiciones diferentes para fuente/audio y evitar superposición con LAT.
- Mantener el episodio parcial y su minuto al llegar actualizaciones de disponibilidad.
- Mantener el orden actual de novedades primero; dentro del resto, usar fecha de reproducción real. Los tests deberán corresponder a esa regla.

Aceptación: marcar visto desde Inicio y abrir un Perfil previamente creado actualiza la lista; una sincronización posterior también se refleja; no aparecen ambas etiquetas ni tarjetas duplicadas.

**Fase 6 — Programación del rastreo y actualización manual**

Prioridad: media, necesaria para que la corrección no dependa de entrar a detalle. Depende de fases 2–4.

Archivos principales: ContinueWatchingTracker, BroadcastScheduleResolver, HomeFragment, AnimeApp, SyncWorker y SyncManager.

Acciones:

- Conservar los 15 minutos como intervalo normal para datos frescos. Separar intento, éxito y fallo por anime/fuente; un ciclo fallido no debe tratar todos los candidatos como actualizados.
- Usar el día de emisión como prioridad. Fuera de ventana, permitir una revisión de recuperación —propuesta inicial: cada seis horas cuando haya oportunidad de ejecución— para series activas al día.
- No bloquear toda la semana tras encontrar un episodio. La información de un episodio posterior puede disparar una reconciliación.
- Mantener el máximo de 20 consultas de candidatos por ciclo, con rotación persistente. Los candidatos omitidos antes de consultar no consumen cupo.
- Conservar seguimiento activo de series en emisión aunque su última reproducción supere 45 días. No volver a escanear indiscriminadamente todo el historial antiguo.
- Incorporar un botón «Actualizar» al bloque, sin reactivar necesariamente el gesto global deshabilitado. Mostrar «Actualizando», resultado o fallo recuperable.
- El refresco manual fuerza revalidación de candidatos seguidos, conservando límites y descartes. Si hay más de 20, continuar en lotes acotados y mostrar el progreso.
- Si ya existe un ciclo activo, unir la solicitud o dejar un único refresco pendiente; no responder éxito antes de completar lo solicitado.
- Respetar la pausa de reproducción y reanudar trabajo pendiente al salir.
- Añadir logs de decisiones: candidato, fuente, causa de omisión, conteos anteriores/nuevos, episodio elegido y motivo de clasificación. No registrar credenciales ni URLs de reproducción firmadas.

Aceptación: una publicación tardía se recupera; una lista de 25 series rota y alcanza todas las elegibles; actualización manual termina con estado visible; requests repetidas no generan ciclos simultáneos.

Los intervalos son políticas de elegibilidad, no promesas de ejecución exacta en segundo plano: se verificará también la programación existente de WorkManager.

**Fase 7 — Reparación de registros existentes y validación integral**

Prioridad: requisito de entrega. Depende de fases 1–6.

Acciones:

- Ejecutar una reconciliación local versionada e idempotente después de migrar. Fusionar solo equivalencias verificadas; preservar progreso, descartes, favoritos y vistos.
- Reparar número/URL cuando la evidencia del episodio lo permita; si no, conservar el dato original y registrar la inconsistencia en diagnóstico.
- Revalidar disponibilidad sin obligar a abrir detalle. No prometer recuperar fechas históricas de estreno que nunca se guardaron.
- Si falta evidencia para corregir una etiqueta antigua, establecer una base fiable para futuras detecciones en vez de marcar todo «Nuevo».
- Probar migración y reapertura con la versión nueva. No usar borrado de datos ni desinstalación como solución.
- Verificar en dispositivo/emulador la navegación, reproducción, muerte y reinicio del proceso, funcionamiento offline y sincronización entre dos sesiones.
- Ejecutar una comprobación de fuentes reales con series disponibles durante la validación y documentar las diferencias frente a los datos controlados.

Matriz mínima de aceptación:

| Caso | Evidencia requerida |
|---|---|
| Sexto episodio solo en la otra fuente, en ambos sentidos | Inicio lo muestra sin abrir detalle, con fuente visible y una tarjeta |
| Favorito e historial en fuentes diferentes | Se reconoce progreso y se escanea |
| Caché de cinco, red de seis | Cambio visible tras respuesta fresca |
| Dos episodios publicados juntos | Primer pendiente correcto; ambos registrados |
| Serie en emisión con episodios atrasados | Continuar para pendiente antiguo |
| Episodio con progreso parcial y estreno posterior | Se conserva el episodio/minuto en curso |
| Abrir sin reproducir / reproducir 15 segundos | No consume / consume novedad según contrato |
| Caducidad de 24 horas | Resultado idéntico tras reinicio y sincronización |
| Marcar visto desde Inicio; volver a Perfil | Historial actualizado y episodio coherente |
| Registro con número/URL incompatibles | Reparación solo con evidencia, sin pérdida de progreso |
| Respuestas de red fuera de orden | Estado reciente no retrocede |
| Error de una fuente / offline | No desaparecen registros ni se inventa disponibilidad |
| 25 series / estreno fuera de ventana | Rotación y recuperación comprobadas |
| Dispositivo viejo envía flag true | Cliente nuevo no revive novedad consumida |
| Descartado / completado explícito | Reconciliación respeta la acción del usuario |
| Migración repetida y cambio de cuenta | Sin duplicados, contaminación entre cuentas ni pérdida |

**Orden y condiciones de entrega**

Secuencia: fase 0 → 1 → 2 → 3 → 4 → 5 → 6 → 7. Las verificaciones específicas se ejecutan al terminar cada fase; la fase 7 comprueba el flujo completo. No se activa en una entrega parcial una UI nueva sobre un esquema de sincronización incompleto.

Cada fase debe aportar cambios acotados, pruebas de aceptación ejecutadas y cualquier limitación pendiente. Los nombres concretos de tablas y campos nuevos se cerrarán en fase 1 para evitar migraciones sucesivas innecesarias.

La finalización requiere: build correcto, pruebas de reglas e integración, migración sin pérdida, QA real de Inicio/Perfil y evidencia de sincronización. Compilar o pasar tests aislados no sustituye verificar que el episodio nuevo aparece sin entrar a DetalleAnime.

