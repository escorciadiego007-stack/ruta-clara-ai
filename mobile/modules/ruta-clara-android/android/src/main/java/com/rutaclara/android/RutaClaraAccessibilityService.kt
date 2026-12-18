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
      "ACCEPT" -> setOf("aceptar", "aceptar viaje", "aceptar oferta", "aceptar solicitud", "confirmar", "confirmar viaje", "tomar viaje")
      "REJECT" -> setOf("rechazar", "rechazar viaje", "rechazar oferta", "declinar", "no gracias")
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
    evaluateOfferAndAct(pkg, captured)
  }

  /**
   * El motor automático solo se arma desde RUTA CLARA y requiere que el conductor
   * haya elegido modo automático. Si falta un dato o no hay un único botón
   * reconocido, no realiza ninguna acción.
   */
  private fun evaluateOfferAndAct(pkg: String, text: String) {
    if (!prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false)) return

    // Detectar importes, distancia y duración en el contenido visible de la oferta.
    val fareMatch = Regex("(?:\\$\\s*|COP\\s*)([0-9][0-9., ]{2,})|([0-9][0-9., ]{2,})\\s*(?:COP|pesos)", RegexOption.IGNORE_CASE).find(text)
    val kmMatch = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*(?:km|kil[oó]metros?)", RegexOption.IGNORE_CASE).find(text)
    val minMatch = Regex("([0-9]{1,3})\\s*(?:min|minutos?)", RegexOption.IGNORE_CASE).find(text)
    val fareRaw = fareMatch?.groups?.get(1)?.value ?: fareMatch?.groups?.get(2)?.value
    val fare = fareRaw?.replace(Regex("[., ]"), "")?.toLongOrNull() ?: return
    val km = kmMatch?.groupValues?.get(1)?.replace(",", ".")?.toFloatOrNull() ?: 0f
    val minutes = minMatch?.groupValues?.get(1)?.toIntOrNull() ?: 0
    if (fare <= 0L || km <= 0f) return

    val minimumPerKm = prefs.getFloat("auto_minimum_per_km", 2500f).toDouble()
    val fuelPrice = prefs.getFloat("auto_fuel_price", 15000f).toDouble()
    val kmPerLiter = prefs.getFloat("auto_km_per_liter", 35f).toDouble().coerceAtLeast(0.1)
    val maintenance = prefs.getFloat("auto_maintenance_per_km", 350f).toDouble()
    val otherCosts = prefs.getFloat("auto_other_costs_per_km", 100f).toDouble()
    val targetPerHour = prefs.getFloat("auto_target_per_hour", 18000f).toDouble()
    val perKm = fare / km
    val estimatedCosts = ((fuelPrice / kmPerLiter) + maintenance + otherCosts) * km
    val net = fare - estimatedCosts
    val netPerHour = if (minutes > 0) net / (minutes / 60.0) else 0.0
    val decision = when {
      perKm < minimumPerKm || net <= 0 -> "RECHAZAR"
      minutes <= 0 -> "REVISAR"
      netPerHour >= targetPerHour -> "ACEPTAR"
      else -> "REVISAR"
    }
    val reason = when (decision) {
      "ACEPTAR" -> "Buena tarifa por kilómetro y ganancia estimada por encima de tu objetivo."
      "RECHAZAR" -> "La tarifa por kilómetro o la ganancia neta estimada está por debajo de tus límites."
      else -> if (minutes <= 0) "Falta detectar el tiempo del viaje; revisa la oferta antes de decidir."
        else "La oferta no supera con claridad tus límites de rentabilidad; conviene revisarla."
    }
    val signature = "$pkg|$fare|$km|$minutes"
    prefs.edit()
      .putString("last_offer_signature", signature)
      .putString("last_offer_recommendation", decision)
      .putString("last_offer_reason", reason)
      .putLong("last_offer_fare", fare)
      .putFloat("last_offer_km", km)
      .putInt("last_offer_minutes", minutes)
      .putLong("last_offer_per_km", perKm.toLong())
      .putLong("last_offer_net", net.toLong())
      .putString("last_offer_package", pkg)
      .putLong("last_offer_analyzed_at", System.currentTimeMillis())
      .apply()
    sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))

    // La ejecución automática solo se permite si el conductor la habilitó.
    // Nunca ejecuta una decisión ambigua ni repite una acción sobre la misma oferta.
    if (!prefs.getBoolean("automatic_execution_enabled", false)) return
    if (decision != "ACEPTAR" && decision != "RECHAZAR") return
    if (prefs.getString("last_auto_offer_signature", "") == signature) return
    val action = if (decision == "ACEPTAR") "ACCEPT" else "REJECT"
    if (performVisibleAction(action, null)) {
      prefs.edit().putString("last_auto_offer_signature", signature)
        .putString("last_auto_decision", action)
        .putLong("last_auto_decision_at", System.currentTimeMillis()).apply()
      sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
    }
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