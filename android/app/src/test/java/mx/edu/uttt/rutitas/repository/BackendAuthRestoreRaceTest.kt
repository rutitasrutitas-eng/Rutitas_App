package mx.edu.uttt.rutitas.repository

import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendApiService
import mx.edu.uttt.rutitas.network.BackendAuthInterceptor
import mx.edu.uttt.rutitas.network.BackendUnauthorizedInterceptor
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class BackendAuthRestoreRaceTest {
    @Test
    fun lateRestoreCannotOverwriteAccountAfterNewLogin() {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "application/json")
                    .setBody("""
                        {"id":"account-a","email":"a@example.invalid","displayName":"A","phone":null,"role":"USER","createdAt":"2026-01-01T00:00:00Z"}
                    """.trimIndent())
                    .setBodyDelay(800, TimeUnit.MILLISECONDS)
            )
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "application/json")
                    .setBody("""
                        {"accessToken":"synthetic-token-b","tokenType":"Bearer","expiresIn":3600,"user":{"id":"account-b","email":"b@example.invalid","displayName":"B","phone":null,"role":"USER","createdAt":"2026-01-01T00:00:00Z"}}
                    """.trimIndent())
            )

            val token = AtomicReference<String?>("synthetic-token-a")
            val tokenStore = Mockito.mock(SecureTokenStore::class.java)
            Mockito.`when`(tokenStore.read()).thenAnswer { token.get() }
            Mockito.doAnswer { invocation ->
                token.set(invocation.getArgument(0))
                null
            }.`when`(tokenStore).save(Mockito.anyString(), Mockito.anyLong())
            Mockito.`when`(tokenStore.clearIfMatches(Mockito.anyString()))
                .thenAnswer { invocation ->
                    val expected = invocation.getArgument<String>(0)
                    if (token.compareAndSet(expected, null)) true else false
                }

            val session = BackendSessionState()
            val client = OkHttpClient.Builder()
                .addInterceptor(BackendAuthInterceptor(tokenStore))
                .addInterceptor(BackendUnauthorizedInterceptor(tokenStore, session))
                .build()
            val api = Retrofit.Builder()
                .baseUrl(server.url("/api/v1/"))
                .client(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(BackendApiService::class.java)
            val repository = BackendAuthRepository(api, tokenStore, session)

            val restore = CompletableFuture.supplyAsync {
                runBlocking { repository.restoreSession() }
            }
            val restoreRequest = server.takeRequest(3, TimeUnit.SECONDS)
            assertEquals("GET", restoreRequest?.method)
            assertEquals("/api/v1/users/me", restoreRequest?.requestUrl?.encodedPath)
            assertEquals("Bearer synthetic-token-a", restoreRequest?.getHeader("Authorization"))

            val loggedIn = runBlocking {
                repository.login("b@example.invalid", "synthetic-password")
            }
            val loginRequest = server.takeRequest(3, TimeUnit.SECONDS)
            assertEquals("POST", loginRequest?.method)
            assertEquals("/api/v1/auth/login", loginRequest?.requestUrl?.encodedPath)
            assertEquals("account-b", loggedIn.id)
            assertEquals("account-b", session.user.value?.id)

            assertFalse(restore.get(3, TimeUnit.SECONDS))
            assertEquals("account-b", session.user.value?.id)
            assertEquals("synthetic-token-b", token.get())
            assertTrue(session.currentRevision() > 0L)
        }
    }
}
