# Auditoría de reproducción — 2 de noviembre de 2026

## Veredicto

**La reproducción tiene una base sólida, pero todavía necesita mejoras; no la calificaría como excelente.** Se comprobaron cinco defectos de coordinación y recuperación. En la release del Honor también apareció una variación importante de renderizado entre reproducciones.

**No quedó demostrada una causa única para el video entrecortado durante los primeros 30 segundos. Tampoco quedó demostrado que una caché defectuosa lo causara.** La mejora que el usuario observó al borrar **solo la caché, antes de las pruebas**, es una pista relevante; el estado anterior al borrado no estuvo disponible para compararlo.

Esta fue una auditoría: no se modificó ningún archivo de `app/src`, no se instaló otro APK y no se borraron datos ni caché. Se creó este reporte y se guardaron diagnósticos fuera del proyecto. Las reproducciones de prueba actualizaron el progreso mediante el funcionamiento normal de la app; no se hicieron seeks hacia el final, cambios de calidad ni selecciones manuales de otro servidor.

## Dispositivos y alcance

| Equipo | Sistema | Variante comprobada |
| --- | --- | --- |
| HONOR 400 P, modelo LGN-NX3, SoC SM6375 | Android 16, API 36 | Release 1.0.1, código 13, sin `DEBUGGABLE` |
| Redmi Note 9 Pro | Android 12, API 31 | Debug instalado en la entrega anterior |

La release instalada en el Honor coincide exactamente con `app/release/app-release.apk`: SHA-256 `80b14e3697813d3e133014834e46802446618f7368c4675529b6fe8c777e841a`. Las conclusiones de rendimiento de release se apoyan en ese teléfono; las mediciones debug están identificadas aparte.

Se revisaron carga/restauración, cachés, elección de servidor, WebView/ExoPlayer, autoplay, pausa/reanudación, buffering, errores, cancelación y conservación de progreso. No se auditó Inicio como pantalla independiente; únicamente se utilizó «Continuar viendo» como entrada al reproductor.

## Hallazgos de código comprobados

Las siguientes reproducciones utilizan las clases compiladas de producción y un arnés externo con una cola `Handler` determinista y objetos de prueba. Confirman las condiciones lógicas indicadas; no representan cinco reproducciones completas contra proveedores reales en la release.

### R1. Alta: una posición restaurada puede confundirse con reproducción iniciada

**Evidencia:** `WebPlaybackProbeController.java:129` acepta `playing || current > 0.1f`. El script distingue si el video está pausado, pero esta condición ignora ese resultado cuando la posición es positiva.

El arnés entregó `video,24,4,0`: posición 24 s, datos disponibles, reproducción falsa. Se ejecutó igualmente `onPlaybackStarted()`. Su callback en `EpisodeDetailActivity.java:1829` cancela el timeout y llama a `onServerLoadSuccess()`, que guarda el servidor como exitoso y puede iniciar la precarga.

**Consecuencia:** tras restaurar progreso, la app puede mostrar éxito antes de que el video avance realmente. Puede cancelar una recuperación necesaria o conservar una preferencia de servidor equivocada.

**Mejora recomendada:** confirmar avance entre muestras válidas de la misma sesión y respetar pausa/error/estado de reproducción. Tener `currentTime > 0` no debe confirmar un arranque. Esta ruta debe usar el mismo criterio que el verificador de bootstrap, que ya distingue `playing` de `ready-paused`.

### R2. Alta: un reintento nativo pendiente puede devolver el motor a una URL anterior

**Evidencia:** `EpisodeExoPlaybackController.java:211` publica una reconexión con la URL capturada. `invalidateTiming()` en la línea 317 invalida el comprobador de fin y el watchdog, pero esa reconexión no comprueba generación ni identidad del motor.

Se generó un error de A, se invalidó el intento, se configuró un motor B y después se ejecutó el callback pendiente. Se entregó la reconexión de A. `EpisodeDetailActivity.retryExoPlayback()` puede aplicar esa URL al motor actual.

**Consecuencia:** una carrera entre error y cambio de servidor puede sustituir el video recién seleccionado o reactivar trabajo de un intento abandonado.

**Mejora recomendada:** capturar identidad de motor, generación y URL del intento; verificarlas al ejecutar reconexión/fallback, incluyendo foreground y pausa manual. Invalidar también esas tareas al cambiar sesión o liberar el controlador.

### R3. Alta: cancelar la sonda web no invalida un resultado JavaScript que ya estaba en vuelo

**Evidencia:** `WebPlaybackProbeController.java:83` retira callbacks del `Handler`. El resultado de `evaluateJavascript()` no tiene una generación propia ni valida la sesión que originó la consulta.

Se despachó una sonda, se llamó a `cancelProbe()` y luego se entregó su resultado. Todavía se ejecutó `onPlaybackStarted()`.

**Consecuencia:** una respuesta del servidor anterior puede actualizar el estado o confirmar el servidor actual. Cancelar el temporizador no cancela una evaluación ya enviada.

**Mejora recomendada:** usar un identificador por ejecución de la sonda y comprobarlo tanto antes de evaluar como al recibir el resultado. Validar también WebView, intento y estado de actividad. Conservar el token de `WebJsExecutionGate`, que ya protege correctamente la liberación de su propio turno.

### R4. Media: quedan rutas de autoplay que ignoran la pausa manual

**Evidencia:** `WebPlaybackProbeController.java:192` y `:211` verifican `isPlaying()`, pero no `isUserPaused()`. El arnés comprobó envío de JavaScript de autoplay y dos eventos táctiles con `userPaused=true`.

También existen llamadas diferidas de arranque en `EpisodePlaybackEngineCoordinator.java:173` y siguientes; el callback de página terminada tiene otro intento a los 3 s en `EpisodeWebViewSetupHelper.java:223`. El verificador principal sí tiene protecciones de pausa, pero estas rutas paralelas no las comparten.

**Consecuencia:** una pausa temprana puede ser contradicha por un toque o un `play()` pendiente. Los callbacks sin identidad de intento también pueden actuar sobre otra carga del mismo WebView.

**Mejora recomendada:** centralizar las condiciones de autoplay: intento vigente, actividad visible, superficie web activa y ausencia de pausa manual. Cancelar sus tareas al cambiar motor o servidor.

### R5. Media: una reanudación web puede perderse si el turno JavaScript está ocupado

**Evidencia:** `EpisodePlaybackLifecycleCoordinator.java:164–178` programa la reanudación a los 800 ms. Si `tryAcquireToken()` devuelve cero, la línea 169 sale sin reprogramarse y sin reiniciar los monitores web.

Se simuló pausa/reanudación con el turno todavía ocupado. No se envió la evaluación de reanudación, no se reinició el monitor y no quedó otro intento pendiente.

**Consecuencia:** en esa condición el video puede permanecer pausado hasta una nueva intervención, aunque se hubiera capturado intención de seguir reproduciendo.

**Mejora recomendada:** volver a programar la reanudación dentro de un plazo acotado, conservando las comprobaciones existentes de generación, ventana, foreground y pausa manual. No saltarse la compuerta JavaScript.

## Video entrecortado al inicio: resultados

### Release en el Honor

Se tomaron capturas de unos 90 s desde «Continuar viendo» en:

- **Dragon Ball Super: Beerus, episodio 4**, con progreso mostrado inicialmente de 09:47 / 23:17.
- **Mezametara Saikyou Soubi to Uchuusenmochi Datta node…, episodio 5**, con progreso mostrado inicialmente de 03:50 / 23:40, en un proceso reiniciado sin borrar datos ni caché.
- Una reapertura del segundo episodio, con el mismo proceso y la caché conservada, durante unos 70 s.

Una captura intermedia no llegó al reproductor y se descartó. No se utiliza como prueba de reproducción ni de ausencia de lag.

| Medida de interfaz/renderizado | Beerus E4 | Uchuusen E5 | Reapertura E5 |
| --- | ---: | ---: | ---: |
| `gfxinfo`: frames tardíos | 2,20 % | 47,43 % | 37,41 % |
| P95 | 12 ms | 23 ms | 17 ms |
| P99 | 15 ms | 32 ms | 21 ms |
| P95 GPU | 4 ms | 5 ms | 13 ms |

**Estos porcentajes no son porcentajes de frames de video perdidos.** Describen la superficie/interfaz de la aplicación; no sustituyen los contadores internos del decodificador.

La creación de `EpisodeDetailActivity` duró aproximadamente **112,85 ms** en Beerus y **92,41 ms** en la segunda reproducción. No apareció en esas capturas un bloqueo del hilo principal que durara los primeros 30 s completos.

La salida de la superficie se mantuvo en promedio alrededor de **41,7–42,2 ms entre presentaciones**, compatible con contenido cercano a 24 fps. En Beerus no hubo intervalos superiores a 85 ms en las ventanas 10–30, 30–60 y 60–85 s. En Uchuusen hubo **1, 3 y 3**, respectivamente, con máximos aproximados de **201, 236 y 260 ms**. Son irregularidades de presentación; no permiten distinguir por sí solas pérdida de decodificación, repetición de imagen o composición.

En la reapertura del mismo episodio, la creación de la pantalla tardó **88,81 ms**. Hubo un intervalo superior a 85 ms en la ventana 10–30 s y dos en 30–60 s, con máximos de aproximadamente **176 y 225 ms**. La irregularidad también persistió después del arranque con la caché conservada.

**Interpretación:** sí existe margen de mejora de renderizado y una variación relevante entre casos. En estas mediciones la irregularidad no quedó concentrada exclusivamente en los primeros 30 s. Reabrir conservando la caché tampoco hizo desaparecer toda la variación. Los episodios y las escenas avanzaron, por lo que estas muestras no son una comparación causal de caché vacía contra caché llena sobre exactamente los mismos frames.

Las dos capturas de 90 s del Honor no registraron errores de captura Perfetto. La extracción final de jerarquía UI de la reapertura falló; sus capturas de pantalla, `gfxinfo` y traza se conservaron por separado. No se interpreta ese fallo de la herramienta como un fallo del reproductor.

### AV1 y scripts de arranque

En el Honor se observaron trabajadores `dav1d-worker` en el proceso de WebView: hay decodificación AV1 por software. Eso es un coste comprobado, **no una demostración de que sea la causa del síntoma**.

Como contraste, en el Redmi debug se consultaron contadores del video mediante DevTools, sin alterar el DOM ni el reproductor: HLS web, AV1 1920×1080, `Dav1dVideoDecoder`, 65 muestras con video accesible y hasta **1 630 frames contabilizados, con cero descartados informados**. Esta muestra no certifica el comportamiento de release ni todos los episodios, pero impide concluir que AV1 por software produzca necesariamente el problema.

También se encontraron tareas web de limpieza que duran aproximadamente **20 s** y **21,6 s** (`WebPlayerScriptProvider.java:157` y `:146`). Coinciden con parte del intervalo señalado por el usuario. En la captura Redmi, sin embargo, el hilo principal de JavaScript/DOM consumió alrededor del 1–2 % de un núcleo durante las ventanas observadas: **no quedó probado que esos scripts dominen el lag**. Conviene reducir recorridos repetidos y finalizar tareas de arranque tras una confirmación fiable, pero no presentarlos como causa ya demostrada.

## Hipótesis de la caché

El usuario precisó que borró **solo la caché**, antes de esta auditoría. Android distingue esa operación de borrar almacenamiento/datos: la primera elimina datos temporales y la segunda elimina todos los datos de la aplicación. Referencia: [ayuda oficial de Android](https://support.google.com/android/answer/7431795).

En el código hay varias capas distintas:

| Capa | Comportamiento observado en código | Relación con la hipótesis |
| --- | --- | --- |
| WebView | `LOAD_DEFAULT`, almacenamiento DOM habilitado | Candidata relevante para la observación del usuario; no se inspeccionó el estado privado anterior al borrado |
| Datos de episodios en memoria | TTL 6 min, LRU de 40 entradas | Reiniciar proceso descarta memoria, sin equivaler a borrar la caché web |
| Datos de episodios en disco | `SharedPreferences`, TTL 4 h, versión 2, enlaces de servidores | Son datos persistentes aparte del directorio de caché; no debe suponerse que el botón «borrar caché» los eliminó |
| Servidor exitoso y progreso | Preferencias persistentes por episodio | Pueden influir en restauración y selección, pero la observación de borrar solo caché no demuestra un fallo aquí |
| Cliente HTTP general | Caché HTTP de 20 MiB | Es distinto del cliente de medios nativo |
| Streaming nativo | Cliente de medios sin caché HTTP en disco configurada | No hay base para atribuirle automáticamente una caché local de segmentos del video |

Referencias de implementación: `EpisodeCacheManager.java:35–39`, `EpisodeWebViewSetupHelper.java:99–106`, `EpisodePlaybackStorageHelper.java:171` y `TrustAllOkHttpClient.java:48–90`. Android también documenta por separado almacenamiento persistente y directorios de caché: [almacenamiento específico de la app](https://developer.android.com/training/data-storage/app-specific).

**Resultado de comprobación:** no se reprodujo una corrupción de caché, un error de lectura ni una relación causal entre su tamaño y los tirones. No existe una captura del estado anterior a la limpieza del usuario. Las reaperturas realizadas conservaron la caché y mostraron variación de rendimiento, lo cual no basta para confirmar ni descartar un contenido temporal defectuoso anterior.

Hay una mejora de robustez razonable, independiente de esta hipótesis: ante el primer fallo real de una reproducción restaurada desde metadatos, renovar una sola vez los enlaces de ese episodio antes de agotar servidores, conservando progreso y preferencias. El TTL de cuatro horas no comprueba por sí mismo que el proveedor siga aceptando un enlace. **No se observó en estas pruebas un enlace caducado que demuestre que eso causó el lag.**

No recomiendo borrar caché en cada inicio, deshabilitarla globalmente ni pedir al usuario limpiar datos como solución permanente. Para demostrar la causa en una siguiente captura hacen falta el mismo episodio, proveedor, calidad y punto de reproducción, con estado anterior disponible y contadores de video/buffer por ventanas 0–10, 10–30 y 30–60 s. Si se vuelve a presentar, conviene capturar ese estado antes de limpiarlo.

## Qué está bien y orden de mejoras

Se mantienen protecciones valiosas: carga asíncrona con generaciones, cancelación de conexiones GET migradas, superficies creadas bajo demanda, progreso capturado con identidad de episodio, vigilancia de buffering que respeta intención nativa y adaptación de bitrate únicamente cuando hay alternativas. Las pruebas de esas áreas pasaron.

Orden recomendado, sin aplicar cambios en esta auditoría:

1. **Corregir R1–R3:** criterio único de reproducción confirmada e identidad de intento en callbacks web y reconexiones nativas.
2. **Corregir R4–R5:** proteger pausa/foreground en todas las rutas de autoplay y reintentar la reanudación si el turno JS está ocupado.
3. **Medir video en release por ventanas de tiempo:** formato/decoder, primera imagen, frames descartados, eventos de espera y buffer, usando una vía de diagnóstico acotada. Los datos actuales de la superficie no bastan para cerrar el síntoma.
4. **Ajustar el arranque según esas mediciones:** evitar limpieza DOM redundante, separar trabajos secundarios y evaluar variantes que el proveedor realmente ofrezca. No cambiar globalmente buffers, calidad o prioridades por la sola presencia de AV1.
5. **Fortalecer recuperación de metadatos y comprobar la caché temporal por separado**, sin perder historial ni sesión. Completar también la cancelación de consultas auxiliares Jsoup y el presupuesto compartido entre transiciones de motor, pendientes ya documentados.

## Validación y límites

- **297 pruebas JVM existentes aprobadas** de reproductor, video y red relevante, ejecutadas directamente con JUnit sobre las clases compiladas disponibles.
- **Cinco reproducciones adicionales del arnés externo** confirmaron R1–R5. El arnés afirma el comportamiento defectuoso actual; no significa que esos defectos estén corregidos.
- El intento de ejecutar el lote mediante Gradle se detuvo por bloqueo de `R.jar` en Windows (`Couldn't delete ... R.jar`). Se utilizó JUnit directo y no se presenta ese intento Gradle como aprobado ni como error de la app.
- No se recompiló ni instaló una corrección. Los hashes de todos los archivos de `app/src` se compararon antes y después para verificar que permanecieron iguales.
- No se verificó toda la matriz de proveedores, audio audible/sincronía A/V, redes móviles ni sesiones largas. La release del Honor no expone DevTools de WebView; los contadores internos obtenidos en debug no se atribuyen a esa release.
- Se dejó el Honor en Inicio y se retiraron los puertos y archivos temporales de diagnóstico del dispositivo que pertenecían a esta auditoría.

Evidencias, scripts, resultados de pruebas y huellas: `C:\Users\HP VICTUS\.codex\visualizations\2026\11\02\01a1999f-8353-7321-8120-3b107c4f0cf2\playback-audit`. El inventario final es `audit-validation.json`.

**Conclusión:** hay correcciones concretas necesarias. Se comprobó variación de renderizado en la release del Honor; la explicación «la caché provoca los primeros 30 segundos de lag» sigue siendo una hipótesis sin demostrar.
