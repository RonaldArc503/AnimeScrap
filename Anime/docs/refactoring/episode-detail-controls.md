# EpisodeDetail: modulo 1 - integracion de controles, gestos y tiempos

Fecha: 2026-10-17
Estado: aplicado y validado por el usuario antes de comenzar el modulo 2.
Base: entrega 0 validada por el usuario.

## Resultado

Se reutilizaron los componentes existentes, sin crear otro controlador ni Host
que replique la Activity. Botones y gestos llegan directamente a
EpisodePlaybackActionCoordinator, que ahora implementa los contratos ya existentes
de EpisodeControlsBinder y EpisodePlayerGestureController.

EpisodePlaybackActionCoordinator recibe directamente EpisodePlaybackTimeCoordinator.
El coordinador de tiempos recibe los componentes WebView, Exo y overlay ya
inicializados, en vez de pedirlos mediante getters de la Activity.
El estado mutable de reproduccion sigue donde estaba: su migracion es el modulo 2.

## Conexiones retiradas

- Eliminadas CustomControlsCallbacks y GestureCallbacks de EpisodeUiInitializer,
  junto con sus dos adaptadores anonimos intermedios.
- Eliminados 31 metodos de la Activity: preparacion redundante, pasarelas y
  auxiliares sin consumidores. Los consumidores restantes llaman al componente
  concreto, conservando sus comprobaciones de null durante la inicializacion.
- Retirados 5 callbacks de tiempo del coordinador de acciones y un getter de
  pausa sin uso. Conservadas las acciones Android, recuperacion del motor y
  acceso al estado que todavia pertenece a la Activity.
- Retirados 3 getters de componentes de TimeCoordinatorHost.
- Retirados bindViews y 5 campos de vistas duplicados del coordinador de acciones:
  usa el Views compartido existente.

## Ciclo de vida y pruebas

EpisodePlayerScheduler es una interfaz interna de 21 lineas, respaldada en
produccion por una cola Handler propia de cada componente. No introduce un loop
nuevo ni una cola global. Permite probar los mismos temporizadores sin Android.

Al pausar, se cancela el arrastre y el tap pendiente, incluida su historia de
doble toque. Al destruir, se liberan juntos acciones, tiempo, gestos y overlay;
se retiran listeners y animaciones y se rechazan tareas tardias del bloque.
Se conserva el arreglo del SeekBar de la entrega 0.

Contratos conservados:

- Botones -10/+10 segundos; opening +87 segundos y toast unico por sesion.
- Doble toque lateral busca sin mostrar controles; centro alterna play/pausa.
- Tap simple diferido 280 ms, ventana doble menor de 300 ms, mismos umbrales
  espaciales y comportamiento multitactil/cancelacion durante la interaccion.
- Auto-ocultamiento 3500 ms; reset especifico del motor 3000 ms; tick de tiempo
  250 ms; ticker de overlay 1000 ms.
- Pausa manual, escala SeekBar, reglas de overlay y marcado de visto existentes.
- Guardas de generacion y de identidad WebView; ademas se ignora el resultado
  si el coordinador de acciones ya fue destruido.

No se cambiaron scripts WebView, motores, scrapers, servidores, Room, Firebase,
layouts, temas ni los bloques de Inicio.

## Medicion

Conteo fisico de lineas, no una promesa de rendimiento:

| Archivo Java | Antes | Despues |
|---|---:|---:|
| EpisodeDetailActivity | 2536 | 2284 |
| EpisodeUiInitializer | 315 | 264 |
| EpisodePlaybackActionCoordinator | 265 | 332 |
| EpisodePlaybackTimeCoordinator | 270 | 291 |
| EpisodePlayerGestureController | 215 | 237 |
| EpisodeNextOverlayController | 164 | 186 |
| EpisodeControlsBinder | 214 | 223 |
| EpisodePlayerScheduler (nuevo) | 0 | 21 |
| Total produccion del bloque | 3979 | 3838 |

Activity: 252 lineas menos. Total del bloque: 141 lineas menos, incluyendo el
soporte de pruebas en produccion. Las pruebas y documentacion se cuentan aparte.
No se midio rendimiento en dispositivo y no se afirma que bajar lineas acelere
por si solo la reproduccion.

## Verificacion ejecutada

- Compilacion Java directa de integracion, con puntos de control internos:
  correcta. No equivale a un build completo Android con Gradle.
- 53 pruebas del bloque: 45 nuevas y las 8 del cierre SeekBar.
- 28 regresiones existentes del reproductor.
- 126 regresiones de Inicio y red.
- Total ejecutado: 207 pruebas logicas, no toda la suite de la app.
- Revision de fuentes contra snapshots previos y finales; sin cambios accidentales
  en los archivos ajenos al bloque que se verificaron.
- Sin generar APK, instalar, hacer commit o push.

Las pruebas ejecutan coordinadores reales con cola determinista y contratos
externos sustituidos. Cubren botones, salto de opening, pausa, arrastre y cierre,
retorno tras cancelacion, temporizadores, generacion invalidada, gestos, limites
del overlay y limpieza. No validan vistas, animaciones, reproduccion real ni
ejecucion JS en Android. El guard de identidad WebView conserva su comprobacion
en codigo; la prueba automatica de resultados tardios cubre generacion/destruccion.

## Que comprobar en dispositivo

Repetir con reproductor nativo y un servidor WebView:

1. Play/pausa, -10/+10 segundos, salto de opening y selector de idioma. El toast
   de opening debe aparecer solo una vez por sesion y volver en otro episodio.
2. Doble toque izquierdo/derecho busca; centro reproduce/pausa. Tap simple muestra
   u oculta controles; un arrastre de pantalla no debe convertirse en toque.
   Probar tambien dos dedos.
3. SeekBar repetido, en reproduccion y pausa. Al soltar, tiempo/barra siguen
   actualizandose; buscar no debe quitar la pausa manual.
4. Controles visibles durante arrastre y auto-ocultamiento habitual al soltar
   reproduciendo. Verificar botones anterior/siguiente y pantalla completa.
5. Fondo/retorno o bloqueo/desbloqueo durante toque/arrastre: sin salto tardio,
   falso doble toque, audio duplicado o controles congelados.
6. Acercarse al final: aparece el overlay de Siguiente episodio, cuenta solo
   reproduciendo, se detiene en pausa y se oculta al retroceder fuera de ventana.
   Probar su boton y un ultimo episodio sin siguiente.
7. Cambiar de servidor/episodio, salir de la pantalla y volver: los controles
   deben responder igual, sin tareas o eventos de la pantalla anterior.

Punto de parada: esperar confirmacion y respaldo antes del modulo 2.
