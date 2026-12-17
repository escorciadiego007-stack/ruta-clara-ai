# RUTA CLARA AI

Copiloto en español para ayudar a conductores a evaluar la rentabilidad de ofertas de viaje.

## Estado del proyecto

- **Vista web inicial:** interfaz adaptable en `index.html`, con análisis manual, ajustes, historial local, selección de modo y saludo hablado.
- **Base móvil:** aplicación Expo/React Native en `mobile/`, con panel de jornada, análisis manual, costos configurables, historial local y saludo de voz en español.
- **Validación automática:** TypeScript, compatibilidad de dependencias Expo y diagnóstico Expo Doctor aprobados en GitHub Actions (17 de diciembre de 2026).
- **Modo asistido:** recomienda aceptar, rechazar o revisar; la decisión queda en manos del conductor.
- **Modo automático:** en esta etapa solo simula reglas. No pulsa botones ni acepta viajes en Uber, DiDi o inDrive.
- **Integración con plataformas:** pendiente de validar APIs oficiales, permisos y condiciones de uso. No se debe automatizar la interacción con otras aplicaciones sin compatibilidad y autorización.
- **Voz:** la vista web reproduce el saludo “RUTA CLARA AI activado. Estoy listo para analizar tus viajes”. El reconocimiento de voz depende del navegador/dispositivo.

## Probar la vista web

Abre `index.html` en un navegador moderno. Los ajustes y el historial se guardan localmente en ese navegador.

## Base móvil

Consulta `mobile/README.md`. La revisión automática de dependencias y tipos ya pasa. Aún falta ejecutar una compilación Android (APK) y probarla en un teléfono real antes de distribuirla.

## Publicación de la vista web

El flujo automático de GitHub Actions ya genera correctamente el artefacto estático. El despliegue quedó detenido porque GitHub Pages aún no está habilitado en la configuración del repositorio; GitHub devolvió un error 404 al crear el despliegue. No hay todavía una URL pública activa. No se ha creado una sesión de Diploi.

## Próximas etapas

1. Publicar la vista web de prueba.
2. Validar compilación Android y permisos en un dispositivo real.
3. Implementar captura asistida de ofertas mediante métodos permitidos.
4. Añadir alertas y voz con controles claros.
5. Probar estabilidad, batería, privacidad y seguridad antes de cualquier versión de producción.

**Importante:** no uses la aplicación mientras conduces. Configura y revisa ofertas con el vehículo detenido. Los cálculos son estimaciones, no garantías de ganancia.
