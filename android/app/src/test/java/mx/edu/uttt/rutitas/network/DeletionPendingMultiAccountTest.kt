package mx.edu.uttt.rutitas.network

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Observacion de Coordinacion sobre el PR #28: con una sola clave, la marca de la cuenta B podia
 * sobrescribir la de la cuenta A. Ahora cada cuenta tiene su propia marca (solo huellas) y las fallas
 * de persistencia son fail-closed.
 */
class DeletionPendingMultiAccountTest {

    private val prefs = FakeSharedPreferences()
    private val server = MockWebServer().apply { start() }
    private var current: String? = null

    @After fun tearDown() = server.shutdown()

    private fun marker() = SharedPreferencesDeletionPendingMarker(prefs)

    private fun blocked(m: DeletionPendingMarker, account: String): Boolean {
        current = account
        val client = OkHttpClient.Builder().addInterceptor(DeletionPendingGuardInterceptor(m) { current }).build()
        val before = server.requestCount
        server.enqueue(MockResponse().setResponseCode(200))
        return try {
            client.newCall(Request.Builder().url(server.url("/api/v1/users/me")).get().build()).execute().close()
            false
        } catch (_: DeletionPendingBlockedException) {
            assertEquals("Lo bloqueado no sale a la red", before, server.requestCount)
            true
        }
    }

    /** Caso de Coordinacion: A pendiente, B pendiente, regreso a A: A sigue bloqueada. */
    @Test fun accountBMarkDoesNotOverwriteAccountA() {
        val m = marker()
        assertTrue(m.mark("acct-a"))
        assertTrue(m.mark("acct-b"))
        assertTrue("A sigue pendiente tras marcar B", m.isPending("acct-a"))
        assertTrue(m.isPending("acct-b"))
        assertTrue("De regreso en A, A sigue bloqueada", blocked(m, "acct-a"))
        assertTrue(blocked(m, "acct-b"))
        assertFalse("Otra cuenta no se bloquea", blocked(m, "acct-c"))
    }

    /** 204 de A borra solo la marca de A; B sigue bloqueada. */
    @Test fun clearingAccountAKeepsAccountBMark() {
        val m = marker()
        m.mark("acct-a"); m.mark("acct-b")
        assertTrue(m.clearIf("acct-a"))
        assertFalse(m.isPending("acct-a"))
        assertTrue("La marca de B se conserva", m.isPending("acct-b"))
        assertFalse(blocked(m, "acct-a"))
        assertTrue(blocked(m, "acct-b"))
    }

    @Test fun bothMarksSurviveANewInstance() {
        marker().apply { mark("acct-a"); mark("acct-b") }
        val reopened = marker()
        assertTrue(reopened.isPending("acct-a"))
        assertTrue(reopened.isPending("acct-b"))
    }

    @Test fun onlyDigestsAreStoredNeverIdsOrTokens() {
        marker().apply { mark("acct-a"); mark("acct-b") }
        assertEquals(2, prefs.data.size)
        prefs.data.forEach { (k, v) ->
            assertTrue(k.startsWith(SharedPreferencesDeletionPendingMarker.KEY_PREFIX))
            assertTrue(k.removePrefix(SharedPreferencesDeletionPendingMarker.KEY_PREFIX).matches(Regex("^[0-9a-f]{64}$")))
            assertFalse("Sin id en claro", k.contains("acct"))
            assertEquals(true, v)
        }
        assertTrue(prefs.data.containsKey("pending_" + hashAccountForPendingMarker("acct-a")))
    }

    /** Fail-closed: si no se puede guardar, la cuenta queda bloqueada en memoria. */
    @Test fun writeFailureKeepsAccountBlocked() {
        val m = marker()
        prefs.failCommits = true
        assertFalse("Se informa que no se guardo", m.mark("acct-a"))
        assertTrue(m.isPending("acct-a"))
        assertTrue(blocked(m, "acct-a"))
        assertFalse(m.isPending("acct-b"))
    }

    /** Fail-closed: si no se puede leer, se trata como pendiente. */
    @Test fun readFailureIsTreatedAsPending() {
        val m = marker()
        prefs.failReads = true
        assertTrue(m.isPending("acct-a"))
        assertTrue(blocked(m, "acct-a"))
    }

    /** Fail-closed: si no se puede borrar, la cuenta sigue bloqueada hasta lograrlo. */
    @Test fun clearFailureKeepsAccountBlocked() {
        val m = marker()
        m.mark("acct-a")
        prefs.failCommits = true
        assertFalse(m.clearIf("acct-a"))
        assertTrue(m.isPending("acct-a"))
        prefs.failCommits = false
        assertTrue(m.clearIf("acct-a"))
        assertFalse(m.isPending("acct-a"))
    }

    /** La marca unica de la version anterior se migra al formato por cuenta. */
    @Test fun legacySingleMarkerIsMigrated() {
        prefs.data[SharedPreferencesDeletionPendingMarker.LEGACY_KEY] = hashAccountForPendingMarker("acct-a")
        val m = marker()
        assertTrue(m.isPending("acct-a"))
        assertFalse(prefs.data.containsKey(SharedPreferencesDeletionPendingMarker.LEGACY_KEY))
        assertTrue(m.mark("acct-b"))
        assertTrue("Tras migrar, A y B conviven", m.isPending("acct-a") && m.isPending("acct-b"))
    }
}
