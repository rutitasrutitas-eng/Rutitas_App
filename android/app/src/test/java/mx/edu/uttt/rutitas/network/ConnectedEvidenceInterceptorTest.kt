package mx.edu.uttt.rutitas.network

import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.data.BackendSessionState
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** ANDROID-071.22: el registro de evidencia no filtra secretos ni cuerpos. */
class ConnectedEvidenceInterceptorTest {

    private val server = MockWebServer().apply { start() }
    private val session = BackendSessionState().apply {
        beginSession(BackendUserDto("acct-synthetic-a", "a@example.invalid", "Sintetica A", null, "USER", "2026-12-09T00:00:00Z"))
    }
    private val lines = mutableListOf<String>()
    private val client = OkHttpClient.Builder()
        .callTimeout(5, TimeUnit.SECONDS)
        .addInterceptor(ConnectedEvidenceInterceptor(session, { lines += it }, { 0L }))
        .build()

    @After fun tearDown() = server.shutdown()

    private fun get(path: String) = client.newCall(
        Request.Builder().url(server.url(path)).header("Authorization", "Bearer secret-jwt-value").build()
    ).execute().close()

    @Test fun getRecordsHttpCacheProjectionTotalAndIdsWithoutSecrets() {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .addHeader("Cache-Control", "no-store")
                .addHeader("Content-Type", "application/json; charset=utf-8")
                .setBody("""{"items":[{"bookingId":"bk_1","tripInstanceId":"trip_9","acceptedConditions":{"driver":{"displayName":"Nombre Privado"}}}],"page":1,"pageSize":20,"total":1,"totalPages":1,"projection":"owner"}""")
        )
        get("/api/v1/bookings/me?page=1&pageSize=20")
        val line = lines.single()
        assertTrue(line, line.contains("method=GET path=/api/v1/bookings/me?page=1&pageSize=20 http=200 cacheControl=no-store"))
        assertTrue(line, line.contains("projection=owner total=1"))
        assertTrue(line, line.contains("ids=bookingId:bk_1,tripInstanceId:trip_9"))
        assertTrue(line, line.contains("account=" + ConnectedEvidenceInterceptor.fingerprint("acct-synthetic-a")))
        listOf("secret-jwt-value", "Bearer", "Nombre Privado", "acct-synthetic-a", "localhost", "127.0.0.1", server.hostName)
            .forEach { assertFalse("Fuga '$it': $line", line.contains(it)) }
    }

    @Test fun queryValuesOtherThanPagingAreHidden() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"items":[],"total":0}"""))
        get("/api/v1/maps/geocode?q=Calle%20Privada%2012&latitude=19.43&longitude=-99.13&page=1")
        val line = lines.single()
        assertTrue(line, line.contains("path=/api/v1/maps/geocode?q=*&latitude=*&longitude=*&page=1"))
        listOf("Calle", "19.43", "-99.13").forEach { assertFalse("Fuga '$it': $line", line.contains(it)) }
    }

    @Test fun everyLineUsesOnlyTheClosedListOfFields() {
        server.enqueue(MockResponse().setResponseCode(200).addHeader("Cache-Control", "no-store")
            .setBody("""{"items":[{"publishedRouteId":"pub_1"}],"total":1,"projection":"public"}"""))
        server.enqueue(MockResponse().setResponseCode(401).addHeader("X-Debug", "interno"))
        get("/api/v1/published-routes?scope=visible&page=1")
        get("/api/v1/users/me")
        assertEquals(2, lines.size)
        lines.forEach { line ->
            val keys = line.split(" ").map { it.substringBefore("=") }.toSet()
            assertTrue("Campos no permitidos en: $line", ConnectedEvidenceInterceptor.FIELDS.containsAll(keys))
            assertFalse(line, line.contains("X-Debug") || line.contains("interno"))
        }
    }

    @Test fun pathSegmentsThatAreNotSyntheticIdsAreHidden() {
        server.enqueue(MockResponse().setResponseCode(404))
        get("/api/v1/users/persona@example.invalid/fotos")
        val line = lines.single()
        assertTrue(line, line.contains("path=/api/v1/users/*/fotos"))
        assertFalse(line, line.contains("persona"))
    }

    @Test fun unusualCacheControlValuesAreMasked() {
        server.enqueue(MockResponse().setResponseCode(200).addHeader("Cache-Control", "private; nota=\"cuenta 12\"").setBody("{}"))
        get("/api/v1/published-routes")
        assertTrue(lines.single(), lines.single().contains("cacheControl=*"))
    }

    @Test fun missingCacheControlIsReported() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"items":[],"total":0}"""))
        get("/api/v1/published-routes")
        assertTrue(lines.single().contains("cacheControl=(ausente)"))
    }

    @Test fun authenticationBodiesAreNeverRead() {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"accessToken":"jwt-del-login","total":5}"""))
        client.newCall(
            Request.Builder().url(server.url("/api/v1/auth/login")).post("""{"password":"x"}""".toRequestBody()).build()
        ).execute().close()
        val line = lines.single()
        assertFalse(line, line.contains("jwt-del-login"))
        assertFalse(line, line.contains("total="))
        assertTrue(line, line.contains("method=POST path=/api/v1/auth/login http=200"))
    }

    @Test fun errorsAreRecordedWithoutBody() {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"detail":"bookingId bk_secret"}"""))
        get("/api/v1/trips/trip_x")
        val line = lines.single()
        assertTrue(line, line.contains("http=404"))
        assertFalse(line, line.contains("bk_secret"))
    }

    @Test fun onlyTheConnectedLabVariantEnablesTheLog() {
        assertEquals(
            BuildConfig.BUILD_TYPE == "labAzureReads" || BuildConfig.BUILD_TYPE == "labAzureMapsQa",
            BuildConfig.CONNECTED_EVIDENCE_LOG
        )
    }
}
