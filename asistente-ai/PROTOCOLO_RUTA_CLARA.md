# Protocolo de integración RUTA CLARA AI ↔ ASISTENTE AI

## Objetivo

RUTA CLARA AI conserva las reglas y decide. ASISTENTE AI observa la app de conductor, entrega datos con nivel de confianza y ejecuta solo órdenes válidas que el usuario haya autorizado.

## Mensaje de oferta (futuro)

Campos mínimos:
- `message_id`: identificador único.
- `platform`: paquete Android reconocido.
- `offer_id`: huella efímera de la oferta visible.
- `fare_amount` y `currency`.
- `trip_distance_km`.
- `pickup_distance_km` (nullable; null significa desconocido).
- `duration_minutes` (nullable).
- `confidence` y `captured_at`.

No se debe inferir una distancia desconocida ni combinar datos de tarjetas distintas.

## Órdenes permitidas (futuro)

- `ANALYZE_ONLY`
- `REQUEST_HUMAN_CONFIRMATION`
- `ACCEPT`
- `REJECT`
- `COUNTEROFFER` (solo si la plataforma muestra una acción compatible y verificable).

Toda orden tendrá identificador único, oferta vinculada, caducidad, modo permitido y motivo. ASISTENTE AI rechazará órdenes caducadas, repetidas, mal formadas, no autenticadas o asociadas a otra oferta.

## Seguridad Android

La integración se implementará mediante un mecanismo IPC explícito y protegido por permiso de firma, comprobación de identidad del paquete firmante y validación del UID llamante. No se aceptarán comandos implícitos de otras aplicaciones. Ambas APK deberán distribuirse firmadas con el mismo certificado para usar el permiso de firma.

## Confirmación

La ejecución no equivale a que la plataforma haya aceptado el viaje. ASISTENTE AI debe diferenciar:
1. orden recibida;
2. acción intentada;
3. control activado;
4. resultado confirmado por la interfaz de la plataforma;
5. resultado desconocido.

## Reglas de seguridad

- Modo asistido por defecto.
- Automático deshabilitado hasta pruebas reales y consentimiento explícito.
- Nunca actuar con baja confianza, oferta expirada, datos incompletos o pantalla ambigua.
- Si se pierde el puente con RUTA CLARA AI, no ejecutar nuevas acciones.
- No eludir protecciones, autenticación ni restricciones de las plataformas.
