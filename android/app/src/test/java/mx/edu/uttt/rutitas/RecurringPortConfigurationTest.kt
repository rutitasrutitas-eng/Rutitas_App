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
            "debug", "release" -> {
                assertFalse(BuildConfig.RECURRING_READS_ENABLED)
                return
            }
            else -> error("Unsupported variant for recurring port regression.")
        }
        assertEquals(BuildConfig.BUILD_TYPE == "labRecurringGet", BuildConfig.RECURRING_READS_ENABLED)
        assertEquals(expectedBackendPort, URI(BuildConfig.BACKEND_BASE_URL).port)
        assertEquals(8086, URI(BuildConfig.RECURRING_BASE_URL).port)
        assertEquals(BuildConfig.RECURRING_BASE_URL, BuildConfig.RECURRING_BACKEND_BASE_URL)
        assertEquals("http://10.0.2.2:8086/", BuildConfig::class.java.getField("RECURRING_HOST_BASE_URL").get(null) as String)
        assertEquals(8087, URI(BuildConfig.MAPS_MOCK_BASE_URL).port)
        assertFalse(BuildConfig::class.java.getField("DRIVER_WRITES_ENABLED").getBoolean(null))
    }
}
