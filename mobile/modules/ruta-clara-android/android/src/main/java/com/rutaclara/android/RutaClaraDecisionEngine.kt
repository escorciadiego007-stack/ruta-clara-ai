package com.rutaclara.android

import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

/** Política económica individual del conductor. */
internal data class RutaClaraPolicy(
  val minimumPerKm: Double,
  val fuelPrice: Double,
  val kmPerLiter: Double,
  val maintenancePerKm: Double,
  val otherCostsPerKm: Double,
  val targetNetPerHour: Double,
  val maxPickupDistanceKm: Double
)

/** Resultado normalizado que el cerebro entrega al cuerpo DE. */
internal data class RutaClaraEvaluation(
  val totalKm: Double,
  val grossPerKm: Double,
  val costPerKm: Double,
  val estimatedNet: Double,
  val netPerHour: Double,
  val decision: String,
  val reason: String,
  val suggestedAmount: Long
)

/**
 * Cerebro económico de RUTA CLARA.
 * No toca la interfaz: solo calcula y devuelve una decisión explicable.
 */
internal object RutaClaraDecisionEngine {
  fun evaluate(
    fare: Long,
    tripKm: Double,
    pickupKm: Double?,
    minutes: Int,
    policy: RutaClaraPolicy
  ): RutaClaraEvaluation {
    val safeTripKm = tripKm.coerceAtLeast(0.0)
    val safePickupKm = pickupKm?.coerceAtLeast(0.0)
    val totalKm = safeTripKm + (safePickupKm ?: 0.0)
    val safeKmPerLiter = policy.kmPerLiter.coerceAtLeast(0.1)
    val costPerKm = policy.fuelPrice / safeKmPerLiter +
      policy.maintenancePerKm + policy.otherCostsPerKm
    val grossPerKm = if (totalKm > 0.0) fare / totalKm else 0.0
    val estimatedNet = fare - costPerKm * totalKm
    val netPerHour = if (minutes > 0) estimatedNet / (minutes / 60.0) else 0.0
    val decision = when {
      totalKm <= 0.0 -> "REVISAR"
      safePickupKm == null -> "REVISAR"
      safePickupKm > policy.maxPickupDistanceKm.coerceAtLeast(0.0) -> "RECHAZAR"
      grossPerKm < policy.minimumPerKm || estimatedNet <= 0.0 -> "RECHAZAR"
      minutes <= 0 -> "REVISAR"
      netPerHour >= policy.targetNetPerHour -> "ACEPTAR"
      else -> "REVISAR"
    }
    val reason = when (decision) {
      "ACEPTAR" -> "La tarifa por kilómetro total y la ganancia estimada superan tus límites."
      "REVISAR" -> if (safePickupKm == null) {
        "Evaluación provisional: no se detectó la distancia de recogida; no se ejecutará ninguna acción automática."
      } else if (totalKm <= 0.0) {
        "La distancia total no es válida. ESPERAR / CONFIRMAR."
      } else if (minutes <= 0) {
        "No pude confirmar la duración del viaje. ESPERAR / CONFIRMAR."
      } else {
        "La oferta no supera con claridad tus límites. ESPERAR / CONFIRMAR."
      }
      "RECHAZAR" -> if (safePickupKm != null && safePickupKm > policy.maxPickupDistanceKm) {
        "La recogida está a %.1f km y supera tu máximo de %.1f km.".format(
          Locale("es", "CO"), safePickupKm, policy.maxPickupDistanceKm
        )
      } else {
        "La tarifa o la ganancia neta estimada están por debajo de tus límites."
      }
      else -> "Faltan datos o la oferta no supera con claridad tus límites."
    }
    val requiredPerKm = max(
      policy.minimumPerKm,
      costPerKm + if (minutes > 0 && totalKm > 0.0) {
        policy.targetNetPerHour * (minutes / 60.0) / totalKm
      } else {
        policy.minimumPerKm
      }
    )
    val suggestedAmount = if (totalKm > 0.0) {
      ceil(requiredPerKm * totalKm / 1000.0).toLong() * 1000L
    } else 0L
    return RutaClaraEvaluation(
      totalKm, grossPerKm, costPerKm, estimatedNet, netPerHour,
      decision, reason, suggestedAmount
    )
  }
}
