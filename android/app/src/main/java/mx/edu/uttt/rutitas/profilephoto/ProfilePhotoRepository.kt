package mx.edu.uttt.rutitas.profilephoto

import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import com.google.gson.stream.MalformedJsonException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.maps.MapsRetryAfter
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import okio.Buffer
import retrofit2.Response
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.util.concurrent.atomic.AtomicLong

/**
 * Foto de perfil propia a traves del Backend, que la valida, limpia y modera.
 *
 * - Android nunca decide si la foto es apropiada; solo traduce el 422.
 * - Una solicitud por llamada, sin reintentos automaticos.
 * - 429 y 503 con Retry-After bloquean nuevas solicitudes hasta que venza.
 * - Toda respuesta se descarta si la sesion cambio mientras estaba en curso.
 */
class ProfilePhotoRepository(
    private val api: ProfilePhotoApiService,
    private val session: BackendSessionState,
    private val tokenStore: SecureTokenStore,
    val enabled: Boolean,
    private val monotonicMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    private val now: () -> Instant = Instant::now,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val startedAt = monotonicMillis()
    private val blockedUntil = AtomicLong(0L)

    /** PUT /users/me/photo con una sola parte image. */
    suspend fun upload(raw: ByteArray): ProfilePhotoResult = withContext(dispatcher) {
        if (!enabled) return@withContext fail(ProfilePhotoFailure.Disabled)

        val photo = when (val prepared = ProfilePhotoPreparer.prepare(raw)) {
            is PhotoPreparation.Ready -> prepared.photo
            PhotoPreparation.Empty -> return@withContext fail(ProfilePhotoFailure.EmptyImage)
            PhotoPreparation.TooLarge -> return@withContext fail(ProfilePhotoFailure.TooLarge)
            PhotoPreparation.UnsupportedFormat ->
                return@withContext fail(ProfilePhotoFailure.UnsupportedFormat)
            PhotoPreparation.Corrupt -> return@withContext fail(ProfilePhotoFailure.InvalidImage)
        }

        val part = MultipartBody.Part.createFormData(
            PART_NAME,
            photo.format.fileName,
            photo.bytes.toRequestBody(photo.format.mimeType.toMediaType())
        )

        execute(
            call = { api.replaceMyProfilePhoto(it.authorizationHeader(), it, part) },
            onSuccess = { response ->
                val stored = response.body()?.let(::stored)
                    ?: return@execute fail(ProfilePhotoFailure.InvalidResponse)
                ProfilePhotoResult.Uploaded(stored, LocalProfilePhoto(photo.bytes, photo.format))
            }
        )
    }

    /** GET /users/me/photo. 404 significa que la cuenta no tiene foto. */
    suspend fun download(): ProfilePhotoResult = withContext(dispatcher) {
        if (!enabled) return@withContext fail(ProfilePhotoFailure.Disabled)
        execute(
            call = { api.getMyProfilePhoto(it.authorizationHeader(), it) },
            notFound = ProfilePhotoResult.NoPhoto,
            onSuccess = { response -> response.body().use(::downloaded) }
        )
    }

    /** DELETE /users/me/photo. 204 tambien si ya no habia foto. */
    suspend fun remove(): ProfilePhotoResult = withContext(dispatcher) {
        if (!enabled) return@withContext fail(ProfilePhotoFailure.Disabled)
        execute(
            call = { api.deleteMyProfilePhoto(it.authorizationHeader(), it) },
            onSuccess = { response ->
                if (response.code() == 204) ProfilePhotoResult.Removed
                else fail(ProfilePhotoFailure.InvalidResponse)
            }
        )
    }

    private suspend fun <W> execute(
        call: suspend (BackendSessionBinding) -> Response<W>,
        onSuccess: (Response<W>) -> ProfilePhotoResult,
        notFound: ProfilePhotoResult? = null
    ): ProfilePhotoResult {
        remainingBlockSeconds()?.let { return fail(ProfilePhotoFailure.RateLimited(it)) }

        val binding = try {
            session.bind(tokenStore.read())
        } catch (_: IllegalStateException) {
            return fail(ProfilePhotoFailure.SessionRequired)
        }

        val response = try {
            call(binding)
        } catch (e: Exception) {
            return failure(binding, transportFailure(e) ?: throw e)
        }

        if (!response.isSuccessful) {
            val code = response.code()
            val reason = if (code == 404 && notFound != null) {
                response.errorBody()?.close()
                null
            } else {
                httpFailure(code, response.headers()["Retry-After"], response.errorBody())
            }
            return when {
                reason == ProfilePhotoFailure.SessionRequired -> fail(reason)
                reason != null -> failure(binding, reason)
                isCurrent(binding) -> notFound!!
                else -> fail(ProfilePhotoFailure.SessionChanged)
            }
        }

        if (!isCurrent(binding)) {
            (response.body() as? ResponseBody)?.close()
            // Un PUT pudo guardarse en la cuenta anterior; no se muestra en la nueva.
            return fail(ProfilePhotoFailure.SessionChanged)
        }

        val result = try {
            onSuccess(response)
        } catch (e: Exception) {
            return failure(binding, transportFailure(e) ?: throw e)
        }
        return if (isCurrent(binding)) result else fail(ProfilePhotoFailure.SessionChanged)
    }

    private fun transportFailure(e: Exception): ProfilePhotoFailure? = when (e) {
        is JsonParseException, is MalformedJsonException, is EOFException ->
            ProfilePhotoFailure.InvalidResponse
        is InterruptedIOException -> ProfilePhotoFailure.Timeout
        is IOException -> ProfilePhotoFailure.Network
        else -> null
    }

    private fun stored(wire: ProfilePhotoWire): StoredProfilePhoto? {
        val photoId = wire.photoId?.trim()
        if (photoId.isNullOrEmpty() || photoId.length > MAX_ID_LENGTH ||
            photoId.any { it.isISOControl() || it.isWhitespace() }
        ) return null
        val updatedAt = utcInstant(wire.updatedAtUtc) ?: return null
        val format = formatOf(wire.contentType) ?: return null
        val size = wire.sizeBytes ?: return null
        if (size !in 1L..ProfilePhotoPreparer.MAX_BYTES.toLong()) return null
        return StoredProfilePhoto(photoId, updatedAt, format, size)
    }

    private fun downloaded(body: ResponseBody?): ProfilePhotoResult {
        if (body == null) return fail(ProfilePhotoFailure.InvalidResponse)
        val declared = formatOf(body.contentType()?.let { "${it.type}/${it.subtype}" })
            ?: return fail(ProfilePhotoFailure.InvalidResponse)
        val bytes = ProfilePhotoPreparer.readBounded(body.byteStream())
            ?: return fail(ProfilePhotoFailure.InvalidResponse)
        val prepared = ProfilePhotoPreparer.prepare(bytes) as? PhotoPreparation.Ready
        if (prepared == null || prepared.photo.format != declared) {
            return fail(ProfilePhotoFailure.InvalidResponse)
        }
        return ProfilePhotoResult.Downloaded(LocalProfilePhoto(prepared.photo.bytes, declared))
    }

    private fun httpFailure(
        code: Int,
        retryAfterHeader: String?,
        body: ResponseBody?
    ): ProfilePhotoFailure {
        val problemCode = body.use { readProblem(it) }.string("code")
        val retryAfter = MapsRetryAfter.seconds(retryAfterHeader, now())
        return when (code) {
            400 -> ProfilePhotoFailure.InvalidImage
            401 -> ProfilePhotoFailure.SessionRequired
            403 -> ProfilePhotoFailure.Forbidden
            413 -> ProfilePhotoFailure.TooLarge
            415 -> ProfilePhotoFailure.UnsupportedFormat
            422 -> if (problemCode == POLICY_REJECTED) ProfilePhotoFailure.Rejected
            else ProfilePhotoFailure.InvalidImage
            429 -> {
                val seconds = retryAfter ?: MapsRetryAfter.DEFAULT_SECONDS
                block(seconds)
                ProfilePhotoFailure.RateLimited(seconds)
            }
            503 -> {
                retryAfter?.let(::block)
                ProfilePhotoFailure.Unavailable(retryAfter)
            }
            else -> ProfilePhotoFailure.Unexpected(code)
        }
    }

    /** Lee como maximo 16 KiB del cuerpo de error y lo interpreta como Problem Details. */
    private fun readProblem(body: ResponseBody?): JsonObject? {
        if (body == null) return null
        return try {
            val buffer = Buffer()
            val source = body.source()
            while (buffer.size <= MAX_ERROR_BYTES) {
                if (source.read(buffer, MAX_ERROR_BYTES + 1 - buffer.size) < 0) break
            }
            if (buffer.size > MAX_ERROR_BYTES) return null
            JsonParser.parseString(buffer.readUtf8()).takeIf { it.isJsonObject }?.asJsonObject
        } catch (_: IOException) {
            null
        } catch (_: JsonParseException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
    }

    private fun JsonObject?.string(name: String): String? {
        val value = this?.get(name) ?: return null
        return if (value.isJsonPrimitive && value.asJsonPrimitive.isString) value.asString else null
    }

    private fun fail(reason: ProfilePhotoFailure) = ProfilePhotoResult.Failure(reason)

    private fun failure(binding: BackendSessionBinding, reason: ProfilePhotoFailure) =
        fail(if (isCurrent(binding)) reason else ProfilePhotoFailure.SessionChanged)

    private fun isCurrent(binding: BackendSessionBinding): Boolean =
        session.isCurrent(binding) && binding.matchesToken(tokenStore.read())

    private fun elapsed(): Long = monotonicMillis() - startedAt

    private fun block(seconds: Long) {
        val until = elapsed() + seconds * 1_000L
        blockedUntil.accumulateAndGet(until) { current, next -> maxOf(current, next) }
    }

    private fun remainingBlockSeconds(): Long? {
        val remaining = blockedUntil.get() - elapsed()
        return if (remaining > 0) (remaining + 999L) / 1_000L else null
    }

    companion object {
        const val PART_NAME = "image"
        const val POLICY_REJECTED = "PHOTO_POLICY_REJECTED"
        private const val MAX_ID_LENGTH = 128
        private const val MAX_ERROR_BYTES = 16L * 1024L

        internal fun formatOf(contentType: String?): PhotoFormat? {
            val media = contentType?.toMediaTypeOrNull() ?: return null
            val essence = "${media.type}/${media.subtype}".lowercase()
            return PhotoFormat.entries.firstOrNull { it.mimeType == essence }
        }

        internal fun utcInstant(value: String?): Instant? = try {
            val parsed = OffsetDateTime.parse(value ?: return null)
            if (parsed.offset == ZoneOffset.UTC) parsed.toInstant() else null
        } catch (_: DateTimeParseException) {
            null
        }
    }
}
