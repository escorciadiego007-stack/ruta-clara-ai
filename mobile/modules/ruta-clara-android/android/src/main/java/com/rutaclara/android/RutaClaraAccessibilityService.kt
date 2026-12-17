package com.rutaclara.android

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Lee únicamente el árbol de accesibilidad de las aplicaciones de conducción
 * autorizadas, y solo mientras el conductor haya activado expresamente el copiloto.
 */
class RutaClaraAccessibilityService : AccessibilityService() {
  private val supportedPackages = setOf(
    "com.ubercab.driver",
    "com.didiglobal.driver",
    "sinet.startup.inDriver"
  )
  private val prefs by lazy { getSharedPreferences("ruta_clara_notifications", MODE_PRIVATE) }

  override fun onServiceConnected() {
    super.onServiceConnected()
    serviceInfo = serviceInfo.apply {
      eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
        AccessibilityEvent.TYPE_WINDOWS_CHANGED
      feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
      notificationTimeout = 250
      flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
    }
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null || !prefs.getBoolean("copilot_active", false) ||
      prefs.getBoolean("copilot_paused", false)) return

    val pkg = event.packageName?.toString() ?: return
    if (pkg !in supportedPackages) return

    // Solo extraer contenido de la ventana de la app de transporte en primer plano.
    val root = rootInActiveWindow ?: event.source ?: return
    if (root.packageName?.toString() != pkg) return
    val text = StringBuilder()
    collectVisibleText(root, text, 0)
    val captured = text.toString().trim().take(5000)
    if (captured.isBlank()) return

    prefs.edit()
      .putString("lastScreenPackage", pkg)
      .putString("lastScreenText", captured)
      .putLong("lastScreenAt", System.currentTimeMillis())
      .apply()
    sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
  }

  private fun collectVisibleText(node: AccessibilityNodeInfo?, out: StringBuilder, depth: Int) {
    if (node == null || depth > 14 || out.length >= 5000) return
    val value = node.text?.toString()?.trim().orEmpty()
    val description = node.contentDescription?.toString()?.trim().orEmpty()
    if (value.isNotBlank()) appendUnique(out, value)
    if (description.isNotBlank()) appendUnique(out, description)
    for (i in 0 until node.childCount) {
      if (out.length >= 5000) break
      try { collectVisibleText(node.getChild(i), out, depth + 1) } catch (_: Exception) { }
    }
  }

  private fun appendUnique(out: StringBuilder, value: String) {
    if (value.isBlank() || out.contains(value)) return
    if (out.isNotEmpty()) out.append(" · ")
    out.append(value.take(300))
  }

  override fun onInterrupt() {}
}