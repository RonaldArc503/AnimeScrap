# Notificaciones de episodios — 27 de octubre de 2026

## Resultado

Se instaló y validó una compilación **debug** en el Redmi Note 9 Pro (Android 12), conservando
la sesión y los datos. El backend independiente está desplegado en el proyecto existente
AnimeRX de Supabase, función `animerx-episode-push`, versión 3. El cron
`animerx-episode-push` está activo cada cinco minutos. Se registró un dispositivo con
18 animes en seguimiento. No se publicó un APK de distribución ni se hizo commit/push.

## Correcciones

- `MainActivity.switchToFragment` reconoce la selección ya programada, aunque su transacción
  todavía esté pendiente. Evita la doble incorporación de `HomeFragment` que cerraba la app
  al entrar desde una notificación sin una actividad existente.
- `EpisodeNotificationStore` comparte la deduplicación entre detección local y FCM. Persiste
  avisos pendientes antes de publicar y marca `notified_*` solo después de una publicación
  permitida. Comprueba permiso, preferencia y canal de notificación.
- `EpisodePushRegistrationWorker` registra el token y el estado de seguimiento mediante un
  token Firebase de la sesión, con reintentos y actualización por cambios relevantes.
- `EpisodeMessagingService` recibe mensajes de datos de prioridad alta, verifica la cuenta
  actual y publica sin necesitar una actividad ni hacer scraping antes del aviso.
- Durante la validación se encontró un bloqueo real de Room 2.6: la inicialización perezosa
  de una sentencia compartida de `SyncQueue` esperaba una conexión cuyo propietario esperaba
  el mismo monitor. Las entradas de inserción y eliminación afectadas ahora adquieren la
  transacción antes de acceder a la sentencia. No cambió el esquema de Room.

## Backend y privacidad

Código, despliegue y operación: `backend/episode-push/README.md`.
Los tokens y las suscripciones viven bajo `adminRuntime/episodePush/devices`, ruta privada
bajo las reglas ya desplegadas; no se modificaron las reglas ni el flujo de registro de cuentas.
Se reutilizó la credencial Admin existente en Vault, sin incluirla en la app. El cron usa un
secreto independiente accesible solo al rol de servicio. Las comprobaciones de permisos y
los asesores de seguridad de Supabase no detectaron acceso público al secreto ni avisos nuevos.

El servidor agrupa consultas por fuente, revisa enlaces reales a episodios y rota consultas
de detalle. No usa el total anunciado de una temporada como prueba de estreno. Cada dispositivo
comienza en su último episodio conocido, evitando avisos masivos de episodios antiguos.
Se guarda el máximo enviado tras aceptación por FCM; un error de envío conserva el reintento.

## Verificación

- JVM: **839 casos totales, 833 ejecutados, 6 omitidos; cero fallos/errores**.
- Deno: cinco pruebas de política y parsing aprobadas; comprobación de tipos aprobada.
- Compilación debug e instrumentación: aprobadas. Lint: cero errores (advertencias existentes).
- Redmi: apertura fría y caliente desde el intent de notificación; publicación denegada,
  conservación del pendiente, reintento y deduplicación; concurrencia inicial de la cola.
- FCM: con `pidof com.example.anime` vacío y `stopped=false`, un envío QA de Admin SDK
  inició el proceso en segundo plano y publicó la notificación 1004. Se usaron identificadores
  QA independientes, sin modificar episodios reales ni marcas de progreso.
- Toque real: se expandió la bandeja, se localizó el título en la jerarquía de Android y se
  tocó su centro mediante ADB. La actividad reanudada fue `com.example.anime/.MainActivity`.
  Los escenarios de navegación instrumentados también confirmaron una sola instancia de Inicio.
- Cron real: primera ejecución a las **19:25 de El Salvador**, con HTTP 200;
  un dispositivo, nueve páginas de fuente consultadas y 72 entradas de episodios observadas.
  No había novedades posteriores a las bases registradas: cero avisos de estreno enviados.
- Registro sin autenticación: HTTP 401; poll sin secreto: HTTP 403.

## Límites observados

La revisión no equivale a entrega instantánea: intervalo de cinco minutos, disponibilidad de
las fuentes, conectividad y restricciones de Android/FCM afectan el tiempo. En la prueba,
JKAnime no respondió en un intento y quedó bajo espera exponencial; AnimeAV1 sí proporcionó
entradas. La espera puede retrasar animes que solo tengan una fuente temporalmente inaccesible.
No se intentó sortear protecciones de las fuentes. La aceptación por FCM no garantiza recepción.

La app necesita abrirse con sesión y permiso de notificaciones al menos una vez después de
instalar esta versión. Quitar su tarea de recientes es distinto de **Forzar detención** desde
Ajustes; este último caso requiere volver a abrirla. La evidencia cubre este Redmi, no todos
los fabricantes ni un estreno futuro real ocurrido durante una prueba prolongada.
