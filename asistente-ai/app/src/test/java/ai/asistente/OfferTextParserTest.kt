package ai.asistente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class OfferTextParserTest {
    @Test
    fun readsColombianFareAndVisibleDistances() {
        val result = OfferTextParser.parse(
            "sinet.startup.inDriver",
            "Oferta $12.500 · Recogida 1,4 km · Viaje 8.2 km",
            now = 123L
        )

        assertNotNull(result)
        assertEquals(12500L, result!!.fareCop)
        assertEquals(listOf(1.4, 8.2), result.distancesKm)
        assertEquals(123L, result.capturedAt)
    }

    @Test
    fun readsFareWrittenWithCopSuffix() {
        val result = OfferTextParser.parse(
            "com.didiglobal.driver",
            "Ganancia 18.000 COP"
        )

        assertNotNull(result)
        assertEquals(18000L, result!!.fareCop)
    }

    @Test
    fun ignoresTextWithoutFareOrDistance() {
        assertNull(OfferTextParser.parse("sinet.startup.inDriver", "Conectado buscando viajes"))
    }
}
