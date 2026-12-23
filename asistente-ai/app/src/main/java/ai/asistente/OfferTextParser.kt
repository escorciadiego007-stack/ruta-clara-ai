package ai.asistente

import java.text.NumberFormat
import java.util.Locale

/**
 * Read-only parser for visible driver-offer text.
 * It deliberately keeps distances unclassified: a screen may show trip and pickup
 * distances in different layouts, so assigning a role without UI context is unsafe.
 */
data class OfferSnapshot(
    val packageName: String,
    val fareCop: Long?,
    val distancesKm: List<Double>,
    val capturedAt: Long
) {
    fun display(): String = buildString {
        append("Plataforma: ").append(platformName(packageName))
        append("\nTarifa: ").append(
            fareCop?.let { "$" + NumberFormat.getNumberInstance(Locale("es", "CO")).format(it) }
                ?: "no detectada"
        )
        append("\nDistancias visibles: ")
        append(if (distancesKm.isEmpty()) "no detectadas"
            else distancesKm.joinToString(" · ") { String.format(Locale.US, "%.1f km", it) })
        append("\nLectura: solo informativa; no se ha pulsado ningún botón.")
    }

    private fun platformName(pkg: String) = when (pkg) {
        "sinet.startup.inDriver" -> "inDrive"
        "com.ubercab.driver" -> "Uber Driver"
        "com.didiglobal.driver" -> "DiDi"
        else -> pkg
    }
}

object OfferTextParser {
    private val farePattern = Regex(
        """(?:\$\s*([\d.,]+)|([\d.,]+)\s*(?:COP| pesos?))""",
        RegexOption.IGNORE_CASE
    )
    private val distancePattern = Regex("""(\d+(?:[.,]\d+)?)\s*km\b""", RegexOption.IGNORE_CASE)

    fun parse(packageName: String, visibleText: String, now: Long = System.currentTimeMillis()): OfferSnapshot? {
        if (visibleText.isBlank()) return null
        val fare = farePattern.find(visibleText)?.let { match ->
            val raw = (match.groups[1]?.value ?: match.groups[2]?.value ?: return@let null)
                .replace(".", "").replace(",", "")
            raw.toLongOrNull()
        }
        val distances = distancePattern.findAll(visibleText)
            .mapNotNull { it.groupValues[1].replace(",", ".").toDoubleOrNull() }
            .filter { it > 0.0 && it < 2000.0 }
            .distinct()
            .take(4)
            .toList()
        if (fare == null && distances.isEmpty()) return null
        return OfferSnapshot(packageName, fare, distances, now)
    }
}
