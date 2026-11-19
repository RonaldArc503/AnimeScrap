# Seguimiento, notificaciones y datos preparados para Inicio

Fecha: 18 de noviembre de 2026, El Salvador.

Alcance: análisis del código Android y del backend local `backend/episode-push`, con ejecución de pruebas existentes. No se modificó el funcionamiento de la app ni se desplegaron cambios. No se comprobó qué APK está instalado ni qué revisión del backend está en producción.

**Conclusión**

El código permite mostrar una notificación sin haber aplicado todavía su contenido a los datos de Inicio. Además, Recientes y Continuar viendo tienen fuentes y políticas de actualización distintas. Son causas comprobables en el código que pueden explicar el síntoma; no equivalen a una reproducción del caso concreto en el teléfono.

El objetivo adecuado es que los episodios del aviso estén guardados localmente antes de publicarlo. Abrir Inicio debe consultar ese almacenamiento y dibujar las tarjetas. La comprobación de novedades que no llegaron por push puede continuar en segundo plano sin bloquear la pantalla.

**Hallazgos principales**

| Prioridad | Hallazgo | Evidencia local | Efecto |
| --- | --- | --- | --- |
| Alta | FCM guarda observaciones pendientes y publica el aviso sin proyectarlas en Room. | `EpisodeMessagingService.java:18-26`; `EpisodePushInbox.java:38-61`. | El aviso visible confirma que se recibió y guardó un evento, no que las tarjetas ya estén preparadas. |
| Alta | El único consumidor de `applyPending()` está en el cargador de Continuar viendo de Inicio. | `HomeFragment.java:191-196`; búsqueda de todas las llamadas en `app/src/main/java`. | La aplicación efectiva se aplaza hasta cargar esa sección. No se programa un trabajo duradero de aplicación al recibir FCM. |
| Alta | Tocar la notificación solicita actualizar solamente Continuar viendo. | `MainActivity.java:127-136`; `HomeFragment.java:707-710`. | Recientes no recibe invalidación ni los episodios del push. Puede seguir mostrando su lista anterior aunque la notificación sea nueva. |
| Alta | Recientes considera vigente su caché durante 20 minutos y solo comprueba su vencimiento mientras Inicio está visible. | `HomeRecentsPolicy.java:10-18`; `HomeFragment.java:160-168,829-830`. | Una novedad externa no vence la caché. La comprobación cada minuto no implica descargar cada minuto. |
| Media | Si no se puede aplicar el evento directamente, se lanza una consulta de detalle que no se espera antes de preparar las tarjetas. | `EpisodePushInbox.java:99-104,109-159`. | La primera preparación puede devolver datos viejos; el resultado de red llega después. El límite de 60 segundos es una supresión de consultas repetidas, no un reintento programado. |
| Media | Las fuentes no coinciden. Recientes consulta JKAnime; el backend detecta también AnimeAV1. | `HomeRecentsRepository.java:56`; `backend/episode-push/policy.ts:6-15`. | Un estreno disponible en AnimeAV1 puede generar aviso sin existir todavía en el listado de JKAnime. Forzar una descarga de JKAnime no resuelve esa diferencia. |

**Por qué puede ocurrir solo algunas veces**

El rastreador local sigue otro orden: reconcilia el episodio, guarda el candidato y después publica las notificaciones (`ContinueWatchingTracker.saveCandidate()` y `notifyNewEpisodes()`). La ruta FCM solo guarda el pendiente antes de avisar. Ambos caminos terminan usando la misma tarjeta de notificación, pero no ofrecen el mismo estado local cuando se muestra.

La base existente sí ayuda: con cuenta correcta, fila de seguimiento, URL verificada y secuencia aplicable, `applyPublishedEpisodes()` puede actualizar Continuar viendo de manera local antes de preparar su lista. Por eso no se debe atribuir todo retraso a que falte una llamada de actualización visual.

Cuando faltan URL, fila, metadatos o episodios intermedios, la aplicación inmediata puede fallar y quedar pendiente. Un backend antiguo que todavía envíe eventos sin URL es una posibilidad que requiere comprobar la revisión desplegada. El código actual admite esos eventos y trata de resolverlos consultando el detalle. También aplaza trabajo durante reproducción: esa protección debe conservarse, aunque conviene separar una escritura local breve de una exploración pesada de fuentes.

Mantener una tarjeta con un episodio parcialmente visto cuando acaba de salir otro es un comportamiento intencional. La corrección no debe reemplazar el progreso pendiente por el episodio más reciente.

**Otros factores que conviene corregir**

- La memoria estática de Recientes puede seguir vigente aunque otro componente actualice su copia en disco. Un trabajo en segundo plano debe actualizar o invalidar ambas copias y avisar a la vista visible.
- `FirebaseCatalogService.getHomeCatalog()` acepta un catálogo no vacío sin comprobar su antigüedad. Al aplicarlo, `LocalJsonCacheManager.put()` y la caché de compatibilidad asignan la hora actual. Esto puede dar vigencia local a datos remotos antiguos durante el bootstrap. La edad del contenido debe conservarse usando su `updatedAt`; la hora de descarga es otra medida.
- El trabajador periódico ejecuta seguimiento, pero no actualiza la lista global de Recientes ni consume directamente la bandeja push. Su programación cada 15 minutos no prepara ambos bloques para cada aviso.
- `lastGlobalSyncMs` vive en memoria y se pierde al morir el proceso. Al volver a abrir puede reactivarse una revisión; los tiempos persistentes por anime todavía evitan algunas consultas. Persistir la última ejecución satisfactoria puede reducir trabajo, pero no arregla por sí mismo los avisos adelantados.
- El backend avanza sus marcas tras la aceptación de FCM. Esa aceptación no acredita que el teléfono haya aplicado el evento. Debe conservarse un mecanismo de recuperación independiente del push.

**Propuesta, en orden de implementación**

1. **Aplicar el evento al recibirlo.** Reutilizar la bandeja por cuenta y la lógica de `WatchTrackingRepository`. Guardar el evento y ejecutar una aplicación local breve antes de publicar el aviso cuando los datos estén disponibles. Registrar qué eventos quedaron aplicados y cuáles necesitan recuperación. No ejecutar una sincronización completa de fuentes dentro del servicio FCM.
2. **Dar ejecución duradera a los pendientes.** Programar inmediatamente un trabajo único para completar aplicación, metadatos y reintentos; usar trabajo acelerado cuando corresponda a un mensaje de alta prioridad. Las consultas de detalle no deben depender únicamente de un ejecutor en memoria. Publicar el aviso tras guardar los cambios correspondientes, con un flujo definido para fallos y eventos incompletos que evite avisos engañosos o esperas indefinidas.
3. **Actualizar los dos bloques con coherencia.** Continuar viendo debe observar Room. Recientes necesita una operación compartida que incorpore novedades verificadas, persista la lista, sincronice su memoria y notifique a Inicio. Una respuesta antigua en curso no debe sobrescribir novedades posteriores. Incorporar un episodio no debe renovar artificialmente la antigüedad de todo el catálogo.
4. **Resolver la diferencia de fuentes.** Si Recientes debe reflejar todos los avisos, debe aceptar episodios de las fuentes admitidas, mostrando su fuente correcta y deduplicando por identidad/episodio. Si se conserva como listado exclusivo de JKAnime, no puede prometer reflejar inmediatamente un estreno exclusivo de AnimeAV1. Esta es una decisión del contenido del bloque, además de una corrección de caché.
5. **Preparar el catálogo global en el servidor.** Los eventos personales solo cubren animes seguidos; no contienen todas las novedades de Recientes. Para tener también el resto del bloque preparado, reutilizar el catálogo compartido con una versión o `updatedAt` real y descargar cambios en segundo plano. El mensaje FCM puede transportar eventos compactos y la versión, sin intentar meter todo el catálogo o las imágenes en él. Esta fase amplía la solución más allá de los episodios concretos del aviso.
6. **Abrir desde el estado local y recuperar en silencio.** El toque navega a Inicio y lee el estado persistido; puede consumir pendientes como respaldo. Mantener una comprobación selectiva de cambios perdidos o contenido vencido. No vaciar bloques ni exigir una descarga completa para mostrarlos.

Flujo deseado para los datos del aviso: recibir → validar → guardar y aplicar localmente → publicar notificación → abrir Inicio y mostrar lo guardado.

El primer cambio útil es completar los puntos 1–4 sobre los componentes existentes. Reducir el TTL o forzar `loadContent(true)` al tocar el aviso dejaría la actualización dependiendo de red durante la entrada y mantendría el problema de fuentes.

**Qué se puede garantizar**

Se puede establecer como condición de publicación que los datos correspondientes al aviso estén persistidos y disponibles para la apertura. Eso no garantiza que todo Internet esté actualizado en el teléfono en todo momento: conexión, entrega push y ejecución en segundo plano tienen límites. Abrir siempre requiere leer y representar datos locales; lo que se puede evitar es que el usuario espere una descarga para ver el contenido que motivó el aviso.

Firebase concede una ventana breve a `onMessageReceived` y recomienda WorkManager para trabajo adicional; para alta prioridad contempla trabajos acelerados. [Documentación FCM](https://firebase.google.com/docs/cloud-messaging/android-message-priority).

El trabajo periódico tiene un intervalo mínimo de 15 minutos y su ejecución exacta depende de restricciones y optimizaciones del sistema. [Documentación Android](https://developer.android.com/develop/background-work/background-tasks/persistent/getting-started/define-work).

Firebase también documenta pérdida de mensajes y recuperación mediante sincronización cuando se recibe `onDeletedMessages()`. El servicio actual no implementa ese método. [Recepción FCM](https://firebase.google.com/docs/cloud-messaging/android/receive-messages).

**Verificación realizada y pendiente**

Se ejecutó `:app:testDebugUnitTest --offline` seleccionando estas suites:

| Suite | Pruebas |
| --- | ---: |
| `WatchTrackingPremiereTest` | 21 |
| `WatchTrackingStateTest` | 19 |
| `HomeRecentsPolicyTest` | 7 |
| `HomeDataLoaderTest` | 12 |
| `HomeSnapshotLoaderTest` | 8 |
| `ContinueWatchingSelectionTest` | 5 |
| **Total** | **72** |

Resultado: 0 fallos, 0 errores y 0 omitidas. Estas pruebas validan políticas existentes; no verifican la entrega FCM ni que ambos bloques estén preparados al primer renderizado.

ADB no mostró dispositivos conectados. No se instaló un APK ni se enviaron notificaciones reales. La revisión desplegada del backend y la versión instalada quedan sin verificar.

Para validar una implementación: enviar FCM con la app en segundo plano y tocar el aviso inmediatamente; confirmar los datos locales antes de publicarlo y la primera lista mostrada. Repetir con caché de Recientes vigente, proceso finalizado sin forzar detención, Inicio visible, reproducción activa, eventos duplicados/desordenados, episodio parcial, cambio de cuenta y falta de conexión después de recibir el aviso. Probar por separado una novedad exclusiva de AnimeAV1 y la recuperación de un evento sin URL.
