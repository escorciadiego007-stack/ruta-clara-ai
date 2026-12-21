package com.rutaclara.android

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.location.Geocoder
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.text.Normalizer
import java.util.Locale
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import java.util.concurrent.Executors
import kotlin.math.ceil
import kotlin.math.max

/**
 * Lector y ejecutor de RUTA CLARA AI.
 * Lee el árbol de accesibilidad de las aplicaciones autorizadas; no muestra
 * transcripciones al conductor ni usa clics por coordenadas.
 */
class RutaClaraAccessibilityService : AccessibilityService() {
  private val routeExecutor = Executors.newSingleThreadExecutor()
  private val supportedPackages = setOf("com.ubercab.driver", "com.didiglobal.driver", "sinet.startup.inDriver")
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
    // Las acciones solo pueden ejecutarse desde el detalle individual actualmente analizado.
    if (!prefs.getBoolean("last_offer_is_detail", false)) return false
    val currentText = StringBuilder()
    collectVisibleText(root, currentText, 0)
    val currentHash = pkg + "|" + currentText.toString().trim().take(7000).hashCode()
    if (currentHash != (prefs.getString("last_processed_screen_hash", "") ?: "")) return false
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

    // Invalida la recomendación anterior solo cuando la pantalla realmente cambió.
    prefs.edit().putLong("last_offer_analyzed_at", 0L)
      .putString("last_processed_screen_hash", screenHash).apply()
    val originAddress = extractAddressAfterLabels(captured, setOf("recogida", "punto de recogida", "origen", "desde"))
    val destinationAddress = extractAddressAfterLabels(captured, setOf("destino", "punto de destino", "llegada", "hasta"))
    prefs.edit()
      .putString("lastScreenPackage", pkg)
      .putString("lastScreenText", captured)
      .putLong("lastScreenAt", System.currentTimeMillis())
      // Reemplazar siempre evita arrastrar direcciones/rutas de otra oferta.
      .putString("last_offer_origin_address", originAddress.orEmpty())
      .putString("last_offer_destination_address", destinationAddress.orEmpty())
      .putLong("last_offer_addresses_detected_at", System.currentTimeMillis())
      .putFloat("last_offer_route_km", 0f)
      .putInt("last_offer_route_minutes", 0)
      .putString("last_offer_route_status", if (!originAddress.isNullOrBlank() && !destinationAddress.isNullOrBlank()) "RESOLVING" else "")
      .putLong("last_offer_route_resolved_at", 0L)
      .apply()
    sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
    evaluateOfferAndAct(pkg, captured)
    // Si inDrive muestra las direcciones pero no los km del recorrido, resolver
    // coordenadas y pedir una ruta vial. La respuesta se descarta si la pantalla cambió.
    if (!originAddress.isNullOrBlank() && !destinationAddress.isNullOrBlank()) {
      resolveRoadRoute(pkg, captured, originAddress, destinationAddress)
    }
  }

  /**
   * El precio se extrae solo junto a un símbolo/etiqueta de moneda.
   * Las distancias de recogida marcadas con "~" se excluyen: no son los km del viaje.
   */
  private fun evaluateOfferAndAct(pkg: String, text: String, resolvedRouteKm: Double? = null, resolvedRouteMinutes: Int? = null) {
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

    val distanceRegex = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*(km|kil[oó]metros?|metros?)", RegexOption.IGNORE_CASE)
    val distanceMatches = distanceRegex.findAll(text).toList()
    val hasKilometerDistance = distanceMatches.any { !it.groupValues[2].lowercase(Locale.ROOT).startsWith("metro") }
    val pickupMatches = distanceMatches.filter { match ->
      val prefix = clean(text.substring(max(0, match.range.first - 64), match.range.first))
      val suffix = clean(text.substring(match.range.last + 1, minOf(text.length, match.range.last + 65)))
      val numericDistance = match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: -1.0
      val unit = match.groupValues[2].lowercase(Locale.ROOT)
      prefix.trimEnd().endsWith("~") || (unit.startsWith("metro") && (numericDistance == 0.0 || hasKilometerDistance)) ||
        Regex("recogida|hasta el conductor|distancia al conductor|para recogerte|por ti|distancia de recogida").containsMatchIn(prefix) ||
        Regex("recogida|hasta el conductor|distancia al conductor").containsMatchIn(suffix)
    }
    val routeMatches = distanceMatches.filterNot { it in pickupMatches }
    val visibleRouteValues = routeMatches.mapNotNull { match ->
      val value = match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: return@mapNotNull null
      val unit = match.groupValues[2].lowercase(Locale.ROOT)
      val kmValue = if (unit.startsWith("metro")) value / 1000.0 else value
      kmValue.takeIf { it > 0.0 && it <= 300.0 }
    }.distinct()
    val routeValues = if (visibleRouteValues.size == 1) visibleRouteValues
      else listOfNotNull(resolvedRouteKm?.takeIf { it > 0.0 })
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
    // La rentabilidad se calcula sobre todo lo que conduce el chofer:
    // distancia hasta la recogida + recorrido con el pasajero.
    val km = tripKm + (pickupKm ?: 0.0)
    val maxPickupKm = prefs.getFloat("auto_max_pickup_distance_km", 50f).toDouble().coerceAtLeast(0.0)
    val minuteMatches = Regex("([0-9]{1,3})\\s*(?:min|minutos?)", RegexOption.IGNORE_CASE).findAll(text).toList()
    val visibleMinutes = if (minuteMatches.size == 1) minuteMatches[0].groupValues[1].toIntOrNull() ?: 0 else 0
    val minutes = if (visibleMinutes > 0) visibleMinutes else (resolvedRouteMinutes ?: 0)
    val pricePerKm = prefs.getFloat("auto_price_per_km", prefs.getFloat("auto_minimum_per_km", 2500f)).toDouble().coerceAtLeast(0.0)
    val minimumFare = prefs.getFloat("auto_minimum_fare", 4000f).toDouble().coerceAtLeast(0.0)
    val grossPerKm = fare / km
    val net = fare.toDouble()
    // El precio objetivo se calcula con los kilómetros del recorrido del pasajero.
    // La recogida se conserva separada para priorización y límites de distancia.
    val calculatedPrice = max(tripKm * pricePerKm, minimumFare)
    val suggestedAmount = ceil(calculatedPrice / 1000.0).toLong() * 1000L
    val decision = when {
      pickupKm != null && pickupKm > maxPickupKm -> "RECHAZAR"
      fare >= suggestedAmount -> "ACEPTAR"
      else -> "NEGOCIAR"
    }
    val reason = when (decision) {
      "ACEPTAR" -> "La oferta iguala o supera el precio calculado con tu tarifa por km y mínimo por carrera."
      "NEGOCIAR" -> "La oferta está por debajo de tu precio configurado; corresponde proponer el valor calculado."
      else -> "La distancia de recogida supera el máximo configurado."
    }
    val signature = pkg + "|" + fare + "|" + tripKm + "|" + minutes + "|" + (pickupKm?.toString() ?: "?")
    prefs.edit().putString("last_offer_signature", signature).putString("last_offer_recommendation", decision)
      .putString("last_offer_reason", reason).putLong("last_offer_fare", fare).putFloat("last_offer_km", km.toFloat())
      .putFloat("last_offer_trip_km", tripKm.toFloat()).putFloat("last_offer_pickup_km", (pickupKm ?: 0.0).toFloat())
      .putFloat("last_offer_route_km", tripKm.toFloat())
      .putString("last_offer_route_status", if (visibleRouteValues.size == 1) "RESOLVED_INDRIVE" else prefs.getString("last_offer_route_status", "RESOLVING"))
      .putInt("last_offer_minutes", minutes).putLong("last_offer_per_km", grossPerKm.toLong())
      .putLong("last_offer_net", net.toLong()).putLong("last_offer_suggested_amount", suggestedAmount)
      .putBoolean("last_offer_is_detail", isInDriveDetail)
      .putString("last_offer_package", pkg).putLong("last_offer_analyzed_at", System.currentTimeMillis()).apply()

    // Ejecutar solo en el detalle individual de inDrive y únicamente cuando el
    // conductor habilitó expresamente el modo automático.
    if (isInDriveDetail && prefs.getBoolean("automatic_execution_enabled", false)) {
      when (decision) {
        "ACEPTAR" -> performVisibleAction("ACCEPT", null)
        "NEGOCIAR" -> performVisibleAction("SET_AND_MAKE_OFFER", suggestedAmount.toString())
      }
    }
    sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
  }

  /**
   * Only extracts addresses adjacent to an explicit origin/destination label.
   * Accessibility text is flattened using " · " separators; unlabelled place
   * names are deliberately not guessed as addresses.
   */
  private fun extractAddressAfterLabels(captured: String, labels: Set<String>): String? {
    val fragments = captured.split(" · ", "\n").map { it.trim() }.filter { it.isNotBlank() }
    for (index in fragments.indices) {
      val raw = fragments[index].trim()
      val normalized = clean(raw)
      val matchedLabel = labels.firstOrNull { candidate ->
        normalized == clean(candidate) ||
          normalized.startsWith(clean(candidate) + ":") ||
          normalized.startsWith(clean(candidate) + " ")
      } ?: continue
      val labelLength = matchedLabel.length
      val inline = if (normalized == clean(matchedLabel)) "" else raw.drop(labelLength).trim().trimStart(':', '-', ' ')
      val candidate = if (inline.isNotBlank()) inline else fragments.getOrNull(index + 1).orEmpty()
      val normalizedCandidate = clean(candidate)
      val isAnotherLabel = labels.any { normalizedCandidate == clean(it) }
      val looksLikeMetric = Regex("^[0-9]+(?:[.,][0-9]+)?\\s*(?:km|min|minutos?|metros?)$", RegexOption.IGNORE_CASE)
        .containsMatchIn(candidate)
      if (candidate.length in 5..180 && !isAnotherLabel && !looksLikeMetric) return candidate
    }
    return null
  }


  /**
   * Geocodifica las dos direcciones visibles y consulta una ruta vial OSRM.
   * El servidor público es solo una vía de prueba: no ofrece SLA para producción.
   */
  private fun resolveRoadRoute(pkg: String, captured: String, origin: String, destination: String) {
    val expectedScreenHash = pkg + "|" + captured.hashCode()
    routeExecutor.execute {
      try {
        @Suppress("DEPRECATION")
        val geocoder = Geocoder(this, Locale("es", "CO"))
        val from = geocodeUnique(geocoder, origin)
          ?: geocodeUnique(geocoder, "$origin, Atlántico, Colombia")
        val to = geocodeUnique(geocoder, destination)
          ?: geocodeUnique(geocoder, "$destination, Atlántico, Colombia")
        if (from == null || to == null) {
          if (prefs.getString("last_processed_screen_hash", "") == expectedScreenHash) {
            prefs.edit().putString("last_offer_route_status", "ADDRESS_AMBIGUOUS").apply()
            sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
          }
          return@execute
        }
        val url = URL(
          "https://router.project-osrm.org/route/v1/driving/" +
            "${from.longitude},${from.latitude};${to.longitude},${to.latitude}?overview=false&steps=false"
        )
        val connection = (url.openConnection() as HttpURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = 5000
          readTimeout = 5000
          setRequestProperty("User-Agent", "RutaClaraAI/1.0 route-estimate")
        }
        val payload = try {
          if (connection.responseCode !in 200..299) throw Exception("route_http_${connection.responseCode}")
          connection.inputStream.bufferedReader().use { it.readText() }
        } finally { connection.disconnect() }
        val route = JSONObject(payload).optJSONArray("routes")?.optJSONObject(0)
          ?: throw Exception("route_not_found")
        val routeKm = route.optDouble("distance", 0.0) / 1000.0
        val routeMinutes = kotlin.math.ceil(route.optDouble("duration", 0.0) / 60.0).toInt()
        if (routeKm <= 0.0 || routeKm > 300.0 || routeMinutes <= 0) throw Exception("invalid_route")
        // No permitir que una respuesta lenta sobrescriba la siguiente oferta/pantalla.
        if (prefs.getString("last_processed_screen_hash", "") != expectedScreenHash ||
          prefs.getString("last_offer_origin_address", "") != origin ||
          prefs.getString("last_offer_destination_address", "") != destination) return@execute
        prefs.edit()
          .putFloat("last_offer_route_km", routeKm.toFloat())
          .putInt("last_offer_route_minutes", routeMinutes)
          .putString("last_offer_route_status", "RESOLVED_OSRM")
          .putLong("last_offer_route_resolved_at", System.currentTimeMillis())
          .apply()
        evaluateOfferAndAct(pkg, captured, routeKm, routeMinutes)
        sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
      } catch (_: Exception) {
        if (prefs.getString("last_processed_screen_hash", "") == expectedScreenHash) {
          prefs.edit().putString("last_offer_route_status", "ROUTE_UNAVAILABLE").apply()
          sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
        }
      }
    }
  }


  /** Reject ambiguous geocoder matches instead of silently choosing the first place. */
  private fun geocodeUnique(geocoder: Geocoder, query: String): android.location.Address? {
    @Suppress("DEPRECATION")
    val matches = geocoder.getFromLocationName(query, 3).orEmpty()
    if (matches.size == 1) return matches.first()
    val normalizedQuery = clean(query)
    val exactMatches = matches.filter { result ->
      val line = clean(result.getAddressLine(0).orEmpty())
      line.isNotBlank() && (line.contains(normalizedQuery) || normalizedQuery.contains(line))
    }
    return exactMatches.singleOrNull()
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
    routeExecutor.shutdownNow()
    if (activeService === this) activeService = null
    super.onDestroy()
  }
}