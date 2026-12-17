package com.rutaclara.android

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class RutaClaraAccessibilityService : AccessibilityService() {
  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
    val pkg = event.packageName?.toString() ?: return
    if (pkg !in listOf("com.ubercab.driver", "com.didiglobal.driver", "sinet.startup.inDriver")) return
    getSharedPreferences("ruta_clara_notifications", MODE_PRIVATE).edit()
      .putString("lastForegroundPackage", pkg)
      .putLong("lastForegroundAt", System.currentTimeMillis())
      .apply()
  }
  override fun onInterrupt() {}
}