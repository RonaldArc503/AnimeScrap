# Detalle de favoritos: respaldo de JKAnime a AnimeAV1

Fecha: 22 de octubre de 2026.

## Causa y cambio

Perfil enviaba al detalle la URL y la fuente guardadas en el favorito. `AnimeDetailActivity` intentaba cargar JKAnime sin capturar su fallo para buscar una alternativa en AnimeAV1. El error llegaba directamente a la pantalla.

La carga ahora intenta AnimeAV1 cuando JKAnime falla o devuelve un detalle sin título o episodios válidos. Busca una ficha real del catálogo por el título guardado y, como segunda consulta, por las palabras del slug original. Acepta igualdad de título normalizado o del slug; rechaza otra temporada, fichas ambiguas, dominios ajenos y URLs de episodios. Nunca construye una URL supuesta de AnimeAV1.

Solo guarda el enlace alternativo cuando su detalle cargó correctamente. La caché conserva ese enlace durante siete días y las siguientes aperturas consultan directamente el detalle de AnimeAV1, incluyendo su caché de memoria/Room. El favorito guardado no se reescribe. Al cambiar de proveedor se descartan las URLs adicionales de temporadas de JKAnime, para evitar cargar episodios del proveedor anterior.

El cambio está en el cargador compartido del detalle, por lo que también cubre otras entradas que abran una URL de JKAnime. Conserva la protección contra solicitudes simultáneas y la restauración del detalle desde caché.

## Validación

- `:app:assembleDebug`: correcto.
- `:app:minifyReleaseWithR8`: correcto.
- 61 pruebas seleccionadas: cero fallos y cero errores. Incluyen diez casos del respaldo, estado de solicitudes del detalle, mutaciones de favoritos y regresiones del calendario.
- Los casos del respaldo comprueban JKAnime operativo sin consultas adicionales, fallo HTTP, respuesta vacía, selección de la URL real de AnimeAV1, temporadas distintas, ambigüedad, validación de dominio/ruta, recuperación por slug, fallo de ambos proveedores y ausencia de coincidencia.
- La revisión automática bloqueó el comando de instalación y apertura de la compilación de prueba en el Redmi; devolvió únicamente `blocked by policy`. No se confirmó la instalación de esta compilación ni el flujo en el dispositivo.

## Límite

Si ninguna fuente funciona o AnimeAV1 no ofrece una coincidencia segura, se mantiene el error de detalle. Los nombres distintos y slugs distintos requieren otra evidencia de identidad; no se elige un resultado solo por parecido.
