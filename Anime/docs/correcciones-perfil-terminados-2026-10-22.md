# Correcciones de Perfil: Terminados y tarjetas

Fecha: 22 de octubre de 2026.

## Resultado

Se corrigieron la identidad de temporada en las consultas de metadatos, la elegibilidad para Terminados, la revocación persistida y su resolución de conflictos, y el ancho de las tarjetas. La APK debug se compiló e instaló mediante actualización, conservando los datos del Redmi Note 9 Pro conectado.

La reparación normal de datos existentes confirmó este resultado en Room y en Perfil:

| Anime | Antes | Después | Evidencia actual |
| --- | --- | --- | --- |
| Ao no Hako Season 2 | completed=true | completed=false; fuera de Terminados | AnimeAV1: En emisión, 3 episodios publicados |
| Ao no Hako | completed=true | completed=true; permanece en Terminados | AnimeAV1: Finalizado, catálogo de 25 episodios vistos |

El contador de Terminados pasó de 3 a 2. No se editaron manualmente la base del teléfono ni documentos remotos para obtener ese resultado: lo produjo el código instalado durante la sincronización y la revalidación.

## Comportamiento implementado

- `AnimeSeasonIdentity` conserva temporada, parte y año; permite equivalencias como Season 2, 2nd Season y Temporada 2.
- `AniListApiClient` consulta el título completo, separa las claves de caché por temporada y comprueba el título/alias del resultado. Solicita ID y total de episodios. Una búsqueda abreviada ya no puede aportar el estado de otra temporada.
- `CompletionMetadataResolver` usa AnimeAV1 como fuente principal del estado. Para otra fuente busca una coincidencia exacta en AnimeAV1. AniList se utiliza solo si no se obtiene un estado válido de la temporada correcta.
- `AnimeAV1Scraper` identifica el objeto media del anime solicitado y obtiene de él el estado y el conteo declarado; ignora objetos ajenos y relacionados. Conserva el estado bruto del proveedor separado del estado enriquecido.
- `CompletionEvidence` exige estado Finalizado, catálogo completo con cantidad conocida y todos sus episodios marcados como vistos. Un estado desconocido, un catálogo vacío/parcial o un resultado de otra temporada no autorizan un alta. En emisión impide el completado incluso con todos los episodios publicados vistos.
- `CompletedManager` comprueba candidatos legacy fuera del hilo principal y fuera del enlace de tarjetas. Reutiliza evidencia local: hasta 24 horas para Finalizado y 5 minutos para otros estados. Un error de red no borra evidencia previamente válida. Los candidatos legacy sin evidencia no se muestran como certificados mientras se revisan.
- Cambiar vistos, cargar el detalle, entrar en Perfil o terminar una restauración de sincronización permite reevaluar la clasificación. Desmarcar un episodio revoca el completado en preferencias y Room y encola su sincronización.
- Las observaciones pendientes comprueban cuenta y generación de reproducción antes de escribir. La proyección de preferencias se reconstruye en la cola serial de persistencia, evitando que una lectura anterior a una revocación la restaure después.
- Room incorpora `completionUpdatedAt` y `completionEvidenceJson` mediante migración 12 a 13. Esos campos también viajan en el modelo remoto. La decisión de completado tiene su propio reloj, separado del progreso; un completed=true antiguo pierde frente a una revocación posterior. Se conserva el progreso al combinar ambas decisiones.
- La escritura transaccional de Firestore protege igualmente una decisión más reciente existente en el servidor. Continuar viendo solo excluye completados con evidencia válida.
- Terminados reutiliza `FavoritesAdapter` y `item_favorite.xml` con un modo explícito. Ambos usan ancho adaptable, portada de 160 dp y dos líneas reservadas para el título. El corazón de Terminados cambia el favorito; no elimina el elemento de Terminados ni confunde ambas listas. El layout genérico de otras pantallas no se cambió.

## Verificación ejecutada

- Gradle: `:app:testDebugUnitTest :app:assembleDebug --offline --no-daemon --console=plain`, con Android Studio JBR y las opciones locales necesarias de IPv4/temp.
- Resultado final: **570 pruebas JVM, 0 fallos y 0 errores**; compilación y empaquetado debug correctos.
- Hay 26 nuevas pruebas específicas de elegibilidad, identidad, respaldo de metadatos y parser, además de 5 casos nuevos en `ConflictResolverTest`.
- Casos cubiertos: emisión con tres episodios vistos; finalizado con todos o con uno pendiente; cantidad de episodios insuficiente; catálogo parcial, vacío o duplicado; separación de temporadas/partes; rechazo de la respuesta de la primera temporada; respaldo exacto de AniList; prioridad del proveedor; estado de otro objeto media; revocación frente a un completed antiguo y conservación del progreso al fusionar.
- APK final instalada con `adb install -r -t`; sin desinstalar ni limpiar datos.
- Migración ejecutada en el teléfono: esquema 12 a 13, validado al arrancar sin errores Room.

| Tabla | Registros antes | Registros después |
| --- | ---: | ---: |
| watch_history | 20 | 20 |
| watched_episodes | 144 | 144 |
| favorite_anime | 18 | 18 |
| episode_history | 150 | 150 |

- Perfil abrió correctamente. Se recorrieron Historial, Favoritos y Terminados. Favoritos conserva su contador 18 y Terminados muestra 2.
- En el ancho real del dispositivo se comprobaron las coordenadas y la captura de las tarjetas: columna izquierda x=61..523 y derecha x=557..1019; sin invasión horizontal. Las filas de Favoritos también quedaron separadas. Terminados muestra sus dos portadas y títulos con el mismo diseño.
- Se abrió Ao no Hako desde una tarjeta de Terminados: el detalle mostró Finalizado y 25 episodios. Volver a Perfil no produjo un cierre.
- Tras reentrar y completar ciclos de sincronización, Ao no Hako Season 2 siguió revocado y la cola de sincronización quedó vacía. No se encontraron errores AndroidRuntime en la captura acotada del recorrido.

## Límites restantes

La comprobación inicial de mantenimiento terminó y permitió el recorrido normal; no se cambió esa funcionalidad. Android rechazó instalar la APK auxiliar de instrumentación con INSTALL_FAILED_USER_RESTRICTED, por lo que `ProfileCardsLayoutTest` quedó preparado pero no ejecutado. La inspección visual y de coordenadas sí se hizo con la app real en el Redmi; los anchos sintéticos 320/360/393 dp de ese test quedan pendientes.

No se verificó una segunda instalación/dispositivo ni se inspeccionó directamente el documento remoto de Firestore. El conflicto con datos antiguos tiene cobertura JVM y se comprobó el flujo normal de sincronización en el mismo teléfono.

Se conservaron los cambios ajenos existentes en configuración, donaciones, actualizaciones y mantenimiento. No se hizo commit ni push.
