package mx.edu.uttt.rutitas

import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.net.InetAddress
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

/**
 * TLS local exclusivo de pruebas instrumentadas.
 *
 * El MockWebServer habla HTTPS con un certificado efimero generado en memoria,
 * igual que el backend real. Asi las pruebas no dependen de permitir cleartext
 * (la app declara usesCleartextTraffic=false; en el Huawei Android 10 las pruebas HTTP no conectaban).
 * No modifica la configuracion de red de la app ni de release.
 */
object LocalTestTls {
    private val localhost: HeldCertificate by lazy {
        val canonical = InetAddress.getByName("localhost").canonicalHostName
        HeldCertificate.Builder()
            .commonName("rutitas-test-localhost")
            .addSubjectAlternativeName(canonical)
            .addSubjectAlternativeName("localhost")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
    }

    private val server: HandshakeCertificates by lazy {
        HandshakeCertificates.Builder().heldCertificate(localhost).build()
    }

    private val client: HandshakeCertificates by lazy {
        HandshakeCertificates.Builder().addTrustedCertificate(localhost.certificate).build()
    }

    fun serverSocketFactory(): SSLSocketFactory = server.sslSocketFactory()

    fun clientSocketFactory(): SSLSocketFactory = client.sslSocketFactory()

    val trustManager: X509TrustManager get() = client.trustManager
}
