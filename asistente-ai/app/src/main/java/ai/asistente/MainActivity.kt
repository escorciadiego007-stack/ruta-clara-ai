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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var status: TextView
    private lateinit var reading: TextView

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
            text = "Lector de pantalla de RUTA CLARA"
            textSize = 17f
            setTextColor(Color.WHITE)
            setPadding(0, 8, 0, 22)
        })
        status = TextView(this).apply {
            textSize = 15f
            setTextColor(Color.rgb(205, 220, 235))
            setPadding(16, 18, 16, 18)
            setBackgroundColor(Color.rgb(18, 31, 49))
        }
        root.addView(status)
        reading = TextView(this).apply {
            textSize = 13f
            setTextColor(Color.rgb(165, 183, 205))
            setPadding(14, 16, 14, 16)
            text = "Lectura: abre inDrive y vuelve aquí para revisar el último texto detectado."
        }
        root.addView(reading)
        root.addView(Button(this).apply {
            text = "CONFIGURAR LECTURA DE PANTALLA"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        root.addView(Button(this).apply {
            text = "ACTUALIZAR LECTURA"
            setOnClickListener { refreshStatus() }
        })
        root.addView(TextView(this).apply {
            text = "Esta etapa solo lee texto accesible de inDrive, Uber y DiDi. No toca botones ni envía propuestas. El texto se mantiene en memoria mientras la app está abierta."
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
        status.text = if (DriverAccessibilityService.isConnected) {
            "Estado: servicio de accesibilidad conectado."
        } else {
            "Estado: lector de pantalla desactivado."
        }
        val capturedAt = DriverAccessibilityService.lastReadAt
        if (capturedAt == 0L || DriverAccessibilityService.lastReadText.isBlank()) {
            reading.text = "Última lectura: todavía no se detecta texto. Abre inDrive y deja una oferta visible."
        } else {
            val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(capturedAt))
            reading.text = "Última lectura (" + DriverAccessibilityService.lastReadPackage + ", " + time + "):\n\n" +
                DriverAccessibilityService.lastReadText
        }
    }
}
