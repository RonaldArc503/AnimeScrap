# Viabilidad de ocultar marcas de AnimeAV1 y JKAnime

Fecha: 21 de octubre de 2026. Análisis del código actual, sin modificar la reproducción.

Se interpreta «animeavq» como AnimeAV1, proveedor presente en el proyecto. No se encontró un proveedor llamado AnimeAVQ.

Investigación posterior de un caso concreto: [Shiotaiou, episodio 3](analisis-marca-animeav1-shiotaiou-ep3-2026-10-21.md). En HLS/Zilla se observó la marca y no se encontró una capa HTML/CSS que la dibuje; la evidencia apunta a una marca incorporada en el video, pendiente de un fotograma decodificado independientemente.

## Dictamen

Es viable ocultar una marca añadida como elemento de la página o del reproductor, siempre que la app pueda actuar en el documento que la contiene. Si la marca forma parte de los píxeles del video, CSS, JavaScript y pasar a ExoPlayer no la eliminan. No se ha identificado todavía cuál de estos casos corresponde a la marca concreta que ve el usuario.

| Origen de la marca | Viabilidad | Consecuencia |
| --- | --- | --- |
| Imagen, texto o logo superpuesto por HTML/CSS | Alta si se identifica y alcanza el elemento | Ocultación sin modificar la imagen del video |
| Elemento dentro de un iframe de otro origen | Condicionada a la integración | El script del documento principal no puede acceder libremente al DOM del iframe |
| Marca incorporada en los fotogramas | No mediante limpieza del reproductor | Hace falta una copia sin marca para conservar íntegra la imagen |
| Recorte, máscara o desenfoque de la zona | Técnicamente posible como tratamiento visual | Se pierde o altera parte de la imagen; no recupera el contenido original |

## Evidencia en la app

### 1. Existe limpieza de logos, pero no una política específica para ambas marcas

`app/src/main/java/com/example/anime/player/WebPlayerScriptProvider.java:151-159` inyecta CSS que incluye `.jw-logo`, junto a controles, títulos y otras capas. También instala un observador de cambios del documento. Es una base existente para ocultar un logo de JW Player, no una prueba de que las marcas de AnimeAV1 o JKAnime usen ese elemento.

La documentación de [JW Player sobre logos](https://docs.jwplayer.com/players/reference/logo) describe una marca superpuesta mediante una imagen externa. Ocultar controles no garantiza por sí solo ocultar todos los logos: su comportamiento depende de la configuración.

### 2. JKAnime omite esa limpieza general al finalizar la carga

`app/src/main/java/com/example/anime/player/EpisodeWebViewSetupHelper.java:187-196` aplica la limpieza general únicamente cuando la URL no se clasifica como directa de JKAnime. En la otra rama usa `injectJKAnimePopupBlockOnly`.

Ese método, en `WebPlayerScriptProvider.java:122-126`, bloquea ventanas y algunos enlaces e intenta iniciar el video; no contiene una regla específica para una marca de JKAnime. Además, el bloqueador agresivo retorna anticipadamente para estos dominios en la línea 140.

La clasificación incluye jkanime.net, jkdesu.com, jkdesa.com, jkplayers.com y playmudos.com (`EpisodeServerResolver.java:148-153`). Esto explica una posible diferencia de tratamiento entre servidores. **No confirma que la marca observada sea un elemento HTML.**

### 3. ExoPlayer ya está disponible, pero muchas reproducciones comienzan en WebView

`app/src/main/java/com/example/anime/player/EpisodePlaybackOrchestrator.java:195-234` reproduce inmediatamente en ExoPlayer las URLs reconocidas como video directo. Para otros servidores inicia WebView e intenta extraer el video en segundo plano.

La transición posterior a ExoPlayer se descarta si `playbackState.isPlaying()` ya es verdadero. Por tanto, encontrar una URL directa no garantiza que la sesión abandone WebView. Esta es una decisión existente de arranque, no un fallo demostrado por este análisis.

`EpisodePlaybackEngineCoordinator.java:274-286` conecta el reproductor nativo al medio y usa ajuste FIT. Una reproducción nativa del mismo medio evita las capas HTML de la página, pero conserva cualquier marca incorporada en el video.

### 4. AnimeAV1 obtiene servidores externos

`app/src/main/java/com/example/anime/network/AnimeAV1Scraper.java:459-490` obtiene y normaliza servidores de la página. La muestra local `scratch/ep11.html:73` contiene UPNShare, Voe, Byse y MP4Upload. El tratamiento debe depender del servidor y documento final, no únicamente del nombre AnimeAV1.

En `scratch/video_bundle.js:2` existe una opción `watermark` que se convierte en configuración `logo` de JW Player. Es evidencia de que esa muestra admite marcas superpuestas. No se verificó su procedencia actual ni su correspondencia con la marca visible del usuario; no permite clasificar todos los videos de AnimeAV1.

Las muestras locales de JKAnime usan DPlayer (`scratch_Desu.html:22`) y Video.js (`scratch_Magi.html:92-109`). Esto refuerza que no basta una regla exclusiva para `.jw-logo`. Las muestras son anteriores a este análisis y no establecen el comportamiento actual de los servidores.

## Propuesta acotada

1. Reproducir un caso con marca por cada proveedor y registrar episodio, servidor, motor activo y momento en que aparece.
2. Comparar el mismo instante del mismo medio entre WebView y reproducción directa. Si desaparece, investigar la capa de la página; si persiste en los fotogramas decodificados, tratarla como parte del video.
3. Si es una capa web, identificar su selector, documento y momento de inserción; aplicar una regla limitada al servidor. Evitar ocultar indiscriminadamente imágenes, canvas o contenedores: pueden contener video, subtítulos o elementos necesarios para iniciar la reproducción.
4. Si se estudia priorizar ExoPlayer, evaluar también el tiempo de arranque y la conservación de progreso. No cambiar globalmente la estrategia híbrida solo por una hipótesis sobre la marca.
5. Validar el resultado en dispositivo: reproducción, pausa, búsqueda temporal, pantalla completa, subtítulos, retorno desde segundo plano y cambio de servidor. Incluir marcas que aparecen con retraso.

La API [evaluateJavascript de Android](https://developer.android.com/reference/android/webkit/WebView#evaluateJavascript(java.lang.String,%20android.webkit.ValueCallback)) ejecuta código en el contexto de la página mostrada. La [política de mismo origen](https://developer.mozilla.org/en-US/docs/Web/Security/Defenses/Same-origin_policy#cross-origin_script_api_access) limita el acceso desde esta a documentos de otro origen. La inyección actual no prueba cobertura de todos los iframes ni de componentes encapsulados.

## Alcance de la verificación

- Se inspeccionaron código, layout y muestras locales. No se modificaron fuentes ni configuración de la app.
- Se consultaron documentación técnica oficial, las páginas públicas de ambos proveedores y una página de episodio de JKAnime mediante la herramienta web. Su contenido textual no permite inspeccionar la marca durante la reproducción.
- La consulta web al episodio supuesto de AnimeAV1 no devolvió contenido. Las peticiones HTTP directas desde PowerShell fallaron por resolución de nombres; no se descargaron medios ni se verificaron fotogramas.
- No se reprodujo un episodio en dispositivo, no se confirmó un selector para las marcas concretas y no se generó ni instaló un APK. No corresponde afirmar que las marcas ya se pueden quitar en ambos proveedores.

Recomendación: avanzar con ocultación selectiva únicamente tras identificar una capa superpuesta. Si la marca está incorporada en el video, buscar una fuente sin marca; evitar recorte o desenfoque automático por la pérdida visual.
