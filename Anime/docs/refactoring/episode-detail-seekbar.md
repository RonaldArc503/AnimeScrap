# EpisodeDetail: entrega 0 - cierre de SeekBar

Fecha: 2026-10-17
Estado: implementada y validada por el usuario antes de comenzar el modulo 1.

## Defecto confirmado

Al comenzar el arrastre, la Activity activaba isSeeking, pero nunca lo desactivaba.
EpisodePlaybackTimeCoordinator omite actualizaciones mientras esa bandera esta
activa. El final del arrastre solo solicitaba un salto cuando habia duracion.

## Cambio aplicado

- EpisodeControlsBinder notifica onSeekTrackingStopped en finally: incluso con
  duracion cero/desconocida o si falla la consulta de duracion o el salto.
- EpisodeUiInitializer transmite ese evento a la Activity.
- EpisodeDetailActivity desactiva isSeeking al terminar y al pausar/destruirse.
- El salto y el reinicio del auto-ocultamiento se ignoran si la pantalla esta
  inactiva o si el arrastre ya fue cancelado al pausar. Pausar cancela el timer.
- Se conserva la escala 0-1000 y el auto-ocultamiento existente de 3500 ms.
- No se modificaron motores, scripts WebView, servidores, Inicio o persistencia.

Esta es una correccion funcional, no una extraccion ni una reduccion de lineas:
Activity 2520 -> 2536, binder 204 -> 214, initializer 313 -> 315.
No se agrego otro controlador ni un segundo propietario del estado.

## Verificacion ejecutada

- Caracterizacion: 8 pruebas del cierre fallaron con la logica anterior.
- Tras corregir: las mismas 8 pruebas pasan. Cubren duracion valida, cero,
  desconocida, multiples arrastres, extremos, duracion disponible mas tarde y
  errores del salto/consulta sin ocultar la excepcion original.
- Regresiones: 28 pruebas existentes del reproductor y 126 de Inicio/red pasan.
- Total: 162 pruebas logicas ejecutadas, no toda la suite de la app.
- Compilacion Java directa de la integracion y fuentes modificadas: correcta.
  No equivale a un build completo con Gradle ni a probar Android en dispositivo.
- No se genero APK, no se instalo la app y no se hizo commit ni push.

Las pruebas del binder sustituyen sus callbacks, no instancian vistas Android.
La entrega de eventos tactiles reales (incluido ACTION_CANCEL), ciclo de vida,
ocultamiento y reproduccion necesitan las comprobaciones siguientes.

## Comprobaciones manuales antes de seguir

Probar tanto reproductor nativo como un servidor WebView:

1. Arrastrar la barra hacia delante y atras varias veces. Al soltar, verificar
   que el video salta y que tiempo/barra siguen avanzando.
2. Arrastrar mientras el video esta pausado. Verificar que sigue pausado y que
   vuelve a actualizar el progreso al reproducir.
3. Si la barra permite interactuar durante la carga, arrastrar antes de tener
   duracion; cuando cargue, verificar que el progreso no quede congelado.
4. Mantener el arrastre unos segundos: controles visibles. Soltar reproduciendo
   y esperar el auto-ocultamiento habitual, aproximadamente 3.5 segundos.
5. Durante el arrastre, cancelar la interaccion enviando la app al fondo o
   bloqueando el telefono. Volver y verificar que la barra vuelve a actualizar,
   sin salto tardio, controles erraticos ni reproduccion duplicada.
6. Salir de la pantalla y volver a abrir el episodio; probar nuevamente la barra
   en vertical y pantalla completa.

Detenerse aqui: esperar confirmacion y respaldo antes del modulo 1.
