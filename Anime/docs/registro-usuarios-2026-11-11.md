# Registro de usuarios — 11 de noviembre de 2026

## Resultado

El campo Usuario acepta solo letras ASCII y números (1–20 caracteres). Espacios, símbolos,
guiones y guiones bajos se rechazan tanto en Android como en el servidor. La unicidad ignora
mayúsculas y minúsculas y usa reservas transaccionales, compartidas por registro con correo,
Google y reparación de perfiles antiguos. Al abrir el registro se rellena el campo con un usuario
disponible, editable, formado por palabras legibles, como `gatolunar`. Un botón de regenerar a
su lado solicita otro nombre libre. El formulario requiere un nombre visible antes de enviarse.
Al limpiar nombres anteriores se conserva el nombre
reconocible (`Key_Llave` → `KeyLlave`); si está ocupado, se añade una palabra corta.
Los nombres generados no llevan hashes ni cadenas aleatorias y no superan 20 caracteres.

Se revisaron 9 cuentas y 9 perfiles. Se asignaron 9 identificadores; 4 nombres inválidos o vacíos
requirieron ajuste. Todos los perfiles quedaron con `username` válido, único y coincidente con
`displayName`, y una reserva propia en `adminUsernames`. Los nombres anteriores no vacíos se
conservan en `legacyDisplayName`; el respaldo privado incluye los perfiles anteriores completos.
No se crearon ni eliminaron cuentas para las verificaciones en producción.
Tras la corrección solicitada, los tres sufijos hexadecimales generados inicialmente se
reemplazaron por `KeyLlave`, `Lex` y `kenostar`. Los 9 perfiles conservan identificadores únicos.

Se publicó `animerx-registration` versión 5 (`supabase-gateway-v4-username-suggestions`) y la protección de
identidades en las reglas de Firestore. La disponibilidad original del registro fue restaurada;
la comprobación pública de salud indicó `configured=true` y `ready=true`.

## Comprobaciones

- Compilación `:app:assembleDebug` y 989 pruebas de `:app:testDebugUnitTest`: sin errores.
- Validación de nombres y transacciones reales en emulador: 4 pruebas correctas, incluyendo
  ocho reservas simultáneas, generación de palabras, campo vacío, migración estable, reparación
  de los identificadores largos anteriores, duplicados por mayúsculas, sugerencias que omiten
  nombres ocupados y conservación de datos. Si todos los candidatos están ocupados devuelve
  error en lugar de sugerir uno repetido. Una sugerencia tomada por otra cuenta antes del
  envío también se rechaza en el registro.
- 16 comprobaciones de reglas en emulador: identidad e índice protegidos, edición de imagen
  propia y datos anidados disponibles, cuentas bloqueadas rechazadas.
- Producción: 6 nombres inválidos rechazados (incluido uno de 21 caracteres), duplicado por mayúsculas rechazado con 409,
  reparación sin sesión válida rechazada con 401 e índice privado rechazado con 403.
- Producción: 5 sugerencias distintas de la anterior, válidas y libres, sin nuevas reservas
  en el índice ni cuentas nuevas.
- Android 15 en emulador: `UsernameSuggestionsDeviceTest` pasó. Comprobó generación inicial,
  botón lateral sin solaparse con el texto, otra sugerencia, conservación de la edición durante
  una petición, conservación al recrear la pantalla y rechazo del campo vacío.
- APK: `app/build/outputs/apk/debug/app-debug.apk`.

No se probó en un teléfono físico ni se creó una cuenta real nueva por correo o Google.
La publicación de la app Android sigue requiriendo distribuir el APK actualizado.

## Archivos y respaldo

Implementación y procedimiento: `backend/registration/README.md`.
Fuentes del servicio sincronizadas con el directorio `supabase/functions/animerx-registration`
del proyecto local `C:/Users/HP VICTUS/Desktop/Animerx Panel`; sus reglas de identidad también
se actualizaron conservando las otras reglas locales del panel.

Archivos privados excluidos de Git bajo `scratch/`:

- `usernames-backup-2026-11-11.json`: estado previo a la migración.
- `username-original-rules.json`: reglas remotas previas.
- `username-original-function.json`: fuentes previas de la función.
- `username-release-state.json`: disponibilidad original.
- `username-live-verification.json`: resultado agregado de las verificaciones públicas.
- `usernames-readable-backup-2026-11-11.json`: respaldo anterior al acortamiento de los 3 nombres.
- `readable-original-function.json` y `readable-release-state.json`: servicio y disponibilidad anteriores al acortamiento.
- `username-readable-live-verification.json`: verificaciones posteriores al acortamiento.
- `suggestions-original-function.json`: servicio anterior al endpoint de sugerencias.
- `username-suggestions-live-verification.json`: verificaciones posteriores al endpoint de sugerencias.
- `username-suggestions.png`: captura del formulario en el emulador.

Se conservaron los cambios locales ajenos a esta tarea.
