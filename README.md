# Foco 1.7 para Android

[Descargar Foco 1.7 para Android (APK)](https://github.com/gsepulveda-cl/Foco/releases/download/v1.7/Foco-1.7.apk)

[Capturas de pantalla](Capturas/)

Foco fotografía un cuestionario en un monitor y envía los JPEG directamente a la API de OpenAI. Funciona desde Android 8. No hace OCR local ni necesita un servidor en el PC.

## Cambios en Foco 1.7

El límite aumenta de 30 a 60 fotos por sesión y de 20 a 200 MB por lote. Las fotos se guardan temporalmente en almacenamiento privado, en lugar de memoria RAM, y se eliminan al iniciar otra lectura o cerrar la sesión.

La cámara captura directamente con prioridad de calidad y resolución objetivo de 3264 × 2448 píxeles, según el teléfono. El JPEG original se envía sin reducción ni recompresión y esta opción viene activada por defecto. Se incorpora enfoque automático en zonas de detalle y enfoque al tocar, comprobación de nitidez, reintento automático ante desenfoque y ampliación con dos dedos o doble toque.

Es una versión de prueba que aún no está terminada. La comprobación del enfoque con un teléfono físico sigue pendiente.

## Preparación

1. Instala **Foco-1.7.apk** sobre la versión anterior y concede acceso a la cámara. Para que el visor gire, activa la rotación automática de Android.
2. Abre el engranaje y añade tu clave de API de OpenAI. **Guardar cifrada en este teléfono** es opcional. Si no lo marcas la clave queda solo en memoria. Con **Quitar** eliminas la copia guardada. La app no incluye ninguna clave.
3. En **Destino** puedes pegar un ID `conv_…` o un enlace `https://api.openai.com/v1/conversations/conv_…` del proyecto de tu clave. Foco comprueba el destino antes de vincularlo. Si un vínculo falla, el destino anterior permanece configurado. Con **Nueva por examen** se crea una conversación independiente para cada nuevo envío.
4. Elige el modelo y el razonamiento. Deja activados **Captura automática** y **Enviar tras 10 s sin confirmar** para usar la app sin tocar el teléfono. Con la clave guardada el flujo puede arrancar al abrir la app. Evita apuntar a contenido privado.

Los [enlaces compartidos de ChatGPT](https://help.openai.com/en/articles/7925741-sharing-conversations-and-scheduled-tasks-in-chatgpt) y las URL de chats personales son distintos de los identificadores de [conversaciones de la API](https://developers.openai.com/api/docs/guides/conversation-state). El enlace de la API sirve para pegarlo en Foco. Requiere autorización del proyecto y no abre un chat de chatgpt.com.

## Pausa, finalización y comando de voz

- El botón redondo **Ⅱ** pausa las capturas y detiene la cuenta por falta de avance. Puedes seguir viendo el encuadre. **▶** reanuda el escaneo y vuelve a contar el tiempo sin avance tras estabilizar la imagen. Las fotos anteriores se conservan incluso si giras el teléfono.
- **✓ Finalizar** mide 156 × 60 dp. Puedes pulsarlo desde la primera foto, incluso si la captura está en pausa. Mantiene el flujo de confirmación o revisión elegido.
## Control por voz

Abre **Configuración → Control por voz**. El micrófono solo se habilita al activar una función y conceder permiso. Cada acción tiene un interruptor independiente. La primera vez, espera a que aparezca **Voz** junto al contador. Habla con claridad y mantén la página quieta hasta que se actualice el contador.

- **Tomar foto** usa «Foco, capturar» inicialmente. Se puede usar en modo automático o manual. Para controlar cada toma únicamente por voz, desactiva **Captura automática**.
- **Enviar fotos** usa «Foco, enviar» inicialmente. Con clave activa y fotos capturadas, la frase envía el lote directamente sin esperar la confirmación. También funciona durante la confirmación. Si cancelaste un envío, debes autorizarlo en la revisión.
- Toca el texto entre comillas para editar la frase. Se admiten de 1 a 5 palabras en español que reconozca el modelo local. Las dos frases deben ser distintas. **Restablecer** recupera la frase inicial en el editor. Pulsa **Guardar** para aplicar el cambio.
- **Capturar al decir el número** permite decir «doce» o «pregunta doce». Foco etiqueta la foto de ese encuadre o hace una toma si falta. La etiqueta aparece en la revisión y se añade como referencia para la IA junto a los JPEG. Si una pregunta ocupa varias fotos, repite el mismo número después de avanzar. Cada imagen nueva se etiqueta como parte de la misma pregunta. Foco evita duplicar un encuadre que reconoce como idéntico y pide al modelo que reúna las partes antes de dar una sola respuesta. El contador de progreso muestra el número más alto registrado. Si hay un error, toca el contador y después el encabezado de una foto para editar el número o quitarlo antes del envío.
- **Última pregunta** comparte el número final de Configuración → Captura. Con la numeración por voz activa y un número final de 1 a 999, una pausa larga ya no finaliza la lectura. Cuando dices el número final, la app guarda la foto y espera el tiempo sin avance configurado, 15 segundos de forma predeterminada. Si faltan partes, desplaza la página y vuelve a decir el mismo número. Cada nueva parte reinicia la cuenta. Al terminar, pasa a la confirmación o revisión según tus ajustes. No exige que estén todos los números intermedios. Si lo dejas vacío, se mantiene el cierre por tiempo. Sigue vigente el límite de 60 fotos o 200 MB.
- La voz funciona localmente con Vosk. El audio se procesa en memoria y no se transmite. La pausa, el cambio de sección y el paso a segundo plano detienen la escucha. En la confirmación solo funciona el envío. Elige una frase de envío poco habitual, porque el ruido y las voces cercanas pueden provocar errores de reconocimiento y un envío tiene coste.

## Una pregunta en varias fotos

Por ejemplo, si la pregunta 10 es la última y el enunciado y las alternativas ocupan dos pantallas, sigue estos pasos.

1. Encuadra el enunciado y di «diez». Espera a que se actualice el contador antes de desplazarte.
2. Baja la página dejando parte de la imagen anterior a la vista y vuelve a decir «diez». Espera a que el visor indique dos partes.
3. Si deseas comprobar la numeración, toca el contador. Verás la pregunta, la parte y el total de fragmentos en cada foto. Si prefieres el envío automático, deja la página quieta después de la última parte. Con los tiempos predeterminados, se espera 15 s sin avance y después 10 s de confirmación. Puedes adelantar el envío mediante tu frase configurada.

## Foto original y ampliación

**Configuración → Captura → Enviar foto original** está activado por defecto. Foco solicita una fotografía JPEG a CameraX con prioridad de calidad y resolución objetivo de 3264 × 2448. Cada teléfono negocia la resolución disponible según el objetivo y sus capacidades. La captura incluye todo el encuadre. La app conserva los bytes que entrega CameraX y envía esa foto en la consulta sin recortar, redimensionar ni recomprimir. Las rotaciones del visor y las miniaturas corresponden solo a la presentación local. Los metadatos que incluya la cámara pueden ir en el JPEG. Si desactivas la opción, Foco puede ajustar el encuadre, aplicar la orientación y volver a codificar las siguientes fotos.

La cámara principal es la opción predeterminada si todavía no has elegido una lente. Si habías activado el gran angular y el texto queda pequeño, desactívalo en Captura. Toca las letras para enfocar esa zona. Durante la toma espera a que aumente el contador antes de bajar la página.

Para verificar la foto toca el contador y abre la imagen. Pellizca, arrastra o toca dos veces para inspeccionar el texto. La miniatura solo sirve para encontrar la toma. Con **Enviar tras 10 s sin confirmar** desactivado puedes revisar las fotos con calma.

## Enfoque antes de guardar

Después de un comando de captura, deja el móvil quieto y conserva la misma página hasta que cambie el contador o el número de pregunta. Foco solicita enfoque al objetivo si lo admite y comprueba los bordes en dos imágenes consecutivas. Además analiza las transiciones de contraste del JPEG por zonas antes de añadirlo al lote. En cámaras sin control de enfoque utiliza la comprobación de nitidez. Si falta nitidez, reintenta sin avanzar el contador ni enviar esa toma. La pausa cancela la toma pendiente.

Si se queda enfocando, ajusta la distancia al monitor, aumenta el zoom del navegador o desactiva el gran angular. Toca una zona con texto en el visor para elegir el punto de enfoque. La comprobación visual es una estimación. Las imágenes con poco contraste, reflejos o muy poco texto pueden resultar difíciles de evaluar.

## Captura sin botones

- Apunta al monitor y espera a que el contador aumente. En **Configuración → Captura** puedes usar el gran angular si el teléfono lo ofrece, ajustar el encuadre y activar **Retardar la primera foto** de 1 a 120 segundos. El temporizador aparece solo antes de la primera toma. En modo manual comienza al pulsar el disparador.
- Foco busca una zona con detalle cuando la imagen se estabiliza. También puedes tocar el visor para volver a enfocar. Algunos objetivos tienen foco fijo. Deja un poco de solapamiento al bajar y haz pausas de unos dos segundos. El contador muestra las fotos guardadas.
- La app compara luminosidad y contraste para detectar páginas repetidas o cambios. En el modo de cierre por tiempo, tras **15 s sin avance** pasa a la confirmación. Puedes ajustar el intervalo de 5 a 120 s. Una pausa larga antes del final también puede activarlo. La app no lee los números para determinar la última página.
- El botón **✓ Finalizar** termina la secuencia antes. Toca el contador para revisar las fotos, añadir más o quitar alguna. El límite es de 60 fotos o 200 MB. En el límite se pasa a revisión.
- Con el envío automático activo y la clave disponible, **Enviar ahora** adelanta la consulta y **No enviar** cancela el envío automático de ese lote. Si no eliges ninguna opción, al cabo de **10 segundos** se envían las fotos. Esta cuenta se pausa si la aplicación pasa a segundo plano. Sin clave o con el envío automático desactivado se abre la revisión manual.
- Al terminar se ven solo el número y la alternativa, por ejemplo **1 · B**. Una raya indica una pregunta ausente, incompleta o sin opción identificable. La app admite varias opciones por pregunta. El modelo puede equivocarse. Toca una respuesta de la sesión activa para ver la zona estimada en las fotos. Los valores de número final y cantidad de alternativas son opcionales.

## Fuentes e historial

En **Fuentes en OpenAI → Subir archivos** selecciona hasta seis PDF, PPT o PPTX, con un total de hasta 48 MB. Se suben al proyecto de OpenAI al seleccionarlos. Para diapositivas con gráficos, exporta a PDF y conserva así su representación visual. [Guía de archivos de OpenAI](https://developers.openai.com/api/docs/guides/file-inputs).

Usa **Crear conversación con estas fuentes** para vincularla como destino. También puedes pegar un enlace en **Destino** para continuar una conversación existente con sus documentos. **Adjuntar fuentes a los envíos** incorpora los archivos activos mediante sus identificadores. Foco recuerda las referencias ya incorporadas por la app a una conversación. Al desvincular un archivo, se conserva en OpenAI y en los contextos anteriores. Elige una conversación nueva y desactiva adjuntos para empezar sin esos materiales. Los índices locales antiguos se conservan y solo aportan extractos si eliges temas y activas la búsqueda local.

En **Configuración → Historial de exámenes** hay una entrada por envío iniciado desde este teléfono, con fecha, título y respuestas para leer sin conexión. Las consultas que no dieron una respuesta utilizable quedan marcadas. Al abrir una entrada se puede copiar el enlace, elegirla como destino para próximos envíos o editar el título. El título se guarda en los metadatos de la conversación de la API y se actualiza para las lecturas locales de la misma conversación. No se importan chats de otras apps. El historial local se pierde al borrar datos o desinstalar.

En el historial pulsa **Seleccionar**, marca las entradas y toca **Borrar selección** para eliminar solo esas actividades. **Borrar todo** vacía el historial de este teléfono. Ambas opciones requieren confirmación. Las conversaciones, los archivos de OpenAI, la configuración y el lote activo se conservan.

## Coste y privacidad

Las consultas usan la facturación de la API. Reutilizar conversaciones extensas o adjuntar documentos grandes puede incrementar el coste y alcanzar el límite de contexto. Si una solicitud se interrumpe, el servicio podría haberla procesado. Un reintento puede generar otro cargo.

Las fotos se guardan temporalmente en una carpeta privada de Foco excluida de copias de seguridad. Se suben por bloques en una sola solicitud. Quitar una imagen borra su archivo. Al iniciar otra lectura o cerrar la sesión se eliminan los JPEG de esa serie. Si Android interrumpe el proceso, se limpian los archivos huérfanos al volver a abrir Foco. El historial no conserva los JPEG locales. OpenAI recibe las fotos y conserva el contenido de las conversaciones y archivos según sus [controles de datos](https://developers.openai.com/api/docs/guides/your-data). Iniciar otra lectura no borra datos de OpenAI. Los títulos y alternativas se guardan en el almacenamiento privado de la app. Android Keystore protege la clave guardada con AES-GCM, pero la app necesita usarla en el dispositivo. Esta versión es para uso personal en un teléfono de confianza. Para distribución pública se recomienda un servidor que gestione las credenciales según la [guía de seguridad de OpenAI](https://help.openai.com/en/articles/5112595-best-practices-for-api-key-safety).

## Pruebas y compilación

Abre **Prueba en monitor.html** en el PC. Las respuestas de referencia son C, B y A. Para probar la captura sin costo quita la clave primero. El proyecto usa Java 17, Android SDK 35, CameraX, PDFBox para Android y OkHttp. Ejecuta `gradlew.bat assembleDebug testDebugUnitTest lintDebug`. Con rutas acentuadas en Windows los archivos generados se guardan en `GRADLE_USER_HOME/foco-build`. La firma se mantiene fuera del proyecto. Las pruebas instrumentadas se ejecutan en un emulador de prueba sin datos personales con permiso de cámara. Usan una API simulada y restablecen las preferencias de la instalación de prueba.
