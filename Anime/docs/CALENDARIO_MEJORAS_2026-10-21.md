# Calendario: análisis y mejoras

Fecha: 21 de octubre de 2026.

## Diagnóstico de la implementación anterior

- `MainActivity` conserva los fragmentos mediante `hide/show`. Regresar a Calendario no ejecuta necesariamente `onResume`; por eso se conservaba el día elegido en la visita anterior.
- `CalendarFragment.applySchedule()` elegía hoy y, si no tenía emisiones, `resolveInitialDayIndex()` saltaba al primer día con contenido. Una respuesta de red podía cambiar la selección mientras el usuario navegaba.
- `switchToDay()` siempre desplazaba la lista al principio.
- Había botón de recarga y pull-to-refresh; la revisión automática usaba 24 horas.
- `BroadcastScheduleResolver` descargaba el mismo horario en un hilo independiente, sin coordinarse con el fragmento.
- Las respuestas asíncronas comprobaban `isAdded()`, que no garantiza la existencia de la vista del fragmento.

## Comportamiento implementado

- Al abrir Calendario por primera vez o regresar desde otra pestaña, selecciona el día local actual, aunque no tenga emisiones. `onHiddenChanged()` cubre la navegación real de `MainActivity`.
- Volver desde el detalle de un anime mantiene el día elegido. La rotación conserva selección y desplazamiento mediante estado guardado.
- Los datos nuevos actualizan el día elegido sin enviarlo a otro día ni reiniciar su posición. Cada día conserva su propio estado de desplazamiento.
- Se eliminan el botón de recarga y el pull-to-refresh.
- Un repositorio compartido coordina lectura de Room, memoria, scraping y fallback WebView. Solo permite una operación activa entre Calendario y la resolución de días de emisión.
- Revisión normal a partir de 56 horas desde la última carga exitosa: aproximadamente tres veces por semana de uso. Se comprueba al entrar y cada minuto con Calendario visible; esas comprobaciones locales no consultan la red mientras la caché siga vigente. No se ha añadido trabajo periódico con la aplicación cerrada.
- Una nueva temporada trimestral o un día de emisión distinto confirmado por la consulta remota existente pueden adelantar la revisión. Se exige una separación de seis horas para evitar tormentas de solicitudes. No implica detección instantánea de todos los cambios del proveedor.
- Ante fallos, se conserva la última respuesta válida. Los reintentos esperan seis horas con datos y quince minutos cuando aún no existen datos. El último intento se guarda para mantener el límite tras reiniciar el proceso.
- La limpieza periódica conserva la única fila del horario semanal para poder mostrarla sin conexión. Las demás cachés mantienen su limpieza anterior.
- Si una consulta sin pantalla no puede usar WebView, abrir Calendario permite intentar ese fallback sin repetir la solicitud HTTP durante la espera.

## Navegación por arrastre

- Desde el borde inferior, un arrastre adicional hacia arriba avanza al siguiente día; desde el superior, hacia abajo retrocede. Domingo y lunes se enlazan.
- El gesto debe comenzar con la lista en reposo y en el extremo. Llegar al extremo durante un desplazamiento normal no cambia el día: se realiza un nuevo arrastre deliberado.
- Se exige un movimiento predominantemente vertical de 88 dp y al menos 180 ms antes de soltar. Los movimientos cortos, rápidos, horizontales, cancelados o con varios dedos no confirman el cambio.
- Un texto progresivo indica el día de destino y cuándo soltar, con desplazamiento visual reducido y transición de opacidad. Hay una breve protección contra cambios encadenados.
- Los días vacíos también permiten ambos gestos. Las pestañas y HOY siguen disponibles.

## Archivos principales

- `app/src/main/java/com/example/anime/CalendarFragment.java`: ciclo de vida, selección, estado por día y observación ligada a la vista.
- `app/src/main/java/com/example/anime/calendar/ScheduleRepository.java`: caché compartida, coordinación y fallback.
- `app/src/main/java/com/example/anime/calendar/ScheduleRefreshPolicy.java`: frecuencia y límites de reintento.
- `app/src/main/java/com/example/anime/calendar/CalendarDaySwipeLayout.java` y `CalendarEdgeGesture.java`: gesto y feedback.
- `app/src/main/java/com/example/anime/utils/BroadcastScheduleResolver.java`: reutilización del repositorio y señal de cambio remoto.
- `app/src/main/java/com/example/anime/database/dao/CachedScheduleDao.java`: retención de la instantánea semanal.
- `app/src/main/res/layout/fragment_calendar_week.xml`: eliminación de recarga manual e indicador del gesto.

## Validación realizada

- `:app:compileDebugJavaWithJavac`: compilación correcta, incluido el procesamiento de Room y los recursos modificados.
- `:app:testDebugUnitTest --tests 'com.example.anime.calendar.*'`: **11 pruebas, 0 fallos**. Cubren vigencia, cambios de temporada, señal de cambio, reloj, límites de reintento, dirección, distancia, velocidad, cancelación y días vacíos.
- Suite general ejecutada antes de los últimos ajustes: **410 pruebas, 2 fallos** en `ExampleUnitTest.testAniListEnrichment` (respuesta nula) y `EpisodeHistoryMergeTest.deletionSurvivesRemoteProgressAndJsonUnion` (esperado 2, obtenido 0). Sus archivos no se modificaron en esta tarea. La suite general no queda aprobada.
- `git diff --check`: sin errores.
- El fallo inicial de Gradle al establecer una conexión local se resolvió para esta ejecución con `JAVA_TOOL_OPTIONS=-Djava.net.preferIPv4Stack=true -Djdk.net.unixdomain.tmpdir=C:\Windows\Temp`, Java de Android Studio y `--offline --no-daemon`.
- ADB inició con el puerto 5039, pero no detectó dispositivos. **No se ha validado visualmente ni ejecutado el flujo en Android.** No se generó ni instaló un APK.

## Verificación pendiente en dispositivo

1. Elegir lunes, abrir Inicio y volver: debe seleccionar hoy, incluso con cero emisiones.
2. Navegar y desplazar varios días; volver a un día y abrir/regresar desde un detalle: comprobar las posiciones. Rotar y repetir.
3. Probar arrastres cortos, diagonales, rápidos, cancelados, en listas largas y en días vacíos; confirmar un solo cambio por gesto válido.
4. Validar caché persistente tras cerrar el proceso y sin conexión; simular caducidad y señal de cambio para comprobar una única actualización, preservando selección y desplazamiento.
5. Salir o rotar durante scraping/fallback y comprobar ausencia de cierres, bloqueos y respuestas sobre vistas destruidas.
