package com.rutaclara.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RutaClaraDecisionEngineTest {
  private val policy = RutaClaraPolicy(
    minimumPerKm = 2500.0,
    fuelPrice = 15000.0,
    kmPerLiter = 35.0,
    maintenancePerKm = 350.0,
    otherCostsPerKm = 100.0,
    targetNetPerHour = 18000.0,
    maxPickupDistanceKm = 5.0
  )

  @Test
  fun missingPickupNeverAuthorizesAutomaticAcceptance() {
    val result = RutaClaraDecisionEngine.evaluate(
      fare = 30000L, tripKm = 5.0, pickupKm = null, minutes = 20, policy = policy
    )
    assertEquals("REVISAR", result.decision)
    assertTrue(result.reason.contains("no se detectó la distancia de recogida"))
  }

  @Test
  fun profitableOfferIsAcceptedWhenAllInputsAreKnown() {
    val result = RutaClaraDecisionEngine.evaluate(
      fare = 30000L, tripKm = 5.0, pickupKm = 1.0, minutes = 20, policy = policy
    )
    assertEquals("ACEPTAR", result.decision)
    assertEquals(6.0, result.totalKm, 0.001)
    assertTrue(result.estimatedNet > 0.0)
  }

  @Test
  fun pickupBeyondDriverLimitIsRejected() {
    val result = RutaClaraDecisionEngine.evaluate(
      fare = 30000L, tripKm = 5.0, pickupKm = 6.0, minutes = 20, policy = policy
    )
    assertEquals("RECHAZAR", result.decision)
    assertTrue(result.reason.contains("supera tu máximo"))
  }

  @Test
  fun lowHourlyNetRequiresReview() {
    val result = RutaClaraDecisionEngine.evaluate(
      fare = 16000L, tripKm = 5.0, pickupKm = 1.0, minutes = 60, policy = policy
    )
    assertEquals("REVISAR", result.decision)
  }

  @Test
  fun suggestedAmountIsRoundedUpToThousandPesos() {
    val result = RutaClaraDecisionEngine.evaluate(
      fare = 30000L, tripKm = 5.0, pickupKm = 1.0, minutes = 20, policy = policy
    )
    assertEquals(0L, result.suggestedAmount % 1000L)
  }
}
