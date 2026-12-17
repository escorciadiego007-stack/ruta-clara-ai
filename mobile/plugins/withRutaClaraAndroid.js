const { withAndroidManifest } = require('@expo/config-plugins');

module.exports = function withRutaClaraAndroid(config) {
  return withAndroidManifest(config, (config) => {
    const manifest = config.modResults.manifest;
    manifest['uses-permission'] = manifest['uses-permission'] || [];
    const permissions = [
      'android.permission.POST_NOTIFICATIONS',
      'android.permission.SYSTEM_ALERT_WINDOW'
    ];
    for (const name of permissions) {
      if (!manifest['uses-permission'].some((item) => item.$['android:name'] === name)) {
        manifest['uses-permission'].push({ $: { 'android:name': name } });
      }
    }
    const app = manifest.application[0];
    app.service = app.service || [];
    const services = [
      { '
      {
        '$': {
          'android:name': 'com.rutaclara.android.RutaClaraNotificationListener',
          'android:label': 'RUTA CLARA AI - Lectura de notificaciones',
          'android:permission': 'android.permission.BIND_NOTIFICATION_LISTENER_SERVICE',
          'android:exported': 'true'
        },
        'intent-filter': [{ action: [{ $: { 'android:name': 'android.service.notification.NotificationListenerService' } }] }]
      },
      {
        '$': {
          'android:name': 'com.rutaclara.android.RutaClaraAccessibilityService',
          'android:label': 'RUTA CLARA AI - Asistencia de accesibilidad',
          'android:permission': 'android.permission.BIND_ACCESSIBILITY_SERVICE',
          'android:exported': 'true'
        },
        'intent-filter': [{ action: [{ $: { 'android:name': 'android.accessibilityservice.AccessibilityService' } }] }],
        'meta-data': [{ $: { 'android:name': 'android.accessibilityservice', 'android:resource': '@xml/ruta_clara_accessibility' } }]
      }
    ];
    for (const service of services) {
      if (!app.service.some((item) => item.$['android:name'] === service.$['android:name'])) app.service.push(service);
    }
    return config;
  });
};: { 'android:name': 'com.rutaclara.android.RutaClaraOverlayService', 'android:exported': 'false' } },
      {
        '$': {
          'android:name': 'com.rutaclara.android.RutaClaraNotificationListener',
          'android:label': 'RUTA CLARA AI - Lectura de notificaciones',
          'android:permission': 'android.permission.BIND_NOTIFICATION_LISTENER_SERVICE',
          'android:exported': 'true'
        },
        'intent-filter': [{ action: [{ $: { 'android:name': 'android.service.notification.NotificationListenerService' } }] }]
      },
      {
        '$': {
          'android:name': 'com.rutaclara.android.RutaClaraAccessibilityService',
          'android:label': 'RUTA CLARA AI - Asistencia de accesibilidad',
          'android:permission': 'android.permission.BIND_ACCESSIBILITY_SERVICE',
          'android:exported': 'true'
        },
        'intent-filter': [{ action: [{ $: { 'android:name': 'android.accessibilityservice.AccessibilityService' } }] }],
        'meta-data': [{ $: { 'android:name': 'android.accessibilityservice', 'android:resource': '@xml/ruta_clara_accessibility' } }]
      }
    ];
    for (const service of services) {
      if (!app.service.some((item) => item.$['android:name'] === service.$['android:name'])) app.service.push(service);
    }
    return config;
  });
};