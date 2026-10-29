# Actualización de Episodios recientes — 2026-10-29

## Causa

Inicio se conserva al cambiar de pestaña mediante `FragmentTransaction.hide/show`.
La comprobación de caducidad de recientes estaba en `onResume`, que no se vuelve
a ejecutar al mostrar un fragmento que sigue resumido. Tampoco había una
comprobación periódica mientras Inicio permanecía visible.

Además, `HomeListUpdates` aplica cambios incrementales con DiffUtil. RecyclerView
conservaba el elemento visible al insertar episodios al principio: los nuevos
episodios podían estar cargados y quedar fuera de la parte visible del bloque.

## Cambio

- Se comprueba la vigencia al mostrar Inicio y cada minuto mientras está visible.
- La consulta al proveedor se realiza cuando la caché vence a los 20 minutos o
  pertenece al día local anterior. Una fecha futura también exige actualización.
- Al cambiar el primer episodio, la fila vuelve a la posición cero con su margen
  normal. Los cambios de imagen o de elementos posteriores conservan la posición.
- Los resultados recibidos con Inicio oculto se presentan al volver a mostrarlo.
- Se mantienen el contenido anterior ante errores o respuestas vacías y la
  agrupación de solicitudes concurrentes que ya ofrece HomeDataLoader.
- Las comprobaciones se cancelan al pausar, ocultar o destruir la vista.

## Validación

- `:app:testDebugUnitTest --tests 'com.example.anime.home.*'`: 173 pruebas, sin fallos.
- `:app:assembleDebug` y `:app:assembleDebugAndroidTest`: correctos.
- `HomeRecentsDeviceTest`: 2 pruebas correctas en el dispositivo conectado,
  Android 12/API 31. Se verifican el desplazamiento real de RecyclerView, la
  conservación de posición, los resultados diferidos y la cancelación del timer.
- Las pruebas de dispositivo usan vistas y datos aislados; no simulan una
  publicación real del proveedor ni escriben registros de reproducción.
- Debug actualizado instalado conservando los datos; no se generó una release.

La disponibilidad de contenido nuevo sigue dependiendo del proveedor y de la red.
