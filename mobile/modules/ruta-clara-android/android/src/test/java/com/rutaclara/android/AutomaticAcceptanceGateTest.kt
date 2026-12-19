package com.rutaclara.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticAcceptanceGateTest {
  @Test
  fun `autoriza solo oferta actual con datos verificados y boton unico`() {
    assertTrue(AutomaticAcceptanceGate.canAccept(validContext(), now))
  }

  @Test
  fun `no acepta si el conductor no activo aceptacion automatica`() {
    assertFalse(AutomaticAcceptanceGate.canAccept(validContext().copy(enabled = false), now))
  }

  @Test
  fun `no acepta resultado de una epoca u oferta anterior`() {
    assertFalse(AutomaticAcceptanceGate.canAccept(validContext().copy(evaluatedEpoch = 6), now))
    assertFalse(AutomaticAcceptanceGate.canAccept(validContext().copy(selectedOfferKey = "other"), now))
  }

  @Test
  fun `no acepta distancias faltantes ni decision revisar`() {
    assertFalse(AutomaticAcceptanceGate.canAccept(
      validContext().copy(pickupKm = null, pickupStatus = DistanceStatus.MISSING), now
    ))
    assertFalse(AutomaticAcceptanceGate.canAccept(
      validContext().copy(decision = OfferDecision.REVIEW), now
    ))
  }

  @Test
  fun `no acepta si el analisis esta vencido o es futuro`() {
    assertFalse(AutomaticAcceptanceGate.canAccept(
      validContext().copy(analyzedAtMillis = now - AutomaticAcceptanceGate.MAX_ANALYSIS_AGE_MILLIS - 1), now
    ))
    assertFalse(AutomaticAcceptanceGate.canAccept(
      validContext().copy(analyzedAtMillis = now + 1), now
    ))
  }

  @Test
  fun `no acepta con botones ambiguos o en otra aplicacion`() {
    assertFalse(AutomaticAcceptanceGate.canAccept(validContext().copy(acceptControlCount = 0), now))
    assertFalse(AutomaticAcceptanceGate.canAccept(validContext().copy(acceptControlCount = 2), now))
    assertFalse(AutomaticAcceptanceGate.canAccept(validContext().copy(packageName = "com.ubercab.driver"), now))
  }

  @Test
  fun `no acepta fuera de detalle ni sin identidad individual`() {
    assertFalse(AutomaticAcceptanceGate.canAccept(validContext().copy(mode = ScreenMode.LIST_MODE), now))
    assertFalse(AutomaticAcceptanceGate.canAccept(validContext().copy(currentOfferKey = null), now))
  }

  private fun validContext() = AutomaticAcceptanceContext(
    enabled = true,
    mode = ScreenMode.DETAIL_MODE,
    currentEpoch = 7,
    evaluatedEpoch = 7,
    currentOfferKey = "offer-123",
    selectedOfferKey = "offer-123",
    packageName = "sinet.startup.inDriver",
    decision = OfferDecision.ACCEPT,
    pickupKm = 1.2,
    tripKm = 5.4,
    pickupStatus = DistanceStatus.VERIFIED,
    tripStatus = DistanceStatus.VERIFIED,
    analyzedAtMillis = now - 1_000,
    acceptControlCount = 1
  )

  private companion object {
    const val now = 1_000_000L
  }
}
