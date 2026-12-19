package com.rutaclara.android

/**
 * Prioridad de atención del listado de inDrive.
 *
 * La posición vertical es el ranking elegido por el conductor: #1, #2, #3...
 * No se reordena por una distancia extraída de forma aislada. La distancia de
 * recogida se conserva para validar Mi ruta y nunca sustituye el orden visual.
 */
data class ListedOfferCandidate(
  val position: Int,
  val offerKey: String,
  val pickupKm: Double?,
  val pickupStatus: DistanceStatus,
  /** Firma del contenido visible de la tarjeta; cambia si cambia tarifa/ruta. */
  val contentFingerprint: String = ""
)

data class PrioritizedOffer(
  val position: Int,
  val offerKey: String,
  val pickupKm: Double?,
  val pickupStatus: DistanceStatus
)

object OfferPriorityPolicy {
  /**
   * Devuelve las posiciones habilitadas por el conductor, de arriba hacia abajo.
   * Una oferta ambigua o duplicada no puede desplazar ni duplicar otra oferta.
   * Las distancias no verificadas permanecen en la cola como REVISAR; no se
   * eliminan silenciosamente ni se convierten en ofertas aptas para negociar.
   */
  fun prioritize(
    candidates: List<ListedOfferCandidate>,
    enabledPositions: Set<Int>
  ): List<PrioritizedOffer> {
    if (enabledPositions.isEmpty()) return emptyList()

    val seenKeys = mutableSetOf<String>()
    return candidates
      .asSequence()
      .filter { it.position > 0 && it.position in enabledPositions && it.offerKey.isNotBlank() }
      .sortedBy { it.position }
      .filter { seenKeys.add(it.offerKey) }
      .map {
        PrioritizedOffer(
          position = it.position,
          offerKey = it.offerKey,
          pickupKm = it.pickupKm,
          pickupStatus = it.pickupStatus
        )
      }
      .toList()
  }

  /**
   * Selecciona UNA sola oferta para actuar. El evaluador aplica las reglas
   * completas de Mi ruta (recogida + recorrido, tarifa/km y límites).
   * Entre las ofertas elegibles gana la primera según el orden vertical.
   * No se ejecutan acciones simultáneas sobre las demás.
   */
  fun selectSingleOffer(
    prioritized: List<PrioritizedOffer>,
    isEligibleUnderDriverSettings: (PrioritizedOffer) -> Boolean
  ): PrioritizedOffer? = prioritized
    .asSequence()
    .sortedBy { it.position }
    .firstOrNull(isEligibleUnderDriverSettings)
}

/**
 * Procesador incremental para listados que se actualizan continuamente.
 * Solo entrega ofertas nuevas/cambiadas al evaluador; no vuelve a recorrer
 * ofertas ya examinadas en cada evento de accesibilidad.
 */
class IncrementalOfferSelector {
  private val evaluatedFingerprints = mutableMapOf<String, String>()
  private var selectedKey: String? = null

  private fun fingerprint(candidate: ListedOfferCandidate): String =
    listOf(
      candidate.position.toString(),
      candidate.pickupKm?.toString() ?: "?",
      candidate.pickupStatus.name,
      candidate.contentFingerprint
    ).joinToString("|")

  /**
   * Registra un lote observado y devuelve candidatos nuevos ordenados.
   * Cuando ya hay una oferta seleccionada, no inicia otra selección hasta
   * que el llamador confirme que terminó/canceló la gestión de esa oferta.
   */
  fun nextCandidates(snapshot: List<ListedOfferCandidate>): List<ListedOfferCandidate> {
    if (selectedKey != null) return emptyList()
    return snapshot
      .asSequence()
      .filter { it.position > 0 && it.offerKey.isNotBlank() }
      .sortedBy { it.position }
      .filter { candidate ->
        val currentFingerprint = fingerprint(candidate)
        if (evaluatedFingerprints[candidate.offerKey] == currentFingerprint) {
          false
        } else {
          evaluatedFingerprints[candidate.offerKey] = currentFingerprint
          true
        }
      }
      .toList()
  }

  fun select(candidate: ListedOfferCandidate): Boolean {
    if (selectedKey != null || candidate.offerKey.isBlank()) return false
    selectedKey = candidate.offerKey
    return true
  }

  fun finishSelectedOffer() {
    selectedKey = null
  }

  fun invalidate(offerKey: String) {
    evaluatedFingerprints.remove(offerKey)
    if (selectedKey == offerKey) selectedKey = null
  }

  fun resetForNewScreen() {
    evaluatedFingerprints.clear()
    selectedKey = null
  }

  fun isManagingOffer(): Boolean = selectedKey != null
}
