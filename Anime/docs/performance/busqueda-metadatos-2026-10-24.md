# Búsqueda, filtros e identidad del carrusel — 24 de octubre de 2026

La fase 4 implementa tres correcciones: descartar búsquedas obsoletas desde el
momento de editar, filtrar por estado/género verificables y evitar que el carrusel
combine metadatos de obras o temporadas distintas. No se considera completado
el plan integral de rendimiento.

## 4A: vigencia y coste de búsqueda

`SearchRequestGate` cambia la generación al editar, limpiar, cambiar filtros y
destruir la vista. Cancela los Future registrados, incluidos los que terminaron
de registrarse después de quedar obsoletos. Las publicaciones comprueban la
generación de la vista vigente; ya no basta con que el fragmento siga añadido.

`SearchQueryEngine` conserva el orden AnimeAV1→JKAnime, los candidatos locales,
los alias dinámicos, la relevancia y el fallback anteriores. Comprueba vigencia
antes y después de cada proveedor y de la resolución de alias; una llamada vieja
no continúa recorriendo candidatos. Los scrapers existentes usan Jsoup y no
exponen un Call cancelable: Future/interrupción no garantizan detener un socket
ya abierto. Su respuesta se ignora y no inicia el siguiente candidato. Las nuevas
consultas de metadatos sí registran y cancelan su Call de OkHttp.

Se conserva el debounce de 450 ms. Durante esa espera se muestra «Buscando…»
estático; el shimmer comienza cuando hace falta una búsqueda sin resultado en
memoria. Esto evita animarlo por cada edición de una consulta ya cacheada.
`SearchListAdapter` captura identidad/contenido y aplica DiffUtil; una actualización
de metadatos sin cambios visibles no vuelve a enlazar tarjetas. El clic consulta
la posición vigente del holder. Se desactivan las animaciones de inserción para
conservar la presentación anterior al sustituir una consulta.

## 4B: filtros con datos de catálogo

`SearchMetadata` separa los hechos del catálogo de AnimeItem y del progreso.
La clave combina fuente y URL normalizada de detalle; conserva temporadas y
proveedores separados. Los estados son emisión, finalizado, próximo y desconocido.
Los géneros se normalizan a la taxonomía existente. No se deducen del título,
de palabras de la URL ni del número de episodio.

`SearchMetadataRepository` reutiliza el estado explícito del proveedor de una
ficha Room válida y su propia caché JSON versionada `search_metadata_v1_*`.
Los géneros antiguos de la ficha carecen de procedencia suficiente y se vuelven
a verificar desde el encabezado del proveedor. Los resultados de búsqueda
actuales no proporcionan esos campos de listado. La nueva caché no modifica
tablas, esquemas ni datos de progreso/completados.

Sólo se enriquece al activar estado o género. `SearchMetadataCoordinator` usa
como máximo **dos trabajadores**, un presupuesto total de **12 segundos** y
llamadas de hasta **5 segundos**, acotadas también por el tiempo restante.
Presenta coincidencias verificadas a medida que llegan. Una incompatibilidad
conocida excluye el resultado aunque falte otro dato; los desconocidos no se
presentan como coincidencias. Al agotarse el presupuesto se cancelan las llamadas
pendientes y se informa de datos insuficientes, con reintento, en vez de afirmar
que no existen coincidencias. Los errores se distinguen de los datos desconocidos.

«Todos» recupera los resultados sin ese filtro. La selección de filtros se guarda
al recrear el fragmento. El filtro de audio conserva sus indicadores/etiquetas
explícitas anteriores; no se añadió una sonda de reproducción ni se promete
detectar todo doblaje que no figure en el listado.

## 4C: identidad de obra y temporada

`CarouselMetadataIdentity` exige coincidencia exacta normalizada con un alias
del mismo registro de catálogo tanto para el título del proveedor como para
su slug. No elimina temporadas, partes o años. Si dos URLs distintas del mismo
proveedor cumplen la identidad, el candidato se considera ambiguo.

La resolución AniList del carrusel usa esa selección exacta antes de fusionar
sinopsis, póster y banner. Kitsu sólo enriquece una ficha si pasa la misma
comprobación; de lo contrario mantiene la ficha del proveedor. El fallback del
carrusel conserva su arte del proveedor: la búsqueda anterior de arte por título
difuso no devuelve identidad suficiente para verificar la fusión. Esto puede
conservar un póster de menor resolución en ese fallback.

La procedencia se conserva en `AnimeItem.catalogMetadataSource` y en las copias
de caché. La caché del carrusel pasa a `home_carousel_identity_v3`; se invalidan
sólo sus claves incompatibles anteriores. Los umbrales generales de matching,
las identidades de seguimiento/completados y la configuración de Firebase quedan
intactos. El identificador de serialización de AnimeItem se fijó al de la versión
anterior para conservar objetos de navegación guardados antes de añadir el campo.

## Validación

- **752 pruebas unitarias, cero fallos**: veinte casos nuevos sobre generaciones,
  respuesta lenta obsoleta, fallback/relevancia, estado y géneros reales,
  desconocidos, claves de temporada/fuente, combinación de audio/estado/género,
  publicaciones parciales, plazo total y cancelación de llamadas con límite de
  dos trabajadores, ef/Fia, ambigüedad, temporadas/años y serialización anterior.
  Se ejecutó la suite completa, incluidos los consumidores existentes de matching,
  fallback y completados.
- `:app:assembleDebug` y `:app:assembleBenchmark`: compilación correcta del
  candidato final optimizado. La incidencia local de conexión loopback del JBR
  se resolvió para esos comandos mediante opciones temporales del proceso;
  no se modificó la configuración del proyecto para eludirla.
- `:app:lintDebug`: **no aprobado: 82 errores y 837 advertencias**. Los 82 errores
  previos siguen abiertos; la fase anterior registró 842 advertencias. No se
  añadieron supresiones globales ni una baseline para ocultarlos. Lint se ejecutó
  por separado de la compilación final y su fallo no se presenta como un build aprobado.

## Comparación y recorridos en el teléfono

HONOR LGN-NX3, Android 16, 720 × 1610, pantalla informando 60 Hz. Referencia y
candidato usan variante benchmark optimizada, la misma firma y ART `verify`.
Se precalentaron las consultas «naruto» y «bleach» y se alternaron diez veces.
En cada pasada se reinician contadores, se limpia el campo, se introduce la nueva
consulta, se esperan 1,2 segundos y se captura gfxinfo; se verifica después que el
resultado esperado esté visible. Se conserva el debounce de 450 ms. No mide
latencia de red ni tiempo exacto hasta contenido utilizable.

| Métrica de cambio de consulta con caché | Referencia | Candidato final |
|---|---:|---:|
| Pasadas | 10 | 10 |
| P95 mediano de cada pasada | 22,5 ms | 21,5 ms |
| P99 mediano de cada pasada | 22,5 ms | 21,5 ms |
| Rango de P99 entre pasadas | 14–31 ms | 18–34 ms |
| Cuadros fuera de plazo / contabilizados | 26 / 111 | 23 / 118 |
| Tasa sumada de cuadros fuera de plazo | 23,42 % | 19,49 % |
| Temperatura de batería al inicio/final | 29,4/29,8 °C | 29,8/30,0 °C |

Son **medianas de percentiles por pasada**, no percentiles calculados agrupando
todos los cuadros. Cada transición tiene pocos cuadros, por lo que P95/P99
coinciden; sus tasas cambian mucho con unos pocos cuadros. La diferencia de
1 ms no demuestra una mejora grande ni equivalencia estadística. El máximo
P99 observado es algo mayor en el candidato. La temperatura de batería no es
una medición de CPU/GPU. Son muestras ADB secuenciales con caché y catálogo reales,
no un Macrobenchmark aprobado ni una medida del desplazamiento continuo.

Los lotes intermedios mostraron cuadros adicionales por la animación de inserción
y el shimmer durante el debounce. Se corrigieron ambas rutas y se repitieron las
diez pasadas del candidato definitivo; no se mezclan esos lotes con esta tabla.

Los recorridos funcionales del candidato final se documentan en `verified-qa/`:

- Naruto se excluye de «En emisión» y «Próximo» y aparece en «Finalizado».
- Al combinar «Finalizado» y «ROMANCE», Naruto queda excluido; se conserva la
  coincidencia verificada «The Last: Naruto the Movie».
- «Todos los géneros» y «Estado: Todos» recuperan Naruto. Al ampliar el conjunto,
  la lista puede conservar la tarjeta previamente visible: se recorrió hasta el
  principio para comprobar los primeros resultados.
- Los filtros y la consulta se conservan al rotar a horizontal y volver a vertical.
- El resultado abre AnimeDetailActivity y se puede regresar a la búsqueda.
- «Solo Latino» devuelve un conjunto vacío para estos resultados de Naruto; al
  desactivarlo se recupera la lista. Esto valida los indicadores actuales del
  listado, sin afirmar que Naruto carezca de doblaje en su ficha.
- Borrar la consulta y esperar trece segundos no vuelve a mostrar sus tarjetas;
  la consulta posterior «bleach» presenta Bleach.

El resultado consolidado tiene `passed: true`. Se completó en dos tramos sobre
el mismo APK después de adaptar la comprobación al ancla de lista conservada.
Un intento preliminar con el teclado cubriendo el viewport quedó descartado;
no fue un cierre de la aplicación ni se cuenta como una prueba aprobada.
Las respuestas lentas, el plazo agotado y los errores de red se verifican con
fixtures deterministas; no se apagó la conexión inalámbrica del teléfono.

## Evidencia y alcance restante

Carpeta local:

`C:\Users\HP VICTUS\.codex\visualizations\2026\10\24\01a16f5d-fa71-7532-839d-47161d778530\phase4`

- `before-source.zip`, `before-hashes.json`: fuentes anteriores a la fase.
- `baseline.apk`: referencia instalada al comenzar, SHA-256
  `4fd358d4a1408a3ba8381cf84a39ac1d1d31d3251117d72999e89c043b345734`.
- `final.apk`: variante benchmark final, SHA-256
  `b909fc27fd7e76105644ee9aed8e03620b412cf2ecef69244821a9f978eb3fdb`.
- `baseline/` y `verified/`: diez cambios de consulta por versión, contadores,
  temperatura de batería y configuración de pantalla.
- `verified-qa/`: capturas y resultado de los recorridos del APK final.
- `updated/` y `final/`: lotes intermedios con animación/shimmer, conservados para
  diagnóstico y excluidos de la comparación del candidato definitivo.
- `final-apk-build.log`, `final-lint.log` y `validation.json`: comprobaciones finales.
- `installed-receipt.json`: APK extraído del teléfono coincidente con `final.apk`
  y rotación original restablecida. `source-comparison.json` verifica el alcance
  contra la copia previa; no hay archivos de fuentes eliminados.
- `carousel-final-*.png` y `carousel-final-result.json`: muestra de tres tarjetas
  y navegación del carrusel final. No representa una auditoría de cada registro
  de los catálogos externos; el caso ef/Fia se valida con fixtures locales.
- `serialization-before/` y el fixture de prueba: evidencia de compatibilidad con
  el modelo previo, con datos de ejemplo.

Las instalaciones usan `adb install -r` con firma compatible. No se hizo commit,
push, publicación ni cambios externos de configuración. Se conservan los cambios
preexistentes ajenos a esta fase en el árbol de trabajo.

La siguiente entrega es la **fase 5: lifecycle de manga, imágenes y reproducción
nativa**. Continúan pendientes la preferencia de precarga y la regresión integral,
incluida la deuda de Lint, otros dispositivos, TV y todos los proveedores.
