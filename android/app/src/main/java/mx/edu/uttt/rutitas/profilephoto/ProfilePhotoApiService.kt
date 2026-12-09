package mx.edu.uttt.rutitas.profilephoto

import mx.edu.uttt.rutitas.data.BackendSessionBinding
import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Tag

/** Contrato candidato de Mark: PUT /api/v1/users/me/photo (replaceMyProfilePhoto). */
interface ProfilePhotoApiService {

    @Multipart
    @PUT("users/me/photo")
    suspend fun replaceMyProfilePhoto(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Part image: MultipartBody.Part
    ): Response<ProfilePhotoWire>
}

/** Campos opcionales: se validan antes de usarlos. */
data class ProfilePhotoWire(val photoId: String?)
