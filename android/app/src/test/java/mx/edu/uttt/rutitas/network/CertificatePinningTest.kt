package mx.edu.uttt.rutitas.network

import okhttp3.CertificatePinner
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import mx.edu.uttt.rutitas.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLPeerUnverifiedException

/**
 * ANDROID-071.21: pinning con PKI sintetica local (sin red ni certificados reales).
 * Tres autoridades confiables para el "sistema": A (cadena actual), C (respaldo)
 * y B (no autorizada). Solo A y C estan fijadas.
 */
class CertificatePinningTest {

    private class Pki(name: String) {
        val root: HeldCertificate = HeldCertificate.Builder()
            .commonName("Raiz $name").certificateAuthority(1).build()
        val intermediate: HeldCertificate = HeldCertificate.Builder()
            .commonName("Intermedia $name").certificateAuthority(0).signedBy(root).build()
        val leaf: HeldCertificate = HeldCertificate.Builder()
            .commonName("localhost")
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .signedBy(intermediate)
            .build()
        val serverCertificates: HandshakeCertificates = HandshakeCertificates.Builder()
            .heldCertificate(leaf, intermediate.certificate)
            .build()
    }

    private val current = Pki("A")
    private val unauthorized = Pki("B")
    private val backup = Pki("C")
    private val trustedBySystem = HandshakeCertificates.Builder()
        .addTrustedCertificate(current.root.certificate)
        .addTrustedCertificate(unauthorized.root.certificate)
        .addTrustedCertificate(backup.root.certificate)
        .build()

    /** Pin de la intermedia actual y pin de la raiz de respaldo (otra cadena). */
    private val pins = listOf(
        CertificatePinner.pin(current.intermediate.certificate),
        CertificatePinner.pin(backup.root.certificate)
    )

    private val servers = mutableListOf<MockWebServer>()

    @After fun tearDown() = servers.forEach { runCatching { it.shutdown() } }

    private fun serverWith(pki: Pki): MockWebServer = MockWebServer().also {
        it.useHttps(pki.serverCertificates.sslSocketFactory(), false)
        it.enqueue(MockResponse().setBody("ok"))
        it.start(InetAddress.getByName("localhost"), 0)
        servers += it
    }

    private fun call(server: MockWebServer): String {
        // Host fijo "localhost": en Windows el nombre canonico puede ser el del equipo.
        val url = server.url("/").newBuilder().host("localhost").build()
        val pinner = requireNotNull(CertificatePinning.pinnerFor(url.toString(), pins, enabled = true))
        val client = OkHttpClient.Builder()
            .sslSocketFactory(trustedBySystem.sslSocketFactory(), trustedBySystem.trustManager)
            .certificatePinner(pinner)
            .callTimeout(10, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
        return client.newCall(Request.Builder().url(url).build()).execute().use { it.body!!.string() }
    }

    @Test fun currentChainIsAccepted() {
        assertEquals("ok", call(serverWith(current)))
    }

    @Test fun certificateFromUnpinnedAuthorityIsRejectedEvenIfTrusted() {
        val server = serverWith(unauthorized)
        assertThrows(SSLPeerUnverifiedException::class.java) { call(server) }
        assertEquals(0, server.requestCount)
    }

    @Test fun rotationToBackupAuthorityKeepsWorking() {
        assertEquals("ok", call(serverWith(backup)))
    }

    @Test fun pinMismatchShowsSafeMessage() {
        val error = assertThrows(SSLPeerUnverifiedException::class.java) { call(serverWith(unauthorized)) }
        val info = BackendErrorHandler.from(error)
        assertEquals(BackendErrorHandler.UNTRUSTED_SERVER, info.message)
        listOf("sha256/", "localhost", "127.0.0.1", "Certificate").forEach {
            assertTrue("Fuga $it", !info.message.contains(it))
        }
    }

    @Test fun disabledPinningBuildsNothing() {
        assertNull(CertificatePinning.pinnerFor("https://example.invalid/api/v1/", pins, enabled = false))
    }

    @Test fun enabledPinningFailsClosedOnUnsafeConfiguration() {
        assertThrows(IllegalArgumentException::class.java) {
            CertificatePinning.pinnerFor("http://example.invalid/api/v1/", pins, enabled = true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            CertificatePinning.pinnerFor("https://example.invalid/api/v1/", pins.take(1), enabled = true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            CertificatePinning.pinnerFor("https://example.invalid/api/v1/", listOf(pins[0], pins[0]), enabled = true)
        }
        assertThrows(IllegalArgumentException::class.java) {
            CertificatePinning.validatePins(listOf(pins[0], "sha256/no-es-base64"))
        }
    }

    @Test fun configuredCurrentChainPinIsWellFormed() {
        CertificatePinning.validatePins(
            listOf(LabCertificatePins.CURRENT_CHAIN_INTERMEDIATE, CertificatePinner.pin(backup.root.certificate))
        )
        if (LabCertificatePins.READY) CertificatePinning.validatePins(LabCertificatePins.ALL)
    }

    /** Sin el pin de respaldo de Seguridad, ninguna variante puede activar el pinning. */
    @Test fun pinningStaysOffUntilBackupPinIsConfigured() {
        if (!LabCertificatePins.READY) assertFalse(BuildConfig.CERT_PINNING_ENABLED)
        if (BuildConfig.BUILD_TYPE == "release") assertFalse(BuildConfig.CERT_PINNING_ENABLED)
    }
}
