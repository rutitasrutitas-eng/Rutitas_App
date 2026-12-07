package mx.edu.uttt.rutitas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RecurringPortConfigurationTest {
    @Test fun labInt05UsesConfiguredBackendAndRecurringPortsAndKeepsDriverWritesLocked() {
        assertEquals("http://10.0.2.2:8085/api/v1/", BuildConfig.BACKEND_BASE_URL)
        assertEquals("http://10.0.2.2:8086/api/v1/", BuildConfig.RECURRING_BASE_URL)
        assertEquals("http://10.0.2.2:8086/", BuildConfig.RECURRING_HOST_BASE_URL)
        assertFalse(BuildConfig.DRIVER_WRITES_ENABLED)
    }
}
