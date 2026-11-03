# Correcciones de reproducción — 2 de noviembre de 2026

## Resultado

Se implementaron las cinco correcciones R1–R5 de la [auditoría de reproducción](auditoria-reproduccion-2026-11-02.md), con 49 pruebas de regresión nuevas. La compilación debug/release, la suite JVM y lint terminaron correctamente. Se actualizó la release del Honor mediante `adb install -r`, conservando datos y caché, y se comprobó reproducción, pausa y reanudación con un episodio real.

**Esto corrige los defectos de coordinación confirmados. No demuestra que haya desaparecido el entrecortado de los primeros 30 segundos ni que la caché fuera su causa.** El estado anterior al borrado de caché del usuario no está disponible para una comparación. No se modificaron la política de caché, los buffers, la prioridad de servidores, la calidad ni los códecs.

## Cambios por hallazgo

| Hallazgo | Corrección aplicada | Comprobación de regresión |
| --- | --- | --- |
| R1. Posición restaurada confundida con arranque | La sonda y el bootstrap requieren avance plausible entre dos muestras de la misma ejecución, con reproducción activa. Una posición positiva, congelada, pausada, terminada o un salto de restauración no confirman reproducción. La sonda de JWPlayer usa su posición real. | Posición restaurada/pausada, posición congelada sin pausa, salto de posición, búsqueda activa, avance real y reproductores alternativos. |
| R2. Reintento Exo de una sesión anterior | Los listeners y trabajos diferidos capturan generación e identidad del motor. Reintento/fallback verifican además URL vigente, foreground y pausa manual. Cambiar motor, invalidar o liberar retira las tareas propias y rechaza las ya desencoladas. | Cambio de motor/URL, callbacks ya desencolados, pausa, segundo plano, liberación y límite de reintentos. |
| R3. Resultado web recibido después de cancelar | Cada sonda tiene generación propia. Antes de evaluar y al recibir JavaScript valida la ejecución y la superficie visible; cancelar/liberar invalida los resultados en vuelo. El resultado antiguo solo puede liberar su propio token JavaScript. | Cancelación, nueva sonda, cambio de intento, respuesta tardía y conservación del token del nuevo propietario. |
| R4. Autoplay contradice una pausa | Los kicks y toques diferidos comprueban intento, superficie, foreground y pausa. El estado transitorio de arranque evita tocar un video que ya empieza a reproducirse mientras se espera confirmar avance. La intención de pausa manual se registra antes del resultado JavaScript. Se eliminó una ruta redundante de comprobación/autoplay a los 4,5 s. | Pausa temprana, arranque pendiente, segundo plano, cambio de servidor/superficie, liberación y reanudación explícita del usuario. |
| R5. Reanudación perdida por compuerta ocupada | Si el turno JavaScript está ocupado, la reanudación vuelve a intentarse cada 250 ms, dentro de un máximo de 5 s. Conserva validaciones de ciclo de vida, vista, generación e intención del usuario. Los consumidores de la compuerta usan su reloj monotónico común. | Compuerta ocupada y posterior liberación, vencimiento del plazo, cambio de servidor, nueva pausa, pausa manual durante la espera y cierre. |

Las clases principales son `WebPlaybackStartTracker`, `WebPlaybackProbeController`, `EpisodeWebViewSetupHelper`, `EpisodeExoPlaybackController`, `EpisodePlaybackLifecycleCoordinator` y `EpisodePlaybackEngineCoordinator`. Los ajustes de estado y controles evitan que las protecciones de autoplay bloqueen una reanudación solicitada por el usuario.

Los iframes opacos conservan su política de reproducción disponible pero **sin confirmar**; no se presentan como prueba de video decodificado.

## Validación automática

Comando ejecutado con Android Studio JBR y las opciones de red/temporales locales del entorno:

```text
gradlew.bat :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:assembleRelease :app:lintDebug --offline --console=plain
```

- Resultado: `BUILD SUCCESSFUL`, 2 min 19 s.
- JVM: **967 casos; 961 aprobados, 6 omitidos, 0 fallos y 0 errores**. Incluye los 49 casos nuevos de estas correcciones.
- JavaScript: **16 comprobaciones aprobadas**, ejecutando las cadenas reales de la clase de producción compilada en Node VM con DOM controlado. No equivalen a pruebas completas contra proveedores reales.
- Android en Redmi Note 9 Pro, Android 12: **6 pruebas aprobadas**, de `PlaybackPerformanceDeviceTest`, `HomeNavigationDeviceTest` y `ExtractorCancellationDeviceTest`. Comprueban superficies, eventos nativos, navegación y cancelación real de la conexión local de un extractor. Las carreras R1–R5 están cubiertas por las pruebas JVM; estas seis pruebas Android no reproducen todas esas carreras en un proveedor remoto.
- Lint debug: **0 errores, 875 advertencias** en el proyecto. No se afirma que todas sean previas, ya que no se ejecutó una comparación de lint antes/después aislada.
- `git diff --check` en código y reportes: sin errores de espacios.

## Prueba en release del Honor

Equipo: HONOR 400 P, LGN-NX3, Android 16/API 36. Entrada desde «Continuar viendo», servidor habitual HLS (Español Latino), **Mezametara Saikyou Soubi to Uchuusenmochi Datta node…, episodio 5**.

1. La carga llegó a video visible y el contador avanzó, con duración de 23:40.
2. La pausa manual mostró el icono de reproducir y posición **08:59**. Una lectura posterior conservó **08:59**.
3. Tras ir a Inicio de Android y regresar mediante Recientes, permaneció pausado en **08:59**.
4. La reanudación manual cambió al icono de pausa; la lectura posterior llegó a **09:07**.
5. Tras otra salida a segundo plano y regreso, retomó reproducción y llegó a **09:21**.
6. Se salió normalmente al Inicio de la app al terminar. El progreso se actualizó por el funcionamiento normal de la app; no se hicieron seeks ni cambios de calidad, idioma o servidor.

Las capturas de pantalla y XML corroboran posición e iconos. Las capturas en las que los controles estaban ocultos no se usan como medición de tiempo. La pausa comprobada en el teléfono ocurrió con el video ya estable; los casos de pausa durante el arranque y callbacks tardíos se comprobaron de manera determinista en la suite JVM.

## APK y evidencia

- APK corregido: `app/build/outputs/apk/release/app-release.apk`.
- SHA-256 compilado e instalado en el Honor: `6b46105f2fc8b9120f6adf17ee39f08153b1d4424b78c385b5354455cddf8729`.
- Certificado SHA-256: `3085148385dfb7450c51934534be15776515f1869ec4e7fa9e8a28629503b8ca`, coincidente con la release previa.
- Se conserva versión 1.0.1/código 13 y la instalación no es debuggable. Esta es una actualización local de prueba, sin publicación.
- El APK previo en `app/release/app-release.apk` se conserva: SHA-256 `80b14e3697813d3e133014834e46802446618f7368c4675529b6fe8c777e841a`.
- Evidencia local de esta sesión: `C:\Users\HP VICTUS\.codex\visualizations\2026\11\02\01a1999f-8353-7321-8120-3b107c4f0cf2\playback-fixes`. Incluye log de build, resultados Android/JavaScript, hashes y capturas/XML del Honor.

No se limpiaron caché ni datos de ninguno de los teléfonos. Se respetaron los cambios previos del workspace; no se creó commit ni se publicó código.

## Pendiente específico del entrecortado

No se repitió aquí una medición controlada de frames decodificados en los primeros 30 s contra la release anterior. La comprobación funcional confirma controles y continuidad de reproducción; no permite asegurar ausencia de microcortes, medir una mejora de FPS ni atribuir el problema a caché, red, WebView o decodificación AV1. El siguiente diagnóstico debe comparar el mismo episodio/servidor y las mismas condiciones, sin borrar caché antes de capturar el estado problemático.
