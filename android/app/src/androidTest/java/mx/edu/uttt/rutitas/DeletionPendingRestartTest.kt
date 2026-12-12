package mx.edu.uttt.rutitas

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.DeletionPendingBlockedException
import mx.edu.uttt.rutitas.network.DeletionPendingGuardInterceptor
import mx.edu.uttt.rutitas.network.SharedPreferencesDeletionPendingMarker
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Control 1 de Seguridad (opcion A): la eliminacion por confirmar sobrevive al cierre del proceso y al
 * reinicio del telefono. Se corre en DOS fases con un reinicio real entre ellas (script del Huawei).
 * Sin el argumento deletePersistPhase las pruebas se omiten, para no afectar las corridas normales.
 */
@RunWith(AndroidJUnit4::class)
class DeletionPendingRestartTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val phase = InstrumentationRegistry.getArguments().getString("deletePersistPhase")
    private val account = "acct-restart"
    private val accountB = "acct-restart-b"

    private fun prefsFile() = File(context.applicationInfo.dataDir, "shared_prefs/rutitas_deletion_pending.xml")

    @Test fun phase1_markBeforeRestart() {
        assumeTrue(phase == "1")
        val tokens = SecureTokenStore(context)
        tokens.save("synthetic-restart-token", 3600)
        val marker = SharedPreferencesDeletionPendingMarker(context)
        // commit() es sincrono: las marcas ya estan en disco antes de terminar el proceso.
        assertTrue("Marca de A guardada", marker.mark(account))
        assertTrue("Marca de B guardada", marker.mark(accountB))
        assertTrue(prefsFile().exists())
        val onDisk = prefsFile().readText()
        assertFalse("La cuenta no queda en texto claro", onDisk.contains("acct-restart"))
        assertTrue("Huella de A", onDisk.contains(mx.edu.uttt.rutitas.network.hashAccountForPendingMarker(account)))
        assertTrue("Huella de B (B no sobrescribe A)", onDisk.contains(mx.edu.uttt.rutitas.network.hashAccountForPendingMarker(accountB)))
        assertFalse("La marca no guarda el JWT", onDisk.contains("synthetic-restart-token"))
        println("RESTART_EVIDENCE phase1 pid=${android.os.Process.myPid()} uptimeMs=${android.os.SystemClock.elapsedRealtime()}")
    }

    @Test fun phase2_afterRestartMarkerPersistsTokenStaysEncryptedAndGuardBlocks() {
        assumeTrue(phase == "2")
        val marker = SharedPreferencesDeletionPendingMarker(context)
        val tokens = SecureTokenStore(context)
        try {
            println("RESTART_EVIDENCE phase2 pid=${android.os.Process.myPid()} uptimeMs=${android.os.SystemClock.elapsedRealtime()}")
            assertTrue("La marca de A sobrevivio al reinicio", marker.isPending(account))
            assertTrue("La marca de B sobrevivio al reinicio", marker.isPending(accountB))
            assertEquals("El JWT sigue cifrado y legible hasta su vencimiento", "synthetic-restart-token", tokens.read())

            val server = MockWebServer().apply { start() }
            try {
                val client = OkHttpClient.Builder()
                    .addInterceptor(DeletionPendingGuardInterceptor(marker) { account })
                    .build()
                val request = Request.Builder().url(server.url("/api/v1/users/me")).get().build()
                assertThrows(DeletionPendingBlockedException::class.java) { client.newCall(request).execute().close() }
                assertEquals("Nada bloqueado salio a la red", 0, server.requestCount)

                // 204 de A (clearIf) no toca la marca de B, y B sigue bloqueada.
                assertTrue(marker.clearIf(account))
                assertFalse(marker.isPending(account))
                assertTrue("B conserva su marca", marker.isPending(accountB))
                val clientB = OkHttpClient.Builder()
                    .addInterceptor(DeletionPendingGuardInterceptor(marker) { accountB })
                    .build()
                assertThrows(DeletionPendingBlockedException::class.java) { clientB.newCall(request).execute().close() }
                assertEquals(0, server.requestCount)
            } finally {
                server.shutdown()
            }
        } finally {
            marker.clearIf(account)
            marker.clearIf(accountB)
            tokens.clear()
        }
    }
}
