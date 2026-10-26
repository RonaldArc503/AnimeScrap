# Desplazamiento natural — 25 de octubre de 2026

## Análisis de la implementación

- Inicio y detalle de anime ya utilizan listas reciclables. No se encontró una
  configuración global de fricción excesiva ni un multiplicador que ralentice
  sus gestos. Las cargas y mejoras de rendimiento anteriores se conservan.
- Se mezclaban `RecyclerView`, `ScrollView` de plataforma y `NestedScrollView`.
  Sus motores mantenían la fricción predeterminada. `ViewPager2` utiliza además
  un umbral de arrastre mayor que una lista normal.
- El detalle de manga incluía una lista vertical de capítulos `wrap_content`,
  sin nested scrolling, dentro de un `NestedScrollView`. El contenedor exterior
  podía medir y materializar todos los capítulos, anulando el reciclaje efectivo.
- Calendario y lector tienen gestos propios en los extremos; el lector también
  tiene zoom, cambio de capítulo y dirección RTL. No se sustituyeron esos gestores.

## Cambios

`ScrollPhysics` concentra la calibración: **0,80 veces la fricción de Android**.
Se conserva la velocidad medida al levantar el dedo, la curva spline de Android, el
seguimiento 1:1 durante el arrastre y los límites mínimo/máximo de fling. La calibración prolonga juntos el recorrido y el tiempo de frenado en aproximadamente
un 18 % respecto al recorrido nativo del equipo. No es una medición de FPS ni
una comparación con Max.

- Los 25 `RecyclerView` declarados en layouts y las filas de Inicio creadas en
  código utilizan `NaturalRecyclerView`: Inicio, búsqueda, géneros, perfil,
  calendario, servidores, manga, lector y listas de diálogos. Las listas que no
  desplazan contenido siguen delegando el movimiento a su contenedor.
- Los nueve contenedores verticales restantes utilizan
  `NaturalNestedScrollView`: Manga, ajustes, login, episodio, documentos legales,
  estados de acceso/actualización/mantenimiento y configuración de vídeo.
  Se adaptaron los tipos de login y episodio a AndroidX.
- Los tres `ViewPager2` usan el umbral táctil normal de Android mediante una API
  pública. Conservan su ajuste por página, duración de animaciones, navegación,
  dirección de lectura y controles de reproducción automática del carrusel.
- El detalle de manga pasa a una sola lista con `ConcatAdapter`: filas de
  presentación retenidas y capítulos reciclables. Conserva el adaptador de
  capítulos, sus identidades/clics, favoritos, sinopsis, estados de carga y barra
  colapsable. El inset inferior pertenece al viewport.
- Las filas horizontales de manga desactivan el `ItemAnimator` de cambios de
  datos para evitar transiciones de rebind innecesarias durante la navegación.

Las dos tiras horizontales cortas de chips (`HorizontalScrollView`) conservan
su comportamiento de plataforma. Los paginadores conservan el frenado propio del
ajuste por página. No se aceleraron animaciones, no se multiplicaron velocidades,
no se redujo el umbral por debajo del normal de Android y no se alteraron los
gestos de brillo/volumen/seek del reproductor ni los del zoom del lector.

## Compatibilidad del ajuste de fricción

AndroidX no ofrece un setter público de fricción en estos componentes:

- El ajuste directo mediante `setFriction` no cambió el recorrido en el HONOR
  probado: 1.086 px antes y después. Por ello no se considera suficiente que el
  setter acepte el valor. La entrega final calibra un `NaturalOverScroller` a
  partir del recorrido que calcula el motor del propio dispositivo para la
  velocidad recibida; prolonga distancia y duración juntas y utiliza la spline
  de Android. Mantiene el driver de cuadros de AndroidX, la cancelación al tocar,
  los límites, el prefetch y los callbacks. No añade otro bucle de movimiento.
- La spline y su derivada están en `FlingProfile`, con pruebas JVM de continuidad,
  desaceleración, velocidad inicial, signos y saturación. `getCurrVelocity` sigue
  la derivada durante el movimiento para que los efectos de borde reciban la
  velocidad restante. Los smooth-scrolls habituales conservan curva y duración.
- `ScrollFrictionCompat`, dentro del paquete de RecyclerView, es un puente pequeño
  comprobado por compilación contra la dependencia fijada en **1.3.2**. También
  restablece la configuración después de un smooth-scroll con interpolador propio.
  Se ejecuta después de los filtros de velocidad y del veto del padre. Un
  `OnFlingListener` conserva su motor de respaldo sin modificar.
- `NaturalNestedScrollView` instala el motor una vez en el campo `mScroller` de
  **AndroidX**, con reflexión acotada y una regla R8 que conserva ese campo.
  No accede a APIs ocultas del framework. Si una actualización incompatible impide
  localizarlo, conserva el desplazamiento nativo y registra la ausencia del ajuste.
  Se comprobó también la presencia y nombre del campo en el DEX optimizado.

Al actualizar RecyclerView o AndroidX Core hay que repetir las pruebas físicas y
la compilación optimizada. No se debe sustituir esta comprobación por una
supresión de errores ni por una suposición de compatibilidad.

## Validación local

- Debug, APK de pruebas y variante optimizada `benchmark`: compilados.
- JVM: **774 pruebas, 93 suites, cero fallos/errores**.
- Lint debug: **cero errores**, 839 advertencias que siguen en el informe.
- `git diff --check`: aprobado. Los cambios preexistentes del repositorio se
  conservaron; existe una copia previa y un diff exclusivo de esta entrega.

La suite `ScrollPhysicsDeviceTest` comprueba la velocidad de salida y distancia
en ambos ejes, la fricción de contenedores anidados, el retorno tras un
smooth-scroll, límites de velocidad, veto del padre, ajuste por páginas,
respuesta antes de levantar el dedo, seguimiento 1:1, cancelación de inercia al
tocar, pull-to-refresh, inflación de pantallas y reciclaje con 5.000 capítulos.

**HONOR LGN-NX3, Android 16, 720 × 1610: 20 pruebas aprobadas.** Son doce
casos nuevos de scroll más ocho de regresión de tarjetas de perfil, ajustes,
reciclaje de episodios y seguridad del lector de manga. Incluyen persistencia de
ajustes, salto/recreación/clic de episodios, imágenes largas, lectura RTL y
suspensión de Manga al ocultarse.

Para una velocidad de entrada de **3.600 px/s**, se midió:

| Motor | Recorrido nativo | Recorrido ajustado | Cambio |
|---|---:|---:|---:|
| RecyclerView vertical | 1.086 px | 1.280 px | +17,86 % |
| RecyclerView horizontal | 718 px | 846 px | +17,83 % |
| NestedScrollView | 1.086 px | 1.280 px | +17,86 % |

La prueba comprueba también cuadros reales del fling hasta alcanzar su destino,
la reducción de velocidad durante el movimiento y la parada al tocar. Otra
compara la curva y duración de un smooth-scroll habitual contra la plataforma.
La velocidad objetivo es la entrada medida, no un getter particular del OEM:
en este equipo el motor nativo declara 5.400 px/s al arrancar un fling vertical
con entrada de 3.600 px/s. El motor ajustado conserva los 3.600 px/s de entrada;
la derivada inicial de la spline se valida además con pruebas matemáticas.

La variante optimizada `benchmark`, sin debuggable, quedó instalada mediante
actualización compatible. Se verificó su SHA-256 contra el APK local y se abrió
Login; el cambio a Registro, desplazamiento y regreso se comprobaron sobre esa
compilación. No se inició sesión ni se creó una cuenta. Se dejó Login visible.
No se hizo commit, push ni publicación.

Los primeros intentos del Redmi se cruzaron con instalaciones de otra auditoría
(un runner sin `androidx.tracing.Trace` y una ejecución interrumpida). Se excluyen.
En el HONOR también se conservan los intentos diagnósticos: dos defectos del host
de pruebas corregidos y el ajuste inicial por setter que no produjo el cambio
medido. La aprobación corresponde a `honor-final-regression.log`, con
`OK (20 tests)`, y al candidato optimizado identificado abajo.

Esto no demuestra equivalencia táctil con Max ni elimina la necesidad de medir
cuadros con contenido real, imágenes frías y distintos dispositivos.

## Evidencia

`C:\Users\HP VICTUS\.codex\visualizations\2026\10\25\01a174a5-5af3-7d02-836d-d9adeada55b8\scroll`

Incluye `before/`, `before-installed.apk`, `session-changes.diff`,
`local-validation.json`, `honor-final-regression.log`,
`honor-installed-receipt.json`, evidencia de UI y logs de compilación y de los
intentos diagnósticos. `before-installed.apk` pertenece al Redmi inicial, no es
la referencia física del HONOR: las comparaciones usan componentes nativos y
ajustados con el mismo conjunto controlado de filas.

APK optimizado instalado, SHA-256:
`f5bd6a76e8da93037f3a32c6b3cdcfc91d2bae8b980ecb0106ee11287b7b3c5b`.

Los resultados de física y reciclaje no sustituyen un perfil de cuadros de toda
la aplicación autenticada con red e imágenes reales. Esa comparación completa,
los dispositivos adicionales y la valoración táctil frente a Max quedan fuera
de lo demostrado por esta suite.

Referencias de implementación: [OverScroller.setFriction](https://developer.android.com/reference/android/widget/OverScroller#setFriction(float))
y [motor spline de Android](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/widget/OverScroller.java).
