package com.rutaclara.android

import kotlin.math.ceil
import kotlin.math.max

/**
 * Cálculo determinista del precio objetivo para una oferta individual.
 * La tarifa por kilómetro se aplica a todos los kilómetros conducidos:
 * recogida + recorrido con el pasajero.
 */
internal object OfferPricingPolicy {
  enum class Decision { ACCEPT, NEGOTIATE, REJECT, REVIEW }

  data class Result(
    val targetPrice: Double,
    val suggestedAmount: Long,
    val decision: Decision
  )

  fun evaluate(
    fare: Long,
    pickupKm: Double?,
    tripKm: Double,
    pricePerKm: Double,
    minimumFare: Double,
    maxPickupKm: Double
  ): Result {
    if (
      fare <= 0L ||
      pickupKm == null || !pickupKm.isFinite() || pickupKm < 0.0 ||
      !tripKm.isFinite() || tripKm <= 0.0 ||
      !pricePerKm.isFinite() || pricePerKm <= 0.0 ||
      !minimumFare.isFinite() || minimumFare < 0.0 ||
      !maxPickupKm.isFinite() || maxPickupKm < 0.0
    ) {
      return Result(0.0, 0L, Decision.REVIEW)
    }

    val target = max((pickupKm + tripKm) * pricePerKm, minimumFare)
    val customAmount = (ceil(target / 100.0) * 100.0).toLong()
    val decision = when {
      pickupKm > maxPickupKm -> Decision.REJECT
      fare.toDouble() >= target -> Decision.ACCEPT
      else -> Decision.NEGOTIATE
    }
    return Result(target, customAmount, decision)
  }
}
