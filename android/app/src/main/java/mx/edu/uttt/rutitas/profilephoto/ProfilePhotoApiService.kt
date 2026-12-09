package mx.edu.uttt.rutitas.profilephoto

import mx.edu.uttt.rutitas.data.BackendSessionBinding
import okhttp3.MultipartBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Streaming
import retrofit2.http.Tag

/**
 * Contrato candidato de Mark para la foto de perfil propia.
 * El propietario lo resuelve el Backend a partir del JWT; Android no envia ids.
 */
interface ProfilePhotoApiService {

    /** operationId replaceMyProfilePhoto. */
    @Multipart
    @PUT("users/me/photo")
    suspend fun replaceMyProfilePhoto(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Part image: MultipartBody.Part
    ): Response<ProfilePhotoWire>

    /** Bytes de la foto ya moderada; 404 si no hay foto. */
    @Streaming
    @GET("users/me/photo")
    suspend fun getMyProfilePhoto(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding
    ): Response<ResponseBody>

    /** 204 sin cuerpo, tambien cuando ya no habia foto. */
    @DELETE("users/me/photo")
    suspend fun deleteMyProfilePhoto(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding
    ): Response<Unit>
}

/** Respuesta 200 del PUT. Campos opcionales: se validan antes de usarlos. */
data class ProfilePhotoWire(
    val photoId: String?,
    val updatedAtUtc: String?,
    val contentType: String?,
    val sizeBytes: Long?
)
