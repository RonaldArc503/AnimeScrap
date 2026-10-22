# Actualizaciones de Otaku Verso

La versión visible sigue en **1.0**; el código interno de la primera versión con actualizador es **2**. Incrementa `versionCode` en cada APK diferente que vayas a distribuir. No cambies el identificador `com.example.anime` ni la clave de firma existente **key0**.

La pantalla principal consulta el documento público `webPublic/app` de **anime-rc** por HTTPS, sin inicializar otra cuenta Firebase ni alterar el proyecto de usuarios **animelatinorc**. El aviso es opcional, no se monta sobre actividades de reproducción y permite aplazar la misma compilación 24 horas. Ajustes permite comprobar manualmente, saltándose ese intervalo.

La descarga usa HTTPS con destinos GitHub permitidos y límites de tamaño. Antes de abrir el instalador comprueba tamaño, SHA-256, applicationId, versión, código interno, Android mínimo y certificado de la aplicación instalada. El archivo está en `cache/updates/` y solo ese directorio se comparte con el instalador mediante FileProvider. El sistema solicita permiso y confirmación; no se desinstala ni se borran datos.

## Firma y publicación

Android Studio: Generate Signed Bundle / APK → APK → almacén `key0` existente → release. Usa las contraseñas y el alias originales. Debes generar el APK **después de los cambios del actualizador**, y comprobar que marque código 2. El archivo anterior, código 1, no contiene el actualizador.

Para compilar por línea de comandos, copia `keystore.properties.example` a `keystore.properties` y completa los cuatro valores localmente. El archivo está excluido de Git. Sin él, Gradle produce un release sin firma; el publicador lo rechaza. Android Studio puede suministrar su propia configuración de firma. Nunca uses la firma debug para reemplazar la publicación oficial.

Desde `C:/Users/HP VICTUS/Desktop/Otaku Verso Web`:

```powershell
npm run app:release -- --apk "C:/Users/HP VICTUS/AndroidStudioProjects/Anime/app/release/app-release.apk" --notes "docs/release-notes-1.0-build-2.txt"
```

Con `keystore.properties` preparado, `npm run app:release` incluye la compilación. `--check` valida sin publicar. El comando usa sesiones locales de Firebase CLI y Git Credential Manager; no guarda tokens en archivos. Lee la versión y verifica la firma del APK real; no acepta etiquetas de versión introducidas manualmente. Conserva las publicaciones anteriores y cambia el enlace de descarga únicamente tras volver a descargar y verificar el archivo público.

La huella SHA-256 del certificado oficial es pública:

`3085148385dfb7450c51934534be15776515f1869ec4e7fa9e8a28629503b8ca`

Mantén copias privadas del almacén y sus contraseñas. Los almacenes `key0` y `key-animerx` ya estaban registrados en el repositorio Android antes de este cambio: añadirlos a `.gitignore` no los elimina de su historial. No se ha modificado ese historial ni rotado la clave, porque las actualizaciones necesitan conservar la firma.

## Validación

Pruebas JVM: `:app:testDebugUnitTest --tests com.example.anime.updates.UpdateReleaseTest`.
Comprueban comparación por código, URLs permitidas, metadatos inválidos y servidores de redirección. Las pruebas del publicador están en la web: `npm run test:release`.

La compilación no sustituye la prueba en dispositivo. La instalación de la compilación 2 requiere un release firmado con la clave existente. Queda documentado en la entrega qué comprobaciones se ejecutaron realmente; no se publica un APK antiguo o de depuración como si incluyera el actualizador.

## Publicación verificada del 22 de octubre de 2026

Se ejecutó correctamente `npm run app:release -- --notes docs/release-notes-1.0-build-2.txt`: compilación con key0, GitHub Releases, descarga pública verificada, Firestore y Firebase Hosting. La configuración privada está en `keystore.properties`, excluida de Git; la plantilla se conserva sin contraseñas.

- APK local: `app/release/app-release.apk`.
- Descarga: https://github.com/RonaldArc503/Otaku-Verso/releases/download/v1.0.0-build.2/otaku-verso.apk
- Versión **1.0**, código **2**, Android mínimo 8.0, 5.604.308 bytes.
- SHA-256 del APK publicado: `2f1c3f685355dcb81b17986036f9e1c8e1d128993031ad464a65d3e0824ddda7`.
- Se probó en un emulador aislado Android TV / API 31 el recorrido desde una variante local de código 1: consulta real, aviso, «Más tarde», búsqueda manual, descarga de GitHub, verificación, permiso, confirmación del instalador y actualización correcta a código 2. El APK instalado tuvo el mismo hash que el publicado. La variante de entrada de prueba no se distribuyó.
- En el teléfono se verificó la consulta desde Ajustes. Su instalación actual es debug 2 y usa otra firma; no se sustituyó ni se borraron sus datos. El release oficial usa key0 y solo puede actualizar instalaciones con una firma compatible.

Para cada siguiente APK diferente, incrementa `versionCode` y ejecuta `npm run app:release` desde la web. Para reintentar una publicación usa el **mismo archivo exacto**, mediante `--apk`; una recompilación puede generar otro hash y requiere un código nuevo. No se sobrescriben compilaciones públicas.
