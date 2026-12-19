package com.rutaclara.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RutaClaraStateMachineTest {
  @Test
  fun `josue listado maria descarta resultado tardio de josue`() {
    val machine = RutaClaraStateMachine()
    val josue = machine.onScreenDetected(
      ScreenMode.DETAIL_MODE, "detail:josue:11200:1.0:6.9", "josue|11200|1.0|6.9"
    )
    val list = machine.onScreenDetected(ScreenMode.LIST_MODE, "list:3-offers", queueCount = 3)
    val maria = machine.onScreenDetected(
      ScreenMode.DETAIL_MODE, "detail:maria:6100:1.0:4.4", "maria|6100|1.0|4.4"
    )

    assertTrue(list.epoch > josue.epoch)
    assertEquals(3, list.queueCount)
    assertEquals(0, maria.queueCount)
    assertEquals("maria|6100|1.0|4.4", maria.offerKey)
    assertFalse(machine.onAsyncEvaluationResult(
      josue.epoch,
      josue.offerKey!!,
      verifiedEvaluation()
    ))
    assertEquals("maria|6100|1.0|4.4", machine.state.offerKey)
    assertEquals(OfferDecision.REVIEW, machine.state.decision)
  }

  @Test
  fun `distancia faltante o no verificada fuerza revisar`() {
    val machine = RutaClaraStateMachine()
    val detail = machine.onScreenDetected(ScreenMode.DETAIL_MODE, "detail:one", "offer-one")

    val accepted = machine.onAsyncEvaluationResult(
      detail.epoch,
      "offer-one",
      OfferEvaluation(
        pickupKm = null,
        tripKm = 6.9,
        pickupStatus = DistanceStatus.MISSING,
        tripStatus = DistanceStatus.VERIFIED,
        decision = OfferDecision.ACCEPT
      )
    )

    assertTrue(accepted)
    assertEquals(OfferDecision.REVIEW, machine.state.decision)
    assertTrue(machine.state.reviewReasons.isNotEmpty())
  }

  @Test
  fun `misma oferta en detalle no reinicia epoch ni repite voz`() {
    var spoken = 0
    var stopped = 0
    val machine = RutaClaraStateMachine(onStopTts = { stopped++ })
    val first = machine.onScreenDetected(ScreenMode.DETAIL_MODE, "detail:one", "offer-one")
    val repeated = machine.onScreenDetected(ScreenMode.DETAIL_MODE, "detail:one", "offer-one")

    assertEquals(first.epoch, repeated.epoch)
    assertEquals(1, stopped)
    assertTrue(machine.speakIfNew("epoch-1-offer-one-review", { spoken++ }))
    assertFalse(machine.speakIfNew("epoch-1-offer-one-review", { spoken++ }))
    assertEquals(1, spoken)
  }

  @Test
  fun `pantalla desconocida limpia oferta y cola y bloquea resultados`() {
    val machine = RutaClaraStateMachine()
    val detail = machine.onScreenDetected(ScreenMode.DETAIL_MODE, "detail:one", "offer-one")
    machine.onScreenDetected(ScreenMode.UNKNOWN_MODE, "unknown:overlay")

    assertEquals(ScreenMode.UNKNOWN_MODE, machine.state.mode)
    assertEquals(null, machine.state.offerKey)
    assertEquals(0, machine.state.queueCount)
    assertFalse(machine.isCurrent(detail.epoch, "offer-one"))
    assertFalse(machine.onAsyncEvaluationResult(detail.epoch, "offer-one", verifiedEvaluation()))
  }

  private fun verifiedEvaluation() = OfferEvaluation(
    pickupKm = 1.0,
    tripKm = 6.9,
    pickupStatus = DistanceStatus.VERIFIED,
    tripStatus = DistanceStatus.VERIFIED,
    decision = OfferDecision.ACCEPT
  )
}
