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
  fun `solo procesa ofertas nuevas cuando el listado crece`() {
    val selector = IncrementalOfferSelector()
    val firstBatch = selector.nextCandidates(
      listOf(
        ListedOfferCandidate(1, "offer-1", 0.2, DistanceStatus.VERIFIED),
        ListedOfferCandidate(2, "offer-2", 0.5, DistanceStatus.VERIFIED)
      )
    )
    val secondBatch = selector.nextCandidates(
      listOf(
        ListedOfferCandidate(1, "offer-1", 0.2, DistanceStatus.VERIFIED),
        ListedOfferCandidate(2, "offer-2", 0.5, DistanceStatus.VERIFIED),
        ListedOfferCandidate(3, "offer-3", 0.8, DistanceStatus.VERIFIED),
        ListedOfferCandidate(4, "offer-4", 1.1, DistanceStatus.VERIFIED)
      )
    )

    assertEquals(listOf("offer-1", "offer-2"), firstBatch.map { it.offerKey })
    assertEquals(listOf("offer-3", "offer-4"), secondBatch.map { it.offerKey })
  }

  @Test
  fun `reprocesa una oferta cuando cambia su contenido aunque conserve identidad`() {
    val selector = IncrementalOfferSelector()
    val original = ListedOfferCandidate(
      1, "stable-offer-id", 0.4, DistanceStatus.VERIFIED, "fare-18000-trip-5km"
    )
    val changed = original.copy(contentFingerprint = "fare-22000-trip-6km")

    assertEquals(1, selector.nextCandidates(listOf(original)).size)
    assertTrue(selector.nextCandidates(listOf(original)).isEmpty())

    val modifiedBatch = selector.nextCandidates(listOf(changed))
    assertEquals(1, modifiedBatch.size)
    assertEquals("stable-offer-id", modifiedBatch.single().offerKey)
    assertEquals("fare-22000-trip-6km", modifiedBatch.single().contentFingerprint)
  }

  @Test
  fun `no inicia otra oferta mientras gestiona una seleccionada`() {
    val selector = IncrementalOfferSelector()
    val candidates = selector.nextCandidates(
      listOf(ListedOfferCandidate(1, "offer-1", 0.2, DistanceStatus.VERIFIED))
    )

    assertTrue(selector.select(candidates.first()))
    assertTrue(selector.isManagingOffer())
    assertTrue(selector.nextCandidates(
      listOf(ListedOfferCandidate(2, "offer-2", 0.5, DistanceStatus.VERIFIED))
    ).isEmpty())

    selector.finishSelectedOffer()
    assertEquals(listOf("offer-2"), selector.nextCandidates(
      listOf(ListedOfferCandidate(2, "offer-2", 0.5, DistanceStatus.VERIFIED))
    ).map { it.offerKey })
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
