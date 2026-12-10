package mx.edu.uttt.rutitas.recurring.booking

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import mx.edu.uttt.rutitas.recurring.c08.C08Fingerprint
import mx.edu.uttt.rutitas.recurring.c08.C08Intent
import mx.edu.uttt.rutitas.recurring.c08.C08IssueResult
import mx.edu.uttt.rutitas.recurring.c08.C08IssuerClient
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.net.Proxy
import java.util.UUID
import java.util.concurrent.TimeUnit

/** A candidate command, bound to one immutable payload; callers retain it for explicit recovery. */
class BookingCommand private constructor(
    val intent: C08Intent, private val bytes: ByteArray?,
    internal val seats: Int?, internal val pickup: String?, internal val version: Long?
) {
    internal fun payload(): ByteArray? = bytes?.copyOf()
    companion object {
        private val validId = Regex("[A-Za-z0-9_-]{1,64}")
        fun create(id: UUID, tripId: String, seats: Int, pickupPointId: String,
                   acceptedConditionsVersion: Long): BookingCommand {
            require(validId.matches(tripId) && validId.matches(pickupPointId))
            require(seats in 1..4 && acceptedConditionsVersion in 1L..9007199254740991L)
            val bytes = JsonObject().apply {
                addProperty("seats", seats)
                addProperty("pickupPointId", pickupPointId)
                addProperty("acceptedConditionsVersion", acceptedConditionsVersion)
            }.toString().toByteArray(Charsets.UTF_8)
            return BookingCommand(C08Intent.prepare(id, "CREATE_BOOKING", tripId, bytes),
                bytes, seats, pickupPointId, acceptedConditionsVersion)
        }
        fun cancel(id: UUID, bookingId: String): BookingCommand {
            require(validId.matches(bookingId))
            return BookingCommand(C08Intent.prepare(id, "CANCEL_BOOKING", bookingId, null),
                null, null, null, null)
        }
    }
}

sealed class BookingIssuance {
    class Ready internal constructor(internal val owner: BookingLabClient,
        internal val command: BookingCommand, internal val issued: C08IssueResult.Issued) : BookingIssuance()
    class Rejected(val status: Int, val code: String) : BookingIssuance()
    object Unknown : BookingIssuance()
}

sealed class BookingResult {
    class Confirmed(val bookingId: String, val tripId: String, val seats: Int,
                    val replayed: Boolean) : BookingResult()
    class Cancelled(val replayed: Boolean) : BookingResult()
    /** HTTP denial is not proof of rollback; never create a fresh intent automatically. */
    class HttpFailure(val status: Int, val code: String) : BookingResult()
    object Unknown : BookingResult()
}

/** Synthetic, local-only transport. No UI, Room, DI or production registration.
 * One instance per synthetic session; discard it on logout/account change.
 * Blocking calls must be dispatched off the main thread. Recovery is explicit, in memory only.
 */
class BookingLabClient(
    private val base: HttpUrl,
    private val syntheticBearer: String,
    private val writesEnabled: Boolean = mx.edu.uttt.rutitas.BuildConfig.RECURRING_WRITES_ENABLED
) {
    init { require(syntheticBearer.length in 1..8192 && syntheticBearer.all { it.code in 33..126 }) }
    // Constructor enforces loopback/emulator HTTP, exact path, no credentials/query/fragment.
    private val issuer = C08IssuerClient(base)
    private val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(10, TimeUnit.SECONDS).build()

    fun issue(command: BookingCommand): BookingIssuance {
        if (!writesEnabled) return BookingIssuance.Rejected(0, "RECURRING_WRITES_DISABLED")
        return when (val result = issuer.issue(command.intent, syntheticBearer)) {
            is C08IssueResult.Issued -> BookingIssuance.Ready(this, command, result)
            is C08IssueResult.Rejected -> BookingIssuance.Rejected(result.status, result.code)
            C08IssueResult.Unknown -> BookingIssuance.Unknown
        }
    }

    /** Submit or explicitly recover with the SAME Ready object; no new key, UUID or body. */
    fun submit(ready: BookingIssuance.Ready): BookingResult {
        if (!writesEnabled) return BookingResult.HttpFailure(0, "RECURRING_WRITES_DISABLED")
        require(ready.owner === this) { "Credential belongs to another laboratory session" }
        val command = ready.command
        val intent = command.intent
        val resource = requireNotNull(intent.resourceId)
        val create = intent.operation == "CREATE_BOOKING"
        val relative = if (create) "trips/$resource/bookings" else "bookings/$resource/cancel"
        val bytes = command.payload() ?: ByteArray(0)
        // Zero bytes and no Content-Type on cancellation. One-shot blocks HTTP follow-up replay.
        val body = object : RequestBody() {
            override fun contentType() = if (create) "application/json".toMediaType() else null
            override fun contentLength() = bytes.size.toLong()
            override fun writeTo(sink: BufferedSink) { sink.write(bytes) }
            override fun isOneShot() = true
        }
        val request = Request.Builder().url(requireNotNull(base.resolve(relative)))
            .header("Authorization", "Bearer $syntheticBearer")
            .header("Idempotency-Key", ready.issued.credential)
            .header("Accept", "application/json, application/problem+json").post(body).build()
        return try {
            client.newCall(request).execute().use { response ->
                val source = response.body?.source() ?: return BookingResult.Unknown
                if (source.request(65537)) return BookingResult.Unknown
                val raw = source.readByteArray()
                val replayed = when (response.headers("Idempotency-Replayed").singleOrNull()) {
                    "true" -> true; "false" -> false; else -> null
                }
                if (!create && response.code == 204 && raw.isEmpty() && replayed != null)
                    return BookingResult.Cancelled(replayed)
                C08Fingerprint.canonical("UPDATE_TRIP", "response-validation", raw)
                val json = JsonParser.parseString(raw.toString(Charsets.UTF_8)).asJsonObject
                if (create && response.code == 201 && replayed != null) {
                    val bookingId = string(json, "bookingId")
                    val tripId = string(json, "tripInstanceId")
                    val seats = integer(json, "seats")
                    val snapshot = json.getAsJsonObject("acceptedConditions")
                    if (!Regex("[A-Za-z0-9_-]{1,64}").matches(bookingId) || tripId != resource ||
                        seats != command.seats?.toLong() || string(json, "status") != "CONFIRMED" ||
                        integer(snapshot, "seats") != seats || integer(snapshot, "conditionsVersion") != command.version ||
                        string(snapshot.getAsJsonObject("pickupPoint"), "pickupPointId") != command.pickup)
                        return BookingResult.Unknown
                    BookingResult.Confirmed(bookingId, tripId, seats.toInt(), replayed)
                } else {
                    val code = string(json, "code")
                    val allowed = when (response.code) {
                        400 -> setOf("INVALID_REQUEST", "INVALID_IDEMPOTENCY_KEY", "LIMIT_EXCEEDED")
                        401 -> setOf("UNAUTHENTICATED")
                        403 -> setOf("FORBIDDEN")
                        404 -> setOf("NOT_FOUND")
                        409 -> setOf("CONDITIONS_CHANGED", "DUPLICATE_ACTIVE_BOOKING", "INSUFFICIENT_SEATS",
                            "BOOKING_CLOSED", "HISTORICAL_CAPACITY_UNRESOLVED", "CANCELLATION_NOT_ALLOWED",
                            "TRIP_NOT_BOOKABLE", "VERSION_CONFLICT", "IDEMPOTENCY_KEY_REUSED",
                            "IDEMPOTENCY_RESULT_UNAVAILABLE", "OPERATION_IN_PROGRESS")
                        429 -> setOf("RATE_LIMITED")
                        else -> emptySet()
                    }
                    if (code in allowed) BookingResult.HttpFailure(response.code, code) else BookingResult.Unknown
                }
            }
        } catch (_: IOException) { BookingResult.Unknown }
          catch (_: RuntimeException) { BookingResult.Unknown }
    }
    private fun string(json: JsonObject, name: String): String {
        val v = json.get(name)
        require(v.isJsonPrimitive && v.asJsonPrimitive.isString)
        return v.asString
    }
    private fun integer(json: JsonObject, name: String): Long {
        val v = json.get(name)
        require(v.isJsonPrimitive && v.asJsonPrimitive.isNumber)
        return v.asBigDecimal.longValueExact()
    }
}
