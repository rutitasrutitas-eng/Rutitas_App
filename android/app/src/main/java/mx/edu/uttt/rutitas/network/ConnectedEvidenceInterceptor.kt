package mx.edu.uttt.rutitas.network

import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

/**
 * Registro de evidencia para ventanas conectadas autorizadas por Seguridad
 * (solo labAzureReads, CONNECTED_EVIDENCE_LOG). Una linea por solicitud con una
 * LISTA CERRADA de campos ([FIELDS]):
 *
 * - seq, method, http, bytes, ms: datos tecnicos sin contenido.
 * - account: 12 hex de SHA-256 del ID de cuenta, nunca el ID, el correo ni el nombre.
 * - path: ruta sin host; cada segmento debe ser un identificador sintetico
 *   ([A-Za-z0-9_-]{1,64}) o se reemplaza por `*`.
 * - query: solo scope, page, pageSize, from y to; cualquier otro valor se oculta.
 * - cacheControl y contentType: los dos unicos encabezados leidos, normalizados.
 * - projection, total e ids (publishedRouteId, tripInstanceId, bookingId): solo
 *   de respuestas GET exitosas fuera de /auth/.
 *
 * Nunca registra host, otros encabezados, Authorization, tokens, credenciales,
 * cuerpos, correos, nombres ni coordenadas.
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
        val path = safePath(request.url) + safeQuery(request.url)
        val isAuth = request.url.encodedPath.contains("/auth/")
        val response = try {
            chain.proceed(request)
        } catch (e: java.io.IOException) {
            log(line(request.method, path, account, "IO:${e.javaClass.simpleName}", "-", "-", -1, null, nowMillis() - started))
            throw e
        }
        val peek = if (request.method == "GET" && !isAuth && response.isSuccessful) {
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
                cacheControl(response.header("Cache-Control")),
                contentType(response.header("Content-Type")),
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
        append(" method=").append(if (method in METHODS) method else "*")
        append(" path=").append(path)
        append(" http=").append(http)
        append(" cacheControl=").append(cacheControl)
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

    private fun safePath(url: HttpUrl): String =
        "/" + url.pathSegments.joinToString("/") { if (SEGMENT.matches(it)) it else "*" }

    /** Solo valores de paginacion, alcance y fechas; cualquier otro valor (direccion, coordenadas) se oculta. */
    private fun safeQuery(url: HttpUrl): String {
        if (url.querySize == 0) return ""
        return "?" + (0 until url.querySize).joinToString("&") { i ->
            val name = url.queryParameterName(i).takeIf { SEGMENT.matches(it) } ?: "*"
            val value = url.queryParameterValue(i).orEmpty()
            "$name=" + if (name in VISIBLE_QUERY && SEGMENT.matches(value)) value else "*"
        }
    }

    private fun cacheControl(value: String?): String =
        value?.lowercase()?.replace(" ", "")?.takeIf { CACHE_CONTROL.matches(it) } ?: if (value == null) "(ausente)" else "*"

    private fun contentType(value: String?): String =
        value?.substringBefore(';')?.trim()?.lowercase()?.takeIf { CONTENT_TYPE.matches(it) } ?: "-"

    companion object {
        const val TAG = "RutitasEvidence"

        /** Campos que una linea puede contener; cualquier otro es un error de este registro. */
        val FIELDS = setOf("seq", "account", "method", "path", "http", "cacheControl", "contentType", "bytes", "projection", "total", "ids", "ms")

        private const val MAX_PEEK = 512L * 1024L
        private const val MAX_IDS = 8
        private val METHODS = setOf("GET", "POST", "PUT", "PATCH", "DELETE")
        private val VISIBLE_QUERY = setOf("scope", "page", "pageSize", "from", "to")
        private val SEGMENT = Regex("[A-Za-z0-9_-]{1,64}")
        private val CACHE_CONTROL = Regex("[a-z0-9=,-]{1,60}")
        private val CONTENT_TYPE = Regex("[a-z]+/[a-z0-9.+-]{1,40}")
        private val PROJECTION = Regex("\"projection\"\\s*:\\s*\"([A-Za-z_]{1,32})\"")
        private val TOTAL = Regex("\"total\"\\s*:\\s*(\\d{1,9})")
        private val IDS = Regex("\"(publishedRouteId|tripInstanceId|bookingId)\"\\s*:\\s*\"([A-Za-z0-9_-]{1,64})\"")

        /** Huella anonima y estable: 12 hex de SHA-256 del ID de cuenta. */
        fun fingerprint(accountId: String): String =
            MessageDigest.getInstance("SHA-256").digest(accountId.toByteArray())
                .joinToString("") { "%02x".format(it) }.take(12)
    }
}
