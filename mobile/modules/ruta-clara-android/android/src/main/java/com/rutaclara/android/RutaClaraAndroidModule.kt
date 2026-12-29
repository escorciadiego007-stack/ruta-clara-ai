package com.rutaclara.android

import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.net.Uri
import android.location.LocationManager
import android.content.pm.PackageManager
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition
import org.json.JSONArray

class RutaClaraAndroidModule : Module() {
  private fun isServiceEnabled(context: Context, settingName: String, serviceClass: Class<*>): Boolean {
    val enabled = Settings.Secure.getString(context.contentResolver, settingName).orEmpty()
    val expected = ComponentName(context, serviceClass).flattenToString()
    return enabled.split(':').any { it.trim().equals(expected, ignoreCase = true) }
  }

  private fun launchSettings(context: Context, preferred: Intent, fallback: Intent? = null) {
    val target = if (preferred.resolveActivity(context.packageManager) != null) preferred else fallback
    if (target == null || target.resolveActivity(context.packageManager) == null) {
      throw Exception("Android no encontró la pantalla de configuración solicitada. Abre Ajustes del sistema y busca el permiso de RUTA CLARA AI.")
    }
    target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(target)
  }

  override fun definition() = ModuleDefinition {
    Name("RutaClaraAndroid")

    AsyncFunction("getPermissionStatus") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      val listenerEnabled = isServiceEnabled(context, "enabled_notification_listeners", RutaClaraNotificationListener::class.java)
      val overlayEnabled = Settings.canDrawOverlays(context)
      val accessibilityEnabled = isServiceEnabled(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, RutaClaraAccessibilityService::class.java)
      mapOf(
        "notificationListener" to listenerEnabled,
        "overlay" to overlayEnabled,
        "accessibility" to accessibilityEnabled,
        "notifications" to (android.os.Build.VERSION.SDK_INT < 33 || context.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED),
        "location" to (context.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == PackageManager.PERMISSION_GRANTED || context.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == PackageManager.PERMISSION_GRANTED)
      )
    }

    AsyncFunction("openNotificationListenerSettings") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      launchSettings(
        context,
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS),
        Intent(Settings.ACTION_SETTINGS)
      )
    }

    AsyncFunction("openOverlaySettings") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      val packageIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
      val genericIntent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
      launchSettings(context, packageIntent, genericIntent)
    }

    AsyncFunction("openAccessibilitySettings") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      // Android 16 permite abrir directamente los detalles del servicio.
      // En fabricantes/versiones que no implementen esta pantalla, abrir la lista general.
      val component = ComponentName(context, RutaClaraAccessibilityService::class.java)
      val detailIntent = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
        .putExtra(Intent.EXTRA_COMPONENT_NAME, component.flattenToString())
      launchSettings(
        context,
        detailIntent,
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
      )
    }

    AsyncFunction("getCurrentLocation") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      val fine = context.checkSelfPermission("android.permission.ACCESS_FINE_LOCATION") == PackageManager.PERMISSION_GRANTED
      val coarse = context.checkSelfPermission("android.permission.ACCESS_COARSE_LOCATION") == PackageManager.PERMISSION_GRANTED
      if (!fine && !coarse) throw Exception("Autoriza primero el permiso de ubicación")
      val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
      val providers = if (fine) listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER) else listOf(LocationManager.NETWORK_PROVIDER)
      val location = providers.asSequence().mapNotNull { provider -> try { manager.getLastKnownLocation(provider) } catch (_: Exception) { null } }.maxByOrNull { it.time }
        ?: throw Exception("No hay ubicación reciente disponible. Activa el GPS y vuelve a intentarlo.")
      mapOf("latitude" to location.latitude, "longitude" to location.longitude, "accuracy" to location.accuracy.toDouble(), "timestamp" to location.time)
    }

    AsyncFunction("getCapturedNotifications") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      val raw = context.getSharedPreferences("ruta_clara_notifications", Context.MODE_PRIVATE).getString("items", "[]") ?: "[]"
      val array = JSONArray(raw)
      (0 until array.length()).map { i ->
        val item = array.getJSONObject(i)
        mapOf(
          "packageName" to item.optString("packageName"),
          "title" to item.optString("title"),
          "text" to item.optString("text"),
          "receivedAt" to item.optLong("receivedAt")
        )
      }
    }

    AsyncFunction("activateCopilot") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      if (!Settings.canDrawOverlays(context)) throw Exception("Autoriza primero la ventana flotante")
      if (!isServiceEnabled(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, RutaClaraAccessibilityService::class.java)) {
        throw Exception("Activa primero la asistencia de accesibilidad de RUTA CLARA AI en Ajustes de Android")
      }
      context.getSharedPreferences("ruta_clara_notifications", Context.MODE_PRIVATE).edit()
        .putBoolean("copilot_active", true).putBoolean("copilot_paused", false).apply()
      val intent = Intent(context, RutaClaraOverlayService::class.java)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent) else context.startService(intent)
      true
    }

    AsyncFunction("showOverlay") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      if (!Settings.canDrawOverlays(context)) throw Exception("Primero autoriza la ventana flotante en Android")
      val intent = Intent(context, RutaClaraOverlayService::class.java)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
      else context.startService(intent)
      true
    }

    AsyncFunction("pauseCopilot") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      context.getSharedPreferences("ruta_clara_notifications", Context.MODE_PRIVATE).edit().putBoolean("copilot_paused", true).apply()
      context.sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(context.packageName))
      true
    }

    AsyncFunction("resumeCopilot") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      val prefs = context.getSharedPreferences("ruta_clara_notifications", Context.MODE_PRIVATE)
      if (!prefs.getBoolean("copilot_active", false)) throw Exception("Primero activa RUTA CLARA AI")
      prefs.edit().putBoolean("copilot_paused", false).apply()
      context.sendBroadcast(Intent("com.rutaclara.android.SCREEN_UPDATED").setPackage(context.packageName))
      val intent = Intent(context, RutaClaraOverlayService::class.java)
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent) else context.startService(intent)
      true
    }

    AsyncFunction("getCopilotStatus") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      val prefs = context.getSharedPreferences("ruta_clara_notifications", Context.MODE_PRIVATE)
      val accessibilityEnabled = isServiceEnabled(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, RutaClaraAccessibilityService::class.java)
      mapOf(
        "active" to prefs.getBoolean("copilot_active", false),
        "paused" to prefs.getBoolean("copilot_paused", false),
        "overlayPermission" to Settings.canDrawOverlays(context),
        "accessibility" to accessibilityEnabled,
        "lastScreenPackage" to (prefs.getString("lastScreenPackage", "") ?: ""),
        "lastScreenText" to (prefs.getString("lastScreenText", "") ?: "")
      )
    }

    AsyncFunction("getDriverName") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      context.getSharedPreferences("ruta_clara_notifications", Context.MODE_PRIVATE).getString("driver_name", "") ?: ""
    }

    AsyncFunction("setDriverName") { name: String ->
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      context.getSharedPreferences("ruta_clara_notifications", Context.MODE_PRIVATE).edit()
        .putString("driver_name", name.trim().take(40)).apply()
      true
    }

    AsyncFunction("setAutomationConfig") { config: Map<String, Any> ->
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      val editor = context.getSharedPreferences("ruta_clara_notifications", Context.MODE_PRIVATE).edit()
      editor.putBoolean("automatic_execution_enabled", config["enabled"] as? Boolean ?: false)
      val pricePerKm = (config["pricePerKm"] as? Number)?.toFloat()
        ?: (config["minimumPerKm"] as? Number)?.toFloat() ?: 2500f
      val minimumFare = (config["minimumFare"] as? Number)?.toFloat() ?: 4000f
      editor.putFloat("auto_price_per_km", pricePerKm)
      editor.putFloat("auto_minimum_fare", minimumFare)
      editor.putFloat("auto_minimum_per_km", pricePerKm)
      // No borrar costos ya configurados cuando una pantalla antigua no envía esos campos.
      (config["fuelPrice"] as? Number)?.toFloat()?.let { editor.putFloat("auto_fuel_price", it) }
      (config["kmPerLiter"] as? Number)?.toFloat()?.let { editor.putFloat("auto_km_per_liter", it) }
      (config["maintenancePerKm"] as? Number)?.toFloat()?.let { editor.putFloat("auto_maintenance_per_km", it) }
      (config["otherCostsPerKm"] as? Number)?.toFloat()?.let { editor.putFloat("auto_other_costs_per_km", it) }
      editor.putFloat("auto_target_per_hour", (config["targetNetPerHour"] as? Number)?.toFloat() ?: 18000f)
      editor.putFloat("auto_max_pickup_distance_km", (config["maxPickupDistanceKm"] as? Number)?.toFloat() ?: 50f)
      editor.apply()
      true
    }

    // Lectura de retorno para comprobar que Android conserva exactamente
    // los criterios que la pantalla de Ajustes acaba de enviar.
    AsyncFunction("getAutomationConfig") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      val prefs = context.getSharedPreferences("ruta_clara_notifications", Context.MODE_PRIVATE)
      mapOf(
        "enabled" to prefs.getBoolean("automatic_execution_enabled", false),
        "pricePerKm" to prefs.getFloat("auto_price_per_km", 2500f).toDouble(),
        "minimumFare" to prefs.getFloat("auto_minimum_fare", 4000f).toDouble(),
        "targetNetPerHour" to prefs.getFloat("auto_target_per_hour", 18000f).toDouble(),
        "maxPickupDistanceKm" to prefs.getFloat("auto_max_pickup_distance_km", 50f).toDouble(),
        "fuelPrice" to prefs.getFloat("auto_fuel_price", 0f).toDouble(),
        "kmPerLiter" to prefs.getFloat("auto_km_per_liter", 0f).toDouble(),
        "maintenancePerKm" to prefs.getFloat("auto_maintenance_per_km", 0f).toDouble(),
        "otherCostsPerKm" to prefs.getFloat("auto_other_costs_per_km", 0f).toDouble()
      )
    }

    AsyncFunction("executeOfferAction") { action: String, value: String? ->
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      val prefs = context.getSharedPreferences("ruta_clara_notifications", Context.MODE_PRIVATE)
      if (!prefs.getBoolean("copilot_active", false)) throw Exception("Primero activa RUTA CLARA AI")
      if (prefs.getBoolean("copilot_paused", false)) throw Exception("El robot está en pausa")
      val allowed = setOf("ACCEPT", "REJECT", "MAKE_OFFER", "SET_OFFER_AMOUNT", "SET_AND_MAKE_OFFER", "OPEN_CUSTOM_OFFER")
      if (action !in allowed) throw Exception("Acción no reconocida")
      val completed = RutaClaraAccessibilityService.executeVisibleAction(action, value)
      if (!completed) throw Exception("No se ejecutó la acción: no hay un único control visible y reconocido en la aplicación de conducción activa.")
      true
    }

    AsyncFunction("deactivateCopilot") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      context.getSharedPreferences("ruta_clara_notifications", Context.MODE_PRIVATE).edit()
        .putBoolean("copilot_active", false)
        .putBoolean("copilot_paused", false)
        .remove("lastScreenText")
        .remove("lastScreenPackage")
        .apply()
      context.stopService(Intent(context, RutaClaraOverlayService::class.java))
      true
    }

    AsyncFunction("hideOverlay") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      context.stopService(Intent(context, RutaClaraOverlayService::class.java))
      true
    }

    AsyncFunction("clearCapturedNotifications") {
      val context = appContext.reactContext ?: throw Exception("Contexto Android no disponible")
      context.getSharedPreferences("ruta_clara_notifications", Context.MODE_PRIVATE).edit().putString("items", "[]").apply()
      true
    }
  }
}