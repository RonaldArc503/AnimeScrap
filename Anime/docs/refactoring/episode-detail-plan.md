# Plan por modulos: EpisodeDetailActivity

Fecha: 2026-10-17
Estado: entrega 0 y modulos 1 a 3 validados por el usuario. Modulo 4 aplicado;
pendiente de validacion manual final. No quedan otros modulos de este plan.
Detalle: [Entrega 0](episode-detail-seekbar.md), [Modulo 1](episode-detail-controls.md),
[Modulo 2](episode-detail-state.md), [Modulo 3](episode-detail-servers.md),
[Modulo 4](episode-detail-progress.md).

## Objetivo

Reducir el acoplamiento de EpisodeDetailActivity reutilizando los componentes ya
extraidos. La Activity debe conservar la integracion Android, el ciclo de vida,
la orientacion y la navegacion final; no ser el intermediario de cada operacion.

Base inspeccionada: 2520 lineas en
app/src/main/java/com/example/anime/activities/EpisodeDetailActivity.java.

No se fija una promesa de reduccion neta. Se mediran lineas, metodos intermediarios
eliminados y dependencias antes/despues de cada entrega. Mover un callback enorme
a otro archivo, compactar formato o agregar un controlador equivalente a uno
existente no cuenta como una mejora arquitectonica.

## Orden y puntos de parada

| Entrega | Alcance | Riesgo relativo | Condicion para continuar |
|---|---|---|---|
| 0 | Caracterizar y corregir por separado el cierre de SeekBar | Acotado | Prueba automatica y comprobacion del usuario |
| 1 | Integracion de controles, gestos y tiempos | Medio | Validacion en reproductor nativo y WebView |
| 2 | Estado de reproduccion y recuperacion de sesion | Alto | Validacion de pausa, retorno y cambio de episodio |
| 3 | Seleccion de servidores y conexiones del orquestador | Alto | Validacion de seleccion manual, automatica y fallos |
| 4 | Integracion de progreso y persistencia | Alto | Validacion de guardado, reanudacion y sincronizacion |

Cada fila es una entrega independiente. Los pasos internos son puntos de
compilacion, no fases adicionales que se reporten como extracciones completas.
No se comienza la siguiente entrega sin validacion del usuario y su respaldo.

## Reglas comunes

- No generar APK, ejecutar assembleDebug ni instalar builds automaticamente.
- No hacer commits, push, resets ni revertir cambios ajenos al bloque.
- Preservar los cambios y respaldos existentes del usuario.
- No modificar los bloques de Inicio ni los arreglos recientes de descubrimiento.
- No redisenar layouts, temas, estilos, controles ni orientaciones.
- No cambiar scrapers, fuentes, endpoints, esquemas Room o contratos Firebase.
- No modificar scripts de WebView ni parametros del motor ExoPlayer.
- Conservar constantes, demoras, claves de almacenamiento y reglas de negocio.
- Inventariar todos los consumidores antes de eliminar una pasarela, especialmente
  callbacks de motor, ciclo de vida, fullscreen, progreso y APIs publicas.
- Mantener una sola fuente de verdad por dato; no conservar dos estados que
  deban actualizarse manualmente a la vez.
- Si aparece otro defecto, registrarlo y proponer una correccion independiente,
  no esconderlo dentro de una extraccion.

## Entrega 0: cierre de la interaccion con SeekBar

### Hallazgo y objetivo

La Activity inicializa isSeeking en false y lo activa al comenzar el arrastre.
No se encontro una asignacion que lo desactive al terminar. El actualizador de
tiempo nativo omite la actualizacion mientras isSeeking sea true.
Se debe confirmar el defecto con una prueba de caracterizacion y corregirlo como
cambio funcional separado, antes de reorganizar ese flujo.

### Alcance

EpisodeDetailActivity, EpisodeControlsBinder y la delegacion de controles de
EpisodeUiInitializer. Solo las partes necesarias para cerrar la interaccion.

### Pasos

1. Reproducir o caracterizar inicio, movimiento y fin del arrastre.
2. Establecer un evento de fin de interaccion independiente del salto solicitado:
   debe notificarse aunque la duracion sea cero o todavia desconocida.
3. Restaurar la bandera al terminar. Verificar cancelacion y salida de pantalla
   sin reactivar temporizadores de una Activity pausada o destruida.
4. Conservar el salto de posicion y las reglas actuales de auto-ocultamiento.

### Pruebas y revision del usuario

- Inicio del arrastre suspende actualizaciones; fin permite reanudarlas.
- Duracion desconocida no deja bloqueada la bandera.
- Arrastrar varias veces y soltar: tiempo y progreso siguen avanzando.
- Probar en ExoPlayer y WebView; pausar o salir durante la interaccion.
- Este cambio no debe confundirse con una extraccion de cientos de lineas.

## Modulo 1: integracion de controles, gestos y tiempos

### Objetivo y componentes reutilizados

Eliminar la integracion repetitiva y las vueltas por la Activity, sin crear
otro motor de controles ni otro presentador de tiempos.

Reutilizar:

- EpisodeUiInitializer y EpisodeControlsBinder para vincular vistas.
- EpisodePlaybackActionCoordinator para acciones y auto-ocultamiento.
- EpisodePlayerGestureController para deteccion tactil y feedback.
- EpisodePlaybackTimeCoordinator para tiempo, SeekBar y actualizacion periodica.
- EpisodeNextOverlayController para el overlay y su cuenta regresiva.

### Pasos de implementacion

1. Mapear setupCustomControls, setupGestureDetector, callbacks de acciones/tiempo
   y todos los consumidores de sus metodos pasarela.
2. Separar una integracion de controles pequena, solo si hace falta para retirar
   los listeners anonimos. Debe recibir componentes concretos y unas pocas
   acciones Android necesarias, no un Host que replique toda la Activity.
3. Conectar botones y gestos directamente al coordinador de acciones existente.
4. Conectar acciones, tiempo y overlay por dependencias explicitas. No duplicar
   el loop de tiempo ni la logica de sondeo de WebView.
5. Migrar consumidores restantes y eliminar solo las pasarelas ya innecesarias.
6. Unificar la limpieza de listeners y temporizadores del bloque al destruirlo.

### Contratos que deben permanecer iguales

- Retroceso 10 segundos, avance 10 segundos y salto de opening 87 segundos.
- Toast de opening unico segun la sesion actual.
- Doble toque izquierdo/derecho busca; doble toque central reproduce/pausa.
- Deteccion de toque simple, cancelacion y comportamiento multitactil existentes.
- Auto-ocultamiento actual de 3500 ms y actualizacion periodica de 250 ms.
- Conservacion de pausa manual, iconos y guardas de generacion de callbacks JS.
- Reglas actuales para mostrar y ocultar Siguiente episodio.

### Pruebas y revision del usuario

Pruebas nuevas de secuencia de acciones, ciclo de SeekBar, temporizadores,
callbacks invalidados y limpieza. Usar scheduler/reloj sustituibles donde sea
necesario; no dar por probado el comportamiento por tests de URLs.

En dispositivo: todos los botones, doble toque en los tres tercios, SeekBar,
auto-ocultamiento, pausa manual, orientacion/fullscreen y overlay al final.
Probar reproductor nativo y WebView.

Cierre: la Activity deja de construir la integracion extraida, los componentes
existentes siguen siendo los propietarios de sus respectivas funciones y no
se duplican temporizadores ni decisiones.

## Modulo 2: propiedad del estado de reproduccion

### Objetivo y limites

Reducir getters/setters repetidos mediante un propietario claro del estado.
Proponer EpisodePlaybackState exclusivamente para estado de reproduccion y
recuperacion. No convertirlo en un contenedor global de cualquier campo.

En la primera migracion entran banderas como reproduciendo, pausa del usuario
y arrastre; despues, dentro de la misma entrega, los snapshots necesarios para
recuperar posicion y reproduccion al volver.

No incluir inicialmente vistas, Context, handlers, executors, managers, scripts,
identidad/URL del episodio, lista de servidores ni referencias duplicadas al
motor. Las posiciones guardadas no sustituyen la consulta al reproductor real.

### Pasos de implementacion

1. Inventariar lectores, escritores, valor inicial y momento de reset de cada dato.
2. Definir propietario y contrato del estado antes de migrar un campo.
3. Migrar las banderas de un grupo coherente y todos sus consumidores.
4. Integrar la recuperacion con acciones, motor y ciclo de vida existentes.
5. Mantener las invalidaciones y guardas asincronas; no resetear indiscriminadamente
   generaciones de WebView ni permitir respuestas de una sesion anterior.
6. Retirar campos antiguos y callbacks repetidos solo cuando no queden consumidores.

### Pruebas y revision del usuario

- Inicios limpios, pausa manual, reproduccion y restauracion de posicion.
- Una respuesta antigua no modifica el estado de otra sesion.
- Al cambiar de episodio se resetea lo que corresponde, no las preferencias.
- En dispositivo: fondo/retorno, bloqueo/desbloqueo, episodio nuevo, reapertura y
  cambio entre WebView y ExoPlayer; sin audio duplicado o reproduccion inesperada.

Cierre: cada dato migrado tiene un solo propietario y los callbacks que solo
copiaban ese dato ya no son necesarios. Nada permanece duplicado en la Activity.

## Modulo 3: seleccion de servidores y conexiones del orquestador

### Objetivo y componentes reutilizados

Reducir la participacion de la Activity en seleccion, intentos y notificaciones.
No crear EpisodeServerCoordinator para duplicar:

- EpisodePlaybackOrchestrator.
- EpisodeServerPriorityManager y EpisodeServerResolver.
- EpisodeServerTimeoutController.
- EpisodeServerUiCoordinator.

### Pasos de implementacion

1. Mapear seleccion manual, inicio automatico, timeout, error y respaldo.
2. Determinar el propietario de indice actual, intentos, reintentos y seleccion.
   Reutilizar el orquestador como propietario de decisiones; la UI solo refleja
   resultados. No trasladar estas decisiones al estado visual.
3. Conectar adapter, orquestador, timeout y UI sin vueltas innecesarias por Activity.
4. Mantener la prioridad existente, idioma, servidor exitoso y demoras.
5. Migrar callbacks y eliminar las pasarelas y campos sustituidos del bloque.
6. Mantener cancelacion e invalidacion de tareas al cambiar servidor o episodio.

### Pruebas y revision del usuario

Pruebas de prioridad, indice invalido, lista vacia, agotamiento de intentos,
cancelacion de timeout, cambio manual y resultados tardios.

En dispositivo: arranque automatico, cambio manual, idioma, fallo de servidor,
siguiente intento, respaldo AV1 a JKAnime y alternancia nativo/WebView.
Comprobar que un error viejo no cambie el servidor elegido posteriormente.

Cierre: seleccion, timeout y resultados tienen un flujo claro, la Activity no
duplica decisiones y no cambian las reglas actuales de prioridad o respaldo.

## Modulo 4: integracion de progreso y persistencia

### Objetivo y componentes reutilizados

Eliminar intermediarios de almacenamiento y sincronizacion, sin crear otra
capa que replique EpisodeProgressSyncCoordinator.

Reutilizar EpisodePlaybackStorageHelper, EpisodeProgressSyncCoordinator,
EpisodeWatchedStateCoordinator y EpisodeSessionTransitionCoordinator.
Mantener los managers y servicios de persistencia ya existentes.

### Pasos de implementacion

1. Mapear guardado periodico, pausa, salida, cambio de servidor y cambio de episodio.
2. Fijar con pruebas la identidad del episodio y posicion que recibe cada escritura.
3. Conectar productores de progreso al coordinador existente y reducir callbacks
   de acceso repetitivo a motores, tiempos y managers.
4. Preservar el orden critico: guardar el episodio saliente antes de sustituir su
   identidad o resetear su posicion durante una transicion.
5. Mantener las lecturas tardias de WebView asociadas al episodio correcto.
6. Retirar pasarelas de Activity y campos redundantes despues de migrar consumidores.

### Contratos y pruebas

Conservar claves locales, intervalos, deltas de escritura, duracion, preferencias
de servidor y comportamiento de sincronizacion. No confundir el umbral del 5%
usado en el flujo de pendientes con las reglas distintas para marcar como visto.

Pruebas nuevas de identidad saliente/entrante, posiciones cero o desconocidas,
guardado duplicado, respuestas web tardias y errores de sincronizacion.
Conservar las pruebas existentes de transicion de sesion.

En dispositivo: salir a mitad y reabrir, cambiar episodio y regresar al anterior,
pausar/cerrar, repetir desde el comienzo, modo sin conexion y posterior
sincronizacion. Comprobar Continuar viendo e historial; usar otro dispositivo
si se quiere validar realmente la sincronizacion entre dispositivos.

Cierre: guardado y sincronizacion siguen en los componentes existentes, cada
escritura mantiene su identidad correcta y la Activity pierde sus intermediarios
sin cambiar contratos de datos.

## Verificacion y entrega comun

Antes de cada bloque: verificar el estado actual de archivos, el respaldo del
usuario y la ausencia de cambios ajenos superpuestos; guardar un inventario de
dependencias y comportamiento.

Despues de cada punto interno:

- Compilar Java sin empaquetar APK.
- Ejecutar pruebas nuevas del bloque y regresiones pertinentes.
- Revisar el diff: sin cambios accidentales en motores, JS o reglas de negocio.

Se puede usar compileDebugJavaWithJavac/testDebugUnitTest cuando el entorno lo
permita. Si Gradle no puede iniciar, usar la compilacion Java directa disponible
y explicitar que no equivale a un build completo Android.

Al cerrar una entrega:

- Informar archivos, responsabilidades y conexiones retiradas.
- Informar lineas antes/despues y pruebas realmente ejecutadas.
- Diferenciar compilacion, pruebas logicas y validacion en dispositivo.
- Entregar la lista de comprobacion manual correspondiente.
- Detenerse y esperar confirmacion antes de abrir el siguiente modulo.

Si hay regresion: aislar el ultimo cambio y volver al punto de control con una
reversion acotada o el respaldo del usuario, sin resets globales ni descartes de
trabajo ajeno.

## Siguiente accion propuesta

Validar el modulo 4 con las comprobaciones de episode-detail-progress.md.
Tras confirmacion del usuario, cerrar este plan. Una auditoria posterior o un
nuevo bloque de refactorizacion necesita una propuesta y autorizacion separadas.
