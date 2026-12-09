package mx.edu.uttt.rutitas.profilephoto

import java.time.Instant

/** Metadatos que devuelve el PUT para la representacion final guardada. */
data class StoredProfilePhoto(
    val photoId: String,
    val updatedAt: Instant,
    val format: PhotoFormat,
    val sizeBytes: Long
)

/** Copia local de la foto, ligada a la cuenta que la obtuvo. */
class LocalProfilePhoto(val bytes: ByteArray, val format: PhotoFormat)

sealed interface ProfilePhotoResult {
    /** PUT 200. [local] es lo que Android envio, para mostrarlo de inmediato. */
    data class Uploaded(val stored: StoredProfilePhoto, val local: LocalProfilePhoto) : ProfilePhotoResult
    /** GET 200. */
    data class Downloaded(val photo: LocalProfilePhoto) : ProfilePhotoResult
    /** GET 404. */
    data object NoPhoto : ProfilePhotoResult
    /** DELETE 204. */
    data object Removed : ProfilePhotoResult
    data class Failure(val reason: ProfilePhotoFailure) : ProfilePhotoResult
}

sealed class ProfilePhotoFailure(val userMessage: String) {
    data object Disabled : ProfilePhotoFailure(
        "La foto de perfil no esta disponible en esta version."
    )
    data object EmptyImage : ProfilePhotoFailure("La imagen esta vacia.")
    data object UnreadableImage : ProfilePhotoFailure("No se pudo leer la imagen elegida.")
    data object InvalidImage : ProfilePhotoFailure(
        "La imagen no es valida. Elige otra foto JPEG o PNG."
    )
    data object TooLarge : ProfilePhotoFailure("La imagen supera 4 MB. Elige una mas ligera.")
    data object UnsupportedFormat : ProfilePhotoFailure("Solo se aceptan fotos JPEG o PNG.")

    /**
     * 422 con code=PHOTO_POLICY_REJECTED. El mensaje es fijo: title y detail del
     * Backend son auxiliares y no se muestran.
     */
    data object Rejected : ProfilePhotoFailure(
        "La foto no cumple la politica de contenido. Elige otra imagen."
    )

    data object SessionRequired : ProfilePhotoFailure("Tu sesion termino. Inicia sesion de nuevo.")
    data object SessionChanged : ProfilePhotoFailure(
        "La sesion cambio durante la operacion. Revisa tu perfil antes de intentar otra vez."
    )
    data object Forbidden : ProfilePhotoFailure("Tu cuenta no puede cambiar la foto de perfil.")
    data class RateLimited(val seconds: Long) : ProfilePhotoFailure(
        "Demasiados intentos. Espera $seconds s antes de intentar otra vez."
    )

    /** 503: la moderacion no esta disponible o no fue concluyente; nada se guardo. */
    data class Unavailable(val seconds: Long?) : ProfilePhotoFailure(
        seconds?.let { "La revision de fotos no esta disponible. Intenta en $it s." }
            ?: "La revision de fotos no esta disponible. Intenta mas tarde."
    )
    data object Timeout : ProfilePhotoFailure("La operacion tardo demasiado. Intenta de nuevo.")
    data object Network : ProfilePhotoFailure("Sin conexion con el servidor.")
    data object InvalidResponse : ProfilePhotoFailure("El servidor respondio con datos no validos.")
    data class Unexpected(val code: Int) : ProfilePhotoFailure(
        "No se pudo completar la operacion (codigo $code)."
    )
}
