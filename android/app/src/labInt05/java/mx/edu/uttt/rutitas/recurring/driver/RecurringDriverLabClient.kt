package mx.edu.uttt.rutitas.recurring.driver

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import mx.edu.uttt.rutitas.recurring.c08.C08Fingerprint
import mx.edu.uttt.rutitas.recurring.c08.C08Intent
import mx.edu.uttt.rutitas.recurring.c08.C08IssueResult
import mx.edu.uttt.rutitas.recurring.c08.C08IssuerClient
import mx.edu.uttt.rutitas.recurring.read.LabPage
import mx.edu.uttt.rutitas.recurring.read.LabRead
import mx.edu.uttt.rutitas.BuildConfig
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.net.Proxy
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Candidate-only driver HTTP client. Isolated in labInt05; local/emulator hosts only.
 * Mutations are explicit C08 operations. No retry, credential persistence or product endpoint.
 */
data class DriverLocation(val name: String, val lat: Double, val lng: Double)
data class DriverPickup(val location: DriverLocation, val order: Int)
data class DriverPublicationDraft(
    val origin: DriverLocation, val destination: DriverLocation, val recurring: Boolean, val days: List<String>,
    val departureLocalTime: String, val capacity: Int, val priceMinor: Int, val durationMinutes: Int,
    val waitMinutes: Int, val pickups: List<DriverPickup>
)
data class DriverPublicationUpdate(
    val expectedVersion: Long, val capacity: Int? = null, val priceMinor: Int? = null,
    val durationMinutes: Int? = null, val waitMinutes: Int? = null,
    val departureLocalTime: String? = null, val recurring: Boolean? = null, val days: List<String>? = null
)
data class DriverTripSchedule(
    val serviceDate: LocalDate, val departureLocalTime: String, val capacity: Int,
    val durationMinutes: Int, val waitMinutes: Int, val priceMinor: Int,
    val vehicleId: String, val pickupPointIds: List<String>
)

/** Does not retain passenger id, name or pickup point; only status, seat count and timestamps. */
data class LabDriverBooking(val id: String, val tripId: String, val seats: Int,
    val status: String, val createdAtUtc: String, val cancelledAtUtc: String?)
data class LabOwnedPublication(
    val id: String, val version: Long, val status: String, val capacity: Int, val priceMinor: Int,
    val durationMinutes: Int, val waitMinutes: Int, val departureLocalTime: String,
    val recurring: Boolean, val days: List<String>, val pickupPointIds: List<String>
)

sealed class DriverIssuance {
    class Ready internal constructor(internal val owner: RecurringDriverLabClient,
        internal val command: DriverCommand, internal val credential: C08IssueResult.Issued) : DriverIssuance()
    class Rejected(val status: Int, val code: String) : DriverIssuance()
    object Unknown : DriverIssuance()
}
sealed class DriverWriteResult {
    class Saved(val resourceId: String, val version: Long, val replayed: Boolean,
        val pickupPointIds: List<String> = emptyList()) : DriverWriteResult()
    class Rejected(val status: Int, val code: String) : DriverWriteResult()
    object Unknown : DriverWriteResult()
}

/** Private payload holder; its string form cannot disclose request contents or credentials. */
class DriverCommand internal constructor(
    val intent: C08Intent, internal val endpoint: String, internal val expectedStatus: Int,
    private val bytes: ByteArray
) {
    internal fun payload() = bytes.copyOf()
    override fun toString() = "DriverCommand(${intent.operation}, pending)"
}

class RecurringDriverLabClient(
    private val base: HttpUrl,
    private val syntheticBearer: String,
    private val clock: Clock = Clock.systemUTC(),
    private val mutationsEnabled: Boolean = BuildConfig.DRIVER_WRITES_ENABLED
) {
    init {
        require(base.scheme == "http" && base.host in setOf("127.0.0.1", "10.0.2.2"))
        require(base.encodedPath == "/api/v1/" && base.query == null && base.fragment == null)
        require(base.username.isEmpty() && base.password.isEmpty())
        require(syntheticBearer.length in 1..8192 && syntheticBearer.all { it.code in 33..126 })
    }
    private val issuer = C08IssuerClient(base)
    private val zone = ZoneId.of("America/Mexico_City")
    private val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false)
        .followSslRedirects(false).retryOnConnectionFailure(false).callTimeout(10, TimeUnit.SECONDS).build()
    private val validId = Regex("[A-Za-z0-9_-]{1,64}")
    private val timePattern = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")
    private val daysAllowed = setOf("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN")

    fun createPublication(draft: DriverPublicationDraft, intentId: UUID = UUID.randomUUID()): DriverCommand {
        validateDraft(draft)
        val body = JsonObject().apply {
            add("catalogRouteId", com.google.gson.JsonNull.INSTANCE)
            add("origin", locationJson(draft.origin)); add("destination", locationJson(draft.destination))
            addProperty("recurring", draft.recurring); add("days", strings(draft.days))
            addProperty("departureLocalTime", draft.departureLocalTime); addProperty("timeZoneId", "America/Mexico_City")
            addProperty("defaultCapacity", draft.capacity); add("defaultPricePerSeat", money(draft.priceMinor))
            addProperty("defaultOperationalDurationMinutes", draft.durationMinutes)
            addProperty("defaultWaitMinutes", draft.waitMinutes)
            add("pickupPoints", com.google.gson.JsonArray().apply {
                draft.pickups.forEach { pickup -> add(JsonObject().apply {
                    add("location", locationJson(pickup.location)); addProperty("order", pickup.order)
                }) }
            })
        }.toString().toByteArray(Charsets.UTF_8)
        return command(intentId, "CREATE_PUBLICATION", null, "published-routes", 201, body)
    }

    /** Optimistic edit only changes future defaults; it never rewrites existing trips. */
    fun updatePublication(id: String, update: DriverPublicationUpdate, intentId: UUID = UUID.randomUUID()): DriverCommand {
        validResource(id); require(update.expectedVersion in 1L..9007199254740991L)
        update.capacity?.let { require(it in 1..4) }
        update.priceMinor?.let { require(it in 0..10000) }
        update.durationMinutes?.let { require(it in 5..240) }
        update.waitMinutes?.let { require(it in 0..10) }
        update.departureLocalTime?.let { validTime(it) }
        update.days?.let { validDays(it, update.recurring ?: true) }
        require(listOf(update.capacity, update.priceMinor, update.durationMinutes, update.waitMinutes,
            update.departureLocalTime, update.recurring, update.days).any { it != null })
        val body = JsonObject().apply {
            addProperty("expectedVersion", update.expectedVersion)
            update.capacity?.let { addProperty("defaultCapacity", it) }
            update.priceMinor?.let { add("defaultPricePerSeat", money(it)) }
            update.durationMinutes?.let { addProperty("defaultOperationalDurationMinutes", it) }
            update.waitMinutes?.let { addProperty("defaultWaitMinutes", it) }
            update.departureLocalTime?.let { addProperty("departureLocalTime", it) }
            update.recurring?.let { addProperty("recurring", it) }
            update.days?.let { add("days", strings(it)) }
        }.toString().toByteArray(Charsets.UTF_8)
        return command(intentId, "UPDATE_PUBLICATION", id, "published-routes/$id", 200, body)
    }

    /** One explicitly scheduled trip only. PREPARED/replacement and recurrence expansion are excluded. */
    fun scheduleTrip(publicationId: String, schedule: DriverTripSchedule,
                     intentId: UUID = UUID.randomUUID()): DriverCommand {
        validResource(publicationId); validateSchedule(schedule)
        val body = JsonObject().apply {
            addProperty("serviceDate", schedule.serviceDate.toString())
            addProperty("departureLocalTime", schedule.departureLocalTime); addProperty("capacity", schedule.capacity)
            addProperty("operationalDurationMinutes", schedule.durationMinutes)
            addProperty("waitMinutes", schedule.waitMinutes); add("pricePerSeat", money(schedule.priceMinor))
            addProperty("vehicleId", schedule.vehicleId); add("pickupPointIds", strings(schedule.pickupPointIds))
            addProperty("mode", "SCHEDULED")
        }.toString().toByteArray(Charsets.UTF_8)
        return command(intentId, "CREATE_TRIP", publicationId, "published-routes/$publicationId/trips", 201, body)
    }

    fun issue(command: DriverCommand): DriverIssuance {
        if (!mutationsEnabled) return DriverIssuance.Rejected(0, "DRIVER_WRITES_DISABLED")
        return when (val result = issuer.issue(command.intent, syntheticBearer)) {
        is C08IssueResult.Issued -> DriverIssuance.Ready(this, command, result)
        is C08IssueResult.Rejected -> DriverIssuance.Rejected(result.status, result.code)
        C08IssueResult.Unknown -> DriverIssuance.Unknown
        }
    }

    fun ownPublication(publicationId: String): LabRead<LabOwnedPublication> {
        validResource(publicationId)
        val request = Request.Builder().url(requireNotNull(base.resolve("published-routes/$publicationId")))
            .header("Authorization", "Bearer $syntheticBearer")
            .header("Accept", "application/json, application/problem+json")
            .header("Cache-Control", "no-store").get().build()
        return try {
            client.newCall(request).execute().use { response ->
                val source = response.body?.source() ?: return LabRead.Unavailable
                if (source.request(65537)) return LabRead.Unavailable
                val raw = source.readByteArray()
                C08Fingerprint.canonical("UPDATE_TRIP", "response-validation", raw)
                val json = JsonParser.parseString(raw.toString(Charsets.UTF_8)).asJsonObject
                if (response.code != 200) {
                    val code = parseErrorCode(raw) ?: return LabRead.Unavailable
                    val expected = when (response.code) { 400 -> "INVALID_REQUEST"; 401 -> "UNAUTHENTICATED"
                        403 -> "FORBIDDEN"; 404 -> "NOT_FOUND"; 429 -> "RATE_LIMITED"
                        503 -> "TEMPORARILY_UNAVAILABLE"; else -> null }
                    return if (code == expected) LabRead.Denied(response.code, code) else LabRead.Unavailable
                }
                require(readString(json, "publishedRouteId") == publicationId)
                require(readString(json, "projection") == "OWNER")
                val recurring = json.get("recurring")?.asBoolean ?: error("Missing recurring")
                val days = json.getAsJsonArray("days").map { it.asString }
                validDays(days, recurring)
                val pickups = json.getAsJsonArray("pickupPoints").map { point ->
                    validResource(readString(point.asJsonObject, "pickupPointId")); readString(point.asJsonObject, "pickupPointId")
                }
                require(pickups.isNotEmpty() && pickups.distinct().size == pickups.size)
                val price = json.getAsJsonObject("defaultPricePerSeat")
                require(readString(price, "currency") == "MXN")
                LabRead.Ok(LabOwnedPublication(
                    publicationId, readLong(json, "version", 1L..9007199254740991L), readString(json, "status"),
                    readLong(json, "defaultCapacity", 1L..4L).toInt(), readLong(price, "amountMinor", 0L..10000L).toInt(),
                    readLong(json, "defaultOperationalDurationMinutes", 5L..240L).toInt(),
                    readLong(json, "defaultWaitMinutes", 0L..10L).toInt(), readString(json, "departureLocalTime"),
                    recurring, days, pickups))
            }
        } catch (_: IOException) { LabRead.Unavailable } catch (_: RuntimeException) { LabRead.Unavailable }
    }

    /** Submit/recover requires the original Ready handle. Never retries automatically. */
    fun submit(ready: DriverIssuance.Ready): DriverWriteResult {
        if (!mutationsEnabled) return DriverWriteResult.Rejected(0, "DRIVER_WRITES_DISABLED")
        require(ready.owner === this) { "Credential belongs to another local session" }
        val command = ready.command
        val bytes = command.payload()
        val delegate = object : RequestBody() {
            override fun contentType() = "application/json".toMediaType()
            override fun contentLength() = bytes.size.toLong()
            override fun writeTo(sink: BufferedSink) { sink.write(bytes) }
            override fun isOneShot() = true
        }
        val builder = Request.Builder().url(requireNotNull(base.resolve(command.endpoint)))
            .header("Authorization", "Bearer $syntheticBearer")
            .header("Idempotency-Key", ready.credential.credential)
            .header("Accept", "application/json, application/problem+json")
        val request = when (command.intent.operation) {
            "UPDATE_PUBLICATION" -> builder.patch(delegate).build()
            "CREATE_PUBLICATION", "CREATE_TRIP" -> builder.post(delegate).build()
            else -> error("Unsupported driver mutation")
        }
        return try {
            client.newCall(request).execute().use { response ->
                val source = response.body?.source() ?: return DriverWriteResult.Unknown
                if (source.request(65537)) return DriverWriteResult.Unknown
                val raw = source.readByteArray()
                if (response.code == command.expectedStatus) {
                    val replayed = response.headers("Idempotency-Replayed").singleOrNull()?.toBooleanStrictOrNull()
                        ?: return DriverWriteResult.Unknown
                    C08Fingerprint.canonical("UPDATE_TRIP", "response-validation", raw)
                    val json = JsonParser.parseString(raw.toString(Charsets.UTF_8)).asJsonObject
                    val idField = if (command.intent.operation == "CREATE_TRIP") "tripInstanceId" else "publishedRouteId"
                    val resourceId = readString(json, idField)
                    val expectedResource = command.intent.resourceId
                    if (expectedResource != null && command.intent.operation == "CREATE_TRIP" &&
                        readString(json, "publishedRouteId") != expectedResource) return DriverWriteResult.Unknown
                    val version = readLong(json, "version", 1L..9007199254740991L)
                    val pickupIds = if (command.intent.operation == "CREATE_PUBLICATION" ||
                        command.intent.operation == "UPDATE_PUBLICATION") {
                        val points = json.getAsJsonArray("pickupPoints")
                        points.map { p -> readString(p.asJsonObject, "pickupPointId").also(::validResource) }
                            .also { require(it.isNotEmpty() && it.distinct().size == it.size) }
                    } else emptyList()
                    DriverWriteResult.Saved(resourceId, version, replayed, pickupIds)
                } else {
                    val code = parseErrorCode(raw) ?: return DriverWriteResult.Unknown
                    val allowed = when (response.code) {
                        400 -> setOf("INVALID_REQUEST", "LIMIT_EXCEEDED", "INVALID_IDEMPOTENCY_KEY")
                        401 -> setOf("UNAUTHENTICATED"); 403 -> setOf("FORBIDDEN"); 404 -> setOf("NOT_FOUND")
                        409 -> setOf("IDEMPOTENCY_KEY_REUSED", "IDEMPOTENCY_KEY_EXPIRED", "VERSION_CONFLICT",
                            "INSUFFICIENT_VEHICLE_CAPACITY", "INVALID_LOCATION", "PUBLICATION_INACTIVE",
                            "OUTSIDE_HORIZON", "RESOURCE_CONFLICT", "OPERATION_IN_PROGRESS", "RESULT_UNKNOWN")
                        429 -> setOf("RATE_LIMITED"); else -> emptySet()
                    }
                    if (code in allowed) DriverWriteResult.Rejected(response.code, code) else DriverWriteResult.Unknown
                }
            }
        } catch (_: IOException) { DriverWriteResult.Unknown }
          catch (_: RuntimeException) { DriverWriteResult.Unknown }
    }

    /** Owner-only candidate projection. Identity/name/pickup are validated but never retained or rendered. */
    fun driverBookings(tripId: String, page: Int = 1, size: Int = 20): LabRead<LabPage<LabDriverBooking>> {
        validResource(tripId); require(page >= 1 && size in 1..100)
        val endpoint = requireNotNull(base.resolve("trips/$tripId/bookings"))!!.newBuilder()
            .addQueryParameter("page", page.toString()).addQueryParameter("pageSize", size.toString()).build()
        val request = Request.Builder().url(endpoint).header("Authorization", "Bearer $syntheticBearer")
            .header("Accept", "application/json, application/problem+json")
            .header("Cache-Control", "no-store").get().build()
        return try {
            client.newCall(request).execute().use { response ->
                val source = response.body?.source() ?: return LabRead.Unavailable
                if (source.request(65537)) return LabRead.Unavailable
                val raw = source.readByteArray()
                C08Fingerprint.canonical("UPDATE_TRIP", "response-validation", raw)
                val json = JsonParser.parseString(raw.toString(Charsets.UTF_8)).asJsonObject
                if (response.code != 200) {
                    val code = parseErrorCode(raw) ?: return LabRead.Unavailable
                    val expected = when (response.code) { 400 -> "INVALID_REQUEST"; 401 -> "UNAUTHENTICATED"
                        403 -> "FORBIDDEN"; 404 -> "NOT_FOUND"; 429 -> "RATE_LIMITED"
                        503 -> "TEMPORARILY_UNAVAILABLE"; else -> null }
                    return if (code == expected) LabRead.Denied(response.code, code) else LabRead.Unavailable
                }
                val actualPage = readLong(json, "page", 1L..Int.MAX_VALUE.toLong()).toInt()
                val actualSize = readLong(json, "pageSize", 1L..100L).toInt()
                val total = readLong(json, "total", 0L..1000L).toInt()
                val pages = readLong(json, "totalPages", 0L..1000L).toInt()
                require(actualPage == page && actualSize == size && pages == (total + size - 1) / size)
                val items = json.getAsJsonArray("items").map { parseDriverBooking(it.asJsonObject, tripId) }
                val expectedCount = (total.toLong() - (page.toLong() - 1) * size).coerceIn(0L, size.toLong()).toInt()
                require(items.size == expectedCount && items.map { it.id }.distinct().size == items.size)
                LabRead.Ok(LabPage(items, page, size, total, pages))
            }
        } catch (_: IOException) { LabRead.Unavailable } catch (_: RuntimeException) { LabRead.Unavailable }
    }

    private fun parseDriverBooking(o: JsonObject, requestedTrip: String): LabDriverBooking {
        val id = readString(o, "bookingId"); validResource(id)
        require(readString(o, "tripInstanceId") == requestedTrip)
        val seats = readLong(o, "seats", 1L..4L).toInt()
        val status = readString(o, "status"); require(status == "CONFIRMED" || status == "CANCELLED")
        val created = readString(o, "createdAtUtc"); java.time.Instant.parse(created)
        val cancelledValue = o.get("cancelledAtUtc")
        val cancelled = if (cancelledValue == null || cancelledValue.isJsonNull) null else {
            require(cancelledValue.isJsonPrimitive && cancelledValue.asJsonPrimitive.isString)
            cancelledValue.asString.also { java.time.Instant.parse(it) }
        }
        if (status == "CONFIRMED") {
            require(cancelled == null)
            // Required by candidate schema; immediately discarded. Never include in model/UI/log.
            validResource(readString(o, "passengerId")); validResource(readString(o, "pickupPointId"))
            o.get("passengerDisplayName")?.let { require(it.isJsonPrimitive && it.asJsonPrimitive.isString && it.asString.length in 1..100) }
        } else {
            require(cancelled != null && !o.has("passengerId") && !o.has("passengerDisplayName") && !o.has("pickupPointId"))
        }
        return LabDriverBooking(id, requestedTrip, seats, status, created, cancelled)
    }

    private fun validateDraft(d: DriverPublicationDraft) {
        validateLocation(d.origin); validateLocation(d.destination); require(d.origin != d.destination)
        validTime(d.departureLocalTime); validDays(d.days, d.recurring)
        require(d.capacity in 1..4 && d.priceMinor in 0..10000 && d.durationMinutes in 5..240 && d.waitMinutes in 0..10)
        require(d.pickups.size in 1..20 && d.pickups.map { it.order }.sorted() == d.pickups.indices.toList())
        d.pickups.forEach { validateLocation(it.location) }
    }
    private fun validateSchedule(s: DriverTripSchedule) {
        validTime(s.departureLocalTime); require(s.capacity in 1..4 && s.durationMinutes in 5..240 && s.waitMinutes in 0..10)
        require(s.priceMinor in 0..10000); validResource(s.vehicleId)
        require(s.pickupPointIds.size in 1..20 && s.pickupPointIds.distinct().size == s.pickupPointIds.size)
        s.pickupPointIds.forEach(::validResource)
        val today = LocalDate.now(clock.withZone(zone))
        require(ChronoUnit.DAYS.between(today, s.serviceDate) in 0L..29L)
        val departure = LocalDateTime.of(s.serviceDate, LocalTime.parse(s.departureLocalTime)).atZone(zone).toInstant()
        require(departure.isAfter(clock.instant().plus(15, ChronoUnit.MINUTES)))
    }
    private fun validateLocation(l: DriverLocation) {
        require(l.name.isNotBlank() && l.name.length <= 160)
        require(l.lat.isFinite() && l.lat in -90.0..90.0 && l.lng.isFinite() && l.lng in -180.0..180.0)
    }
    private fun validDays(days: List<String>, recurring: Boolean) {
        require(days.distinct().size == days.size && days.all { it in daysAllowed })
        require(if (recurring) days.isNotEmpty() else days.isEmpty())
    }
    private fun validTime(value: String) { require(timePattern.matches(value)); LocalTime.parse(value) }
    private fun validResource(value: String) { require(validId.matches(value)) }
    private fun locationJson(v: DriverLocation) = JsonObject().apply {
        addProperty("name", v.name); addProperty("lat", v.lat); addProperty("lng", v.lng)
    }
    private fun money(minor: Int) = JsonObject().apply { addProperty("amountMinor", minor); addProperty("currency", "MXN") }
    private fun strings(values: List<String>) = com.google.gson.JsonArray().apply { values.forEach { add(it) } }
    private fun command(id: UUID, operation: String, resource: String?, endpoint: String,
                        status: Int, bytes: ByteArray): DriverCommand {
        require(id != UUID(0, 0)); resource?.let(::validResource)
        // Ensure request is valid UTF-8 JSON before fingerprinting and preserve identical bytes on submit.
        val parsed = JsonParser.parseString(bytes.toString(Charsets.UTF_8)).asJsonObject
        require(parsed.size() in 1..32)
        val intent = C08Intent.prepare(id, operation, resource, bytes.copyOf())
        return DriverCommand(intent, endpoint, status, bytes.copyOf())
    }
    private fun readString(o: JsonObject, key: String): String {
        val v = o.get(key); require(v != null && v.isJsonPrimitive && v.asJsonPrimitive.isString); return v.asString
    }
    private fun readLong(o: JsonObject, key: String, bounds: LongRange): Long {
        val v = o.get(key); require(v != null && v.isJsonPrimitive && v.asJsonPrimitive.isNumber)
        return v.asBigDecimal.longValueExact().also { require(it in bounds) }
    }
    private fun parseErrorCode(bytes: ByteArray): String? = try {
        val o = JsonParser.parseString(bytes.toString(Charsets.UTF_8)).asJsonObject
        o.get("code")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
    } catch (_: RuntimeException) { null }
}
