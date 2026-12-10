package mx.edu.uttt.rutitas.maps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class MapsRetryAfterTest {

    private val now = Instant.parse("2026-12-08T12:00:00Z")

    @Test
    fun readsSecondsAndHttpDate() {
        assertEquals(45L, MapsRetryAfter.seconds(" 45 ", now))
        assertEquals(90L, MapsRetryAfter.seconds("Tue, 08 Dec 2026 12:01:30 GMT", now))
    }

    @Test
    fun boundsExtremeValuesAndIgnoresInvalidOnes() {
        assertEquals(1L, MapsRetryAfter.seconds("0", now))
        assertEquals(1L, MapsRetryAfter.seconds("Tue, 08 Dec 2026 11:00:00 GMT", now))
        assertEquals(86_400L, MapsRetryAfter.seconds("99999999999999999999999", now))
        assertNull(MapsRetryAfter.seconds(null, now))
        assertNull(MapsRetryAfter.seconds("-5", now))
        assertNull(MapsRetryAfter.seconds("pronto", now))
    }
}
