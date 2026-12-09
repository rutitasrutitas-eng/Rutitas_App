package mx.edu.uttt.rutitas.moderation

import java.time.Instant
import java.util.UUID

enum class ModerationContext(val wire: String) {
    PROFILE_DESCRIPTION("profile_description"),
    VEHICLE_DESCRIPTION("vehicle_description"),
    REVIEW("review")
}

enum class ModerationDecision(val wire: String, val userMessage: String) {
    APPROVED("approved", "El texto cumple la politica de contenido."),
    REJECTED("rejected", "El texto no cumple la politica de contenido. Modificalo e intenta otra vez."),
    PENDING_REVIEW("pending_review", "El texto quedo en revision y no se publicara hasta aprobarse.");

    companion object {
        fun fromWire(value: String?): ModerationDecision? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * Resultado de evaluacion. [moderationId] no autoriza por si mismo publicar:
 * el Backend vuelve a vincular la decision al contenido exacto.
 */
data class TextModeration(
    val moderationId: UUID,
    val decision: ModerationDecision,
    val policyVersion: String,
    val evaluatedAt: Instant
)

sealed interface TextModerationResult {
    data class Evaluated(val moderation: TextModeration) : TextModerationResult
    data class Failure(val reason: TextModerationFailure) : TextModerationResult
}

sealed class TextModerationFailure(val userMessage: String) {
    data object Disabled : TextModerationFailure("La revision de texto no esta disponible en esta version.")
    data object EmptyText : TextModerationFailure("Escribe un texto antes de enviarlo.")
    data object TooLong : TextModerationFailure("El texto supera 2000 caracteres.")
    data object InvalidRequest : TextModerationFailure("El texto no es valido.")
    data object SessionRequired : TextModerationFailure("Tu sesion termino. Inicia sesion de nuevo.")
    data object SessionChanged : TextModerationFailure("La sesion cambio durante la revision.")
    data object Forbidden : TextModerationFailure("Tu cuenta no puede usar esta revision.")
    data object UnsupportedMedia : TextModerationFailure("El servidor rechazo el formato de la solicitud.")
    data class RateLimited(val seconds: Long) : TextModerationFailure(
        "Demasiadas revisiones. Espera $seconds s."
    )
    data object ProviderError : TextModerationFailure("La revision de contenido fallo. Intenta mas tarde.")
    data class Unavailable(val seconds: Long?) : TextModerationFailure(
        seconds?.let { "La revision de contenido no esta disponible. Intenta en $it s." }
            ?: "La revision de contenido no esta disponible. Intenta mas tarde."
    )
    data object Timeout : TextModerationFailure("La revision tardo demasiado. Intenta de nuevo.")
    data object Network : TextModerationFailure("Sin conexion con el servidor.")
    data object InvalidResponse : TextModerationFailure("El servidor respondio con datos no validos.")
    data class Unexpected(val code: Int) : TextModerationFailure(
        "No se pudo revisar el texto (codigo $code)."
    )
}
