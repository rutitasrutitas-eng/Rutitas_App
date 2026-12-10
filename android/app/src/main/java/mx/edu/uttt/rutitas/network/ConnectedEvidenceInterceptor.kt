package mx.edu.uttt.rutitas.network

import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import okhttp3.Interceptor
import okhttp3.Response
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

/**
 * Registro de evidencia para ventanas conectadas autorizadas por Seguridad
 * (solo labAzureReads, CONNECTED_EVIDENCE_LOG). Una linea por solicitud con:
 * metodo, ruta y consulta (sin host), HTTP, Cache-Control, tipo, bytes,
 * proyeccion, total, IDs de recursos sinteticos y una huella anonima de la cuenta.
 *
 * Nunca registra el host, encabezados de autorizacion, tokens, credenciales ni
 * cuerpos: de un GET solo extrae proyeccion, total e IDs de recursos. Las rutas
 * de autenticacion nunca se leen.
 */
class ConnectedEvidenceInterceptor(
    private val session: BackendSessionState,
    private val log: (String) -> Unit = { android.util.Log.i(TAG, it) },
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L }
) : Interceptor {

    private val sequence = AtomicInteger(0)

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val account = request.tag(BackendSessionBinding::class.java)?.accountId
            ?: session.user.value?.id
        val started = nowMillis()
        val path = request.url.encodedPath + safeQuery(request.url)
        val response = try {
            chain.proceed(request)
        } catch (e: java.io.IOException) {
            log(line(request.method, path, account, "IO:${e.javaClass.simpleName}", "-", "-", -1, null, nowMillis() - started))
            throw e
        }
        val readsBody = request.method == "GET" && !path.contains("/auth/")
        val peek = if (readsBody && response.isSuccessful) {
            runCatching { response.peekBody(MAX_PEEK).string() }.getOrNull()
        } else {
            null
        }
        log(
            line(
                request.method,
                path,
                account,
                response.code.toString(),
                response.header("Cache-Control") ?: "(ausente)",
                response.header("Content-Type")?.substringBefore(';') ?: "-",
                response.body?.contentLength() ?: -1,
                peek,
                nowMillis() - started
            )
        )
        return response
    }

    private fun line(
        method: String,
        path: String,
        account: String?,
        http: String,
        cacheControl: String,
        contentType: String,
        bytes: Long,
        body: String?,
        elapsed: Long
    ): String = buildString {
        append("seq=").append(sequence.incrementAndGet())
        append(" account=").append(account?.let(::fingerprint) ?: "sin-sesion")
        append(" method=").append(method)
        append(" path=").append(path)
        append(" http=").append(http)
        append(" cacheControl=").append(cacheControl.replace(' ', '_'))
        append(" contentType=").append(contentType)
        append(" bytes=").append(bytes)
        if (body != null) {
            append(" projection=").append(PROJECTION.find(body)?.groupValues?.get(1) ?: "-")
            append(" total=").append(TOTAL.find(body)?.groupValues?.get(1) ?: "-")
            val ids = IDS.findAll(body).map { "${it.groupValues[1]}:${it.groupValues[2]}" }.distinct().take(MAX_IDS).toList()
            append(" ids=").append(if (ids.isEmpty()) "-" else ids.joinToString(","))
        }
        append(" ms=").append(elapsed)
    }

    /** Solo valores de paginacion, alcance y fechas; cualquier otro valor (direccion, coordenadas) se oculta. */
    private fun safeQuery(url: okhttp3.HttpUrl): String {
        if (url.querySize == 0) return ""
        return "?" + (0 until url.querySize).joinToString("&") { i ->
            val name = url.queryParameterName(i)
            val value = if (name in VISIBLE_QUERY) url.queryParameterValue(i).orEmpty() else "*"
            "$name=$value"
        }
    }

    companion object {
        private val VISIBLE_QUERY = setOf("scope", "page", "pageSize", "from", "to")
        const val TAG = "RutitasEvidence"
        private const val MAX_PEEK = 512L * 1024L
        private const val MAX_IDS = 8
        private val PROJECTION = Regex("\"projection\"\\s*:\\s*\"([A-Za-z_]{1,32})\"")
        private val TOTAL = Regex("\"total\"\\s*:\\s*(\\d{1,9})")
        private val IDS = Regex("\"(publishedRouteId|tripInstanceId|bookingId)\"\\s*:\\s*\"([A-Za-z0-9_-]{1,64})\"")

        /** Huella anonima y estable: 12 hex de SHA-256 del ID de cuenta. */
        fun fingerprint(accountId: String): String =
            MessageDigest.getInstance("SHA-256").digest(accountId.toByteArray())
                .joinToString("") { "%02x".format(it) }.take(12)
    }
}
