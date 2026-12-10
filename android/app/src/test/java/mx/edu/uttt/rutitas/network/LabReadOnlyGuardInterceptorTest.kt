package mx.edu.uttt.rutitas.network

import mx.edu.uttt.rutitas.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Candado de solo lectura de labAzureReads (solicitud de Coordinacion, 10-dic).
 * Las solicitudes prohibidas nunca llegan al servidor simulado.
 */
class LabReadOnlyGuardInterceptorTest {

    private val server = MockWebServer().apply { start() }
    private val blocked = mutableListOf<String>()
    // MockWebServer usa HTTP; el requisito HTTPS se prueba aparte.
    private val client = OkHttpClient.Builder()
        .addInterceptor(LabReadOnlyGuardInterceptor(server.url("/"), requireHttps = false) { blocked += it })
        .retryOnConnectionFailure(false)
        .build()
    private val json = "application/json".toMediaType()

    @After fun tearDown() = server.shutdown()

    private fun call(method: String, path: String, withBody: Boolean = method != "GET" && method != "DELETE"): Int? {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        val body = if (withBody) """{"synthetic":true}""".toRequestBody(json) else null
        val request = Request.Builder().url(server.url("/api/v1/$path")).method(method, body).build()
        return try {
            client.newCall(request).execute().use { it.code }
        } catch (_: LabReadOnlyBlockedException) {
            null
        }
    }

    @Test fun theSevenAuthorizedReadsReachTheServer() {
        val reads = listOf(
            "published-routes?scope=visible&page=1",
            "published-routes/route-synthetic-1",
            "published-routes/route-synthetic-1/trips?from=2026-12-10&to=2026-12-10",
            "trips/trip-synthetic-1",
            "trips/trip-synthetic-1/bookings",
            "bookings/me?page=1",
            "users/me"
        )
        reads.forEach { assertEquals("GET $it", 200, call("GET", it)) }
        assertEquals(7, server.requestCount)
        assertTrue(blocked.isEmpty())
    }

    @Test fun loginAndLogoutAreAllowed() {
        assertEquals(200, call("POST", "auth/login"))
        assertEquals(200, call("POST", "auth/logout"))
        assertEquals(2, server.requestCount)
    }

    @Test fun forbiddenOperationsNeverLeaveTheDevice() {
        val forbidden = listOf(
            "PATCH" to "users/me",
            "POST" to "auth/register",
            "DELETE" to "users/me",
            "DELETE" to "users/me/photo",
            "POST" to "users/me/photo",
            "POST" to "published-routes",
            "PATCH" to "published-routes/route-synthetic-1",
            "POST" to "published-routes/route-synthetic-1/trips",
            "PATCH" to "trips/trip-synthetic-1",
            "POST" to "trips/trip-synthetic-1/cancel",
            "POST" to "trips/trip-synthetic-1/bookings",
            "POST" to "bookings/booking-synthetic-1/cancel",
            "POST" to "idempotency/keys",
            "POST" to "vehicles",
            "POST" to "maps/directions",
            "POST" to "moderation/text",
            "PUT" to "users/me"
        )
        forbidden.forEach { (method, path) -> assertEquals("$method $path", null, call(method, path)) }
        assertEquals("Ninguna solicitud prohibida debe llegar al servidor", 0, server.requestCount)
        assertEquals(forbidden.size, blocked.size)
    }

    @Test fun readsOutsideTheAuthorizedSevenAreBlocked() {
        listOf("routes", "routes/r1", "users/me/photo", "vehicles/me?scope=eligible", "maps/search?q=Tula", "users/other-user")
            .forEach { assertEquals("GET $it", null, call("GET", it)) }
        assertEquals(0, server.requestCount)
    }

    @Test fun pathTricksAreBlocked() {
        assertEquals(null, call("GET", "published-routes/..%2Fusers"))
        assertEquals(null, call("GET", "trips/a/b/c"))
        assertEquals(0, server.requestCount)
        assertFalse(LabReadOnlyGuardInterceptor.isAllowed("GET", "users/me/extra"))
        assertEquals(null, LabReadOnlyGuardInterceptor.relativePath("/otra/ruta"))
        assertEquals("El prefijo debe estar al inicio", null, LabReadOnlyGuardInterceptor.relativePath("/proxy/api/v1/users/me"))
    }

    private fun guarded(origin: okhttp3.HttpUrl?, requireHttps: Boolean) = OkHttpClient.Builder()
        .addInterceptor(LabReadOnlyGuardInterceptor(origin, requireHttps) { blocked += it })
        .retryOnConnectionFailure(false)
        .build()

    private fun get(c: OkHttpClient, path: String): Int? {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        return try {
            c.newCall(Request.Builder().url(server.url(path)).build()).execute().use { it.code }
        } catch (_: LabReadOnlyBlockedException) {
            null
        }
    }

    @Test fun plainHttpIsBlockedWhenHttpsIsRequired() {
        assertEquals(null, get(guarded(server.url("/"), requireHttps = true), "/api/v1/users/me"))
        assertEquals(0, server.requestCount)
    }

    @Test fun otherHostOrPortIsBlocked() {
        assertEquals(null, get(guarded("http://otro-host.invalid:${server.port}/".toHttpUrl(), false), "/api/v1/users/me"))
        assertEquals(null, get(guarded("http://${server.hostName}:${server.port + 1}/".toHttpUrl(), false), "/api/v1/users/me"))
        assertEquals(0, server.requestCount)
    }

    @Test fun missingOriginBlocksEverything() {
        assertEquals(null, get(guarded(null, false), "/api/v1/users/me"))
        assertEquals(0, server.requestCount)
        assertTrue(blocked.single().contains("origin=not-authorized"))
    }

    @Test fun prefixMustBeAtTheStart() {
        assertEquals(null, get(client, "/proxy/api/v1/users/me"))
        assertEquals(0, server.requestCount)
    }

    @Test fun blockedLogHasNoIdsQueryOrHost() {
        call("PATCH", "trips/trip-secret-123?token=abc")
        val line = blocked.single()
        assertEquals("BLOCKED method=PATCH path=trips/{x}", line)
        assertFalse(line.contains("trip-secret-123"))
        assertFalse(line.contains("token"))
        assertFalse(line.contains(server.hostName))
    }

    @Test fun blockedOperationShowsSafeMessageNotOffline() {
        val info = BackendErrorHandler.from(LabReadOnlyBlockedException())
        assertTrue(info.message.contains("solo lectura"))
        assertFalse(info.message == BackendErrorHandler.OFFLINE)
    }

    @Test fun guardIsEnabledOnlyInConnectedLabVariants() {
        assertEquals(
            BuildConfig.BUILD_TYPE == "labAzureReads" || BuildConfig.BUILD_TYPE == "labAzureMapsQa",
            BuildConfig.LAB_READ_ONLY_GUARD
        )
        assertEquals(BuildConfig.BUILD_TYPE == "labAzureMapsQa", BuildConfig.MAPS_REAL_ENABLED)
        assertEquals(
            if (BuildConfig.BUILD_TYPE == "labAzureMapsQa") "MAPS_QA" else "SEVEN_READS",
            BuildConfig.LAB_GUARD_PROFILE
        )
    }

    // ---- Perfil MAPS_QA (ventana de mapas, variante separada) ----

    private val mapsClient = OkHttpClient.Builder()
        .addInterceptor(LabReadOnlyGuardInterceptor(server.url("/"), requireHttps = false, profile = LabGuardProfile.MAPS_QA) { blocked += it })
        .retryOnConnectionFailure(false)
        .build()

    private fun mapsCall(method: String, path: String): Int? {
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        val body = if (method != "GET" && method != "DELETE") """{"synthetic":true}""".toRequestBody(json) else null
        return try {
            mapsClient.newCall(Request.Builder().url(server.url("/api/v1/$path")).method(method, body).build()).execute().use { it.code }
        } catch (_: LabReadOnlyBlockedException) {
            null
        }
    }

    @Test fun mapsProfileAllowsOnlyTheFourMapOperationsAndSession() {
        listOf("GET" to "maps/search?q=Tula", "GET" to "maps/geocode?address=Tula", "GET" to "maps/reverse-geocode?latitude=20&longitude=-99",
            "POST" to "maps/directions", "POST" to "auth/login", "POST" to "auth/logout", "GET" to "users/me")
            .forEach { (m, p) -> assertEquals("$m $p", 200, mapsCall(m, p)) }
        assertEquals(7, server.requestCount)
    }

    @Test fun mapsProfileBlocksReadsWritesAndEverythingElse() {
        listOf("GET" to "published-routes", "GET" to "bookings/me", "GET" to "trips/t1", "PATCH" to "users/me",
            "POST" to "auth/register", "DELETE" to "users/me", "POST" to "trips/t1/bookings", "POST" to "maps/search",
            "GET" to "maps/directions", "POST" to "moderation/text")
            .forEach { (m, p) -> assertEquals("$m $p", null, mapsCall(m, p)) }
        assertEquals(0, server.requestCount)
    }

    @Test fun sevenReadsProfileStillBlocksMaps() {
        assertFalse(LabReadOnlyGuardInterceptor.isAllowed("GET", "maps/search"))
        assertFalse(LabReadOnlyGuardInterceptor.isAllowed("POST", "maps/directions"))
        assertEquals(LabGuardProfile.SEVEN_READS, LabGuardProfile.from("desconocido"))
    }
}
