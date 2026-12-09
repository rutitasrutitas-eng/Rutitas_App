package mx.edu.uttt.rutitas.profilephoto

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendRecurringSessionInterceptor
import mx.edu.uttt.rutitas.network.BackendUserDto
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.time.Instant
import java.util.concurrent.TimeUnit

/**
 * Pruebas locales con MockWebServer segun el contrato candidato de Mark.
 * No acreditan la moderacion real ni Azure Testing.
 */
class ProfilePhotoRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var session: BackendSessionState
    private lateinit var tokenStore: SecureTokenStore
    private lateinit var api: ProfilePhotoApiService
    private var clock = 0L

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun segment(marker: Int, payload: ByteArray): ByteArray {
        val length = payload.size + 2
        return bytes(0xFF, marker, length shr 8, length and 0xFF) + payload
    }

    /** JPEG sintetico con ubicacion GPS en Exif. */
    private val photoWithGps = bytes(0xFF, 0xD8) +
        segment(0xE0, "JFIF\u0000\u0001\u0002".toByteArray()) +
        segment(0xE1, "Exif\u0000\u0000GPSLatitude 20.05 N".toByteArray()) +
        segment(0xDB, ByteArray(65) { 1 }) +
        segment(0xDA, bytes(1, 1, 0, 0, 0x3F, 0)) +
        bytes(0x12, 0x34, 0x56, 0xFF, 0xD9)

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        session = BackendSessionState().apply { beginSession(user("photo-a")) }
        tokenStore = Mockito.mock(SecureTokenStore::class.java)
        Mockito.`when`(tokenStore.read()).thenReturn("synthetic-token")
        api = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .client(
                OkHttpClient.Builder()
                    .addInterceptor(BackendRecurringSessionInterceptor(session, tokenStore))
                    .followRedirects(false)
                    .retryOnConnectionFailure(false)
                    .callTimeout(500, TimeUnit.MILLISECONDS)
                    .build()
            )
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(ProfilePhotoApiService::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun user(id: String) = BackendUserDto(
        id, "$id@example.invalid", "Synthetic", null, "USER", "2026-01-01T00:00:00Z"
    )

    private fun repository(enabled: Boolean = true) = ProfilePhotoRepository(
        api, session, tokenStore, enabled,
        monotonicMillis = { clock },
        now = { Instant.parse("2026-12-09T12:00:00Z") }
    )

    private fun recorded(): RecordedRequest = server.takeRequest(1, TimeUnit.SECONDS)!!

    private fun reason(result: ProfilePhotoResult) =
        (result as ProfilePhotoResult.Failure).reason

    private fun status(code: Int, body: String = "", vararg headers: Pair<String, String>) {
        val response = MockResponse().setResponseCode(code).setBody(body)
        headers.forEach { (name, value) -> response.setHeader(name, value) }
        server.enqueue(response)
    }

    private fun upload(repository: ProfilePhotoRepository = repository()) =
        runBlocking { repository.upload(photoWithGps) }

    @Test
    fun uploadsOneImagePartWithSessionAndWithoutLocation() {
        status(200, """{"photoId":"ph_9f2c"}""")

        val result = upload()

        assertEquals(ProfilePhotoResult.Uploaded("ph_9f2c"), result)
        val request = recorded()
        assertEquals("PUT", request.method)
        assertEquals("/api/v1/users/me/photo", request.path)
        assertEquals("Bearer synthetic-token", request.getHeader("Authorization"))
        assertTrue(request.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
        val body = request.body.readString(Charsets.ISO_8859_1)
        assertTrue(body.contains("name=\"image\""))
        assertTrue(body.contains("Content-Type: image/jpeg"))
        assertEquals(1, Regex("Content-Disposition").findAll(body).count())
        assertFalse(body.contains("GPS"))
        assertFalse(body.contains("Exif"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun invalidFilesNeverReachTheServer() = runBlocking {
        val repository = repository()
        assertEquals(ProfilePhotoFailure.EmptyImage, reason(repository.upload(ByteArray(0))))
        assertEquals(
            ProfilePhotoFailure.UnsupportedFormat,
            reason(repository.upload("GIF89a-sintetico".toByteArray()))
        )
        assertEquals(
            ProfilePhotoFailure.InvalidImage,
            reason(repository.upload(photoWithGps.copyOf(20)))
        )
        assertEquals(
            ProfilePhotoFailure.TooLarge,
            reason(repository.upload(photoWithGps + ByteArray(ProfilePhotoPreparer.MAX_BYTES)))
        )
        assertEquals(0, server.requestCount)
    }

    @Test
    fun disabledRepositoryDoesNotSend() {
        assertEquals(ProfilePhotoFailure.Disabled, reason(upload(repository(enabled = false))))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun withoutSessionNothingIsSent() {
        Mockito.`when`(tokenStore.read()).thenReturn(null)
        assertEquals(ProfilePhotoFailure.SessionRequired, reason(upload()))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun policyRejectionShowsTheBackendReason() {
        status(
            422,
            """{"type":"about:blank","title":"Foto rechazada","status":422,
               "code":"PHOTO_POLICY_REJECTED","reason":"La imagen contiene contenido para adultos."}"""
        )

        val failure = reason(upload()) as ProfilePhotoFailure.Rejected

        assertEquals("La imagen contiene contenido para adultos.", failure.reason)
        assertTrue(failure.userMessage.contains("contenido para adultos"))
    }

    @Test
    fun policyRejectionUsesDetailWhenReasonIsMissing() {
        status(422, """{"code":"PHOTO_POLICY_REJECTED","detail":"Contenido violento."}""")
        assertEquals(ProfilePhotoFailure.Rejected("Contenido violento."), reason(upload()))
    }

    @Test
    fun rejectionReasonIsCleanedAndBounded() {
        val long = "x".repeat(400)
        status(422, """{"code":"PHOTO_POLICY_REJECTED","reason":"linea\u0000uno\n\tdos"}""")
        status(422, """{"code":"PHOTO_POLICY_REJECTED","reason":"$long"}""")
        status(422, """{"code":"PHOTO_POLICY_REJECTED","reason":"   "}""")

        assertEquals(ProfilePhotoFailure.Rejected("linea uno dos"), reason(upload()))
        val bounded = (reason(upload()) as ProfilePhotoFailure.Rejected).reason!!
        assertEquals(160, bounded.length)
        assertEquals(ProfilePhotoFailure.Rejected(null), reason(upload()))
    }

    @Test
    fun unprocessableWithoutPolicyCodeIsAnInvalidImage() {
        status(422, """{"code":"OTRO"}""")
        status(422, "no es json")
        assertEquals(ProfilePhotoFailure.InvalidImage, reason(upload()))
        assertEquals(ProfilePhotoFailure.InvalidImage, reason(upload()))
    }

    @Test
    fun contractStatusesMapToSpecificFailures() {
        status(400); status(401); status(413); status(415); status(500)
        assertEquals(ProfilePhotoFailure.InvalidImage, reason(upload()))
        assertEquals(ProfilePhotoFailure.SessionRequired, reason(upload()))
        assertEquals(ProfilePhotoFailure.TooLarge, reason(upload()))
        assertEquals(ProfilePhotoFailure.UnsupportedFormat, reason(upload()))
        assertEquals(ProfilePhotoFailure.Unexpected(500), reason(upload()))
    }

    @Test
    fun rateLimitBlocksUntilRetryAfterWithoutRetrying() {
        val repository = repository()
        status(429, "", "Retry-After" to "20")

        assertEquals(ProfilePhotoFailure.RateLimited(20), reason(upload(repository)))
        clock += 5_000
        assertEquals(ProfilePhotoFailure.RateLimited(15), reason(upload(repository)))
        assertEquals(1, server.requestCount)

        clock += 15_000
        status(200, """{"photoId":"ph_2"}""")
        assertEquals(ProfilePhotoResult.Uploaded("ph_2"), upload(repository))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun rateLimitWithoutHeaderUsesThirtySeconds() {
        status(429)
        assertEquals(ProfilePhotoFailure.RateLimited(30), reason(upload()))
    }

    @Test
    fun moderationUnavailableHonorsRetryAfterOnlyWhenPresent() {
        val repository = repository()
        status(503)
        assertEquals(ProfilePhotoFailure.Unavailable(null), reason(upload(repository)))

        status(503, "", "Retry-After" to "Wed, 09 Dec 2026 12:01:00 GMT")
        assertEquals(ProfilePhotoFailure.Unavailable(60), reason(upload(repository)))
        assertEquals(ProfilePhotoFailure.RateLimited(60), reason(upload(repository)))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun invalidSuccessBodiesAreRejected() {
        status(200, """{}""")
        status(200, """{"photoId":"  "}""")
        status(200, """{"photoId":"ph 1"}""")
        status(200, """{"photoId":"${"a".repeat(129)}"}""")
        status(200, "{no es json")
        repeat(5) { assertEquals(ProfilePhotoFailure.InvalidResponse, reason(upload())) }
    }

    @Test
    fun timeoutAndNetworkFailuresAreReported() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(ProfilePhotoFailure.Timeout, reason(upload()))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertEquals(ProfilePhotoFailure.Network, reason(upload()))
    }

    @Test
    fun resultIsDiscardedWhenTheAccountChanges() = runBlocking {
        server.enqueue(
            MockResponse().setBody("""{"photoId":"ph_old"}""")
                .setBodyDelay(200, TimeUnit.MILLISECONDS)
        )
        val pending = async(Dispatchers.IO) { repository().upload(photoWithGps) }
        recorded()
        session.beginSession(user("photo-b"))

        assertEquals(ProfilePhotoFailure.SessionChanged, reason(pending.await()))
    }

    @Test
    fun onlyNonDemoLaboratoriesEnableTheUpload() {
        assertTrue(profilePhotoEnabledFor(debug = true, demoMode = false))
        assertFalse(profilePhotoEnabledFor(debug = true, demoMode = true))
        assertFalse(profilePhotoEnabledFor(debug = false, demoMode = false))
        assertNull(ProfilePhotoRepository.safeReason("\u0000\n"))
    }
}
