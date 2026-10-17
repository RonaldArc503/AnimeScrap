# EpisodeDetail: modulo 4 - progreso y persistencia

Fecha: 2026-10-17
Estado: aplicado; pendiente de validacion final en dispositivo por el usuario.
Base: modulo 3 validado y punto de restauracion confirmado.

## Resultado

EpisodeProgressSyncCoordinator conserva las decisiones de guardado, autosave,
puente a historial, sincronizacion y salida. No se creo otro coordinador de
almacenamiento equivalente.

- EpisodeProgressPlaybackSource conecta directamente vistas, motor, tiempos web,
  tiempos unificados y gate JS existentes. No posee un motor ni un loop nuevo.
  Sustituye 11 metodos del callback que antes pasaban por la Activity.
- EpisodeProgressSnapshot conserva identidad y metadatos inmutables de una
  escritura. Construye los registros reales WatchHistoryEntity/ContinueWatchingEntity
  con sus campos y claves existentes.
- EpisodePlaybackStorageHelper.AndroidProgressStore adapta la E/S existente:
  preferencias, LocalPersistenceManager y SyncEngine. Su limite ProgressStore
  permite probar sin escribir datos del usuario; no cambia esquemas ni servicios.
- Ciclo de vida y transicion reciben directamente el coordinador de progreso.
  Se retiran sus callbacks de copia para guardar/sincronizar/consultar progreso.
- La Activity pierde 26 auxiliares/pasarelas sin consumidores. Conserva las
  acciones Android necesarias de historial, visto, pendientes y finalizar.

## Identidad de cada escritura

Al capturar un snapshot o ejecutar un tick, se fijan URL, titulo, imagen, fuente,
numero de episodio, duracion, progreso heredado y flags necesarios. La escritura
Room no vuelve a consultar metadatos de una Activity que pudo cambiar de episodio.
Las entidades se construyen con esa captura antes de encolarse, y el callback
posterior de sincronizacion no consulta la identidad del episodio actual.

Se conserva el orden critico en EpisodeSessionTransitionCoordinator:
invalidar timing, guardar episodio saliente, resetear posicion/motor y reemplazar
identidad. Una prueba conecta la transicion real al coordinador real y comprueba
la escritura del episodio anterior antes del reemplazo.

## Correcciones funcionales acotadas

Detectadas en el flujo de persistencia y verificadas junto con esta integracion:

1. Una respuesta WebView vieja podia conservar la URL anterior y a la vez marcar
   el episodio actual como visto. La lectura puntual ahora verifica su generacion.
   Se descarta si la sesion fue invalidada; el snapshot cacheado saliente ya se
   guarda de forma sincronica antes del cambio. No se cambia el script JS.
2. La salida WebView conserva captura de episodio y generacion. Una respuesta o
   fallback viejo no escribe ni marca ni cierra la pantalla de un episodio nuevo.
   Se mantiene el fallback de 350 ms y la finalizacion unica.
3. El delta de escritura distingue URL de episodio: una posicion similar del
   episodio anterior no bloquea el primer guardado del nuevo.
4. Stop/release invalida ticks que ya salieron de la cola; no pueden reiniciar
   autosave. Release impide nuevas escrituras/limpiezas y consultas al motor.

La escritura Room por una URL ajena sin captura compatible se ignora, en lugar
de construir un registro con metadatos de otro episodio. Las operaciones
explicitas sobre preferencias siguen utilizando la URL solicitada.

## Contratos conservados

- Codigo previo de preferencias intacto desde las constantes hasta el final del
  helper, verificado contra snapshot: prefijos, normalizacion, lectura legacy,
  progreso en ms/segundos, replay, fallback Room y preferencias de servidor.
- Delta minimo 2000 ms; bridge a historial 12000 ms o 25000 ms; sincronizacion
  normal 180000 ms y forzada 2000 ms; sondeo de guardado web 5000 ms.
- Intervalos de autosave suministrados por la configuracion existente (8000/10000 ms).
- Umbral 5% para el flujo de episodios pendientes separado de las reglas de visto
  existentes: final/ultimos 100000 ms en los flujos que ya lo aplicaban.
- Canonical ID, claves Room, fuentes, numero/URL de episodio, campos de historial
  y Continuar viendo, flag de nuevo episodio y comportamiento para ya vistos.
- Encolado y flags forceCloudSync de LocalPersistenceManager y SyncEngine.

Los timestamps de los dos registros se fijan conjuntamente en su construccion;
no se cambian intervalos ni reglas de negocio. El bridge a historial conserva el
AnimeItem original completo; la captura reducida no sustituye sus metadatos UI.

No se tocaron scrapers, fuentes, endpoints, Firebase rules, esquemas Room,
layouts, bloques de Inicio ni el comportamiento onPause/onStop del modulo 2.

## Medicion de produccion

| Archivo | Antes | Despues |
|---|---:|---:|
| EpisodeDetailActivity | 2077 | 1931 |
| EpisodeProgressSyncCoordinator | 493 | 457 |
| EpisodePlaybackStorageHelper | 278 | 336 |
| EpisodeWebTimingCoordinator | 422 | 426 |
| EpisodeSessionTransitionCoordinator | 206 | 207 |
| EpisodePlaybackLifecycleCoordinator | 228 | 226 |
| EpisodeProgressSnapshot (nuevo) | 0 | 68 |
| EpisodeProgressPlaybackSource (nuevo) | 0 | 41 |
| Total | 3704 | 3692 |

Activity: 146 lineas menos; reduccion neta del bloque: 12 lineas, incluidas las
capturas y puertos de E/S. Las pruebas/documentacion se cuentan aparte.
Base del plan: Activity 2520 -> 1931, 589 lineas menos. La mejora principal es
de propiedad, conexiones y fiabilidad; no se midio rendimiento en dispositivo.

## Verificacion ejecutada

- Base: 270 pruebas correctas antes de implementar.
- Compilacion Java directa de player y Activity correcta en puntos internos.
- Final: 309 pruebas correctas, incluidas 39 nuevas; no es toda la suite de la app.
- Pruebas del coordinador real: identidad saliente/entrante, transicion real,
  capturas inmutables, delta por episodio, duplicados, cero/unknown, pausa,
  autosave, umbrales, salida nativa/web, respuestas/fallbacks tardios, release,
  fallo local, fallo/rechazo cloud, throttling, bridge y delegacion replay.
- Construccion real de entidades Room comprobada sin base de datos: identidad,
  numero, metadatos, progreso, duracion, porcentaje y nuevo episodio.
- No se genero APK, no se instalo ni se hizo commit/push.

Las pruebas sustituyen almacenamiento, motor, reloj y colas; no escriben en
Room/SharedPreferences del usuario ni conectan con Firebase. El guard de lectura
puntual WebView esta revisado en codigo; las pruebas de respuestas tardias de
salida usan el callback real del coordinador con una fuente WebView sustituida.
La ejecucion JS real, Room real y sincronizacion entre dispositivos quedan para QA.
La compilacion directa no sustituye un build completo Android/Gradle.

Se puede repetir la comprobacion local sin APK con scripts/verify-player.ps1,
usando las dependencias/cache y recursos generados existentes.

## Que comprobar en dispositivo

Repetir en reproductor nativo y un servidor WebView:

1. Reproducir unos minutos, pausar/salir y reabrir: posicion correcta y controles
   operativos. Verificar Historial y Continuar viendo.
2. Cambiar de episodio, reproducir el nuevo y regresar al anterior. Cada uno debe
   conservar su progreso, sin heredar URL, numero o posicion del otro.
3. Cambiar de episodio mientras esta cargando o se esta leyendo progreso web.
   El episodio nuevo no debe quedar marcado como visto ni cerrarse por una respuesta vieja.
4. Pausar, enviar al fondo/bloquear y regresar. Comprobar progreso y pausa manual.
5. Reproducir desde el principio y avanzar; confirmar el comportamiento habitual
   de guardado y reanudacion, sin borrar avances de otros episodios.
6. Si hay contenido cargado, pausar/salir sin conexion, volver a conectarse y
   comprobar que el progreso local se conserva y se sincroniza. Si se valida
   entre dispositivos, usar la misma cuenta y comprobar el episodio correcto.
7. Acercarse al final: marcado visto y retirada de Continuar viendo habituales.
   Verificar tambien el flujo del episodio anterior al superar el 5% del nuevo.

Punto de parada: este es el ultimo modulo del plan. Esperar la validacion final
del usuario; no iniciar otra refactorizacion automaticamente.
