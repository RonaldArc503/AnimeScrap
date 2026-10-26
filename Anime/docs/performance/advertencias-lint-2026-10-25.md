# Advertencias Lint revisadas — 25 de octubre de 2026

Resultado: **0 errores y 832 advertencias** en debug y benchmark. No se añadió baseline ni supresión global.

El inventario siguiente cubre todos los IDs del XML final. Revisar un aviso no significa que esté corregido: se indica la decisión y el alcance pendiente.

| Diagnóstico | Cantidad | Revisión / siguiente acción |
|---|---:|---|
| `HardcodedText` | 217 | Localización: textos literales; migración por pantalla, sin cambiar toda la copia durante esta reparación. |
| `DefaultLocale` | 172 | Revisar normalización de identidades y consultas bajo otras locales; no cambiar 172 conversiones sin pruebas de compatibilidad. |
| `SetTextI18n` | 111 | Localización y formato de textos dinámicos; conservar el contenido actual y migrar por flujo. |
| `UnusedResources` | 102 | Mantenimiento: comprobar referencias dinámicas y variantes antes de borrar recursos. |
| `NotifyDataSetChanged` | 32 | Rendimiento: priorizar listas medidas con trabajo costoso; Inicio/detalle ya usan los cambios de fases anteriores. |
| `SmallSp` | 30 | Accesibilidad: probar escalado de fuente y legibilidad en el dispositivo; no es un cierre confirmado. |
| `RtlHardcoded` | 29 | Dirección visual: distinguir controles físicos de lectura LTR/RTL de la dirección de la interfaz. |
| `Overdraw` | 26 | Rendimiento: revisar con perfil GPU antes de quitar fondos que evitan parpadeos. |
| `ContentDescription` | 14 | Accesibilidad: describir controles e identificar imágenes decorativas por pantalla. |
| `IconLauncherShape` | 10 | Identidad visual: revisar iconos adaptativos fuera del alcance de esta corrección de fluidez. |
| `ObsoleteSdkInt` | 8 | Mantenimiento: simplificar condiciones después de verificar el minSdk y las rutas alternativas. |
| `RtlSymmetry` | 8 | Localización visual: validar márgenes y alineaciones con una interfaz RTL. |
| `Autofill` | 7 | Entrada de datos: revisar hints de autocompletado sin alterar autenticación. |
| `ApplySharedPref` | 6 | Persistencia: revisar cada commit síncrono; algunas rutas requieren confirmación antes de continuar. |
| `GradleDependency` | 6 | Dependencias: evaluar actualizaciones por separado; no actualizar Media3 y cambiar su política de búfer a la vez. |
| `UselessParent` | 6 | Rendimiento de layout: conservar anclas, tamaños e insets al retirar contenedores. |
| `UnusedAttribute` | 5 | Compatibilidad: atributos ignorados en APIs antiguas requieren validar la alternativa visual. |
| `IconDuplicates` | 5 | Recursos: iconos normal/redondo duplicados; verificar identidad visual antes de consolidar. |
| `ClickableViewAccessibility` | 5 | Accesibilidad: revisar performClick y acciones equivalentes en gestos propios. |
| `SetJavaScriptEnabled` | 4 | Necesario para dos renderers de Calendario y dos fixtures de vídeo debug; revisar límites de navegación y puentes JS, no desactivarlo sin reemplazo. |
| `DiscouragedApi` | 3 | Compatibilidad: quedan orientación fija e introspección de dimensiones del lector; scheduleAtFixedRate se sustituyó por retardo tras completar. |
| `UseCompoundDrawables` | 3 | Layout: optimización menor que requiere comparar medidas y controles. |
| `TypographyEllipsis` | 3 | Texto: normalizar puntos suspensivos en una entrega de copia/localización. |
| `InternalInsetResource` | 2 | Lector: migrar a WindowInsets conservando posición exacta y espacio útil, con matriz de API y orientación. |
| `UseSwitchCompatOrMaterialCode` | 2 | Tema y accesibilidad: migración de switches debe incluir Java, XML y persistencia; funcionamiento actual probado. |
| `UseSwitchCompatOrMaterialXml` | 2 | Tema y accesibilidad: mismo control anterior, diagnóstico en XML. |
| `Typos` | 2 | Revisados: momento es español correcto y AnimeAV1 es una marca; no aplicar sugerencias inglesas automáticamente. |
| `TrustAllX509TrustManager` | 2 | P1 seguridad pendiente: el cliente multimedia acepta cadenas sin validarlas. Sustituir confianza global por validación TLS, verificando proveedores. |
| `DisableBaselineAlignment` | 2 | Rendimiento de layout: revisar filas de estadísticas y su alineación visual antes de cambiar. |
| `CustomSplashScreen` | 1 | Arranque: la pantalla propia coordina sesión/mantenimiento; migrar sin perder esas comprobaciones ni alterar la referencia de medición. |
| `InflateParams` | 1 | Lector: diálogo de capítulos infla sin padre; revisar LayoutParams al modificar ese diálogo. |
| `LockedOrientationActivity` | 1 | Compatibilidad en pantallas grandes: pendiente matriz tablet/TV antes de cambiar la orientación de reproducción. |
| `SourceLockedOrientationActivity` | 1 | Misma decisión anterior aplicada desde el controlador fullscreen. |
| `PluralsCandidate` | 1 | Localización: revisar resumen de paginación y caso singular antes de introducir plurales. |
| `CustomX509TrustManager` | 1 | Mismo riesgo TLS que los dos avisos TrustAll; no son tres vulnerabilidades independientes. |
| `StaticFieldLeak` | 1 | Revisado: pendingContext recibe getApplicationContext, no Activity; no se demuestra fuga. Seguir observando memoria. |
| `IconLocation` | 1 | Recursos: bitmap de icono en drawable sin densidad; revisar escalado y empaquetado con los iconos. |

Los detalles de archivos y líneas están en los XML de evidencia `phase7/lint-final-debug.xml` y `phase7/lint-final-benchmark.xml`. El aviso estático de contexto no sustituye un perfil de fugas. La política TLS permisiva es un riesgo confirmado por lectura de código; su corrección queda identificada y no se considera resuelta por obtener cero errores Lint.
