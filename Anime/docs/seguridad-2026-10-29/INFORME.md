# Auditoría de seguridad de Anime / Otaku Verso

Fecha: 29 de octubre de 2026, America/El_Salvador.

## Resultado

**La protección actual es insuficiente frente a programas externos. Hay dos fallos críticos en las reglas de Firestore desplegadas.** No hace falta modificar el APK ni obtener una sesión para aprovechar los permisos de datos que se describen abajo.

Se verificaron las reglas reales del proyecto `animelatinorc`, lecturas mínimas en producción, el código Android, la firma del APK release disponible y las dos funciones desplegadas en Supabase AnimeRX. Las escrituras y borrados se reprodujeron únicamente en un emulador local con una copia de las reglas desplegadas. No se cambiaron datos, configuración ni servicios de producción.

## Hallazgos prioritarios

| ID | Gravedad | Hallazgo | Evidencia |
| --- | --- | --- | --- |
| S01 | Crítica | Acceso a datos de otros usuarios sin verificar identidad o propiedad | Reglas desplegadas y GET anónimo HTTP 200; modificación/borrado reproducidos localmente |
| S02 | Crítica | Catálogos, calendario, feedback y nuevas colecciones abiertos a escritura/borrado | Regla general desplegada; operaciones reproducidas localmente |
| S03 | Alta, condicionada al acceso al repositorio y contraseña | Claves privadas de firma incluidas en Git; `key0` corresponde al APK release revisado | Git, keytool y apksigner |
| S04 | Alta para la integridad del tráfico de reproducción | Validación TLS desactivada en el cliente multimedia | Código utilizado por el reproductor |
| S05 | Media; agrava S01/S02 | Sin integración de App Check ni comprobación de integridad del cliente en servicios propios | Código, funciones desplegadas y respuesta de la API de App Check |
| S06 | Media | Base local sin cifrado adicional y backups sin exclusiones | Room, manifiesto y XML de backup |
| S07 | Media | Protección incompleta contra abuso de endpoints públicos | Código desplegado de registro y notificaciones |

### S01. Los datos privados no están ligados al solicitante

En `firestore-desplegado.rules:25`, la condición de `/users/{uid}/{document=**}` solamente consulta si **el UID de destino** está baneado:

```text
!exists(adminModeration/{uid}) || banned_del_destino != true
```

Faltan `request.auth != null` y `request.auth.uid == uid`. La misma condición permite lectura y escritura. Un tercero que conozca un UID puede leer o modificar el perfil y los documentos bajo sus subcolecciones, incluyendo favoritos, historial, episodios vistos y progreso. También puede crear documentos bajo un UID inventado. Conocer un UID no debe funcionar como autorización.

La regla bloquea cambios al destino baneado, pero una identidad baneada puede modificar los datos de un destino no baneado. Desactivar la cuenta en Firebase Auth o cerrar sesión en la interfaz no corrige este permiso.

Prueba mínima en producción: un perfil existente y las rutas de favoritos e historial devolvieron HTTP 200 sin cabecera de autorización. Se pidió una proyección de un campo inexistente para no recuperar los valores personales. No se imprimieron UIDs ni contenido del perfil. El listado anónimo global de `users` devolvió 403: esto **no** impide la lectura directa por UID ni el acceso a sus subcolecciones.

Corrección: exigir identidad, igualdad del UID de la ruta y del token, y estado de moderación/admisión permitido en el servidor. Validar campos, tipos y tamaños por documento; impedir que un usuario cambie datos administrativos. Añadir pruebas de cuenta A contra cuenta B, anónimo, cuenta baneada y cuenta eliminada.

### S02. La regla general autoriza datos globales y feedback

En `firestore-desplegado.rules:31`, cualquier colección fuera de `adminConfig`, `adminRuntime`, `adminAdmissions`, `adminModeration` y `users` admite `read, write` sin autenticación.

Esto alcanza `catalogo_audio`, `catalogo_metadata`, `global_catalog`, `appFeedback`, `appFeedbackState` y cualquier colección futura que no esté en esa lista. Un cliente externo puede fabricar o borrar metadatos compartidos, alterar calendario y estados de actualización de la caché, falsificar reportes y modificar sus campos administrativos. El efecto alcanza a otras instalaciones que consuman esos datos y puede provocar costes y pérdida de disponibilidad.

Las validaciones de `FirestoreService`, `CatalogAudioMerge` y `FirebaseScheduleService` funcionan en el APK oficial, pero un programa externo no está obligado a ejecutarlas. Las transacciones evitan ciertos conflictos; no autorizan al solicitante. Un hash calculable por el propio cliente tampoco prueba que un calendario procede de una fuente confiable.

Producción: las lecturas anónimas con proyección mínima de los tres catálogos devolvieron HTTP 200. La lectura pública de un catálogo puede ser intencional; el fallo es que la misma regla permite escritura y borrado arbitrarios. Se verificaron esas operaciones localmente, sin escrituras reales en la nube.

Existe una versión local más reciente de reglas en el panel con una cláusula específica para `appFeedback`; **no corresponde a la versión desplegada** comprobada. Además, `appFeedbackState` necesita su propio control.

Corrección: sustituir la autorización general por denegación por defecto y permisos explícitos. Los datos compartidos deberían publicarse mediante un backend de confianza; si se necesitan descubrimientos de clientes, recibirlos en una cola separada, validarlos y promoverlos desde el servidor. Asegurar feedback por propietario, campos permitidos, estado inicial fijo, límites de tamaño y frecuencia. Coordinar este cambio con el calendario y el catálogo actuales, que escriben directamente desde Android.

### S03. Claves privadas de firma dentro de Git

`git ls-files` incluye `key0` y `key-animerx`; el historial los sitúa en el commit `375e6ca`. Las exclusiones actuales de `.gitignore` no eliminan archivos ya rastreados ni versiones anteriores.

`keystore.properties`, excluido actualmente de Git, selecciona `key0`. Se abrió el almacén con la configuración local sin copiar ni publicar sus contraseñas: contiene una entrada de clave privada. Su certificado SHA-256 coincide con el firmante de `app/release/app-release.apk`:

```text
3085148385dfb7450c51934534be15776515f1869ec4e7fa9e8a28629503b8ca
```

El APK verificó correctamente su firma v2. Si un tercero obtiene el almacén y la contraseña, podría firmar versiones alteradas con la identidad de esa app. No se ha probado que el repositorio sea público, que haya una filtración o que otra persona conozca la contraseña. Tampoco se ha demostrado que `key-animerx` contenga el mismo certificado.

Corrección: sacar los almacenes del seguimiento y de futuros paquetes; revisar remotos, historial y accesos para decidir si hay que tratarlos como comprometidos. Custodiar firma fuera del repositorio. Si hace falta rotación, planificarla según distribución y compatibilidad de actualizaciones; cambiar una clave a ciegas puede impedir actualizar instalaciones existentes.

### S04. El reproductor confía en cualquier certificado

`TrustAllOkHttpClient.java:111-123` implementa una comprobación vacía del certificado y un `HostnameVerifier` que siempre devuelve `true`. `EpisodeMediaSourceHelper` usa ese cliente. Una red o intermediario malicioso puede suplantar el servidor multimedia e introducir respuestas alteradas. Esto no demuestra ejecución de código ni robo de contraseñas.

El cliente general `build()` de esa misma clase sí usa validación estándar; el problema confirmado está en `buildMediaClient()`. El registro y el actualizador también usan clientes separados con TLS normal.

Además, `AndroidManifest.xml` permite HTTP globalmente y el WebView permite contenido mixto. Su interfaz JavaScript expone un cambio de estado de reproducción; no se observó en ella un método que dé acceso directo a la DB. No se afirma una toma completa de la app por esa interfaz.

Corrección: restaurar validación TLS y de hostname del cliente multimedia. Limitar excepciones de HTTP a necesidades concretas y revisadas; reducir contenido mixto y permisos del WebView. El uso de servidores incompatibles con TLS válido debe resolverse por fuente, evitando un cliente universalmente permisivo.

### S05. Un APK alterado no encuentra una barrera de autenticidad

No se encontró SDK/inicialización de Firebase App Check ni Play Integrity, ni verificación de tokens App Check en las funciones propias revisadas. La API de App Check respondió `SERVICE_DISABLED` para el proyecto; no se habilitó durante la auditoría. Las lecturas anónimas exitosas también muestran que no se exige App Check para esas rutas.

R8/minificación está activado para release, pero dificulta el análisis sin impedir cambios al APK. Las decisiones locales de sesión, mantenimiento, moderación y validación de campos se pueden alterar mediante instrumentación, root o reempaquetado. El servidor debe decidir qué operaciones permite aunque el cliente mienta.

Corrección: primero resolver autorización y validación de datos; después incorporar App Check/Play Integrity y exigirlo en los recursos apropiados. Planificar las opciones de distribución fuera de Play y el despliegue gradual para no bloquear instalaciones legítimas. La atestación complementa las reglas; no las sustituye ni garantiza invulnerabilidad.

### S06. Manipulación local, copias y sincronización

La base `anime_app_v2.db` se crea mediante Room estándar, sin una fábrica de cifrado adicional. Se usan preferencias `MODE_PRIVATE`. `allowBackup=true` y los dos XML de extracción/backup mantienen plantillas sin exclusiones explícitas. Android aplica su sandbox y protecciones de almacenamiento/backup; esta configuración **no** significa que cualquier app normal pueda abrir la DB ni que `adb backup` permita extraerla en cualquier Android moderno.

Con root, instrumentación del proceso o control de una copia/restauración permitida, se pueden cambiar valores locales. La cola de sincronización puede convertir valores locales alterados en escrituras del usuario actual; el servidor tiene que validar esos valores. Cifrar con una clave accesible al propio proceso no impide que un atacante con control del proceso manipule operaciones.

Corrección: definir exclusiones de backups y transferencias para estado de sesión, moderación, cola y cachés según necesidad; valorar cifrado para confidencialidad frente a extracción y nunca como autorización. Tratar datos sincronizados como entrada no confiable. Revisar migración/restauración y separación entre cuentas.

### S07. Abuso de servicios públicos

La función de registro desplegada v2 limita intentos a 20 por minuto por dirección IP, valida datos y reserva cupos transaccionalmente. Aun así, acepta un `authPassword` hexadecimal de cliente, no prueba posesión del correo en esa ruta y no exige atestación o desafío contra automatización. El límite por IP no limita por sí solo redes distribuidas ni asegura calidad de las cuentas. No se realizó una prueba de agotamiento de cupos.

La función de notificaciones desplegada v3 verifica el token Firebase con revocación, consulta moderación, limita cuerpo/suscripciones y restringe hosts de fuentes. No tiene un límite explícito de altas/actualizaciones por cuenta ni número de dispositivos por UID. `MAX_DEVICES=250` limita la página procesada por el cron, no la cantidad que se puede registrar. Con una cuenta válida, tokens de formato aceptado podrían generar registros y trabajo inútil. No se ejecutó carga ni spam para probarlo.

Corrección: límites de frecuencia y dispositivos por UID, limpieza y cuotas, controles de automatización en registro y una política de verificación del correo. Mantener logs sin credenciales y alertas por cambios/consumo anómalos.

## Controles que sí se verificaron

- El actualizador exige HTTPS y hosts concretos, controla redirecciones, tamaño y SHA-256, comprueba paquete/versión y compara el certificado con el de la app instalada. La firma del APK release disponible es válida.
- Firebase Auth tiene `disabledUserSignup=true`; el alta pública directa está deshabilitada. El gateway decide admisión en servidor, valida tokens Google y no permite que el cliente cambie las colecciones administrativas mediante las reglas revisadas.
- Pruebas negativas reales: push sin sesión 401, ejecución de poll sin clave 403, bootstrap sin administrador 401, registro con entrada inválida 400. Estas peticiones terminan antes de crear/modificar datos.
- Supabase: el advisor de seguridad no devolvió avisos. Se inspeccionaron los permisos reales de las tres RPC de secretos: `anon` y `authenticated` no pueden ejecutarlas. Esas identidades tampoco pueden seleccionar las tablas/vista de Vault. No se extrajeron secretos de Vault. No había tablas de aplicación en `public`; las tablas Storage revisadas tenían RLS y no había políticas de acceso para clientes.
- El proveedor de archivos de actualizaciones no está exportado y comparte únicamente la carpeta de caché `updates/`. `MainActivity` comprueba sesión al entrar. Estos controles locales no corrigen los permisos de Firestore.
- La búsqueda de marcadores de claves privadas/service accounts en fuentes rastreadas no encontró coincidencias. Es una búsqueda limitada, no garantía de ausencia de secretos en toda la máquina/historia. Las claves públicas de Firebase/Supabase no se consideran credenciales administrativas.

## Validación y artefactos

Reglas desplegadas consultadas con la conexión administrativa existente del panel, después de que la sesión de CLI no tuviera permiso para el proyecto. Se efectuaron consultas de lectura, sin ejecutar scripts de despliegue del panel.

- Release: `projects/animelatinorc/releases/cloud.firestore`.
- Ruleset: `17ce6f6f-f8af-47da-b216-c1dd28f49aff`.
- Actualización del release: `2026-10-23T00:53:37.072723Z`.
- Copia de auditoría: `firestore-desplegado.rules`. **Contiene vulnerabilidades; no desplegarla como corrección.**
- Comparación contra el servidor: `verificacion-reglas.json`, igualdad de contenido normalizado confirmada.
- Reproducción: `../../scripts/audit-firestore-security-local.mjs`.
- Resultado local: `resultados-emulador.json`: **15/15 comportamientos reproducidos**, incluyendo accesos indebidos y controles administrativos que sí deniegan. Esto confirma los fallos, no que las reglas sean seguras.

El script exige `FIRESTORE_EMULATOR_HOST` en loopback y usa exclusivamente `demo-anime-security-audit`. Los datos y tokens de las pruebas son sintéticos; no se crearon cuentas reales. No se compilaron ni instalaron cambios Android y no se publicaron correcciones. Había cambios previos/concurrentes en el espacio de trabajo; la auditoría refleja las versiones inspeccionadas, especialmente el ruleset indicado.

## Orden recomendado de corrección

1. Cerrar S01: autenticación, propiedad y moderación en `/users`, con pruebas de aislamiento.
2. Cerrar S02: permisos explícitos, feedback protegido y escrituras globales realizadas o verificadas por servidor. Preparar la transición del calendario/catálogo para conservar su funcionamiento.
3. Revisar exposición de claves de firma y retirar almacenes de Git; restaurar TLS multimedia.
4. Publicar una versión compatible con la política de servidor, añadir App Check y límites contra abuso, y ajustar backups.
5. Comprobar denegación con clientes anónimos y de otra cuenta, y registrar/monitorizar operaciones sensibles. No basta con probar la interfaz oficial.

La documentación antigua `FIREBASE_AUTH_SETUP.md` contiene una instrucción incorrecta para sustituir `google-services.json` por una clave de servicio administrativa. Son archivos distintos: una clave privada de servicio nunca debe incluirse en el APK. No se encontró una clave de ese tipo en el archivo actual.

## Referencias oficiales consultadas

- [Condiciones y autorización en reglas de Firestore](https://firebase.google.com/docs/firestore/security/rules-conditions).
- [App Check con Play Integrity](https://firebase.google.com/docs/app-check/android/play-integrity-provider).
- [TLS y validación de certificados en Android](https://developer.android.com/privacy-and-security/security-ssl).
- [Alcance y configuración de Auto Backup](https://developer.android.com/identity/data/autobackup).
- [Supabase: seguridad de producto](https://supabase.com/docs/guides/security/product-security).
