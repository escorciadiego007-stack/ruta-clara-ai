# PROCESO DEFINITIVO — RUTA CLARA AI

## Objetivo
Unificar la lectura, priorización, evaluación, negociación y aceptación de ofertas de inDrive en un flujo Android ligero. Reutilizar el servicio de accesibilidad y los componentes existentes; no incorporar SDK, mapas, servicios ni dependencias pesadas salvo que una necesidad comprobada lo exija.

## Configuración del conductor
- `precioPorKm`: valor editable por el conductor.
- `precioMinimoCarrera`: valor mínimo editable por el conductor.
- La distancia de recogida es un criterio separado de la distancia del recorrido con pasajero.
- La ejecución automática solo funciona cuando el conductor activa expresamente el modo automático.

## Flujo dinámico de ofertas
1. Leer todas las tarjetas visibles de inDrive, extrayendo por separado identidad de oferta, tarifa y distancia de recogida.
2. Ordenar las ofertas por menor distancia de recogida; los empates se resuelven por antigüedad de aparición y luego por identidad estable. No conservar el orden antiguo si aparece una oferta más cercana.
3. Actualizar la fotografía de ofertas cada vez que inDrive cambie la lista, antes de abrir la siguiente oferta.
4. Si aparece una nueva oferta más cercana antes de iniciar la siguiente, darle prioridad inmediatamente.
5. Si ya se abrió una oferta y se está leyendo su detalle, no interrumpirla ni mezclarla con otra. La nueva oferta más cercana pasa a ser la siguiente prioridad después de resolver la oferta activa. La prioridad de la cola puede cambiar mientras se procesa el detalle, pero la identidad y los datos de la oferta activa quedan congelados.
6. Mantener un solo intento activo. Nunca abrir ni negociar dos ofertas simultáneamente.
7. Antes de abrir una oferta, confirmar que sigue visible, que su identidad sigue siendo la misma y que no ha sido reemplazada por otra tarjeta.
8. Al entrar al detalle, volver a verificar identidad, tarifa, recogida, origen, destino y kilómetros del recorrido con pasajero.
9. El precio por kilómetro se aplica exclusivamente a los kilómetros del recorrido con pasajero que muestra inDrive. La recogida se usa para prioridad, límite máximo y análisis separado de costos.
10. Si falta el kilometraje del recorrido o hay ambigüedad entre tarjetas, mostrar REVISAR y no aceptar ni negociar.
11. Tras aceptar, rechazar, expirar o fallar una acción, volver a leer la lista completa y recalcular prioridades. No continuar con una cola guardada sin refrescarla.
12. Una aceptación solo termina el ciclo cuando inDrive muestra confirmación verificable.

## Política de recuperación
- Una acción fallida puede reintentarse una sola vez si la oferta sigue visible y su identidad y controles continúan verificados.
- Después del segundo fallo, apartar esa oferta para que no bloquee las demás.
- Ignorar respuestas tardías que pertenezcan a otra oferta.
- Si la oferta desaparece antes de iniciar, quitarla de la cola.
- Si el conductor pausa o desactiva el copiloto, cancelar la selección y cualquier acción pendiente.

## Negociación A/B/C y contraoferta personalizada
- Leer los importes reales de las opciones A, B y C; no asumir importes fijos.
- Elegir una opción solo si se identifica inequívocamente y no queda por debajo del objetivo configurado.
- Para contraoferta personalizada, redondear hacia arriba a centenas completas.
- Verificar que inDrive registró la contraoferta; el toque no demuestra envío.
- El ciclo de negociación debe distinguir `READING_DETAIL`, `ACTION_SENT`, `WAITING_RESPONSE`, `COMPLETED` y `REVIEW_REQUIRED`.
- `ACTION_SENT` y `WAITING_RESPONSE` mantienen bloqueada la oferta activa; no habilitan la siguiente.
- Solo una respuesta terminal inequívoca (aceptada, declinada o expirada) permite completar automáticamente el intento. Un estado desconocido o un tiempo de espera exige revisión y no se interpreta como rechazo.
- Esperar respuesta visible del pasajero antes de continuar. El silencio nunca equivale a aceptación.

## Límites de implementación
- Alcance inicial: inDrive.
- Reutilizar AccessibilityService, almacenamiento y UI actuales.
- No sustituir los kilómetros mostrados por inDrive con distancias calculadas por mapas o servicios externos.
- El modo asistido permanece disponible. El modo automático requiere autorización explícita y controles de seguridad.

## Validación obligatoria
- Pruebas unitarias de prioridad dinámica, identidad, ofertas nuevas, resultados tardíos, reintentos, descarte de ofertas desaparecidas y ciclo de negociación/respuesta.
- La política de rotación y el ciclo de negociación ya tienen clases JVM separadas; su conexión con el árbol real de accesibilidad sigue pendiente y no se considera automatización integrada.
- Pruebas Android de lectura de tarjetas reales, apertura de detalle, lectura de kilómetros, negociación y confirmación.
- Prueba real en dispositivo Android antes de declarar funcional la automatización.
- No generar ni entregar APK hasta completar las validaciones y recibir autorización del conductor.
