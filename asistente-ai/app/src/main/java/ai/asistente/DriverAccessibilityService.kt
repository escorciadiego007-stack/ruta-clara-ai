package ai.asistente

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/**
 * Primera etapa: confirma el ciclo de vida del servicio y filtra apps autorizadas.
 * No conserva texto de pantalla ni ejecuta acciones. El analizador de ofertas
 * y el puente seguro con RUTA CLARA AI se incorporarán en etapas posteriores.
 */
class DriverAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        private val allowedPackages = setOf(
            "sinet.startup.inDriver",
            "com.ubercab.driver",
            "com.didiglobal.driver"
        )
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val packageName = event?.packageName?.toString() ?: return
        if (packageName !in allowedPackages) return
        // Intencionalmente no se captura ni almacena contenido en esta primera etapa.
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        isConnected = false
        super.onDestroy()
    }
}
