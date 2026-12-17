package com.rutaclara.android

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.os.Build
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject

class RutaClaraNotificationListener : NotificationListenerService() {
  override fun onNotificationPosted(sbn: StatusBarNotification) {
    val pkg = sbn.packageName ?: return
    val prefs = getSharedPreferences("ruta_clara_notifications", MODE_PRIVATE)
    if (!prefs.getBoolean("copilot_active", false) || prefs.getBoolean("copilot_paused", false)) return
    val supported = listOf("com.ubercab.driver", "com.didiglobal.driver", "sinet.startup.inDriver")
    if (!supported.any { pkg.equals(it, true) || pkg.startsWith(it, true) }) return
    val extras = sbn.notification.extras
    val title = extras.getCharSequence("android.title")?.toString()?.take(180) ?: ""
    val text = (extras.getCharSequence("android.bigText") ?: extras.getCharSequence("android.text"))?.toString()?.take(900) ?: ""
    if (title.isBlank() && text.isBlank()) return
    val prefs = getSharedPreferences("ruta_clara_notifications", MODE_PRIVATE)
    val old = try { JSONArray(prefs.getString("items", "[]") ?: "[]") } catch (_: Exception) { JSONArray() }
    val next = JSONArray()
    next.put(JSONObject().put("packageName", pkg).put("title", title).put("text", text).put("receivedAt", System.currentTimeMillis()))
    for (i in 0 until minOf(old.length(), 19)) next.put(old.getJSONObject(i))
    prefs.edit().putString("items", next.toString()).apply()
    sendBroadcast(Intent("com.rutaclara.android.NEW_NOTICE").setPackage(packageName))
  }
}