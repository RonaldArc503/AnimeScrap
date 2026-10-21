# Respaldo de catálogo del Inicio: Kitsu y Jikan

Fecha: 21 de octubre de 2026. Alcance: populares, temporadas y respaldo de temporada del carrusel.

## Resultado de la investigación

El enlace `https://api-docs.kitsu.cloud/` pertenece a Kitsu de CGWire, una herramienta de producción audiovisual. No corresponde al catálogo de anime. Para este último se revisaron la [documentación oficial JSON:API](https://hummingbird-me.github.io/api-docs/), sus [esquemas de filtros](https://github.com/hummingbird-me/api-docs/tree/openapi3/api/schemas/filters) y el [servidor oficial](https://github.com/hummingbird-me/kitsu-server).

La API pública de Jikan se retiró el 1 de octubre de 2026. Su mantenedor lo confirmó en el [anuncio oficial del 10 de octubre](https://github.com/jikan-me/jikan-rest/issues/613). Por tanto, los timeouts observados no justifican seguir tratándolo como un respaldo público disponible. Su documentación v4 sigue siendo útil para una instancia propia, pero no demuestra disponibilidad del servicio público.

## Contrato usado para Kitsu

- Base comprobada: `https://kitsu.app/api/edge/anime`. El dominio documentado `kitsu.io` también respondió durante la investigación.
- Consulta pública `GET`, sin credenciales. Encabezados JSON:API: `Accept` y `Content-Type` con `application/vnd.api+json`.
- Populares: `sort=popularityRank`; los rangos menores representan mayor popularidad.
- Temporadas: `filter[seasonYear]` y `filter[season]`, con `winter`, `spring`, `summer` o `fall`. Se conservan año y nombre de temporada solicitados.
- Paginación: `page[limit]` y `page[offset]`; límite habitual documentado de 20. La ventana de 25 elementos de la app se obtiene con 20 + 5, y la segunda empieza en offset 25.
- Respuesta: títulos y arte en `data[].attributes`, continuación en `links.next`. Se prefiere el título romanizado para buscar en los proveedores de reproducción.
- El respaldo excluye entradas marcadas como NSFW o R18 y evita autenticar las consultas públicas.

Los catálogos y posiciones no son idénticos entre proveedores. La documentación/modelo de Kitsu también describe su propia agrupación de temporadas, que puede diferir de otros catálogos en los meses límite. El aviso de fuente alternativa identifica esa procedencia; no se promete un ranking idéntico al de AniList.

La documentación revisada no proporciona una cuota numérica de Kitsu que pueda afirmarse como vigente. Se evita inventarla: se conserva la caché y se respeta `Retry-After` cuando el servicio lo devuelve.

## Uso correcto de Jikan si se configura una instancia propia en el futuro

La [especificación oficial v4](https://github.com/jikan-me/jikan-rest/blob/master/storage/api-docs/api-docs.json) define consultas de lectura y paginación por `page`/`limit`:

| Necesidad | Ruta v4 |
|---|---|
| Popularidad | `/top/anime?filter=bypopularity&sfw=true&page=1&limit=25` |
| Temporada actual | `/seasons/now?sfw=true&page=1&limit=16` |
| Temporada concreta | `/seasons/2024/spring?sfw=true&page=1&limit=16` |

`/top/anime` sin `filter=bypopularity` no debe asumirse equivalente al ranking por popularidad. La continuación debe leerse de `pagination.has_next_page`, no deducirse solo de la cantidad recibida. Para una futura instancia hay que atender errores JSON, 429, cabeceras de espera y caché. Las cuotas históricas de la instancia pública no garantizan las de otra instalación.

No se ha desplegado una instancia ni se ha conectado la app a un espejo de terceros.

## Implementación realizada

1. `KitsuDiscoveryClient` consulta populares y temporadas, conserva offsets y obtiene arte para el carrusel.
2. `HomeDiscoveryRepository` utiliza AniList y después Kitsu. Mantiene la fuente al paginar, persiste su identidad y muestra `Fuente alternativa: Kitsu.`.
3. Los registros antiguos de Jikan pueden mostrarse como caché obsoleta, pero no evitan actualizar. Solicitar paginación nueva de Jikan devuelve un error inmediato sin intentar conectar.
4. El respaldo de temporada del carrusel utiliza Kitsu en lugar del host retirado.
5. `CatalogHttp` comparte pausas por host entre descubrimiento, carrusel y arte. Conserva un mensaje JSON de error acotado, atiende `Retry-After`, limita el tiempo de cada consulta y cierra las respuestas fallidas. AniList y Kitsu tienen pausas independientes.
6. Se conservan los proveedores existentes de reproducción: el catálogo aporta títulos y metadatos, y el resolutor existente busca las páginas reproducibles.

## Validación y límites

- Compilación directa con Java 17 y compatibilidad Java 11 de las fuentes modificadas, usando las dependencias y clases de apoyo existentes del proyecto.
- 124 pruebas JUnit aprobadas de orquestación, caché, paginación, temporadas, carrusel, errores de API y pausas por host, ejecutadas directamente fuera de Gradle.
- Prueba HTTP con los clientes de producción: AniList devolvió 403 con el motivo de suspensión; Kitsu devolvió 25 + 25 populares sin títulos repetidos entre páginas, 16 títulos de temporada actual con arte y 16 de primavera de 2024. La siguiente consulta a AniList se omitió durante la pausa.
- Gradle se detuvo antes de ejecutar pruebas por `Unable to establish loopback connection`; no se afirma una compilación Android completa ni validación visual en el teléfono.
- No se generó ni instaló un APK. Las pruebas de red verifican el catálogo; no prueban que todos los títulos se resuelvan a reproducción en el dispositivo.
