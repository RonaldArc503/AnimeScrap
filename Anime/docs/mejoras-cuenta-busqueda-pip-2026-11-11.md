# Cuenta, búsqueda y ventana flotante — 11 de noviembre de 2026

Se implementaron las cuatro mejoras solicitadas. La revisión posterior simplificó la gestión
de usuario y movió la eliminación a Configuración. El servicio de cuentas está publicado
como versión 6 en Supabase y la release actualizada está instalada en el Honor de prueba.
No se publicaron cambios de reglas Firebase ni se distribuyó el APK a otros usuarios.

## Usuario y eliminación

Al tocar el usuario en Perfil se abre un bloque con un único campo «Nuevo nombre de usuario»,
generador de nombres a su lado y botón «Actualizar usuario». Se eliminó la pantalla «Mi cuenta».

- No hay un segundo campo para el nombre visible; el nuevo usuario actualiza también el nombre del perfil.
- Usuario único: entre 1 y 20 letras ASCII o números, sin espacios ni símbolos.
  La disponibilidad no distingue mayúsculas. Comprobar no reserva el nombre;
  guardar vuelve a comprobarlo en una transacción y libera el nombre anterior si cambia.
- Se mantienen UID, correo, favoritos, historial y progreso. Se actualizan el perfil,
  la caché local y el nombre visible de Firebase Auth.
- La disponibilidad se comprueba automáticamente tras 500 ms sin cambios. Un nombre disponible
  aparece verde y uno ocupado o inválido aparece rojo; un fallo de conexión queda neutral.
  Respuestas de comprobaciones anteriores no habilitan el botón para un texto nuevo.
- El bloque de eliminación está al final de Configuración, debajo de Donaciones y antes de Privacidad.
- Eliminación con confirmación y nueva verificación mediante contraseña o Google.
  Se mantiene la compatibilidad con contraseñas antiguas y las almacenadas con el hash existente.
- El servidor exige una autenticación de hace como máximo cinco minutos.
  Primero bloquea la cuenta, después elimina perfil y subcolecciones, informes, estado de
  valoraciones y dispositivos push; revoca sesiones y elimina Firebase Auth.
  Las reglas bloquean escrituras posteriores a la marca de eliminación.
- El cupo se libera una sola vez para las admisiones activas/reservadas que contabilizaba el servicio.
  Quedan marcadores genéricos para impedir recreación, y una reserva del usuario sin UID ni datos del perfil.
- Android muestra eliminación en curso hasta recibir la confirmación del servidor;
  entonces limpia todos los datos privados de la instalación y cierra su proceso.
  `EdgeRuntime.waitUntil` permite terminar la limpieza aunque se cierre la conexión.
  Se hacen tres intentos; si persiste el fallo, la cuenta queda bloqueada y requiere reintento administrativo.

## Búsqueda

- Se conservan los filtros de audio latino, estado y género.
- Se añaden año de estreno y formato: serie, película, OVA, ONA, especial y corto.
- Orden: relevancia, nombre A–Z, año más reciente y año más antiguo.
- Año y formato se extraen de datos del detalle del proveedor. No se deducen del título
  ni de las recomendaciones. Los datos desconocidos se indican y no se hacen pasar por coincidencias.
  Los años desconocidos quedan al final al ordenar.
- Los filtros se combinan y se conservan al recrear la pantalla. Continúan los límites
  de concurrencia y tiempo de la búsqueda de metadatos existente.
- Una coincidencia débil ya no impide resolver el título en otro idioma.
  Se reutilizan el diccionario existente y AniList para buscar por romaji, inglés,
  escritura japonesa y sinónimos, verificando la relación con la consulta original.
  Las coincidencias directas claras y los prefijos evitan consultas remotas innecesarias.
- Se conservan caracteres japoneses al normalizar. La resolución remota requiere
  conectividad y disponibilidad de AniList y del catálogo de reproducción.
- Las clases de metadatos se conservan en R8 para proteger su caché Gson en distribución.

## Picture-in-Picture

- Botón de ventana flotante en el reproductor nativo, cuando el dispositivo lo admite.
  También entra al salir con Inicio si el video está reproduciéndose.
- No se activa para reproductores web incrustados.
- Se mantienen audio, reproducción y guardado de progreso durante PiP.
  La ventana incluye acciones de pausar y reanudar, y oculta los controles grandes.
- Expandir conserva posición y estado. Cerrar u ocultar completamente la actividad
  pausa y guarda el progreso. El avance automático a otro episodio se detiene mientras está en PiP.
- La pantalla de video usa su propia barra sin la barra de acción del tema;
  esto corrige el conflicto encontrado al iniciarla en modo diurno durante la prueba.

## Publicación y comprobación en Honor

Se publicó `animerx-registration` versión 6 tras confirmar que su fuente remota coincidía con la base.
El estado de salud devuelve `configured: true` y `ready: true`; las tres rutas de cuenta rechazan
tokens inválidos con HTTP 401. Las copias del servicio en Anime y Animerx Panel están sincronizadas.
Las reglas adicionales de informes permanecen locales. La marca de bloqueo `banned` del mecanismo
existente protege la sincronización de los documentos del usuario durante su eliminación.

En el Honor LGN-NX3 se instaló la release firmada con actualización `-r`, conservando la sesión
de la cuenta de prueba indicada por el usuario. Se verificó un nombre ocupado en rojo,
uno generado en verde, actualización de `zorrovaliente` a `leonaudaz` y persistencia al cerrar
y reabrir el proceso. Se verificaron la colocación del bloque de borrado y su cancelación.
El usuario confirmó que la eliminación funciona tras la verificación de identidad en el teléfono.
La desconexión de ADB impidió observar directamente el instante final del borrado.
Al reconectar había una cuenta distinta iniciada; no se modificó ni se eliminó esa cuenta.
Se instaló la release final conservando esa sesión y se verificó visualmente el orden
Donaciones → Eliminar cuenta → Privacidad. También se comprobó ese orden dentro del XML binario del APK.
La evidencia final de posición está en `honor-deletion-below-donations.png`, dentro del directorio
de visualizaciones de esta tarea. No se realizó un segundo borrado sobre la nueva sesión.
El aviso de contraseñas guardadas que aparecía al escribir el usuario se corrigió usando un
campo de texto normal y excluyendo el bloque de autocompletado de credenciales.

El cuadro inicial de eliminación se rediseñó con una tarjeta oscura de bordes redondeados,
icono de papelera, indicación de acción permanente, resumen de datos y dos botones de ancho completo.
La verificación de identidad y el borrado mantienen su comportamiento. La release se instaló en el
Honor y se revisaron la legibilidad, la apertura y la cancelación sin borrar cuentas.
La captura `honor-delete-dialog-redesign.png` conserva la vista del nuevo cuadro.

La confirmación y «Verifica tu identidad» comparten ahora los colores del tema de la app:
superficie oscura, acento morado, tipografía y botones coherentes. La verificación incorpora
un campo de contraseña con etiqueta y control de visibilidad; el diálogo se redimensiona
al abrir el teclado y permite desplazarse hasta los botones. Se mantienen la reautenticación,
la validación de contraseña obligatoria y el borrado existentes. Se compilaron la release y
lint debug sin errores y se instaló la actualización en el Honor. Se revisaron ambos cuadros,
el desplazamiento con teclado abierto y la cancelación, sin confirmar un borrado real.
Evidencias: `honor-delete-dialog-themed.png`, `honor-identity-dialog-themed.png` y
`honor-identity-keyboard-themed.png`, en el directorio de visualizaciones de esta tarea.

## Validación

- Compilaciones debug, APK de instrumentación y distribución con R8.
- Suite Android actual: 1002 pruebas, 6 omitidas, sin fallos en la ejecución final.
  Una primera ejecución simultánea con R8 agotó el plazo de 150 ms de una prueba existente
  antes de iniciar sus trabajadores; se volvió a ejecutar la suite completa sin esa carga
  y pasó sin modificar el test ni el código del coordinador.
- Lint debug completado sin errores; permanecen advertencias en el proyecto.
- Servicio: seis pruebas Deno; incluye carrera por un usuario, conservación de datos,
  nombre visible independiente, rechazo por moderación, eliminación interrumpida,
  reintento, anonimización de la reserva y cupo liberado una sola vez.
- Reglas: 23 comprobaciones en un emulador Firestore local, incluidas escrituras
  pendientes después de iniciar/finalizar la eliminación.
- Ocho pruebas de dispositivo pasaron en emulador Android 15, incluidas las regresiones
  del ciclo de vida nativo y web. PiP usa la actividad real con video local:
  reproducción en ventana, pausar/reanudar y regreso sin retroceder de posición.
- La reautenticación de Google no se probó con una cuenta real; la cuenta de prueba del Honor usa contraseña.
- La limpieza de una eliminación tardía se limita a la misma cuenta o a su aviso de sesión finalizada;
  no borra los datos de una cuenta diferente que haya iniciado sesión entretanto. Dos pruebas cubren esa separación.

Referencias consultadas: [Picture-in-Picture de Android](https://developer.android.com/develop/ui/views/picture-in-picture),
[gestión de usuarios Firebase](https://firebase.google.com/docs/auth/admin/manage-users),
[reautenticación en Android](https://firebase.google.com/docs/auth/android/manage-users),
[autorización de Edge Functions](https://supabase.com/docs/guides/functions/auth-headers).
