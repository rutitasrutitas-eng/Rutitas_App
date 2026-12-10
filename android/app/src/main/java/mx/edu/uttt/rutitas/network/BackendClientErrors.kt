package mx.edu.uttt.rutitas.network

import java.io.IOException

/**
 * Marca excepciones creadas por Rutitas cuyo mensaje ya esta redactado para la
 * persona usuaria: en espanol, sin URL, IP, puertos, tokens ni cuerpos HTTP.
 * Solo estas excepciones pueden llevar su mensaje a la interfaz.
 */
interface SafeUserMessage

/** Respuesta HTTP no exitosa en una lectura; la interfaz traduce [statusCode]. */
class BackendHttpStatusException(
    val statusCode: Int,
    operation: String,
    val retryAfterSeconds: Long? = null
) : IllegalStateException("No se pudo completar $operation (HTTP $statusCode).")

/** La sesion cambio o no coincide antes de enviar la solicitud. */
class BackendSessionChangedException(message: String) : IOException(message)

/** Validacion local con mensaje seguro (estado). */
class BackendClientStateException(message: String) :
    IllegalStateException(message), SafeUserMessage

/** Validacion local con mensaje seguro (argumento). */
class BackendClientArgumentException(message: String) :
    IllegalArgumentException(message), SafeUserMessage

internal inline fun ensureState(value: Boolean, message: () -> String) {
    if (!value) throw BackendClientStateException(message())
}

internal inline fun ensureArgument(value: Boolean, message: () -> String) {
    if (!value) throw BackendClientArgumentException(message())
}
