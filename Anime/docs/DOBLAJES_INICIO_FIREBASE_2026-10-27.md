# Doblajes en Inicio — 27 de octubre de 2026

Se añadió **Doblajes inmediatamente después de Lo mas popular**, con hasta 16 tarjetas y
**Ver más** hacia una cuadrícula paginada. Los títulos proceden de `catalogo_audio`
con `hasDub == true`, descubierto por la comunidad. No se consulta a las webs para
construir esta fila. No se afirma que todos los episodios estén doblados.

## Lecturas y protección ante fallos

- Un repositorio único por instalación comparte las páginas entre Inicio y la cuadrícula.
  Serializa las cargas en los ejecutores de fondo; los callers concurrentes reutilizan
  la respuesta guardada, sin bloquear el hilo de UI.
- Caché persistente de cada página durante **6 horas + 0–60 minutos aleatorios**.
  Incluye resultados vacíos y conserva el último resultado válido ante fallos.
  El renderer de Inicio revisa su caché de presentación a los 15 minutos, pero la
  consulta a Firebase sigue gobernada por el repositorio de 6–7 horas.
- Ni refrescar Inicio ni tocar reintentar permite saltarse la protección:
  mínimo 15 minutos entre refrescos manuales exitosos de una página.
- Fallos: espera exponencial de 1 minuto hasta 1 hora, más 0–30 segundos aleatorios.
  El estado se guarda para mantener la espera al reiniciar el proceso. Un éxito
  reinicia el contador. No hay bucles de reintento ni listeners permanentes.
- Presupuesto temporal de las consultas de una página: 12 segundos. Si vence
  `Tasks.await`, la tarea pendiente del SDK se conserva y se reutiliza al reintentar;
  no se apilan nuevas consultas sobre una tarea que todavía sigue en curso.
- Paginación por ID de documento y cursor, **sin offsets ni descarga completa de
  la colección**. No se avanza automáticamente por páginas vacías o con alias;
  la cuadrícula ofrece una acción explícita para continuar.
- Inicio solo inicia la carga cuando la fila está visible o próxima al viewport.

### Presupuesto de una página fría

1. Consulta de audio: máximo **24 documentos**.
2. Compatibilidad con registros antiguos: como máximo una consulta adicional por
   hasta 10 títulos, limitada a **24 documentos**. Recupera el alias con el slug
   del proveedor cuando el registro principal solo tiene un ID `canon_…`.
3. Portadas faltantes: se aprovecha primero la caché local. Si todavía faltan,
   se consultan en lotes de hasta 10 IDs, con un total de **24 documentos** como
   máximo. No hay una consulta independiente por cada anime.

Con registros ya completos, una página necesita una consulta de hasta 24 documentos.
El caso de compatibilidad más costoso tiene hasta **5 consultas / 72 documentos**,
una vez por ventana de caché y por página visitada. Una consulta vacía también puede
tener coste mínimo de lectura; no es una estimación de facturación del proyecto.
Las tarjetas se deduplican por identidad canónica, también entre páginas del listado.

**La caché es por instalación, no global entre teléfonos.** Doscientos dispositivos
nuevos pueden efectuar doscientas cargas de una página; no se promete una única
consulta para toda la comunidad. No se introducen documentos centrales de bloqueo
ni escrituras al abrir Inicio. La guía oficial recomienda evitar puntos de contención
y aumentar el tráfico gradualmente: [buenas prácticas de Firestore](https://firebase.google.com/docs/firestore/best-practices).

## Aprovechamiento del catálogo colaborativo

`CatalogAudioInfo` ahora admite `detailUrl` y `poster`. Solo se comparten enlaces de
detalle válidos de las fuentes activas y portadas permanentes, sin firmas temporales.
Se completan al visitar detalles que ya tienen doblaje confirmado, incluidos los
caminos que retornaban pronto por caché o por una etiqueta explícita de Latino.

El guardado se combina dentro de una transacción. Una observación tardía de `Sub`
no elimina un doblaje registrado por otro usuario. Los campos completos no provocan
escrituras repetidas, y una actualización concurrente se vuelve a evaluar contra el
documento actual. Se agrupan intentos simultáneos de un documento dentro del cliente;
un fallo de contribución impone una espera de 5 minutos más variación aleatoria.

Los registros históricos no necesitan migración masiva. Para enlaces faltantes se
aprovechan las tarjetas locales y los alias antiguos de AnimeAV1. No se transforma
un título canónico en un enlace inventado ni se supone la ruta Latino de JKAnime.
Los registros sin destino recuperable se omiten hasta poder completarlos con la
navegación de la comunidad. Esto puede reducir la cantidad inicial de tarjetas.

## Validación y límites

- `:app:testDebugUnitTest`: **871 pruebas**, sin fallos ni errores.
- `:app:assembleDebug`: correcto.
- `:app:lintDebug`: cero errores; conserva advertencias del proyecto.
- JVM: **256 llamadas concurrentes** al mismo repositorio, incluidas solicitudes
  de refresco, producen **una sola carga**. También se prueban caché al recrear el
  repositorio, cursores, negativos, resultados vacíos, aislamiento de las tarjetas,
  espera creciente y recuperación tras fallo.
- JVM: 200 instalaciones simuladas, con 20 reintentos inmediatos cada una ante
  indisponibilidad, producen 200 intentos en total, no 4.000.
- Emulador local de Firestore: **256 clientes**, **768 consultas**, **13.824
  documentos devueltos**, todos completados en 2,091 segundos en esta máquina.
  Cada cliente ejecutó consulta de audio, alias y lote de portadas con datos sintéticos.
  Se verificaron filtros y exclusión del cursor entre páginas.
- Prueba remota mínima, solo lectura: consulta de `hasDub` con límite 1 y consulta
  de alias con límite 2 respondieron HTTP 200. La muestra confirmó el formato legado
  sin portada/enlace y un alias recuperable. No se hicieron escrituras en producción.
- No se pudo inspeccionar la versión desplegada de las reglas mediante la API
  administrativa (HTTP 403); esto no fue un rechazo de las consultas del catálogo,
  que sí respondieron HTTP 200. La copia local del panel permite estas colecciones.
- No había dispositivo ADB conectado: queda pendiente la comprobación visual y de
  navegación en Android. La carga del emulador comprueba el contrato de consultas REST,
  no ejecuta la interfaz ni el SDK Android. No certifica capacidad, cuotas ni latencia
  del proyecto real para 256 teléfonos; no se realizó una prueba de carga en producción.
- No se desplegaron reglas, índices ni funciones y no se publicó una APK.

Código de referencia: `DubbedCatalogRepository`, `FirebaseDubbedCatalogSource`,
`DubbedCatalogCards`, `CatalogAudioMerge`, `HomeSectionsRepository`,
`GeneroAnimeActivity`, `FirestoreService` y `AnimeDetailActivity`.
Prueba local de consultas reproducible: `scripts/test-dubbed-catalog-emulator.py`.

## Corrección de caché en release — 29 de octubre de 2026

La APK release inspeccionada ofuscaba `DubbedCatalogRepository.Page/State` y
eliminaba la firma genérica de `Page.items`. Tras guardar y volver a leer una
página, Gson devolvía mapas `LinkedTreeMap` en lugar de `AnimeItem`, provocando
`ClassCastException` y el mensaje de error tanto en Inicio como en **Ver más**.
Las pruebas anteriores usaban un caché de objetos en memoria; no cubrían esa
deserialización después de R8. La consulta principal de producción, de solo
lectura y limitada a 24 documentos, respondió correctamente durante el diagnóstico.

Se conservan exclusivamente los dos DTOs de esta caché mediante reglas R8 y
se cambia su prefijo a `dubbed_catalog_v2_`. Así se vuelve a consultar el catálogo
en lugar de interpretar los JSON incompatibles de releases anteriores.
No hace falta borrar los datos del usuario.

Validación de la corrección:

- Reproducción con los DTOs reales, Gson 2.10.1 y R8: las reglas anteriores fallan
  con `LinkedTreeMap cannot be cast to AnimeItem`; las corregidas pasan.
- `scripts/test-dubbed-cache-r8.ps1`: regresión sin red que minifica los DTOs reales
  con las reglas de la app y comprueba tarjeta, cursor, TTL, backoff y claves JSON.
- Se añade una prueba JVM con caché JSON, recreación del repositorio y recuperación
  offline. Las 12 pruebas de repositorio y tarjetas pasan.

Referencia sobre el contrato de reflexión:
[Gson y ProGuard/R8](https://google.github.io/gson/Troubleshooting.html#proguard--r8).
