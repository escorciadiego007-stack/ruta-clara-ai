package com.rutaclara.android

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.text.Normalizer
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

/**
 * Lector y ejecutor de RUTA CLARA AI.
 * Lee el árbol de accesibilidad de las aplicaciones autorizadas; no muestra
 * transcripciones al conductor ni usa clics por coordenadas.
 */
class RutaClaraAccessibilityService : AccessibilityService() {
  private val supportedPackages = setOf("sinet.startup.inDriver")
  private val prefs by lazy { getSharedPreferences("ruta_clara_notifications", MODE_PRIVATE) }

  companion object {
    @Volatile private var activeService: RutaClaraAccessibilityService? = null
    fun executeVisibleAction(action: String, value: String? = null): Boolean =
      activeService?.performVisibleAction(action, value) ?: false
  }

  override fun onServiceConnected() {
    super.onServiceConnected()
    activeService = this
    serviceInfo = serviceInfo.apply {
      eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or
        AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
      feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
      notificationTimeout = 180
      flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
    }
  }

  private fun clean(value: String): String = Normalizer.normalize(
    value.lowercase(Locale("es", "CO")).trim(), Normalizer.Form.NFD
  ).replace(Regex("\\p{Mn}+"), "").replace(Regex("\\s+"), " ")

  private fun activeRoot(): AccessibilityNodeInfo? {
    if (!prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false)) return null
    val root = rootInActiveWindow ?: return null
    val pkg = root.packageName?.toString() ?: return null
    if (pkg !in supportedPackages) return null
    return root
  }

  /** Acciones estrictas: solo controles visibles, únicos y con etiqueta reconocida. */
  private fun performVisibleAction(action: String, value: String?): Boolean {
    val root = activeRoot() ?: return false
    val analyzedAt = prefs.getLong("last_offer_analyzed_at", 0L)
    if (analyzedAt <= 0L || System.currentTimeMillis() - analyzedAt > 30000L) return false
    val pkg = root.packageName?.toString() ?: return false
    // La acción debe ejecutarse en la misma aplicación que produjo la oferta analizada.
    val analyzedPackage = prefs.getString("last_offer_package", "") ?: ""
    if (analyzedPackage.isBlank() || pkg != analyzedPackage) return false

    if (action == "SET_AND_MAKE_OFFER") {
      if (pkg != "sinet.startup.inDriver") return false
      val amount = value?.filter { it.isDigit() }.orEmpty()
      if (amount.length !in 4..8) return false
      val fields = mutableListOf<AccessibilityNodeInfo>()
      collectOfferFields(root, fields, 0)
      if (fields.size != 1) return false
      val labels = setOf("ofertar", "hacer oferta", "enviar oferta", "enviar propuesta", "proponer precio", "ofrecer precio")
      val buttons = mutableListOf<AccessibilityNodeInfo>()
      collectExactActionTargets(root, labels, buttons, 0)
      if (buttons.size != 1) return false
      val filled = fields[0].performAction(
        AccessibilityNodeInfo.ACTION_SET_TEXT,
        Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, amount) }
      )
      if (!filled) return false
      return buttons[0].performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    if (action == "SET_OFFER_AMOUNT") {
      val amount = value?.filter { it.isDigit() }.orEmpty()
      if (amount.length !in 4..8) return false
      val fields = mutableListOf<AccessibilityNodeInfo>()
      collectOfferFields(root, fields, 0)
      if (fields.size != 1) return false
      return fields[0].performAction(
        AccessibilityNodeInfo.ACTION_SET_TEXT,
        Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, amount) }
      )
    }

    val labels = when (action) {
      "ACCEPT" -> setOf("aceptar", "aceptar viaje", "aceptar oferta", "aceptar solicitud", "confirmar viaje", "tomar viaje", "aceptar servicio")
      "REJECT" -> setOf("rechazar", "rechazar viaje", "rechazar oferta", "declinar", "no gracias", "pasar viaje", "omitir")
      "MAKE_OFFER" -> setOf("ofertar", "hacer oferta", "enviar oferta", "enviar propuesta", "proponer precio", "ofrecer precio")
      else -> return false
    }
    val matches = mutableListOf<AccessibilityNodeInfo>()
    collectExactActionTargets(root, labels, matches, 0)
    if (matches.size != 1) return false
    // Nunca enviamos una propuesta de precio a otra plataforma.
    if (action == "MAKE_OFFER" && pkg != "sinet.startup.inDriver") return false
    return matches[0].performAction(AccessibilityNodeInfo.ACTION_CLICK)
  }

  private fun collectExactActionTargets(
    node: AccessibilityNodeInfo?, labels: Set<String>, out: MutableList<AccessibilityNodeInfo>, depth: Int
  ) {
    if (node == null || depth > 20 || out.size > 1) return
    val text = clean(node.text?.toString().orEmpty())
    val description = clean(node.contentDescription?.toString().orEmpty())
    if ((text in labels || description in labels) && node.isVisibleToUser) {
      var target: AccessibilityNodeInfo? = node
      var parent = node.parent
      var hops = 0
      while (parent != null && target?.isClickable != true && hops < 5) {
        target = parent
        parent = target?.parent
        hops++
      }
      val clickable = target
      if (clickable != null && clickable.isClickable && out.none { it == clickable }) out.add(clickable)
    }
    for (i in 0 until node.childCount) {
      if (out.size > 1) break
      try { collectExactActionTargets(node.getChild(i), labels, out, depth + 1) } catch (_: Exception) { }
    }
  }

  /**
   * Solo selecciona campos editables identificados semánticamente como precio/oferta.
   * No escribe en un campo cualquiera aunque sea el único de la pantalla.
   */
  private fun collectOfferFields(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>, depth: Int) {
    if (node == null || depth > 20 || out.size > 1) return
    if (node.isVisibleToUser && node.isEditable) {
      val hint = if (Build.VERSION.SDK_INT >= 26) node.hintText?.toString().orEmpty() else ""
      val semantic = clean(listOf(hint, node.text?.toString().orEmpty(), node.contentDescription?.toString().orEmpty(),
        node.viewIdResourceName.orEmpty()).joinToString(" "))
      if (Regex("precio|oferta|valor|monto|propuesta|tu pago|tu tarifa").containsMatchIn(semantic)) out.add(node)
    }
    for (i in 0 until node.childCount) {
      if (out.size > 1) break
      try { collectOfferFields(node.getChild(i), out, depth + 1) } catch (_: Exception) { }
    }
  }

  override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    if (event == null || !prefs.getBoolean("copilot_active", false) ||
      prefs.getBoolean("copilot_paused", false)) return
    val pkg = event.packageName?.toString() ?: return
    if (pkg !in supportedPackages) return
    val root = rootInActiveWindow ?: event.source ?: return
    if (root.packageName?.toString() != pkg) return

    // Cada cambio de pantalla invalida el análisis anterior antes de leer la oferta actual.
    // Así un botón de una pantalla nueva nunca reutiliza una recomendación vieja.
    prefs.edit().putLong("last_offer_analyzed_at", 0L).apply()

    val text = StringBuilder()
    collectVisibleText(root, text, 0)
    val captured = text.toString().trim().take(7000)
    if (captured.isBlank()) return

    prefs.edit().putString("lastScreenPackage", pkg).putString("lastScreenText", captured)
      .putLong("lastScreenAt", System.currentTimeMillis()).apply()
    sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
    evaluateOfferAndAct(pkg, captured)
  }

  /**
   * El precio se extrae solo junto a un símbolo/etiqueta de moneda.
   * Las distancias de recogida marcadas con "~" se excluyen: no son los km del viaje.
   */
  private fun evaluateOfferAndAct(pkg: String, text: String) {
    if (!prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false)) return

    val fareRegex = Regex("(?:COL\\s*\\$|COP|\\$)\\s*([0-9][0-9., ]{2,})|([0-9][0-9., ]{3,})\\s*(?:COP|pesos)", RegexOption.IGNORE_CASE)
    val fareMatches = fareRegex.findAll(text).toList()
    // Si hay varias ofertas en la lista, no mezclamos el precio de una con los km de otra.
    if (fareMatches.size != 1) return
    val fareMatch = fareMatches[0]
    val fareRaw = fareMatch.groups[1]?.value ?: fareMatch.groups[2]?.value ?: return
    val fare = fareRaw.replace(Regex("[^0-9]"), "").toLongOrNull() ?: return
    if (fare !in 1000L..2000000L) return

    val distanceRegex = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*(?:km|kil[oó]metros?)", RegexOption.IGNORE_CASE)
    val distances = distanceRegex.findAll(text).filter { match ->
      val prefix = text.substring(max(0, match.range.first - 32), match.range.first)
      val suffix = text.substring(match.range.last + 1, minOf(text.length, match.range.last + 36))
      !prefix.contains("~") && !Regex("recogida|hasta el conductor|distancia al conductor").containsMatchIn(clean(prefix)) &&
        !Regex("recogida|recoger|conductor").containsMatchIn(clean(suffix))
    }.toList()
    // Si hay varias distancias visibles no adivinamos cuál corresponde al trayecto.
    if (distances.size != 1) return
    val km = distances[0].groupValues[1].replace(",", ".").toFloatOrNull() ?: return
    if (km !in 0.2f..300f) return

    val minuteMatches = Regex("([0-9]{1,3})\\s*(?:min|minutos?)", RegexOption.IGNORE_CASE).findAll(text).toList()
    val minutes = if (minuteMatches.size == 1) minuteMatches[0].groupValues[1].toIntOrNull() ?: 0 else 0

    val pickupRegex = Regex("(?:recogida|recoger|distancia al conductor|hasta el conductor)[^0-9]{0,30}([0-9]+(?:[.,][0-9]+)?)\\s*(?:km|kil[oó]metros?)|([0-9]+(?:[.,][0-9]+)?)\\s*(?:km|kil[oó]metros?)[^.!?·]{0,30}(?:recogida|recoger|conductor)", RegexOption.IGNORE_CASE)
    val pickupMatches = pickupRegex.findAll(text).toList()
    val pickupKm = if (pickupMatches.size == 1) (pickupMatches[0].groups[1]?.value ?: pickupMatches[0].groups[2]?.value)?.replace(",", ".")?.toDoubleOrNull() else null
    // El tiempo de recogida debe estar identificado expresamente; no lo inferimos del tiempo del viaje.
    val pickupTimeRegex = Regex("(?:tiempo|minutos?)\\s*(?:de|hasta)?\\s*(?:recogida|recoger|llegada al pasajero)[^0-9]{0,24}([0-9]{1,3})\\s*(?:min|minutos?)|([0-9]{1,3})\\s*(?:min|minutos?)[^.!?·]{0,24}(?:recogida|recoger|llegada al pasajero)", RegexOption.IGNORE_CASE)
    val pickupTimeMatches = pickupTimeRegex.findAll(text).toList()
    val pickupMinutes = if (pickupTimeMatches.size == 1) (pickupTimeMatches[0].groups[1]?.value ?: pickupTimeMatches[0].groups[2]?.value)?.toIntOrNull() else null
    val maxPickupKm = prefs.getFloat("auto_max_pickup_km", 3f).toDouble()
    val minimumPerKm = prefs.getFloat("auto_minimum_per_km", 2500f).toDouble()
    val fuelPrice = prefs.getFloat("auto_fuel_price", 15000f).toDouble()
    val kmPerLiter = prefs.getFloat("auto_km_per_liter", 35f).toDouble().coerceAtLeast(0.1)
    val maintenance = prefs.getFloat("auto_maintenance_per_km", 350f).toDouble()
    val otherCosts = prefs.getFloat("auto_other_costs_per_km", 100f).toDouble()
    val targetPerHour = prefs.getFloat("auto_target_per_hour", 18000f).toDouble()
    // La rentabilidad se calcula sobre todos los kilómetros: conductor→recogida + viaje.
    val totalKm = km + (pickupKm ?: 0.0)
    val totalMinutes = minutes + (pickupMinutes ?: 0)
    val grossPerKm = fare / totalKm
    val costPerKm = fuelPrice / kmPerLiter + maintenance + otherCosts
    val net = fare - costPerKm * totalKm
    val netPerHour = if (totalMinutes > 0) net / (totalMinutes / 60.0) else 0.0
    val decision = when {
      pickupKm != null && pickupKm > maxPickupKm -> "RECHAZAR"
      pickupKm == null -> "REVISAR"
      grossPerKm < minimumPerKm || net <= 0 -> "RECHAZAR"
      minutes <= 0 || pickupMinutes == null -> "REVISAR"
      netPerHour >= targetPerHour -> "ACEPTAR"
      else -> "REVISAR"
    }
    val reason = when (decision) {
      "ACEPTAR" -> "La tarifa y la ganancia estimada superan tus límites considerando recogida y viaje."
      "RECHAZAR" -> if (pickupKm != null && pickupKm > maxPickupKm) "La recogida supera tu distancia máxima configurada." else "La tarifa o la ganancia neta estimada están por debajo de tus límites considerando todos los kilómetros."
      else -> if (pickupKm == null) "No se identificó con seguridad la distancia hasta la recogida; se necesita revisar la ruta." else "Falta el tiempo de recogida o algún dato para calcular la rentabilidad total."
    }
    val signature = "$pkg|$fare|$totalKm|$totalMinutes"
    val suggestedAmount = ceil(max(minimumPerKm, costPerKm + if (totalMinutes > 0) targetPerHour * (totalMinutes / 60.0) / totalKm else minimumPerKm) * totalKm / 1000.0).toLong() * 1000L

    prefs.edit().putString("last_offer_signature", signature).putString("last_offer_recommendation", decision)
      .putString("last_offer_reason", reason).putLong("last_offer_fare", fare).putFloat("last_offer_km", km)
      .putInt("last_offer_minutes", minutes).putLong("last_offer_per_km", grossPerKm.toLong())
       .putLong("last_offer_net", net.toLong()).putFloat("last_offer_pickup_km", (pickupKm ?: -1.0).toFloat()).putLong("last_offer_suggested_amount", suggestedAmount)
      .putString("last_offer_package", pkg).putLong("last_offer_analyzed_at", System.currentTimeMillis()).apply()

    if (prefs.getBoolean("automatic_execution_enabled", false) &&
      prefs.getString("last_auto_offer_signature", "") != signature) {
      var actionSent = false
      var action = ""
      if (decision == "ACEPTAR" && pickupKm != null) {
        action = "ACCEPT"
        actionSent = performVisibleAction(action, null)
      } else if (decision == "RECHAZAR") {
        // RECHAZAR significa rechazar la carrera en todas las plataformas.
        // La negociación de precio en inDrive queda como acción manual independiente.
        action = "REJECT"
        actionSent = performVisibleAction(action, null)
      }
      if (actionSent) prefs.edit().putString("last_auto_offer_signature", signature)
        .putString("last_auto_decision", action).putLong("last_auto_decision_at", System.currentTimeMillis()).apply()
    }
    sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
  }

  private fun collectVisibleText(node: AccessibilityNodeInfo?, out: StringBuilder, depth: Int) {
    if (node == null || depth > 18 || out.length >= 7000) return
    val value = node.text?.toString()?.trim().orEmpty()
    val description = node.contentDescription?.toString()?.trim().orEmpty()
    if (value.isNotBlank()) appendUnique(out, value)
    if (description.isNotBlank()) appendUnique(out, description)
    for (i in 0 until node.childCount) {
      if (out.length >= 7000) break
      try { collectVisibleText(node.getChild(i), out, depth + 1) } catch (_: Exception) { }
    }
  }

  private fun appendUnique(out: StringBuilder, value: String) {
    if (value.isBlank() || out.contains(value)) return
    if (out.isNotEmpty()) out.append(" · ")
    out.append(value.take(400))
  }

  override fun onInterrupt() {}
  override fun onDestroy() {
    if (activeService === this) activeService = null
    super.onDestroy()
  }
}