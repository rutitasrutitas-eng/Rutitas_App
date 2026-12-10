package mx.edu.uttt.rutitas.recurring.read

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import mx.edu.uttt.rutitas.recurring.c08.C08Fingerprint
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.Proxy
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/** Read-only projections of candidate v0.3, never authorization or local seat accounting. */
data class LabPage<T>(val items: List<T>, val page: Int, val pageSize: Int, val total: Int, val totalPages: Int)
data class LabPublication(val id: String, val origin: String, val destination: String, val status: String, val version: Long)
data class LabPickup(val id: String, val name: String)
data class LabTrip(val id: String, val publicationId: String, val departure: Instant, val capacity: Int,
    val availableSeats: Int, val status: String, val bookingEnabled: Boolean, val conditionsVersion: Long,
    val priceMinor: Int, val pickupPoints: List<LabPickup>)
data class LabBooking(val id: String, val tripId: String, val seats: Int, val status: String,
    val acceptedConditionsVersion: Long, val pickupPointId: String, val totalMinor: Int)
sealed class LabRead<out T> {
    class Ok<T>(val value: T) : LabRead<T>()
    class Denied(val status: Int, val code: String) : LabRead<Nothing>()
    object Unavailable : LabRead<Nothing>()
}

/** Local synthetic session only. Blocking: call off the main thread. Discard on logout.
 * No caching, automatic fallback to Room, or writes. A failed read is not an empty result.
 */
class RecurringReadLabClient(private val base: HttpUrl, private val syntheticBearer: String) {
    init {
        require(base.scheme == "http" && base.host in setOf("127.0.0.1", "10.0.2.2"))
        require(base.encodedPath == "/api/v1/" && base.query == null && base.fragment == null)
        require(base.username.isEmpty() && base.password.isEmpty())
        require(syntheticBearer.length in 1..8192 && syntheticBearer.all { it.code in 33..126 })
    }
    private val client = OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false)
        .followSslRedirects(false).retryOnConnectionFailure(false).callTimeout(10, TimeUnit.SECONDS).build()
    private val validId = Regex("[A-Za-z0-9_-]{1,64}")
    private fun id(value: String): String = value.also { require(validId.matches(it)) }
    private fun url(path: String) = requireNotNull(base.resolve(path)).newBuilder()
    private fun paging(builder: HttpUrl.Builder, page: Int, size: Int): HttpUrl {
        require(page >= 1 && size in 1..100)
        return builder.addQueryParameter("page", page.toString()).addQueryParameter("pageSize", size.toString()).build()
    }
    fun publications(own: Boolean = false, page: Int = 1, size: Int = 20): LabRead<LabPage<LabPublication>> =
        get(paging(url("published-routes").addQueryParameter("scope", if (own) "mine" else "visible"), page, size)) {
            parsePage(it, page, size, ::publication) { p -> p.id }
        }
    fun trips(publicationId: String, from: LocalDate, to: LocalDate, page: Int = 1, size: Int = 20): LabRead<LabPage<LabTrip>> {
        id(publicationId); require(ChronoUnit.DAYS.between(from, to) in 0L..29L)
        require(from.year in 1..9999 && to.year in 1..9999)
        val endpoint = paging(url("published-routes/$publicationId/trips").addQueryParameter("from", from.toString())
            .addQueryParameter("to", to.toString()), page, size)
        return get(endpoint) { parsePage(it, page, size, { row -> trip(row).also { t -> require(t.publicationId == publicationId) } }) { t -> t.id } }
    }
    fun tripDetail(tripId: String): LabRead<LabTrip> = get(url("trips/${id(tripId)}").build()) {
        trip(it).also { t -> require(t.id == tripId) }
    }
    fun myBookings(page: Int = 1, size: Int = 20): LabRead<LabPage<LabBooking>> =
        get(paging(url("bookings/me"), page, size)) { parsePage(it, page, size, ::booking) { b -> b.id } }

    private fun <T> get(endpoint: HttpUrl, decode: (JsonObject) -> T): LabRead<T> {
        val request = Request.Builder().url(endpoint).header("Authorization", "Bearer $syntheticBearer")
            .header("Accept", "application/json, application/problem+json").header("Cache-Control", "no-store").get().build()
        return try {
            client.newCall(request).execute().use { response ->
                val source = response.body?.source() ?: return LabRead.Unavailable
                if (source.request(65537)) return LabRead.Unavailable
                val raw = source.readByteArray()
                C08Fingerprint.canonical("UPDATE_TRIP", "response-validation", raw)
                val obj = JsonParser.parseString(raw.toString(Charsets.UTF_8)).asJsonObject
                if (response.code == 200) LabRead.Ok(decode(obj))
                else {
                    val code = str(obj, "code")
                    val expected = when (response.code) {
                        400 -> "INVALID_REQUEST"; 401 -> "UNAUTHENTICATED"; 403 -> "FORBIDDEN"
                        404 -> "NOT_FOUND"; 429 -> "RATE_LIMITED"; 503 -> "TEMPORARILY_UNAVAILABLE"; else -> null
                    }
                    if (code == expected) LabRead.Denied(response.code, code) else LabRead.Unavailable
                }
            }
        } catch (_: IOException) { LabRead.Unavailable } catch (_: RuntimeException) { LabRead.Unavailable }
    }
    private fun str(o: JsonObject, key: String): String {
        val v = o.get(key); require(v.isJsonPrimitive && v.asJsonPrimitive.isString); return v.asString
    }
    private fun num(o: JsonObject, key: String, range: LongRange): Long {
        val v = o.get(key); require(v.isJsonPrimitive && v.asJsonPrimitive.isNumber)
        return v.asBigDecimal.longValueExact().also { require(it in range) }
    }
    private fun int(o: JsonObject, key: String, max: Int, min: Int = 0) = num(o, key, min.toLong()..max.toLong()).toInt()
    private fun version(o: JsonObject, key: String) = num(o, key, 1L..9007199254740991L)
    private fun money(o: JsonObject, max: Int): Int {
        require(str(o, "currency") == "MXN"); return int(o, "amountMinor", max)
    }
    private fun location(o: JsonObject) = str(o, "name").also { require(it.isNotBlank()) }
    private fun publication(o: JsonObject) = LabPublication(id(str(o, "publishedRouteId")),
        location(o.getAsJsonObject("origin")), location(o.getAsJsonObject("destination")), str(o, "status"), version(o, "version"))
    private fun trip(o: JsonObject): LabTrip {
        val capacity = int(o, "capacity", 4, 1); val available = int(o, "availableSeats", capacity)
        require(int(o, "occupiedSeats", capacity) + available == capacity)
        val status = str(o, "status"); require(status in setOf("SCHEDULED", "PREPARED", "DISCARDED", "CANCELLED", "COMPLETED"))
        val enabled = o.get("bookingEnabled"); require(enabled.isJsonPrimitive && enabled.asJsonPrimitive.isBoolean)
        require(!enabled.asBoolean || (available > 0 && status == "SCHEDULED"))
        val pickups = o.getAsJsonArray("pickupPoints").map { val p = it.asJsonObject; LabPickup(id(str(p, "pickupPointId")), location(p.getAsJsonObject("location"))) }
        require(pickups.size in 1..20 && pickups.map { it.id }.distinct().size == pickups.size)
        return LabTrip(id(str(o, "tripInstanceId")), id(str(o, "publishedRouteId")), Instant.parse(str(o, "departureAtUtc")),
            capacity, available, status, enabled.asBoolean, version(o, "conditionsVersion"), money(o.getAsJsonObject("pricePerSeat"), 10000), pickups)
    }
    private fun booking(o: JsonObject): LabBooking {
        val seats = int(o, "seats", 4, 1); val status = str(o, "status"); require(status in setOf("CONFIRMED", "CANCELLED"))
        val accepted = o.getAsJsonObject("acceptedConditions"); require(int(accepted, "seats", 4, 1) == seats)
        val total = money(accepted.getAsJsonObject("total"), 40000)
        require(total == seats * money(accepted.getAsJsonObject("pricePerSeat"), 10000))
        return LabBooking(id(str(o, "bookingId")), id(str(o, "tripInstanceId")), seats, status,
            version(accepted, "conditionsVersion"), id(str(accepted.getAsJsonObject("pickupPoint"), "pickupPointId")), total)
    }
    private fun <T> parsePage(o: JsonObject, page: Int, size: Int, decode: (JsonObject) -> T, key: (T) -> String): LabPage<T> {
        require(int(o, "page", Int.MAX_VALUE, 1) == page && int(o, "pageSize", 100, 1) == size)
        val total = int(o, "total", 1000); val pages = int(o, "totalPages", 1000)
        require(pages == (total + size - 1) / size)
        val values = o.getAsJsonArray("items").map { decode(it.asJsonObject) }
        val expected = (total.toLong() - (page.toLong() - 1) * size).coerceIn(0L, size.toLong()).toInt()
        require(values.size == expected && values.map(key).distinct().size == values.size)
        return LabPage(values, page, size, total, pages)
    }
}
