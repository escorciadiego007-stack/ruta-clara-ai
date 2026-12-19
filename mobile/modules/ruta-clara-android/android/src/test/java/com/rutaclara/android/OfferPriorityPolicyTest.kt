package com.rutaclara.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferPriorityPolicyTest {
  @Test
  fun `mantiene prioridad vertical de arriba hacia abajo`() {
    val result = OfferPriorityPolicy.prioritize(
      listOf(
        ListedOfferCandidate(3, "offer-3", 2.1, DistanceStatus.VERIFIED),
        ListedOfferCandidate(1, "offer-1", 0.3, DistanceStatus.VERIFIED),
        ListedOfferCandidate(2, "offer-2", 0.8, DistanceStatus.VERIFIED)
      ),
      setOf(1, 2, 3)
    )

    assertEquals(listOf("offer-1", "offer-2", "offer-3"), result.map { it.offerKey })
    assertEquals(listOf(1, 2, 3), result.map { it.position })
  }

  @Test
  fun `respeta posiciones habilitadas por el conductor`() {
    val result = OfferPriorityPolicy.prioritize(
      (1..5).map {
        ListedOfferCandidate(it, "offer-$it", it / 10.0, DistanceStatus.VERIFIED)
      },
      setOf(1, 3, 5)
    )

    assertEquals(listOf(1, 3, 5), result.map { it.position })
  }

  @Test
  fun `no duplica identidad y conserva la primera aparicion vertical`() {
    val result = OfferPriorityPolicy.prioritize(
      listOf(
        ListedOfferCandidate(1, "same-offer", 0.2, DistanceStatus.VERIFIED),
        ListedOfferCandidate(2, "same-offer", 0.4, DistanceStatus.VERIFIED),
        ListedOfferCandidate(3, "other-offer", null, DistanceStatus.MISSING)
      ),
      setOf(1, 2, 3)
    )

    assertEquals(listOf("same-offer", "other-offer"), result.map { it.offerKey })
    assertEquals(1, result.first().position)
    assertEquals(DistanceStatus.MISSING, result.last().pickupStatus)
    assertTrue(result.last().pickupKm == null)
  }

  @Test
  fun `selecciona una sola oferta elegible en prioridad vertical`() {
    val prioritized = OfferPriorityPolicy.prioritize(
      listOf(
        ListedOfferCandidate(1, "first", 0.2, DistanceStatus.VERIFIED),
        ListedOfferCandidate(2, "second", 0.5, DistanceStatus.VERIFIED),
        ListedOfferCandidate(3, "third", 0.8, DistanceStatus.VERIFIED)
      ),
      setOf(1, 2, 3)
    )

    val selected = OfferPriorityPolicy.selectSingleOffer(prioritized) {
      it.offerKey == "second" || it.offerKey == "third"
    }

    assertEquals("second", selected?.offerKey)
    assertEquals(2, selected?.position)
  }

  @Test
  fun `si ninguna oferta cumple Mi ruta no selecciona ninguna`() {
    val prioritized = OfferPriorityPolicy.prioritize(
      listOf(ListedOfferCandidate(1, "first", 0.2, DistanceStatus.VERIFIED)),
      setOf(1)
    )

    assertEquals(null, OfferPriorityPolicy.selectSingleOffer(prioritized) { false })
  }

  @Test
  fun `distancia no verificada permanece para revision y no cambia ranking`() {
    val result = OfferPriorityPolicy.prioritize(
      listOf(
        ListedOfferCandidate(1, "first", null, DistanceStatus.MISSING),
        ListedOfferCandidate(2, "second", 0.1, DistanceStatus.VERIFIED)
      ),
      setOf(1, 2)
    )

    assertEquals(listOf("first", "second"), result.map { it.offerKey })
    assertEquals(DistanceStatus.MISSING, result.first().pickupStatus)
  }
}
