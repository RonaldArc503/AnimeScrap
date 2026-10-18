# EpisodeDetail: modulo 3 - servidores y orquestacion

Fecha: 2026-10-17
Estado: aplicado y validado por el usuario antes de comenzar el modulo 4.
Base: modulo 2 validado y punto de restauracion confirmado por el usuario.

## Resultado y propiedad

EpisodePlaybackOrchestrator concentra seleccion inicial, seleccion manual,
siguiente intento, respaldo, ordenamiento y decision al vencer el tiempo de
espera. Reutiliza EpisodeServerPriorityManager y EpisodeServerResolver; no se
creo otro coordinador equivalente.

Su tipo interno Selection sustituye cinco campos de la Activity: indice actual,
intentos, reintentos, respaldo intentado y hora de inicio. Se comparte con UI,
presentador, motor, ciclo de vida y transicion. No se mezcla con
EpisodePlaybackState ni se mantienen campos duplicados.

EpisodeServerUiCoordinator presenta resultados y conserva el acceso existente a
la preferencia de servidor exitoso. Ya no resuelve prioridades. Al fallar un
servidor conecta directamente el timeout y el orquestador.
EpisodeDataPresenter prepara los datos y delega el arbol de seleccion inicial al
orquestador. Se conserva el prefetch posterior a la seleccion.

La Activity conserva integracion Android, callbacks de motores y APIs publicas
utilizadas por el resto de la app. El listener de servidor delega al orquestador;
el callback Android de seleccion manual mantiene los resets de progreso, motor
y la ejecucion JS que ya existian.

## Reglas conservadas

- Servidor exitoso guardado por episodio antes que otras preferencias.
- HLS AV1, idioma y fallback inicial en el mismo orden y con las mismas condiciones.
- Prioridad Latino Alpha/Moon/Your/Descargar/Tera y exclusion de intentos anteriores.
- Resets y contador de reintentos, incluido el reset existente al elegir indice 0.
- Arranque WebView y extraccion en paralelo; solo mejora a nativo si aun no reproduce.
- Respaldo JKAnime una vez segun la bandera existente y posicion de recuperacion.
- Al vencer timeout nativo AV1, pasar al WebView del mismo servidor; no fallar si
  ya reproduce, el usuario pauso o la pagina cargo correctamente.
- Calculo adaptativo de timeout identico al anterior, verificado contra snapshot.
- Preferencias, claves, mensajes de UI, scripts JS, motores, red y persistencia.

No se modificaron scrapers, endpoints, Room/Firebase, Inicio, layouts ni la
observacion de onPause/onStop documentada en el modulo 2.

## Proteccion de resultados tardios

Cambio funcional acotado dentro de este modulo: se refuerza la cancelacion de
intentos, sin cambiar prioridades o demoras. Antes algunas respuestas comprobaban
solo indice o Activity activa, insuficiente si otro episodio reutilizaba indice.

- Cada seleccion renueva una generacion; release la invalida.
- Extraccion, arranque web pendiente y resultado/error de respaldo comprueban
  esa generacion antes de aplicarse. Reutilizar el mismo indice no revive un intento.
- Iniciar otro intento cancela el tiempo de espera anterior.
- El timeout tiene su propia generacion y descarta un Runnable cancelado, incluso
  si ya habia salido de la cola. Release impide nuevos tiempos de espera.
- Indice invalido, lista vacia o entrada null no inicia reproduccion ni extraccion.

La garantia automatica cubre estos caminos con token. No se afirma que todo
evento de cualquier proveedor tenga identidad: los callbacks externos de motores
conservan sus contratos y deben comprobarse en dispositivo al cambiar servidor.

## Medicion de produccion

| Archivo | Antes | Despues |
|---|---:|---:|
| EpisodeDetailActivity | 2193 | 2077 |
| EpisodePlaybackOrchestrator | 252 | 421 |
| EpisodeServerUiCoordinator | 288 | 259 |
| EpisodeDataPresenter | 242 | 195 |
| EpisodeServerTimeoutController | 102 | 114 |
| Ciclo de vida, transicion, motor y setup WebView | 1155 | 1157 |
| Total del bloque | 4232 | 4223 |

Activity: 116 lineas menos, 15 auxiliares/pasarelas retirados. Reduccion neta del
bloque: 9 lineas; el orquestador incorpora decisiones antes repartidas, Selection,
guardas y puertos de prueba. Las pruebas, documentacion y script no estan en ese
conteo. No se anuncia una reduccion masiva ni una mejora de rendimiento no medida.

## Verificacion ejecutada

- Base antes de cambiar produccion: 235 pruebas correctas.
- Compilacion Java directa de todos los componentes player y Activity correcta.
- Resultado final: 270 pruebas correctas, incluidas 35 nuevas de orquestacion,
  prioridades y timeout. Se adaptaron los tests de ciclo de vida/transicion a la
  misma Selection, conservando comprobaciones de orden de guardado y resets.
- Las pruebas nuevas ejecutan orquestador/UI reales con vistas vacias, colas
  deterministas y extraccion/respaldo simulados. No realizan red ni escriben
  preferencias de Android. El test de servidor guardado sustituye su lectura,
  no la politica de seleccion.
- Cubren indice invalido, agotamiento, idioma, preferencia guardada, fallback,
  cambio manual, fallo de extraccion, generacion con indice reutilizado, respaldo
  tardio exitoso/fallido, timeout cancelado y limpieza.
- No se genero APK, no se instalo ni se hizo commit/push.

Se agrego scripts/verify-player.ps1 para repetir esta comprobacion local sin APK.
Requiere JDK 17, SDK 36, dependencias cacheadas y clases/recursos generados existentes.
No sustituye una compilacion completa Gradle ni una validacion en Android real.

## Que revisar en dispositivo

Probar episodios de las fuentes habituales, nativo y WebView:

1. Abrir episodio: seleccion automatica habitual, idioma correcto, lista e indicador
   de servidor. Reabrir uno con servidor exitoso guardado y verificar su preferencia.
2. Elegir manualmente otro servidor. Cambiar varias veces con uno aun cargando:
   la seleccion nueva debe mantenerse aunque llegue la respuesta anterior.
3. Cambiar idioma con varios servidores disponibles: orden y recarga correctos,
   sin bucles ni audio duplicado.
4. Si un servidor falla realmente, comprobar el siguiente intento. Con AV1, probar
   el respaldo JKAnime cuando se agoten los principales, si ese escenario esta disponible.
5. Dejar cargar un servidor lento y cambiar antes de vencer su timeout. No debe
   saltar despues por un timeout viejo. Reproduciendo o pausado manualmente, no
   debe cambiar solo de servidor.
6. Cambiar de episodio mientras carga un servidor o respaldo; no debe aparecer
   el servidor/respaldo del episodio anterior. Revisar progreso y volver al anterior.
7. Salir y volver, fondo/retorno y pantalla completa: sin reproductor duplicado,
   audio residual ni controles sin responder.

No forzar fallos modificando proveedores o datos reales solo para esta prueba.
Si un escenario no esta disponible, dejarlo como validacion pendiente.

Punto de parada: esperar confirmacion y respaldo antes del modulo 4 (progreso y persistencia).
