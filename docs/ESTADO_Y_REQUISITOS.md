# Estado y requisitos de RUTA CLARA AI

## Requisitos confirmados
- Aplicación completamente en español.
- Máxima rapidez en detección, análisis, cálculo, decisión y respuesta por voz, sin sacrificar exactitud.
- Modo asistido como modo inicial de prueba; modo automático solo cuando sea compatible y permitido.
- Leer ofertas en orden vertical, de arriba hacia abajo, procesándolas una por una.
- Mantener una ficha independiente por oferta: importe, recogida, destino, kilómetros y tiempo. Nunca mezclar datos.
- Mantener una cola ordenada que se actualice al aparecer o desaparecer ofertas y evite procesar repetidamente la misma oferta.
- Empezar a decidir sobre la primera oferta sin esperar a terminar la lista completa.
- Antes de cualquier acción, comprobar que la oferta sigue visible y que la acción corresponde inequívocamente a esa oferta.
- Aplicar siempre tarifa mínima por kilómetro y distancia máxima de recogida configuradas.
- La voz no debe bloquear la detección ni el análisis de ofertas siguientes.
- Muñeco flotante compacto con identidad propia, usando el recurso visual de mascota.
- Icono de aplicación de RUTA CLARA AI separado del muñeco flotante, visible en el lanzador y en la APK.
- Mensaje de activación: “RUTA CLARA AI activado. Estoy listo para analizar tus viajes”.

## Evidencia del código revisado en esta revisión
- Existe un servicio Android de accesibilidad y un servicio de ventana flotante.
- El flotante utiliza el recurso `ruta_clara_mascot.webp`.
- Se añadió deduplicación de eventos de pantalla idénticos para evitar repetir análisis cuando Android emite cambios redundantes.
- Se añadió un diseño vectorial separado para el icono de la aplicación; el flujo de compilación lo convierte a PNG antes de generar el proyecto Android.

## Pendiente de implementación y validación
- El lector todavía debe separar de forma fiable varias tarjetas de oferta, ordenarlas verticalmente y mantener una cola con datos independientes.
- El panel flotante debe mostrar el cuadro/lista de ofertas y el estado de cada una.
- La voz debe anunciar decisiones sin bloquear el procesamiento de las siguientes ofertas.
- No se debe habilitar aceptación automática por lotes: primero debe verificarse la identidad y vigencia de cada oferta y la compatibilidad de la plataforma.
- Probar el icono generado, la mascota flotante, lectura real de ofertas, cálculos, velocidad, consumo de batería y permisos en el Motorola del usuario.
- Generar y validar una nueva APK antes de compartirla.

## Reglas de seguridad
- No almacenar contraseñas ni tokens en el repositorio.
- No automatizar acciones en aplicaciones externas si no hay compatibilidad técnica y autorización.
- Si falta un dato o hay ambigüedad entre ofertas, no aceptar ni rechazar automáticamente.
- Configurar y probar la aplicación con el vehículo detenido.
