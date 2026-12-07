package mx.edu.uttt.rutitas.network

import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.mockito.Mockito

class BackendRecurringSessionInterceptorTest {
    private fun user(id: String) = BackendUserDto(
        id, "$id@example.invalid", "Synthetic", null, "USER", "2026-01-01T00:00:00Z"
    )

    @Test fun staleAccountBindingIsRejectedBeforeNetwork() = MockWebServer().use { server ->
        server.start()
        val session = BackendSessionState().apply { beginSession(user("account-a")) }
        val binding = session.bind("synthetic-token-a")
        session.beginSession(user("account-b"))
        val tokenStore = Mockito.mock(SecureTokenStore::class.java)
        Mockito.`when`(tokenStore.read()).thenReturn("synthetic-token-a")
        val client = OkHttpClient.Builder()
            .addInterceptor(BackendRecurringSessionInterceptor(session, tokenStore))
            .build()
        val request = Request.Builder()
            .url(server.url("/api/v1/bookings/me"))
            .header("Authorization", binding.authorizationHeader())
            .tag(BackendSessionBinding::class.java, binding)
            .get()
            .build()

        assertThrows(java.io.IOException::class.java) {
            client.newCall(request).execute()
        }
        assertEquals(0, server.requestCount)
    }

    @Test fun unboundRequestsFailClosedBeforeNetwork() = MockWebServer().use { server ->
        server.start()
        val session = BackendSessionState().apply { beginSession(user("account-a")) }
        val tokenStore = Mockito.mock(SecureTokenStore::class.java)
        Mockito.`when`(tokenStore.read()).thenReturn("synthetic-token-a")
        val client = OkHttpClient.Builder()
            .addInterceptor(BackendRecurringSessionInterceptor(session, tokenStore))
            .build()

        val response = client.newCall(
            Request.Builder().url(server.url("/api/v1/bookings/me")).get().build()
        )
        assertThrows(java.io.IOException::class.java) { response.execute() }
        assertEquals(0, server.requestCount)
    }

    @Test fun redirectsAreNotFollowedForThisClient() = MockWebServer().use { server ->
        server.start()
        server.enqueue(MockResponse().setResponseCode(307).addHeader("Location", "/elsewhere"))
        val session = BackendSessionState().apply { beginSession(user("account-a")) }
        val binding = session.bind("synthetic-token-a")
        val tokenStore = Mockito.mock(SecureTokenStore::class.java)
        Mockito.`when`(tokenStore.read()).thenReturn("synthetic-token-a")
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(BackendRecurringSessionInterceptor(session, tokenStore))
            .build()
        val request = Request.Builder().url(server.url("/api/v1/bookings/me"))
            .header("Authorization", binding.authorizationHeader())
            .tag(BackendSessionBinding::class.java, binding).get().build()

        client.newCall(request).execute().use { assertEquals(307, it.code) }
        assertEquals(1, server.requestCount)
    }
}
