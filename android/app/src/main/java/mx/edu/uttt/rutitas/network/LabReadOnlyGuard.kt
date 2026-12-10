package mx.edu.uttt.rutitas.network

import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Candado de solo lectura para la corrida conectada (solo labAzureReads, LAB_READ_ONLY_GUARD=true).
 *
 * Se evalua ANTES de que la solicitud salga del dispositivo: lo que no esta en la lista cerrada
 * nunca llega al servidor. Permite exclusivamente:
 * - Las siete lecturas autorizadas (GET): published-routes, published-routes/{id},
 *   published-routes/{id}/trips, trips/{id}, trips/{id}/bookings, bookings/me y users/me.
 * - La autenticacion necesaria: POST auth/login y POST auth/logout.
 *
 * Todo lo demas se bloquea: PATCH users/me, POST auth/register, escrituras de vehiculos,
 * publicaciones, viajes y reservaciones, DELETE de cuenta o foto, mapas, moderacion y cualquier
 * endpoint fuera del alcance. El intento bloqueado se registra solo con metodo y plantilla de ruta
 * (sin host, consulta, identificadores, encabezados ni cuerpo).
 *
 * Origen estricto: la solicitud debe ir exactamente al esquema, host y puerto autorizados
 * (HTTPS en la variante) y la ruta debe EMPEZAR con /api/v1/. Si el origen autorizado no es
 * valido, se bloquea todo (falla cerrada).
 */
enum class LabGuardProfile {
    /** Corrida de lecturas: 7 GET + login/logout. */
    SEVEN_READS,
    /** Ventana de mapas: search, geocode, reverse-geocode, directions + users/me + login/logout. */
    MAPS_QA;

    companion object {
        /** Valor desconocido: el perfil mas restrictivo. */
        fun from(value: String): LabGuardProfile = values().firstOrNull { it.name == value } ?: SEVEN_READS
    }
}

class LabReadOnlyGuardInterceptor(
    private val allowedOrigin: HttpUrl?,
    private val requireHttps: Boolean = true,
    private val profile: LabGuardProfile = LabGuardProfile.SEVEN_READS,
    private val onBlocked: (String) -> Unit = { line -> android.util.Log.w(TAG, line) }
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        val originOk = allowedOrigin != null &&
            (!requireHttps || (url.isHttps && allowedOrigin.isHttps)) &&
            url.scheme == allowedOrigin.scheme &&
            url.host.equals(allowedOrigin.host, ignoreCase = true) &&
            url.port == allowedOrigin.port
        val relative = if (originOk) relativePath(url.encodedPath) else null
        if (!originOk) {
            onBlocked("BLOCKED method=${request.method} origin=not-authorized")
            throw LabReadOnlyBlockedException()
        }
        if (relative == null || !isAllowed(request.method, relative, profile)) {
            onBlocked("BLOCKED method=${request.method} path=${template(relative)}")
            throw LabReadOnlyBlockedException()
        }
        return chain.proceed(request)
    }

    companion object {
        const val TAG = "RutitasReadOnlyGuard"
        private const val API_PREFIX = "/api/v1/"
        private const val ID = "[A-Za-z0-9_-]{1,64}"

        private val ALLOWED_GET = listOf(
            Regex("published-routes"),
            Regex("published-routes/$ID"),
            Regex("published-routes/$ID/trips"),
            Regex("trips/$ID"),
            Regex("trips/$ID/bookings"),
            Regex("bookings/me"),
            Regex("users/me")
        )
        private val ALLOWED_POST = setOf("auth/login", "auth/logout")
        private val MAPS_GET = setOf("maps/search", "maps/geocode", "maps/reverse-geocode", "users/me")
        private val MAPS_POST = setOf("maps/directions", "auth/login", "auth/logout")
        private val KNOWN_SEGMENTS = setOf(
            "published-routes", "trips", "bookings", "users", "me", "auth", "login", "logout",
            "register", "photo", "vehicles", "maps", "search", "geocode", "reverse-geocode",
            "directions", "moderation", "text", "routes", "cancel", "idempotency", "keys"
        )

        /** Ruta relativa a /api/v1/ (que debe estar AL INICIO), sin barra final. Null si no pertenece a la API. */
        internal fun relativePath(encodedPath: String): String? {
            if (!encodedPath.startsWith(API_PREFIX)) return null
            val rest = encodedPath.substring(API_PREFIX.length).trimEnd('/')
            if (rest.isEmpty() || rest.contains("..") || rest.contains("%")) return null
            return rest
        }

        internal fun isAllowed(
            method: String,
            relative: String,
            profile: LabGuardProfile = LabGuardProfile.SEVEN_READS
        ): Boolean = when (profile) {
            LabGuardProfile.SEVEN_READS -> when (method) {
                "GET" -> ALLOWED_GET.any { it.matches(relative) }
                "POST" -> relative in ALLOWED_POST
                else -> false
            }
            LabGuardProfile.MAPS_QA -> when (method) {
                "GET" -> relative in MAPS_GET
                "POST" -> relative in MAPS_POST
                else -> false
            }
        }

        /** Plantilla segura para el registro: segmentos conocidos se conservan, el resto se oculta. */
        internal fun template(relative: String?): String =
            relative?.split('/')?.joinToString("/") { if (it in KNOWN_SEGMENTS) it else "{x}" } ?: "(fuera de la API)"
    }
}

/** Operacion bloqueada por el candado de solo lectura. Es IOException para que OkHttp la propague. */
class LabReadOnlyBlockedException :
    IOException("Operación deshabilitada: esta variante es de solo lectura."), SafeUserMessage
