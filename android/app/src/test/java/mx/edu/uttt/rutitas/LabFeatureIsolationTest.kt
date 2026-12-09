package mx.edu.uttt.rutitas

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class LabFeatureIsolationTest {

    @Test
    fun mapsMockOnlyEnabledInApprovedLabBuildTypes() {
        val expected = BuildConfig.BUILD_TYPE in
            setOf("labInt05", "labMapsQa")

        assertEquals(
            "Maps Mock no debe habilitarse fuera de sus laboratorios",
            expected,
            BuildConfig.ENABLE_MAPS_MOCK
        )
    }

    @Test
    fun recurringReadsOnlyEnabledInRecurringLab() {
        val expected = BuildConfig.BUILD_TYPE in
            setOf("labRecurringGet", "labAzureReads")

        assertEquals(
            "Las lecturas recurrentes solo deben habilitarse en labRecurringGet y labAzureReads",
            expected,
            BuildConfig.RECURRING_READS_ENABLED
        )
    }

    @Test
    fun demoModeCannotEnableExperimentalReadsOrMaps() {
        if (BuildConfig.DEMO_MODE) {
            assertFalse(BuildConfig.ENABLE_MAPS_MOCK)
            assertFalse(BuildConfig.RECURRING_READS_ENABLED)
        }

        assertFalse(
            "Maps Mock y lecturas recurrentes no deben habilitarse juntos",
            BuildConfig.ENABLE_MAPS_MOCK &&
                BuildConfig.RECURRING_READS_ENABLED
        )
    }
}