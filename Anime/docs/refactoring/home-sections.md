# Extraccion de las secciones del Inicio

Actualizacion posterior: la correccion de red, las alternativas de proveedores y
los estados de reintento estan documentados en ../fixes/home-discovery-network.md.
El resto de este documento describe la extraccion original.

## Alcance y resultado

Se separaron populares, recomendaciones, temporadas y generos del HomeFragment.

- HomeSectionsRepository: definiciones, proveedores, normalizacion y cache.
- HomeSectionRenderer: encabezados, listas, colores, Ver mas y shimmer.
- HomeSectionsCoordinator: construccion escalonada, cargas y ciclo de vida.
- HomeFragment: crea el modulo, delega carga y limpieza y realiza la navegacion Android.

HomeFragment paso de 1779 a 1144 lineas: 635 menos en el archivo principal.
El codigo necesario se distribuyo por responsabilidad; no se elimino funcionalidad.
Los archivos estan en app/src/main/java/com/example/anime/home/.

## Contratos conservados

Orden activo: populares, recomendaciones, temporada, Lo que muchos buscan,
Romance, Accion, Aventura, Comedia, Fantasia y Drama (estos seis de AnimeAV1).
La configuracion inactiva de AnimeV1 se conserva sin activarse.

Se mantienen titulos, colores, dimensiones, adapter, pool compartido y extras de
navegacion. Las temporadas conservan sus consultas actuales, incluyendo spring 2024
para Lo que muchos buscan: esta extraccion no actualiza el catalogo configurado.

Se conserva la carga de una seccion por turno de UI y el executor existente.
La normalizacion, limite de 16 items de modulos dinamicos y alternativas de
proveedores se mantienen. Los generos mantienen su tratamiento original,
sin recibir filtros nuevos de los modulos dinamicos.

La cache sigue usando LocalJsonCacheManager.homeGenreKey y las claves anteriores.
Duracion: recomendaciones 45 minutos, populares y temporadas 2 horas,
generos 6 horas. La cache vencida se muestra mientras se actualiza; si falla
la red, el contenido cacheado permanece visible.
Solo se invalidan claves de cache de secciones que el modulo registro.

## Protecciones de integracion

Cada carga tiene una generacion. Recargar o destruir la vista invalida trabajos
pendientes y resultados antiguos, incluidos los que ya estaban consultando un
proveedor. No se cancelan directamente las conexiones de red ya iniciadas.

El trabajo de datos no captura bindings ni vistas individuales. La aplicacion
del resultado se realiza por el dispatcher del hilo principal.
Al destruir la vista se detienen animaciones, se desconectan adapters y se
liberan referencias visuales y listeners.

Ajuste puntual cubierto por prueba: una cache fresca vacia termina el estado
de carga y oculta su seccion, en vez de dejar un shimmer indefinido.

## Verificacion realizada

- Compilacion Java directa con JDK 17, destino Java 11, SDK y dependencias locales.
- 48 pruebas nuevas de repositorio y coordinacion.
- 34 pruebas del carrusel y 28 pruebas existentes del reproductor aprobadas.
- Pruebas con solicitudes bloqueadas en otro hilo: recargar o destruir la vista
  antes de recibir los datos descarta el resultado.
- Comparacion con la version anterior: carrusel intacto; bloques de recientes,
  historial, Continuar viendo, sincronizacion y cierre de executors sin cambios.
- No se genero APK ni se ejecuto un build completo de Gradle.
- No se probaron proveedores en vivo ni renderizado en dispositivo.

## Comprobacion manual pendiente

1. Abrir Inicio: comprobar orden, colores y carga de todas las secciones.
2. Deslizar horizontalmente y abrir un anime de cada tipo de seccion.
3. Probar Ver mas en populares, recomendaciones y generos.
4. Abrir un detalle y regresar varias veces: sin secciones duplicadas.
5. Salir mientras carga y volver; enviar la app a segundo plano y reanudar.
6. Con contenido guardado, probar sin conexion: conservar datos y terminar carga.
7. Si no hay datos disponibles, comprobar que no queden shimmers indefinidos.
8. Como regresion: carrusel, recientes y Continuar viendo funcionan igual.

Esperar validacion del usuario antes de continuar con otro bloque.
