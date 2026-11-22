# Descargas agrupadas por anime

Fecha: 2026-11-20. Cambio local de interfaz, sin cambios de cuota, retención, fuentes ni formatos de vídeo.

## Presentación

- Una tarjeta plegable por anime, ordenada por título, con portada, episodios disponibles y tamaño total. El progreso y los errores se muestran cuando corresponde.
- Al abrir una tarjeta aparecen sus temporadas/bloques e idiomas, con episodios ordenados por número. El título del anime no se repite en cada episodio.
- Se eliminó el texto de espacios, límites y conservación de esta pantalla. La preferencia de redes medidas está en el menú superior; la retención sigue en Ajustes.
- Las acciones principales de cada episodio usan iconos: reproducir, pausar, reanudar o reintentar. Su menú contiene Detalles (estado, tamaño y vencimiento) y Eliminar.
- El menú de cada anime permite eliminar sus descargas. Si contiene varios paquetes, también permite elegir uno para eliminarlo sin borrar los otros.
- Se muestra una sola barra superior; se oculta la ActionBar del tema para no duplicarla con la toolbar de Descargas.

## Actualización y accesibilidad

La agrupación usa la identidad canónica del anime y mantiene cada cuenta separada. Los idiomas conservan sus propias filas y acciones. Las tarjetas abiertas se restauran al recrear la pantalla. Las actualizaciones de progreso conservan las vistas de los episodios cuando no cambia su estructura, evitando reemplazar los botones mientras el usuario los utiliza.

Los iconos tienen descripciones de acción y áreas táctiles de 48 dp. La portada es decorativa y los títulos de anime y de paquete son encabezados accesibles. El estado vacío se reduce a un título y una indicación breve.

## Comprobaciones

`DownloadGroupsDeviceTest` utiliza metadatos y estados sintéticos, sin cuentas reales ni altas en el gestor. Comprueba agrupación de entradas intercaladas, orden numérico, separación de idioma y bloque, expansión independiente, acciones dirigidas al episodio correcto, conservación de vistas y restauración de expansión. También comprueba el estado vacío de `DownloadsActivity`, una sola barra y la opción de red en el menú.

La primera ejecución detectó la barra duplicada; se corrigió antes de la validación final. Las capturas de la prueba usan portadas de reserva y datos sintéticos; no acreditan descargas reales ni una prueba en teléfono físico.

Resultado final en emulador Android 15: **11 pruebas aprobadas** al ejecutar `DownloadGroupsDeviceTest` (3) y `EpisodeDownloadMenuDeviceTest` (8) mediante AndroidJUnitRunner después de recompilar e instalar ambos APK. La ejecución terminó con `OK (11 tests)`. La compilación de debug y del APK de pruebas fue correcta. No se modificaron los archivos concurrentes de Perfil, autenticación o navegación para completar el rediseño.

`lintDebug` final: correcto. Se cerró el emulador temporal después de recuperar e inspeccionar las capturas.

Se inspeccionaron las capturas de tarjetas cerradas y de un anime abierto, guardadas en `app/build/outputs/qa/downloads-2026-11-20/`. Los episodios aparecen como 1, 2 y 3 dentro de Naruto, mientras One Piece permanece en su propia tarjeta. No se publicó ni se hizo commit/push.
