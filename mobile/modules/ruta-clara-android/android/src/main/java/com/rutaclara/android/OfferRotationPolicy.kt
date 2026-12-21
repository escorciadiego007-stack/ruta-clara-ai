package com.rutaclara.android

/**
 * Política pura de rotación de solicitudes para el flujo automático de RUTA CLARA AI.
 *
 * No ejecuta clics ni decide precios: recibe ofertas ya identificadas por el lector
 * de accesibilidad y devuelve cuál debe procesarse. La capa de accesibilidad debe
 * confirmar el estado visible de cada acción antes de avanzar.
 */
internal class OfferRotationPolicy {
  data class Candidate(
    val id: String,
    val pickupKm: Double,
    val firstSeenAt: Long
  )

  enum class Outcome { PASSENGER_ACCEPTED, PASSENGER_DECLINED, OFFER_EXPIRED, ACTION_FAILED }

  private val pending = linkedMapOf<String, Candidate>()
  private val skipped = linkedSetOf<String>()
  private var activeId: String? = null

  /** Actualiza el listado sin duplicar ofertas y siempre ordena por menor recogida. */
  @Synchronized
  fun updateVisibleOffers(offers: List<Candidate>): Candidate? {
    offers.filter { it.id.isNotBlank() && it.pickupKm.isFinite() && it.pickupKm >= 0.0 }
      .forEach { candidate ->
        if (candidate.id !in skipped && candidate.id != activeId) {
          pending[candidate.id] = candidate
        }
      }
    // Una nueva oferta que ahora ocupa el primer lugar recupera prioridad.
    val next = pending.values.minWithOrNull(
      compareBy<Candidate> { it.pickupKm }.thenBy { it.firstSeenAt }.thenBy { it.id }
    )
    if (next != null) activeId = next.id
    return next
  }

  @Synchronized
  fun current(): Candidate? = activeId?.let { id -> pending[id] }

  /**
   * Solo una aceptación confirmada termina el ciclo. Rechazo, expiración o fallo
   * apartan esa solicitud y permiten continuar con la siguiente disponible.
   */
  @Synchronized
  fun complete(id: String, outcome: Outcome): Candidate? {
    if (id != activeId) return current() // ignora respuestas tardías de otra carrera
    if (outcome == Outcome.PASSENGER_ACCEPTED) {
      pending.clear()
      skipped.clear()
      activeId = null
      return null
    }
    pending.remove(id)
    skipped.add(id)
    activeId = pending.values.minWithOrNull(
      compareBy<Candidate> { it.pickupKm }.thenBy { it.firstSeenAt }.thenBy { it.id }
    )?.id
    return current()
  }

  /** Una oferta que desapareció y reaparece como una nueva solicitud puede reingresar. */
  @Synchronized
  fun beginNewListingCycle() {
    skipped.clear()
    activeId = null
  }

  @Synchronized
  fun clear() {
    pending.clear()
    skipped.clear()
    activeId = null
  }
}
