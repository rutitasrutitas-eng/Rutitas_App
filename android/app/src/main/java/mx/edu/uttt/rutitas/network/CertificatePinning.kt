package mx.edu.uttt.rutitas.network

import okhttp3.CertificatePinner
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okio.ByteString.Companion.decodeBase64

/**
 * Pinning de certificado (control 16), autorizado por Seguridad solo en laboratorio.
 *
 * Se fijan claves publicas (SPKI SHA-256) de autoridades, nunca de la hoja:
 * - la CA intermedia de la cadena actual, y
 * - una CA de respaldo independiente, para que una rotacion del proveedor no
 *   deje a la app sin conexion.
 * OkHttp acepta la conexion si cualquier certificado de la cadena coincide con
 * uno de los pines; si ninguno coincide la rechaza con SSLPeerUnverifiedException.
 */
object CertificatePinning {

    private const val PREFIX = "sha256/"
    private const val SHA256_BYTES = 32

    /** Valida formato y numero de pines; exige al menos dos distintos (actual + respaldo). */
    fun validatePins(pins: List<String>): List<String> {
        require(pins.size >= 2) { "Se requieren al menos dos pines: actual y respaldo." }
        require(pins.toSet().size == pins.size) { "Los pines deben ser distintos." }
        pins.forEach { pin ->
            require(pin.startsWith(PREFIX)) { "Pin sin prefijo sha256/." }
            val bytes = pin.removePrefix(PREFIX).decodeBase64()
            require(bytes != null && bytes.size == SHA256_BYTES) { "Pin SHA-256 invalido." }
        }
        return pins
    }

    /**
     * Construye el pinner para el host de [baseUrl]. Devuelve null cuando el pinning
     * esta apagado. Si esta encendido con una URL no HTTPS o pines invalidos, falla
     * al iniciar en lugar de conectarse sin proteccion.
     */
    fun pinnerFor(baseUrl: String, pins: List<String>, enabled: Boolean): CertificatePinner? {
        if (!enabled) return null
        val url = requireNotNull(baseUrl.toHttpUrlOrNull()) { "URL de Backend invalida para pinning." }
        require(url.isHttps) { "El pinning requiere HTTPS." }
        val valid = validatePins(pins)
        return CertificatePinner.Builder()
            .add(url.host, *valid.toTypedArray())
            .build()
    }
}

/**
 * Pines de laboratorio entregados por Seguridad. El pinning solo se activa con
 * CERT_PINNING_ENABLED (labAzureReads) y exige los dos pines: sin el de respaldo,
 * activarlo hace fallar el arranque en lugar de conectarse sin proteccion.
 */
object LabCertificatePins {
    /** SPKI SHA-256 de la CA intermedia de la cadena actual (Seguridad, 2026-12-09). */
    const val CURRENT_CHAIN_INTERMEDIATE = "sha256/k8hnGa94Ch68AfKVLqnpxVyUQg+KzClS6foKRac9HI8="

    /** CA de respaldo independiente: pendiente de que Seguridad la designe. */
    val BACKUP_INDEPENDENT_CA: String? = null

    val ALL: List<String> get() = listOfNotNull(CURRENT_CHAIN_INTERMEDIATE, BACKUP_INDEPENDENT_CA)
    val READY: Boolean get() = BACKUP_INDEPENDENT_CA != null
}
