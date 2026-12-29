package com.rutaclara.android

/**
 * Motor puro de prioridad dinámica para la rotación de ofertas.
 *
 * La lista se refresca cada vez que inDrive vuelve a mostrar las tarjetas.
 * Una oferta ya abierta queda protegida: las nuevas ofertas más cercanas
 * cambian la siguiente prioridad, pero nunca sustituyen los datos de la
 * oferta que está siendo verificada en detalle.
 */
internal class OfferRotationPolicy {
  data class Candidate(
    val id: String,
    val pickupKm: Double,
    val firstSeenAt: Long
  )

  enum class Outcome {
    PASSENGER_ACCEPTED,
    PASSENGER_DECLINED,
    OFFER_EXPIRED,
    ACTION_FAILED
  }

  private val pending = linkedMapOf<String, Candidate>()
  private val failedAttempts = mutableMapOf<String, Int>()
  private var selectedId: String? = null
  private var inFlightId: String? = null

  private val comparator = compareBy<Candidate> { it.pickupKm }
    .thenBy { it.firstSeenAt }
    .thenBy { it.id }

  /**
   * Reemplaza la fotografía de ofertas visibles.
   * No cambia una oferta que ya se abrió; sí recalcula la siguiente.
   */
  @Synchronized
  fun updateVisibleOffers(offers: List<Candidate>): Candidate? {
    val valid = offers.filter {
      it.id.isNotBlank() && it.pickupKm.isFinite() && it.pickupKm >= 0.0
    }.distinctBy { it.id }

    val visibleIds = valid.mapTo(mutableSetOf()) { it.id }
    pending.keys.toList().forEach { id ->
      if (id !in visibleIds && id != inFlightId) {
        pending.remove(id)
        failedAttempts.remove(id)
      }
    }

    valid.forEach { candidate ->
      if (candidate.id != inFlightId) {
        // Actualiza la distancia si inDrive modificó la tarjeta, conservando
        // la primera aparición para desempates estables.
        val previous = pending[candidate.id]
        pending[candidate.id] = candidate.copy(
          firstSeenAt = previous?.firstSeenAt ?: candidate.firstSeenAt
        )
      }
    }

    if (inFlightId != null) return pending[inFlightId]
    selectedId = chooseNext()?.id
    return current()
  }

  /** Oferta que debe abrirse a continuación; no implica que ya esté abierta. */
  @Synchronized
  fun current(): Candidate? = selectedId?.let(pending::get)

  /** Bloquea la identidad elegida mientras se abre y analiza su detalle. */
  @Synchronized
  fun markStarted(id: String): Boolean {
    if (inFlightId != null || selectedId != id || id !in pending) return false
    inFlightId = id
    return true
  }

  /**
   * Cierra solo el intento correspondiente a la oferta activa.
   * Una respuesta tardía de otra oferta se ignora.
   */
  @Synchronized
  fun complete(id: String, outcome: Outcome): Candidate? {
    if (id != inFlightId) return current()

    inFlightId = null
    when (outcome) {
      Outcome.PASSENGER_ACCEPTED -> {
        pending.clear()
        failedAttempts.clear()
        selectedId = null
        return null
      }
      Outcome.PASSENGER_DECLINED, Outcome.OFFER_EXPIRED -> {
        pending.remove(id)
        failedAttempts.remove(id)
      }
      Outcome.ACTION_FAILED -> {
        val attempts = (failedAttempts[id] ?: 0) + 1
        failedAttempts[id] = attempts
        // No atascar el ciclo en una tarjeta que no responde.
        if (attempts >= MAX_ACTION_ATTEMPTS) {
          pending.remove(id)
          failedAttempts.remove(id)
        }
      }
    }

    selectedId = chooseNext()?.id
    return current()
  }

  /** Cancela la selección si cambia la aplicación o se desactiva el copiloto. */
  @Synchronized
  fun clear() {
    pending.clear()
    failedAttempts.clear()
    selectedId = null
    inFlightId = null
  }

  @Synchronized
  fun isProcessing(): Boolean = inFlightId != null

  private fun chooseNext(): Candidate? = pending.values.minWithOrNull(comparator)

  companion object {
    const val MAX_ACTION_ATTEMPTS = 2
  }
}
