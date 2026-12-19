package com.rutaclara.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferIdentityTest {
  @Test
  fun `same visible offer produces same identity despite case and spacing`() {
    val first = OfferIdentity.fromVisibleContent(
      "sinet.startup.inDriver",
      "Solicitud de viaje · COP 12.000 · 2,1 km recogida · 8 km destino"
    )
    val repeated = OfferIdentity.fromVisibleContent(
      "SINET.STARTUP.INDRIVER",
      "  SOLICITUD DE VIAJE   · COP 12.000 · 2,1 km recogida · 8 km destino "
    )

    assertEquals(first, repeated)
    assertTrue(first!!.startsWith("sinet.startup.indriver|"))
  }

  @Test
  fun `different fare or route produces different identity`() {
    val first = OfferIdentity.fromVisibleContent(
      "sinet.startup.inDriver", "Viaje COP 12.000 · 2 km recogida · 8 km destino"
    )
    val differentFare = OfferIdentity.fromVisibleContent(
      "sinet.startup.inDriver", "Viaje COP 15.000 · 2 km recogida · 8 km destino"
    )
    val differentRoute = OfferIdentity.fromVisibleContent(
      "sinet.startup.inDriver", "Viaje COP 12.000 · 2 km recogida · 10 km destino"
    )

    assertNotEquals(first, differentFare)
    assertNotEquals(first, differentRoute)
  }

  @Test
  fun `different platform does not share identity`() {
    val inDrive = OfferIdentity.fromVisibleContent("sinet.startup.inDriver", "Viaje COP 12.000 · 8 km destino")
    val other = OfferIdentity.fromVisibleContent("com.ubercab.driver", "Viaje COP 12.000 · 8 km destino")

    assertNotEquals(inDrive, other)
  }

  @Test
  fun `empty content has no identity`() {
    assertNull(OfferIdentity.fromVisibleContent("sinet.startup.inDriver", "   "))
    assertNull(OfferIdentity.fromVisibleContent(" ", "Contenido visible de oferta"))
  }
}
