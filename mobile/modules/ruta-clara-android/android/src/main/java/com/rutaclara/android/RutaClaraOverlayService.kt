package com.rutaclara.android

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import org.json.JSONArray

class RutaClaraOverlayService : Service() {
  private var windowManager: WindowManager? = null
  private var panel: TextView? = null

  override fun onCreate() {
    super.onCreate()
    if (!android.provider.Settings.canDrawOverlays(this)) { stopSelf(); return }
    windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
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

  override fun onDestroy() {
    try { panel?.let { windowManager?.removeView(it) } } catch (_: Exception) {}
    panel = null
    super.onDestroy()
  }
  override fun onBind(intent: Intent?): IBinder? = null
}