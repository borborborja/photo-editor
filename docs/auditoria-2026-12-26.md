# Auditoría de Photo Editor

Verificación local del 26 de diciembre de 2026 sobre [la revisión 4bf633899397](https://github.com/borborborja/photo-editor/commit/4bf6338993979443756c7e0bb0175c3813c4bfe2). La revisión se centró en la distribución FOSS `default`, versión 1.29.0 (162), para Android 11 o posterior y ARM64.

## Qué se puede usar

- La biblioteca abre fotos, inicia la cámara, recupera proyectos y permite probar el editor con una imagen de ejemplo.
- En **Herramientas** se puede buscar por nombre, filtrar por categoría y marcar favoritas. Los ajustes tienen controles deslizantes, cambios finos y restablecimiento. La confirmación permanece accesible en pantallas compactas.
- **Capas** permite revisar, desactivar, ordenar, duplicar o borrar operaciones y editar sus máscaras. El historial incluye el revelado RAW y los cambios que afectan a las panorámicas. Las combinaciones compatibles se pueden guardar como estilos.
- **Exportar** permite guardar JPEG o PNG, compartir una imagen o crear un ZIP editable. Se puede elegir tamaño, calidad JPEG y tratamiento de metadatos. La exportación normal conserva el proyecto. El borrado posterior a la exportación JPEG requiere una confirmación aparte.

**Antes de cambiar de instalación**, guarda los proyectos importantes como ZIP. La versión actual abre los formatos 2 a 6 y guarda en el 6. Conserva el ZIP anterior si necesitas abrirlo en una versión antigua. El ZIP incluye la foto original con sus metadatos, incluso si has quitado la ubicación en un JPEG separado.

## Cómo probar el ejemplo

1. Instala la variante adecuada. Si ya hay una copia de Photo Editor, la variante debug permite mantener las dos instalaciones separadas.
2. En la biblioteca pulsa **Probar con una foto de ejemplo** o abre el archivo **Ejemplo-con-mascara.zip** que acompaña a la entrega local.
3. En el ZIP de ejemplo, entra en **Capas** y desactiva la capa **Ajustar** con el icono del ojo. Vuelve a activarla, toca su nombre y comprueba el brillo de +0,48.
4. Confirma los cambios y prueba **Exportar**. Para conservar las capas en otro dispositivo elige **Exportar proyecto editable**.

## Resultados reproducibles

| Comprobación | Resultado |
| --- | --- |
| JVM, variante debug | 580 superadas en 127 grupos de pruebas, sin omisiones |
| JVM, variante preview | 580 superadas en 127 grupos de pruebas, sin omisiones |
| Android 11, API 30, SwiftShader, GLES 3.0 | 42 superadas, 2 omitidas por GLES y 1 fuera del nivel de API |
| Android 16, API 36, SwiftShader, GLES 3.0 | 43 superadas, 2 omitidas por GLES |
| Android 16, API 36, GPU del equipo, GLES 3.1 | 45 superadas, sin omisiones |
| Android Lint sobre preview | 0 errores, 316 avisos y 1 sugerencia |
| Recursos | 1407 cadenas y 18 plurales en el idioma base y 12 variantes, sin omisiones. Se cargaron 31 LUT y 9 marcos |
| Distribución | Preview firmada para pruebas y release sin firma. Ambos APK usan R8 y contienen 7 bibliotecas ARM64. Se verificaron el paquete, la actividad de inicio, los permisos, las clases incluidas y la alineación de 16 KiB |

Las dos variantes de la JVM ejecutan los mismos casos. Las pruebas instrumentadas se ejecutan contra la aplicación debug. Se han contado los códigos de resultado individuales del ejecutor de Android. Dos pruebas de cálculo YUV exigen GLES 3.1. La prueba JPEG/R con mapa de ganancia requiere API 34. En las combinaciones compatibles se ejecutaron esos casos.

Durante el trabajo hubo cierres del propio emulador con aceleración de la GPU del equipo. El registro del emulador indicó pérdidas de contexto gráfico durante una batería de pruebas y también al apagarlo. Se reinició el emulador, se repitió la batería completa y se verificaron de nuevo la captura, la galería y el acceso a las fotos seleccionadas. La tabla incluye únicamente ejecuciones completas. La prueba de los controles de cámara verificó el disparador, la selección de modo, la parada con la vista previa inactiva y las etiquetas de accesibilidad con el tamaño de letra al 200 %.

La rama de partida tenía 562 archivos Kotlin y 202 archivos C++ con extensión `.cpp`, incluidos componentes de terceros. La primera batería JVM local produjo un fallo entre 524 pruebas al validar un shader con el NDK. La compilación de las pruebas de dispositivo también se detenía por llamadas incompatibles con la API de profundidad. Se revisaron las rutas principales, la compilación, los contratos, los archivos producidos y los errores observados. Las pruebas cubren casos concretos y no acreditan una revisión manual línea a línea de todas las bibliotecas.

Se revisaron además 284 archivos auxiliares del paquete. Se comprobó la sintaxis de 21 archivos Python y 9 scripts de shell, y se leyeron 185 XML, 15 JSON y 2 TOML. Se comprobó que los JSON no tuvieran claves duplicadas. Se decodificaron 52 imágenes PNG, JPEG, WebP y BMP, incluida la muestra JPEG de 12 bits de libjpeg-turbo. La comprobación de sintaxis no ejecuta las utilidades de investigación ni los scripts que cambian archivos o consultan servicios externos.

## Incidencias reproducidas y correcciones

| Incidencia | Corrección y comprobación |
| --- | --- |
| No se aplicaba la exposición en GLES 3.0 | Se separó el procesamiento de color del cálculo que exige GLES 3.1. Se comprobaron los píxeles de las 31 herramientas de imagen y el revelado RAW por separado. |
| Fallaban shaders en distintos controladores | Se corrigieron la indexación de salidas del fragmento y un identificador reservado. Se verificaron compilación, enlace y resultados en dos implementaciones gráficas. |
| Una edición con ruido cambiaba al renderizarla otra vez | Se fijó la semilla del editor. La prueba vuelve a crear las imágenes de trabajo y compara ambos resultados. |
| Una imagen semitransparente cambiaba de tono | Se corrigió el tratamiento del alfa premultiplicado y se comprobaron opacidad y color. |
| Un recorte solicitado a 720 px terminaba en 360 px | El cálculo de decodificación tiene en cuenta orientación, recortes sucesivos y tamaño final. Se comprobaron JPEG con EXIF, DNG y recortes pequeños sin ampliación. |
| Fallos al guardar o recuperar capas | El proyecto conserva una copia del original, las curvas tienen longitudes independientes y los recursos se guardan por referencia estable. Se comprueba que una LUT o superposición ausente impida la exportación antes de abrir el destino. |
| Un ZIP de Android 16 no se podía abrir en Android 11 | Se sustituyó la serialización dependiente del sistema por JSON tipado y se añadió lectura del formato anterior. Se importó un proyecto antiguo con máscara en Android 11, se exportó desde allí y se volvió a abrir en Android 16 con la capa y el brillo en +0,48. |
| La recuperación de la galería podía sobrescribir una importación simultánea | Se coordinó la escritura de los metadatos y se reservó la recuperación para las entradas ausentes. El problema se reprodujo en tres de tres arranques independientes. Tras el cambio, las cinco repeticiones conservaron las dos fotos distintas y la base de datos volvió al mismo número de registros después de cada prueba. |
| Tocar de nuevo el modo activo cerraba la cámara y podía guardar un MP4 sin imagen | Se evita reiniciar la cámara al repetir el modo o mientras se graba. El disparador espera a la vista previa y el grabador descarta los archivos sin fotogramas. Se probó la parada antes de recibir imagen y se grabó tras cuatro pulsaciones en el modo activo. |
| Después de pausar y reanudar, el MP4 continuaba solo con sonido | Se liberan los búferes de cámara que llegan durante la pausa sin enviarlos al codificador. Se detiene la entrada de audio y se calcula el tiempo de ambas pistas desde el primer fotograma. La prueba instrumentada codifica rojo, pausa con verde pendiente y reanuda con azul. Comprueba los tiempos y decodifica el primer y el último fotograma. Antes de la corrección no llegaba el azul. |
| Después de detener un vídeo corto, la cámara podía tardar más de dos segundos en terminar el guardado | Se coordinó el acceso al codificador entre la lectura de datos y la señal de fin. El cierre reintenta entregar el último búfer de audio y tiene un tiempo de espera limitado si el dispositivo deja de responder. |
| Se encontró un JPEG vacío tras el cierre abrupto de un emulador | No se pudo atribuir la causa a la aplicación. Se reforzó la escritura de fotos y vídeos locales antes de hacerlos visibles en la galería. Se comprobó el rechazo de un vídeo vacío y se comparó la copia de un MP4 byte por byte con el archivo generado. |
| Una panorámica perdía su encuadre al girar la pantalla | La aplicación conserva dirección, inclinación y zoom durante el cambio de disposición. Tras arrastrar la panorámica y girar a horizontal y de vuelta a vertical se comprobó que la zona visible coincidía píxel por píxel. |
| Se mostraba una toma distinta al recorrer una ráfaga | La caché de la portada excluye tomas explícitas. Se comparan los bytes de archivos del mismo tamaño y se prepara la nueva portada antes de sustituir la anterior. Se exportó una toma azul de una ráfaga con portada roja y se verificó el JPEG. Un fotograma dañado ya no exporta la portada en su lugar. |
| Apertura, focal y tiempo de exposición se perdían con algunas configuraciones regionales | Se separó el formato de almacenamiento de la presentación y se verificó el EXIF de archivos JPEG con decimales y tiempos fraccionarios. |
| Fallo al disparar con traducción ARM en emuladores x86 | Se corrigió la inicialización de afinidad de OpenMP para ese entorno. Se comprobaron capturas JPEG en ambos emuladores de Android 16. |

### Comprobación de una exportación real

En la aplicación optimizada de Android 16 se abrió el ZIP de ejemplo creado en Android 11. Se aumentó el brillo de +0,48 a +0,52 y se guardaron un JPEG de 1466 × 2000 píxeles y otro ZIP. Los bytes del original y de la máscara coincidían en los dos proyectos y el nuevo registró el valor modificado. El JPEG de la entrega permite comprobar el resultado sin instalar la aplicación.

También se instaló el APK optimizado en Android 11 desde cero. Se abrió un ZIP del formato 5 procedente de Android 16, con su máscara y el brillo en +0,48. Después se reveló el DNG sintético sin previsualización JPEG y se aplicó una exposición de −0,83. La aplicación no tenía permisos de cámara ni micrófono en esa instalación.

Se comparó el JPEG final con el original, sin incluir la transición de la máscara. El cambio medio de los tres canales RGB en una escala de 0 a 255 fue de +15,15 en los 76 182 píxeles con alfa de la máscara superior a 200 y +0,34 en los 2 786 610 con alfa inferior a 5. El suavizado y la compresión JPEG también pueden modificar píxeles del exterior. El paquete local incluye el cálculo reproducible en `pruebas/comprobar_ejemplo.py`.

## Interfaz y fluidez

La interfaz activa se separó en componentes de biblioteca, sesión, renderizado, gestos, herramientas, capas, persistencia y exportación. Se retiró la interfaz antigua que no tenía un punto de entrada. En vertical la foto queda encima de los controles y en horizontal la aplicación puede situarlos a un lado.

La biblioteca y la exportación miden el ancho de las etiquetas en el idioma seleccionado. Si los botones no caben en una fila, se apilan. Las miniaturas y las herramientas se ensanchan con la tipografía. En pantallas estrechas con letra grande se muestra **Editar** en la pestaña **Herramientas** y se conserva la etiqueta completa para accesibilidad.

Se comprobaron los temas claro y oscuro, una pantalla de 320 dp de ancho con escalas de letra del 125 % y del 200 %, el teclado al buscar herramientas y escribir texto, el cambio de orientación y la vuelta desde segundo plano. También se probaron la selección parcial de fotos en Android 16, la apertura desde otras aplicaciones y el selector de Android para compartir. No se envió ninguna imagen a terceros. La revisión de usabilidad se basa en recorridos reales sobre emuladores y en inspección visual.

Los filtros integrados se cargan a demanda. La caché de previsualizaciones conserva hasta ocho resultados intermedios dentro de un presupuesto de 32 MiB. El original, los búferes gráficos y la imagen visible consumen memoria adicional. Tras exportar o cerrar el editor se liberan los búferes grandes.

### Tiempo de procesamiento de los ajustes básicos

Se compararon dos compilaciones debug consecutivas, justo antes y después de simplificar el procesamiento de los ajustes básicos. Cada serie abrió un proceso y aplicó ocho cambios de exposición con contraste y saturación a una imagen sintética de 1280 × 960 píxeles. La primera llamada incluye la inicialización de la ruta gráfica. Las siguientes siete miden el coste de aplicar cada ajuste, leer una muestra y liberar la salida.

| Android 16 | Primera llamada, antes → después | Mediana de los siguientes ajustes, antes → después | Ajustes medidos por versión tras la inicialización |
| --- | ---: | ---: | ---: |
| SwiftShader, GLES 3.0 | 3324 → 403,5 ms | 447,5 → 23,5 ms | 14 |
| GPU del equipo, GLES 3.1 | 330,5 → 241 ms | 12 → 10 ms | 56 |

En software se alternaron cuatro series en orden ABBA. En la GPU del equipo, una GeForce RTX 2070 SUPER a través del emulador, se hicieron cuatro bloques alternando ABBA y BAAB. A corresponde al código anterior y B al optimizado. Las ocho muestras de color coincidieron en todas las series. La prueba instrumentada también compara una imagen semitransparente completa con la ruta general.

Hubo variación con GPU. Los ajustes individuales tardaron entre 8 y 42 ms antes y entre 7 y 55 ms después. La mediana mejoró, pero el máximo observado fue mayor. Estas cifras miden el procesamiento de color aislado, sin gestos, composición de la interfaz, decodificación ni escritura en disco. No predicen el rendimiento en un móvil concreto.

### Vídeo y arranque

En cuatro vídeos H.264 de 720 × 1280 grabados en el emulador de Android 11 sin audio, el primer fotograma duró 5,63 y 5,19 s antes del cambio en la ruta de color de la cámara. Tras el cambio duró 0,44 y 1,07 s. Se inspeccionaron las marcas de tiempo de los paquetes y se decodificaron los vídeos. Estas mediciones no certifican una frecuencia de fotogramas ni el funcionamiento del micrófono en un teléfono. Una comparación anterior de ocho arranques por configuración tampoco mostró una mejora clara en el arranque en frío de toda la aplicación.

### Grabación con pausa y reanudación

El contador de las dos interfaces de cámara usa el tiempo activo del grabador. Se inicia con la primera imagen, muestra un indicador de pausa y reserva espacio para la hora y los avisos de privacidad de Android. En una toma de desarrollo el indicador se mantuvo en 00:03 durante la pausa y marcó 00:05 antes de guardar un vídeo de 5,49 segundos. Los controles de inicio, pausa, reanudación y parada tienen etiquetas accesibles. Si la grabación no produce un archivo, la aplicación lo comunica.

El fallo se reprodujo en dos grabaciones de Android 16. La primera incluyó una foto durante la toma. El vídeo duró 3,615 s y el audio 7,360 s. Al repetir sin sacar la foto, el vídeo duró 2,973 s y el audio 7,296 s. En ambos archivos faltaba el tramo de imagen posterior a la pausa.

Después de corregirlo se grabaron archivos MP4 de 720 × 1280 con vídeo H.264 y audio AAC estéreo a 48 kHz. En las pruebas de desarrollo la diferencia absoluta de duración de las pistas fue de 4,45 ms con una pausa, 13,36 ms con tres y 3,72 ms con cinco pausas rápidas. También se detuvo la grabación durante la pausa y se grabó sin interrupciones. Se comprobaron la decodificación y el orden de las marcas de tiempo de cada pista. Al volver a conectar la cámara puede quedar un intervalo más largo entre dos fotogramas de la transición.

En una prueba adicional de la variante optimizada durante una compilación simultánea, cinco pausas rápidas dieron una diferencia de 208 ms entre pistas. Se observaron intervalos irregulares en los últimos fotogramas de esa toma. Es un caso a repetir con cámara física y el dispositivo bajo carga.

En la variante optimizada que precedió al ajuste de la espera de guardado, se repitió la grabación sin compilar a la vez. La diferencia fue de 9,81 ms con una pausa, 6,48 ms con tres y 11,60 ms con cinco. Se han conservado tanto la serie intermedia como la de la entrega final para poder comparar las condiciones.

En el APK optimizado de la entrega, la diferencia absoluta fue de 19,96 ms con una pausa, 13,91 ms con tres, 21,01 ms con cinco pausas rápidas, 5,17 ms al detener durante la pausa y 7,13 ms al grabar sin interrupciones. En otra toma se repitió la pulsación sobre el modo activo y se verificó el contador. Se decodificaron las dos pistas y se comprobó el orden de sus marcas de tiempo.

Estas cifras comparan la duración total de las pistas. El emulador tenía desactivado el audio del equipo, por lo que la calidad del micrófono y la sincronía perceptible deben comprobarse en un teléfono. El archivo `pruebas/video.csv` de la entrega local detalla las duraciones, el número de fotogramas y el intervalo máximo de cada prueba.

### Tiempo para guardar un vídeo

Al terminar una grabación continua, el guardado podía retrasarse aunque las dos pistas estuvieran completas. En el registro de Android aparecían esperas de 558 y 1905 ms al entregar la señal de fin del vídeo y del audio. La causa era el acceso repetido del lector a los codificadores mientras el cierre esperaba turno. Se sustituyeron los monitores por exclusión mutua de corrutinas y se trasladaron las lecturas bloqueantes a los trabajadores de entrada y salida.

La comparación se hace con dos APK optimizados en el mismo emulador de Android 16, ocho tomas consecutivas de unos 2,5 s por versión, con vídeo H.264 de 720 × 1280 y audio AAC. Se mide el tiempo desde una marca de Android inmediatamente anterior a la pulsación de Detener hasta la confirmación de guardado. El intervalo incluye el envío de la pulsación y la escritura del archivo. Los tiempos se recogen en `pruebas/guardado-video.csv` de la entrega local.

En las ocho tomas anteriores al cambio, la mediana fue de 1107 ms y el intervalo de 470 a 2648 ms. Con el cambio, la mediana fue de 84 ms y el intervalo de 59 a 94 ms. Se decodificaron las dos pistas de las 16 tomas. Son resultados de un solo emulador y las dos series fueron sucesivas, por lo que su magnitud puede variar en otros dispositivos.

## Entrega y límites

Las variantes preview y release utilizan R8. Se actualizó el complemento de Android a 8.13.2 para la versión de Kotlin del proyecto, siguiendo la [tabla de compatibilidad de Android](https://developer.android.com/build/kotlin-support) y las [notas de la versión](https://developer.android.com/build/releases/agp-8-13-0-release-notes). Se comprobó el acceso limitado a la galería con el [modelo de permisos de fotos seleccionadas](https://developer.android.com/about/versions/14/changes/partial-photo-video-access).

Se revisaron las API de [resultados de cámaras físicas](https://developer.android.com/reference/android/hardware/camera2/TotalCaptureResult), [decodificación de regiones](https://developer.android.com/reference/android/graphics/BitmapRegionDecoder) y [transiciones de actividades](https://developer.android.com/reference/android/app/Activity). Se mantiene una ruta compatible con Android 11 cuando el método nuevo requiere una versión posterior.

- **Preview** está optimizado y usa el identificador `org.foss.photoeditor`. El APK local está firmado con la clave de pruebas incluida en el repositorio. Si ya hay una instalación firmada con otra clave, usa **debug** (`org.foss.photoeditor.debug`) para probar la aplicación en paralelo. Evita desinstalar la anterior sin guardar tus proyectos. El archivo **release** se entrega sin firma para distribución. No se usaron claves de publicación ni se publicó ninguna versión.
- Las pruebas se hicieron en emuladores con traducción ARM64 y cámara emulada. Quedan fuera de esta verificación los sensores y controladores físicos de cada fabricante, los RAW propietarios de todas las cámaras, el uso de un micrófono físico y los servicios opcionales que dependen de Internet.
- La compatibilidad RAW depende del formato y del sensor. Se probó un DNG sintético con datos RGGB y sin JPEG incrustado, además de un mosaico de prueba. En las exportaciones grandes siguen importando la memoria disponible y el límite de textura del dispositivo.
- El primer análisis local de Android Lint mostró 674 avisos y 55 sugerencias. Quedan 316 avisos y 1 sugerencia. Entre los más frecuentes hay 113 sobre recursos posiblemente sin uso, 65 recomendaciones de extensiones de Kotlin y 36 sobre la posición de parámetros en componentes de Compose. Los recursos referenciados por nombre desde plantillas requieren revisión antes de borrarlos. Cuatro avisos de alineación se refieren a dependencias x86_64 que no se distribuyen en los APK ARM64. Se verificaron los segmentos ELF de cada biblioteca incluida.
- La compilación limpia anterior al empaquetado señaló una llamada Kotlin obsoleta en `ApplyLutActivity.kt`. Se mantiene la lectura genérica de extras de formatos heterogéneos que envían otras aplicaciones. Es un aviso del compilador, separado de los resultados de Lint. Al combinar manifiestos, Gradle también avisa del espacio de nombres compartido por dos módulos de LiteRT y de dos órdenes preventivas para quitar permisos que ya estaban ausentes. Se comprobó que los APK no piden acceso al estado del teléfono ni escritura general en almacenamiento externo.
- Los dos proveedores MGC siguen exportados para mantener la integración con cámaras externas. La revisión de los permisos y de los APK comprueba la configuración de entrega. No constituye una auditoría de seguridad independiente ni una certificación de F-Droid.

El ZIP del código contiene el proyecto y las pruebas. Se excluyeron los archivos de compilación, la configuración local del SDK, dos cachés de CMake de Windows incluidas en la base y los permisos locales de una herramienta de desarrollo. Se conservó la clave de pruebas pública que necesita el proyecto. El parche se aplica desde la raíz de la revisión de partida con `git apply --binary cambios-4bf6338.patch`.

Las [instrucciones de compilación](../FOSS_BUILD.md), los [controles de calidad](../QUALITY.md) y la [guía de formatos RAW](../RAW_COMPATIBILITY.md) permiten repetir las comprobaciones. Los cambios se mantienen en el espacio de trabajo local.
