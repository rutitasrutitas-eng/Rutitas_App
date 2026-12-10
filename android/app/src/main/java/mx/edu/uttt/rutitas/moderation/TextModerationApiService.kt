package mx.edu.uttt.rutitas.moderation

import mx.edu.uttt.rutitas.data.BackendSessionBinding
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Tag

/**
 * Contrato candidato CONTENT-SAFETY-001 (0.1.0-candidate): POST /moderation/text.
 * El propietario se obtiene del JWT. Una decision no equivale a publicar.
 */
interface TextModerationApiService {

    @POST("moderation/text")
    suspend fun moderateText(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Body request: TextModerationRequestWire
    ): Response<ModerationResultWire>
}

/** additionalProperties: false; Gson no agrega campos extra. */
data class TextModerationRequestWire(val context: String, val text: String)

data class ModerationResultWire(
    val moderationId: String?,
    val decision: String?,
    val policyVersion: String?,
    val evaluatedAtUtc: String?
)
