package com.rutaclara.android

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

class RutaClaraAccessibilityService : AccessibilityService() {
  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    // Servicio opcional de asistencia. No lee contraseñas, campos ni contenido de pantalla.
  }
  override fun onInterrupt() {}
}