package mx.edu.uttt.rutitas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.net.URI

class RecurringPortConfigurationTest {
    @Test fun labVariantsKeepBackendRecurringAndMapsOriginsSeparated() {
        val expectedBackendPort = when (BuildConfig.BUILD_TYPE) {
            "labInt05", "labMapsQa" -> 8085
            "labRecurringGet" -> 8086
            else -> error("Run this regression only for labInt05/labMapsQa/labRecurringGet variants.")
        }
        assertEquals(expectedBackendPort, URI(BuildConfig.BACKEND_BASE_URL).port)
        assertEquals(8086, URI(BuildConfig.RECURRING_BASE_URL).port)
        assertEquals(BuildConfig.RECURRING_BASE_URL, BuildConfig.RECURRING_BACKEND_BASE_URL)
        assertEquals("http://10.0.2.2:8086/", BuildConfig.RECURRING_HOST_BASE_URL)
        assertEquals(8087, URI(BuildConfig.MAPS_MOCK_BASE_URL).port)
        assertFalse(BuildConfig.DRIVER_WRITES_ENABLED)
    }
}
