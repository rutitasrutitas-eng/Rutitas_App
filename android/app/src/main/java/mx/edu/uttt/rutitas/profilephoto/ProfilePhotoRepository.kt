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
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import okio.Buffer
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Instant
import java.util.concurrent.atomic.AtomicLong

/**
 * Sube la foto de perfil al Backend, que la valida, limpia y modera.
 *
 * - Android nunca decide si la foto es apropiada; solo muestra el motivo del 422.
 * - Una solicitud por llamada, sin reintentos automaticos.
 * - 429 y 503 con Retry-After bloquean nuevas subidas hasta que venza.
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

        remainingBlockSeconds()?.let {
            return@withContext fail(ProfilePhotoFailure.RateLimited(it))
        }

        val binding = try {
            session.bind(tokenStore.read())
        } catch (_: IllegalStateException) {
            return@withContext fail(ProfilePhotoFailure.SessionRequired)
        }

        val part = MultipartBody.Part.createFormData(
            PART_NAME,
            photo.format.fileName,
            photo.bytes.toRequestBody(photo.format.mimeType.toMediaType())
        )

        val response = try {
            api.replaceMyProfilePhoto(binding.authorizationHeader(), binding, part)
        } catch (_: JsonParseException) {
            return@withContext failure(binding, ProfilePhotoFailure.InvalidResponse)
        } catch (_: MalformedJsonException) {
            return@withContext failure(binding, ProfilePhotoFailure.InvalidResponse)
        } catch (_: EOFException) {
            return@withContext failure(binding, ProfilePhotoFailure.InvalidResponse)
        } catch (_: InterruptedIOException) {
            return@withContext failure(binding, ProfilePhotoFailure.Timeout)
        } catch (_: IOException) {
            return@withContext failure(binding, ProfilePhotoFailure.Network)
        }

        if (!response.isSuccessful) {
            val reason = httpFailure(
                response.code(),
                response.headers()["Retry-After"],
                response.errorBody()
            )
            return@withContext if (reason == ProfilePhotoFailure.SessionRequired) {
                fail(reason)
            } else {
                failure(binding, reason)
            }
        }

        // La foto pudo guardarse en la cuenta anterior; no se muestra en la nueva.
        if (!isCurrent(binding)) return@withContext fail(ProfilePhotoFailure.SessionChanged)

        val photoId = response.body()?.photoId?.trim()
        if (photoId.isNullOrEmpty() || photoId.length > MAX_ID_LENGTH ||
            photoId.any { it.isISOControl() || it.isWhitespace() }
        ) {
            return@withContext fail(ProfilePhotoFailure.InvalidResponse)
        }
        ProfilePhotoResult.Uploaded(photoId)
    }

    private fun httpFailure(code: Int, retryAfterHeader: String?, body: ResponseBody?): ProfilePhotoFailure {
        val problem = body.use { readProblem(it) }
        val retryAfter = MapsRetryAfter.seconds(retryAfterHeader, now())
        return when (code) {
            400 -> ProfilePhotoFailure.InvalidImage
            401 -> ProfilePhotoFailure.SessionRequired
            413 -> ProfilePhotoFailure.TooLarge
            415 -> ProfilePhotoFailure.UnsupportedFormat
            422 -> if (problem.string("code") == POLICY_REJECTED) {
                ProfilePhotoFailure.Rejected(
                    safeReason(problem.string("reason") ?: problem.string("detail"))
                )
            } else {
                ProfilePhotoFailure.InvalidImage
            }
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
        private const val MAX_REASON_LENGTH = 160

        /** Texto del Backend mostrado en pantalla: sin controles y con longitud acotada. */
        internal fun safeReason(raw: String?): String? {
            val clean = raw
                ?.map { if (it.isISOControl()) ' ' else it }
                ?.joinToString("")
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                .orEmpty()
            if (clean.isEmpty()) return null
            return if (clean.length <= MAX_REASON_LENGTH) clean
            else clean.take(MAX_REASON_LENGTH - 1).trimEnd() + "…"
        }
    }
}
