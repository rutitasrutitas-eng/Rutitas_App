package mx.edu.uttt.rutitas.recurring.c08

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.Proxy
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Immutable binding for explicit issuance. Never generate a new ID to retry an uncertain result. */
class C08Intent private constructor(
    val id: UUID, val operation: String, val resourceId: String?, val fingerprint: String
) {
    companion object {
        fun prepare(id: UUID, operation: String, resourceId: String?, body: ByteArray?): C08Intent {
            require(id != UUID(0, 0))
            return C08Intent(id, operation, resourceId, C08Fingerprint.compute(operation, resourceId, body?.copyOf()))
        }
    }
}

sealed class C08IssueResult {
    // Intentionally not a data class: never include the credential in a generated toString().
    class Issued internal constructor(val intentId: UUID, val credential: String,
        val issuedAt: Instant, val admissionExpiresAt: Instant) : C08IssueResult()
    class Rejected(val status: Int, val code: String) : C08IssueResult()
    object Unknown : C08IssueResult()
}

/** Candidate lab transport ONLY. No DI, UI, persistent storage, product URL or business writes. */
class C08IssuerClient(base: HttpUrl) {
    init {
        require(base.scheme == "http" && base.host in setOf("127.0.0.1", "10.0.2.2"))
        require(base.encodedPath == "/api/v1/" && base.query == null && base.fragment == null)
        require(base.username.isEmpty() && base.password.isEmpty())
    }
    private val endpoint = requireNotNull(base.resolve("idempotency/keys"))
    private val client = OkHttpClient.Builder()
        .proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(10, TimeUnit.SECONDS).build()

    /** Blocking: invoke off main thread. Explicit retries must reuse the same intent and account. */
    fun issue(intent: C08Intent, syntheticBearer: String): C08IssueResult {
        require(syntheticBearer.length in 1..8192 && syntheticBearer.all { it.code in 33..126 })
        val body = JsonObject().apply {
            addProperty("intentId", intent.id.toString())
            addProperty("operation", intent.operation)
            intent.resourceId?.let { addProperty("resourceId", it) }
            addProperty("fingerprint", intent.fingerprint)
        }.toString()
        val delegate = body.toRequestBody("application/json".toMediaType())
        // Prevent HTTP follow-up replay as well as connection retries (including 503 Retry-After: 0).
        val oneShot = object : RequestBody() {
            override fun contentType() = delegate.contentType()
            override fun contentLength() = delegate.contentLength()
            override fun writeTo(sink: BufferedSink) = delegate.writeTo(sink)
            override fun isOneShot() = true
        }
        val request = Request.Builder().url(endpoint)
            .header("Authorization", "Bearer $syntheticBearer")
            .header("Accept", "application/json, application/problem+json")
            .post(oneShot).build()
        return try {
            client.newCall(request).execute().use { response ->
                val source = response.body?.source() ?: return C08IssueResult.Unknown
                // Bound response size even for chunked or compressed responses.
                if (source.request(8193)) return C08IssueResult.Unknown
                val bytes = source.readByteArray()
                // Reuse the strict JSON parser for shape, duplicate fields and UTF-8 validation.
                C08Fingerprint.canonical("UPDATE_TRIP", "response-validation", bytes)
                val json = JsonParser.parseString(bytes.toString(Charsets.UTF_8)).asJsonObject
                if (response.code == 200) {
                    if (json.keySet() != setOf("intentId", "idempotencyKey", "issuedAtUtc", "admissionExpiresAtUtc"))
                        return C08IssueResult.Unknown
                    fun string(name: String): String {
                        val value = json.get(name)
                        require(value.isJsonPrimitive && value.asJsonPrimitive.isString)
                        return value.asString
                    }
                    val returnedId = UUID.fromString(string("intentId"))
                    val key = string("idempotencyKey")
                    val issued = Instant.parse(string("issuedAtUtc"))
                    val expiry = Instant.parse(string("admissionExpiresAtUtc"))
                    if (returnedId != intent.id || key.length !in 32..2048 ||
                        key.any { it.code !in 33..126 } || !expiry.isAfter(issued))
                        C08IssueResult.Unknown
                    else C08IssueResult.Issued(returnedId, key, issued, expiry)
                } else {
                    val code = json.get("code")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
                    val allowed = when (response.code) {
                        400 -> setOf("INVALID_REQUEST", "LIMIT_EXCEEDED")
                        401 -> setOf("UNAUTHENTICATED")
                        403 -> setOf("FORBIDDEN")
                        404 -> setOf("NOT_FOUND")
                        409 -> setOf("IDEMPOTENCY_KEY_REUSED", "IDEMPOTENCY_KEY_EXPIRED")
                        429 -> setOf("RATE_LIMITED")
                        else -> emptySet()
                    }
                    if (code != null && code in allowed) C08IssueResult.Rejected(response.code, code)
                    else C08IssueResult.Unknown
                }
            }
        } catch (_: IOException) { C08IssueResult.Unknown }
          catch (_: RuntimeException) { C08IssueResult.Unknown }
    }
}
