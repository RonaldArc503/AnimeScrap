# Sistema de Reproducción de Video Mejorado

## Descripción General

Implementación completa de un sistema de reproducción de video adaptativo con:
- **Selección automática de calidad** según tipo de conexión (WiFi, 4G, 3G)
- **Preloading inteligente** para evitar buffering
- **Interfaz de configuración** para personalización del usuario
- **Monitoreo de red** para cambio dinámico de calidad

---

## Arquitectura

```
VideoPlaybackController (Coordinador central)
    ├── VideoQualityManager (Selección de calidad)
    │   ├── Quality enum (420p, 720p, 1080p, auto)
    │   ├── Auto-detección por tipo de red
    │   └── Persistencia en SharedPreferences
    │
    ├── VideoPreloadingManager (Descarga de segmentos)
    │   ├── Descarga en background threads
    │   ├── Manejo de errores de red
    │   └── Caché local con límite configurable
    │
    ├── SettingsActivity (UI de configuración)
    │   ├── Selección de calidad (Radio buttons)
    │   ├── Toggle preload on/off
    │   └── Control de tamaño de buffer (SeekBar)
    │
    └── ExoPlayer (Motor de reproducción)
        └── Media3 library
```

---

## Componentes Implementados

### 1. VideoQualityManager.java

**Responsabilidad**: Gestión de opciones de calidad

```java
// Selecciona calidad según preferencia
VideoQualityManager.Quality quality = qualityManager.getFinalQuality();

// Auto-detecta por conexión
VideoQualityManager.Quality auto = qualityManager.detectQualityByConnection();
// WiFi → 1080p (5 Mbps)
// 4G/LTE → 720p (3 Mbps)  
// 3G → 420p (1.5 Mbps)

// Genera URL con calidad
String urlWithQuality = qualityManager.getQualityUrl(baseUrl, quality);

// Gestión de preloading
qualityManager.setPreloadEnabled(true);
qualityManager.setPreloadMB(15);  // 5-50 MB
```

**Almacenamiento** (SharedPreferences):
- `selected_quality`: "420p" | "720p" | "1080p" | "auto"
- `enable_preload`: boolean
- `preload_mb`: int (5-50)

---

### 2. VideoPreloadingManager.java

**Responsabilidad**: Descarga anticipada de video

```java
// Inicia preloading de video
preloadingManager.preloadVideo(videoUrl);

// Monitorea progreso
preloadingManager.setPreloadCallback(new VideoPreloadingManager.PreloadCallback() {
    @Override
    public void onPreloadProgress(String url, int percent) {
        // Actualizar UI con porcentaje
    }
    
    @Override
    public void onPreloadComplete(String url, String cacheFile) {
        // Video listo en caché
    }
});

// Obtiene archivo cacheado
String cachedPath = preloadingManager.getCachedVideoPath(videoUrl);

// Limpia caché
preloadingManager.clearCache(videoUrl);
preloadingManager.clearAllCache();
```

**Características**:
- Descarga en background thread
- Timeout: 10 segundos
- Chunk size: 1 MB
- Límite: configurado por usuario (5-50 MB)
- Caché en `context.getCacheDir()`

---

### 3. VideoPlaybackController.java

**Responsabilidad**: Orquestación de reproducción

```java
// Inicializar
VideoPlaybackController controller = 
    new VideoPlaybackController(context, exoPlayer);

// Reproducir video con calidad inteligente
controller.playVideo(videoUrl);

// Cambiar calidad dinámicamente durante reproducción
controller.changeQuality(VideoQualityManager.Quality.QUALITY_1080P);

// Monitoreo de eventos
controller.setPlaybackCallback(new VideoPlaybackController.PlaybackCallback() {
    @Override
    public void onQualityChanged(String quality) {
        Toast.makeText(context, "Calidad: " + quality, Toast.LENGTH_SHORT).show();
    }
    
    @Override
    public void onPreloadProgress(int percent) {
        progressBar.setProgress(percent);
    }
});

// Limpiar recursos
controller.stop();
```

**Flujo de Reproducción**:
1. Usuario abre video → `playVideo(url)`
2. Detecta conexión actual (WiFi/4G/3G)
3. Auto-selecciona calidad apropiada
4. Inicia ExoPlayer con URL de calidad seleccionada
5. Comienza preloading en background
6. Monitorea cambios de red cada 10s
7. Ajusta calidad automáticamente si es necesario

---

### 4. SettingsActivity.java

**Responsabilidad**: Interfaz de configuración para usuario

**Funcionalidades**:
- Muestra conexión actual (WiFi, Celular, etc)
- Radio buttons para 4 opciones de calidad
- Información de bitrate requerido
- Toggle para habilitar/deshabilitar preloading
- SeekBar (5-50 MB) para tamaño de buffer
- Muestra calidad automática detectada cuando selecciona "Auto"

**Layout**: `activity_settings.xml`
- ScrollView para múltiples opciones
- CardView dark theme
- Colores personalizados (accent, primary, secondary)

---

## Integración en PlayerActivity

### Paso 1: Agregar imports

```java
import com.example.anime.video.VideoPlaybackController;
import androidx.media3.exoplayer.ExoPlayer;
```

### Paso 2: En onCreate()

```java
private VideoPlaybackController playbackController;
private ExoPlayer exoPlayer;

@Override
protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    
    // (Código existente)
    
    // Inicializar ExoPlayer
    exoPlayer = new ExoPlayer.Builder(this).build();
    playerView.setPlayer(exoPlayer);
    
    // Inicializar controlador
    playbackController = new VideoPlaybackController(this, exoPlayer);
    
    // Obtener URL del video
    String videoUrl = getIntent().getStringExtra("video_url");
    
    // Reproducir con sistema inteligente
    playbackController.playVideo(videoUrl);
    
    // Configurar callbacks
    playbackController.setPlaybackCallback(new VideoPlaybackController.PlaybackCallback() {
        @Override
        public void onQualityChanged(String quality) {
            Log.d("Player", "Calidad: " + quality);
        }
        
        @Override
        public void onPreloadProgress(int percentComplete) {
            bufferProgressBar.setProgress(percentComplete);
        }
        
        @Override
        public void onPlaybackError(String errorMessage) {
            Log.e("Player", "Error: " + errorMessage);
        }
    });
}
```

### Paso 3: En onDestroy()

```java
@Override
protected void onDestroy() {
    super.onDestroy();
    
    if (playbackController != null) {
        playbackController.stop();
    }
    
    if (exoPlayer != null) {
        exoPlayer.release();
    }
}
```

---

## Menú de Configuración

### Agregar opción en MainActivity

```java
@Override
public boolean onCreateOptionsMenu(Menu menu) {
    getMenuInflater().inflate(R.menu.main_menu, menu);
    return true;
}

@Override
public boolean onOptionsItemSelected(MenuItem item) {
    if (item.getItemId() == R.id.menu_settings) {
        Intent intent = new Intent(this, SettingsActivity.class);
        startActivity(intent);
        return true;
    }
    return super.onOptionsItemSelected(item);
}
```

### Agregar en menu/main_menu.xml

```xml
<menu xmlns:android="http://schemas.android.com/apk/res/android">
    <item
        android:id="@+id/menu_settings"
        android:icon="@drawable/ic_settings"
        android:title="Configuración de Video"
        app:showAsAction="never" />
</menu>
```

---

## Flujo de Experiencia del Usuario

### Escenario 1: Usuario en WiFi

1. Abre un video
2. Sistema detecta "WiFi"
3. Automáticamente selecciona 1080p (5 Mbps)
4. Video se precarga sin esperado del usuario
5. Reproducción fluida sin buffering

### Escenario 2: Usuario en 4G móvil

1. Abre un video
2. Sistema detecta "4G/LTE"
3. Automáticamente selecciona 720p (3 Mbps)
4. Video se precarga optimizado para móvil
5. Reproducción fluida incluso en movimiento

### Escenario 3: Usuario cambia a conexión lenta

1. Sistema está reproduciendo a 720p
2. Conexión cambia a 3G (monitoreo cada 10s)
3. Sistema detecta cambio de red
4. Automáticamente cambia a 420p
5. Evita buffering y pauses

### Escenario 4: Usuario personaliza en Settings

1. Abre Configuración de Video
2. Ve su conexión actual: "WiFi"
3. Selecciona manualmente "720p" (aunque podría 1080p)
4. Ajusta preload a 20 MB
5. Guarda preferencias
6. Próximos videos usan 720p con 20 MB de buffer

---

## Optimizaciones Implementadas

1. **Background Threads**: Preloading no bloquea UI
2. **Connection Pooling**: OkHttpClientInstance reutiliza conexiones
3. **Caché inteligente**: Solo mantiene buffer necesario
4. **Network Monitoring**: Detecta cambios cada 10s
5. **SharedPreferences**: Persistencia de preferencias del usuario
6. **Error Handling**: Continúa reproducción aunque falle preload
7. **Memory Efficient**: Limpia caché al cambiar video

---

## Configuración en build.gradle

Se requiere Media3 (ExoPlayer):

```gradle
dependencies {
    // ExoPlayer / Media3
    implementation 'androidx.media3:media3-exoplayer:1.1.1'
    implementation 'androidx.media3:media3-ui:1.1.1'
    implementation 'androidx.media3:media3-common:1.1.1'
}
```

---

## Pruebas Recomendadas

1. **Test en WiFi**: Verificar 1080p
2. **Test en 4G**: Verificar 720p
3. **Test cambio de red**: Pasar WiFi → 3G
4. **Test Settings**: Cambiar opciones y verificar persistencia
5. **Test preload**: Verificar progreso en múltiples videos
6. **Test memoria**: Profiler durante reproducción larga

---

## Futuras Mejoras

- [ ] Cache persistente (Room DB) para sesión
- [ ] Estadísticas de calidad vs velocidad
- [ ] Recolección de feedback de buffering
- [ ] Ajuste inteligente basado en historial
- [ ] Sincronización entre dispositivos
- [ ] Compresión de caché para ahorrar espacio

