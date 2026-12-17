const { withAndroidManifest } = require('@expo/config-plugins');

module.exports = function withRutaClaraAndroid(config) {
  return withAndroidManifest(config, (config) => {
    const manifest = config.modResults.manifest;
    const permissions = [
      'android.permission.POST_NOTIFICATIONS',
      'android.permission.SYSTEM_ALERT_WINDOW',
      'android.permission.FOREGROUND_SERVICE',
      'android.permission.FOREGROUND_SERVICE_SPECIAL_USE',
      'android.permission.ACCESS_COARSE_LOCATION',
      'android.permission.ACCESS_FINE_LOCATION'
    ];
    manifest['uses-permission'] = manifest['uses-permission'] || [];
    for (const name of permissions) {
      const exists = manifest['uses-permission'].some(
        (item) => item.$ && item.$['android:name'] === name
      );
      if (!exists) manifest['uses-permission'].push({ $: { 'android:name': name } });
    }

    const app = manifest.application[0];
    app.service = app.service || [];
    const services = [
      {
        $: {
          'android:name': 'com.rutaclara.android.RutaClaraOverlayService',
          'android:exported': 'false',
          'android:foregroundServiceType': 'specialUse'
        },
        property: [{
          $: {
            'android:name': 'android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE',
            'android:value': 'Mantener visible la ventana flotante solicitada por el conductor para consultar recomendaciones mientras usa otras aplicaciones.'
          }
        }]
      },
      {
        $: {
          'android:name': 'com.rutaclara.android.RutaClaraNotificationListener',
          'android:label': 'RUTA CLARA AI - Lectura de notificaciones',
          'android:permission': 'android.permission.BIND_NOTIFICATION_LISTENER_SERVICE',
          'android:exported': 'true'
        },
        'intent-filter': [{
          action: [{ $: { 'android:name': 'android.service.notification.NotificationListenerService' } }]
        }]
      },
      {
        $: {
          'android:name': 'com.rutaclara.android.RutaClaraAccessibilityService',
          'android:label': 'RUTA CLARA AI - Asistencia de accesibilidad',
          'android:permission': 'android.permission.BIND_ACCESSIBILITY_SERVICE',
          'android:exported': 'true'
        },
        'intent-filter': [{
          action: [{ $: { 'android:name': 'android.accessibilityservice.AccessibilityService' } }]
        }],
        'meta-data': [{
          $: {
            'android:name': 'android.accessibilityservice',
            'android:resource': '@xml/ruta_clara_accessibility'
          }
        }]
      }
    ];

    for (const service of services) {
      const name = service.$['android:name'];
      const index = app.service.findIndex((item) => item.$ && item.$['android:name'] === name);
      if (index >= 0) app.service[index] = service;
      else app.service.push(service);
    }
    return config;
  });
};
