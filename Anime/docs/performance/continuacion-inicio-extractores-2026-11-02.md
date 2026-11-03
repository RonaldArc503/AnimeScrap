# Inicio y cancelación de extractores — 2 de noviembre de 2026

Continuación de `correcciones-inicio-reproduccion-2026-11-01.md`, sobre `develop`, base `dac44a1`. Los cambios de esta continuación están en el árbol de trabajo; no se hizo commit ni push.

## Cambios

**Reciclaje de Inicio.** Las listas horizontales de las secciones ahora devuelven sus tarjetas al pool compartido cuando salen de la ventana. Se conserva el estado horizontal antes de desprender la fila, se evita sobrescribirlo después de vaciar sus hijos y se restaura también cuando vuelve una fila guardada en la caché de vistas. No se modifican dimensiones, colores, sombras ni física del gesto.

**Cancelación de red por tarea.** `CancelableNetworkTask` conserva las llamadas OkHttp de su propio worker y las cancela al abandonar la tarea. Cubre la extracción directa, carga de episodio, precarga del siguiente episodio y consultas de recuperación/servidores adicionales. Cambiar servidor cancela la extracción anterior; cargar otro episodio o cerrar cancela su carga y precarga. Cerrar también cancela las consultas adicionales. No usa `dispatcher.cancelAll()`.

Los GET de extracción genérica, MP4Upload y FileMoon usan un transporte OkHttp cancelable dentro de estas tareas; Jsoup continúa analizando el HTML. Se conservan cabeceras, referer, cookies en redirecciones, descompresión gzip, charset declarado/metadatos HTML, URL base final, límite del cuerpo y opciones de contenido/errores. Fuera de estas tareas mantienen su transporte Jsoup previo.

Se migran igualmente los GET iniciales de episodio de JKAnime, AnimeAV1 y AnimeV1. Estos mantienen su política original de un solo intento: la migración no añade espera por host ni reintentos. Los extractores que ya utilizaban `HumanRequestExecutor` conservan sus pausas y reintentos; una cancelación no registra una penalización ni inicia otro intento.

**Cargas compartidas.** Si se cancela el propietario de una consulta compartida, la carga vigente que esperaba su resultado adquiere un nuevo intento. Se normaliza la cancelación también cuando ocurre durante la fuente de respaldo, sin deshabilitar esa fuente por una cancelación local.

## Validación

- Suite JVM completa: **918 casos, 912 aprobados, 6 omitidos, cero fallos/errores**.
- Pruebas con sockets locales bloqueados: cancelación durante cabeceras y durante lectura del cuerpo; cierre del socket y liberación del único worker antes del timeout de 30 s; una consulta independiente continúa; una tarea cancelada en cola no inicia red.
- Compatibilidad del transporte: cookies iniciales y de redirección, referer/UA, gzip, charset ISO-8859-1 desde HTML, URL relativa sobre la URL final, límite del cuerpo, rechazo/aceptación explícita del tipo de contenido y conservación de un solo intento para los GET originales.
- Prueba concurrente de la consulta compartida: un consumidor espera la carga anterior, se cancela al propietario durante el respaldo y el consumidor obtiene una carga nueva sin penalizar ese respaldo.
- **6 pruebas instrumentadas aprobadas en Redmi Note 9 Pro, Android 12/API 31**. Incluyen navegación/recreación, superficies perezosas, reloj y eventos nativos, estado horizontal tras reciclado completo y tras caché de vistas, y cancelación del extractor MP4Upload real contra un servidor HTTP local. Este último comprueba el cierre de la conexión anterior y que el mismo worker resuelve después el MP4 nuevo conservando el referer. No reproduce el MP4 ficticio ni modifica progreso de episodios.
- Compilación debug, androidTest, benchmark y release; `lintDebug` sin errores, con 876 advertencias existentes. Logs y hashes quedan en las evidencias de entrega.

## Comparación en el teléfono

Se usaron dos APK `benchmark` minificados, no depurables y firmados con la misma clave debug. Cada variante recorrió **10 veces 8 swipes** con `scroll_compare.py`, sin borrar datos ni caché. La referencia conservada corresponde al código de Inicio previo; su ajuste pendiente de eventos nativos no afecta este recorrido. La variante de medición precede a los últimos ajustes del selector compartido y de conservación de política GET, que tampoco modifican Inicio.

| Medida | Referencia | Con reciclaje |
| --- | ---: | ---: |
| Mediana de frames tardíos, gfxinfo | 13,125 % | 10,305 % |
| Rango entre recorridos | 2,86–32,12 % | 2,45–33,67 % |
| Mediana P95 | 32 ms | 32 ms |
| Mediana P99 | 41 ms | 38 ms |
| PSS al terminar los diez recorridos | 273 346 KiB | 247 519 KiB |
| Memoria Graphics al terminar | 92 092 KiB | 66 928 KiB |

La reducción observada de PSS fue **25 827 KiB, aproximadamente 25,2 MiB**. Son instantáneas al final del recorrido, no un máximo ni una garantía permanente.

Se tomó además una traza Perfetto por variante, reiniciando el proceso y esperando 5 s antes del mismo recorrido. Las creaciones de vistas dentro de `RV Scroll` bajaron de **23 a 11**, y su tiempo acumulado de **129,65 a 80,79 ms**. En toda la captura hubo 37 frente a 28 creaciones. Esto respalda que el pool evita parte de las inflaciones durante el gesto.

Las trazas **no prueban una mejora global estable**: el tiempo total de `RV Scroll` fue 406,65 frente a 468,62 ms y el máximo 41,38 frente a 51,36 ms. Los frames con `App Deadline Missed` fueron 27/526 frente a 53/535; predominó `Buffer Stuffing`. También hubo 40/76 eventos descartados por timestamps negativos del capturador. Estos resultados, el P95 sin cambio y el amplio solapamiento de los diez recorridos impiden declarar resuelta toda la fluidez del scroll.

## Límites y estado final

La cancelación inmediata queda comprobada para las rutas GET migradas y las llamadas OkHttp ejecutadas dentro de la tarea. **Las consultas auxiliares que aún ejecutan Jsoup directamente, incluidos algunos AJAX y búsquedas de correspondencias entre fuentes, conservan su timeout.** Tampoco se promete interrumpir una resolución DNS que esté bloqueada dentro del sistema. El cambio no pretende ser una migración de toda la red de la aplicación.

Las pruebas nuevas de compatibilidad utilizan respuestas locales controladas; no sustituyen una matriz de reproducción fresca de todos los proveedores, otras redes y otros dispositivos. No se alteró la prioridad de servidores, la exclusión nativa de Zilla, la calidad ni el decoder AV1.

Se deja instalado el debug corregido y visible Inicio, conservando sesión, caché e historial. En esta continuación no se hicieron seeks ni reproducciones de episodios para medir cancelación. La mejora de reutilización queda aplicada y probada; el scroll todavía requiere seguimiento antes de considerarlo cerrado.

Evidencias: `C:\Users\HP VICTUS\.codex\visualizations\2026\11\02\01a1999f-8353-7321-8120-3b107c4f0cf2\adb-audit`, archivos con prefijo `continuation-`. El inventario final está en `continuation-validation.json`.
