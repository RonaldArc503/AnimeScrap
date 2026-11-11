# Registro y nombres de usuario

Fuente de `animerx-registration`, proyecto Supabase `xqschticrucpmzlydrbt`, Firebase `animelatinorc`.
Se recuperó la versión desplegada antes de añadir la validación; las credenciales siguen en Vault.
Los cambios de `index.ts`, `policy.ts` y `usernames.ts` también se sincronizaron con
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
