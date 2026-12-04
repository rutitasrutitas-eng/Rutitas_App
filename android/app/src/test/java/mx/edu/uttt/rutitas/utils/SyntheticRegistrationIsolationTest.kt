package mx.edu.uttt.rutitas.utils

import mx.edu.uttt.rutitas.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyntheticRegistrationIsolationTest {

    @Test
    fun syntheticFlagIsRestrictedToLabInt05() {
        val lab = BuildConfig.BUILD_TYPE == "labInt05"

        assertEquals(
            lab,
            BuildConfig.ALLOW_SYNTHETIC_REGISTRATION
        )

        if (lab) {
            assertFalse(BuildConfig.DEMO_MODE)
            assertEquals(
                "mx.edu.uttt.rutitas.int05",
                BuildConfig.APPLICATION_ID
            )
        } else {
            assertFalse(BuildConfig.ALLOW_SYNTHETIC_REGISTRATION)
        }
    }

    @Test
    fun institutionalEmailRemainsAllowed() {
        assertTrue(
            AppConfig.isInstitutionalEmail("alumno@uttt.edu.mx")
        )

        assertTrue(
            AppConfig.isInstitutionalEmail("alumno@alumni.uaeh.edu.mx")
        )
    }

    @Test
    fun syntheticEmailOnlyAllowedInLab() {
        val expected = BuildConfig.BUILD_TYPE == "labInt05"

        assertEquals(
            expected,
            AppConfig.isInstitutionalEmail("int07@example.test")
        )

        assertEquals(
            expected,
            AppConfig.isInstitutionalEmail("INT07@EXAMPLE.TEST")
        )
    }

    @Test
    fun syntheticLookalikeDomainsAreRejected() {
        val rejected = listOf(
            "int07@fakeexample.test",
            "int07@example.test.evil.com",
            "int07@sub.example.test",
            "int07@example.com",
            "int07@notuttt.edu.mx"
        )

        rejected.forEach {
            assertFalse(
                "Se acepto un dominio inesperado: $it",
                AppConfig.isInstitutionalEmail(it)
            )
        }
    }
}
