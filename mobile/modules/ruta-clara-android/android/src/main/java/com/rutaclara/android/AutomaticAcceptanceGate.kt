package com.rutaclara.android

/**
 * Puerta de seguridad para aceptación automática.
 *
 * Esta política no pulsa controles por sí sola. Solo autoriza al servicio a
 * considerar el clic cuando la oferta individual sigue vigente y todos los
 * datos/controles críticos están verificados en la pantalla actual.
 */
data class AutomaticAcceptanceContext(
  val enabled: Boolean,
  val mode: ScreenMode,
  val currentEpoch: Long,
  val evaluatedEpoch: Long,
  val currentOfferKey: String?,
  val selectedOfferKey: String?,
  val packageName: String,
  val decision: OfferDecision,
  val pickupKm: Double?,
  val tripKm: Double?,
  val pickupStatus: DistanceStatus,
  val tripStatus: DistanceStatus,
  val analyzedAtMillis: Long,
  val acceptControlCount: Int
)

object AutomaticAcceptanceGate {
  const val MAX_ANALYSIS_AGE_MILLIS = 30_000L
  private const val INDRIVE_PACKAGE = "sinet.startup.inDriver"

  /**
   * Requiere autorización explícita, identidad/época actuales, distancias
   * verificadas, decisión ACCEPT y exactamente un botón Aceptar visible.
   * Cualquier ambigüedad devuelve false (fail closed).
   */
  fun canAccept(context: AutomaticAcceptanceContext, nowMillis: Long): Boolean {
    val analysisAge = nowMillis - context.analyzedAtMillis
    return context.enabled &&
      context.mode == ScreenMode.DETAIL_MODE &&
      context.currentEpoch == context.evaluatedEpoch &&
      !context.currentOfferKey.isNullOrBlank() &&
      context.currentOfferKey == context.selectedOfferKey &&
      context.packageName == INDRIVE_PACKAGE &&
      context.decision == OfferDecision.ACCEPT &&
      context.pickupStatus == DistanceStatus.VERIFIED &&
      context.tripStatus == DistanceStatus.VERIFIED &&
      (context.pickupKm ?: 0.0) > 0.0 &&
      (context.tripKm ?: 0.0) > 0.0 &&
      analysisAge in 0..MAX_ANALYSIS_AGE_MILLIS &&
      context.acceptControlCount == 1
  }
}
