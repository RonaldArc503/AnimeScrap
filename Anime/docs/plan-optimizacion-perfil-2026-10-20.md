# Plan para corregir el lag de Perfil y cumplir el objetivo local first

Fecha: 20 de octubre de 2026.  
Estado: propuesta para ejecución por etapas. Al crear este documento no se modificó código ni se midió una APK nueva.

## Objetivo y evidencia inicial

Eliminar las pausas perceptibles al entrar y desplazarse por Perfil, conservando la identidad de episodios entre fuentes, el progreso, las acciones de las tarjetas y los contadores. Después, hacer que los datos del perfil estén disponibles sin conexión y definir qué posters se conservan realmente para uso offline.

El registro aportado muestra frames de 800 y 711 ms, 51 y 42 frames omitidos y un `Davey!` de 1591 ms cerca de las 00:49:30–00:49:31; a las 00:49:43 aparece otro frame de 619 ms. La captura no incluye un evento de navegación que atribuya esos frames con certeza a Perfil. También registra un `Davey!` de 1152 ms durante Splash: se diagnosticará como problema separado. No hay `FATAL EXCEPTION` en esa captura.

Hallazgos del checkout actual:

- `ProfileFragment.loadData()` lee Room, historial JSON y terminados fuera del hilo principal, pero `applyRoomUserData()` deduplica favoritos, mezcla, ordena y reemplaza tres listas en UI (`ProfileFragment.java:386–535`).
- Dos observadores LiveData, `onResume()` y `onHiddenChanged()` pueden encolar cargas repetidas (`ProfileFragment.java:225–247`). `LocalPersistenceManager.executeAsync()` usa un solo executor, por lo que se ejecutan en serie (`LocalPersistenceManager.java:49,175–179`).
- `WatchedHistoryAdapter.onBindViewHolder()` resuelve número de episodio, estado visto y progreso por tarjeta (`WatchedHistoryAdapter.java:70–97`). `WatchedManager.isWatched()` incluye memoria, Room e identidad canónica; no equivale a una sola lectura de preferencias.
- `fragment_profile.xml` coloca tres `RecyclerView` de altura variable y sin scroll interno dentro de un `NestedScrollView` (`fragment_profile.xml:2,348–435`).
- Historial y terminados aún utilizan `SharedPreferences`/JSON además de Room. Perfil ya muestra `FirebaseUser` y una caché local antes de la respuesta remota (`ProfileFragment.java:253–281`).
- Historial y favoritos ya usan `DiskCacheStrategy.ALL`; Glide tiene un límite de 100 MB dentro de `cacheDir` (`MyAppGlideModule.java:20–24`). Esa caché puede expulsar imágenes y no constituye almacenamiento permanente.
- `SplashActivity` envía a `NoInternetActivity` si falta conexión (`SplashActivity.java:35–42,235–239`). La promesa de abrir la app desde cero en modo avión exige tratar también ese flujo.

## Principios de ejecución

1. Cambiar una causa a la vez y volver a medir antes de ampliar la refactorización.
2. Conservar Java, Room, las reglas actuales de identidad canónica y sincronización con Firestore. No convertir un problema de rendimiento en una migración de datos sin necesidad comprobada.
3. Mantener separados el total de datos del usuario y los elementos que se muestran inicialmente. Las acciones de quitar, limpiar y cambiar sección deben operar sobre la fuente correcta.
4. No usar `0 ms`, `0 frames perdidos` ni `60/120 fps sostenidos` como resultados garantizados. La meta principal es eliminar frames congelados y mejorar las métricas respecto a una línea base reproducible.
5. Validar cada cambio de navegación en una APK instalada en el dispositivo. La compilación y las pruebas JVM no prueban la fluidez ni descartan cierres al entrar a Perfil.

## Fase 0 — Establecer la línea base y localizar el frame lento

**Trabajo**

- Registrar en el dispositivo la acción exacta y el instante de: abrir Perfil desde Inicio, volver a Perfil, cambiar entre Historial/Favoritos/Terminados, desplazarse y quitar una tarjeta.
- Capturar FrameTimeline/Perfetto para esas acciones. Medir por separado consulta local, preparación de listas, aplicación en UI, enlace de tarjetas y medición/dibujo de layout. Usar marcas de traza temporales solo en una compilación de diagnóstico si la traza por sí sola no identifica el tramo.
- Repetir con el tamaño real de datos y con una colección grande representativa. Registrar tasa de refresco, número de elementos, primera entrada y entradas posteriores.
- Medir Splash por separado; sus 1152 ms no se imputarán a Perfil.

**Salida y condición para avanzar:** tabla con mediana y percentil 95 de tiempo hasta contenido visible, frames lentos/congelados y tiempo de cada tramo. Identificar si domina cálculo en UI, `onBindViewHolder`, layout o una combinación. Conservar la traza inicial para comparar.

## Fase 1 — Una carga coherente y preparación fuera de UI

**Trabajo**

- Construir un snapshot de presentación con listas finales, contadores totales y campos necesarios para cada tarjeta. Capturar el contexto de aplicación y el UID antes de lanzar el trabajo; evitar `requireContext()` desde tareas que pueden terminar después de destruir la vista.
- Leer Room y JSON local en segundo plano. Trasladar la deduplicación de favoritos, mezcla de historial, normalización, extracción de episodio y ordenación fuera de `applyRoomUserData()`. Conservar las reglas de `CanonicalAnimeUtil` al optimizar búsquedas; una clave simple por título podría separar o unir animes erróneamente.
- Aplicar el snapshot en UI solo si aún corresponde a la vista, sesión y generación de carga vigentes. Una eliminación o limpieza posterior no debe ser revertida por un resultado antiguo.
- Sustituir las invalidaciones completas por snapshots independientes y cambios precisos (por ejemplo, `ListAdapter`/`DiffUtil`) una vez que los adapters dejen de compartir listas mutables. No llamar `notifyItemRangeInserted()` si `getItemCount()` todavía expone la lista completa.

**Aceptación:** abrir Perfil no ejecuta bucles de deduplicación ni ordenación en UI; contadores y tarjetas coinciden tras reproducir, quitar o limpiar; cambiar de cuenta o salir de Perfil no permite que un resultado antiguo repinte datos.

## Fase 2 — Consolidar eventos y aligerar cada tarjeta

**Trabajo**

- Reunir las señales de LiveData, `onResume()` y `onHiddenChanged()` en una sola solicitud de refresco. Un debounce corto puede consolidar ráfagas, acompañado de control de generación y cancelación de callbacks al destruir la vista.
- Preparar `isWatched`, `progressMs`, episodio, etiquetas y URL de imagen normalizada antes de `onBindViewHolder()`. Reproducir las reglas de `WatchedManager.isWatched()` —incluida la coincidencia canónica— y actualizar el snapshot cuando cambie ese estado.
- Evitar backfill, escrituras a preferencias, consultas y búsquedas de URLs durante el enlace o dibujo. Dar prioridad a las tarjetas visibles antes de cualquier precarga.

**Aceptación:** una ráfaga de eventos provoca una sola carga efectiva; las tarjetas muestran el mismo estado y progreso que antes, incluso al marcar/desmarcar visto entre AnimeAV1 y JKAnime; el enlace de tarjetas no dispara persistencia o backfill.

## Fase 3 — Corregir la estructura de scroll si la traza muestra coste de layout

**Decisión basada en Fase 0 y en la segunda medición:** si la medición de las listas sigue ocupando frames largos, sustituir `NestedScrollView` y las tres grillas de altura variable por un `RecyclerView` principal reciclable, con cabecera y una sola sección de tarjetas visible. Mantener la grilla de dos columnas y la cabecera a ancho completo. Configurar el `LayoutManager` antes de inflar cualquier cabecera usando el `RecyclerView` como padre; este orden ya causó un cierre de Perfil en una implementación anterior.

La paginación de 16 elementos queda como alternativa temporal si el cambio estructural necesita dividirse. En ese caso, manejar por sección el lote visible, la posición de scroll, el llenado de una pantalla que aún no permite scroll, la prevención de inserciones duplicadas y el total completo de los contadores.

**Aceptación:** desplazarse hasta el final permite acceder a todos los elementos, sin saltos ni duplicados; las tres secciones, el menú, abrir episodio y quitar tarjetas funcionan; entrar a Perfil no cierra la app en el dispositivo.

## Fase 4 — Datos de perfil local first y funcionamiento sin conexión

- Mantener la presentación inmediata desde `FirebaseUser` y la caché local. Guardar los datos disponibles tras autenticación y distinguir perfil remoto ausente, error de red y caché caducada. Aplicar un intervalo de reintento para el documento ausente sin ocultar información local.
- Definir cuál es la fuente local de verdad para historial, favoritos y terminados antes de afirmar que Perfil lee solo Room. Preservar datos legacy y sincronización durante cualquier transición; no duplicar ni perder registros.
- Si el requisito es **abrir la app desde cero en modo avión con una sesión ya iniciada**, corregir el bloqueo de red de Splash y permitir la navegación con los datos locales; sincronizar al recuperar conexión. Si el requisito incluye iniciar una sesión nueva sin internet, documentar ese comportamiento por separado porque la autenticación actual depende de Firebase.
- Mantener datos y cachés de perfil asociados al UID, y comprobar cierre de sesión y cambio de cuenta.

**Aceptación:** con sesión previamente iniciada, un arranque en modo avión llega a Perfil y muestra datos locales correctos; al reconectar, la sincronización no duplica ni sobrescribe cambios más recientes. El caso sin documento de Firestore no lanza una consulta en cada navegación.

## Fase 5 — Posters disponibles offline de forma verificable

- Conservar Glide para la carga normal. Medir aciertos de caché y elegir qué imágenes deben estar garantizadas offline: solo tarjetas visibles/recientes, favoritos, todo el historial o todas las secciones. Definir presupuesto de almacenamiento y política de sustitución antes de descargar en masa.
- Si se requiere garantía, almacenar esos archivos en una zona persistente administrada por la app y mantener un índice URL/versión/archivo asociado al usuario cuando corresponda. Glide puede mostrar esos archivos locales. La caché LRU en `cacheDir` queda como acelerador, no como garantía.
- Programar descargas con baja prioridad y límites, sin competir con el renderizado; probar URLs normalizadas iguales a las que usan los adapters. `downloadOnly()` puede adelantar los bytes originales, pero aún queda decodificación/transformación al mostrar la tarjeta.

**Aceptación:** tras descargar el conjunto definido, cerrar por completo la app y abrirla en modo avión muestra esas imágenes; al faltar una imagen se ve el placeholder sin bloquear; el espacio usado permanece dentro del presupuesto y la limpieza de cuenta elimina lo que corresponda.

## Fase 6 — Problema independiente de arranque

Analizar el `Davey!` de 1152 ms en Splash con su propia traza. Revisar inicialización y trabajo en el hilo principal de `AnimeApp`/Splash, sin atribuirlo a Perfil ni retrasar las correcciones ya demostradas en esa pantalla. Esta fase puede avanzar en paralelo como diagnóstico, pero sus cambios se verifican por separado.

**Aceptación:** el arranque no presenta frames congelados en las repeticiones de control y la navegación/autenticación conserva su comportamiento esperado.

## Puertas de verificación

Tras cada fase de código: compilar, ejecutar las pruebas relevantes de identidad/progreso y navegación, instalar en el dispositivo y repetir las acciones de la línea base. Comparar trazas del mismo dispositivo y tamaño de datos. Como objetivo inicial, eliminar frames mayores de 700 ms al entrar a Perfil en las repeticiones de control y reducir de forma medible los frames lentos; ajustar la meta de percentil 95 tras conocer la línea base y la tasa de refresco real.

Regresiones que se deben comprobar antes de cerrar: primer arranque de Perfil, fragment conservado por `hide/show`, regreso desde reproductor, datos que llegan tras sincronización, cambio de sección, lista vacía, historial largo, quitar/limpiar, modo avión, documento de perfil ausente, cierre de sesión y cambio de cuenta. Un build correcto por sí solo no cumple estas puertas.

## Orden para proceder

1. Fase 0: traza y línea base.
2. Fases 1 y 2: un cambio acotado por vez, con medición y QA de dispositivo después de cada uno.
3. Fase 3 solo si la traza confirma que el layout sigue dominando.
4. Fases 4 y 5 para cumplir el alcance offline definido; validar el arranque en modo avión antes de declararlo logrado.
5. Fase 6 como diagnóstico y corrección independiente del arranque.

No se propone instalar una nueva dependencia, cambiar proveedores de contenido ni realizar una migración general de arquitectura para resolver el lag inicial.
