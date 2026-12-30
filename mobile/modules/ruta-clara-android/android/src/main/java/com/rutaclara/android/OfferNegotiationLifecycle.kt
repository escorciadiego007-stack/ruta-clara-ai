package com.rutaclara.android

/**
 * Ciclo verificable de una oferta individual.
 *
 * Mantiene la oferta activa bloqueada desde que se abre el detalle hasta que
 * la plataforma confirma un resultado terminal. Una contraoferta enviada no
 * es un resultado: deja la oferta en espera y prohíbe avanzar a la siguiente.
 * Los estados ambiguos requieren revisión explícita y nunca liberan la cola.
 */
internal class OfferNegotiationLifecycle {
  enum class State {
    IDLE,
    READING_DETAIL,
    ACTION_SENT,
    WAITING_RESPONSE,
    COMPLETED,
    REVIEW_REQUIRED
  }

  enum class Resolution {
    ACCEPTED,
    DECLINED,
    EXPIRED,
    DISCARDED_BY_DRIVER
  }

  data class Snapshot(
    val offerId: String?,
    val signature: String?,
    val state: State,
    val actionCount: Int
  ) {
    val mayAdvance: Boolean
      get() = state == State.COMPLETED || state == State.IDLE
  }

  private var offerId: String? = null
  private var signature: String? = null
  private var state = State.IDLE
  private var actionCount = 0

  @Synchronized
  fun begin(id: String, offerSignature: String): Boolean {
    if (id.isBlank() || offerSignature.isBlank()) return false
    if (state != State.IDLE && state != State.COMPLETED) return false
    offerId = id
    signature = offerSignature
    state = State.READING_DETAIL
    actionCount = 0
    return true
  }

  /** Autoriza un solo envío para el detalle activo. */
  @Synchronized
  fun dispatchAction(id: String): Boolean {
    if (id != offerId || state != State.READING_DETAIL || actionCount != 0) return false
    actionCount = 1
    state = State.ACTION_SENT
    return true
  }

  /** El envío técnico no demuestra que el pasajero haya respondido. */
  @Synchronized
  fun markWaiting(id: String): Boolean {
    if (id != offerId || state != State.ACTION_SENT) return false
    state = State.WAITING_RESPONSE
    return true
  }

  /**
   * Solo una señal terminal inequívoca libera la oferta activa.
   * Una pantalla desconocida pasa a revisión, no a la siguiente oferta.
   */
  @Synchronized
  fun resolve(id: String, resolution: Resolution?): Boolean {
    if (id != offerId) return false
    if (state != State.ACTION_SENT && state != State.WAITING_RESPONSE &&
      state != State.READING_DETAIL) return false
    if (resolution == null) {
      state = State.REVIEW_REQUIRED
      return false
    }
    state = State.COMPLETED
    return true
  }

  /** Un timeout o una respuesta ambigua bloquean el avance automático. */
  @Synchronized
  fun requireReview(id: String): Boolean {
    if (id != offerId || state == State.IDLE || state == State.COMPLETED) return false
    state = State.REVIEW_REQUIRED
    return true
  }

  /** El conductor confirma que puede abandonarse el intento sin respuesta. */
  @Synchronized
  fun closeAfterReview(id: String): Boolean {
    if (id != offerId || state != State.REVIEW_REQUIRED) return false
    state = State.COMPLETED
    return true
  }

  @Synchronized
  fun snapshot(): Snapshot = Snapshot(offerId, signature, state, actionCount)

  @Synchronized
  fun reset() {
    offerId = null
    signature = null
    state = State.IDLE
    actionCount = 0
  }
}
