package ai.asistente

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Reads visible text from explicitly allowed driver apps.
 * This stage is intentionally read-only: no gestures, clicks, overlays or trip actions.
 */
class DriverAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile
        var isConnected: Boolean = false
            private set

        @Volatile
        var latestOffer: OfferSnapshot? = null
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

        val visibleText = buildString {
            event.text.forEach { append(it).append(' ') }
            rootInActiveWindow?.let { root ->
                append(readVisibleNodes(root))
                root.recycle()
            }
        }.take(MAX_CAPTURE_CHARS)

        OfferTextParser.parse(packageName, visibleText)?.let { latestOffer = it }
    }

    private fun readVisibleNodes(root: AccessibilityNodeInfo): String {
        val output = StringBuilder()
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.add(root)
        var visited = 0

        while (stack.isNotEmpty() && visited < MAX_NODES && output.length < MAX_CAPTURE_CHARS) {
            val node = stack.removeLast()
            visited++
            node.text?.toString()?.takeIf { it.isNotBlank() }?.let {
                output.append(it).append(' ')
            }
            node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let {
                output.append(it).append(' ')
            }
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let { stack.add(it) }
            }
            node.recycle()
        }
        return output.toString()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        isConnected = false
        super.onDestroy()
    }

    private companion object Limits {
        const val MAX_NODES = 180
        const val MAX_CAPTURE_CHARS = 6000
    }
}
