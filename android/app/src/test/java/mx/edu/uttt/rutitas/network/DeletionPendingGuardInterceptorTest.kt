package mx.edu.uttt.rutitas.network

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * DELETE-001 opcion A (laboratorio): con una eliminacion por confirmar de la cuenta actual,
 * solo sale el DELETE /users/me confirmado (y login/registro). Lo bloqueado nunca llega a la red.
 */
class DeletionPendingGuardInterceptorTest {

    private val server = MockWebServer().apply { start() }
    private val marker = InMemoryDeletionPendingMarker()
    private var current: String? = "acct-a"

    @After fun tearDown() = server.shutdown()

    private fun client() = OkHttpClient.Builder()
        .addInterceptor(DeletionPendingGuardInterceptor(marker) { current })
        .build()

    private fun request(method: String, path: String, confirm: Boolean = false): Request {
        val body = if (method == "POST" || method == "PATCH") "{}".toRequestBody() else null
        return Request.Builder().url(server.url(path)).method(method, body)
            .header("Authorization", "Bearer synthetic-token-a")
            .apply { if (confirm) header(ACCOUNT_DELETION_CONFIRM_HEADER, "true") }
            .build()
    }

    private fun send(r: Request): Int = client().newCall(r).execute().use { it.code }

    @Test fun withoutPendingEverythingPasses() {
        server.enqueue(MockResponse().setResponseCode(200))
        assertEquals(200, send(request("GET", "/api/v1/users/me")))
        assertEquals(1, server.requestCount)
    }

    @Test fun pendingBlocksOtherAuthenticatedCallsBeforeTheNetwork() {
        marker.mark("acct-a")
        listOf(
            request("GET", "/api/v1/users/me"),
            request("PATCH", "/api/v1/users/me"),
            request("POST", "/api/v1/auth/logout"),
            request("POST", "/api/v1/maps/search"),
            request("DELETE", "/api/v1/users/me", confirm = false)
        ).forEach { r ->
            assertThrows(DeletionPendingBlockedException::class.java) { send(r) }
        }
        assertEquals("Nada bloqueado sale del dispositivo", 0, server.requestCount)
    }

    @Test fun pendingAllowsOnlyTheConfirmedDeleteAndPublicAuth() {
        marker.mark("acct-a")
        repeat(3) { server.enqueue(MockResponse().setResponseCode(204)) }
        assertEquals(204, send(request("DELETE", "/api/v1/users/me", confirm = true)))
        assertEquals(204, send(request("POST", "/api/v1/auth/login")))
        assertEquals(204, send(request("POST", "/api/v1/auth/register")))
        assertEquals(3, server.requestCount)
    }

    @Test fun pendingOfAnotherAccountDoesNotBlockTheCurrentOne() {
        marker.mark("acct-otra")
        server.enqueue(MockResponse().setResponseCode(200))
        assertEquals(200, send(request("GET", "/api/v1/users/me")))
    }

    /** Control 3: volver a autenticar la MISMA cuenta no libera el bloqueo. */
    @Test fun reauthenticatingTheSameAccountStaysBlocked() {
        marker.mark("acct-a")
        current = null
        current = "acct-a"
        assertThrows(DeletionPendingBlockedException::class.java) { send(request("GET", "/api/v1/users/me")) }
        assertEquals(0, server.requestCount)
    }

    /** CodeQL cleartext-storage: la marca guarda solo una huella, nunca el id de la cuenta. */
    @Test fun accountHashIsStableNonReversibleAndPerAccount() {
        val h = hashAccountForPendingMarker("acct-a")
        assertEquals(64, h.length)
        assertTrue(h.all { it in '0'..'9' || it in 'a'..'f' })
        assertTrue(!h.contains("acct"))
        assertEquals(h, hashAccountForPendingMarker("acct-a"))
        assertTrue(h != hashAccountForPendingMarker("acct-b"))
    }

    /** Dos cuentas pendientes: cada una se bloquea por si misma y liberar A no libera B. */
    @Test fun twoPendingAccountsAreIndependent() {
        marker.mark("acct-a")
        marker.mark("acct-b")
        current = "acct-a"
        assertThrows(DeletionPendingBlockedException::class.java) { send(request("GET", "/api/v1/users/me")) }
        current = "acct-b"
        assertThrows(DeletionPendingBlockedException::class.java) { send(request("GET", "/api/v1/users/me")) }
        marker.clearIf("acct-a")
        current = "acct-a"
        server.enqueue(MockResponse().setResponseCode(200))
        assertEquals(200, send(request("GET", "/api/v1/users/me")))
        current = "acct-b"
        assertThrows(DeletionPendingBlockedException::class.java) { send(request("GET", "/api/v1/users/me")) }
        assertEquals(1, server.requestCount)
    }

    @Test fun pendingWithoutSessionDoesNotBlock() {
        marker.mark("acct-a")
        current = null
        server.enqueue(MockResponse().setResponseCode(200))
        assertEquals(200, send(request("POST", "/api/v1/auth/login")))
    }
}
