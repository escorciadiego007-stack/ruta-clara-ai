package ai.asistente

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent

/** Lee temporalmente el árbol visible de apps de conductor autorizadas. */
class DriverAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile var isConnected: Boolean = false
            private set
        @Volatile var lastReadPackage: String = ""
            private set
        @Volatile var lastReadText: String = ""
            private set
        @Volatile var lastReadAt: Long = 0L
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
        val root = rootInActiveWindow ?: event.source ?: return
        try {
            val visibleText = ScreenSnapshotReader.read(root)
            if (visibleText.isNotBlank()) {
                lastReadPackage = packageName
                lastReadText = visibleText
                lastReadAt = System.currentTimeMillis()
            }
        } finally {
            @Suppress("DEPRECATION")
            root.recycle()
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        isConnected = false
        super.onDestroy()
    }
}
