# Persistencia de Terminados y Firebase

Fecha: 14 de noviembre de 2026.

## Registro remoto

La app ya sincroniza los terminados en Cloud Firestore, en
`users/{uid}/data/watchHistory/items/{animeId}`. El documento incluye
`completed`, `completedAt`, `completionUpdatedAt` y `completionEvidenceJson`.
La escritura pasa por la cola persistente de sincronización; si no hay conexión,
queda pendiente. No se necesita otra colección ni cambiar el esquema remoto.

## Corrección

- Perfil obtiene los terminados desde Room, que recibe los documentos de Firebase,
  en lugar de depender de la lista auxiliar en SharedPreferences.
- Una decisión de completado previamente validada no caduca ni exige descargar de
  nuevo todas las marcas de episodios vistos para mostrarse.
- Un catálogo parcial, duplicado o mal formado devuelve estado desconocido antes
  de comprobar los episodios vistos y conserva el completado anterior.
- Si sigue siendo el mismo catálogo finalizado, la ausencia temporal de marcas de
  vistos no revoca la decisión persistida. Un catálogo confirmado con más episodios
  pendientes o un estado de emisión confirmado puede cambiar la clasificación.
- Los duplicados combinan progreso y decisión de completado por separado usando
  el mismo resolvedor que Firebase. Una revocación explícita más reciente prevalece.
- Las revisiones de Perfil y de restauración incluyen también registros descartados
  anteriormente que conservan evidencia. Pueden recuperarse sin abrir cada detalle;
  su recuperación depende de disponer de los vistos y de un catálogo verificable.
- La restauración de episodios vistos actualiza tanto preferencias como memoria,
  incluidas las equivalencias entre fuentes, sin tener que reiniciar la app.
- Desmarcar un episodio sigue retirando el terminado y sincronizando la revocación.
  Los registros explícitamente revocados sin evidencia no se vuelven a postular.

## Validación

Antes del arreglo, las pruebas de regresión reprodujeron seis fallos: catálogos
parciales y mal formados, pérdida de completado entre duplicados, pérdida de una
revocación entre duplicados y dos casos de restauración sin marcas locales de vistos.

Después del arreglo: suite JVM completa, 1.026 pruebas, cero fallos y errores,
con seis omitidas. Se añadieron doce pruebas que cubren estas regresiones, la
recuperación de candidatos y la actualización de memoria desde Room.

Compilación release y lint correctos (cero errores de lint; 894 advertencias).
APK firmada disponible en `app/build/outputs/apk/release/app-release.apk`.

No había dispositivo ADB conectado. No se comprobó una escritura con una cuenta
real ni se modificaron documentos remotos, reglas de Firebase o datos del teléfono.
La corrección se aplica al instalar la APK actualizada y ejecutar la sincronización.
