package mx.edu.uttt.rutitas.moderation

import com.google.gson.JsonParseException
import com.google.gson.stream.MalformedJsonException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.maps.MapsRetryAfter
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

/**
 * Evalua texto mediante el Backend (Azure AI Content Safety del lado servidor).
 * Android no lleva claves del proveedor ni decide por su cuenta.
 */
class TextModerationRepository(
    private val api: TextModerationApiService,
    private val session: BackendSessionState,
    private val tokenStore: SecureTokenStore,
    val enabled: Boolean,
    private val monotonicMillis: () -> Long = { System.nanoTime() / 1_000_000L },
    private val now: () -> Instant = Instant::now,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) {
    private val startedAt = monotonicMillis()
    private val blockedUntil = AtomicLong(0L)

    suspend fun moderate(context: ModerationContext, text: String): TextModerationResult =
        withContext(dispatcher) {
            if (!enabled) return@withContext fail(TextModerationFailure.Disabled)
            // El texto se envia exacto: la decision del servidor queda ligada a ese contenido.
            if (text.none { !it.isWhitespace() }) return@withContext fail(TextModerationFailure.EmptyText)
            if (text.codePointCount(0, text.length) > MAX_TEXT_LENGTH) {
                return@withContext fail(TextModerationFailure.TooLong)
            }

            remainingBlockSeconds()?.let {
                return@withContext fail(TextModerationFailure.RateLimited(it))
            }

            val binding = try {
                session.bind(tokenStore.read())
            } catch (_: IllegalStateException) {
                return@withContext fail(TextModerationFailure.SessionRequired)
            }

            val response = try {
                api.moderateText(
                    binding.authorizationHeader(), binding,
                    TextModerationRequestWire(context.wire, text)
                )
            } catch (_: JsonParseException) {
                return@withContext failure(binding, TextModerationFailure.InvalidResponse)
            } catch (_: MalformedJsonException) {
                return@withContext failure(binding, TextModerationFailure.InvalidResponse)
            } catch (_: EOFException) {
                return@withContext failure(binding, TextModerationFailure.InvalidResponse)
            } catch (_: InterruptedIOException) {
                return@withContext failure(binding, TextModerationFailure.Timeout)
            } catch (_: IOException) {
                return@withContext failure(binding, TextModerationFailure.Network)
            }

            if (!response.isSuccessful) {
                response.errorBody()?.close()
                val reason = httpFailure(response.code(), response.headers()["Retry-After"])
                return@withContext if (reason == TextModerationFailure.SessionRequired) {
                    fail(reason)
                } else {
                    failure(binding, reason)
                }
            }

            if (!isCurrent(binding)) return@withContext fail(TextModerationFailure.SessionChanged)

            val moderation = response.body()?.let(::parse)
                ?: return@withContext fail(TextModerationFailure.InvalidResponse)
            TextModerationResult.Evaluated(moderation)
        }

    private fun parse(wire: ModerationResultWire): TextModeration? {
        val id = try {
            UUID.fromString(wire.moderationId ?: return null)
                .takeIf { it.toString().equals(wire.moderationId, ignoreCase = true) }
        } catch (_: IllegalArgumentException) {
            null
        } ?: return null
        val decision = ModerationDecision.fromWire(wire.decision) ?: return null
        val policy = wire.policyVersion
        if (policy.isNullOrEmpty() || policy.length > 64 || policy.any { it.isISOControl() }) {
            return null
        }
        val evaluatedAt = try {
            OffsetDateTime.parse(wire.evaluatedAtUtc ?: return null)
                .takeIf { it.offset == ZoneOffset.UTC }?.toInstant()
        } catch (_: DateTimeParseException) {
            null
        } ?: return null
        return TextModeration(id, decision, policy, evaluatedAt)
    }

    private fun httpFailure(code: Int, retryAfterHeader: String?): TextModerationFailure {
        val retryAfter = MapsRetryAfter.seconds(retryAfterHeader, now())
        return when (code) {
            400 -> TextModerationFailure.InvalidRequest
            401 -> TextModerationFailure.SessionRequired
            403 -> TextModerationFailure.Forbidden
            413 -> TextModerationFailure.TooLong
            415 -> TextModerationFailure.UnsupportedMedia
            429 -> {
                val seconds = retryAfter ?: MapsRetryAfter.DEFAULT_SECONDS
                block(seconds)
                TextModerationFailure.RateLimited(seconds)
            }
            502 -> TextModerationFailure.ProviderError
            503 -> {
                retryAfter?.let(::block)
                TextModerationFailure.Unavailable(retryAfter)
            }
            504 -> TextModerationFailure.Timeout
            else -> TextModerationFailure.Unexpected(code)
        }
    }

    private fun fail(reason: TextModerationFailure) = TextModerationResult.Failure(reason)

    private fun failure(binding: BackendSessionBinding, reason: TextModerationFailure) =
        fail(if (isCurrent(binding)) reason else TextModerationFailure.SessionChanged)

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
        const val MAX_TEXT_LENGTH = 2000
    }
}
