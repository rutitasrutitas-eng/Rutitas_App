package mx.edu.uttt.rutitas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class RecurringPortConfigurationTest {
    @Test fun labVariantsKeepBackendRecurringAndMapsOriginsSeparated() {
        val expectedBackendPort = when (BuildConfig.BUILD_TYPE) {
            "labInt05", "labMapsQa" -> 8085
            "labRecurringGet" -> 8086
            "labAzureReads" -> {
                val backend = URI(BuildConfig.BACKEND_BASE_URL)
                assertEquals("https", backend.scheme)
                assertTrue(BuildConfig.BACKEND_BASE_URL.endsWith("/api/v1/"))
                assertEquals(BuildConfig.BACKEND_BASE_URL, BuildConfig.RECURRING_BASE_URL)
                assertEquals(BuildConfig.RECURRING_BASE_URL, BuildConfig.RECURRING_BACKEND_BASE_URL)
                assertTrue(BuildConfig.RECURRING_READS_ENABLED)
                assertFalse(BuildConfig.ENABLE_MAPS_MOCK)
                assertFalse(BuildConfig.DEMO_MODE)
                assertFalse(BuildConfig::class.java.getField("DRIVER_WRITES_ENABLED").getBoolean(null))
                assertFalse(BuildConfig::class.java.getField("RECURRING_WRITES_ENABLED").getBoolean(null))
                return
            }
            // labAzureMapsQa (MAPS-001): todo apunta a Maps QA por HTTPS; sin lecturas recurrentes ni escrituras.
            "labAzureMapsQa" -> {
                val backend = URI(BuildConfig.BACKEND_BASE_URL)
                assertEquals("https", backend.scheme)
                assertTrue(BuildConfig.BACKEND_BASE_URL.endsWith("/api/v1/"))
                assertEquals(BuildConfig.BACKEND_BASE_URL, BuildConfig.RECURRING_BASE_URL)
                assertEquals(BuildConfig.BACKEND_BASE_URL, BuildConfig.MAPS_MOCK_BASE_URL)
                assertFalse(BuildConfig.RECURRING_READS_ENABLED)
                assertFalse(BuildConfig.ENABLE_MAPS_MOCK)
                assertTrue(BuildConfig.MAPS_REAL_ENABLED)
                assertFalse(BuildConfig.DEMO_MODE)
                assertFalse(BuildConfig::class.java.getField("DRIVER_WRITES_ENABLED").getBoolean(null))
                assertFalse(BuildConfig::class.java.getField("RECURRING_WRITES_ENABLED").getBoolean(null))
                return
            }
            // labInt04 (INT04): Backend local 8082 sin lecturas recurrentes ni DEMO.
            "labInt04" -> {
                assertEquals(8082, URI(BuildConfig.BACKEND_BASE_URL).port)
                assertEquals(BuildConfig.BACKEND_BASE_URL, BuildConfig.RECURRING_BASE_URL)
                assertEquals(BuildConfig.RECURRING_BASE_URL, BuildConfig.RECURRING_BACKEND_BASE_URL)
                assertFalse(BuildConfig.RECURRING_READS_ENABLED)
                assertFalse(BuildConfig.DEMO_MODE)
                return
            }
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
