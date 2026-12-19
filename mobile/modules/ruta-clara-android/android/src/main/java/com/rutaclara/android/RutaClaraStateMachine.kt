package com.rutaclara.android

/**
 * Fuente canónica de identidad y vigencia para el análisis de ofertas.
 *
 * La máquina no interpreta la pantalla: el servicio le entrega el modo y las
 * firmas que pudo verificar. Ningún resultado asíncrono se aplica si pertenece
 * a otra época u otra oferta.
 */
enum class ScreenMode { LIST_MODE, DETAIL_MODE, UNKNOWN_MODE }
enum class DistanceStatus { VERIFIED, MISSING, UNRELIABLE }
enum class OfferDecision { ACCEPT, REJECT, REVIEW }

data class OfferEvaluation(
  val pickupKm: Double?,
  val tripKm: Double?,
  val pickupStatus: DistanceStatus,
  val tripStatus: DistanceStatus,
  val decision: OfferDecision,
  val reviewReasons: List<String> = emptyList()
)

data class CanonicalOfferState(
  val epoch: Long = 0L,
  val mode: ScreenMode = ScreenMode.UNKNOWN_MODE,
  val screenKey: String? = null,
  val offerKey: String? = null,
  val queueCount: Int = 0,
  val pickupKm: Double? = null,
  val tripKm: Double? = null,
  val pickupStatus: DistanceStatus = DistanceStatus.MISSING,
  val tripStatus: DistanceStatus = DistanceStatus.MISSING,
  val decision: OfferDecision = OfferDecision.REVIEW,
  val reviewReasons: List<String> = listOf("Pantalla u oferta sin identificar."),
  val lastUtteranceId: String? = null
)

class RutaClaraStateMachine(
  private val cancelPendingEvaluation: () -> Unit = {},
  private val onStopTts: () -> Unit = {},
  private val onPublishSnapshot: (CanonicalOfferState) -> Unit = {}
) {
  @Volatile
  var state: CanonicalOfferState = CanonicalOfferState()
    private set

  private var evaluationCancellation: (() -> Unit)? = null

  @Synchronized
  fun onScreenDetected(
    mode: ScreenMode,
    screenKey: String,
    offerKey: String? = null,
    queueCount: Int = 0
  ): CanonicalOfferState {
    val normalizedOfferKey = offerKey?.takeIf { it.isNotBlank() }
    val changed = state.mode != mode ||
      state.screenKey != screenKey ||
      state.offerKey != normalizedOfferKey

    if (!changed) return state

    evaluationCancellation?.invoke()
    evaluationCancellation = null
    cancelPendingEvaluation()
    onStopTts()

    state = when (mode) {
      ScreenMode.LIST_MODE -> CanonicalOfferState(
        epoch = state.epoch + 1,
        mode = mode,
        screenKey = screenKey,
        queueCount = queueCount.coerceAtLeast(0),
        reviewReasons = emptyList()
      )
      ScreenMode.DETAIL_MODE -> {
        if (normalizedOfferKey == null) {
          CanonicalOfferState(
            epoch = state.epoch + 1,
            mode = ScreenMode.UNKNOWN_MODE,
            screenKey = screenKey,
            reviewReasons = listOf("La oferta individual no tiene identidad verificable.")
          )
        } else {
          CanonicalOfferState(
            epoch = state.epoch + 1,
            mode = mode,
            screenKey = screenKey,
            offerKey = normalizedOfferKey,
            queueCount = 0,
            reviewReasons = listOf("Oferta detectada; faltan distancias verificadas.")
          )
        }
      }
      ScreenMode.UNKNOWN_MODE -> CanonicalOfferState(
        epoch = state.epoch + 1,
        mode = mode,
        screenKey = screenKey,
        reviewReasons = listOf("No se pudo clasificar la pantalla. Acciones bloqueadas.")
      )
    }
    onPublishSnapshot(state)
    return state
  }

  @Synchronized
  fun registerEvaluationCancellation(cancel: (() -> Unit)?) {
    evaluationCancellation = cancel
  }

  @Synchronized
  fun onAsyncEvaluationResult(
    resultEpoch: Long,
    resultOfferKey: String,
    evaluation: OfferEvaluation
  ): Boolean {
    if (state.mode != ScreenMode.DETAIL_MODE ||
      resultEpoch != state.epoch ||
      resultOfferKey != state.offerKey
    ) return false

    val distancesVerified =
      evaluation.pickupStatus == DistanceStatus.VERIFIED &&
      evaluation.tripStatus == DistanceStatus.VERIFIED &&
      evaluation.pickupKm != null && evaluation.pickupKm > 0.0 &&
      evaluation.tripKm != null && evaluation.tripKm > 0.0

    val reasons = if (distancesVerified) {
      evaluation.reviewReasons
    } else {
      (evaluation.reviewReasons + listOf("Falta una distancia verificada (recogida y recorrido)."))
        .distinct()
    }

    state = state.copy(
      pickupKm = evaluation.pickupKm,
      tripKm = evaluation.tripKm,
      pickupStatus = evaluation.pickupStatus,
      tripStatus = evaluation.tripStatus,
      decision = if (distancesVerified) evaluation.decision else OfferDecision.REVIEW,
      reviewReasons = reasons
    )
    onPublishSnapshot(state)
    return true
  }

  @Synchronized
  fun speakIfNew(utteranceId: String, speak: () -> Unit): Boolean {
    if (utteranceId.isBlank() || state.mode != ScreenMode.DETAIL_MODE ||
      state.offerKey == null || state.lastUtteranceId == utteranceId
    ) return false

    state = state.copy(lastUtteranceId = utteranceId)
    onPublishSnapshot(state)
    speak()
    return true
  }

  @Synchronized
  fun isCurrent(resultEpoch: Long, resultOfferKey: String): Boolean =
    state.mode == ScreenMode.DETAIL_MODE &&
      state.epoch == resultEpoch &&
      state.offerKey == resultOfferKey
}
