# Calendario persistente y compartido en Firebase

Fecha: 25 de octubre de 2026.

## Comportamiento

El calendario muestra primero la semana guardada en Room. Los pósteres que se
han cargado se conservan como archivos privados en `no_backup/calendar_posters`,
independientes de los 100 MB de caché temporal compartida de Glide. Al cambiar de
día o reiniciar el proceso se reutiliza el mismo archivo. En Android esta es la
persistencia nativa equivalente a lo solicitado como localStorage.

- Dos trabajos como máximo descargan originales; las solicitudes de una misma
  URL se agrupan. Cambiar de día no cancela el guardado iniciado.
- Los originales se validan como imagen y se escriben de forma atómica. Se
  limita cada archivo a 8 MB y el conjunto de originales a 128 MB, retirando los
  más antiguos cuando hace falta espacio. No se descargan todos los pósteres
  de toda la semana especulativamente.
- Las precargas y las tarjetas usan el mismo archivo, tamaño y transformación.
  Se elimina el crossfade repetido. La limpieza de tarjetas también funciona
  después de destruir la Activity.
- Reiniciar exige decodificar imágenes desde disco; eso no implica descargarlas.
  Cambiar la URL de un póster permite guardar una versión nueva. Borrar los datos
  o desinstalar la app elimina estos archivos, como cualquier dato local.

## Presupuesto de consultas

1. Las visitas y los cambios de día utilizan memoria y Room sin consultar servicios
   mientras las políticas sigan vigentes.
2. Con la app en uso, se consulta el documento de Firebase como máximo cada 24
   horas en condiciones normales. No se instala un listener permanente del calendario.
3. AniList se consulta al cambiar de semana local, superar siete días desde la
   verificación, cambiar de zona horaria o recibir una señal relevante de cambio.
   Una señal respeta seis horas entre verificaciones; los fallos esperan 15 minutos.
4. La reserva transaccional de Firebase permite que un cliente renueve la semana
   mientras los demás conservan su copia. Una reserva normal caduca a los 90
   segundos; un fallo de la fuente impone una espera compartida de 15 minutos.
5. Si falta el documento pero Room contiene una semana vigente, se publica esa
   copia sin volver a descargarla. Firebase inaccesible no provoca una consulta
   de AniList si la semana local sigue siendo válida.
6. Solo una respuesta completa sustituye la semana. Los fallos mantienen los
   datos anteriores. Una huella de contenido evita reconstruir tarjetas o
   reescribir el payload remoto cuando nada cambió. Room tampoco se reescribe
   si coinciden tanto el contenido como su fecha de verificación.

No se agrega un trabajo programado con la app cerrada. La renovación semanal
ocurre cuando algún cliente utiliza la app. Las reservas reducen solicitudes
simultáneas cuando Firebase está disponible; si Firebase falla y también hace
falta una semana nueva, cada dispositivo puede recurrir directamente a AniList.

## Documento de Firestore

Colección: `global_catalog`.

Documento: `calendar_anilist_v1_` seguido de SHA-256 hexadecimal del identificador
de zona, por ejemplo `America/El_Salvador`. Cada zona conserva sus límites locales.

| Campo | Uso |
| --- | --- |
| `schemaVersion`, `source` | Versión 1, fuente `anilist` |
| `zoneId`, `weekStart` | Zona IANA y lunes local en segundos Unix |
| `schedule_json` | Última semana completa, sin binarios de imágenes |
| `contentHash` | Huella estable; excluye agrupación por día y fecha de verificación |
| `checkedAt` | Última verificación completa de la fuente, milisegundos Unix |
| `updatedAt` | Último cambio real del contenido, milisegundos Unix |
| `changedAt` | Señal administrativa opcional, milisegundos Unix |
| `leaseOwner`, `leaseUntil` | Reserva temporal para la renovación |

Las señales anticipadas proceden del cambio de día de emisión ya observado por
`BroadcastScheduleResolver` o de `changedAt` en el documento. La revisión diaria
también recibe una semana nueva publicada por otro cliente. Esto no descubre
automáticamente cualquier modificación en AniList: sin una señal externa, el
cambio se descubre en la siguiente consulta semanal a la fuente.

Se usan las reglas existentes de `global_catalog`; no se desplegaron reglas,
Cloud Functions ni un scheduler. Esta integración no constituye una auditoría
de los permisos ya existentes en esa colección.

## Archivos principales

- `calendar/ScheduleRepository.java`: Room, presupuesto local y coordinación.
- `calendar/FirebaseScheduleService.java`: lectura de servidor, reserva y publicación.
- `calendar/ScheduleSnapshot.java`: validación y huella estable.
- `calendar/CalendarPosterFiles.java` y `CalendarPosterStore.java`: originales persistentes.
- `adapters/CalendarAnimeAdapter.java` y `CalendarFragment.java`: carga local y precargas.
- `calendar/CalendarPersistenceDeviceTest.java`: navegación, archivos y Firebase real.

## Referencias

Glide usa varias capas y claves que incluyen las dimensiones y transformaciones:
[caché de Glide](https://bumptech.github.io/glide/doc/caching.html).
La reserva utiliza [transacciones de Firestore](https://firebase.google.com/docs/firestore/manage-data/transactions);
la persistencia de Firestore no sustituye los archivos de las imágenes ni la
semana local en Room.

## Validación y límites

- Compilación debug y paquete de pruebas: aprobados.
- 52 pruebas JVM del calendario y del cliente AniList: cero fallos.
- `lintDebug`: cero errores.
- Prueba instrumentada directa en Redmi Note 9 Pro, Android 12: aprobada y
  repetida en procesos distintos. Recorre los siete días, martes → miércoles →
  martes, Inicio → Calendario y regreso a Hoy. El lanzamiento usa shell porque
  `Instrumentation.startActivitySync` queda esperando en este dispositivo;
  no se atribuye ese bloqueo al funcionamiento del calendario.
- Firestore real devuelve una semana válida con 127 registros y huella
  `bb84e87997c8f13e05b5e3a75448c579f86e2a54a6255f056c8ef26f9f470b8f`.
- Martes muestra 13 animes. El primer póster ocupa 157.262 bytes, se decodifica
  desde un `File` sin usar memoria ni caché de recursos de Glide y no cambia
  su fecha de escritura al volver al día. La tarjeta visible también se
  comprueba como bitmap y con el título del primer anime del martes.
- Tras los reinicios y recorridos, `attempt_at` y `remote_check_at` coinciden
  con el respaldo previo: no hubo otra actualización del calendario.
- Recuentos y posiciones conservados frente al respaldo del inicio de esta
  validación: dos entradas de Continuar viendo, tres de historial y tres de
  seguimiento. Se contrastaron también favoritos y episodios vistos, ambos
  vacíos en esa referencia. Las posiciones coinciden en milisegundos.
- No se provocó una carrera real de dos dispositivos ni se alteró la semana
  compartida para simular su caducidad. Los límites de semana, las señales,
  las zonas y las huellas tienen pruebas JVM.
- APK debug instalado, SHA-256:
  `93cba9a627abed2f2ee5188585f263c5c29717d4711a70c5d5719c716d5db414`.
  No se publicó release ni se hizo commit o push.

Durante los primeros intentos hubo instalaciones simultáneas desde otro chat
y una limpieza de `connectedDebugAndroidTest` desinstaló los paquetes, causando
la pérdida de sesión. La base local se recuperó del respaldo y el usuario
volvió a iniciar sesión. La recuperación y los recuentos también están
documentados en [arranque ADB](performance/arranque-adb-2026-10-25.md).
La validación final utilizó actualizaciones `install -r`, un respaldo que
incluye preferencias y datos y ejecución directa de `am instrument`, sin
esa limpieza automática. También detectó y permitió corregir el acceso a una
Activity destruida al reciclar las tarjetas del calendario.
