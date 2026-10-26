# Continuación de fase 7 en Redmi Note 9 Pro

El usuario autorizó continuar en este equipo después de desconectarse el HONOR.
El candidato de fase 7 se instaló con firma compatible y sin borrar datos.
La comparación completó **60 pasadas**: 40 del protocolo principal y 20 de
repetición caliente con orden invertido. **Mejoró el primer desplazamiento, pero
empeoró el scroll caliente en ambos órdenes. No se aprueba la fluidez global.**

En instrumentación aprobaron tres casos sin apertura de actividades y uno se
omitió por no aplicar a API 31. Los casos de pantallas quedaron bloqueados en
`Instrumentation.startActivitySync`. No equivalen a los 27 casos completos que
aprobaron anteriormente en el HONOR.

## Equipo y candidato

| Dato | Valor |
|---|---|
| Modelo | Redmi Note 9 Pro |
| Sistema | Android 12, API 31 |
| Pantalla | 1080 × 2400 |
| Serial fijado en comandos | `adb-bb3ad80-IaIWYe._adb-tls-connect._tcp` |
| APK de fase 7, SHA-256 | `507e68d182850b4faba19c7dabaf11f7b671d8c7558126556c3a5a7b5f3ee200` |
| Certificado SHA-256 | `b79668a056d22962f92e3943051f3a59bfbc4c7d721724c13bd64dea203f4805` |
| Rotación original | 0 |

Se conservó el APK previamente instalado en `redmi/before-installed.apk`.
La firma se comprobó antes de actualizar. La navegación principal fue observada
después de arrancar el candidato. Esto no valida las cinco pestañas ni sus flujos
completos en este dispositivo.

## Intentos y límites

- El arranque del runner devolvió `INSTRUMENTATION_FAILED`; al revisar la lista
  de instrumentación, el paquete de pruebas de Anime no estaba instalado.
- Las instalaciones posteriores del APK de pruebas devolvieron
  `INSTALL_FAILED_USER_RESTRICTED: Install canceled by user`. Es el texto del
  sistema, no evidencia de que el usuario haya cancelado o estuviera usando el
  teléfono. No se alteraron las restricciones de MIUI.
- Los 27 casos completos no finalizaron en el Redmi. Tras reservar exclusivamente
  el teléfono, se reconstruyeron la app debug y su paquete de pruebas con los
  **697 archivos cuyas huellas coinciden con la validación de fase 7**. La copia
  aislada conserva los cambios de scroll del proyecto compartido. Su compilación
  aprobó en 37 segundos; el par de APK queda preservado y tiene huellas propias
  en `isolated-apk-pair.json`.
- La prueba mínima del runner aprobó. Un lote filtrado posterior terminó con
  `OK (4 tests)`: **3 aprobadas y 1 omitida por `AssumptionViolatedException`
  (`INSTRUMENTATION_STATUS_CODE: -4`)**. La omitida exige API 33 para comprobar
  `POST_NOTIFICATIONS`; el Redmi usa API 31. Las dos comprobaciones de Media3
  verifican el límite de bytes del allocator y la lectura/restauración de la
  preferencia de precarga. No reproducen vídeo ni cubren el lifecycle completo.
- El lote de pantallas se detuvo al quedar esperando el primer lanzamiento. La
  repetición enfocada registró un timeout de 45 segundos en
  `ActivityScenario.launch` → `Instrumentation.startActivitySync`; se detuvo al
  límite del host, 75 segundos. El muestreo con el depurador encontró el hilo
  principal esperando eventos y los hilos de prueba esperando el lanzamiento.
  La causa del bloqueo no quedó determinada. `Process crashed` tras detener
  deliberadamente el proceso no se usa como evidencia de un cierre en uso real.
- La comparación A/B preveía diez arranques y diez recorridos calientes por
  variante, con coordenadas adaptadas a esta pantalla: x=540, y=1800→650,
  duración 450 ms. Utilizaba la referencia optimizada original y el candidato
  benchmark; no la variante debug.
- El lote de referencia se interrumpió con `SecurityException: Injecting to
  another application requires INJECT_EVENTS permission`. Sus muestras parciales
  quedan conservadas en `interrupted-baseline-cold/`, sin consolidarlas como una
  comparación completa ni atribuirlas exclusivamente al rendimiento de la app.
  El bloque `finally` reinstaló el candidato de fase 7.

Se solicitó al usuario habilitar «Instalar vía USB» y «Depuración USB (ajustes de
seguridad)». También se confirmó que el chat «Mejora la fluidez del scroll» estaba
instalando y probando el mismo teléfono. Con autorización explícita del usuario
se coordinó su reserva; ese chat confirmó que dejó libre el Redmi y posteriormente
pasó al HONOR por indicación del usuario. Los lotes nuevos se ejecutaron con uso
exclusivo del Redmi. Los intentos cruzados no se cuentan como aprobados. Después
de esa coordinación sí funcionaron las instalaciones y los gestos ADB.

## Rendimiento en Inicio

Se usaron los mismos APK optimizados que en el HONOR: referencia original
`62d03cb38c4ff106600fcb283d5ea40d3cb20581c02267aebb8cb125a927eca6` y candidato
indicado arriba, con compilación `verify`. Son cambios acumulados de fases 1–7,
anteriores al trabajo de scroll del otro chat. No se compara debug con benchmark.

El arranque comprende proceso nuevo, espera de tres segundos, primer swipe de
450 ms y espera de dos segundos. El lote caliente precalienta tres swipes hacia
abajo y cuatro de retorno, y repite ese recorrido diez veces, reiniciando los
contadores. Las dos variantes usan las mismas coordenadas y protocolo.

| Protocolo, 10 pasadas por variante | Referencia | Candidato fase 7 |
|---|---:|---:|
| Arranque + primer swipe: cuadros con jank | 35,58 % (1.149/3.229) | 10,28 % (212/2.063) |
| Mediana P95 del mismo recorrido | 61 ms | 38 ms |
| Mediana P99 del mismo recorrido | 150 ms | 105 ms |
| Mediana primer dibujo de Splash | 338 ms | 335 ms |
| Caliente, referencia primero: cuadros con jank | 0,68 % (19/2.806) | 16,96 % (437/2.577) |
| Mediana P95 caliente | 29 ms | 30 ms |
| Mediana P99 caliente | 32 ms | 44 ms |
| Caliente, candidato primero: cuadros con jank | 8,58 % (241/2.809) | 27,28 % (705/2.584) |
| Mediana P95, orden invertido | 29,5 ms | 33 ms |
| Mediana P99, orden invertido | 32 ms | 45 ms |

El resultado adverso caliente se reproduce al invertir el orden. El segundo lote
de referencia incluye una pasada con 216 de sus 241 cuadros con jank; se conserva
y se incluye en el porcentaje, sin eliminarla como atípica. Las medianas P99 son
medianas de los percentiles de cada pasada, no un percentil global combinado.
No se mezclan estos contadores de Android 12 con los del HONOR Android 16.

Modo de pantalla observado: 60 Hz. Temperatura de batería: referencia principal
35,8→36,1 °C y candidato 36,3→36,3 °C; repetición inversa, candidato 36,0→36,1 °C
y referencia 36,1→36,2 °C. Estado térmico reportado: 0. No hubo control externo de
temperatura de CPU/GPU ni aleatorización completa. El primer dibujo de Splash no
mide tiempo hasta contenido utilizable.

Las fotos de PSS del protocolo principal fueron 297,5→214,6 MiB en arranque y
217,5→206,8 MiB en caliente. La referencia caliente de la repetición terminó en
261,9 MiB: esa variación impide presentar las fotos finales como una garantía de
memoria o una prueba de ausencia de fugas.

### Pista del renderizado y corrección siguiente

Se analizaron 1.200 registros de cuadros por variante del lote caliente principal,
una muestra de los últimos cuadros de cada pasada, con `Flags=0`. Las diferencias
de timestamps muestran:

| Intervalo, P95 de la muestra | Referencia | Candidato |
|---|---:|---:|
| `HandleInputStart` → `SyncQueued` | 2,39 ms | 2,84 ms |
| `SyncQueued` → `SyncStart` | 1,25 ms | 9,54 ms |
| `DequeueBufferDuration` | 2,53 ms | 9,64 ms |

Esto orienta el diagnóstico hacia esperas de RenderThread y buffers de pantalla;
**no demuestra qué componente ni cambio las causa**. No se atribuye a un proveedor,
a Glide o a la GPU sin una traza que lo confirme. El detalle y las cantidades
válidas por intervalo están en `raw-frame-stage-analysis.json`.

La prioridad siguiente es capturar una traza del mismo recorrido caliente,
relacionar las esperas con creación/bind de filas, imágenes, invalidaciones y
composición, y aplicar una corrección acotada a la causa. Después se debe repetir
el A/B en ambos órdenes, conservando la mejora inicial y verificando que P99 y
jank caliente no empeoren. Aumentar la velocidad del desplazamiento no valida
esa corrección. El bloqueo del runner API 31 requiere un reproductor mínimo y
diagnóstico separado.

## Navegación real del APK optimizado

Se recorrieron dos ciclos de **Inicio, Búsqueda, Calendario, Manga y Perfil** por
ADB, comprobando un control propio de cada vista y guardando capturas. Las diez
transiciones encontraron la vista esperada. Calendario mostró «Domingo (Hoy) •
26 animes» en ambos ciclos. Perfil mostró Historial=3, Favoritos=0 y Terminados=0;
se seleccionaron las tres secciones y aparecieron la lista del historial y los
dos estados vacíos correspondientes. No se añadieron ni eliminaron favoritos.

También se buscó Naruto, se abrió su detalle, se usó el diálogo de salto al
episodio 100 y se comprobó que «Ep. 100» quedó visible. Se volvió a Inicio sin
iniciar reproducción. `detail-flow.json`, `episode-jump-dialog.*` y `episode-100.*`
guardan ese recorrido.

Estos recorridos sí usan las pantallas reales; no sustituyen la instrumentación
de lifecycle, todos los estados de red, el lector completo ni login/logout.
La evidencia está en `navigation-smoke.json` y las capturas `smoke-*`.

## Correspondencia entre fuentes y APK

La comprobación `phase7/source-receipt.json` detectó fuentes modificadas y archivos
nuevos respecto de las huellas guardadas tras validar fase 7. Entre ellos están
`ScrollPhysics`, `NaturalRecyclerView`, `NaturalNestedScrollView` y cambios de
layouts. No se revirtieron ni se incorporaron a los APKs de esta validación.
Los resultados históricos del HONOR y el candidato instalado corresponden al
hash indicado arriba. **La validación de los cambios actuales corresponde a su
entrega propia y no queda acreditada por esos resultados.**

## Evidencia

Carpeta de la sesión:

`C:\Users\HP VICTUS\.codex\visualizations\2026\10\24\01a16f5d-fa71-7532-839d-47161d778530\phase7\redmi`

- `device-before.json`, `before-installed.apk`, `first-launch.xml/png`.
- `core-device-tests.log/json`: intento de arranque, no aprobado.
- `test-apk-install.log/json`: rechazo de instalación por MIUI.
- `interrupted-performance-protocol.json`, `interrupted-baseline-cold/`:
  protocolo y muestras parciales descartadas de la comparación.
- `comparison-exclusive.log`, `baseline-*/`, `final-*/`, `performance-summary.json`:
  40 pasadas completas; `reverse-warm.log`, `reverse-*/`, `reverse-protocol.json`:
  20 pasadas de repetición. Los intentos interrumpidos tienen prefijo `interrupted-`.
- `core-exclusive-tests.log`, `runner-probes.json`, `overlay-smoke.log`,
  `runner-thread-dump-socket.txt`: bloqueo de lanzamiento y diagnóstico acotado.
- `phase7-app.apk`, `phase7-tests.apk`, `isolated-apk-pair.json`, `non-ui-tests.log`:
  par debug de fuentes verificadas y tres casos aprobados más uno no aplicable.
- `installed-receipt.json`, `installed-final.apk`, `final-visible.xml/png`:
  verificación posterior de la instalación y pantalla observada.

Al cierre se volvió a extraer el APK instalado: su hash coincide con el candidato
de fase 7. Inicio quedó visible y la rotación original siguió en 0. Se detuvieron
los dos servidores de vídeo propios, verificando antes sus procesos y después
el cierre de los puertos; se retiró el reverse de pruebas del Redmi. No se enviaron
comandos al HONOR durante la continuación coordinada. `phase7/cleanup.json`
registra esa limpieza; el reverse histórico del HONOR no se volvió a comprobar.

Los [resultados del HONOR y los pendientes de fase 7](calidad-regresion-2026-10-25.md)
permanecen separados de estos intentos.
