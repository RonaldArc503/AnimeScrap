# Registro y nombres de usuario

Fuente de `animerx-registration`, proyecto Supabase `xqschticrucpmzlydrbt`, Firebase `animelatinorc`.
Se recuperó la versión desplegada antes de añadir la validación; las credenciales siguen en Vault.
Los cambios de `index.ts`, `policy.ts`, `usernames.ts` y `account.ts` también se sincronizaron con
`C:/Users/HP VICTUS/Desktop/Animerx Panel/supabase/functions/animerx-registration`.

- Usuario escrito por el usuario: de 1 a 20 caracteres ASCII, solo `A-Z`, `a-z`, `0-9`.
  Android rellena el campo al abrir el registro con una sugerencia disponible de dos palabras,
  como `gatolunar`. Se puede editar o usar el botón lateral para generar otra. El formulario
  requiere un nombre visible antes de enviarse. El servidor conserva la generación con campo
  vacío para compatibilidad con versiones anteriores.
- `/suggest-username` consulta el índice privado y omite nombres reservados o registrados y
  la sugerencia anterior enviada en `exclude`. No reserva nombres ni consume cupos. La creación
  de cuenta vuelve a comprobar y reservar el nombre en una transacción; si otra cuenta lo tomó
  mientras se completaba el formulario, devuelve `USERNAME_TAKEN` y se puede generar otro.
  La ruta tiene un límite de solicitudes separado del registro.
- `adminUsernames/{usernameEnMinusculas}` reserva el nombre mediante una transacción.
  La admisión reserva nombre y cupo juntos. Los conflictos devuelven `USERNAME_TAKEN` (409).
- Google y cuentas antiguas reciben un nombre válido y estable. Si el nombre original
  es válido y está disponible, se conserva; en caso contrario se limpia y acorta a 12 caracteres.
  Se intenta ese nombre primero (`Key_Llave` → `KeyLlave`); si está ocupado, se añade una palabra
  corta (`KeyLlavelunar`). Los nombres automáticos tienen como máximo 20 caracteres y no incluyen
  hashes ni dígitos aleatorios. La elección de palabras es estable para cada UID, y toda colisión
  se comprueba dentro de la transacción. También se reparan los sufijos hexadecimales de la versión anterior.
- `users/{uid}` guarda `username`, `usernameKey` y el mismo valor en `displayName`.
  `legacyDisplayName` conserva el nombre anterior cuando existe y cambia.
  Se mantienen el UID, correo y datos existentes mediante merge.
- `/profile` repara únicamente el perfil del propietario de un ID token de Firebase válido,
  no revocado, sin bloqueo ni eliminación administrativa. Android lo usa para perfiles sin identificador.
- El cliente no puede escribir en el índice ni crear, borrar o cambiar la identidad de un perfil.
  Las ediciones normales de perfil requieren la sesión del propietario.
  Las reglas del resto de colecciones conservan el comportamiento previo.
- Los nombres de cuentas eliminadas permanecen reservados para evitar reutilizar su identidad.

## Usuario y eliminación (Android)

El perfil abre un bloque al tocar el usuario, con un único campo, disponibilidad automática
(verde: disponible; rojo: ocupado o inválido), generación de nombres y «Actualizar usuario».
No existe pantalla «Mi cuenta» ni campo separado para el nombre visible. El cliente envía el nuevo
usuario también como `displayName`, de modo que perfil e identidad se actualizan juntos.
La eliminación está en Configuración, debajo de Donaciones y antes del enlace de privacidad.

- `/username-available`: recibe `idToken` de Firebase y `username`; devuelve `available`.
  Exige una sesión válida, comprueba moderación y no reserva el nombre.
- `/account`: recibe `idToken`, `username` y `displayName`. El nombre visible admite
  de 1 a 40 caracteres, incluidos espacios; el usuario único conserva su política existente.
  Reserva y cambia la identidad en una transacción, liberando el usuario anterior cuando cambia.
  Actualiza también el nombre visible en Firebase Auth. No cambia UID, correo, historial ni favoritos.
  `/profile` conserva el nombre visible elegido por el usuario.
- `/delete-account`: recibe únicamente el `idToken` del propietario. Exige autenticación
  realizada hace como máximo cinco minutos; Android vuelve a verificar contraseña o Google.
  Primero marca la cuenta como `deleting` y bloqueada, revoca sesiones y elimina recursivamente
  `users/{uid}`, sus informes de `appFeedback`, `appFeedbackState` y dispositivos de episodios push.
  Después elimina Firebase Auth y actualiza admisión y cupo una sola vez.
  Conserva avisos genéricos de eliminación y la reserva del usuario para impedir recreación o suplantación.
  La reserva pasa a contener solo `retired: true`, sin UID ni nombre de perfil asociados.
  Los tokens originales recientes permiten repetir una eliminación interrumpida tras revocar sesiones.
  `EdgeRuntime.waitUntil` mantiene la limpieza al desconectarse Android, con tres intentos.
  Si los tres fallan, queda un marcador `deleting` para revisión y reintento administrativo;
  Android muestra eliminación en curso y no declara que se completó.
- Las reglas añadidas bloquean también informes que lleguen después de iniciar la eliminación.
  El resto del comportamiento de permisos se conserva; no es una auditoría general de seguridad.

La función se publicó como versión 6 en Supabase y se verificaron su estado `ready` y el rechazo
de tokens inválidos con HTTP 401. La copia anterior coincidía con la base local antes de publicar.
Las reglas adicionales de informes siguen preparadas localmente; no se publicaron cambios de reglas
de Firebase. La eliminación utiliza además la marca `banned` del mecanismo existente para bloquear
la sincronización de `users/{uid}` durante el borrado.
Las comprobaciones de disponibilidad tienen un límite independiente de 60 solicitudes por minuto;
los cambios de usuario conservan 20 por minuto y no consumen el límite de registro.

Pruebas de cuenta, exclusivamente con emulador Firestore y Auth simulado:

```powershell
$env:FIRESTORE_EMULATOR_HOST='127.0.0.1:8185'
npx --yes deno test --allow-env --allow-read --allow-net --allow-sys --config backend/registration/deno.json backend/registration/usernames_test.ts backend/registration/account_test.ts
node backend/registration/rules_test.mjs
```

## Verificación local

Iniciar el emulador Firestore con `firestore.rules`, proyecto `demo-anime-usernames`, en loopback.
En Windows, si Java falla al establecer una conexión loopback, usar
`-Djava.net.preferIPv4Stack=true -Djdk.net.unixdomain.tmpdir=C:\Windows\Temp`.

```powershell
$env:FIRESTORE_EMULATOR_HOST='127.0.0.1:8185'
npx --yes deno check --config backend/registration/deno.json backend/registration/index.ts backend/registration/migrate-usernames.ts
npx --yes deno test --allow-env --allow-read --allow-net --allow-sys --config backend/registration/deno.json backend/registration/usernames_test.ts
node backend/registration/rules_test.mjs
```

La prueba concurrente usa ocho solicitudes sobre el mismo nombre y variantes de mayúsculas.
Las pruebas de reglas requieren exclusivamente el emulador local y usan identidades sintéticas.

## Migración administrativa

`migrate-usernames.ts` ejecuta una simulación por defecto. Requiere la ruta de una credencial
administrativa local y un destino privado de respaldo. `--apply` crea el respaldo sin sobrescribir
un archivo existente y migra mediante transacciones, conservando los nombres válidos primero.
No subir el respaldo ni las credenciales al repositorio.

```powershell
npx --yes deno run --allow-env --allow-read --allow-net --allow-sys --config backend/registration/deno.json backend/registration/migrate-usernames.ts <credencial.json> <respaldo-privado.json>
# Añadir --apply y --allow-write=<directorio-privado> tras revisar la simulación.
```

Antes de una primera migración, suspender temporalmente `acceptingRequests`, proteger la identidad
con las reglas verificadas, migrar y publicar la función. Restaurar la disponibilidad original
después de verificar el resultado. No sobrescribir reglas remotas que hayan cambiado en paralelo.

Referencias: [transacciones Firestore](https://firebase.google.com/docs/firestore/manage-data/transactions),
[verificación de ID tokens](https://firebase.google.com/docs/auth/admin/verify-id-tokens).

## Comunidad

- General lee comentarios raíz desde `/community-comments` con sesión de Firebase. El feed enlaza al hilo original, ordena por fecha y conserva los comentarios anteriores al cambio. Los comentarios nuevos guardan el título y, si está disponible, el enlace del episodio. Para los anteriores, el hilo se abre con su identificador original y el nombre se deriva de la clave del anime.
- El feed oculta las vistas previas de spoilers y omite hilos eliminados. Las respuestas y los votos se gestionan desde el hilo existente.
- Recomendaciones usa `communityRecommendations`. Cada cuenta puede recomendar una vez por anime y retirar su propia publicación. La eliminación de cuenta incluye sus recomendaciones.

Para habilitar la versión en producción, aplicar las reglas actualizadas de Firestore y añadir el índice de grupo `comments.createdAt DESC` descrito en `firestore.indexes.json` conservando los demás índices del proyecto. Publicar luego `animerx-registration` con la ruta nueva, verificar la lectura de ambas pestañas y distribuir la app cuando el índice esté activo.
