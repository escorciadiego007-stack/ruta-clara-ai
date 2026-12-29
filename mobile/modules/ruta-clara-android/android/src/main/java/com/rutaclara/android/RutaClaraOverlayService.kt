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
import android.widget.ImageView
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
  // La voz hablada por la burbuja DE vuelve a velocidad normal: 1x.
  private val assistantSpeechRate = 1.0f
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
        val language = textToSpeech?.setLanguage(Locale("es", "CO")) ?: TextToSpeech.LANG_NOT_SUPPORTED
        // Mantener la voz de DE a velocidad normal; la rapidez de análisis se optimiza por separado.
        textToSpeech?.setSpeechRate(assistantSpeechRate)
        speechReady = language != TextToSpeech.LANG_MISSING_DATA && language != TextToSpeech.LANG_NOT_SUPPORTED
        val name = prefs.getString("driver_name", "")?.trim().orEmpty()
        speak(if (name.isBlank()) "RUTA CLARA AI activado. Estoy listo para analizar tus viajes."
          else "Hola, " + name + ". RUTA CLARA AI activado. Estoy listo para analizar tus viajes.")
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
    titleRow.addView(label("✦  RUTA CLARA AI", 15f, Color.rgb(93,224,255), true), LinearLayout.LayoutParams(0,-2,1f))
    titleRow.addView(button("×", { togglePanel(false) }, Color.rgb(45,65,85)), LinearLayout.LayoutParams(dp(38),dp(36)))
    statusView = label("●  ANALIZANDO", 10f, Color.rgb(102,239,190), true)
    recommendationView = label("Estoy evaluando la carrera…", 15f, Color.WHITE, true)
    detailView = label("El análisis se mantiene oculto mientras trabajo.", 12f, Color.rgb(193,211,220))
    val decisionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    decisionRow.addView(button("ACEPTAR", { executeDecision("ACCEPT") }, Color.rgb(18,130,86)), LinearLayout.LayoutParams(0,-2,1f))
    decisionRow.addView(button("RECHAZAR", { executeDecision("REJECT") }, Color.rgb(151,57,67)), LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin = dp(8) })
    val offerRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    offerRow.addView(button("PROPONER PRECIO", { proposePrice() }, Color.rgb(27,112,145)), LinearLayout.LayoutParams(-1,-2))
    val controls = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    controls.addView(button("PAUSAR", { pause() }, Color.rgb(65,78,91)), LinearLayout.LayoutParams(0,-2,1f))
    controls.addView(button("REANUDAR", { resume() }, Color.rgb(35,100,100)), LinearLayout.LayoutParams(0,-2,1f).apply { leftMargin = dp(7) })
    card.addView(titleRow); card.addView(statusView); card.addView(recommendationView); card.addView(detailView)
    card.addView(decisionRow, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(7) })
    card.addView(offerRow, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(7) })
    card.addView(controls, LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(8) })
    card.addView(button("DESACTIVAR ASISTENTE", { deactivate() }, Color.rgb(82,48,60)),
      LinearLayout.LayoutParams(-1,-2).apply { topMargin = dp(8) })

    val assistantOrb = ImageView(this).apply {
      setImageResource(R.drawable.ruta_clara_mascot)
      scaleType = ImageView.ScaleType.CENTER_CROP
      background = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.rgb(10, 24, 55))
        setStroke(dp(3), Color.rgb(92, 235, 255))
      }
      clipToOutline = true
      elevation = dp(18).toFloat()
      contentDescription = "Asistente flotante RUTA CLARA AI. Toca para abrir."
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
    // Iniciales DE (Diego Escorcia) centradas sobre la mascota del botón flotante.
    val initials = TextView(this).apply {
      text = "DE"; textSize = 15f; typeface = Typeface.DEFAULT_BOLD
      setTextColor(Color.WHITE); gravity = Gravity.CENTER
      setShadowLayer(dp(4).toFloat(), 0f, dp(1).toFloat(), Color.rgb(0, 20, 38))
      contentDescription = "DE, Diego Escorcia"
      isClickable = false; isFocusable = false
    }
    orbFrame.addView(initials, FrameLayout.LayoutParams(dp(64),dp(64),Gravity.CENTER))
    val activityDot = TextView(this).apply {
      text="●"; textSize=13f; setTextColor(Color.rgb(75,255,157)); gravity=Gravity.CENTER
      background=GradientDrawable().apply { shape=GradientDrawable.OVAL; setColor(Color.rgb(9,28,42)); setStroke(dp(1),Color.WHITE) }
      elevation=dp(20).toFloat()
    }
    orbFrame.addView(activityDot,FrameLayout.LayoutParams(dp(20),dp(20),Gravity.END or Gravity.BOTTOM))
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
    statusView?.text=when { !active -> "●  DESACTIVADO"; paused -> "●  EN PAUSA"; else -> "●  ANALIZANDO EN SEGUNDO PLANO" }
    statusView?.setTextColor(if(paused) Color.rgb(255,194,76) else Color.rgb(102,239,190))
    val analyzedAt=prefs.getLong("last_offer_analyzed_at",0L)
    val offerIsFresh=analyzedAt>0L && System.currentTimeMillis()-analyzedAt<=30000L
    val multiAt=prefs.getLong("visible_multi_offer_at",0L)
    val multiCount=prefs.getInt("visible_multi_offer_count",0)
    val multiOffersFresh=multiCount>1 && multiAt>0L && System.currentTimeMillis()-multiAt<=30000L
    val decision=if(multiOffersFresh) "REVISAR" else if(offerIsFresh) prefs.getString("last_offer_recommendation","") ?: "" else ""
    recommendationView?.text=when {
      paused -> "Estoy en pausa"; decision=="ACEPTAR" -> "✓  CARRERA RENTABLE"
      decision=="RECHAZAR" -> "⚠  NO ES RENTABLE"; decision=="REVISAR" -> "◇  NECESITO REVISAR"
      else -> "Estoy analizando las ofertas…"
    }
    val fare=if(offerIsFresh) prefs.getLong("last_offer_fare",0L) else 0L
    val km=if(offerIsFresh) prefs.getFloat("last_offer_km",0f).toDouble() else 0.0
    val minutes=prefs.getInt("last_offer_minutes",0); val perKm=prefs.getLong("last_offer_per_km",0L)
    val net=prefs.getLong("last_offer_net",0L)
    val suggested=prefs.getLong("last_offer_suggested_amount",0L)
    val addressAt=prefs.getLong("last_offer_addresses_detected_at",0L)
    val addressesFresh=addressAt>0L && System.currentTimeMillis()-addressAt<=60000L
    val origin=if(addressesFresh) prefs.getString("last_offer_origin_address","")?.takeIf { !it.isNullOrBlank() } else null
    val destination=if(addressesFresh) prefs.getString("last_offer_destination_address","")?.takeIf { !it.isNullOrBlank() } else null
    val routeStatus=prefs.getString("last_offer_route_status","") ?: ""
    val addressSummary=if(origin!=null || destination!=null) {
      "\nOrigen: "+(origin ?: "No detectado")+"\nDestino: "+(destination ?: "No detectado")
    } else ""
    val routeSummary=when(routeStatus) {
      "RESOLVED_OSRM" -> "\nRuta vial estimada desde el mapa: "+String.format(Locale("es","CO"),"%.1f",prefs.getFloat("last_offer_route_km",0f))+" km · "+prefs.getInt("last_offer_route_minutes",0)+" min"
      "ADDRESS_NOT_RESOLVED" -> "\nNo pude ubicar una de las direcciones en el mapa."
      "ADDRESS_AMBIGUOUS" -> "\nLa dirección tiene varias coincidencias en el mapa. No elegiré una ruta al azar."
      "ROUTE_UNAVAILABLE" -> "\nNo se pudo consultar la ruta vial. No inventaré kilómetros ni tiempo."
      else -> if(origin!=null && destination!=null) "\nUbicando direcciones y calculando ruta…" else ""
    }
    detailView?.text=if(multiOffersFresh) {
      "Detecté "+multiCount+" ofertas o tarifas visibles. No combinaré sus datos ni ejecutaré una acción hasta poder identificar cada oferta por separado."
    } else if(fare>0 && km>0) {
      "Pago: COP "+fare+"  •  "+String.format(Locale("es","CO"),"%.1f",km)+" km totales"+
        "\nRecogida: "+String.format(Locale("es","CO"),"%.1f",prefs.getFloat("last_offer_pickup_km",0f))+" km · Pasajero: "+String.format(Locale("es","CO"),"%.1f",prefs.getFloat("last_offer_trip_km",km.toFloat()))+" km"+
        (if(minutes>0) "  •  "+minutes+" min de recorrido" else "")+
        "\nIngreso bruto por km: COP "+perKm+
        (if(prefs.getBoolean("last_offer_costs_configured",false))
          "\nCostos estimados: COP "+prefs.getLong("last_offer_estimated_costs",0L)+"\nNeto estimado: COP "+net
         else "\nIngreso bruto: COP "+fare+"\nConfigura combustible y mantenimiento para calcular la ganancia neta.")+
        (if(suggested>fare) "\nPrecio sugerido: COP "+suggested else "")+
        addressSummary+routeSummary
    } else if(origin!=null || destination!=null) {
      "Estoy leyendo los datos de la ruta."+addressSummary+routeSummary
    } else if(paused) "Lectura detenida. Toca REANUDAR cuando quieras continuar."
    else "La lectura y el análisis ocurren en segundo plano; no muestro la transcripción de pantalla."
    announceOfferIfNeeded(decision,fare,km,perKm)
  }

  private fun announceOfferIfNeeded(decision:String,fare:Long,km:Double,perKm:Long) {
    if(!speechReady || fare<=0L || System.currentTimeMillis()-prefs.getLong("last_offer_analyzed_at",0L)>30000L) return
    val signature=prefs.getString("last_offer_signature","") ?: return
    if(signature.isBlank() || prefs.getString("last_spoken_offer_signature","")==signature) return
    val rate=String.format(Locale("es","CO"),"%.0f",perKm.toDouble())
    val distance=String.format(Locale("es","CO"),"%.1f",km)
    val reason=prefs.getString("last_offer_reason","") ?: ""
    val message=when {
      km<=0.0 && decision=="REVISAR" -> "Detecté la tarifa y la distancia de recogida, pero no pude identificar los kilómetros del recorrido. Necesito revisar esta oferta."
      decision=="ACEPTAR" -> "Detecté una carrera de "+fare+" pesos por "+distance+" kilómetros, unos "+rate+" pesos por kilómetro. Te recomiendo aceptarla."
      decision=="RECHAZAR" && reason.contains("recogida",ignoreCase=true) -> "La distancia de recogida supera tu límite configurado. Te recomiendo rechazar esta carrera."
      decision=="RECHAZAR" && prefs.getString("last_offer_package","")=="sinet.startup.inDriver" -> "Esta oferta está por debajo de tus límites. El precio que te recomiendo proponer es "+prefs.getLong("last_offer_suggested_amount",0L)+" pesos."
      decision=="RECHAZAR" -> "Esta carrera no conviene. El ingreso es de "+rate+" pesos por kilómetro. Te recomiendo rechazarla."
      else -> "Detecté una carrera de "+fare+" pesos y "+distance+" kilómetros. Necesito revisar más datos antes de recomendarte."
    }
    speak(message)
    prefs.edit().putString("last_spoken_offer_signature",signature).apply()
  }

  private fun speak(message:String) { if(speechReady) textToSpeech?.speak(message,TextToSpeech.QUEUE_FLUSH,null,"ruta_clara_voice") }

  private fun proposePrice() {
    if(prefs.getString("last_offer_package","")!="sinet.startup.inDriver") {
      Toast.makeText(this,"La propuesta de precio está disponible para inDrive.",Toast.LENGTH_LONG).show(); return
    }
    val amount=prefs.getLong("last_offer_suggested_amount",0L)
    if(amount<1000L) { Toast.makeText(this,"Todavía no tengo un precio recomendado.",Toast.LENGTH_LONG).show(); return }
    val sent=RutaClaraAccessibilityService.executeVisibleAction("SET_AND_MAKE_OFFER",amount.toString())
    if (sent) {
      Toast.makeText(this,"Propuesta de COP $amount enviada. Comprueba la respuesta de inDrive.",Toast.LENGTH_LONG).show()
      return
    }
    val opened = RutaClaraAccessibilityService.executeVisibleAction("OPEN_CUSTOM_OFFER",null)
    Toast.makeText(this,if(opened) "Abrí el control de tarifa personalizada. Espera a que DE lea el campo antes de enviar COP $amount."
      else "No identifiqué con seguridad el campo ni el control de tarifa personalizada. No hice clic ni envié nada.",Toast.LENGTH_LONG).show()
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
    prefs.edit().putBoolean("copilot_active",false).putBoolean("copilot_paused",false).remove("lastScreenText").remove("lastScreenPackage").apply()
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
