package mx.edu.uttt.rutitas.network

import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.gson.stream.MalformedJsonException
import retrofit2.HttpException
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.nio.charset.CharacterCodingException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

data class BackendErrorInfo(
    val statusCode: Int?,
    val message: String,
    val retryAfterSeconds: Long? = null,
    val requiresLogin: Boolean = false,
    val isNetworkError: Boolean = false
)

/**
 * Traduce cualquier falla de red o del Backend a un mensaje fijo en espanol.
 * Nunca devuelve el mensaje de OkHttp, Retrofit, Gson ni de excepciones ajenas:
 * esos textos pueden contener URL, IP, puertos o cuerpos de respuesta.
 */
object BackendErrorHandler {

    const val OFFLINE = "No pudimos conectarnos. Revisa tu conexión a internet e inténtalo nuevamente."
    const val TIMEOUT = "La operación tardó demasiado. Inténtalo nuevamente."
    const val INVALID_RESPONSE = "El servidor respondió con datos no válidos. Inténtalo más tarde."
    const val SESSION_CHANGED = "La sesión cambió durante la consulta. Inténtalo nuevamente."
    const val UNEXPECTED = "No se pudo completar la operación. Inténtalo nuevamente."
    const val UNTRUSTED_SERVER = "No pudimos verificar la identidad del servidor. Inténtalo más tarde o usa otra red."

    private const val MAX_VALIDATION_LENGTH = 120
    private val SAFE_VALIDATION = Regex("[\\p{L}\\p{N} .,;:¿?¡!()'\"-]{1,$MAX_VALIDATION_LENGTH}")

    fun from(exception: Throwable): BackendErrorInfo = when (exception) {
        is mx.edu.uttt.rutitas.repository.RoutesRateLimitedException -> BackendErrorInfo(
            statusCode = 429,
            message = messageFor(429, exception.secondsRemaining),
            retryAfterSeconds = exception.secondsRemaining
        )
        is BackendHttpStatusException -> BackendErrorInfo(
            statusCode = exception.statusCode,
            message = messageFor(exception.statusCode, exception.retryAfterSeconds),
            retryAfterSeconds = exception.retryAfterSeconds,
            requiresLogin = exception.statusCode == 401
        )
        is HttpException -> fromHttp(exception)
        is BackendSessionChangedException -> BackendErrorInfo(null, SESSION_CHANGED)
        // Antes que IOException: algunas fallas de formato heredan de ella.
        is JsonParseException, is MalformedJsonException, is EOFException,
        is CharacterCodingException -> BackendErrorInfo(null, INVALID_RESPONSE)
        // Pinning o cadena TLS no confiable: no es falta de conexion ni se debe reintentar a ciegas.
        is SSLPeerUnverifiedException, is SSLHandshakeException -> BackendErrorInfo(null, UNTRUSTED_SERVER, isNetworkError = true)
        // Candado de solo lectura (labAzureReads): no es falta de conexion.
        is LabReadOnlyBlockedException -> BackendErrorInfo(null, exception.message ?: UNEXPECTED)
        is InterruptedIOException -> BackendErrorInfo(null, TIMEOUT, isNetworkError = true)
        is IOException -> BackendErrorInfo(null, OFFLINE, isNetworkError = true)
        is SafeUserMessage -> BackendErrorInfo(null, exception.message ?: UNEXPECTED)
        else -> BackendErrorInfo(null, UNEXPECTED)
    }

    fun messageFor(status: Int, retryAfterSeconds: Long? = null): String = when (status) {
        400 -> "Revisa los datos ingresados."
        401 -> "Tu sesión ya no es válida. Inicia sesión nuevamente."
        403 -> "No tienes permiso para esta operación."
        404 -> "No encontramos la información solicitada."
        409 -> "Los datos cambiaron o entran en conflicto con un registro existente. Actualiza e inténtalo de nuevo."
        429 -> if (retryAfterSeconds != null) {
            "Demasiadas solicitudes. Espera $retryAfterSeconds segundos antes de intentar nuevamente."
        } else {
            "Demasiadas solicitudes. Intenta más tarde."
        }
        503 -> "El servicio no está disponible temporalmente. Intenta más tarde."
        in 500..599 -> "Ocurrió un problema en el servidor. Intenta más tarde."
        else -> UNEXPECTED
    }

    private fun fromHttp(exception: HttpException): BackendErrorInfo {
        val status = exception.code()
        val retryAfter = exception.response()
            ?.headers()
            ?.get("Retry-After")
            ?.trim()
            ?.toLongOrNull()
            ?.takeIf { it >= 0 }
        val message = if (status == 400) {
            validationMessage(exception) ?: messageFor(400)
        } else {
            messageFor(status, retryAfter)
        }
        return BackendErrorInfo(
            statusCode = status,
            message = message,
            retryAfterSeconds = retryAfter,
            requiresLogin = status == 401
        )
    }

    /**
     * Mensaje de validacion de campo del contrato (Problem Details `errors`).
     * Se acepta solo si es una frase corta sin simbolos de URL, rutas o codigo.
     */
    private fun validationMessage(exception: HttpException): String? = try {
        val body = exception.response()?.errorBody()?.use { it.string() }
        if (body.isNullOrBlank()) {
            null
        } else {
            JsonParser.parseString(body).asJsonObject
                .getAsJsonObject("errors")
                ?.entrySet()?.firstOrNull()?.value
                ?.asJsonArray?.firstOrNull()?.asString
                ?.trim()
                ?.takeIf { SAFE_VALIDATION.matches(it) && !it.contains("://") }
        }
    } catch (_: Exception) {
        null
    }
}
