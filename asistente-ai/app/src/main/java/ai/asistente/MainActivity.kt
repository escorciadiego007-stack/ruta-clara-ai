package ai.asistente

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(7, 13, 25)
        window.navigationBarColor = Color.rgb(7, 13, 25)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            setPadding(28, 44, 28, 28)
            setBackgroundColor(Color.rgb(7, 13, 25))
        }

        root.addView(TextView(this).apply {
            text = "ASISTENTE AI"
            textSize = 28f
            setTextColor(Color.rgb(80, 210, 255))
            typeface = Typeface.DEFAULT_BOLD
        })

        root.addView(TextView(this).apply {
            text = "El ejecutor de RUTA CLARA AI"
            textSize = 17f
            setTextColor(Color.WHITE)
            setPadding(0, 8, 0, 22)
        })

        status = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.rgb(205, 220, 235))
            setPadding(16, 18, 16, 18)
            setBackgroundColor(Color.rgb(18, 31, 49))
            text = "Estado: lector de pantalla desactivado"
        }
        root.addView(status)

        root.addView(TextView(this).apply {
            text = "Lectura de ofertas en modo informativo. Abre inDrive y vuelve aquí para consultar los últimos datos detectados. No se pulsa aceptar ni rechazar."
            textSize = 14f
            setTextColor(Color.rgb(165, 183, 205))
            setPadding(0, 20, 0, 24)
        })

        root.addView(Button(this).apply {
            text = "CONFIGURAR LECTURA DE PANTALLA"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })

        root.addView(Button(this).apply {
            text = "ACTUALIZAR ESTADO"
            setOnClickListener { refreshStatus() }
        })

        root.addView(TextView(this).apply {
            text = "Por seguridad, el modo automático permanece desactivado. Autoriza el servicio solo si entiendes el acceso que Android solicita."
            textSize = 12f
            setTextColor(Color.rgb(140, 158, 180))
            setPadding(0, 24, 0, 0)
        })

        setContentView(root)
        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        if (::status.isInitialized) refreshStatus()
    }

    private fun refreshStatus() {
        status.text = when {
            !DriverAccessibilityService.isConnected ->
                "Estado: lector de pantalla desactivado"
            DriverAccessibilityService.latestOffer != null ->
                "LECTURA DETECTADA\\n" + DriverAccessibilityService.latestOffer!!.display()
            else ->
                "Estado: lector conectado. Esperando una oferta visible de inDrive, Uber Driver o DiDi."
        }
    }
}
