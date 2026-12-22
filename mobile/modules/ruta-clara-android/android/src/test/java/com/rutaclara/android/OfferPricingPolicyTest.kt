package com.rutaclara.android

import org.junit.Assert.assertEquals
import org.junit.Test

class OfferPricingPolicyTest {
  @Test
  fun calculatesTargetFromPickupAndPassengerTrip() {
    val result = OfferPricingPolicy.evaluate(
      fare = 17000,
      pickupKm = 0.2,
      tripKm = 6.9,
      pricePerKm = 2500.0,
      minimumFare = 4000.0,
      maxPickupKm = 5.0
    )

    assertEquals(17750.0, result.targetPrice, 0.001)
    assertEquals(17800L, result.suggestedAmount)
    assertEquals(OfferPricingPolicy.Decision.NEGOTIATE, result.decision)
  }

  @Test
  fun acceptsFareAtOrAboveUnroundedTarget() {
    val result = OfferPricingPolicy.evaluate(
      fare = 17750,
      pickupKm = 0.2,
      tripKm = 6.9,
      pricePerKm = 2500.0,
      minimumFare = 4000.0,
      maxPickupKm = 5.0
    )

    assertEquals(OfferPricingPolicy.Decision.ACCEPT, result.decision)
  }

  @Test
  fun rejectsPickupBeyondConfiguredMaximum() {
    val result = OfferPricingPolicy.evaluate(
      fare = 30000,
      pickupKm = 5.1,
      tripKm = 4.0,
      pricePerKm = 2500.0,
      minimumFare = 4000.0,
      maxPickupKm = 5.0
    )

    assertEquals(OfferPricingPolicy.Decision.REJECT, result.decision)
  }

  @Test
  fun roundsCustomAmountUpToTheNextHundred() {
    val result = OfferPricingPolicy.evaluate(
      fare = 7000,
      pickupKm = 0.0,
      tripKm = 3.02,
      pricePerKm = 2500.0,
      minimumFare = 4000.0,
      maxPickupKm = 5.0
    )

    assertEquals(7550.0, result.targetPrice, 0.001)
    assertEquals(7600L, result.suggestedAmount)
  }

  @Test
  fun missingPickupDistanceRequiresReview() {
    val result = OfferPricingPolicy.evaluate(
      fare = 12000,
      pickupKm = null,
      tripKm = 4.0,
      pricePerKm = 2500.0,
      minimumFare = 4000.0,
      maxPickupKm = 5.0
    )

    assertEquals(OfferPricingPolicy.Decision.REVIEW, result.decision)
    assertEquals(0L, result.suggestedAmount)
  }
}
