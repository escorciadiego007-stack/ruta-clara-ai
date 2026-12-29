package com.rutaclara.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferRotationPolicyTest {
  private fun offer(id: String, km: Double, seen: Long = 1L) =
    OfferRotationPolicy.Candidate(id, km, seen)

  @Test
  fun choosesNearestPickupRegardlessOfVisualOrder() {
    val policy = OfferRotationPolicy()
    assertEquals("D", policy.updateVisibleOffers(listOf(
      offer("A", 1.0), offer("B", 10.0), offer("C", 20.0), offer("D", 0.5)
    ))?.id)
  }

  @Test
  fun newlyArrivedCloserOfferBecomesNextPriority() {
    val policy = OfferRotationPolicy()
    policy.updateVisibleOffers(listOf(offer("B", 10.0), offer("C", 20.0)))
    assertEquals("A", policy.updateVisibleOffers(listOf(
      offer("B", 10.0), offer("C", 20.0), offer("A", 0.5, 2L)
    ))?.id)
  }

  @Test
  fun newCloserOfferDoesNotInterruptOfferAlreadyOpened() {
    val policy = OfferRotationPolicy()
    policy.updateVisibleOffers(listOf(offer("B", 10.0), offer("C", 20.0)))
    assertTrue(policy.markStarted("B"))

    assertEquals("B", policy.updateVisibleOffers(listOf(
      offer("B", 10.0), offer("C", 20.0), offer("A", 0.5, 2L)
    ))?.id)
    assertTrue(policy.isProcessing())

    assertEquals("A", policy.complete("B", OfferRotationPolicy.Outcome.PASSENGER_DECLINED)?.id)
  }

  @Test
  fun doesNotStartTwoOffersAtOnce() {
    val policy = OfferRotationPolicy()
    policy.updateVisibleOffers(listOf(offer("A", 1.0), offer("B", 2.0)))
    assertTrue(policy.markStarted("A"))
    assertFalse(policy.markStarted("B"))
  }

  @Test
  fun ignoresLateResultForDifferentOffer() {
    val policy = OfferRotationPolicy()
    policy.updateVisibleOffers(listOf(offer("A", 1.0), offer("B", 2.0)))
    policy.markStarted("A")

    assertEquals("A", policy.complete("B", OfferRotationPolicy.Outcome.PASSENGER_DECLINED)?.id)
    assertTrue(policy.isProcessing())
  }

  @Test
  fun failedActionCanRetryOnceButCannotBlockQueueForever() {
    val policy = OfferRotationPolicy()
    policy.updateVisibleOffers(listOf(offer("A", 1.0), offer("B", 2.0)))

    assertTrue(policy.markStarted("A"))
    assertEquals("A", policy.complete("A", OfferRotationPolicy.Outcome.ACTION_FAILED)?.id)
    assertTrue(policy.markStarted("A"))
    assertEquals("B", policy.complete("A", OfferRotationPolicy.Outcome.ACTION_FAILED)?.id)
  }

  @Test
  fun acceptedOfferEndsCurrentCycle() {
    val policy = OfferRotationPolicy()
    policy.updateVisibleOffers(listOf(offer("A", 1.0), offer("B", 2.0)))
    policy.markStarted("A")

    assertNull(policy.complete("A", OfferRotationPolicy.Outcome.PASSENGER_ACCEPTED))
    assertNull(policy.current())
  }

  @Test
  fun removesOffersNoLongerVisibleBeforeStartingThem() {
    val policy = OfferRotationPolicy()
    policy.updateVisibleOffers(listOf(offer("A", 1.0), offer("B", 2.0)))

    assertEquals("B", policy.updateVisibleOffers(listOf(offer("B", 2.0)))?.id)
  }
}
