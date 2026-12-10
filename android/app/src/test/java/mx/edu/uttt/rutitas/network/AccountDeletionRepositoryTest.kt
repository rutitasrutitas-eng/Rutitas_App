package mx.edu.uttt.rutitas.network

import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * ANDROID-071.21: eliminacion de cuenta con el contrato 0.4.0-local-implementation.
 * Solo servidor simulado; las acciones siguen deshabilitadas en todas las variantes.
 */
class AccountDeletionRepositoryTest {

    private val server = MockWebServer().apply { start() }
    private val session = BackendSessionState().apply {
        beginSession(BackendUserDto("acct-a", "acct-a@example.invalid", "Synthetic", null, "USER", "2026-11-18T00:00:00Z"))
    }
    private val tokenStore = Mockito.mock(SecureTokenStore::class.java).also {
        Mockito.`when`(it.read()).thenReturn("synthetic-token-a")
    }
    private var nowMillis = 1_000_000L

    @After fun tearDown() = server.shutdown()

    private fun repository(enabled: Boolean = true): AccountDeletionRepository {
        val client = OkHttpClient.Builder()
            .callTimeout(3, TimeUnit.SECONDS)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
        val api = Retrofit.Builder().baseUrl(server.url("/api/v1/")).client(client)
            .addConverterFactory(GsonConverterFactory.create()).build()
            .create(AccountDeletionApiService::class.java)
        return AccountDeletionRepository(api, session, tokenStore, enabled) { nowMillis }
    }

    private fun json(code: Int, body: String) = MockResponse().setResponseCode(code)
        .addHeader("Content-Type", "application/json").addHeader("Cache-Control", "no-store").setBody(body)

    private val pending = """{"status":"pending_deletion","requestedAtUtc":"2026-11-18T15:00:00Z","deleteAfterUtc":"2026-11-25T15:00:00Z","recoveryAllowed":true}"""

    private fun credential(repo: AccountDeletionRepository): RecoveryCredential {
        server.enqueue(json(200, """{"recoveryToken":"opaque-synthetic","tokenType":"Bearer","expiresIn":300}"""))
        val outcome = runBlocking { repo.authenticateForRecovery("acct-a@example.invalid", "synthetic-password") }
        return (outcome as DeletionOutcome.RecoveryGranted).credential
    }

    @Test fun disabledActionsNeverReachBackend() = runBlocking {
        val repo = repository(enabled = false)
        assertEquals(DeletionOutcome.Disabled, repo.schedule())
        assertEquals(DeletionOutcome.Disabled, repo.authenticateForRecovery("a@example.invalid", "x"))
        assertEquals(0, server.requestCount)
        assertTrue(session.user.value != null)
    }

    @Test fun accepted202SchedulesAndClosesLocalSession() = runBlocking {
        server.enqueue(json(202, pending))
        val outcome = repository().schedule()
        assertTrue(outcome is DeletionOutcome.Scheduled)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("DELETE", request.method)
        assertEquals("/api/v1/users/me", request.requestUrl!!.encodedPath)
        assertEquals("Bearer synthetic-token-a", request.getHeader("Authorization"))
        assertNull(session.user.value)
        Mockito.verify(tokenStore).clear()
    }

    @Test fun lostResponseIsIndeterminateAndNeverRetried() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertEquals(DeletionOutcome.Indeterminate, repository().schedule())
        assertEquals(1, server.requestCount)
        assertTrue("Sin confirmacion no se cierra la sesion como si hubiera exito", session.user.value != null)
    }

    @Test fun unavailableOrConflictIsIndeterminate() = runBlocking {
        server.enqueue(json(503, """{"title":"x","status":503}"""))
        assertEquals(DeletionOutcome.Indeterminate, repository().schedule())
        server.enqueue(json(409, """{"title":"x","status":409}"""))
        assertEquals(DeletionOutcome.Indeterminate, repository().schedule())
    }

    @Test fun statusWithWrongDeadlineIsNotTrusted() = runBlocking {
        server.enqueue(json(202, pending.replace("2026-11-25T15:00:00Z", "2026-11-26T15:00:00Z")))
        assertEquals(DeletionOutcome.Indeterminate, repository().schedule())
        assertTrue(session.user.value != null)
    }

    @Test fun recoveryRejectionIsGenericAndCredentialIsRedacted() = runBlocking {
        val repo = repository()
        server.enqueue(json(401, """{"title":"Authentication required.","status":401}"""))
        val rejected = repo.authenticateForRecovery("nadie@example.invalid", "x") as DeletionOutcome.Rejected
        assertEquals(AccountDeletionMessages.RECOVERY_FAILED, rejected.message)
        val credential = credential(repo)
        assertFalse(credential.toString().contains("opaque-synthetic"))
        assertFalse(RecoveryAuthenticationRequestDto("a@example.invalid", "secreto").toString().contains("secreto"))
    }

    @Test fun recoveryTokenLongerThanContractIsRejected() = runBlocking {
        server.enqueue(json(200, """{"recoveryToken":"opaque","tokenType":"Bearer","expiresIn":3600}"""))
        assertTrue(repository().authenticateForRecovery("a@example.invalid", "x") is DeletionOutcome.Rejected)
    }

    @Test fun statusDoesNotConsumeAndCancelConsumesCredential() = runBlocking {
        val repo = repository()
        val credential = credential(repo)
        server.enqueue(json(200, pending))
        assertTrue(repo.status(credential) is DeletionOutcome.Status)
        server.enqueue(json(200, """{"status":"active","deletionCancelled":true,"requiresLogin":true}"""))
        assertEquals(DeletionOutcome.Cancelled, repo.cancel(credential))
        val before = server.requestCount
        assertTrue(repo.cancel(credential) is DeletionOutcome.Rejected)
        assertEquals("Una credencial consumida no se reutiliza", before, server.requestCount)
    }

    @Test fun lostCancelResponseIsIndeterminateAndCredentialStaysConsumed() = runBlocking {
        val repo = repository()
        val credential = credential(repo)
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertEquals(DeletionOutcome.Indeterminate, repo.cancel(credential))
        val before = server.requestCount
        assertTrue(repo.cancel(credential) is DeletionOutcome.Rejected)
        assertEquals(before, server.requestCount)
    }

    @Test fun goneAndExpiredCredential() = runBlocking {
        val repo = repository()
        val credential = credential(repo)
        server.enqueue(json(410, """{"title":"Account recovery is no longer available.","status":410}"""))
        assertEquals(DeletionOutcome.Gone, repo.status(credential))
        nowMillis += 301_000L
        val before = server.requestCount
        val expired = repo.status(credential) as DeletionOutcome.Rejected
        assertEquals(AccountDeletionMessages.RECOVERY_EXPIRED, expired.message)
        assertEquals(before, server.requestCount)
    }

    @Test fun rateLimitReportsRetryAfter() = runBlocking {
        server.enqueue(json(429, """{"title":"Too many requests.","status":429}""").addHeader("Retry-After", "60"))
        val outcome = repository().schedule() as DeletionOutcome.Rejected
        assertEquals(60L, outcome.retryAfterSeconds)
        assertEquals(BackendErrorHandler.messageFor(429, 60), outcome.message)
    }
}
