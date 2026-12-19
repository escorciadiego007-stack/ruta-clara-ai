# Plan técnico: lectura de direcciones, mapa y ciclo de trabajo de DE

## Objetivo
Que DE interprete cada oferta individual de inDrive como un trayecto con origen (recogida) y destino (viaje), y obtenga por separado:
- dirección de recogida;
- distancia del conductor al punto de recogida;
- dirección de destino;
- distancia por carretera entre recogida y destino;
- duración estimada del recorrido;
- distancia total operacional (recogida + recorrido), solo cuando ambas distancias estén verificadas.

El mapa y la inteligencia de rutas deben ayudar a DE a entender y evaluar la oferta sin bloquear la lectura rápida de inDrive ni quitarle el control de la navegación al conductor.

## Ciclo obligatorio del copiloto
Este ciclo se aplica exclusivamente a inDrive:
1. **LISTENING / LIST_MODE:** DE observa las ofertas visibles, identifica cada tarjeta y analiza las que aparecen.
2. **OFFER_CLAIMED:** cuando DE ejecuta con éxito una acción permitida para conseguir una oferta, deja de procesar y actuar sobre nuevas ofertas. No debe intentar conseguir una segunda carrera.
3. **WAITING_RIDER_CONFIRMATION:** mientras inDrive muestra que espera la decisión del pasajero, DE permanece quieto respecto a nuevas ofertas.
4. **TRIP_ACTIVE:** cuando el conductor llega a la recogida y pulsa manualmente «Iniciar carrera» en inDrive, la navegación y el viaje continúan en inDrive. DE no debe abrir otra oferta, negociar ni aceptar carreras durante este estado.
5. **TRIP_FINISHED:** el conductor pulsa manualmente «Carrera terminada» en inDrive. DE no simula ni pulsa ese control.
6. **RETURN_TO_LIST:** cuando DE detecta de forma fiable que inDrive volvió a mostrar el listado de ofertas después de finalizar el viaje, restablece la búsqueda y el análisis automáticamente, sin exigir cerrar y abrir RUTA CLARA AI.

Si el estado de inDrive no se puede identificar con certeza, DE debe permanecer en estado seguro/REVIEW y no ejecutar acciones sobre ofertas. La reanudación debe depender de una transición observada de la interfaz de inDrive, no de un temporizador ni de una suposición.

## Uso del mapa
- La navegación operativa hasta la recogida y luego hasta el destino permanece en inDrive, siguiendo el flujo normal de esa aplicación.
- DE usa la geocodificación y el proveedor de rutas para calcular y validar el tramo recogida → destino, además de la distancia conductor → recogida cuando la distancia visible de inDrive no esté disponible y la ubicación tenga precisión suficiente.
- El mapa auxiliar dentro de RUTA CLARA AI puede mostrar recogida, destino y recorrido calculado para revisar una oferta, pero no debe abrirse automáticamente encima de inDrive ni interrumpir la lectura rápida.
- El cálculo de rutas se ejecuta fuera del hilo principal del servicio de accesibilidad, con timeout, cancelación, caché y control de vigencia.
- La ruta auxiliar no reemplaza las instrucciones de navegación de inDrive ni debe provocar que DE cambie de pantalla durante un viaje.

## Principios de seguridad y precisión
1. Mantener la identidad individual de cada tarjeta/oferta y su posición en la cola.
2. No mezclar textos, direcciones, distancias, precios ni tiempos de ofertas distintas.
3. Separar siempre pickupDistanceKm y tripDistanceKm. La distancia marcada con "~" o expresada como distancia al conductor no es la distancia del viaje.
4. No calcular el recorrido en línea recta: debe ser una ruta vial válida.
5. No aceptar/rechazar ni ejecutar acciones de plataforma por falta de datos. El estado pasa a REVISAR.
6. Guardar fuente, confianza y estado de verificación de cada campo.
7. No bloquear el lector de accesibilidad: geocodificación/ruta debe ejecutarse fuera del recorrido principal de eventos, con cancelación y control de vigencia.
8. Una sola carrera conseguida/activa a la vez; no buscar ni aceptar otra mientras inDrive está gestionando la carrera actual.
9. El conductor conserva las acciones manuales «Iniciar carrera» y «Carrera terminada» dentro de inDrive.

## Flujo de implementación

### Etapa 1 — Captura estructurada
- Inspeccionar el árbol de accesibilidad de la pantalla de inDrive, no depender únicamente de un texto concatenado.
- Recorrer cada contenedor/tarjeta por separado y conservar jerarquía, orden vertical, etiquetas y texto visible.
- Identificar la tarjeta por OfferIdentity y asociar todos los campos a esa identidad y al epoch vigente.
- Capturar precio, texto de recogida, texto de destino, distancia de recogida y duración si están visibles.
- Mantener la cola actual sin cambios funcionales.

### Etapa 2 — Interpretación de direcciones
- Normalizar abreviaturas colombianas: CL/Calle, CRA/Carrera, KR, DG/Diagonal, TV/Transversal, #, guiones, letras y espacios.
- Extraer municipio/departamento cuando aparezcan (por ejemplo, Soledad, Atlántico).
- Usar el contexto regional de la oferta y la ubicación disponible del conductor como contexto de desambiguación, nunca como sustituto de una dirección faltante.
- Distinguir explícitamente origen y destino por su etiqueta y posición semántica en la tarjeta. No asumir que la primera dirección encontrada siempre es el origen sin comprobar el patrón de la interfaz.
- Si una dirección queda incompleta o ambigua, marcarla como UNVERIFIED y no pedir una ruta con una dirección inventada.

### Etapa 3 — Geocodificación y ruta vial
- Definir una interfaz intercambiable de proveedor: Geocoder y RouteProvider, con timeout, cancelación, caché y límites de solicitudes.
- Geocodificar origen y destino con país Colombia y municipio/departamento conocidos.
- Validar resultados: coincidencia de municipio, componentes de dirección y precisión del punto. Rechazar coincidencias lejanas o ambiguas.
- Solicitar ruta vial entre las coordenadas de recogida y destino.
- Obtener distancia vial y duración de ruta. Indicar si la duración es estimada sin tráfico en tiempo real.
- Evaluar proveedor antes de producción: credenciales, facturación, cuotas, límites de uso, privacidad y disponibilidad. No depender sin evaluación de un endpoint público comunitario para uso comercial continuo.

### Etapa 4 — Resolución de distancia de recogida
- Priorizar la distancia explícita que muestra inDrive (por ejemplo, "~260 metros") cuando esté claramente asociada a la tarjeta.
- Si no aparece, usar ubicación GPS del conductor y ruta vial al punto de recogida solo si el permiso y la precisión de ubicación son adecuados.
- No mezclar esta distancia con la ruta del pasajero.

### Etapa 5 — Tiempo estimado
- Prioridad 1: duración visible de inDrive si se puede asociar inequívocamente al recorrido.
- Prioridad 2: duración devuelta por el proveedor de rutas, etiquetada como estimación y sin afirmar tráfico en vivo si no lo incluye.
- Si ambas fuentes discrepan mucho, conservar ambas fuentes para diagnóstico y marcar REVISAR en lugar de elegir silenciosamente una.

### Etapa 6 — Evaluación y presentación
- Calcular tripDistanceKm desde recogida hasta destino.
- Calcular totalDistanceKm = pickupDistanceKm + tripDistanceKm únicamente cuando ambas estén verificadas.
- La rentabilidad por kilómetro debe usar la distancia total operacional según la regla de negocio vigente; mostrar también cada tramo por separado.
- Presentar: Recogida, Destino, Recogida (km/metros), Recorrido (km), Tiempo estimado, Total (km), fuente/estado.
- Si falta cualquiera de los datos esenciales, DE explica cuál falta y el resultado queda en REVISAR.

### Etapa 7 — Ciclo y reactivación
- Implementar los estados de ciclo descritos arriba como estados explícitos, independientes de la cola de ofertas.
- Vincular las transiciones a señales observables del árbol de accesibilidad de inDrive.
- Invalidar evaluaciones y acciones pendientes al pasar de LIST_MODE a una carrera conseguida o a una pantalla de viaje.
- Reactivar solo cuando la pantalla de inDrive vuelva a ser un listado de ofertas inequívoco después de finalizar la carrera.
- Asegurar que una respuesta de geocodificación/ruta tardía no reactive ni altere otra oferta.

## Modelo de datos esperado
Cada oferta debe contener, como mínimo:
- offerKey, epoch, capturedAt;
- pickupAddressRaw, pickupAddressNormalized, pickupCoordinates, pickupAddressStatus;
- destinationAddressRaw, destinationAddressNormalized, destinationCoordinates, destinationAddressStatus;
- pickupDistanceKm, pickupDistanceSource, pickupDistanceStatus;
- tripDistanceKm, tripDistanceSource, tripDistanceStatus;
- tripDurationMinutes, tripDurationSource, tripDurationStatus;
- routeProvider, routeConfidence;
- totalDistanceKm, evaluationStatus.

Los campos de distancia y tiempo deben ser nullable. Cero no debe significar "dato desconocido".

## Pruebas de aceptación

### Caso de la captura del conductor
- Recogida: "Cl. 83a 1248" (normalizar sin inventar el número o barrio que no aparezca).
- Destino: "Carrera 29 #56-39 (Soledad, Atlántico)".
- Distancia de recogida visible: aproximadamente 260 metros.
- DE debe asociar el 260 m a la recogida, no al recorrido.
- DE debe resolver origen y destino en Soledad/área metropolitana de Barranquilla con coincidencia verificada antes de calcular ruta.
- El recorrido se obtiene por vías; nunca se sustituye por distancia en línea recta.
- Si la dirección de recogida no se puede geocodificar de forma fiable, DE informa el dato faltante y queda en REVISAR.

### Casos de regresión
- Varias ofertas visibles: cada tarjeta conserva sus propias direcciones, distancias, tiempo y precio.
- Cambiar de listado a detalle invalida respuestas de geocodificación/ruta de la oferta anterior.
- Respuestas tardías de proveedor no actualizan una oferta diferente.
- Dirección abreviada, dirección sin municipio, dirección con errores ortográficos, sin número, o con varios resultados.
- Distancia de recogida presente pero recorrido ausente.
- Tiempo visible y tiempo calculado discrepantes.
- Sin internet, timeout, cuota agotada o permiso de ubicación denegado.
- Oferta sin dirección o pantalla desconocida: REVISAR, sin acciones.
- Después de conseguir una carrera, DE no procesa nuevas ofertas durante espera de confirmación y viaje.
- Las acciones manuales Iniciar carrera y Carrera terminada se realizan en inDrive.
- Después de pulsar Carrera terminada, DE solo se reactiva cuando detecta el regreso real al listado de ofertas.
- No reactivar por temporizador, falsa señal, cambio de app o respuesta de ruta tardía.

## Orden de implementación
1. Crear pruebas unitarias para normalización y extracción de direcciones.
2. Implementar captura estructurada por tarjeta sin alterar cola ni identidad.
3. Implementar modelo tipado de direcciones/distancias/fuentes/estados.
4. Implementar Geocoder/RouteProvider con proveedor configurable y manejo de fallos.
5. Conectar las respuestas asíncronas a epoch + offerKey.
6. Integrar duración, distancias separadas y total en evaluación/panel.
7. Implementar y probar el ciclo de estados inDrive y la reactivación tras volver al listado.
8. Ejecutar pruebas unitarias, TypeScript y compilación Android.
9. Revisar con capturas reales de inDrive y validar en Motorola Edge 50 Fusion antes de generar/entregar APK.

## Fuera de alcance de esta etapa
- No afirmar que la negociación o aceptación automática ya están implementadas o verificadas.
- No alterar la cola, el orden ni la identidad DE.
- No asumir que una ruta estimada sin tráfico es una duración con tráfico real.
- No automatizar las acciones manuales del conductor para iniciar o finalizar un viaje.
