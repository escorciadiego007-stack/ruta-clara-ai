package com.rutaclara.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import org.json.JSONArray

class RutaClaraOverlayService : Service() {
  private var windowManager: WindowManager? = null
  private var panel: TextView? = null
  private val channelId = "ruta_clara_overlay"

  override fun onCreate() {
    super.onCreate()
    createNotificationChannel()
    val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      Notification.Builder(this, channelId)
    } else {
      @Suppress("DEPRECATION")
      Notification.Builder(this)
    }.setSmallIcon(android.R.drawable.ic_dialog_info)
      .setContentTitle("RUTA CLARA AI está activa")
      .setContentText("La ventana flotante está disponible sobre otras aplicaciones.")
      .setOngoing(true)
      .build()
    startForeground(4107, notification)

    if (!android.provider.Settings.canDrawOverlays(this)) { stopSelf(); return }
    windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    showPanel()
  }

  private fun createNotificationChannel() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val manager = getSystemService(NotificationManager::class.java)
      manager.createNotificationChannel(
        NotificationChannel(channelId, "Ventana flotante de RUTA CLARA AI", NotificationManager.IMPORTANCE_LOW)
      )
    }
  }

  private fun showPanel() {
    val latest = try {
      val raw = getSharedPreferences("ruta_clara_notifications", MODE_PRIVATE).getString("items", "[]") ?: "[]"
      val arr = JSONArray(raw)
      if (arr.length() > 0) {
        val item = arr.getJSONObject(0)
        (item.optString("title") + "\n" + item.optString("text")).take(260)
      } else "Esperando una oferta compatible…"
    } catch (_: Exception) { "Esperando una oferta compatible…" }

    panel = TextView(this).apply {
      text = "RUTA CLARA AI\n$latest\nToca para cerrar"
      setTextColor(Color.WHITE)
      textSize = 14f
      setPadding(28, 22, 28, 22)
      setBackgroundColor(Color.rgb(16, 45, 39))
      setOnClickListener { stopSelf() }
    }
    val params = WindowManager.LayoutParams(
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.WRAP_CONTENT,
      WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = 90 }
    try { windowManager?.addView(panel, params) } catch (_: Exception) { stopSelf() }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

  override fun onDestroy() {
    try { panel?.let { windowManager?.removeView(it) } } catch (_: Exception) {}
    panel = null
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
    else @Suppress("DEPRECATION") stopForeground(true)
    super.onDestroy()
  }

  override fun onBind(intent: Intent?): IBinder? = null
}