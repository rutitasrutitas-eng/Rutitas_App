package mx.edu.uttt.rutitas.network

import mx.edu.uttt.rutitas.data.PendingBackendBookingIntent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ANDROID-071.23, hallazgo 7 de movil-revisor-seguridad: los DTO con contrasenas,
 * tokens o claves de idempotencia no deben mostrarlos al imprimirse en un log o error.
 */
class SensitiveDtoRedactionTest {

    private fun assertRedacted(value: Any, vararg secrets: String) {
        val text = value.toString()
        assertTrue(text, text.contains("[redacted]"))
        secrets.forEach { assertFalse("Fuga '$it' en $text", text.contains(it)) }
    }

    @Test fun credentialsAndTokensAreRedacted() {
        val user = BackendUserDto("u1", "u1@example.invalid", "Sintetico", null, "USER", "2026-12-09T00:00:00Z")
        assertRedacted(RegisterRequestDto("u1@example.invalid", "clave-sintetica-1", "Sintetico"), "clave-sintetica-1")
        assertRedacted(LoginRequestDto("u1@example.invalid", "clave-sintetica-2"), "clave-sintetica-2")
        assertRedacted(LoginResponseDto("jwt-sintetico", "Bearer", 3600, user), "jwt-sintetico")
        assertRedacted(LoginRequest("u1@example.invalid", "clave-sintetica-3"), "clave-sintetica-3")
        assertRedacted(LoginResponse("token-sintetico", "Sintetico", "u1@example.invalid"), "token-sintetico")
    }

    @Test fun idempotencyKeysAndBookingBodiesAreRedacted() {
        assertRedacted(
            BackendIdempotencyIssueResultDto("intent-1", "idem-key-sintetica", "2026-12-09T00:00:00Z", "2026-12-09T00:10:00Z"),
            "idem-key-sintetica"
        )
        val pending = PendingBackendBookingIntent(
            accountId = "acct-sintetica",
            environment = "testing",
            intentId = "intent-1",
            operation = "CREATE",
            resourceId = "trip-1",
            fingerprint = "huella-sintetica",
            bodyJson = """{"pickupPointId":"p1"}""",
            idempotencyKey = "idem-key-2",
            state = "PENDING"
        )
        assertRedacted(pending, "idem-key-2", "pickupPointId", "acct-sintetica", "huella-sintetica")
    }
}
