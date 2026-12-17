package com.rutaclara.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray

class RutaClaraOverlayService : Service() {
  private var windowManager: WindowManager? = null
  private var panel: LinearLayout? = null
  private var noticeView: TextView? = null
  private var statusView: TextView? = null
  private val channelId = "ruta_clara_overlay"
  private var receiverRegistered = false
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
      .setContentText("La copiloto continúa disponible sobre otras aplicaciones.")
      .setOngoing(true).build())
    if (!prefs.getBoolean("copilot_active", false) || !android.provider.Settings.canDrawOverlays(this)) { stopSelf(); return }
    windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    showPanel()
    val filter = IntentFilter("com.rutaclara.android.NEW_NOTICE").apply {
      addAction("com.rutaclara.android.SCREEN_UPDATED")
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) registerReceiver(noticeReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
    else @Suppress("DEPRECATION") registerReceiver(noticeReceiver, filter)
    receiverRegistered = true
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java)
      manager.createNotificationChannel(NotificationChannel(channelId, "Ventana flotante de RUTA CLARA AI", NotificationManager.IMPORTANCE_LOW))
    }
  }

  private fun isPaused() = prefs.getBoolean("copilot_paused", false)

  private fun latestNoticeText(): String {
    val screen = prefs.getString("lastScreenText", "") ?: ""
    if (screen.isNotBlank()) return "PANTALLA DETECTADA:\\n" + screen.take(700)
    return try {
      val raw = prefs.getString("items", "[]") ?: "[]"
      val arr = JSONArray(raw)
      if (arr.length() > 0) {
        val item = arr.getJSONObject(0)
        (item.optString("title") + "\n" + item.optString("text")).take(260)
      } else "Esperando una oferta compatible…"
    } catch (_: Exception) { "Esperando una oferta compatible…" }
  }

  private fun refreshPanelText() {
    statusView?.text = if (!prefs.getBoolean("copilot_active", false)) "ESTADO: DESACTIVADA" else if (isPaused()) "ESTADO: EN PAUSA" else "ESTADO: LEYENDO OFERTA"
    noticeView?.text = if (isPaused()) "Lectura detenida. El flotante sigue visible." else latestNoticeText()
  }

  private fun makeButton(label: String, action: () -> Unit): TextView = TextView(this).apply {
    text = label
    setTextColor(Color.WHITE)
    textSize = 12f
    gravity = Gravity.CENTER
    setPadding(14, 12, 14, 12)
    setBackgroundColor(Color.rgb(35, 83, 68))
    setOnClickListener { action() }
  }

  private fun showPanel() {
    val root = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(18, 14, 18, 14)
      setBackgroundColor(Color.rgb(16, 45, 39))
    }
    val heading = TextView(this).apply {
      text = "RUTA CLARA AI"
      setTextColor(Color.rgb(120, 230, 170))
      textSize = 16f
      setPadding(0, 0, 0, 8)
    }
    statusView = TextView(this).apply { setTextColor(Color.WHITE); textSize = 11f; setPadding(0, 0, 0, 8) }
    noticeView = TextView(this).apply { setTextColor(Color.WHITE); textSize = 13f; setPadding(0, 4, 0, 10) }
    val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    actions.addView(makeButton("PAUSAR") { prefs.edit().putBoolean("copilot_paused", true).apply(); refreshPanelText() },
      LinearLayout.LayoutParams(0, -2, 1f))
    val resume = makeButton("REANUDAR") { prefs.edit().putBoolean("copilot_paused", false).apply(); refreshPanelText() }
    val resumeParams = LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = 8 }
    actions.addView(resume, resumeParams)
    val close = makeButton("DESACTIVAR") {
      prefs.edit().putBoolean("copilot_active", false).putBoolean("copilot_paused", false)
        .remove("lastScreenText").remove("lastScreenPackage").apply()
      stopSelf()
    }
    root.addView(heading); root.addView(statusView); root.addView(noticeView); root.addView(actions)
    root.addView(close, LinearLayout.LayoutParams(-1, -2).apply { topMargin = 8 })
    panel = root
    refreshPanelText()
    val params = WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = 90 }
    var downX = 0f
    var downY = 0f
    var startX = 0
    var startY = 0
    heading.setOnTouchListener { _, event ->
      when (event.actionMasked) {
        MotionEvent.ACTION_DOWN -> {
          downX = event.rawX
          downY = event.rawY
          startX = params.x
          startY = params.y
          true
        }
        MotionEvent.ACTION_MOVE -> {
          params.x = startX + (event.rawX - downX).toInt()
          params.y = (startY + (event.rawY - downY).toInt()).coerceAtLeast(0)
          try { windowManager?.updateViewLayout(panel, params) } catch (_: Exception) { }
          true
        }
        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> true
        else -> false
      }
    }
    try { windowManager?.addView(panel, params) } catch (_: Exception) { stopSelf() }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (!prefs.getBoolean("copilot_active", false)) {
      stopSelf()
      return START_NOT_STICKY
    }
    when (intent?.action) {
      "com.rutaclara.android.PAUSE" -> prefs.edit().putBoolean("copilot_paused", true).apply()
      "com.rutaclara.android.RESUME" -> prefs.edit().putBoolean("copilot_paused", false).apply()
    }
    refreshPanelText()
    return START_STICKY
  }

  override fun onDestroy() {
    if (receiverRegistered) { try { unregisterReceiver(noticeReceiver) } catch (_: Exception) {}; receiverRegistered = false }
    try { panel?.let { windowManager?.removeView(it) } } catch (_: Exception) {}
    panel = null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
    else @Suppress("DEPRECATION") stopForeground(true)
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null
}