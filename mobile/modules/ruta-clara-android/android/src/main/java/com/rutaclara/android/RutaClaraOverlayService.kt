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
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import org.json.JSONArray
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import android.speech.tts.TextToSpeech
import java.util.Locale
import kotlin.math.abs

/** Control flotante compacto: analiza en segundo plano sin mostrar transcripciones de pantalla. */
class RutaClaraOverlayService : Service() {
  private var windowManager: WindowManager? = null
  private var root: FrameLayout? = null
  private var panel: LinearLayout? = null
  private var orb: View? = null
  private var statusView: TextView? = null
  private var recommendationView: TextView? = null
  private var detailView: TextView? = null
  private var textToSpeech: TextToSpeech? = null
  private var speechReady = false
  private var receiverRegistered = false
  private var expanded = false
  private var overlayParams: WindowManager.LayoutParams? = null
  private var downX = 0f
  private var downY = 0f
  private var startX = 0
  private var startY = 0
  private var moved = false
  private val channelId = "ruta_clara_overlay"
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
      .setContentTitle("RUTA CLARA AI está activa").setContentText("Asistente inteligente disponible.")
      .setOngoing(true).build())
    if (!prefs.getBoolean("copilot_active", false) || !android.provider.Settings.canDrawOverlays(this)) { stopSelf(); return }
    windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    textToSpeech = TextToSpeech(this) { status ->
      speechReady = status == TextToSpeech.SUCCESS
      if (speechReady) {
        val engine = textToSpeech
        var language = engine?.setLanguage(Locale("es", "CO")) ?: TextToSpeech.LANG_NOT_SUPPORTED
        if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
          language = engine?.setLanguage(Locale("es", "ES")) ?: TextToSpeech.LANG_NOT_SUPPORTED
        }
        if (language == TextToSpeech.LANG_MISSING_DATA || language == TextToSpeech.LANG_NOT_SUPPORTED) {
          language = engine?.setLanguage(Locale.getDefault()) ?: TextToSpeech.LANG_NOT_SUPPORTED
        }
        speechReady = language != TextToSpeech.LANG_MISSING_DATA && language != TextToSpeech.LANG_NOT_SUPPORTED
        if (speechReady) engine?.setSpeechRate(1.0f)
        val name = prefs.getString("driver_name", "")?.trim().orEmpty()
        if (speechReady) {
          speak(if (name.isBlank()) "RUTA CLARA AI activado. Estoy listo para analizar tus viajes."
            else "Hola, " + name + ". RUTA CLARA AI activado. Estoy listo para analizar tus viajes.")
          refreshPanelText()
        }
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
        NotificationChannel(channelId, "Asistente flotante de RUTA CLARA AI", NotificationManager.IMPORTANCE_LOW))
    }
  }

  private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

  private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
    this.text = text; textSize = size; setTextColor(color)
    if (bold) typeface = Typeface.DEFAULT_BOLD
    setPadding(dp(2), dp(4), dp(2), dp(4))
  }

  private fun button(text: String, action: () -> Unit, color: Int): TextView =
    TextView(this).apply {
      this.text = text; textSize = 11f; typeface = Typeface.DEFAULT_BOLD
      setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(dp(10), dp(11), dp(10), dp(11))
      background = GradientDrawable().apply { setColor(color); cornerRadius = dp(14).toFloat() }
      setOnClickListener { action() }
    }

  private fun showAssistant() {
    val container = FrameLayout(this)
    val card = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL; setPadding(dp(15), dp(13), dp(15), dp(13))
      background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
        intArrayOf(Color.rgb(13,25,48), Color.rgb(10,45,61))).apply {
        cornerRadius = dp(22).toFloat(); setStroke(dp(2), Color.rgb(0,210,255))
      }
      visibility = View.GONE
    }
    val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    titleRow.addView(label("RUTA CLARA AI", 15f, Color.rgb(93,224,255), true), LinearLayout.LayoutParams(0,-2,1f))
    titleRow.addView(button("×", { togglePanel(false) }, Color.rgb(45,65,85)), LinearLayout.LayoutParams(dp(38),dp(36)))
    statusView = label("●  ANALIZANDO", 10f, Color.rgb(102,239,190), true)
    recommendationView = label("Estoy evaluando la carrera…", 15f, Color.WHITE, true)
    detailView = label("El análisis se mantiene oculto mientras trabajo.", 12f, Color.rgb(193,211,220))
    val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    controls.addView(button("PAUSAR", { pause() }, Color.rgb(65,78,91)), LinearLayout.LayoutParams(0,-2,1f))
    controls.addView(button("REANUDAR", { resume() }, Color.rgb(35,100,100)), LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin = dp(7) })
    card.addView(titleRow); card.addView(statusView); card.addView(recommendationView); card.addView(detailView)
    card.addView(controls, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(8) })
    card.addView(button("DESACTIVAR ASISTENTE", { deactivate() }, Color.rgb(82,48,60)),
      LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(8) })

    val assistantOrb = TextView(this).apply {
      text = "DE"
      textSize = 20f
      typeface = Typeface.DEFAULT_BOLD
      gravity = Gravity.CENTER
      setTextColor(Color.WHITE)
      background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.rgb(10, 24, 55))
        setStroke(dp(3), Color.rgb(92, 235, 255))
      }
      clipToOutline = true
      elevation = dp(18).toFloat()
      contentDescription = "Asistente flotante DE. Toca para abrir."
      setOnTouchListener { _, event ->
        val params = overlayParams ?: return@setOnTouchListener false
        when (event.action) {
          MotionEvent.ACTION_DOWN -> { downX=event.rawX; downY=event.rawY; startX=params.x; startY=params.y; moved=false; true }
          MotionEvent.ACTION_MOVE -> {
            val dx=(event.rawX-downX).toInt(); val dy=(event.rawY-downY).toInt()
            if (abs(dx)>dp(5)||abs(dy)>dp(5)) moved=true
            if (moved) { params.x=(startX-dx).coerceAtLeast(0); params.y=(startY+dy).coerceAtLeast(dp(20)); try { windowManager?.updateViewLayout(root,params) } catch (_:Exception) {} }
            true
          }
          MotionEvent.ACTION_UP -> { if (!moved) togglePanel(!expanded); true }
          else -> false
        }
      }
    }
    orb = assistantOrb
    val orbFrame = FrameLayout(this)
    orbFrame.addView(assistantOrb, FrameLayout.LayoutParams(dp(64),dp(64),Gravity.CENTER))
    container.addView(card,FrameLayout.LayoutParams(dp(300),-2,Gravity.END or Gravity.TOP).apply { rightMargin=dp(4); topMargin=dp(72) })
    container.addView(orbFrame,FrameLayout.LayoutParams(dp(70),dp(70),Gravity.END or Gravity.TOP))
    panel=card; root=container; refreshPanelText()
    val params=WindowManager.LayoutParams(dp(78),-2,WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
      WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
      PixelFormat.TRANSLUCENT).apply { gravity=Gravity.TOP or Gravity.END; x=dp(10); y=dp(90) }
    overlayParams=params
    try { windowManager?.addView(container,params) } catch (_:Exception) { stopSelf() }
  }

  private fun togglePanel(show: Boolean) {
    expanded=show; panel?.visibility=if(show) View.VISIBLE else View.GONE
    overlayParams?.width=if(show) dp(318) else dp(78)
    try { root?.let { windowManager?.updateViewLayout(it,overlayParams) } } catch (_:Exception) {}
  }

  private fun refreshPanelText() {
    val active=prefs.getBoolean("copilot_active",false); val paused=prefs.getBoolean("copilot_paused",false)
    val analyzedAt=prefs.getLong("last_offer_analyzed_at",0L)
    val offerIsFresh=analyzedAt>0L && System.currentTimeMillis()-analyzedAt<=30000L
    val queueCount = prefs.getInt("last_offer_queue_count", 0)
    val autoState = prefs.getString("last_auto_action_state", "") ?: ""
    statusView?.text=when {
      !active -> "●  DESACTIVADO"
      autoState == "ACCEPT_UNVERIFIED" -> "●  CONFIRMA LA ACEPTACIÓN"
      paused -> "●  EN PAUSA"
      autoState == "COUNTEROFFER_SELECTED" -> "●  PRECIO SUGERIDO SELECCIONADO"
      autoState == "COUNTEROFFER_SENT" -> "●  CONTRAOFERTA ENVIADA"
      autoState == "COUNTEROFFER_ACCEPTED" -> "●  CONTRAOFERTA ACEPTADA"
      autoState == "ACCEPT_SENT" -> "●  VERIFICANDO ACEPTACIÓN"
      autoState == "ACCEPT_CONFIRMED" -> "●  CARRERA ACEPTADA"
      autoState == "ACCEPT_UNVERIFIED" -> "●  CONFIRMA LA ACEPTACIÓN"
      autoState == "COUNTEROFFER_DECLINED" || autoState == "COUNTEROFFER_TIMEOUT" ||
        autoState == "PICKUP_REJECT_SENT" -> "●  BUSCANDO SIGUIENTE OFERTA"
      offerIsFresh && queueCount > 1 -> "●  CARRERA 1 SELECCIONADA · " + (queueCount - 1) + " EN COLA"
      offerIsFresh && queueCount == 1 -> "●  1 CARRERA SELECCIONADA"
      offerIsFresh -> "●  OFERTA DETECTADA"
      else -> "●  ESPERANDO OFERTA"
    }
    statusView?.setTextColor(if(paused || !offerIsFresh) Color.rgb(255,194,76) else Color.rgb(102,239,190))
    val decision=if(offerIsFresh) prefs.getString("last_offer_recommendation","") ?: "" else ""
    recommendationView?.text=when {
      paused -> "Estoy en pausa"
      autoState == "ACCEPT_UNVERIFIED" -> "No pude verificar la aceptación. El copiloto quedó en pausa para evitar repetir la acción. Revisa la aplicación y pulsa REANUDAR cuando confirmes el estado."
      autoState == "COUNTEROFFER_SELECTED" -> "Precio sugerido seleccionado. Preparando el envío de la contraoferta."
      autoState == "COUNTEROFFER_SENT" -> "Contraoferta enviada. Esperando la respuesta del pasajero."
      autoState == "COUNTEROFFER_ACCEPTED" -> "El pasajero aceptó la contraoferta."
      autoState == "ACCEPT_SENT" -> "Verificando que inDrive confirmó la aceptación."
      autoState == "ACCEPT_CONFIRMED" -> "Carrera aceptada y confirmada."
      autoState == "ACCEPT_UNVERIFIED" -> "No pude verificar la aceptación. El copiloto quedó en pausa para evitar repetir la acción. Revisa la aplicación y pulsa REANUDAR cuando confirmes el estado."
      autoState == "COUNTEROFFER_DECLINED" || autoState == "COUNTEROFFER_TIMEOUT" -> "La oferta no se concretó. Revisando la siguiente."
      decision=="ACEPTAR" -> "✓  CARRERA RENTABLE"
      decision=="RECHAZAR" -> "⚠  NO ES RENTABLE"; decision=="REVISAR" -> "◇  ESPERAR / CONFIRMAR"
      else -> "ESPERANDO UNA OFERTA"
    }
    val fare=if(offerIsFresh) prefs.getLong("last_offer_fare",0L) else 0L
    val totalKm=if(offerIsFresh) prefs.getFloat("last_offer_km",0f).toDouble() else 0.0
    val tripKm=if(offerIsFresh) prefs.getFloat("last_offer_trip_km",0f).toDouble() else 0.0
    val pickupKm=if(offerIsFresh) prefs.getFloat("last_offer_pickup_km",-1f).toDouble() else -1.0
    val minutes=prefs.getInt("last_offer_minutes",0); val perKm=prefs.getLong("last_offer_per_km",0L)
    val net=prefs.getLong("last_offer_net",0L)
    val reason=if(offerIsFresh) prefs.getString("last_offer_reason","") ?: "" else ""
    detailView?.text=when {
      autoState == "ACCEPT_UNVERIFIED" -> "No se confirmó la aceptación. Verifica el viaje en la app antes de reanudar."
      paused -> "Lectura detenida. Toca REANUDAR cuando quieras continuar."
      !offerIsFresh -> "Esperando una oferta visible en Uber Driver, DiDi o inDrive. Revisa que el permiso de accesibilidad esté activo."
      fare>0L && totalKm<=0.0 -> "Precio detectado: COP "+fare+
        (if(pickupKm>=0) "\nRecogida: "+String.format(Locale("es","CO"),"%.2f",pickupKm)+" km" else "")+
        "\n"+reason
      fare>0L && totalKm>0.0 -> "Pago: COP "+fare+
        (if(pickupKm>=0) "\nRecogida: "+String.format(Locale("es","CO"),"%.2f",pickupKm)+" km" else "")+
        (if(tripKm>0) "\nRecorrido: "+String.format(Locale("es","CO"),"%.1f",tripKm)+" km" else "")+
        "\nDistancia total: "+String.format(Locale("es","CO"),"%.2f",totalKm)+" km"+
        (if(minutes>0) "  •  "+minutes+" min" else "")+
        "\nPago por km total: COP "+perKm+"\nNeto estimado: COP "+net+
        (if(reason.isNotBlank()) "\n"+reason else "")
      else -> "No pude separar con seguridad una oferta. ESPERAR / CONFIRMAR."
    }
    if (offerIsFresh && queueCount > 1) {
      detailView?.text = (detailView?.text?.toString() ?: "") +
        "\n\nLas otras " + (queueCount - 1) + " carreras están separadas en la cola. " +
        "Estoy mostrando únicamente el análisis de la primera carrera."
    }
    announceOfferIfNeeded(decision,fare,totalKm,perKm)
  }

  private fun announceOfferIfNeeded(decision:String,fare:Long,km:Double,perKm:Long) {
    if(!speechReady || System.currentTimeMillis()-prefs.getLong("last_offer_analyzed_at",0L)>30000L) return
    if(fare<=0L && decision!="REVISAR") return
    if(fare>0L && km<=0.0 && decision!="REVISAR") return
    val signature=prefs.getString("last_offer_signature","") ?: return
    if(signature.isBlank() || prefs.getString("last_spoken_offer_signature","")==signature) return
    val autoSignature=prefs.getString("last_auto_offer_signature","")
    val automaticDecision=if(autoSignature==signature) prefs.getString("last_auto_decision","") ?: "" else ""
    val rate=String.format(Locale("es","CO"),"%.0f",perKm.toDouble())
    val distance=String.format(Locale("es","CO"),"%.1f",km)
    val pickup=prefs.getFloat("last_offer_pickup_km",-1f).toDouble()
    val trip=prefs.getFloat("last_offer_trip_km",0f).toDouble()
    val pickupText=if(pickup>=0) String.format(Locale("es","CO"),"recogida %.1f kilómetros",pickup) else "recogida sin confirmar"
    val tripText=if(trip>0) String.format(Locale("es","CO"),"recorrido %.1f kilómetros",trip) else "recorrido sin confirmar"
    val routeSummary=pickupText+", "+tripText+", distancia total "+distance+" kilómetros"
    val message=when {
      automaticDecision=="ACCEPT" -> "La oferta cumple tus criterios. La acción automática está desactivada en el modo asistido."
      automaticDecision=="REJECT" -> "La oferta no cumple tus criterios. La acción automática está desactivada en el modo asistido."
      decision=="ACEPTAR" -> "Detecté una carrera de "+fare+" pesos: "+routeSummary+", unos "+rate+" pesos por kilómetro. Te recomiendo aceptarla."
      decision=="RECHAZAR" -> "Esta oferta no cumple tus límites: "+routeSummary+". Te recomiendo rechazarla."
      decision=="REVISAR" && km<=0.0 -> "Todavía no puedo calcular esta oferta con seguridad. "+(prefs.getString("last_offer_reason","") ?: "Necesito confirmar los datos.")+" No la aceptes hasta completar la revisión."
      else -> "Detecté una oferta de "+fare+" pesos: "+routeSummary+". Necesito confirmar los datos antes de recomendar aceptar o rechazar."
    }
    speak(message); prefs.edit().putString("last_spoken_offer_signature",signature).apply()
  }

  private fun speak(message:String) { if(speechReady) textToSpeech?.speak(message,TextToSpeech.QUEUE_FLUSH,null,"ruta_clara_voice") }

  private fun proposePrice() {
    if(prefs.getString("last_offer_package","")!="sinet.startup.inDriver") {
      Toast.makeText(this,"La propuesta de precio está disponible para inDrive.",Toast.LENGTH_LONG).show(); return
    }
    val amount=prefs.getLong("last_offer_suggested_amount",0L)
    if(amount<1000L) { Toast.makeText(this,"Todavía no tengo un precio recomendado.",Toast.LENGTH_LONG).show(); return }
    val sent=RutaClaraAccessibilityService.executeVisibleAction("SET_AND_MAKE_OFFER",amount.toString())
    Toast.makeText(this,if(sent) "Propuesta de COP $amount enviada. Comprueba la respuesta de inDrive."
      else "No encontré un campo de precio y un botón de oferta únicos. No envié nada.",Toast.LENGTH_LONG).show()
  }

  private fun executeDecision(action:String) {
    if(prefs.getBoolean("copilot_paused",false)) { Toast.makeText(this,"Primero reanuda RUTA CLARA AI",Toast.LENGTH_SHORT).show(); return }
    val signature=prefs.getString("last_offer_signature","") ?: ""
    if(signature.isBlank()) { Toast.makeText(this,"Todavía no he identificado una oferta para decidir",Toast.LENGTH_LONG).show(); return }
    val completed=RutaClaraAccessibilityService.executeVisibleAction(action,null)
    Toast.makeText(this,if(completed) "Acción enviada. Comprueba la confirmación de la plataforma."
      else "No encontré un único botón compatible. No hice clic.",Toast.LENGTH_LONG).show()
  }

  private fun pause() { prefs.edit().putBoolean("copilot_paused",true).apply(); refreshPanelText() }
  private fun resume() {
    if(!prefs.getBoolean("copilot_active",false)) { Toast.makeText(this,"Primero activa el asistente desde RUTA CLARA AI",Toast.LENGTH_SHORT).show(); return }
    prefs.edit().putBoolean("copilot_paused",false).apply(); refreshPanelText()
  }
  private fun deactivate() {
    prefs.edit().putBoolean("copilot_active",false).putBoolean("copilot_paused",false)
      .remove("lastScreenText").remove("lastScreenPackage")
      .remove("last_auto_action_signature").remove("last_auto_action_state")
      .remove("last_auto_opened_card").putLong("last_offer_analyzed_at",0L)
      .remove("last_offer_screen_hash").remove("last_ocr_requested_screen_hash").apply()
    stopSelf()
  }
  override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
    if(!prefs.getBoolean("copilot_active",false)) { stopSelf(); return START_NOT_STICKY }
    when(intent?.action) { "com.rutaclara.android.PAUSE" -> pause(); "com.rutaclara.android.RESUME" -> resume() }
    refreshPanelText(); return START_STICKY
  }
  override fun onDestroy() {
    if(receiverRegistered) { try { unregisterReceiver(noticeReceiver) } catch (_:Exception) {}; receiverRegistered=false }
    try { root?.let { windowManager?.removeView(it) } } catch (_:Exception) {}
    root=null; panel=null; orb=null; overlayParams=null
    textToSpeech?.stop(); textToSpeech?.shutdown(); textToSpeech=null
    if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
    super.onDestroy()
  }
  override fun onBind(intent:Intent?):IBinder?=null
}
