# Estado y requisitos de RUTA CLARA AI

## Requisitos confirmados
- Aplicación completamente en español.
- Máxima rapidez en detección, análisis, cálculo y decisión, sin sacrificar exactitud.
- La voz hablada por la burbuja DE debe sonar más pausada (referencia inicial: 0.9x; rango deseado 0.8x–1.0x).
- La velocidad de reproducción de audio dentro de la aplicación es un control independiente y debe poder aumentarse sin modificar la velocidad de la voz de DE.
- Modo asistido como modo inicial de prueba; modo automático solo cuando sea compatible y permitido.
- Leer ofertas en orden vertical, de arriba hacia abajo, procesándolas una por una.
- Mantener internamente una ficha independiente por oferta: importe, recogida, destino, kilómetros y tiempo. Nunca mezclar datos; estos datos no se muestran en el icono flotante.
- Mantener una cola ordenada que se actualice al aparecer o desaparecer ofertas y evite procesar repetidamente la misma oferta.
- Empezar a decidir sobre la primera oferta sin esperar a terminar la lista completa.
- Antes de cualquier acción, verificar internamente que la oferta sigue visible y que la acción corresponde inequívocamente a esa oferta. Esta comprobación no debe generar una lista o cuadro visible.
- Aplicar siempre tarifa mínima por kilómetro y distancia máxima de recogida configuradas.
- La voz no debe bloquear la detección ni el análisis de ofertas siguientes.
- ÚNICO elemento flotante visible: un ícono/círculo pequeño y compacto, tipo mascota/logo, que sirve para activar o desactivar el asistente.
- El círculo flotante no muestra texto, importes, ofertas, listas, paneles ni cuadros. La lectura y el análisis ocurren en segundo plano.
- No crear ni mostrar un cuadro flotante, panel flotante o lista visual de ofertas.
- Icono de aplicación de RUTA CLARA AI separado del muñeco flotante, visible en el lanzador y en la APK.
- Mensaje de activación: “RUTA CLARA AI activado. Estoy listo para analizar tus viajes”.

## Evidencia del código revisado en esta revisión
- La interfaz flotante solicitada es exclusivamente el círculo pequeño; cualquier referencia anterior a un panel/lista flotante queda descartada.
- Existe un servicio Android de accesibilidad y un servicio de ventana flotante.
- El flotante utiliza el recurso `ruta_clara_mascot.webp`.
- Se añadió deduplicación de eventos de pantalla idénticos para evitar repetir análisis cuando Android emite cambios redundantes.
- Se añadió un diseño vectorial separado para el icono de la aplicación; el flujo de compilación lo convierte a PNG antes de generar el proyecto Android.

## Pendiente de implementación y validación
- El lector todavía debe separar de forma fiable varias tarjetas de oferta, ordenarlas verticalmente y mantener una cola con datos independientes.
- Mantener la interfaz flotante limitada al círculo pequeño; no agregar panel, cuadro ni lista de ofertas.
- La voz debe anunciar decisiones sin bloquear el procesamiento de las siguientes ofertas.
- No se debe habilitar aceptación automática por lotes: primero debe verificarse la identidad y vigencia de cada oferta y la compatibilidad de la plataforma.
- Probar el icono generado, la mascota flotante, lectura real de ofertas, cálculos, velocidad de la voz DE, consumo de batería y permisos en el Motorola del usuario.
- Implementar y validar por separado el control de velocidad de reproducción de audio de la aplicación cuando exista un reproductor de audio; no reutilizar ni modificar la velocidad TTS de la burbuja DE.
- Generar y validar una nueva APK antes de compartirla.

## Reglas de seguridad
- No almacenar contraseñas ni tokens en el repositorio.
- No automatizar acciones en aplicaciones externas si no hay compatibilidad técnica y autorización.
- Si falta un dato o hay ambigüedad entre ofertas, no aceptar ni rechazar automáticamente.
- Configurar y probar la aplicación con el vehículo detenido.

## Controles de audio separados (corrección de requisito)
- Voz de la burbuja DE: control TTS propio, ajustado inicialmente a 0.9x en Android (`TextToSpeech.setSpeechRate`) y en el saludo de la app (`expo-speech`). Este ajuste afecta únicamente la voz del asistente.
- Reproducción de audio dentro de la aplicación: debe tener su propio control de velocidad, independiente del TTS de DE. En la revisión del código actual no se encontró un reproductor de audio ni una función de cambio de velocidad de reproducción; por eso este control sigue pendiente y no se declara implementado.
- No llamar a este requisito “voz a 2x”: esa descripción era incorrecta para la voz de la burbuja.
