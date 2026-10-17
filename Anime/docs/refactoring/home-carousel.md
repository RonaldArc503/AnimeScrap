# Extraccion del carrusel de Inicio

## Alcance

Se separo exclusivamente el carrusel de HomeFragment. No se cambiaron las
secciones dinamicas, recientes, historial, Continuar viendo ni Firebase.

- HomeCarouselRepository: cache de memoria compartida entre recreaciones,
  cache local existente y obtencion de banners.
- HomeCarouselController: adapter existente, indicadores, gestos, transiciones,
  temporizador y limpieza de la vista.
- HomeFragment: crea el modulo y delega carga, resume, pause y destroyView.

Los componentes estan en app/src/main/java/com/example/anime/home/.
No dependen del Fragment ni necesitan un Host con decenas de callbacks.
El controller recibe vistas concretas, el executor existente y un callback de navegacion.

## Comportamiento conservado

- AniList primero; Jikan complementa cuando hay menos de cuatro resultados;
  AnimeAV1 es la siguiente alternativa cuando siguen faltando resultados.
- Limites existentes: diez en las primeras etapas y ocho en la alternativa.
- Deduplicacion y enriquecimiento de imagenes de los proveedores originales.
- Clave local home_carousel y cache de una hora.
- Mostrar cache local vencida mientras se obtiene contenido actualizado.
- Copia de AnimeItem con la misma seleccion de campos que antes.
- Adapter, colores, dimensiones, indicadores y transiciones existentes.
- Desplazamiento automatico cada siete segundos.

## Protecciones de integracion

La lista del adapter solo se modifica en el hilo principal.
Cada carga tiene un token: los resultados de solicitudes reemplazadas o vistas
destruidas no se aplican a la interfaz.
El temporizador mantiene un unico avance pendiente, incluso si un callback del
ViewPager lo reinicia.
Al destruir la vista se quitan callbacks, listeners y adapter, y se liberan las
referencias visuales. Las consultas de red ya iniciadas no se cancelan aqui.
Se mantienen los executors y su cierre a cargo del Fragment.

## Validacion realizada

- Compilacion Java directa con JDK 17, destino Java 11, SDK y dependencias locales.
- 34 pruebas nuevas: cache, alternativas, temporizador, tokens y posicion centrada.
- 28 pruebas existentes del reproductor aprobadas.
- Comparacion con la version inicial: bloques ajenos al carrusel sin cambios.
- HomeFragment: 2170 -> 1779 lineas (391 menos).
- No se genero APK ni se ejecuto un build completo de Gradle.
- No se validaron proveedores en vivo ni la interfaz en un dispositivo.

## Comprobacion manual pendiente

1. Abrir Inicio y comprobar banners, imagenes, indicadores y carga.
2. Esperar el avance automatico de siete segundos.
3. Deslizar, mantener pulsado y soltar: comprobar pausa y reanudacion.
4. Abrir un banner y regresar: anime correcto y sin avances duplicados.
5. Enviar la app a segundo plano y regresar.
6. Probar sin conexion con banners ya guardados: conservar contenido disponible.
7. Salir mientras carga y volver: sin cierres ni resultados aplicados a otra vista.
8. Comprobar recientes, secciones y Continuar viendo como prueba de regresion.

La extraccion posterior de las secciones esta documentada en home-sections.md.
Su validacion manual es independiente de la del carrusel.
