# Correccion de red en descubrimiento del Inicio y Ver mas

## Causa comprobada

El registro del usuario muestra SocketTimeoutException al conectar con api.jikan.moe.
La consulta de temporadas estaba fuera de la captura que contenia la alternativa.
Ver mas de populares usaba una ruta distinta, sin la cache ni alternativa del Inicio.
El executor general podia repetir la conexion tres veces, prolongando la espera.

## Cambios

- HomeDiscoveryRepository comparte ranking, cache y metadatos entre Inicio y Ver mas.
- Jikan sigue siendo la primera opcion. Si falla o no produce titulos disponibles,
  se consulta AniList por popularidad o por la misma temporada, no por un genero.
- Se mantiene primavera de 2024 para Lo que muchos buscan.
- La fuente se conserva internamente para cache y paginacion. Por peticion del
  usuario, no se muestran etiquetas de fuente ni textos de carga/actualizacion.
  Se conservan shimmer, indicadores visuales y errores con reintento.
- Las paginas posteriores mantienen la fuente de la primera pagina. Un fallo no
  cambia de ranking a mitad de la lista.
- La cache antigua del Inicio sirve como vista previa, no como una
  pagina completa ni como un ranking de fuente confirmada.
- Las secciones conservan contenido guardado al actualizar, incluso si la respuesta
  nueva falla o queda vacia.
- Las secciones sin datos muestran error y reintento en vez de desaparecer.
- Ver mas pinta la cache disponible antes de consultar la red; la lista permanece
  visible si falla la consulta o la siguiente pagina.
- Los reintentos repetidos no duplican cargas de una misma seccion.
- Los callbacks de Ver mas comprueban que la Activity siga activa.

## Politica Jikan acotada

Solo se modifican las consultas de titulos de populares y temporadas.
Tienen un presupuesto de 8 segundos para turno, espaciado y peticion HTTP, un
intento por consulta, y pausa de 30 segundos tras un fallo. La pausa no duerme al
usuario: las consultas siguientes fallan rapido y pueden usar la alternativa.
Retry-After prolonga la pausa cuando corresponde.
El limite no representa el tiempo de toda la pantalla: AniList y la resolucion de
titulos a animes reproducibles son operaciones adicionales.

HumanRequestExecutor no se modifico. Tampoco la consulta JikanSeasonPopular usada
por el carrusel ni los clientes de reproduccion.

## Implementacion de la alternativa

Se contrastaron los argumentos de Page/media, popularidad, season, seasonYear,
isAdult y hasNextPage con la [referencia oficial de AniList](https://docs.anilist.co/reference/object/page).
Las consultas nuevas se implementaron en AniListDiscoveryClient, aisladas del
cliente de arte y metadatos existente.

Las entradas nuevas de cache usan JSON con claves explicitas para items,
proveedor y paginacion. No requieren nuevas clases de modelo reflejadas por Gson
ni modificaciones de reglas ProGuard.

## Verificacion realizada

- Compilacion Java directa de los componentes integrados, sin generar APK.
- 126 pruebas de descubrimiento, clientes, secciones y carrusel aprobadas.
- 28 pruebas existentes del reproductor aprobadas.
- Entre ellas: timeout primario que activa alternativa, mismo ano y temporada,
  ambas fuentes fallando, cache conservada, paginas de fuente fija, fin de
  paginacion, reintento, limite de tiempo/turno y Retry-After.
- Se actualizaron las expectativas anteriores de recarga: ahora los datos
  guardados se muestran durante una actualizacion forzada.
- Comparacion de fuentes: HomeFragment y carrusel sin modificaciones; la consulta
  Jikan del carrusel conserva su cuerpo original.
- No se ejecuto un build completo Gradle, ni se verificaron proveedores en vivo
  o la interfaz Android en un dispositivo.

## Revision manual requerida

1. Abrir Inicio y esperar populares, Animes de Temporada y Lo que muchos buscan.
2. Si Jikan falla, comprobar contenido alternativo sin etiquetas de fuente ni
   mensajes textuales de carga, tanto en Inicio como en Ver mas.
3. Abrir Ver mas de populares: lista guardada visible o estado de carga con salida
   a datos/error; no pantalla vacia sin posibilidad de reintentar.
4. Desplazarse a siguientes paginas sin duplicados ni cambios de fuente.
5. Con datos guardados, desactivar conexion y comprobar que la lista no se pierda.
6. Recuperar conexion y tocar reintentar; no debe duplicar secciones ni peticiones.
7. Salir durante una carga y volver: sin cierres ni callbacks sobre vistas cerradas.
8. Regresion: carrusel, recomendaciones, generos y reproduccion como antes.

El arreglo protege a la app ante la indisponibilidad externa; no demuestra que la
conexion original a Jikan haya quedado reparada en el dispositivo del usuario.
