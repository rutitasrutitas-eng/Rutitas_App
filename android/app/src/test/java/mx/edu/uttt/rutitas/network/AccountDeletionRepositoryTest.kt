package mx.edu.uttt.rutitas.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * DELETE-001 V2 (OpenAPI v0.5.2): eliminacion inmediata. Solo servidor simulado y cuentas sinteticas;
 * la accion sigue deshabilitada en todas las variantes.
 */
class AccountDeletionRepositoryTest {

    private val server = MockWebServer().apply { start() }
    private val session = BackendSessionState().apply {
        beginSession(BackendUserDto("acct-a", "acct-a@example.invalid", "Synthetic", null, "USER", "2026-12-10T00:00:00Z"))
    }
    private val tokenStore = Mockito.mock(SecureTokenStore::class.java).also {
        Mockito.`when`(it.read()).thenReturn("synthetic-token-a")
    }
    private val cleaned = mutableListOf<String>()
    private val pending = InMemoryDeletionPendingMarker()

    @After fun tearDown() = server.shutdown()

    private fun repository(enabled: Boolean = true): AccountDeletionRepository {
        val client = OkHttpClient.Builder()
            .callTimeout(2, TimeUnit.SECONDS)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
        val api = Retrofit.Builder().baseUrl(server.url("/api/v1/")).client(client)
            .addConverterFactory(GsonConverterFactory.create()).build()
            .create(AccountDeletionApiService::class.java)
        return AccountDeletionRepository(api, session, tokenStore, enabled, pending) { cleaned += it }
    }

    private fun status(code: Int) = MockResponse().setResponseCode(code)

    private fun assertSessionKept() {
        assertNotNull(session.user.value)
        Mockito.verify(tokenStore, Mockito.never()).clear()
        assertTrue(cleaned.isEmpty())
    }

    /** Opcion A: resultado incierto conserva sesion y JWT cifrado, marca la cuenta y no limpia datos. */
    private fun assertKeptForManualRetry() {
        assertEquals("acct-a", session.user.value?.id)
        Mockito.verify(tokenStore, Mockito.never()).clear()
        assertTrue("Sin 204 no se borran datos locales", cleaned.isEmpty())
        assertEquals("acct-a", pending.pendingAccount())
    }

    private fun assertSessionClosedWithoutWipe() {
        assertNull(session.user.value)
        Mockito.verify(tokenStore).clear()
        assertTrue("Sin 204 no se borran datos locales como si la cuenta se hubiera eliminado", cleaned.isEmpty())
    }

    @Test fun disabledNeverReachesBackend() = runBlocking {
        assertEquals(DeletionOutcome.Disabled, repository(enabled = false).deleteImmediately(userConfirmed = true))
        assertEquals(0, server.requestCount)
        assertSessionKept()
    }

    @Test fun withoutExplicitConfirmationNothingIsSent() = runBlocking {
        assertEquals(DeletionOutcome.NotConfirmed, repository().deleteImmediately(userConfirmed = false))
        assertEquals(0, server.requestCount)
        assertSessionKept()
    }

    @Test fun withoutSessionNothingIsSent() = runBlocking {
        session.clear()
        assertEquals(DeletionOutcome.SessionInvalid, repository().deleteImmediately(userConfirmed = true))
        assertEquals(0, server.requestCount)
    }

    @Test fun http204IsTheOnlySuccessAndWipesLocalData() = runBlocking {
        server.enqueue(status(204))
        assertEquals(DeletionOutcome.Deleted, repository().deleteImmediately(userConfirmed = true))

        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("DELETE", request.method)
        assertEquals("/api/v1/users/me", request.requestUrl!!.encodedPath)
        assertEquals("Bearer synthetic-token-a", request.getHeader("Authorization"))
        assertEquals("true", request.getHeader(ACCOUNT_DELETION_CONFIRM_HEADER))
        assertEquals(0L, request.bodySize)

        assertNull(session.user.value)
        Mockito.verify(tokenStore).clear()
        assertEquals(listOf("acct-a"), cleaned)
        assertEquals(1, server.requestCount)
    }

    @Test fun http400KeepsAccountAndSession() = runBlocking {
        server.enqueue(status(400))
        assertEquals(DeletionOutcome.InvalidConfirmation, repository().deleteImmediately(userConfirmed = true))
        assertSessionKept()
    }

    @Test fun http401ClosesSessionButDoesNotClaimDeletion() = runBlocking {
        server.enqueue(status(401))
        assertEquals(DeletionOutcome.SessionInvalid, repository().deleteImmediately(userConfirmed = true))
        assertSessionClosedWithoutWipe()
    }

    @Test fun http409KeepsAccountAndSession() = runBlocking {
        server.enqueue(status(409))
        assertEquals(DeletionOutcome.Conflict, repository().deleteImmediately(userConfirmed = true))
        assertSessionKept()
    }

    @Test fun http429ReportsRetryAfterAndKeepsSession() = runBlocking {
        server.enqueue(status(429).addHeader("Retry-After", "30"))
        assertEquals(DeletionOutcome.RateLimited(30), repository().deleteImmediately(userConfirmed = true))
        assertSessionKept()
    }

    @Test fun http503IsUncertainKeepsTokenForManualRetryAndIsNotRetried() = runBlocking {
        server.enqueue(status(503))
        assertEquals(DeletionOutcome.Uncertain, repository().deleteImmediately(userConfirmed = true))
        assertKeptForManualRetry()
        assertEquals("Sin reintentos automaticos", 1, server.requestCount)
    }

    @Test fun lostConnectionIsUncertainKeepsTokenAndIsNotRetried() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        assertEquals(DeletionOutcome.Uncertain, repository().deleteImmediately(userConfirmed = true))
        assertKeptForManualRetry()
        assertEquals(1, server.requestCount)
    }

    @Test fun clientTimeoutIsUncertainKeepsTokenAndIsNotRetried() = runBlocking {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(DeletionOutcome.Uncertain, repository().deleteImmediately(userConfirmed = true))
        assertKeptForManualRetry()
        assertEquals(1, server.requestCount)
    }

    @Test fun unexpected200IsNotTreatedAsDeletion() = runBlocking {
        server.enqueue(status(200).setBody("{}"))
        assertEquals(DeletionOutcome.Uncertain, repository().deleteImmediately(userConfirmed = true))
        assertKeptForManualRetry()
    }

    @Test fun manualRetryAfter503SendsNewConfirmedDeleteWithSameTokenAnd204ClearsEverything() = runBlocking {
        server.enqueue(status(503))
        server.enqueue(status(204))
        val repo = repository()
        assertEquals(DeletionOutcome.Uncertain, repo.deleteImmediately(userConfirmed = true))
        assertTrue(repo.pendingForCurrentAccount())

        // Sin una nueva confirmacion no se envia nada.
        assertEquals(DeletionOutcome.NotConfirmed, repo.deleteImmediately(userConfirmed = false))
        assertEquals(1, server.requestCount)

        assertEquals(DeletionOutcome.Deleted, repo.deleteImmediately(userConfirmed = true))
        val first = server.takeRequest(2, TimeUnit.SECONDS)!!
        val second = server.takeRequest(2, TimeUnit.SECONDS)!!
        listOf(first, second).forEach {
            assertEquals("DELETE", it.method)
            assertEquals("/api/v1/users/me", it.requestUrl!!.encodedPath)
            assertEquals("Bearer synthetic-token-a", it.getHeader("Authorization"))
            assertEquals("true", it.getHeader(ACCOUNT_DELETION_CONFIRM_HEADER))
        }
        assertEquals(2, server.requestCount)
        assertNull(session.user.value)
        Mockito.verify(tokenStore).clear()
        assertEquals(listOf("acct-a"), cleaned)
        assertNull("204 es la unica respuesta que cierra la eliminacion por confirmar", pending.pendingAccount())
    }

    @Test fun expiredOrLostTokenWhilePendingEndsSessionAsUncertainWithoutSending() = runBlocking {
        pending.mark("acct-a")
        Mockito.`when`(tokenStore.read()).thenReturn(null)
        assertEquals(DeletionOutcome.UncertainSessionEnded, repository().deleteImmediately(userConfirmed = true))
        assertEquals(0, server.requestCount)
        assertNull(session.user.value)
        assertTrue(cleaned.isEmpty())
        assertEquals("El estado sigue incierto, sin afirmar exito", "acct-a", pending.pendingAccount())
    }

    @Test fun http401OnRetryEndsSessionAsUncertainAndKeepsMarker() = runBlocking {
        pending.mark("acct-a")
        server.enqueue(status(401))
        assertEquals(DeletionOutcome.UncertainSessionEnded, repository().deleteImmediately(userConfirmed = true))
        assertSessionClosedWithoutWipe()
        assertEquals("acct-a", pending.pendingAccount())
    }

    @Test fun conflictWhilePendingKeepsTokenAndMarker() = runBlocking {
        pending.mark("acct-a")
        server.enqueue(status(409))
        assertEquals(DeletionOutcome.Conflict, repository().deleteImmediately(userConfirmed = true))
        assertKeptForManualRetry()
    }

    @Test fun pendingMarkerOfAnotherAccountDoesNotApply() = runBlocking {
        pending.mark("acct-otra")
        val repo = repository()
        assertTrue(!repo.pendingForCurrentAccount())
        server.enqueue(status(401))
        assertEquals(DeletionOutcome.SessionInvalid, repo.deleteImmediately(userConfirmed = true))
    }

    // --- Controles de Seguridad (Uli) sobre la opcion A ---

    /** Control 2: la respuesta tardia de la cuenta A marca solo a A; la cuenta B no queda bloqueada. */
    @Test fun lateUncertainResponseMarksOnlyThePreviousAccount() = runBlocking {
        server.enqueue(status(503).setHeadersDelay(300, TimeUnit.MILLISECONDS))
        val repo = repository()
        val call = async(Dispatchers.IO) { repo.deleteImmediately(userConfirmed = true) }
        server.takeRequest(2, TimeUnit.SECONDS)
        session.beginSession(BackendUserDto("acct-b", "acct-b@example.invalid", "Synthetic B", null, "USER", "2026-12-10T00:00:00Z"))
        assertEquals(DeletionOutcome.Uncertain, call.await())
        assertEquals("La marca queda en la cuenta A", "acct-a", pending.pendingAccount())
        assertTrue("La cuenta B no queda en eliminacion por confirmar", !repo.pendingForCurrentAccount())
        assertEquals("acct-b", session.user.value?.id)
        Mockito.verify(tokenStore, Mockito.never()).clear()
    }

    /** Control 3: cerrar sesion y volver a entrar con la MISMA cuenta no quita la marca. */
    @Test fun reauthenticatingTheSameAccountKeepsThePendingState() = runBlocking {
        server.enqueue(status(503))
        val repo = repository()
        assertEquals(DeletionOutcome.Uncertain, repo.deleteImmediately(userConfirmed = true))
        session.clear()
        assertTrue(!repo.pendingForCurrentAccount())
        session.beginSession(BackendUserDto("acct-a", "acct-a@example.invalid", "Synthetic A", null, "USER", "2026-12-10T00:00:00Z"))
        assertTrue("Al volver a entrar sigue en eliminacion por confirmar", repo.pendingForCurrentAccount())
        assertEquals("acct-a", pending.pendingAccount())
    }

    /** Control 4: dos reintentos simultaneos producen UN solo DELETE. */
    @Test fun concurrentManualRetriesSendOnlyOneDelete() = runBlocking {
        pending.mark("acct-a")
        server.enqueue(status(204).setHeadersDelay(400, TimeUnit.MILLISECONDS))
        val repo = repository()
        val first = async(Dispatchers.IO) { repo.deleteImmediately(userConfirmed = true) }
        server.takeRequest(2, TimeUnit.SECONDS)
        val second = async(Dispatchers.IO) { repo.deleteImmediately(userConfirmed = true) }
        val outcomes = listOf(first.await(), second.await())
        assertTrue(outcomes.contains(DeletionOutcome.Deleted))
        assertTrue(outcomes.contains(DeletionOutcome.InProgress))
        assertEquals("Un solo DELETE salio a la red", 1, server.requestCount)
    }

    /** Observacion de Coordinacion: A pendiente, B pendiente, regreso a A y bloqueo conservado. */
    @Test fun twoUncertainAccountsKeepIndependentMarks() = runBlocking {
        server.enqueue(status(503))
        server.enqueue(status(503))
        val repo = repository()
        assertEquals(DeletionOutcome.Uncertain, repo.deleteImmediately(userConfirmed = true))
        session.beginSession(BackendUserDto("acct-b", "acct-b@example.invalid", "Synthetic B", null, "USER", "2026-12-10T00:00:00Z"))
        assertTrue("B entra sin bloqueo", !repo.pendingForCurrentAccount())
        assertEquals(DeletionOutcome.Uncertain, repo.deleteImmediately(userConfirmed = true))
        assertEquals(setOf("acct-a", "acct-b"), pending.pendingAccounts())
        session.beginSession(BackendUserDto("acct-a", "acct-a@example.invalid", "Synthetic A", null, "USER", "2026-12-10T00:00:00Z"))
        assertTrue("De regreso en A, A sigue en eliminacion por confirmar", repo.pendingForCurrentAccount())
        assertEquals(2, server.requestCount)
    }

    /** 204 de A cierra solo la marca de A; la de B se conserva. */
    @Test fun confirmed204OfAccountAKeepsMarkOfAccountB() = runBlocking {
        pending.mark("acct-b")
        pending.mark("acct-a")
        server.enqueue(status(204))
        assertEquals(DeletionOutcome.Deleted, repository().deleteImmediately(userConfirmed = true))
        assertEquals(setOf("acct-b"), pending.pendingAccounts())
        assertEquals(listOf("acct-a"), cleaned)
    }

    @Test fun disabledNeverReportsPending() {
        pending.mark("acct-a")
        assertTrue(!repository(enabled = false).pendingForCurrentAccount())
    }

    @Test fun lateResponseDoesNotCloseAnotherAccountSession() = runBlocking {
        server.enqueue(status(503).setHeadersDelay(300, TimeUnit.MILLISECONDS))
        val repo = repository()
        val call = async(Dispatchers.IO) { repo.deleteImmediately(userConfirmed = true) }
        server.takeRequest(2, TimeUnit.SECONDS)
        session.beginSession(BackendUserDto("acct-b", "acct-b@example.invalid", "Synthetic B", null, "USER", "2026-12-10T00:00:00Z"))
        val result = call.await()
        assertEquals(DeletionOutcome.Uncertain, result)
        assertEquals("acct-b", session.user.value?.id)
        Mockito.verify(tokenStore, Mockito.never()).clear()
        Unit
    }
}
