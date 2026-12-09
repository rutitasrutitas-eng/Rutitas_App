package mx.edu.uttt.rutitas.profilephoto

sealed interface ProfilePhotoResult {
    data class Uploaded(val photoId: String) : ProfilePhotoResult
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

    /** 422 PHOTO_POLICY_REJECTED: la moderacion del Backend rechazo la foto. */
    data class Rejected(val reason: String?) : ProfilePhotoFailure(
        reason?.let { "La foto no cumple las normas de Rutitas: $it" }
            ?: "La foto no cumple las normas de Rutitas. Elige otra."
    )

    data object SessionRequired : ProfilePhotoFailure("Tu sesion termino. Inicia sesion de nuevo.")
    data object SessionChanged : ProfilePhotoFailure(
        "La sesion cambio durante la subida. Revisa tu perfil antes de intentar otra vez."
    )
    data class RateLimited(val seconds: Long) : ProfilePhotoFailure(
        "Demasiados intentos. Espera $seconds s antes de subir otra foto."
    )

    /** 503: la moderacion no esta disponible y el Backend no guardo nada. */
    data class Unavailable(val seconds: Long?) : ProfilePhotoFailure(
        seconds?.let { "La revision de fotos no esta disponible. Intenta en $it s." }
            ?: "La revision de fotos no esta disponible. Intenta mas tarde."
    )
    data object Timeout : ProfilePhotoFailure("La subida tardo demasiado. Intenta de nuevo.")
    data object Network : ProfilePhotoFailure("Sin conexion con el servidor.")
    data object InvalidResponse : ProfilePhotoFailure("El servidor respondio con datos no validos.")
    data class Unexpected(val code: Int) : ProfilePhotoFailure(
        "No se pudo subir la foto (codigo $code)."
    )
}
