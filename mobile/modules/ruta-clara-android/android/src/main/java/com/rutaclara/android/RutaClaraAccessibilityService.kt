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
  @Volatile private var lastCaptureSignature = ""
  @Volatile private var lastCaptureAt = 0L


  companion object {
    @Volatile private var activeService: RutaClaraAccessibilityService? = null
    fun executeVisibleAction(action: String, value: String? = null): Boolean {
      return activeService?.performVisibleAction(action, value) ?: false
    }
  }

  override fun onServiceConnected() {
    super.onServiceConnected()
    activeService = this
    serviceInfo = serviceInfo.apply {
      eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or
        AccessibilityEvent.TYPE_WINDOWS_CHANGED
      feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
      notificationTimeout = 250
      flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
    }
  }

  /**
   * Acción segura por etiqueta exacta: solo actúa si encuentra un único control
   * visible, dentro de una app autorizada y con el copiloto activo y sin pausa.
   * No usa coordenadas ni hace clics aproximados.
   */
  private fun performVisibleAction(action: String, value: String?): Boolean {
    if (!prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false)) return false
    val root = rootInActiveWindow ?: return false
    val pkg = root.packageName?.toString() ?: return false
    if (pkg !in supportedPackages) return false

    if (action == "SET_OFFER_AMOUNT") {
      val amount = value?.trim().orEmpty()
      if (amount.isBlank()) return false
      val fields = mutableListOf<AccessibilityNodeInfo>()
      collectEditableFields(root, fields, 0)
      if (fields.size != 1) return false
      return fields[0].performAction(
        AccessibilityNodeInfo.ACTION_SET_TEXT,
        android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, amount) }
      )
    }

    val labels = when (action) {
      "ACCEPT" -> setOf("aceptar", "aceptar viaje", "confirmar viaje")
      "REJECT" -> setOf("rechazar", "rechazar viaje", "no gracias")
      "MAKE_OFFER" -> setOf("ofertar", "hacer oferta", "enviar oferta")
      else -> return false
    }
    val matches = mutableListOf<AccessibilityNodeInfo>()
    collectExactActionTargets(root, labels, matches, 0)
    if (matches.size != 1) return false
    return matches[0].performAction(AccessibilityNodeInfo.ACTION_CLICK)
  }

  private fun collectExactActionTargets(
    node: AccessibilityNodeInfo?,
    labels: Set<String>,
    out: MutableList<AccessibilityNodeInfo>,
    depth: Int
  ) {
    if (node == null || depth > 18 || out.size > 1) return
    val text = node.text?.toString()?.trim()?.lowercase().orEmpty()
    val description = node.contentDescription?.toString()?.trim()?.lowercase().orEmpty()
    if ((text in labels || description in labels) && node.isVisibleToUser) {
      var target: AccessibilityNodeInfo? = node
      var parent: AccessibilityNodeInfo? = node.parent
      var hops = 0
      while (parent != null && target?.isClickable != true && hops < 4) {
        target = parent
        parent = target?.parent
        hops++
      }
      val clickableTarget = target
      if (clickableTarget != null && clickableTarget.isClickable) out.add(clickableTarget)
    }
    for (i in 0 until node.childCount) {
      if (out.size > 1) break
      try { collectExactActionTargets(node.getChild(i), labels, out, depth + 1) } catch (_: Exception) { }
    }
  }

  private fun collectEditableFields(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>, depth: Int) {
    if (node == null || depth > 18 || out.size > 1) return
    if (node.isVisibleToUser && node.isEditable && node.className?.toString()?.contains("EditText", true) == true) out.add(node)
    for (i in 0 until node.childCount) {
      if (out.size > 1) break
      try { collectEditableFields(node.getChild(i), out, depth + 1) } catch (_: Exception) { }
    }
  }

  override fun onDestroy() {
    if (activeService === this) activeService = null
    super.onDestroy()
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null || !prefs.getBoolean("copilot_active", false) ||
      prefs.getBoolean("copilot_paused", false)) return

    val pkg = event.packageName?.toString() ?: return
    if (pkg !in supportedPackages) return

    // Solo extraer contenido de la ventana de la app de transporte en primer plano.
    if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
      event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
      event.eventType != AccessibilityEvent.TYPE_WINDOWS_CHANGED) return
    val root = try { rootInActiveWindow ?: event.source } catch (_: SecurityException) { null } ?: return
    if (root.packageName?.toString() != pkg || !root.isVisibleToUser) return
    val text = StringBuilder()
    collectVisibleText(root, text, 0)
    val captured = text.toString().trim().take(5000)
    if (captured.isBlank()) return
    val signature = "$pkg|${captured.hashCode()}"
    val now = System.currentTimeMillis()
    if (signature == lastCaptureSignature && now - lastCaptureAt < 900) return
    lastCaptureSignature = signature
    lastCaptureAt = now

    prefs.edit()
      .putString("lastScreenPackage", pkg)
      .putString("lastScreenText", captured)
      .putLong("lastScreenAt", System.currentTimeMillis())
      .apply()
    sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
    evaluateOfferAndAct(pkg, captured)
  }

  /**
   * El motor automático solo se arma desde RUTA CLARA y requiere que el conductor
   * haya elegido modo automático. Si falta un dato o no hay un único botón
   * reconocido, no realiza ninguna acción.
   */
  private fun evaluateOfferAndAct(pkg: String, text: String) {
    if (!prefs.getBoolean("automatic_execution_enabled", false) ||
      !prefs.getBoolean("copilot_active", false) ||
      prefs.getBoolean("copilot_paused", false)) return

    // No actuar sobre pantallas de inicio, historial o navegación que solo contengan cifras.
    if (!Regex("(oferta|viaje|recogida|destino|contraoferta|aceptar)", RegexOption.IGNORE_CASE).containsMatchIn(text)) return
    val fareMatch = Regex("(?:\\$\\s*|COP\\s*)([0-9][0-9., ]{3,})|([0-9][0-9., ]{3,})\\s*(?:COP|pesos)", RegexOption.IGNORE_CASE).find(text)
    val kmMatch = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*(?:km|kil[oó]metros?)", RegexOption.IGNORE_CASE).find(text)
    val minMatch = Regex("([0-9]{1,3})\\s*(?:min|minutos?)", RegexOption.IGNORE_CASE).find(text)
    val fareRaw = fareMatch?.groups?.get(1)?.value ?: fareMatch?.groups?.get(2)?.value ?: return
    val fare = fareRaw.replace(Regex("[., ]"), "").toDoubleOrNull() ?: return
    val km = kmMatch?.groupValues?.get(1)?.replace(",", ".")?.toDoubleOrNull() ?: return
    val minutes = minMatch?.groupValues?.get(1)?.toDoubleOrNull() ?: return
    if (fare <= 0 || km <= 0 || minutes <= 0) return

    val minimumPerKm = prefs.getFloat("auto_minimum_per_km", 2500f).toDouble()
    val fuelPrice = prefs.getFloat("auto_fuel_price", 15000f).toDouble()
    val kmPerLiter = prefs.getFloat("auto_km_per_liter", 35f).toDouble().coerceAtLeast(0.1)
    val maintenance = prefs.getFloat("auto_maintenance_per_km", 350f).toDouble()
    val otherCosts = prefs.getFloat("auto_other_costs_per_km", 100f).toDouble()
    val targetPerHour = prefs.getFloat("auto_target_per_hour", 18000f).toDouble()
    val net = fare - ((fuelPrice / kmPerLiter) + maintenance + otherCosts) * km
    val decision = when {
      fare / km < minimumPerKm || net <= 0 -> "REJECT"
      net / (minutes / 60.0) >= targetPerHour -> "ACCEPT"
      else -> return // REVISAR: nunca toma una decisión ambigua.
    }
    val signature = "$pkg|$fare|$km|$minutes"
    if (prefs.getString("last_auto_offer_signature", "") == signature) return
    val now = System.currentTimeMillis()
    if (prefs.getString("last_auto_attempt_signature", "") == signature &&
      now - prefs.getLong("last_auto_attempt_at", 0L) < 5000L) return
    prefs.edit().putString("last_auto_attempt_signature", signature)
      .putLong("last_auto_attempt_at", now).apply()

    // En inDrive solo intenta ofertar si la pantalla identifica claramente
    // un flujo de contraoferta y hay un único campo editable y botón de oferta.
    if (pkg == "sinet.startup.inDriver" &&
      Regex("(contraoferta|tu oferta|hacer oferta)", RegexOption.IGNORE_CASE).containsMatchIn(text)) {
      val requiredOffer = maxOf(minimumPerKm * km, ((fuelPrice / kmPerLiter) + maintenance + otherCosts) * km + targetPerHour * minutes / 60.0)
      if (requiredOffer > fare) {
        val entered = performVisibleAction("SET_OFFER_AMOUNT", requiredOffer.toLong().toString())
        val sent = entered && performVisibleAction("MAKE_OFFER", null)
        if (sent) {
          prefs.edit().putString("last_auto_offer_signature", signature)
            .putString("last_auto_decision", "MAKE_OFFER")
            .putLong("last_auto_decision_at", System.currentTimeMillis()).apply()
          sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
          return
        }
      }
    }

    if (performVisibleAction(decision, null)) {
      prefs.edit().putString("last_auto_offer_signature", signature)
        .putString("last_auto_decision", decision)
        .putLong("last_auto_decision_at", System.currentTimeMillis()).apply()
      sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
    }
  }

  private fun collectVisibleText(node: AccessibilityNodeInfo?, out: StringBuilder, depth: Int) {
    if (node == null || depth > 14 || out.length >= 5000 || !node.isVisibleToUser) return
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