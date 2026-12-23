# Arquitectura integrada: CEREBRO RUTA CLARA + CUERPO DE

## Objetivo
RUTA CLARA es el cerebro coordinador y DE es el cuerpo operativo. No deben funcionar como productos aislados: lectura, decisiones y ejecución forman un solo flujo, con estado compartido y comunicación interna definida.

## Componentes
- **Ojos — Lectura de pantalla:** AccessibilityService observa cambios de ventana y contenido; extrae los datos visibles de las ofertas. OCR se usa como apoyo cuando el árbol de accesibilidad no expone el texto.
- **Cerebro — RUTA CLARA:** normaliza los datos, distingue recogida y recorrido, calcula distancia total y rentabilidad con la tarifa por kilómetro configurada por el conductor, aplica preferencias y decide recomendar o actuar.
- **Cuerpo — DE:** recibe órdenes estructuradas del cerebro, realiza únicamente las acciones permitidas en la aplicación de transporte y devuelve el resultado observado.
- **Coordinador:** conecta lectura, análisis y ejecución; mantiene un estado único de la oferta y evita procesar dos veces el mismo evento.

## Flujo grupal
1. La lectura detecta una oferta y entrega una captura estructurada al coordinador.
2. El cerebro valida y normaliza los campos; si falta un dato crítico, marca la oferta como incompleta y no inventa valores.
3. El cerebro calcula rentabilidad y genera una decisión con motivo y nivel de confianza.
4. En **modo asistido**, DE muestra la recomendación y espera confirmación del conductor antes de ejecutar una acción.
5. En **modo automático**, DE solo ejecuta acciones previamente habilitadas por el conductor y permitidas por sus reglas; verifica el resultado en pantalla y lo comunica al cerebro.
6. El coordinador registra el resultado y evita repetir acciones ante eventos duplicados.

## Reglas de seguridad y consistencia
- Los permisos de Accesibilidad se habilitan explícitamente desde Android; la app no puede activarlos por el usuario.
- Leer o reconocer un botón no significa que se haya pulsado. Toda acción debe comprobarse después de ejecutarla.
- No aceptar ni rechazar viajes reales sin una regla explícita y autorización previa del conductor.
- Si la pantalla cambia, el dato es ambiguo, la oferta caduca o la acción no puede verificarse, detener la automatización y pedir intervención.
- La tarifa por kilómetro y los umbrales son configuraciones por conductor; ningún valor ilustrativo se trata como valor fijo.
- Los modos asistido y automático comparten los mismos ojos y cerebro; cambia únicamente quién autoriza la ejecución.
- Mantener trazabilidad de oferta detectada, cálculo, decisión, acción solicitada y resultado verificado.

## Criterio de integración
La rama feature/modo-automatico-integrado-de nace de feature/lectura-pantalla-con-automatizacion, por lo que conserva esa línea de trabajo como base. La integración funcional se considera terminada únicamente cuando el código conecta los cuatro componentes y las pruebas Android verifican lectura, decisión, acción y confirmación del resultado.
