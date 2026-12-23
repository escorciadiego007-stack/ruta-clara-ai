# Base móvil recuperada

Aplicación Android con Expo / React Native.

Incluye panel de jornada, evaluación manual de ofertas, costos configurables e historial local. El identificador Android de esta aplicación es `com.rutaclara.ai`.

## Ejecutar
```bash
npm install
npx expo start
```

## Estado y límites
Esta base no lee ofertas de Uber, DiDi o inDrive, no acepta viajes y no implementa todavía servicio persistente Android ni ventana flotante. Los permisos declarados no bastan para habilitar esas funciones. Consulta `../docs/ESTADO_Y_REQUISITOS.md` antes de continuar.

## Generar APK de prueba

En GitHub, el flujo `Construir APK Android` genera un APK de prueba automáticamente al cambiar archivos de `mobile/` o al ejecutarlo manualmente desde la pestaña Acciones. Si termina correctamente, descarga el artefacto `ruta-clara-ai-apk`. El archivo es de prueba y debe instalarse y validarse en un dispositivo antes de distribuirlo.

## Compilación gratuita DE

Esta rama `de-automatizacion-indrive` compila el APK de prueba mediante GitHub Actions. El artefacto se publica en la ejecución del flujo `Construir APK Android` y no requiere cuenta de Google Play.
