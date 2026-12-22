# PROCESO DEFINITIVO — RUTA CLARA AI

## Objetivo
Unificar la lectura, priorización, evaluación, negociación y aceptación de ofertas de inDrive en un flujo Android ligero. Reutilizar el servicio de accesibilidad y los componentes existentes; no incorporar SDK, mapas, servicios ni dependencias pesadas salvo que una necesidad comprobada lo exija.

## Configuración del conductor
- `precioPorKm`: valor editable por el conductor en RUTA CLARA AI (por ejemplo, $1.500, $2.000 o $2.500).
- `precioMinimoCarrera`: valor mínimo editable por el conductor (por ejemplo, $4.000).
- Los valores son configuración del usuario, no constantes fijadas en el código.
- La ejecución automática solo funciona cuando el conductor activa expresamente el modo automático.

## Flujo de ofertas
1. Leer las tarjetas visibles de inDrive y extraer de cada una su distancia de recogida.
2. Respetar la escala visual de inDrive: la primera tarjeta de arriba es la prioridad #1 (la más cercana); las siguientes quedan en cola en su orden vertical.
3. Usar los kilómetros de recogida para comprobar la prioridad y aplicar el máximo configurado, sin alterar la prioridad visual que presenta inDrive.
4. Procesar primero la oferta prioritaria, sin mezclar datos ni volver a procesar duplicados.
5. Abrir el detalle de esa oferta usando el nodo/acción de accesibilidad correspondiente, no coordenadas de pantalla.
6. En el detalle, volver a identificar la oferta y extraer su tarifa, distancia de recogida, dirección de origen, dirección de destino y kilómetros del recorrido del pasajero.
7. Asociar cada dato a una identidad estable de oferta. Invalidar datos y tareas anteriores al cambiar de oferta o pantalla.
8. Calcular el precio objetivo usando los kilómetros del recorrido del pasajero:
   `precioCalculado = max((kmRecogida + kmRecorrido) * precioPorKm, precioMinimoCarrera)`.
9. Si la tarifa ofrecida es igual o superior al precio calculado, pulsar Aceptar.
10. Si la tarifa ofrecida es inferior, negociar usando primero los precios sugeridos A, B y C de inDrive, si están visibles y se pueden identificar inequívocamente.
11. Confirmar en pantalla el resultado de la acción antes de marcarla como ejecutada. Luego continuar con la siguiente oferta elegible.

## Negociación A/B/C y contraoferta personalizada
- inDrive puede presentar tres precios sugeridos, identificados en este proceso como oferta A, oferta B y oferta C. DE debe leer los importes reales de pantalla; no asumir que siempre ocupan posiciones o importes fijos.
- Comparar los tres importes con `precioCalculado` y seleccionar la opción cuyo importe quede más cerca del objetivo, aplicando el ajuste comercial acordado: para diferencias pequeñas de $50, $100, $350 o $500, elegir el importe superior y no reducir el precio objetivo.
- No tratar diferencias de $1.000 o $2.000 como simples redondeos; corresponden a una negociación de precio distinta y no deben confundirse con el ajuste de centenas.
- Si ninguna opción A/B/C sirve para acercarse al precio objetivo sin quedar por debajo, DE debe usar el lápiz/campo de precio personalizado. La contraoferta se calcula directamente a partir de los kilómetros del recorrido y la tarifa por kilómetro configurada; no se inventa ni se escoge un precio al azar. Si los importes A/B/C no se pueden leer inequívocamente, tampoco se pulsa ninguno: se pasa al campo personalizado.
- El importe personalizado debe ser un valor comercial admitido por inDrive, en centenas completas; no escribir cantidades arbitrarias con decenas o unidades (por ejemplo, evitar $7.552). Cuando el cálculo cae entre centenas, ajustar hacia arriba para no ofertar por debajo del objetivo.
- Ejemplos: precio calculado $7.550 → contraofertar $7.600; precio calculado $15.200 → contraofertar $15.200. La cifra personalizada debe ser la menor cantidad admitida por inDrive que sea igual o superior al precio objetivo.
- Tras tocar una opción sugerida o enviar el importe personalizado, verificar que inDrive registró la oferta. El toque por sí solo no confirma el envío. La implementación Android debe aplicar el redondeo hacia arriba a centenas completas al generar el importe personalizado.
- Después de enviar la contraoferta, esperar la respuesta del pasajero. Solo cuando se resuelva esa negociación (aceptada, rechazada o vencida según el estado visible) continuar con la siguiente oferta. No interpretar silencio como aceptación.

## Reglas de rapidez y recuperación
- La captura y el cálculo local deben ser prioritarios. Leer primero los kilómetros que inDrive muestra en el detalle; no consultar geocodificadores ni servicios externos de rutas para sustituir un dato que la propia pantalla ya proporciona.
- Evitar consultas repetidas, llamadas de red secuenciales innecesarias y trabajo de lectura de lista mientras se procesa un detalle.
- Si falta un dato, reintentar automáticamente la lectura/actualización del detalle y recuperar el dato por los mecanismos disponibles. No pedir al conductor que haga el análisis manual ni dejar la aplicación bloqueada indefinidamente.
- Nunca aceptar ni negociar usando datos no verificados o pertenecientes a otra oferta. Si una oferta no puede validarse tras los reintentos internos, no ejecutar una acción sobre ella; continuar el ciclo con la siguiente oferta identificable y volver a intentar la pendiente cuando cambie la pantalla.
- No declarar éxito por el simple hecho de pulsar un botón: verificar el cambio de estado o la confirmación de inDrive.

## Límites de implementación
- Mantener el alcance inicial en inDrive.
- Reutilizar AccessibilityService, almacenamiento y UI actuales.
- No agregar bibliotecas pesadas, SDK de mapas, geocodificadores ni consultas de rutas externas: la distancia del pasajero se lee directamente al abrir el detalle de inDrive.
- La distancia de recogida sirve para ordenar y aplicar el máximo de recogida configurado. El precio por kilómetro se aplica a la distancia del recorrido con el pasajero; la distancia total (recogida + recorrido) se conserva para análisis de costos/rentabilidad cuando corresponda.
- El modo asistido permanece disponible. El modo automático solo puede ejecutar aceptar/contraofertar con autorización explícita del conductor y dentro de las capacidades permitidas por Android e inDrive.

## Validación obligatoria
- Pruebas unitarias de cálculo, orden de cola, identidad de oferta y descarte de resultados obsoletos.
- Pruebas de accesibilidad sobre lista, detalle, selección A/B/C, entrada de contraoferta personalizada, aceptación y confirmación.
- Pruebas de espera y resolución de la respuesta del pasajero antes de avanzar a otra oferta.
- Compilación Android y validación móvil.
- Prueba real del conductor en dispositivo Android antes de declarar funcional la aceptación o negociación automática.
- No generar ni entregar APK hasta completar estas validaciones.
