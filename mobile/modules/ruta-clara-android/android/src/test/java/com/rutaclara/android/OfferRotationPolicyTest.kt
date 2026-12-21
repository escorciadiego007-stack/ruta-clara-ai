package com.rutaclara.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OfferRotationPolicyTest {
  @Test
  fun rejectsFirstAndMovesToSecondThenThird() {
    val policy = OfferRotationPolicy()
    val first = OfferRotationPolicy.Candidate("A", 0.4, 1)
    val second = OfferRotationPolicy.Candidate("B", 0.8, 2)
    val third = OfferRotationPolicy.Candidate("C", 1.2, 3)

    assertEquals("A", policy.updateVisibleOffers(listOf(third, second, first))?.id)
    assertEquals("B", policy.complete("A", OfferRotationPolicy.Outcome.PASSENGER_DECLINED)?.id)
    assertEquals("C", policy.complete("B", OfferRotationPolicy.Outcome.OFFER_EXPIRED)?.id)
  }

  @Test
  fun ignoresLateResultForAnotherOffer() {
    val policy = OfferRotationPolicy()
    policy.updateVisibleOffers(listOf(
      OfferRotationPolicy.Candidate("A", 0.4, 1),
      OfferRotationPolicy.Candidate("B", 0.8, 2)
    ))

    assertEquals("A", policy.complete("B", OfferRotationPolicy.Outcome.PASSENGER_DECLINED)?.id)
    assertEquals("A", policy.current()?.id)
  }

  @Test
  fun acceptedPassengerEndsCurrentCycle() {
    val policy = OfferRotationPolicy()
    policy.updateVisibleOffers(listOf(OfferRotationPolicy.Candidate("A", 0.4, 1)))

    assertNull(policy.complete("A", OfferRotationPolicy.Outcome.PASSENGER_ACCEPTED))
    assertNull(policy.current())
  }

  @Test
  fun newlyVisibleCloserOfferGetsPriority() {
    val policy = OfferRotationPolicy()
    policy.updateVisibleOffers(listOf(OfferRotationPolicy.Candidate("B", 0.8, 2)))

    assertEquals("A", policy.updateVisibleOffers(listOf(
      OfferRotationPolicy.Candidate("B", 0.8, 2),
      OfferRotationPolicy.Candidate("A", 0.3, 3)
    ))?.id)
  }
}
