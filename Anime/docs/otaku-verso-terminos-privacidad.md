# Otaku Verso: términos, privacidad y confirmación de contraseña

Fecha: 22 de octubre de 2026. Responsable indicado por el usuario: **DEV Alex**, **animerc503@gmail.com**.

## Análisis usado para redactar los documentos

Se revisó el cliente Android actual. No se inspeccionaron bases de datos, registros de servidores ni configuraciones remotas.

| Función confirmada en el código | Evidencia | Información incorporada |
| --- | --- | --- |
| Registro e inicio de sesión con Firebase Authentication | `app/src/main/java/com/example/anime/auth/FirebaseAuthService.java:70` y `:103` | Correo, nombre, identificador y credenciales; finalidad de autenticación. |
| Servicio de alta alojado en Supabase | `app/src/main/java/com/example/anime/auth/SupabaseRegistrationGateway.java:47` | Envío de correo, nombre, credencial derivada de contraseña e identificador de solicitud. No se presenta la derivación como anonimización. |
| Perfil persistente | `app/src/main/java/com/example/anime/data/models/UserProfile.java:18` | UID, nombre, correo, posible imagen, fechas y preferencias. |
| Biblioteca y progreso de anime con sincronización | `app/src/main/java/com/example/anime/data/remote/FirestoreService.java:88`; entidades en `data/local/entity/` | Favoritos, historial, vistos, terminados y posición de reproducción. |
| Progreso y favoritos de manga | `app/src/main/java/com/example/anime/manga/managers/MangaProgressManager.java:38`; `MangaFavoritesManager.java` | Persistencia local y remota de capítulos/páginas de lectura y favoritos. |
| Reproductores web y fuentes externas | `app/src/main/java/com/example/anime/player/EpisodeWebViewSetupHelper.java:97` | JavaScript, almacenamiento web, cookies, conexión con terceros y posible contenido mixto. No se promete que todo el tráfico externo esté cifrado. |
| Permisos y copias de Android | `app/src/main/AndroidManifest.xml`; `res/xml/data_extraction_rules.xml`; `res/xml/backup_rules.xml` | Internet, red, notificaciones opcionales, almacenamiento para Android antiguo y posibles copias del sistema. |
| Borrado de historial de anime | `app/src/main/java/com/example/anime/ProfileFragment.java:701` | Se distingue de borrar favoritos, lectura de manga o eliminar la cuenta. |
| Notificaciones desactivadas por defecto | `app/src/main/java/com/example/anime/ui/notifications/SyncNotificationHelper.java:97` | Control voluntario desde Ajustes y permisos del sistema. |
| Moderación de cuentas | `app/src/main/java/com/example/anime/auth/AccountModerationMonitor.java` | Restricción de acceso, cierre de sesión y contacto para revisión; suspender no equivale a borrar datos. |

No se inventaron un plazo de retención, ubicación de servidores, plazo de respuesta ni un botón de borrado remoto inexistente. Las solicitudes de cuenta y privacidad se dirigen al correo confirmado. El administrador debe aplicar realmente el procedimiento que se comunica al atender cada solicitud.

## Implementación

- `TermsPrivacyActivity`: pantalla nativa con documentos locales, pestañas **Términos** y **Privacidad**, fecha, navegación de regreso y contacto por correo. Abrir el correo no envía ningún mensaje automáticamente.
- Texto en `app/src/main/res/values/strings_legal.xml`, con títulos, enlaces y contenido seleccionable. Acceso desde Registro y desde Ajustes.
- Leer los documentos no marca la casilla de consentimiento. La validación del registro sigue exigiendo esa casilla; no se agregó un registro remoto de versión/fecha de aceptación.
- La pantalla legal se excluye de la redirección global de falta de conexión para poder seguir leyendo si se pierde la red.
- Confirmación de contraseña: botón de ojo con área táctil de 48 dp, cambio entre mostrar/ocultar, estado independiente y descripción accesible. Se conserva la selección del texto al alternar.
- La pestaña de Registro se conserva al recrear LoginActivity para facilitar el regreso a un formulario pendiente.

## Fuentes de referencia

- [Datos de usuario y política de privacidad de Google Play](https://support.google.com/googleplay/android-developer/answer/10144311?hl=es).
- [Privacidad y seguridad de Firebase](https://firebase.google.com/support/privacy).
- [Política de privacidad de Supabase](https://supabase.com/privacy).

La pantalla describe las funciones inspeccionadas; por sí sola no acredita cumplimiento legal o de publicación en Google Play. No se creó una política web pública ni un proceso nuevo de eliminación de cuenta.

## Validación

Completado: `:app:compileDebugJavaWithJavac --offline --no-daemon --console=plain` (**BUILD SUCCESSFUL**), que incluye compilación y enlace de recursos y manifiesto. `git diff --check` sin errores en los cambios de esta tarea.

No se instaló una nueva versión ni se ejecutaron pruebas de interfaz en el teléfono. Comprobaciones pendientes:

1. Abrir Registro, introducir datos y abrir los términos. Cambiar entre documentos, desplazarse y volver sin perder los campos ni marcar la aceptación automáticamente.
2. Alternar el ojo de confirmación; verificar texto visible/oculto, cursor y funcionamiento independiente de la contraseña principal.
3. Abrir la pantalla desde Ajustes, girar el dispositivo y comprobar regreso, pestaña y desplazamiento.
4. Desconectar la red con la pantalla legal abierta y comprobar que sigue visible.
5. Comprobar el contacto por correo y los enlaces de los proveedores sin enviar mensajes de prueba.
