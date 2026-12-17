# Estado y requisitos de RUTA CLARA AI

## Requisitos confirmados
- Interfaz completamente en español.
- Experiencia rápida y sencilla para el conductor.
- Modo asistido: analiza y recomienda; el conductor decide.
- Modo automático configurable como objetivo de producto, pero solo se habilita tras validar compatibilidad técnica, permisos y condiciones de cada plataforma.
- Saludo de voz al activar: “RUTA CLARA AI activado. Estoy listo para analizar tus viajes”.
- Cálculos de rentabilidad en COP, con combustible, mantenimiento y otros costos configurables.
- Historial de análisis y alertas.

## Lo que existe en esta entrega
- Vista web inicial: análisis manual, configuración, historial local, modos asistido/automático simulado y saludo de voz.
- Base Expo/React Native recuperada en mobile/.
- Prototipos HTML e imágenes de referencia archivados en la Biblioteca original del usuario.

## Lo que no está implementado todavía
- Lectura automática de ofertas de Uber, DiDi o inDrive.
- Aceptación/rechazo real en aplicaciones externas.
- Servicio Android en segundo plano, ventana flotante y notificaciones persistentes.
- Reconocimiento de voz universal.
- Backend multiusuario, sincronización en la nube y publicación en tiendas.

## Reglas de seguridad y desarrollo
- No almacenar contraseñas ni tokens en el repositorio.
- No prometer integración con plataformas sin API o mecanismo permitido.
- No automatizar toques o accesibilidad en apps de terceros sin revisar términos y permisos.
- No usar ni configurar la app mientras el vehículo está en movimiento.
- Probar primero en modo asistido.
