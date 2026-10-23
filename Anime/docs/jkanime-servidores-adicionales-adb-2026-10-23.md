# Servidores adicionales JKAnime y comprobación ADB

Fecha: 2026-10-23, America/El_Salvador.
Estado: implementado, compilado e instalado; recorrido físico comprobado por ADB.
Ampliación solicitada por el usuario después de la primera entrega: poder añadir
los servidores de JKAnime cuando la app ya muestra los de AnimeAV1.

## Resultado visible

- Botón **+ JKAnime** en el selector cuando los datos principales son AnimeAV1.
- La carga es voluntaria, en segundo plano, y no inicia otro vídeo ni cambia el
  servidor seleccionado. El botón muestra carga, resultado o reintento.
- Los servidores adicionales se agregan al final sin modificar el orden existente
  de AnimeAV1. Los chips distinguen **AnimeAV1 · nombre** y **JKAnime · nombre**.
- Elegir una entrada usa su fuente real durante ese intento. Es posible volver
  a un servidor original de AnimeAV1 desde la misma lista.
- La consulta adicional no marca AnimeAV1 como fallido ni invalida su caché.
- Probar una entrada adicional JKAnime no sobrescribe la preferencia guardada
  del servidor principal de AnimeAV1.

## Responsabilidades y límites de arquitectura

| Componente | Cambio |
|---|---|
| EpisodeDataLoader | Consulta adicional JKAnime, separada de la operación de respaldo que marca un fallo AV1. |
| EpisodePlaybackOrchestrator | Procedencia de cada entrada en el catálogo de la sesión, carga explícita, cancelación y selección según fuente. |
| EpisodeServerUiCoordinator | Estado del botón, notificación de entradas añadidas y protección de la preferencia principal. |
| EpisodeDataPresenter | Conexión del botón, registro del catálogo inicial y conservación de adicionales al reconstruir por idioma. |
| EpisodeUiInitializer | Vinculación de la vista nueva. |
| ServerAdapter | Etiqueta visual de fuente, sin modificar nombres de datos ni preferencias. |
| Layout/strings del episodio | Botón accesible y textos de carga/reintento. |

No se agregaron métodos, campos ni conexiones a EpisodeDetailActivity: conserva
2.073 líneas. El orquestador pasa de 488 a 587 líneas; las decisiones nuevas
pertenecen a su responsabilidad existente. No se creó un segundo orquestador ni
se agregó lógica temporal para extraerla de la Activity después.
El catálogo de procedencia es local a la sesión; no cambia Server, formatos de
caché, Room ni Firebase. Se descartan resultados al cambiar selección/catálogo
o liberar la pantalla, y se impiden solicitudes duplicadas.

No se modificaron AnimeAV1Scraper, EpisodePlaybackEngineCoordinator,
BufferOptimizer ni scripts de autoplay. La carrera WebView/Exo existente continúa;
no se anuncia aquí una corrección de las fases de arranque o buffer del plan.

## Compilación y pruebas automatizadas

Se resolvió el bloqueo de loopback usando el ajuste documentado y verificado:

```powershell
$env:JAVA_HOME='C:\Program Files\Android\Android Studio\jbr'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
$env:JAVA_TOOL_OPTIONS='-Djava.net.preferIPv4Stack=true -Djdk.net.unixdomain.tmpdir=C:\Windows\Temp'
.\gradlew.bat :app:testDebugUnitTest --tests 'com.example.anime.player.*' --tests 'com.example.anime.network.JKAnimeEpisodeServerParserTest' :app:assembleDebug --offline --no-daemon --console=plain --max-workers=2
```

Resultado: **BUILD SUCCESSFUL**. Los XML del run contienen **278 tests, cero
fallos, cero errores y cero omitidos**: suites de player y parser JKAnime.
Son los filtros de este run, no una afirmación sobre toda la suite del proyecto.
Incluyen diez casos nuevos de carga adicional: continuidad de estado AV1,
selección ida/vuelta, solicitud única, reintento, resultados de otro catálogo,
cancelación, reconstrucción de lista por idioma, siguiente intento JK y
preservación de disponibilidad/caché AV1 tanto con éxito como con fallo JK.

También compiló `:app:assembleDebugAndroidTest`. La prueba nueva
`EpisodeAdditionalServersDeviceTest` es opt-in mediante `-e livePlayback true`:
usa red y vídeo reales y puede escribir progreso normal del episodio probado.
**No se ejecutó esa instrumentación**: MIUI rechazó instalar el paquete de tests
con `INSTALL_FAILED_USER_RESTRICTED`. No se alteró la seguridad del teléfono
para sortearlo. La comprobación física siguiente se hizo con navegación ADB,
jerarquía de UI, capturas y registros, sin ese paquete.

## Instalación y trazabilidad

- Equipo: Redmi Note 9 Pro conectado mediante ADB inalámbrico.
- La app instalada ya contenía el parser JKAnime anterior; solo mostraba AV1
  por el flujo primario existente, no por ausencia del parser en la APK.
- Las firmas SHA-256 del certificado de la APK instalada y la nueva coincidieron.
- `adb install -r -t` de la app nueva terminó en **Success**. No se desinstaló ni
  se limpiaron datos, preferencias, historial o autenticación.
- Hash SHA-256 de la APK local y del `base.apk` instalado, comprobados iguales:
  `AE7A398B12E810BD692BE50ADCF17474905B602E3DA498DD768796B55421F956`.
- APK de esta comprobación: `app/build/outputs/apk/debug/app-debug.apk`.

## Recorrido físico observado

Anime: Yowaki Max Reijou nanoni, Ratsuwan Konyakusha-sama no Kake ni Notte
Shimatta, episodio 1. Se abrió desde Buscar, resultado y **Ver ahora**.

| Paso | Evidencia observada |
|---|---|
| AnimeAV1 inicial | HLS subtitulado seleccionado, imagen de vídeo real y tiempo avanzando; cinco servidores principales. |
| Pulsar + JKAnime | El contador pasó de 5 a 15, botón `JKAnime añadido`; HLS siguió seleccionado. Capturas antes/después: 01:19 y 01:37. |
| Seleccionar JKAnime · Desu (Sub) | Chip activo y rótulo Desu; log del upgrade a ExoPlayer; imagen y tiempo 02:21 -> 02:47. |
| Seleccionar JKAnime · Magi (Sub) | Rótulo y chip Magi; tras arranque/reanudación, vídeo avanzó 02:59 -> 03:13. |
| Volver a AnimeAV1 · HLS | Volvió el rótulo HLS y su chip activo; vídeo 03:27 -> 04:35. La lista conservó 15 entradas. |
| Preferencia del servidor | La lectura dirigida de nombres guardados en `video_progress` seguía mostrando HLS (Japones Subtitulado), no Desu/Magi. |
| Final de la comprobación | Vídeo pausado manualmente a las 04:37, pantalla de episodio disponible para el usuario. |

Capturas locales de evidencia (dentro de build, no recursos de producción):

- `build/jkanime-device-qa/plus-before.png` y `plus-after.png`.
- `build/jkanime-device-qa/desu.png` y `desu-later.png`.
- `build/jkanime-device-qa/magi.png` y `magi-later.png`.
- `build/jkanime-device-qa/return-av1.png` y `return-av1-later.png`.
- `build/jkanime-device-qa/final-paused.png`.

## Alcance de las conclusiones

La muestra confirma carga aditiva y reproducción de vídeo de AV1, Desu y Magi,
incluida vuelta a AV1, en este equipo, episodio y red. No demuestra reproducción
de todos los externos, estabilidad durante un episodio completo, audio por todos
los dispositivos de salida ni ausencia de fallos bajo cualquier condición.
No se hicieron cambios adicionales a buffer, bitrate o autoplay para lograrla.
El antiguo problema de identidad de variantes Desu/Magi que comparten ruta sigue
documentado en la primera entrega; esta ampliación evita sustituir la preferencia
AV1 al probar servidores JK adicionales, sin cambiar el normalizador global.

No se hicieron commits ni push. Los cambios ajenos de manga y versionCode se
mantuvieron fuera de la intervención.
