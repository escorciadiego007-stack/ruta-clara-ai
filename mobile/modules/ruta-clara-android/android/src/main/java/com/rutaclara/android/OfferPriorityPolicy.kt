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
  val pickupStatus: DistanceStatus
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
}
