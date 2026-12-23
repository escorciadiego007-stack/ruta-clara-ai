package com.rutaclara.android

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.graphics.Rect
import android.graphics.Bitmap
import android.view.Display
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.text.Normalizer
import java.util.Locale
import java.security.MessageDigest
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
  private val automationHandler = Handler(Looper.getMainLooper())
  @Volatile private var automationActionRunning = false
  @Volatile private var ocrCaptureRunning = false
  private val textRecognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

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

  private fun fingerprint(value: String): String = MessageDigest.getInstance("SHA-256")
    .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }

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
    if (!prefs.getBoolean("last_offer_is_detail", false)) return false
    val analyzedAt = prefs.getLong("last_offer_analyzed_at", 0L)
    if (analyzedAt <= 0L || System.currentTimeMillis() - analyzedAt > 12000L) return false
    val pkg = root.packageName?.toString() ?: return false
    val currentText = StringBuilder().also { collectVisibleText(root, it, 0) }.toString().trim().take(7000)
    val currentScreenHash = fingerprint(pkg + "|" + clean(currentText))
    if (currentScreenHash != (prefs.getString("last_offer_screen_hash", "") ?: "")) return false
    // La acción debe ejecutarse en la misma aplicación que produjo la oferta analizada.
    val analyzedPackage = prefs.getString("last_offer_package", "") ?: ""
    if (analyzedPackage.isBlank() || pkg != analyzedPackage) return false
    val recommendation = prefs.getString("last_offer_recommendation", "") ?: ""
    val fare = prefs.getLong("last_offer_fare", 0L)
    val totalKm = prefs.getFloat("last_offer_km", 0f)
    if (fare <= 0L || totalKm <= 0f || recommendation == "REVISAR") return false
    when (action) {
      "ACCEPT" -> if (recommendation != "ACEPTAR") return false
      "REJECT" -> if (recommendation != "RECHAZAR") return false
      "MAKE_OFFER", "SET_OFFER_AMOUNT", "SET_AND_MAKE_OFFER" -> {
        if (pkg != "sinet.startup.inDriver" || recommendation != "RECHAZAR") return false
        val reason = prefs.getString("last_offer_reason", "") ?: ""
        if (reason.contains("recogida está")) return false
      }
    }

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
    prefs.edit().putLong("last_offer_analyzed_at", 0L)
      .putBoolean("last_offer_is_detail", false).apply()

    val text = StringBuilder()
    collectVisibleText(root, text, 0)
    val captured = text.toString().trim().take(7000)
    if (captured.isBlank()) {
      requestOcrFallback(pkg, fingerprint(pkg + "|"))
      return
    }
    val visibleFareCount = offerFareRegex.findAll(captured).count()
    val visibleDistanceCount = offerDistanceRegex.findAll(captured).count()
    val currentTreeHash = fingerprint(pkg + "|" + clean(captured))
    if (visibleFareCount == 0 || (visibleFareCount == 1 && visibleDistanceCount < 2)) requestOcrFallback(pkg, currentTreeHash)

    prefs.edit().putString("lastScreenPackage", pkg).putString("lastScreenText", captured)
      .putString("last_offer_screen_hash", fingerprint(pkg + "|" + clean(captured)))
      .putLong("lastScreenAt", System.currentTimeMillis()).apply()
    sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
    val autoState = prefs.getString("last_auto_action_state", "") ?: ""
    val normalizedScreen = clean(captured)
    val declined = normalizedScreen.let {
      it.contains("no acepto tu oferta") || it.contains("oferta rechazada") ||
        it.contains("no fue aceptada") || it.contains("rechazo tu oferta") ||
        it.contains("el pasajero rechazo") || it.contains("pasajero no acepto")
    }
    val accepted = normalizedScreen.let {
      it.contains("oferta aceptada") || it.contains("acepto tu oferta") ||
        it.contains("viaje aceptado") || it.contains("solicitud aceptada") ||
        it.contains("pasajero acepto") || it.contains("conductor asignado")
    }
    if (prefs.getBoolean("automatic_execution_enabled", false) &&
      autoState == "PICKUP_REJECT_SENT" &&
      (normalizedScreen.contains("solicitud rechazada") || normalizedScreen.contains("viaje rechazado") ||
        normalizedScreen.contains("oferta rechazada"))) {
      performGlobalAction(GLOBAL_ACTION_BACK)
      return
    }
    if (prefs.getBoolean("automatic_execution_enabled", false) &&
      autoState in setOf("COUNTEROFFER_SELECTED", "COUNTEROFFER_SENT", "ACCEPT_SENT")) {
      if (accepted) {
        prefs.edit().putString("last_auto_action_state",
          if (autoState.startsWith("COUNTEROFFER")) "COUNTEROFFER_ACCEPTED" else "ACCEPT_CONFIRMED")
          .putLong("last_auto_confirmed_at", System.currentTimeMillis()).apply()
        sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
        return
      }
      if (declined && autoState.startsWith("COUNTEROFFER") &&
        System.currentTimeMillis() - prefs.getLong("last_auto_action_at", 0L) < 120000L) {
        prefs.edit().putString("last_auto_action_state", "COUNTEROFFER_DECLINED")
          .putLong("last_auto_declined_at", System.currentTimeMillis()).apply()
        performGlobalAction(GLOBAL_ACTION_BACK)
        return
      }
    }
    val cards = mutableListOf<Pair<Int, String>>()
    collectOfferCardTexts(root, cards, 0)
    when {
      cards.size > 1 -> {
        evaluateOfferQueue(pkg, cards)
        prefs.edit().putBoolean("last_offer_is_detail", false)
          .putInt("last_visible_offer_count", cards.size).apply()
        if (prefs.getBoolean("automatic_execution_enabled", false)) {
          val previousFingerprint = prefs.getString("last_auto_active_card_fingerprint", "") ?: ""
          val previousPosition = prefs.getInt("last_auto_active_card_position", Int.MIN_VALUE)
          val previousListFingerprint = prefs.getString("last_auto_list_fingerprint", "") ?: ""
          val currentListFingerprint = fingerprint(cards.joinToString("|") { fingerprint(clean(it.second)) })
          val activeIndex = cards.indexOfFirst {
            fingerprint(clean(it.second)) == previousFingerprint && it.first == previousPosition
          }
          val nextIndex = if (previousListFingerprint == currentListFingerprint && activeIndex >= 0) activeIndex + 1 else 0
          openQueuedOffer(root, cards, nextIndex)
        }
      }
      cards.size == 1 -> {
        val priorQueueCount = prefs.getInt("last_offer_queue_count", 0)
        val normalizedScreen = clean(captured)
        val hasDestination = normalizedScreen.contains("destino") || normalizedScreen.contains("llegada")
        val hasPickup = normalizedScreen.contains("recogida") || normalizedScreen.contains("origen")
        val isDetail = hasDestination && (hasPickup || normalizedScreen.contains("solicitud de viaje") || normalizedScreen.contains("detalle del viaje"))
        prefs.edit().putString("current_offer_candidate_hash", fingerprint(clean(cards.single().second)))
          .putInt("current_offer_candidate_position", cards.single().first)
          .putBoolean("last_offer_is_detail", isDetail).apply()
        // En la pantalla de detalle de inDrive, la tarjeta y el mapa son ramas
        // distintas del árbol de accesibilidad. Analizar solo la tarjeta pierde la
        // distancia A→B que aparece sobre el mapa (por ejemplo, 1,5 km).
        // Si la pantalla completa contiene un único precio y al menos dos distancias,
        // unir ambos bloques para clasificar "~8,2 km" como recogida y "1,5 km"
        // como recorrido. Si no se cumplen esas condiciones, conservar el análisis
        // aislado para no mezclar ofertas ni datos de otras tarjetas.
        val screenFareCount = offerFareRegex.findAll(captured).count()
        val screenDistanceCount = offerDistanceRegex.findAll(captured).count()
        val analysisText = if (
          isDetail && screenFareCount == 1 && screenDistanceCount >= 2
        ) captured else cards.single().second
        evaluateOfferCard(pkg, analysisText)
        if (!isDetail || priorQueueCount <= 1) saveSingleOfferQueue()
        prefs.edit().putInt("last_visible_offer_count", 1).apply()
        if (isDetail && prefs.getBoolean("automatic_execution_enabled", false)) {
          if (prefs.getString("last_auto_action_state", "") == "COUNTEROFFER_SELECTED") sendSelectedCounteroffer(root)
          else runAutomaticDecision(root)
        } else if (!isDetail && prefs.getBoolean("automatic_execution_enabled", false)) {
          openQueuedOffer(root, cards, 0)
        }
      }
      else -> {
        // Algunas versiones de inDrive dividen precio y distancias entre nodos hermanos.
        // Si hay exactamente un precio en toda la pantalla, usamos el texto completo como
        // respaldo; si aparecen varios precios, nunca mezclamos ofertas.
        val screenText = StringBuilder().also { collectVisibleText(root, it, 0) }.toString().trim()
        val screenFareCount = offerFareRegex.findAll(screenText).count()
        val screenDistanceCount = offerDistanceRegex.findAll(screenText).count()
        when {
          screenFareCount == 1 && screenDistanceCount >= 1 -> {
            prefs.edit().putString("current_offer_candidate_hash", fingerprint(clean(screenText))).putInt("current_offer_candidate_position", -1).apply()
            val normalized = clean(screenText)
            val isDetail = (normalized.contains("destino") || normalized.contains("llegada")) &&
              (normalized.contains("recogida") || normalized.contains("origen") || normalized.contains("solicitud de viaje") || normalized.contains("detalle del viaje"))
            prefs.edit().putBoolean("last_offer_is_detail", isDetail).apply()
            evaluateOfferCard(pkg, screenText)
            if (!isDetail || prefs.getInt("last_offer_queue_count", 0) <= 1) saveSingleOfferQueue()
            prefs.edit().putInt("last_visible_offer_count", 1).apply()
            if (isDetail && prefs.getBoolean("automatic_execution_enabled", false)) {
              if (prefs.getString("last_auto_action_state", "") == "COUNTEROFFER_SELECTED") sendSelectedCounteroffer(root)
              else runAutomaticDecision(root)
            }
          }
          screenFareCount > 1 -> {
            storeWaitingOffer(pkg, 0L, -1f, "Hay varias ofertas o precios visibles. Abre una sola oferta para analizarla.")
            prefs.edit().putInt("last_visible_offer_count", screenFareCount).apply()
          }
          else -> {
            storeNoOffer(pkg)
            prefs.edit().putInt("last_visible_offer_count", 0).apply()
          }
        }
      }
    }
    sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
  }


  /** Captura la ventana de la app y ejecuta OCR local solo cuando el árbol no expone los datos necesarios. */
  private fun requestOcrFallback(pkg: String, requestedScreenHash: String) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || ocrCaptureRunning) return
    if (prefs.getString("last_ocr_requested_screen_hash", "") == requestedScreenHash) return
    val now = System.currentTimeMillis()
    if (now - prefs.getLong("last_ocr_capture_at", 0L) < 1500L) return
    val root = rootInActiveWindow ?: return
    if (root.packageName?.toString() != pkg || pkg !in supportedPackages) return
    ocrCaptureRunning = true
    prefs.edit().putLong("last_ocr_capture_at", now)
      .putString("last_ocr_requested_screen_hash", requestedScreenHash).apply()
    val callback = object : AccessibilityService.TakeScreenshotCallback() {
      override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
        var hardwareBitmap: Bitmap? = null
        var softwareBitmap: Bitmap? = null
        try {
          val buffer = screenshot.hardwareBuffer
          hardwareBitmap = Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)
          buffer.close()
          softwareBitmap = hardwareBitmap?.copy(Bitmap.Config.ARGB_8888, false)
          hardwareBitmap?.recycle()
          hardwareBitmap = null
          val bitmap = softwareBitmap ?: run { ocrCaptureRunning = false; return }
          val image = InputImage.fromBitmap(bitmap, 0)
          textRecognizer.process(image)
            .addOnSuccessListener { result -> analyzeOcrFallback(pkg, result.text, requestedScreenHash) }
            .addOnFailureListener { }
            .addOnCompleteListener {
              try { bitmap.recycle() } catch (_: Exception) { }
              ocrCaptureRunning = false
            }
        } catch (_: Exception) {
          try { hardwareBitmap?.recycle() } catch (_: Exception) { }
          try { softwareBitmap?.recycle() } catch (_: Exception) { }
          ocrCaptureRunning = false
        }
      }
      override fun onFailure(errorCode: Int) { ocrCaptureRunning = false }
    }
    try {
      if (Build.VERSION.SDK_INT >= 34) takeScreenshotOfWindow(root.windowId, mainExecutor, callback)
      else takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, callback)
    } catch (_: Exception) { ocrCaptureRunning = false }
  }

  /** OCR es respaldo: solo procesa una oferta inequívoca y mantiene el árbol como referencia para verificar clics. */
  private fun analyzeOcrFallback(pkg: String, ocrText: String, requestedScreenHash: String) {
    if (!prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false)) return
    val root = rootInActiveWindow ?: return
    if (root.packageName?.toString() != pkg || pkg !in supportedPackages) return
    val text = ocrText.replace('\u00A0', ' ').replace('\u202F', ' ')
      .replace(Regex("\\s+"), " ").trim().take(7000)
    val fares = offerFareRegex.findAll(text).count()
    val distances = offerDistanceRegex.findAll(text).count()
    val treeText = StringBuilder().also { collectVisibleText(root, it, 0) }.toString().trim().take(7000)
    val currentTreeHash = fingerprint(pkg + "|" + clean(treeText))
    if (currentTreeHash != requestedScreenHash) return
    prefs.edit().putString("lastScreenPackage", pkg).putString("lastScreenText", treeText)
      .putString("last_offer_screen_hash", fingerprint(pkg + "|" + clean(treeText)))
      .putLong("lastScreenAt", System.currentTimeMillis()).apply()
    when {
      fares == 1 && distances >= 1 -> {
        val normalized = clean(text)
        val hasDestination = normalized.contains("destino") || normalized.contains("llegada")
        val hasPickup = normalized.contains("recogida") || normalized.contains("origen")
        val isDetail = hasDestination && (hasPickup || normalized.contains("solicitud de viaje") || normalized.contains("detalle del viaje"))
        prefs.edit().putString("current_offer_candidate_hash", fingerprint(clean(text)))
          .putInt("current_offer_candidate_position", -1)
          .putBoolean("last_offer_is_detail", isDetail).apply()
        evaluateOfferCard(pkg, text)
        if (isDetail && prefs.getBoolean("automatic_execution_enabled", false)) {
          if (prefs.getString("last_auto_action_state", "") == "COUNTEROFFER_SELECTED") sendSelectedCounteroffer(root)
          else runAutomaticDecision(root)
        }
      }
      fares > 1 -> storeWaitingOffer(pkg, 0L, -1f, "OCR detectó varias ofertas en pantalla. Abre una sola oferta para analizarla.")
    }
    sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
  }

  private val offerFareRegex = Regex("(?:COL\\s*\\$|COP|\\$)\\s*([0-9][0-9., ]{2,})|([0-9][0-9., ]{3,})\\s*(?:COP|pesos)", RegexOption.IGNORE_CASE)
  private val offerDistanceRegex = Regex("([0-9]+(?:[.,][0-9]+)?)\\s*(km|kil[oó]metros?|m|metros?)\\b", RegexOption.IGNORE_CASE)
  private val offerContextRegex = Regex("recogida|destino|viaje|oferta|pasajero|conductor|minutos?|\\bkm\\b", RegexOption.IGNORE_CASE)

  private fun collectOfferCardTexts(node: AccessibilityNodeInfo?, out: MutableList<Pair<Int, String>>, depth: Int) {
    if (node == null || depth > 22 || out.size >= 30 || !node.isVisibleToUser) return
    val subtree = StringBuilder()
    collectVisibleText(node, subtree, 0)
    val candidate = subtree.toString().trim()
    if (offerFareRegex.findAll(candidate).count() == 1 &&
      (offerDistanceRegex.containsMatchIn(candidate) || offerContextRegex.containsMatchIn(candidate))) {
      val normalized = clean(candidate)
      val bounds = Rect()
      node.getBoundsInScreen(bounds)
      // Solo eliminar la misma tarjeta repetida en el mismo punto de la jerarquía.
      // Dos tarjetas visualmente idénticas en posiciones distintas son dos ofertas.
      // Este criterio se mantiene para no perder ofertas repetidas legítimas.
      if (out.none { it.first == bounds.top && clean(it.second) == normalized }) {
        out.add(bounds.top to candidate)
      }
      return
    }
    for (i in 0 until node.childCount) {
      try { collectOfferCardTexts(node.getChild(i), out, depth + 1) } catch (_: Exception) { }
    }
  }

  private fun captureCurrentOffer(): JSONObject {
    val item = JSONObject()
    item.put("last_offer_signature", prefs.getString("last_offer_signature", "") ?: "")
    item.put("last_offer_recommendation", prefs.getString("last_offer_recommendation", "") ?: "")
    item.put("last_offer_reason", prefs.getString("last_offer_reason", "") ?: "")
    item.put("last_offer_fare", prefs.getLong("last_offer_fare", 0L))
    item.put("last_offer_km", prefs.getFloat("last_offer_km", 0f).toDouble())
    item.put("last_offer_trip_km", prefs.getFloat("last_offer_trip_km", 0f).toDouble())
    item.put("last_offer_pickup_km", prefs.getFloat("last_offer_pickup_km", -1f).toDouble())
    item.put("last_offer_minutes", prefs.getInt("last_offer_minutes", 0))
    item.put("last_offer_per_km", prefs.getLong("last_offer_per_km", 0L))
    item.put("last_offer_net", prefs.getLong("last_offer_net", 0L))
    item.put("last_offer_suggested_amount", prefs.getLong("last_offer_suggested_amount", 0L))
    item.put("last_offer_package", prefs.getString("last_offer_package", "") ?: "")
    item.put("last_offer_is_detail", prefs.getBoolean("last_offer_is_detail", false))
    item.put("last_offer_analyzed_at", prefs.getLong("last_offer_analyzed_at", 0L))
    return item
  }

  private fun restoreOffer(item: JSONObject) {
    val edit = prefs.edit()
      .putString("last_offer_signature", item.optString("last_offer_signature"))
      .putString("last_offer_recommendation", item.optString("last_offer_recommendation"))
      .putString("last_offer_reason", item.optString("last_offer_reason"))
      .putLong("last_offer_fare", item.optLong("last_offer_fare"))
      .putFloat("last_offer_km", item.optDouble("last_offer_km").toFloat())
      .putFloat("last_offer_trip_km", item.optDouble("last_offer_trip_km").toFloat())
      .putFloat("last_offer_pickup_km", item.optDouble("last_offer_pickup_km", -1.0).toFloat())
      .putInt("last_offer_minutes", item.optInt("last_offer_minutes"))
      .putLong("last_offer_per_km", item.optLong("last_offer_per_km"))
      .putLong("last_offer_net", item.optLong("last_offer_net"))
      .putLong("last_offer_suggested_amount", item.optLong("last_offer_suggested_amount"))
      .putString("last_offer_package", item.optString("last_offer_package"))
      .putBoolean("last_offer_is_detail", item.optBoolean("last_offer_is_detail", false))
      .putLong("last_offer_analyzed_at", item.optLong("last_offer_analyzed_at"))
    edit.apply()
  }

  private fun saveSingleOfferQueue() {
    val item = captureCurrentOffer()
    val signature = item.optString("last_offer_signature")
    val array = JSONArray()
    if (signature.isNotBlank()) array.put(item)
    prefs.edit().putString("last_offer_queue_json", array.toString())
      .putInt("last_offer_queue_count", array.length())
      .putInt("selected_offer_index", if (signature.isNotBlank()) 0 else -1)
      .putString("selected_offer_signature", signature).apply()
  }

  /** Evalúa cada tarjeta aislada, ordenada por su posición vertical, y deduplica por firma estable. */
  private fun evaluateOfferQueue(pkg: String, cards: List<Pair<Int, String>>) {
    // Identidad por contenido normalizado: no contar dos veces la misma tarjeta
    // solo porque Android la exponga desde distintos nodos/posiciones del árbol.
    // collectOfferCardTexts ya elimina el mismo nodo/tarjeta repetido en el mismo borde superior.
    // No deduplicar por texto: dos ofertas reales pueden tener exactamente los mismos datos.
    val unique = cards.sortedBy { it.first }
    val queue = JSONArray()
    val seen = mutableSetOf<String>()
    for ((position, cardText) in unique) {
      prefs.edit().putString("current_offer_candidate_hash", fingerprint(clean(cardText))).putInt("current_offer_candidate_position", position).apply()
      evaluateOfferCard(pkg, cardText)
      val item = captureCurrentOffer()
      val signature = item.optString("last_offer_signature")
      item.put("card_text", cardText)
      item.put("card_position", position)
      item.put("card_fingerprint", fingerprint(clean(cardText)))
      if (signature.isNotBlank() && seen.add(signature)) queue.put(item)
    }
    val selected = if (queue.length() > 0) queue.getJSONObject(0) else null
    prefs.edit()
      .putString("last_offer_queue_json", queue.toString())
      .putInt("last_offer_queue_count", queue.length())
      .putInt("selected_offer_index", if (selected != null) 0 else -1)
      .putString("selected_offer_signature", selected?.optString("last_offer_signature").orEmpty())
      .apply()
    if (selected != null) restoreOffer(selected)
    else storeWaitingOffer(pkg, 0L, -1f, "No pude separar las ofertas con seguridad. ESPERAR / CONFIRMAR.")
  }

  /** Limpia cualquier oferta anterior cuando la pantalla actual no contiene una oferta reconocible. */
  private fun storeNoOffer(pkg: String) {
    prefs.edit()
      .putString("last_offer_signature", "")
      .putString("last_spoken_offer_signature", "")
      .putString("last_offer_recommendation", "")
      .putString("last_offer_reason", "Esperando una oferta visible.")
      .putLong("last_offer_fare", 0L)
      .putFloat("last_offer_km", 0f)
      .putFloat("last_offer_trip_km", 0f)
      .putFloat("last_offer_pickup_km", -1f)
      .putInt("last_offer_minutes", 0)
      .putLong("last_offer_per_km", 0L)
      .putLong("last_offer_net", 0L)
      .putLong("last_offer_suggested_amount", 0L)
      .putString("last_offer_queue_json", "[]")
      .putInt("last_offer_queue_count", 0)
      .putInt("selected_offer_index", -1)
      .putString("selected_offer_signature", "")
      .putString("last_offer_package", pkg)
      .putLong("last_offer_analyzed_at", 0L)
      .apply()
  }

  private fun storeWaitingOffer(pkg: String, fare: Long, pickupKm: Float, reason: String) {
    // Firma estable: los eventos repetidos de la misma pantalla no deben repetir el aviso de voz.
    val candidateHash = prefs.getString("current_offer_candidate_hash", "") ?: ""
    val candidatePosition = prefs.getInt("current_offer_candidate_position", -1)
    val signature = "$pkg|WAIT|$fare|$pickupKm|$candidatePosition|$candidateHash|${reason.hashCode()}"
    prefs.edit().putString("last_offer_signature", signature)
      .putString("last_offer_recommendation", "REVISAR").putString("last_offer_reason", reason)
      .putLong("last_offer_fare", fare).putFloat("last_offer_km", 0f)
      .putFloat("last_offer_trip_km", 0f).putFloat("last_offer_pickup_km", pickupKm)
      .putInt("last_offer_minutes", 0).putLong("last_offer_per_km", 0L)
      .putLong("last_offer_net", 0L).putLong("last_offer_suggested_amount", 0L)
      .putString("last_offer_queue_json", "[]").putInt("last_offer_queue_count", 0)
      .putInt("selected_offer_index", -1).putString("selected_offer_signature", "")
      .putString("last_offer_package", pkg)
      .putLong("last_offer_analyzed_at", System.currentTimeMillis()).apply()
  }

  private fun evaluateOfferCard(pkg: String, cardText: String) {
    if (!prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false)) return
    // Normaliza espacios no separables que aparecen en importes y textos de Android.
    val text = cardText.replace('\u00A0', ' ').replace('\u202F', ' ')
      .replace(Regex("\\s+"), " ").trim()
    val fares = offerFareRegex.findAll(text).toList()
    if (fares.size != 1) {
      storeWaitingOffer(pkg, 0L, -1f, "El precio es ambiguo. ESPERAR / CONFIRMAR.")
      return
    }
    val raw = fares[0].groups[1]?.value ?: fares[0].groups[2]?.value ?: run {
      storeWaitingOffer(pkg, 0L, -1f, "No pude leer el precio de esta oferta. ESPERAR / CONFIRMAR.")
      return
    }
    val fare = raw.replace(Regex("[^0-9]"), "").toLongOrNull()
    if (fare == null || fare !in 1000L..2000000L) {
      storeWaitingOffer(pkg, 0L, -1f, "No pude reconocer el precio. ESPERAR / CONFIRMAR.")
      return
    }
    val pickups = mutableListOf<Double>()
    val trips = mutableListOf<Double>()
    for (match in offerDistanceRegex.findAll(text)) {
      val prefix = clean(text.substring(max(0, match.range.first - 48), match.range.first))
      val suffix = clean(text.substring(match.range.last + 1, minOf(text.length, match.range.last + 49)))
      val value = match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: continue
      val unit = clean(match.groupValues[2])
      val km = if (unit == "m" || unit.startsWith("metro")) value / 1000.0 else value
      val pickupLabel = Regex("recogida|hasta el conductor|distancia al conductor|distancia de recogida|para recogerte|por ti|de ti|hasta ti|hacia ti|a tu ubicacion|desde tu ubicacion|distancia hasta ti|por recogerte")
      if (prefix.contains("~") || pickupLabel.containsMatchIn(prefix) || pickupLabel.containsMatchIn(suffix)) pickups.add(km)
      else trips.add(km)
    }
    if (pickups.size > 1) {
      storeWaitingOffer(pkg, fare, -1f, "Hay varias distancias posibles de recogida. ESPERAR / CONFIRMAR.")
      return
    }
    // En el detalle de inDrive, algunas versiones no etiquetan los dos tramos:
    // muestran primero la distancia azul (conductor→A) y después la verde (A→B).
    // Solo aplicar este orden cuando ya se identificó una pantalla de detalle y
    // hay exactamente dos distancias sin etiqueta; nunca inferirlo en la cola.
    if (pkg == "sinet.startup.inDriver" &&
      prefs.getBoolean("last_offer_is_detail", false) &&
      pickups.isEmpty() && trips.size == 2) {
      pickups.add(trips.removeAt(0))
    }
    val pickupKm = pickups.singleOrNull()
    val pickupWasEstimated = pickupKm == null
    // Si no se identifica la recogida, mostrar un cálculo provisional usando el
    // recorrido visible, pero forzar REVISAR y bloquear cualquier acción automática.
    // Si la recogida no aparece claramente en la pantalla, el cálculo será provisional
    // y la decisión quedará en REVISAR: nunca se acepta automáticamente con ese dato ausente.
    if (trips.size != 1) {
      storeWaitingOffer(pkg, fare, (pickupKm ?: -1.0).toFloat(),
        if (trips.isEmpty()) "Detecté el precio y la recogida, pero no la distancia del recorrido. ESPERAR / CONFIRMAR."
        else "Hay varias distancias posibles para el recorrido. ESPERAR / CONFIRMAR.")
      return
    }
    val tripKm = trips[0]
    if (tripKm !in 0.2..300.0) {
      storeWaitingOffer(pkg, fare, (pickupKm ?: -1.0).toFloat(), "La distancia del recorrido no es válida. ESPERAR / CONFIRMAR.")
      return
    }
    val minuteMatches = Regex("([0-9]{1,3})\\s*(?:min|minutos?)", RegexOption.IGNORE_CASE).findAll(text).toList()
    // En el detalle pueden aparecer los minutos de ambos tramos (azul y verde).
    // Sumarlos evita perder la duración total por exigir un único número.
    val isInDriveDetail = pkg == "sinet.startup.inDriver" &&
      prefs.getBoolean("last_offer_is_detail", false)
    val minutes = when {
      isInDriveDetail && minuteMatches.size == 2 ->
        minuteMatches.sumOf { it.groupValues[1].toIntOrNull() ?: 0 }
      minuteMatches.size == 1 -> minuteMatches[0].groupValues[1].toIntOrNull() ?: 0
      else -> 0
    }
    val minimumPerKm = prefs.getFloat("auto_minimum_per_km", 2500f).toDouble()
    val fuelPrice = prefs.getFloat("auto_fuel_price", 15000f).toDouble()
    val kmPerLiter = prefs.getFloat("auto_km_per_liter", 35f).toDouble().coerceAtLeast(0.1)
    val maintenance = prefs.getFloat("auto_maintenance_per_km", 350f).toDouble()
    val otherCosts = prefs.getFloat("auto_other_costs_per_km", 100f).toDouble()
    val targetPerHour = prefs.getFloat("auto_target_per_hour", 18000f).toDouble()
    val totalKm = tripKm + (pickupKm ?: 0.0)
    if (totalKm <= 0.0) {
      storeWaitingOffer(pkg, fare, (pickupKm ?: -1.0).toFloat(), "La distancia total no es válida. ESPERAR / CONFIRMAR.")
      return
    }
    val grossPerKm = fare / totalKm
    val costPerKm = fuelPrice / kmPerLiter + maintenance + otherCosts
    val net = fare - costPerKm * totalKm
    val netPerHour = if (minutes > 0) net / (minutes / 60.0) else 0.0
    val maxPickupKm = prefs.getFloat("auto_max_pickup_distance_km", 5f).toDouble().coerceAtLeast(0.0)
    val decision = when {
      pickupWasEstimated -> "REVISAR"
      pickupKm != null && pickupKm > maxPickupKm -> "RECHAZAR"
      grossPerKm < minimumPerKm || net <= 0 -> "RECHAZAR"
      minutes <= 0 -> "REVISAR"
      netPerHour >= targetPerHour -> "ACEPTAR"
      else -> "REVISAR"
    }
    val reason = when (decision) {
      "ACEPTAR" -> "La tarifa por kilómetro total y la ganancia estimada superan tus límites."
      "REVISAR" -> if (pickupWasEstimated) "Evaluación provisional: no se detectó la distancia de recogida; se calculó con la distancia visible." else "Faltan datos o la oferta no supera con claridad tus límites."
      "RECHAZAR" -> if (pickupKm != null && pickupKm > maxPickupKm) "La recogida está a %.1f km y supera tu máximo de %.1f km.".format(Locale("es", "CO"), pickupKm, maxPickupKm) else "La tarifa o la ganancia neta estimada están por debajo de tus límites."
      else -> "Faltan datos o la oferta no supera con claridad tus límites."
    }
    val candidatePosition = prefs.getInt("current_offer_candidate_position", -1)
    val signature = "$pkg|$fare|$tripKm|$minutes|${pickupKm ?: "?"}|$candidatePosition|${fingerprint(clean(text))}|$decision|${reason.hashCode()}"
    val suggestedAmount = ceil(max(minimumPerKm, costPerKm + if (minutes > 0) targetPerHour * (minutes / 60.0) / totalKm else minimumPerKm) * totalKm / 1000.0).toLong() * 1000L
    val previousOfferSignature = prefs.getString("last_offer_signature", "") ?: ""
    if (previousOfferSignature != signature) prefs.edit().putString("last_auto_action_state", "").apply()
    prefs.edit().putString("last_offer_signature", signature)
      .putString("last_offer_recommendation", decision).putString("last_offer_reason", reason)
      .putLong("last_offer_fare", fare).putFloat("last_offer_km", totalKm.toFloat())
      .putFloat("last_offer_trip_km", tripKm.toFloat()).putFloat("last_offer_pickup_km", (pickupKm ?: -1.0).toFloat())
      .putInt("last_offer_minutes", minutes).putLong("last_offer_per_km", grossPerKm.toLong())
      .putLong("last_offer_net", net.toLong()).putLong("last_offer_suggested_amount", suggestedAmount)
      .putString("last_offer_package", pkg).putLong("last_offer_analyzed_at", System.currentTimeMillis()).apply()
  }


  /** Abre la tarjeta superior de la cola solo si sigue visible y su identidad coincide. */
  private fun openQueuedOffer(root: AccessibilityNodeInfo, cards: List<Pair<Int, String>>, index: Int) {
    if (!prefs.getBoolean("automatic_execution_enabled", false) ||
      !prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false)) return
    if (index !in cards.indices || automationActionRunning) return
    val (position, cardText) = cards[index]
    val signature = fingerprint(clean(cardText))
    val screenText = StringBuilder().also { collectVisibleText(root, it, 0) }.toString()
    val openKey = fingerprint(signature + "|" + position + "|" + fingerprint(clean(screenText)))
    if (prefs.getString("last_auto_opened_card", "") == openKey) return
    val matches = mutableListOf<AccessibilityNodeInfo>()
    findOfferCardNode(root, signature, position, matches, 0)
    if (matches.size != 1) return
    val clickable = findClickableAncestor(matches.single()) ?: return
    val listFingerprint = fingerprint(cards.joinToString("|") { fingerprint(clean(it.second)) })
    prefs.edit().putString("last_auto_opened_card", openKey)
      .putString("last_auto_list_fingerprint", listFingerprint)
      .putString("last_auto_active_card_fingerprint", signature)
      .putInt("last_auto_active_card_position", position)
      .putLong("last_auto_opened_at", System.currentTimeMillis()).apply()
    automationActionRunning = true
    val clicked = try { clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Exception) { false }
    automationActionRunning = false
    if (!clicked) prefs.edit().remove("last_auto_opened_card").apply()
  }

  private fun findOfferCardNode(
    node: AccessibilityNodeInfo?, targetFingerprint: String, targetTop: Int,
    out: MutableList<AccessibilityNodeInfo>, depth: Int
  ) {
    if (node == null || depth > 22 || out.size > 1 || !node.isVisibleToUser) return
    val text = StringBuilder()
    collectVisibleText(node, text, 0)
    val candidate = text.toString().trim()
    if (offerFareRegex.findAll(candidate).count() == 1 &&
      fingerprint(clean(candidate)) == targetFingerprint) {
      val bounds = Rect()
      node.getBoundsInScreen(bounds)
      if (bounds.top == targetTop) {
        out.add(node)
        return
      }
    }
    for (i in 0 until node.childCount) {
      if (out.size > 1) break
      try { findOfferCardNode(node.getChild(i), targetFingerprint, targetTop, out, depth + 1) }
      catch (_: Exception) { }
    }
  }

  private fun findClickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
    var target: AccessibilityNodeInfo? = node
    var hops = 0
    while (target != null && hops <= 6) {
      if (target.isClickable && target.isVisibleToUser) return target
      target = target.parent
      hops++
    }
    return null
  }

  /** Ejecuta decisiones inequívocas solo en el detalle individual y vigente de inDrive. */
  private fun runAutomaticDecision(root: AccessibilityNodeInfo) {
    if (automationActionRunning || !prefs.getBoolean("automatic_execution_enabled", false) ||
      !prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false)) return
    if (root.packageName?.toString() !in supportedPackages ||
      !prefs.getBoolean("last_offer_is_detail", false)) return
    val analyzedAt = prefs.getLong("last_offer_analyzed_at", 0L)
    if (analyzedAt <= 0L || System.currentTimeMillis() - analyzedAt > 12000L) return
    val signature = prefs.getString("last_offer_signature", "") ?: return
    if (signature.isBlank() || prefs.getString("last_auto_action_signature", "") == signature) return
    val decision = prefs.getString("last_offer_recommendation", "") ?: return
    val reason = prefs.getString("last_offer_reason", "") ?: ""
    automationActionRunning = true
    try {
      when (decision) {
        "ACEPTAR" -> {
          if (performVisibleAction("ACCEPT", null)) {
            prefs.edit().putString("last_auto_action_signature", signature)
              .putString("last_auto_action_state", "ACCEPT_SENT")
              .putLong("last_auto_action_at", System.currentTimeMillis()).apply()
            scheduleAcceptVerification(signature)
          }
        }
        "RECHAZAR" -> {
          if (reason.contains("recogida está", ignoreCase = true) || root.packageName?.toString() != "sinet.startup.inDriver") {
            if (performVisibleAction("REJECT", null)) {
              prefs.edit().putString("last_auto_action_signature", signature)
                .putString("last_auto_action_state", "PICKUP_REJECT_SENT")
                .putLong("last_auto_action_at", System.currentTimeMillis()).apply()
            }
          } else {
            val target = prefs.getLong("last_offer_suggested_amount", 0L)
            val selected = if (target > 0L) clickClosestSuggestedPrice(root, target, prefs.getLong("last_offer_fare", 0L)) else null
            if (selected != null) {
              prefs.edit().putString("last_auto_action_signature", signature)
                .putString("last_auto_action_state", "COUNTEROFFER_SELECTED")
                .putLong("last_auto_counteroffer_amount", selected)
                .putLong("last_auto_action_at", System.currentTimeMillis()).apply()
              scheduleCounterofferTimeout(signature)
            } else if (performVisibleAction("REJECT", null)) {
              // Si inDrive no expone una contraoferta inequívoca, descartar la oferta
              // solo mediante un control de rechazo único y claramente identificado.
              prefs.edit().putString("last_auto_action_signature", signature)
                .putString("last_auto_action_state", "PICKUP_REJECT_SENT")
                .putLong("last_auto_action_at", System.currentTimeMillis()).apply()
            }
          }
        }
      }
    } finally {
      automationActionRunning = false
    }
  }

  /** Envía la contraoferta seleccionada solo cuando aparece un botón inequívoco de envío. */
  private fun sendSelectedCounteroffer(root: AccessibilityNodeInfo) {
    if (root.packageName?.toString() != "sinet.startup.inDriver" ||
      prefs.getString("last_auto_action_state", "") != "COUNTEROFFER_SELECTED" ||
      !prefs.getBoolean("automatic_execution_enabled", false) ||
      !prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false)) return
    val signature = prefs.getString("last_auto_action_signature", "") ?: return
    if (signature.isBlank()) return
    if (performVisibleAction("MAKE_OFFER", null)) {
      prefs.edit().putString("last_auto_action_state", "COUNTEROFFER_SENT")
        .putLong("last_auto_action_at", System.currentTimeMillis()).apply()
      scheduleCounterofferTimeout(signature)
      sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
    }
  }

  /** Si la plataforma no confirma una aceptación, pausa la automatización para evitar repetirla. */
  private fun scheduleAcceptVerification(signature: String) {
    automationHandler.postDelayed({
      if (!prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false) ||
        !prefs.getBoolean("automatic_execution_enabled", false)) return@postDelayed
      if (prefs.getString("last_auto_action_signature", "") != signature ||
        prefs.getString("last_auto_action_state", "") != "ACCEPT_SENT") return@postDelayed
      prefs.edit().putString("last_auto_action_state", "ACCEPT_UNVERIFIED")
        .putBoolean("copilot_paused", true)
        .putLong("last_auto_unverified_at", System.currentTimeMillis()).apply()
      sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
    }, 15000L)
  }

  /** Si el pasajero no responde, no deja la negociación abierta indefinidamente. */
  private fun scheduleCounterofferTimeout(signature: String) {
    automationHandler.postDelayed({
      if (!prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false) ||
        !prefs.getBoolean("automatic_execution_enabled", false)) return@postDelayed
      if (prefs.getString("last_auto_action_signature", "") != signature ||
        prefs.getString("last_auto_action_state", "") != "COUNTEROFFER_SENT") return@postDelayed
      val age = System.currentTimeMillis() - prefs.getLong("last_auto_action_at", 0L)
      if (age >= 45000L) {
        val currentRoot = rootInActiveWindow ?: return@postDelayed
        if (currentRoot.packageName?.toString() != "sinet.startup.inDriver") return@postDelayed
        val currentText = StringBuilder().also { collectVisibleText(currentRoot, it, 0) }.toString()
        val currentNormalized = clean(currentText)
        if (currentNormalized.contains("oferta aceptada") || currentNormalized.contains("acepto tu oferta") ||
          currentNormalized.contains("viaje aceptado") || currentNormalized.contains("conductor asignado")) {
          prefs.edit().putString("last_auto_action_state", "COUNTEROFFER_ACCEPTED")
            .putLong("last_auto_confirmed_at", System.currentTimeMillis()).apply()
          sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
          return@postDelayed
        }
        prefs.edit().putString("last_auto_action_state", "COUNTEROFFER_TIMEOUT")
          .putLong("last_auto_timeout_at", System.currentTimeMillis()).apply()
        performGlobalAction(GLOBAL_ACTION_BACK)
        sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(packageName))
      }
    }, 45000L)
  }

  /** Exige exactamente tres importes sugeridos distintos y selecciona el más cercano al objetivo. */
  private fun clickClosestSuggestedPrice(
    root: AccessibilityNodeInfo, targetAmount: Long, originalFare: Long
  ): Long? {
    val candidates = mutableMapOf<Long, AccessibilityNodeInfo>()
    collectSuggestedPriceTargets(root, candidates, 0)
    val valid = candidates.filterKeys { it != originalFare && it in 1000L..2000000L }
    if (valid.size != 3) return null
    val ranked = valid.entries.sortedBy { kotlin.math.abs(it.key - targetAmount) }
    if (ranked.size > 1 &&
      kotlin.math.abs(ranked[0].key - targetAmount) == kotlin.math.abs(ranked[1].key - targetAmount)) return null
    val selected = ranked.firstOrNull() ?: return null
    val clicked = try { selected.value.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Exception) { false }
    return if (clicked) selected.key else null
  }

  private fun collectSuggestedPriceTargets(
    node: AccessibilityNodeInfo?, out: MutableMap<Long, AccessibilityNodeInfo>, depth: Int
  ) {
    if (node == null || depth > 20 || out.size > 6 || !node.isVisibleToUser) return
    val ownText = listOf(node.text?.toString().orEmpty(), node.contentDescription?.toString().orEmpty())
      .joinToString(" ").trim()
    val amountMatch = Regex("(?:COL\\s*\\$|COP|\\$)\\s*([0-9][0-9., ]{2,})|([0-9][0-9., ]{3,})\\s*(?:COP|pesos)", RegexOption.IGNORE_CASE)
      .find(ownText)
    if (amountMatch != null) {
      val raw = amountMatch.groups[1]?.value ?: amountMatch.groups[2]?.value.orEmpty()
      val amount = raw.replace(Regex("[^0-9]"), "").toLongOrNull()
      val clickable = findClickableAncestor(node)
      if (amount != null && clickable != null && !out.containsKey(amount)) out[amount] = clickable
    }
    for (i in 0 until node.childCount) {
      if (out.size > 6) break
      try { collectSuggestedPriceTargets(node.getChild(i), out, depth + 1) } catch (_: Exception) { }
    }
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
    automationHandler.removeCallbacksAndMessages(null)
    try { textRecognizer.close() } catch (_: Exception) { }
    if (activeService === this) activeService = null
    super.onDestroy()
  }
}