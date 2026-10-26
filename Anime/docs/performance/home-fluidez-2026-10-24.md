# Primera entrega de fluidez de Inicio — 24 de octubre de 2026

Se implementó el bloque de Inicio del plan de correcciones. En el recorrido
controlado de arranque más primer desplazamiento, los cuadros fuera de plazo
bajaron del 10,11 % al 4,54 %. El primer cuadro de Splash prácticamente no cambió:
318 frente a 312,5 ms. Esta entrega reduce tirones; no demuestra que todos los
flujos de la aplicación estén corregidos.

## Cambios implementados

- Caché de carrusel, Recientes y secciones: lectura y preparación en una cola IO
  compartida, separada de los dos trabajadores de red. Los resultados se aplican
  en main; cada carga tiene generación y cierre ligado a su vista. Las cargas
  normales repetidas se agrupan; una recarga forzada reemplaza la solicitud previa.
- Repositorio de Recientes con el TTL de 20 minutos y compatibilidad con la caché
  anterior. Se conservan los datos utilizables mientras se revalidan. Las copias
  no comparten listas de temporadas con los modelos guardados.
- Comparaciones de contenido mediante valores capturados, en lugar de depender
  de AnimeItem mutables compartidos. Recientes y filas usan DiffUtil; el carrusel
  conserva su tarjeta si no cambian los datos y busca la misma identidad cuando
  cambia el orden. El regreso actualiza favoritos visibles mediante payloads.
- Agrupación de notificaciones de Continuar viendo y de sus refrescos desde Room.
  Visibilidad efectiva: actividad reanudada, pestaña visible y vista vigente.
  Al ocultar Inicio se detienen sus temporizadores y animaciones; al volver se
  presenta el último estado pendiente. La preparación del historial de Continuar
  viendo conserva su lógica actual; no se ha trasladado íntegramente a IO.
- RecyclerView vertical con filas primarias para los controladores existentes y
  filas secundarias reciclables. Las diez definiciones de sección son modelos
  ligeros; sus vistas y consultas se preparan al entrar en el viewport, con una
  fila de anticipación. Se conservan posiciones horizontales por sección y el FAB.
  Los controles ocultos usan hosts de altura ajustable para no reservar espacio
  vacío al principio de la lista.
- Estados finitos: contenido, carga, vacío y error. Una revalidación fallida
  mantiene las tarjetas guardadas; un error permite reintentar sólo esa sección.
  Un resultado vacío confirmado termina el shimmer.
- Variante `benchmark` optimizada, no debuggable y profileable; módulo separado
  con escenarios de arranque y navegación. Home informa `reportFullyDrawn` al
  presentar Recientes o su estado terminal, sin esperar a las diez secciones.

Se comprobaron hashes contra la copia anterior a esta implementación: los cambios
locales preexistentes de detalle y enlace anime→manga se conservaron. No se hizo
commit, push ni publicación. Las instalaciones fueron `adb install -r`, con el
mismo certificado y sin borrar datos.

## Comparación en el teléfono

Dispositivo conectado LGN-NX3, Android 16, 720 × 1610. Ambas versiones usan la
variante benchmark, la misma firma y `cmd package compile -m verify -f` antes de
su lote. Diez repeticiones por versión y escenario; proceso nuevo conservando
datos locales. El recorrido de arranque espera tres segundos, desplaza Inicio y
captura gfxinfo tras otros dos segundos. El recorrido caliente se mide aparte,
después de precalentar las primeras filas y reiniciar contadores por pasada.

Los percentiles siguientes son **medianas de los percentiles de cada pasada**,
no percentiles calculados agrupando todos los cuadros. La tasa de cuadros fuera
de plazo suma los contadores de las diez pasadas.

| Métrica | Referencia anterior | Candidato final |
|---|---:|---:|
| Arranque + primer scroll: cuadros fuera de plazo | 10,11 % | 4,54 % |
| Arranque + primer scroll: cantidad mediana de esos cuadros | 25 | 12,5 |
| Arranque + primer scroll: P95 mediano | 61 ms | 15,5 ms |
| Arranque + primer scroll: P99 mediano | 135,5 ms | 87 ms |
| Primer cuadro de Splash, mediana | 318 ms | 312,5 ms |
| Scroll caliente: P95 mediano | 9 ms | 9 ms |
| Scroll caliente: P99 mediano | 11 ms | 11 ms |
| Scroll caliente: cuadros fuera de plazo | 1,17 % | 1,35 % |
| Vistas al finalizar el lote de arranque | 853 | 330 |
| PSS al finalizar el lote de arranque | 145,4 MiB | 108,4 MiB |

El P99 del scroll caliente se mantiene, aunque su
tasa de cuadros fuera de plazo sube aproximadamente 0,19 puntos porcentuales en el lote final
(mediana de 3 a 3,5 cuadros por pasada). Esa diferencia pequeña requiere más
observaciones; no se declara ausencia absoluta de regresiones. Las fotos de
memoria no sustituyen un perfil de fugas. El catálogo/red sigue siendo real,
no un fixture cerrado; temperatura y configuración se conservaron en la evidencia.

Macrobenchmark no completó en este teléfono. El comando de limpieza de shaders
no llegó al receptor con la app detenida; el segundo intento, omitiendo esa
limpieza, dejó de avanzar y fue interrumpido. Se conservan ambos resultados como
fallidos/interrumpidos. Los números de la tabla provienen del protocolo ADB
descrito, no de una ejecución aprobada de Macrobenchmark. Los framestats detallados
que entrega el dispositivo son parciales; faltan trazas completas y una comparación
precisa de tiempo hasta contenido utilizable. No se comparan estos números con
los percentiles debug de la auditoría inicial.

## Validación

- `:app:testDebugUnitTest`: **722 pruebas, 80 suites, cero fallos y cero errores**.
  Hay 18 casos nuevos netos y se adaptaron los 23 casos del coordinador a la carga
  asíncrona. Cubren caché lenta, respuestas obsoletas, rechazo de ejecutores,
  destrucción, reintentos, contenido guardado, vacío y carga bajo demanda.
- `:app:assembleDebug`, `:app:assembleBenchmark` y
  `:macrobenchmark:assembleBenchmark`: compilación correcta.
- `:app:lintDebug`: **no aprobado**, 82 errores y 845 advertencias. Los 82 errores
  preexistentes siguen abiertos; la auditoría anterior registró 852 advertencias.
  No se añadió una supresión global ni una baseline para esconderlos.
- Teléfono: 21 cambios entre las cinco pestañas, tres ciclos de scroll profundo y
  regreso arriba. Sin cierres observados en ese recorrido. La memoria tras cada
  ciclo fue 247,5, 227,4 y 230,3 MiB PSS; tres ciclos no descartan fugas.
- Teléfono, APK final: selección horizontal de «Jujutsu Kaisen», cambio de pestaña
  y regreso con las mismas coordenadas; alejamiento hasta reciclar la fila y
  retorno conservando la misma tarjeta. El scroll vertical de regreso entre
  pestañas conservó el ancla observada. No se validó aún la recreación completa
  de la actividad ni toda la matriz de dispositivos.

## Estado del plan

| Bloque | Estado de esta entrega |
|---|---|
| 0: referencia y herramientas | Referencia ADB y módulo listos; instrumentación/trazas y contenido utilizable pendientes |
| 1A/1B: caché, presentación y visibilidad de Inicio | Implementados y probados en el alcance descrito |
| 2A/2B: estados y filas de Inicio | Implementados; falta ampliar recreación, errores visuales y matriz QA |
| 3: lista única del detalle y anclaje de episodios | Implementados; ver [validación y límites de la fase 3](detalle-episodios-2026-10-24.md) |
| 4: peticiones de búsqueda, filtros reales e identidad del carrusel | Implementados; ver [validación y límites de la fase 4](busqueda-metadatos-2026-10-24.md) |
| 5: lifecycle de manga, imágenes y reproducción nativa | Implementados en el alcance descrito; ver [validación y límites de la fase 5](manga-reproduccion-2026-10-25.md) |
| 6: preferencia efectiva de precarga del reproductor | Implementada; ver [validación y límites de la fase 6](precarga-nativa-2026-10-25.md) |
| 7: cero errores Lint y regresión integral | Cero errores Lint y regresión local validados; integración/matriz parcial. Ver [resultados y pendientes de fase 7](calidad-regresion-2026-10-25.md) |

El detalle y sus episodios se implementaron en la siguiente entrega, conservando
la paginación de 24, salto, cabecera, progreso y el enlace anime→manga.
La fase 4 de búsqueda, filtros e identidad del carrusel se implementó en la
entrega posterior. La fase 5 de manga, imágenes y lifecycle de reproducción se
implementó y validó en el alcance documentado. La fase 6 conectó la preferencia
de precarga al motor nativo y verificó su efecto. El siguiente bloque del plan
es completar los pendientes de la fase 7: F2, perfilado de scroll caliente,
instrumentación, sincronización entre dos sesiones y matriz de dispositivos.
La [continuación en Redmi](redmi-validacion-2026-10-25.md) completó 60 pasadas y
encontró un empeoramiento caliente reproducible, aunque mejoró el primer swipe.
Corregir ese empeoramiento pasa a ser la prioridad de rendimiento; estas cifras
corresponden al candidato de fase 7 anterior a los cambios de sensibilidad del
chat «Mejora la fluidez del scroll».
No se considera terminado el plan completo ni se da por auditada nuevamente toda
la aplicación por haber terminado esta entrega de Inicio.

## Evidencia local

La carpeta de esta sesión contiene el plan original, copia previa de fuentes,
APKs comparados, comandos, JSON, capturas y logs:

`C:\Users\HP VICTUS\.codex\visualizations\2026\10\24\01a16f5d-fa71-7532-839d-47161d778530\implementation`

- Referencia: `baseline-verify/` y `baseline-warm/`.
- Candidato final: `final-verify/` y `final-warm/`.
- Resumen: `results.json`; navegación: `home-qa/result.json`;
  anclaje: `anchor-qa/result.json`.
- APK final instalado: `home-final-benchmark.apk`, SHA-256
  `8453d0fddc843156c91647645c14dd9c5cf9eec4ed19ced70a1f1a58ec77c12a`.
- Certificado SHA-256:
  `b79668a056d22962f92e3943051f3a59bfbc4c7d721724c13bd64dea203f4805`.

Los pasos del módulo están en `macrobenchmark/README.md`. Referencia técnica:
[configuración oficial de Macrobenchmark](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview).
