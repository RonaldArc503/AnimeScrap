# Reproducción en vivo y carga de fondo del Honor — 3 de noviembre de 2026

## Conclusión

**Sí: la app estaba ejecutando una carga importante ajena a la decodificación del video mientras reproducía. Hay un problema de priorización de tareas que merece corregirse.** En un tramo de 33 s sin eventos táctiles, dos hilos de WorkManager y el rastreador de «Continuar viendo» acumularon **41,41 s de CPU**. Los ocho hilos AV1 `dav1d-worker` acumularon **31,81 s de CPU** en ese mismo tramo.

El código permite reconstruir listas de seguimiento, consultar todo el historial y preparar el registro de notificaciones durante la reproducción. Algunas protecciones de reproducción activa existen, pero no cubren toda la preparación ni todas las rutas de entrada.

Esto confirma trabajo pesado concurrente con el video. **No prueba que sea la única causa de cada tirón**, ni identifica por nombre de clase cada uno de los dos workers observados: para esa atribución exacta faltan stacks de CPU o etiquetas de ejecución por worker.

## Alcance y respeto del estado del teléfono

Se observó la reproducción que ejecutaba el usuario. No se enviaron toques, teclas, órdenes de reproducción, apertura de episodios, cambios de servidor/calidad, instalaciones, reinicios de app ni borrados de datos/caché. Tampoco se reiniciaron los contadores de `gfxinfo`.

La captura Perfetto se inició aproximadamente a las **13:54:27**, hora de El Salvador. Se configuraron 90 s y se analizaron **87,80 s útiles**. Se recopilaron métricas de CPU, hilos, renderizado, memoria, audio y temperatura mediante lecturas ADB. No se usó grabación de pantalla para evitar añadir carga de codificación.

La release instalada es 1.0.1/código 13, sin `DEBUGGABLE`; SHA-256 **`ddd5484862794535062f3dcedf9c2a52d7d52100c163f394be56d34bfd052128`**, idéntico al APK local actual `app/release/app-release.apk`. Es una release posterior a la del reporte del overlay; se verificó la instalada en esta captura.

ADB dejó de estar conectado después de obtener la traza. El análisis posterior utiliza esa captura y los archivos ya guardados, sin manipulación del teléfono.

## 1. Trabajo no relacionado directamente con reproducir el video

Para separar reproducción estable de navegación, se analizó el intervalo **2–35 s de la traza**. El primer evento táctil registrado aparece a los 38,25 s. El proceso de la app es PID 26683 y el renderer WebView activo es PID 9902.

| Hilo | Función identificada | CPU consumida en 33 s | Equivalente de un núcleo |
| --- | --- | ---: | ---: |
| `androidx.work-3` | Worker de WorkManager; clase exacta no atribuida | 20,56 s | 62,31 % |
| `androidx.work-2` | Worker de WorkManager; clase exacta no atribuida | 10,93 s | 33,12 % |
| `CW-Tracker` | Executor de `ContinueWatchingTracker` | 9,92 s | 30,05 % |
| **Tres tareas anteriores** | Seguimiento y trabajos de fondo, separados del decoder | **41,41 s** | **125,48 %** |
| Ocho `dav1d-worker` | Decodificación AV1 por software | 31,81 s | 96,40 % |
| `ReferenceQueueD` | Limpieza de referencias/recursos | 7,75 s | 23,48 % |
| `HeapTaskDaemon` | Gestión del heap y GC | 4,51 s | 13,68 % |
| `RenderThread` | Renderizado de la app | 4,98 s | 15,08 % |
| Hilo principal | Interfaz y ciclo de vida | 1,93 s | 5,85 % |

Los segundos de CPU se suman entre núcleos: 40 s de CPU en 33 s de reloj son posibles por concurrencia. Estos porcentajes **no significan 125 % de toda la CPU del teléfono**, ni prueban saturación de todos sus núcleos. Sí muestran trabajo de fondo considerable que compite por recursos con la reproducción.

## 2. Rutas concretas que permiten esa carga

### A. El rastreador puede seguir preparando todo el historial después de empezar el video

`ContinueWatchingTracker.runTracking()` comprueba `playbackSessionActive` al entrar, pero el trabajo ya encolado llama a `getFollowedAnimes()` en la línea 97. Esa preparación completa, iniciada en la línea 151, no vuelve a comprobar la reproducción activa dentro de sus recorridos.

Recorre «Continuar viendo», historial, favoritos, tabla de seguimiento y registros heredados. Por candidato, `addCandidate()` enlaza identidad, obtiene estado y vuelve a calcular episodios vistos. La comprobación de pausa del rastreo de servidores llega más tarde, en `checkFollowedAnimes()` —líneas 219 y 236—. No cancela el costo de construir antes toda esa lista.

**Defecto de protección:** un rastreo iniciado antes de abrir el reproductor puede continuar gastando CPU en esa preparación aunque el video ya esté activo. La actividad de `CW-Tracker` durante el tramo estable está confirmada en la traza.

### B. El registro push puede reconstruir la misma lista durante la reproducción

`EpisodePushRegistrationWorker.java:48` llama a `ContinueWatchingTracker.getFollowedAnimes(app)` sin comprobar reproducción activa. Después consulta estados, ordena fuentes y construye JSON.

La deduplicación por huella y el plazo de 12 horas se evalúan **después** de construir ese contenido, en las líneas 59–63. Aunque finalmente no sea necesario enviar nada, ya se pagó la reconstrucción. El límite de 150 elementos tampoco limita la preparación previa de `getFollowedAnimes()`.

`EpisodePushRegistration.schedule()` aplica debounce de 1,5 s y `ExistingWorkPolicy.REPLACE`; eso evita parte de las repeticiones, pero no sustituye una protección de reproducción ni la interrupción cooperativa del cálculo ya iniciado.

**Confirmado en código:** existe una entrada de WorkManager a una operación pesada compartida con el tracker que no se aplaza por reproducción. La captura no permite asegurar cuál TID de WorkManager correspondía a esta clase.

### C. La reconstrucción vuelve a recorrer todos los vistos por cada candidato

`WatchTrackingRepository.watched()` —líneas 216–247— recorre todas las claves canónicas y todas las URLs vistas para determinar los episodios de **un** anime. `getFollowedAnimes()` lo invoca por candidato, y un mismo anime puede aparecer en varias colecciones antes de deduplicarse.

Además, `identity()` recorre el mapa de seguimiento, `state()` decodifica una copia JSON y `link()` puede abrir una transacción, decodificar y volver a serializar estado. `all()` vuelve a cargar Room cuando se llama desde un hilo de fondo.

**Costo estructural:** los recorridos por anime e historial se multiplican. El trabajo escala aproximadamente con candidatos × episodios vistos, además de búsqueda de identidades, copias y serializaciones. No se midió aquí el tamaño de la base privada del usuario; no se inventa una cantidad de registros ni se atribuye todo el GC a un método concreto.

### D. La sincronización tiene protecciones parciales, no una política global de prioridad de reproducción

`SyncWorker.java:36–53` solicita `processQueue()` antes de consultar reproducción activa. Esa consulta evita restauración y tracking nuevos en parte del worker, pero no cancela trabajo ya iniciado.

`SyncEngine` también tiene sus propias rutas por conectividad, cola y listener realtime. Cuando `projectPlaybackChanges()` detecta cambios, refresca caché y ejecuta `SyncPreferencesRestorer.restoreFromRoom()`. Esa restauración recorre favoritos, historial, vistos, «Continuar viendo» y progreso. No comprueba reproducción activa en ese punto.

El guardado local del progreso actual sí debe continuar. El problema a resolver es la reconstrucción y sincronización masiva que no es necesaria para mostrar el frame actual, no desactivar toda persistencia ni todo Firebase.

## 3. Presión de asignaciones y limpieza de memoria

En los mismos 33 s se registraron **96 ciclos GC**: 82 `NativeAlloc`, 13 young/background y uno background completo. La traza completa contiene 130 ciclos incluyendo uno explícito.

Esto, junto con el CPU de `ReferenceQueueD` y `HeapTaskDaemon`, muestra actividad de creación/liberación de recursos que necesita revisarse. No demuestra una fuga: el snapshot del proceso principal era de aproximadamente **243 MiB PSS** y solo unos **253 KiB de SwapPss**.

Un GC concurrente llegó a 131 ms de duración total, pero **no equivale a detener la interfaz durante 131 ms**. En el tramo sin toques, la pausa máxima de marking observada fue de unos 2,48 ms y la de compactación de 1,65 ms. Su costo relevante aquí es también CPU y frecuencia, no una sola pausa larga.

## 4. Tirones y estado del dispositivo

En la superficie estable inicial de `EpisodeDetailActivity` se registró un intervalo de aproximadamente **903 ms** entre presentaciones —offsets 8,45–9,36 s— y otro posterior de 270 ms. El primero ocurrió antes de los eventos táctiles registrados.

En el intervalo de 903 ms, `androidx.work-2` consumió unos **897 ms de CPU** y `CW-Tracker` unos **846 ms**, en paralelo; también estaban activos AV1 y limpieza de memoria. Es una coincidencia temporal fuerte de carga, pero no un experimento que demuestre causalidad exclusiva.

La superficie de la app y FrameTimeline no son contadores directos de frames decodificados del video. Estos intervalos, los deadlines fallidos y la percepción de lag del usuario son compatibles con problemas de fluidez; no se convierten en una cifra inventada de frames de video perdidos.

El teléfono notificó estado térmico **1, leve**, con lectura de piel próxima a 40–41,4 °C. La alerta sola no identifica la causa ni demuestra limitación térmica severa. Hay decodificación AV1 por software confirmada por los hilos `dav1d`, que añade costo, pero no se leyó un contador fiable de dropped frames del elemento HTML5 en esta release.

Las transiciones posteriores por Inicio y nuevas instancias del reproductor quedaron separadas del tramo estable. No se usan para afirmar un reinicio espontáneo ni para atribuir al usuario una acción determinada.

## Prioridad de mejoras propuestas — sin aplicar

1. **Aplazar preparación pesada del tracker y registro push durante la reproducción.** Comprobar el estado también dentro de los recorridos, conservar una actualización pendiente y ejecutarla una sola vez al salir. Un guard solo al empezar el job no cubre el trabajo ya en curso.
2. **Construir una única vista de identidades y episodios vistos por ejecución.** Deduplicar candidatos antes de los cálculos costosos, indexar vistos por anime y evitar volver a copiar/normalizar todo el historial por cada fila. Separar una lectura de lista de las mutaciones de `link()`.
3. **Deduplicar registro push antes del cálculo masivo.** Usar cambios relevantes de seguimiento, token, usuario y preferencias; mantener el envío necesario sin recalcular por cada actualización rutinaria de progreso.
4. **Separar progreso actual de sincronización masiva.** Mantener escritura local y operaciones necesarias para no perder avance; diferir proyecciones completas a preferencias, refrescos de otras pantallas y lotes grandes hasta un momento apropiado.
5. **Validar con la misma reproducción y workers identificados.** Medir CPU de tracker/workers, ciclos GC y cadencia antes/después. No cambiar de códec, calidad o servidor a la vez: impediría saber qué cambio mejoró el resultado.

## Evidencia y límites

Evidencia local: `C:\Users\HP VICTUS\.codex\visualizations\2026\11\02\01a1999f-8353-7321-8120-3b107c4f0cf2\honor-live-lag-20261103T195427Z`.

Incluye `live.perfetto-trace`, análisis SQL por PID, CPU del intervalo sin toques, eventos de GC, registros de superficie, snapshots de sistema y hash del APK instalado. Los nombres de algunos procesos no estaban presentes en la traza; se correlacionaron mediante los PID capturados por ADB. No se encontraron errores de parseo de Perfetto.

**No se modificó código de la app, configuración, datos ni caché. No se reprodujo contenido desde ADB.** Solo se añadió este informe y evidencia diagnóstica. No se ejecutó build ni suite de pruebas, porque esta fue una revisión de solo lectura.

Quedan sin demostrar: la clase exacta de cada worker caliente, el reparto de asignaciones por método, la cantidad de frames decodificados perdidos, una causa única para todos los tirones y la hipótesis de caché dañada. Las rutas de carga de fondo y su costo medido sí justifican priorizar esas optimizaciones antes de atribuir todo a red o hardware.
