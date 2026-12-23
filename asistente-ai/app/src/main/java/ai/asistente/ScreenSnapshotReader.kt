package ai.asistente

import android.view.accessibility.AccessibilityNodeInfo
import java.util.ArrayDeque

/** Extrae texto y descripciones accesibles; no interpreta ni pulsa controles. */
internal object ScreenSnapshotReader {
    fun read(root: AccessibilityNodeInfo): String {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        val lines = LinkedHashSet<String>()
        queue.add(root)
        var visited = 0
        var totalChars = 0

        while (queue.isNotEmpty() && visited < 160 && totalChars < 5000) {
            val node = queue.removeFirst()
            visited++
            val text = node.text?.toString()?.trim()
            if (!text.isNullOrEmpty() && lines.add(text)) totalChars += text.length
            val description = node.contentDescription?.toString()?.trim()
            if (!description.isNullOrEmpty() && lines.add(description)) totalChars += description.length
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(queue::addLast)
            }
        }
        return lines.take(80).joinToString(" · ").take(5000)
    }
}
