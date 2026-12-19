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
  private val supportedPackages = setOf("com.ubercab.driver", "com.didiglobal.driver", "sinet.startup.inDriver")
  private val prefs by lazy { getSharedPreferences("ruta_clara_notifications", MODE_PRIVATE) }
  private val stateMachine = RutaClaraStateMachine()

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

    // Captura compacta y deduplicación: las apps de viajes emiten muchos eventos
    // idénticos mientras una oferta permanece visible. No repetimos cálculos ni voz.
    val text = StringBuilder()
    collectVisibleText(root, text, 0)
    val captured = text.toString().trim().take(7000)
    if (captured.isBlank()) return
    val screenHash = pkg + "|" + captured.hashCode()
    if (prefs.getString("last_processed_screen_hash", "") == screenHash) return

    // Clasifica la pantalla y cambia la época antes de analizar. Cualquier
    // resultado asociado a una oferta/pantalla anterior queda obsoleto.
    val normalizedScreen = clean(captured)
    val fareCount = Regex("(?:COL\\s*\\$|COP|\\$)\\s*[0-9][0-9., ]{2,}|[0-9][0-9., ]{3,}\\s*(?:COP|pesos)", RegexOption.IGNORE_CASE)
      .findAll(captured).count()
    val detailScreen = pkg == "sinet.startup.inDriver" &&
      (normalizedScreen.contains("solicitud de viaje") || normalizedScreen.contains("detalle de viaje"))
    val listScreen = pkg == "sinet.startup.inDriver" &&
      (fareCount > 1 || normalizedScreen.contains("solicitudes disponibles") ||
        normalizedScreen.contains("ofertas disponibles") || normalizedScreen.contains("viajes disponibles"))
    val mode = when {
      detailScreen -> ScreenMode.DETAIL_MODE
      listScreen -> ScreenMode.LIST_MODE
      else -> ScreenMode.UNKNOWN_MODE
    }
    val offerKey = if (detailScreen) OfferIdentity.fromVisibleContent(pkg, captured) else null
    stateMachine.onScreenDetected(
      mode = mode,
      screenKey = screenHash,
      offerKey = offerKey,
      queueCount = if (listScreen) fareCount else 0
    )

    // Invalida la recomendación anterior solo cuando la pantalla realmente cambió.
    prefs.edit().putLong("last_offer_analyzed_at", 0L)
      .putString("last_processed_screen_hash", screenHash).apply()
    prefs.edit().putString("lastScreenPackage", pkg).putString("lastScreenText", captured)
      .putLong("lastScreenAt", System.currentTimeMillis()).apply()
    if (mode == ScreenMode.UNKNOWN_MODE) {
      prefs.edit()
        .putString("last_offer_recommendation", "REVISAR")
        .putString("last_offer_reason", "No pude confirmar si esta pantalla contiene una oferta individual de inDrive.")
        .putLong("last_offer_analyzed_at", 0L)
        .apply()
      sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
      return
    }
    sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
    evaluateOfferAndAct(pkg, captured)
  }

  /**
   * Obtiene el texto de dirección asociado a una etiqueta visible de la pantalla.
   * No inventa direcciones ni calcula kilómetros a partir de nombres de calles.
   */
  private fun extractAddress(text: String, labels: String): String {
    val normalized = clean(text)
    val label = Regex("(?:^|[·\\n])\\s*(?:$labels)\\s*[:：-]?\\s*", RegexOption.IGNORE_CASE)
    val match = label.find(normalized) ?: return ""
    val start = match.range.last + 1
    val tail = normalized.substring(start)
    val end = Regex("[·\\n]|\\b(?:recogida|destino|llegada|origen|punto de encuentro|distancia|duracion|tiempo estimado)\\b", RegexOption.IGNORE_CASE)
      .find(tail)?.range?.first ?: tail.length
    return tail.substring(0, end).trim().trim('-', ':', ' ').take(140)
      .takeIf { it.length >= 5 && it.any(Char::isLetter) }.orEmpty()
  }

  /**
   * El precio se extrae solo junto a un símbolo/etiqueta de moneda.
   * Las distancias de recogida marcadas con "~" se excluyen: no son los km del viaje.
   */
  private fun evaluateOfferAndAct(pkg: String, text: String) {
    if (!prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false)) return
    val normalized = clean(text)
    val isInDriveDetail = pkg == "sinet.startup.inDriver" &&
      (normalized.contains("solicitud de viaje") || normalized.contains("detalle de viaje"))
    val fareRegex = Regex("(?:COL\\s*\\$|COP|\\$)\\s*([0-9][0-9., ]{2,})|([0-9][0-9., ]{3,})\\s*(?:COP|pesos)", RegexOption.IGNORE_CASE)
    val fareMatches = fareRegex.findAll(text).toList()
    val distinctFares = fareMatches.mapNotNull { match ->
      val raw = match.groups[1]?.value ?: match.groups[2]?.value
      raw?.replace(Regex("[^0-9]"), "")?.toLongOrNull()
    }.distinct()
    // Si hay varias tarifas visibles en una misma pantalla, no asociamos por error
    // los kilómetros de una oferta con el precio de otra. Bloqueamos acciones hasta
    // disponer de una tarjeta individual identificable.
    if (distinctFares.size > 1 || (!isInDriveDetail && fareMatches.size > 1)) {
      prefs.edit()
        .putInt("visible_multi_offer_count", distinctFares.size.coerceAtLeast(fareMatches.size))
        .putLong("visible_multi_offer_at", System.currentTimeMillis())
        .putLong("last_offer_analyzed_at", 0L)
        .putString("last_offer_recommendation", "REVISAR")
        .putString("last_offer_reason", "Detecté varias ofertas en pantalla. No mezclaré sus tarifas y distancias; necesito identificar cada oferta por separado.")
        .apply()
      sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
      return
    }
    prefs.edit().putInt("visible_multi_offer_count", 0).apply()
    val fare = distinctFares.firstOrNull() ?: return
    if (fare !in 1000L..2000000L) return
    val pickupAddress = extractAddress(text, "recogida|punto de recogida|origen")
    val destinationAddress = extractAddress(text, "destino|llegada|punto de destino")
    prefs.edit()
      .putString("last_offer_pickup_address", pickupAddress)
      .putString("last_offer_destination_address", destinationAddress)
      .apply()

    val distanceRegex = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*(km|kil[oó]metros?|metros?)", RegexOption.IGNORE_CASE)
    val distanceMatches = distanceRegex.findAll(text).toList()
    val hasKilometerDistance = distanceMatches.any { !it.groupValues[2].lowercase(Locale.ROOT).startsWith("metro") }
    // Evalúa cada distancia dentro del tramo comprendido entre la distancia
    // anterior y la siguiente. Así una etiqueta de "recogida" no contamina
    // los kilómetros del recorrido que aparecen más adelante en la pantalla.
    val pickupMatches = distanceMatches.filterIndexed { index, match ->
      val previousEnd = if (index > 0) distanceMatches[index - 1].range.last + 1 else 0
      val nextStart = if (index < distanceMatches.lastIndex) distanceMatches[index + 1].range.first else text.length
      val prefix = clean(text.substring(max(previousEnd, match.range.first - 96), match.range.first))
      val suffix = clean(text.substring(match.range.last + 1, minOf(nextStart, match.range.last + 96)))
      val numericDistance = match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: -1.0
      val unit = match.groupValues[2].lowercase(Locale.ROOT)
      val pickupLabel = Regex(
        "recogida|hasta el conductor|distancia al conductor|para recogerte|por ti|distancia de recogida"
      )
      prefix.trimEnd().endsWith("~") ||
        (unit.startsWith("metro") && (numericDistance == 0.0 || hasKilometerDistance)) ||
        pickupLabel.containsMatchIn(prefix) || pickupLabel.containsMatchIn(suffix)
    }
    val routeMatches = distanceMatches.filterNot { it in pickupMatches }
    val routeValues = routeMatches.mapNotNull { match ->
      val value = match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: return@mapNotNull null
      val unit = match.groupValues[2].lowercase(Locale.ROOT)
      val kmValue = if (unit.startsWith("metro")) value / 1000.0 else value
      kmValue.takeIf { it > 0.0 && it <= 300.0 }
    }.distinct()
    if (routeValues.size != 1) {
      if (routeMatches.isEmpty() && pickupMatches.isNotEmpty()) {
        val pickupRaw = pickupMatches.first().groupValues[1].replace(",", ".").toDoubleOrNull() ?: 0.0
        val pickupUnit = pickupMatches.first().groupValues[2].lowercase(Locale.ROOT)
        val pickupKmOnly = if (pickupUnit.startsWith("metro")) pickupRaw / 1000.0 else pickupRaw
        prefs.edit()
          .putString("last_offer_signature", pkg + "|" + fare + "|SIN_KM|" + pickupKmOnly)
          .putString("last_offer_recommendation", "REVISAR")
          .putString("last_offer_reason", "Detecté la tarifa y la distancia de recogida, pero no los kilómetros del recorrido.")
          .putLong("last_offer_fare", fare)
          .putFloat("last_offer_km", 0f)
          .putInt("last_offer_minutes", 0)
          .putLong("last_offer_per_km", 0L)
          .putLong("last_offer_net", 0L)
          .putLong("last_offer_suggested_amount", 0L)
          .putString("last_offer_package", pkg)
          .putLong("last_offer_analyzed_at", System.currentTimeMillis())
          .apply()
        sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
      }
      return
    }
    val tripKm = routeValues.first()
    val pickupKm = pickupMatches.mapNotNull { match ->
      val value = match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: return@mapNotNull null
      val unit = match.groupValues[2].lowercase(Locale.ROOT)
      if (unit.startsWith("metro")) value / 1000.0 else value
    }.maxOrNull()
    val totalKm = if (pickupKm != null) pickupKm + tripKm else null
    val maxPickupKm = prefs.getFloat("auto_max_pickup_distance_km", 50f).toDouble().coerceAtLeast(0.0)
    val minuteMatches = Regex("([0-9]{1,3})\\s*(?:min|minutos?)", RegexOption.IGNORE_CASE).findAll(text).toList()
    val minutes = if (minuteMatches.size == 1) minuteMatches[0].groupValues[1].toIntOrNull() ?: 0 else 0
    val minimumPerKm = prefs.getFloat("auto_minimum_per_km", 2500f).toDouble()
    val targetPerHour = prefs.getFloat("auto_target_per_hour", 18000f).toDouble()
    val grossPerKm = if (totalKm != null && totalKm > 0.0) fare / totalKm else 0.0
    val net = fare.toDouble()
    val netPerHour = if (minutes > 0) net / (minutes / 60.0) else 0.0
    val decision = when {
      pickupKm == null || totalKm == null -> "REVISAR"
      pickupKm > maxPickupKm -> "RECHAZAR"
      grossPerKm < minimumPerKm -> "RECHAZAR"
      minutes > 0 && netPerHour < targetPerHour -> "REVISAR"
      else -> "ACEPTAR"
    }
    val reason = when (decision) {
      "ACEPTAR" -> "La tarifa por kilómetro cumple tu mínimo y la tarifa estimada alcanza tus criterios."
      "RECHAZAR" -> if (pickupKm != null && pickupKm > maxPickupKm)
        "La recogida está a %.1f km y supera tu máximo de %.1f km.".format(Locale("es", "CO"), pickupKm, maxPickupKm)
        else "La tarifa por kilómetro está por debajo de tu mínimo."
      else -> if (pickupKm == null || totalKm == null)
        "No pude verificar por separado la distancia de recogida y el recorrido; no se recomienda actuar."
        else "La tarifa cumple el mínimo por kilómetro, pero la meta por hora requiere revisión."
    }
    val signature = pkg + "|" + fare + "|" + tripKm + "|" + minutes + "|" + (pickupKm?.toString() ?: "?")
    val calculationKm = totalKm ?: tripKm
    val suggestedAmount = ceil(max(minimumPerKm, if (minutes > 0) targetPerHour * (minutes / 60.0) / calculationKm else minimumPerKm) * calculationKm / 1000.0).toLong() * 1000L
    prefs.edit().putString("last_offer_signature", signature).putString("last_offer_recommendation", decision)
      .putString("last_offer_reason", reason).putLong("last_offer_fare", fare).putFloat("last_offer_km", calculationKm.toFloat())
      .putInt("last_offer_minutes", minutes).putLong("last_offer_per_km", grossPerKm.toLong())
      .putLong("last_offer_net", net.toLong()).putLong("last_offer_suggested_amount", suggestedAmount)
      .putString("last_offer_package", pkg).putLong("last_offer_analyzed_at", System.currentTimeMillis()).apply()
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