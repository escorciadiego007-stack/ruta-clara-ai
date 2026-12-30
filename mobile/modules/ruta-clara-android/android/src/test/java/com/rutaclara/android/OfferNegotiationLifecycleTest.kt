package com.rutaclara.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferNegotiationLifecycleTest {
  @Test
  fun newOfferCannotReplaceAnActiveNegotiation() {
    val cycle = OfferNegotiationLifecycle()
    assertTrue(cycle.begin("A", "A|fare|trip"))
    assertFalse(cycle.begin("D", "D|fare|trip"))
    assertEquals("A", cycle.snapshot().offerId)
  }

  @Test
  fun sendingCounterOfferDoesNotReleaseCurrentOffer() {
    val cycle = OfferNegotiationLifecycle()
    cycle.begin("A", "A|fare|trip")
    assertTrue(cycle.dispatchAction("A"))
    assertTrue(cycle.markWaiting("A"))
    assertFalse(cycle.snapshot().mayAdvance)
    assertEquals(OfferNegotiationLifecycle.State.WAITING_RESPONSE, cycle.snapshot().state)
  }

  @Test
  fun actionCanOnlyBeDispatchedOnce() {
    val cycle = OfferNegotiationLifecycle()
    cycle.begin("A", "A|fare|trip")
    assertTrue(cycle.dispatchAction("A"))
    assertFalse(cycle.dispatchAction("A"))
    assertEquals(1, cycle.snapshot().actionCount)
  }

  @Test
  fun onlyExplicitTerminalResponseAllowsNextOffer() {
    val cycle = OfferNegotiationLifecycle()
    cycle.begin("A", "A|fare|trip")
    cycle.dispatchAction("A")
    cycle.markWaiting("A")
    assertTrue(cycle.resolve("A", OfferNegotiationLifecycle.Resolution.DECLINED))
    assertTrue(cycle.snapshot().mayAdvance)
  }

  @Test
  fun unknownResponseRequiresReviewAndKeepsQueueBlocked() {
    val cycle = OfferNegotiationLifecycle()
    cycle.begin("A", "A|fare|trip")
    cycle.dispatchAction("A")
    assertFalse(cycle.resolve("A", null))
    assertFalse(cycle.snapshot().mayAdvance)
    assertEquals(OfferNegotiationLifecycle.State.REVIEW_REQUIRED, cycle.snapshot().state)
    assertTrue(cycle.closeAfterReview("A"))
    assertTrue(cycle.snapshot().mayAdvance)
  }

  @Test
  fun lateResponseFromAnotherOfferIsIgnored() {
    val cycle = OfferNegotiationLifecycle()
    cycle.begin("A", "A|fare|trip")
    cycle.dispatchAction("A")
    assertFalse(cycle.resolve("D", OfferNegotiationLifecycle.Resolution.ACCEPTED))
    assertEquals("A", cycle.snapshot().offerId)
    assertFalse(cycle.snapshot().mayAdvance)
  }

  @Test
  fun verifiedDriverDiscardIsTerminalWithoutWaitingForPassenger() {
    val cycle = OfferNegotiationLifecycle()
    cycle.begin("A", "A|fare|trip")
    assertTrue(cycle.dispatchAction("A"))
    assertTrue(cycle.resolve("A", OfferNegotiationLifecycle.Resolution.DISCARDED_BY_DRIVER))
    assertTrue(cycle.snapshot().mayAdvance)
    assertEquals(OfferNegotiationLifecycle.State.COMPLETED, cycle.snapshot().state)
  }

  @Test
  fun acceptedOfferIsTerminalAndCannotBeDispatchedAgain() {
    val cycle = OfferNegotiationLifecycle()
    cycle.begin("A", "A|fare|trip")
    cycle.dispatchAction("A")
    assertTrue(cycle.resolve("A", OfferNegotiationLifecycle.Resolution.ACCEPTED))
    assertFalse(cycle.dispatchAction("A"))
    assertEquals(OfferNegotiationLifecycle.State.COMPLETED, cycle.snapshot().state)
  }
}
