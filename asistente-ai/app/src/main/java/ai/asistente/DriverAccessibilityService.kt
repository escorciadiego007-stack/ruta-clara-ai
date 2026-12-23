package ai.asistente

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque

/**
 * Reads visible text from explicitly allowed driver apps.
 * This stage remains read-only: it does not perform gestures or trip actions.
 */
class DriverAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        var latestOffer: OfferSnapshot? = null
            private set

        private const val MAX_NODES = 180
        private const val MAX_CAPTURE_CHARS = 6000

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

        val visibleText = buildString {
            event.text.forEach { append(it).append(' ') }
            rootInActiveWindow?.let { root ->
                append(readVisibleNodes(root))
            }
        }.take(MAX_CAPTURE_CHARS)

        // Replace the previous snapshot on every event from the active driver app.
        // This prevents an old offer from remaining on screen after the offer changes.
        latestOffer = OfferTextParser.parse(packageName, visibleText)
    }

    private fun readVisibleNodes(root: AccessibilityNodeInfo): String {
        val output = StringBuilder()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.addLast(root)
        var visited = 0

        while (queue.isNotEmpty() && visited < MAX_NODES && output.length < MAX_CAPTURE_CHARS) {
            val node = queue.removeFirst()
            visited++
            node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                output.append(it).append('\n')
            }
            node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                output.append(it).append('\n')
            }
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(queue::addLast)
            }
            @Suppress("DEPRECATION")
            node.recycle()
        }
        return output.toString()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        isConnected = false
        latestOffer = null
        super.onDestroy()
    }
}
