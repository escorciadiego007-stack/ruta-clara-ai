package com.rutaclara.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.speech.tts.TextToSpeech
import java.util.Locale

class RutaClaraOverlayService : Service() {
  private var windowManager: WindowManager? = null
  private var root: FrameLayout? = null
  private var panel: LinearLayout? = null
  private var orb: TextView? = null
  private var statusView: TextView? = null
  private var recommendationView: TextView? = null
  private var detailView: TextView? = null
  private var textToSpeech: TextToSpeech? = null
  private var speechReady = false
  private val channelId = "ruta_clara_overlay"
  private var receiverRegistered = false
  private var expanded = false
  private val prefs by lazy { getSharedPreferences("ruta_clara_notifications", MODE_PRIVATE) }
  private val noticeReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) { refreshPanelText() }
  }

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()
    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, channelId) else {
      @Suppress("DEPRECATION") Notification.Builder(this)
    }
    startForeground(4107, builder.setSmallIcon(android.R.drawable.ic_dialog_info)
      .setContentTitle("RUTA CLARA AI está activa")
      .setContentText("Tu asistente está disponible sobre las aplicaciones de conducción.")
      .setOngoing(true).build())
    if (!prefs.getBoolean("copilot_active", false) || !android.provider.Settings.canDrawOverlays(this)) { stopSelf(); return }
    windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    textToSpeech = TextToSpeech(this) { status ->
      speechReady = status == TextToSpeech.SUCCESS
      if (speechReady) {
        textToSpeech?.language = Locale("es", "CO")
        val name = prefs.getString("driver_name", "")?.trim().orEmpty()
        speak(if (name.isBlank()) "Hola, conductor. ¿Cómo vas? Soy RUTA CLARA AI. Estoy listo para analizar tus carreras." else "Hola, $name. ¿Cómo vas? Soy RUTA CLARA AI. Estoy listo para analizar tus carreras.")
        refreshPanelText()
      }
    }
    showAssistant()
    val filter = IntentFilter("com.rutaclara.android.NEW_NOTICE").apply { addAction("com.rutaclara.android.SCREEN_UPDATED") }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) registerReceiver(noticeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
    else @Suppress("DEPRECATION") registerReceiver(noticeReceiver, filter)
    receiverRegistered = true
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(channelId, "Asistente flotante de RUTA CLARA AI", NotificationManager.IMPORTANCE_LOW)
      )
    }
  }

  private fun background(color: Int, radius: Float, stroke: Int = Color.TRANSPARENT): GradientDrawable =
    GradientDrawable().apply {
      setColor(color)
      cornerRadius = radius
      if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
    }

  private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

  private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
    this.text = text
    textSize = size
    setTextColor(color)
    if (bold) typeface = Typeface.DEFAULT_BOLD
    setPadding(dp(2), dp(4), dp(2), dp(4))
  }

  private fun button(text: String, action: () -> Unit, color: Int = Color.rgb(28, 91, 70)): TextView =
    TextView(this).apply {
      this.text = text
      textSize = 11f
      typeface = Typeface.DEFAULT_BOLD
      setTextColor(Color.WHITE)
      gravity = Gravity.CENTER
      setPadding(dp(10), dp(11), dp(10), dp(11))
      background = background(color, dp(14).toFloat())
      setOnClickListener { action() }
    }

  private fun showAssistant() {
    val container = FrameLayout(this)
    val card = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(15), dp(13), dp(15), dp(13))
      background = background(Color.rgb(12, 29, 39), dp(22).toFloat(), Color.rgb(51, 210, 164))
      visibility = View.GONE
    }
    val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    titleRow.addView(label("✦  RUTA CLARA AI", 15f, Color.rgb(102, 239, 190), true),
      LinearLayout.LayoutParams(0, -2, 1f))
    titleRow.addView(button("×", { togglePanel(false) }, Color.rgb(45, 65, 75)),
      LinearLayout.LayoutParams(dp(38), dp(36)))
    statusView = label("●  ASISTENTE ACTIVADO", 10f, Color.rgb(102, 239, 190), true)
    recommendationView = label("Estoy leyendo la oferta…", 15f, Color.WHITE, true)
    detailView = label("Cuando detecte pago, distancia y tiempo, te explicaré si conviene.", 12f, Color.rgb(193, 211, 220))
    val decisionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    decisionRow.addView(button("ACEPTAR", { executeDecision("ACCEPT") }, Color.rgb(18, 130, 86)),
      LinearLayout.LayoutParams(0, -2, 1f))
    decisionRow.addView(button("RECHAZAR", { executeDecision("REJECT") }, Color.rgb(151, 57, 67)),
      LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(8) })
    val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    controls.addView(button("PAUSAR", { pause() }, Color.rgb(65, 78, 91)), LinearLayout.LayoutParams(0, -2, 1f))
    controls.addView(button("REANUDAR", { resume() }, Color.rgb(35, 100, 100)), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(7) })
    card.addView(titleRow)
    card.addView(statusView)
    card.addView(recommendationView)
    card.addView(detailView)
    card.addView(decisionRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
    card.addView(controls, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    card.addView(button("DESACTIVAR ASISTENTE", { deactivate() }, Color.rgb(82, 48, 60)),
      LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })

    val assistantOrb = TextView(this).apply {
      text = "🤖"
      textSize = 30f
      typeface = Typeface.DEFAULT_BOLD
      gravity = Gravity.CENTER
      setTextColor(Color.WHITE)
      background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.rgb(25, 224, 176), Color.rgb(35, 100, 220))).apply {
        shape = GradientDrawable.OVAL
        setStroke(dp(2), Color.WHITE)
      }
      elevation = dp(12).toFloat()
      setOnClickListener { togglePanel(!expanded) }
      contentDescription = "Abrir asistente robot RUTA CLARA AI. Está observando ofertas."
    }
    orb = assistantOrb
    container.addView(card, FrameLayout.LayoutParams(dp(300), -2, Gravity.END or Gravity.TOP).apply {
      rightMargin = dp(4); topMargin = dp(68)
    })
    val orbWithLens = FrameLayout(this)
    orbWithLens.addView(assistantOrb, FrameLayout.LayoutParams(dp(64), dp(64), Gravity.CENTER))
    val lensBadge = TextView(this).apply {
      text = "🔎"
      textSize = 15f
      gravity = Gravity.CENTER
      background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.rgb(13, 31, 47))
        setStroke(dp(1), Color.WHITE)
      }
      elevation = dp(14).toFloat()
      contentDescription = "Vigilando ofertas"
    }
    orbWithLens.addView(lensBadge, FrameLayout.LayoutParams(dp(27), dp(27), Gravity.END or Gravity.BOTTOM))
    container.addView(orbWithLens, FrameLayout.LayoutParams(dp(70), dp(70), Gravity.END or Gravity.TOP))
    panel = card
    root = container
    refreshPanelText()
    val params = WindowManager.LayoutParams(
      dp(310), -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.END; x = dp(10); y = dp(90) }
    try { windowManager?.addView(container, params) } catch (_: Exception) { stopSelf() }
  }

  private fun togglePanel(show: Boolean) {
    expanded = show
    panel?.visibility = if (show) View.VISIBLE else View.GONE
    orb?.text = if (show) "×" else "🤖"
  }

  private fun refreshPanelText() {
    val active = prefs.getBoolean("copilot_active", false)
    val paused = prefs.getBoolean("copilot_paused", false)
    statusView?.text = when {
      !active -> "●  ASISTENTE DESACTIVADO"
      paused -> "●  EN PAUSA"
      else -> "●  ANALIZANDO OFERTAS"
    }
    statusView?.setTextColor(if (paused) Color.rgb(255, 194, 76) else Color.rgb(102, 239, 190))
    val decision = prefs.getString("last_offer_recommendation", "") ?: ""
    recommendationView?.text = when {
      paused -> "Estoy en pausa"
      decision == "ACEPTAR" -> "✓  ESTA CARRERA CONVIENE"
      decision == "RECHAZAR" -> "⚠  ESTA CARRERA NO CONVIENE"
      decision == "REVISAR" -> "◇  REVISAR ESTA CARRERA"
      else -> "Estoy leyendo la oferta…"
    }
    val fare = prefs.getLong("last_offer_fare", 0L)
    val km = prefs.getFloat("last_offer_km", 0f).toDouble()
    val minutes = prefs.getInt("last_offer_minutes", 0)
    val perKm = prefs.getLong("last_offer_per_km", 0L)
    val net = prefs.getLong("last_offer_net", 0L)
    val reason = prefs.getString("last_offer_reason", "") ?: ""
    detailView?.text = if (fare > 0 && km > 0) {
      "Pago: COP ${fare}  •  ${String.format(java.util.Locale("es", "CO"), "%.1f", km)} km" +
        (if (minutes > 0) "  •  $minutes min" else "") +
        "\nPago por km: COP ${perKm}\nNeto estimado: COP ${net}\n$reason"
    } else if (paused) "Lectura detenida. Toca REANUDAR cuando quieras continuar."
    else "Todavía no tengo una oferta completa. Mantén visible la pantalla de inDrive."
    announceOfferIfNeeded(decision, fare, km, perKm)
  }

  private fun announceOfferIfNeeded(decision: String, fare: Long, km: Double, perKm: Long) {
    if (!speechReady || fare <= 0L || km <= 0.0) return
    val signature = prefs.getString("last_offer_signature", "") ?: return
    if (signature.isBlank() || prefs.getString("last_spoken_offer_signature", "") == signature) return
    val automaticDecision = if (prefs.getString("last_auto_offer_signature", "") == signature)
      prefs.getString("last_auto_decision", "") ?: "" else ""
    val rate = String.format(Locale("es", "CO"), "%.0f", perKm.toDouble())
    val distance = String.format(Locale("es", "CO"), "%.1f", km)
    val message = when {
      automaticDecision == "ACCEPT" -> "¡Buena carrera! Pagan $fare pesos por $distance kilómetros, unos $rate pesos por kilómetro. Ya la acepté."
      automaticDecision == "REJECT" -> "Esta carrera no cumple tus límites de ganancia. Ya la rechacé según tu configuración automática."
      decision == "ACEPTAR" -> "¡Buena carrera! Pagan $fare pesos por $distance kilómetros, unos $rate pesos por kilómetro. Te recomiendo aceptarla."
      decision == "RECHAZAR" -> "Esta carrera no conviene. Pagan $rate pesos por kilómetro y no alcanza tus límites de rentabilidad. Te recomiendo rechazarla."
      else -> "Detecté una carrera de $fare pesos y $distance kilómetros. Necesito revisar más datos antes de recomendarte."
    }
    speak(message)
    prefs.edit().putString("last_spoken_offer_signature", signature).apply()
  }

  private fun speak(message: String) {
    if (speechReady) textToSpeech?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "ruta_clara_voice")
  }\n\n  private fun executeDecision(action: String) {
    if (prefs.getBoolean("copilot_paused", false)) {
      Toast.makeText(this, "Primero reanuda RUTA CLARA AI", Toast.LENGTH_SHORT).show()
      return
    }
    val signature = prefs.getString("last_offer_signature", "") ?: ""
    if (signature.isBlank()) {
      Toast.makeText(this, "Todavía no he identificado una oferta para decidir", Toast.LENGTH_LONG).show()
      return
    }
    val completed = RutaClaraAccessibilityService.executeVisibleAction(action, null)
    Toast.makeText(this,
      if (completed) "Acción enviada a la aplicación de viajes" else "No encontré un único botón compatible en la pantalla. No hice clic.",
      Toast.LENGTH_LONG).show()
  }

  private fun pause() {
    prefs.edit().putBoolean("copilot_paused", true).apply()
    refreshPanelText()
  }

  private fun resume() {
    if (!prefs.getBoolean("copilot_active", false)) {
      Toast.makeText(this, "Primero activa el asistente desde RUTA CLARA AI", Toast.LENGTH_SHORT).show()
      return
    }
    prefs.edit().putBoolean("copilot_paused", false).apply()
    refreshPanelText()
  }

  private fun deactivate() {
    prefs.edit().putBoolean("copilot_active", false).putBoolean("copilot_paused", false)
      .remove("lastScreenText").remove("lastScreenPackage").apply()
    stopSelf()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (!prefs.getBoolean("copilot_active", false)) {
      stopSelf()
      return START_NOT_STICKY
    }
    when (intent?.action) {
      "com.rutaclara.android.PAUSE" -> pause()
      "com.rutaclara.android.RESUME" -> resume()
    }
    refreshPanelText()
    return START_STICKY
  }

  override fun onDestroy() {
    if (receiverRegistered) { try { unregisterReceiver(noticeReceiver) } catch (_: Exception) {}; receiverRegistered = false }
    try { root?.let { windowManager?.removeView(it) } } catch (_: Exception) {}
    root = null
    panel = null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
    else @Suppress("DEPRECATION") stopForeground(true)
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null
}