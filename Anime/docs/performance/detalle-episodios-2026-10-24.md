# Fluidez del detalle y episodios — 24 de octubre de 2026

La fase 3 convierte el contenido vertical del detalle de anime en una sola lista
reciclable. En diez recorridos por versión en el teléfono, el P99 mediano al
abrir el detalle bajó de 400 a 250 ms; al saltar al episodio 100, de 175 a 81 ms.
Son observaciones del recorrido descrito; todavía hay cuadros lentos y no se
considera corregido todo el rendimiento de la aplicación.

## Cambios y comportamiento conservado

- `activity_anime_detail.xml` tiene un único RecyclerView vertical, coordinado con
  el AppBar existente. `DetailContentRows` conserva los controles de cabecera y
  permite actualizarlos cuando están fuera de pantalla; sus hosts no reservan
  altura para controles ocultos.
- `SeasonAdapter` compone cabecera, episodios y pie de cada temporada con
  ConcatAdapter. Los episodios comparten holders entre temporadas y se crean
  según el viewport. Ya no hay un RecyclerView vertical de episodios dentro de
  una temporada medida por un NestedScrollView.
- `DetailEpisodeRows` conserva las ventanas de **24 episodios**, los números y
  URLs originales. Guarda la página por identidad del catálogo, distingue
  temporadas con el mismo nombre y rechaza saltos a episodios inexistentes.
  Tener 220 episodios no limita el acceso a los restantes: se cambia de ventana.
- `DetailScrollPosition` guarda la fila por URL/temporada y su desplazamiento;
  restaura después de recibir el catálogo. Conserva el ancla al recrear la
  actividad y al incorporar temporadas adicionales. Las comparaciones de
  contenido usan valores capturados para detectar cambios en modelos mutables;
  un refresco exclusivo de progreso no reconstruye el catálogo.
- La cabecera compacta y la barra flotante usan la posición real de los controles
  o de sus filas cuando esos controles están separados del viewport.
- Se conservan los listeners de reproducción y marcado como visto, el progreso,
  favoritos, fuentes, acceso anime→manga y el umbral existente del 90 %. Las
  imágenes de episodios siguen usando el adaptador y la configuración anteriores.

Las fuentes principales son `AnimeDetailActivity.java`, `adapters/SeasonAdapter.java`,
`adapters/EpisodeAdapter.java`, `ui/DetailContentRows.java`,
`ui/DetailEpisodeRows.java`, `ui/DetailScrollPosition.java` y
`ui/DetailStickyHeader.java`. No se modificaron los reproductores ni los scrapers.

## Comparación en el teléfono

HONOR LGN-NX3, Android 16, 720 × 1610, mediante ADB. Referencia: APK de la entrega
anterior de Inicio; candidato: variante benchmark optimizada de esta fase.
Ambas versiones tienen el mismo certificado y modo ART `verify`. Las
instalaciones realizadas por esta entrega usan `adb install -r`, sin borrar datos.

Se abrió Naruto desde resultados de búsqueda, se esperó dos segundos y se
capturaron contadores gfxinfo. Después se alcanzó el control de salto, se
reiniciaron contadores, se saltó al episodio 100 y se capturó tras un segundo.
Se regresó a los resultados para repetir. Hubo precalentamiento y diez pasadas
por versión. Son aperturas dentro de un proceso ya iniciado, con catálogo y red
reales; no representan arranque frío ni tiempo exacto hasta contenido utilizable.

Los percentiles son **medianas de los percentiles de cada pasada**. El porcentaje
de cuadros fuera de plazo suma los contadores de todas las pasadas.

| Escenario y métrica | Referencia | Candidato |
|---|---:|---:|
| Abrir detalle: P95 mediano | 16 ms | 15 ms |
| Abrir detalle: P99 mediano | 400 ms | 250 ms |
| Abrir detalle: cuadros fuera de plazo | 8,73 % | 6,48 % |
| Salto al 100: P95 mediano | 29 ms | 26 ms |
| Salto al 100: P99 mediano | 175 ms | 81 ms |
| Salto al 100: cuadros fuera de plazo | 10,45 % | 6,95 % |

No se atribuyen las fotos de memoria del proceso exclusivamente al detalle:
también contienen las pantallas conservadas y otros servicios de la aplicación.
El reciclaje se comprueba aparte mediante pruebas con catálogos controlados.
Estas mediciones ADB no equivalen a un Macrobenchmark aprobado ni sustituyen
trazas completas. Los problemas de instrumentación del dispositivo registrados
en la entrega anterior siguen pendientes.

## Validación

- `:app:testDebugUnitTest`: **732 pruebas, cero fallos**. Los diez casos nuevos
  cubren catálogos vacíos y de 1/24/25/220 episodios, salto y rechazo, límites,
  temporadas reordenadas, identidad, reducción del catálogo y modelos mutables.
- `:app:assembleDebug`, `:app:assembleDebugAndroidTest` y
  `:app:assembleBenchmark`: compilación correcta del candidato final.
- Instrumentación en el teléfono: **3 pruebas aprobadas**. Usa una actividad
  exclusiva de debug y el SeasonAdapter real con catálogos controlados. Comprueba
  vistas adjuntas limitadas por el viewport, salto al 100 y recreación, URL de
  clic conservada, actualización de temporadas con el 100 visible y el listener
  correcto después de reutilizar holders entre temporadas. La actividad de
  prueba no forma parte del APK benchmark instalado.
- APK benchmark final, catálogo real: episodio 100 visible al rotar y al regresar
  a vertical, regreso desde manga conservando el mismo ancla, salto inexistente
  rechazado y selección del rango 1–24. El rectángulo del rótulo «Ep. 100» fue
  `[340,226][425,259]` antes, después de rotar y al regresar de manga.
- `:app:lintDebug`: **no aprobado: 82 errores y 842 advertencias**. Continúan los
  82 errores anteriores; esta fase no resuelve el bloque de Lint. No se añadió
  una baseline o supresión global.

No se reprodujo un episodio real ni se modificó el progreso del usuario como
parte de estas comprobaciones; la correspondencia del clic con su URL se validó
en el catálogo controlado. Quedan para la regresión integral la reproducción de
extremo a extremo, todas las fuentes, TV y otros tamaños/dispositivos.

## Comparación adicional de desplazamiento precalentado

Después de que el usuario inició sesión, se completaron diez pasadas adicionales
por versión en el mismo teléfono. Cada pasada realiza cuatro gestos hacia abajo
y cinco de regreso arriba, de 450 ms, entre Y=1200 y Y=450; se reinician los
contadores antes de cada pasada y se capturan después de 500 ms. Antes del lote
se realiza el mismo recorrido de precalentamiento. Se usa la primera ventana
de episodios de Naruto, el catálogo real de 220 episodios y la misma sesión.
Se midió primero el candidato y después la referencia; ambas versiones usan ART
`verify` y la pantalla informó 60 Hz. La temperatura de batería fue 31,1 °C al
inicio de ambos lotes y 31,1/31,6 °C al final de candidato/referencia. Esto no
equivale a medir directamente la temperatura de CPU/GPU.

| Métrica del desplazamiento precalentado | Referencia | Candidato |
|---|---:|---:|
| Pasadas completas | 10 | 10 |
| P95 mediano | 10 ms | 10 ms |
| P99 mediano | 12 ms | 12,5 ms |
| Rango de P99 entre pasadas | 11–12 ms | 12–17 ms |
| Cuadros fuera de plazo | 0,98 % | 1,09 % |
| Cantidad fuera de plazo / cuadros contabilizados | 33 / 3364 | 38 / 3497 |

El P95 se mantiene; el P99 aumenta 0,5 ms y la tasa fuera de plazo aumenta
aproximadamente 0,11 puntos porcentuales. Las dos muestras cumplen las metas
del plan para este recorrido a 60 Hz (P95 ≤16,7 ms y P99 ≤33 ms). La variación es
pequeña, pero no se declara una mejora del desplazamiento precalentado ni ausencia
absoluta de regresiones. Son diez observaciones por versión, en orden secuencial
y con datos reales; no constituyen una prueba de equivalencia estadística.

El intento anterior, realizado con la aplicación cerrada y sin sesión, no produjo
contadores y se descartó. No forma parte de los diez resultados válidos.
Al terminar se reinstaló el candidato con `adb install -r`, se verificó su hash y
se dejó el detalle de Naruto abierto con la sesión y el progreso conservados.

## Evidencia y siguiente fase

Carpeta local de la sesión:

`C:\Users\HP VICTUS\.codex\visualizations\2026\10\24\01a16f5d-fa71-7532-839d-47161d778530\phase3`

- `baseline/` y `updated/`: diez pasadas completas por versión, contadores y
  resúmenes. `results.json` contiene el cálculo agregado.
- `baseline-warm/` y `updated-warm/`: diez pasadas de desplazamiento por versión,
  contadores, configuración de pantalla y temperatura de batería.
- `warm-restored-receipt.json` y `warm-restored-final.*`: verificación del APK
  reinstalado y estado de pantalla al terminar la comparación.
- `functional-result.json` y capturas `functional-*`: navegación del APK final.
- `device-fixtures.log`, `final-build.log` y `lint.log`: resultados de validación.
- `before-source.zip` y `before-hashes.json`: copia de las fuentes previas.
- Referencia SHA-256:
  `8453d0fddc843156c91647645c14dd9c5cf9eec4ed19ced70a1f1a58ec77c12a`.
- Candidato instalado (`final.apk`) SHA-256:
  `4fd358d4a1408a3ba8381cf84a39ac1d1d31d3251117d72999e89c043b345734`.
- Certificado SHA-256:
  `b79668a056d22962f92e3943051f3a59bfbc4c7d721724c13bd64dea203f4805`.

El APK instalado se volvió a extraer al retomar y su hash coincide con el
candidato final. No se hizo commit, push ni publicación. Se preservan los cambios
ajenos a esta fase que aparecen en el árbol de trabajo.

El siguiente bloque es la **fase 4: solicitudes de búsqueda, filtros reales e
identidad del carrusel**. Las fases de lifecycle de manga/reproducción,
preferencia de precarga y regresión integral siguen pendientes.
