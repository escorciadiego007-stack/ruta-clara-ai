# Plan técnico: lectura de direcciones y cálculo de rutas de DE

## Objetivo
Que DE interprete cada oferta individual de inDrive como un trayecto con origen (recogida) y destino (viaje), y obtenga por separado:
- dirección de recogida;
- distancia del conductor al punto de recogida;
- dirección de destino;
- distancia por carretera entre recogida y destino;
- duración estimada del recorrido;
- distancia total operacional (recogida + recorrido), solo cuando ambas distancias estén verificadas.

No se debe inferir ni inventar una distancia o duración cuando falte evidencia.

## Principios de seguridad y precisión
1. Mantener la identidad individual de cada tarjeta/oferta y su posición en la cola.
2. No mezclar textos, direcciones, distancias, precios ni tiempos de ofertas distintas.
3. Separar siempre pickupDistanceKm de tripDistanceKm. La distancia marcada con "~" o expresada como distancia al conductor no es la distancia del viaje.
4. No calcular el recorrido en línea recta: debe ser una ruta vial válida.
5. No aceptar/rechazar ni ejecutar acciones de plataforma por falta de datos. El estado pasa a REVISAR.
6. Guardar fuente, confianza y estado de verificación de cada campo.
7. No bloquear el lector de accesibilidad: geocodificación/ruta debe ejecutarse fuera del recorrido principal de eventos, con cancelación y control de vigencia.

## Flujo propuesto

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
- Priorizar la distancia explícita que muestra inDrive (por ejemplo, "~260 metro") cuando esté claramente asociada a la tarjeta.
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

## Orden de implementación
1. Crear pruebas unitarias para normalización y extracción de direcciones.
2. Implementar captura estructurada por tarjeta sin alterar cola ni identidad.
3. Implementar modelo tipado de direcciones/distancias/fuentes/estados.
4. Implementar Geocoder/RouteProvider con proveedor configurable y manejo de fallos.
5. Conectar las respuestas asíncronas a epoch + offerKey.
6. Integrar duración, distancias separadas y total en evaluación/panel.
7. Ejecutar pruebas unitarias, TypeScript y compilación Android.
8. Revisar con capturas reales de inDrive y validar en Motorola Edge 50 Fusion antes de generar/entregar APK.

## Fuera de alcance de esta etapa
- No aceptar, rechazar ni ofertar automáticamente.
- No alterar la cola, el orden ni la identidad DE.
- No asumir que una ruta estimada sin tráfico es una duración con tráfico real.
