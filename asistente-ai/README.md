# ASISTENTE AI

Aplicación Android nativa e independiente que ejecutará instrucciones autorizadas de RUTA CLARA AI.

## Responsabilidades

- Detectar eventos de accesibilidad de aplicaciones de conductor permitidas por el usuario.
- Separar captura, interpretación, validación, recepción de órdenes y ejecución.
- Informar a RUTA CLARA AI si una orden fue aceptada, rechazada, ejecutada o bloqueada.
- Mantener el modo automático desactivado por defecto.
- No inventar datos ni pulsar controles si la oferta o el botón no se identifican de forma inequívoca.

## Estado de esta primera base

Esta entrega solo establece el proyecto Android nativo, la pantalla inicial y el servicio de accesibilidad opt-in. **Todavía no lee ni interpreta ofertas reales, no se conecta con RUTA CLARA AI y no ejecuta aceptar/rechazar/contraofertar.** Esas capacidades se implementarán y probarán por etapas.

## Abrir y compilar

Abrir la carpeta `asistente-ai` en Android Studio y sincronizar Gradle. La compilación real y la instalación en el Motorola son pasos obligatorios antes de distribuir una APK.

## Seguridad

- El servicio de accesibilidad solo se activa manualmente desde Android.
- La captura se limita a los paquetes configurados.
- No se guardará texto bruto de pantallas ni datos personales en esta base.
- Ninguna acción de viaje se ejecutará en modo automático.
- La comunicación futura con RUTA CLARA AI deberá autenticar la app llamante, validar órdenes, usar expiración e idempotencia y devolver confirmación.
