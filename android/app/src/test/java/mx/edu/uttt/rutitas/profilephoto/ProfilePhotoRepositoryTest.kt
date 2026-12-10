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
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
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

    /** JPEG sintetico ya limpio, como lo devolveria el Backend. */
    private val cleanPhoto = bytes(0xFF, 0xD8) +
        segment(0xDB, ByteArray(65) { 1 }) +
        segment(0xDA, bytes(1, 1, 0, 0, 0x3F, 0)) +
        bytes(0x12, 0x34, 0x56, 0xFF, 0xD9)

    private fun stored(
        id: String,
        updatedAt: String = "2026-12-09T07:40:00Z",
        contentType: String = "image/jpeg",
        size: Long = 2048
    ) = """{"photoId":"$id","updatedAtUtc":"$updatedAt","contentType":"$contentType","sizeBytes":$size}"""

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
        status(200, stored("ph_9f2c"))

        val result = upload() as ProfilePhotoResult.Uploaded

        assertEquals(
            StoredProfilePhoto("ph_9f2c", Instant.parse("2026-12-09T07:40:00Z"), PhotoFormat.JPEG, 2048),
            result.stored
        )
        assertEquals(PhotoFormat.JPEG, result.local.format)
        assertFalse(String(result.local.bytes, Charsets.ISO_8859_1).contains("GPS"))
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
    fun policyRejectionUsesTheStableCodeAndASpanishMessage() {
        status(
            422,
            """{"type":"about:blank","title":"Profile photo rejected","status":422,
               "code":"PHOTO_POLICY_REJECTED","detail":"texto auxiliar en ingles"}""",
            "Content-Type" to "application/problem+json"
        )

        val failure = reason(upload())

        assertEquals(ProfilePhotoFailure.Rejected, failure)
        assertEquals(
            "La foto no cumple la politica de contenido. Elige otra imagen.",
            failure.userMessage
        )
        assertFalse(failure.userMessage.contains("auxiliar"))
    }

    @Test
    fun unprocessableWithoutPolicyCodeIsAnInvalidImage() {
        status(422, """{"code":"OTRO"}""")
        status(422, """{"title":"PHOTO_POLICY_REJECTED"}""")
        status(422, "no es json")
        repeat(3) { assertEquals(ProfilePhotoFailure.InvalidImage, reason(upload())) }
    }

    @Test
    fun contractStatusesMapToSpecificFailures() {
        status(400); status(401); status(403); status(413); status(415); status(500)
        assertEquals(ProfilePhotoFailure.InvalidImage, reason(upload()))
        assertEquals(ProfilePhotoFailure.SessionRequired, reason(upload()))
        assertEquals(ProfilePhotoFailure.Forbidden, reason(upload()))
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
        status(200, stored("ph_2"))
        assertTrue(upload(repository) is ProfilePhotoResult.Uploaded)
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
        val bodies = listOf(
            "{}",
            stored("  "),
            stored("ph 1"),
            stored("a".repeat(129)),
            stored("ph_1", updatedAt = "2026-12-09T01:40:00-06:00"),
            stored("ph_1", updatedAt = "ayer"),
            stored("ph_1", contentType = "image/gif"),
            stored("ph_1", size = 0),
            stored("ph_1", size = 4_194_305),
            """{"photoId":"ph_1","updatedAtUtc":"2026-12-09T07:40:00Z","contentType":"image/png"}""",
            "{no es json"
        )
        bodies.forEach { status(200, it) }
        repeat(bodies.size) { assertEquals(ProfilePhotoFailure.InvalidResponse, reason(upload())) }
    }

    @Test
    fun downloadReturnsTheModeratedBytesWithTheirRealType() = runBlocking {
        server.enqueue(
            MockResponse().setBody(Buffer().write(cleanPhoto))
                .setHeader("Content-Type", "image/jpeg")
                .setHeader("Cache-Control", "no-store")
        )

        val result = repository().download() as ProfilePhotoResult.Downloaded

        assertArrayEquals(cleanPhoto, result.photo.bytes)
        assertEquals(PhotoFormat.JPEG, result.photo.format)
        val request = recorded()
        assertEquals("GET", request.method)
        assertEquals("/api/v1/users/me/photo", request.path)
        assertEquals("Bearer synthetic-token", request.getHeader("Authorization"))
    }

    @Test
    fun downloadWithoutPhotoIsNotAnError() = runBlocking {
        status(404, """{"title":"Not Found","status":404}""")
        assertEquals(ProfilePhotoResult.NoPhoto, repository().download())
    }

    @Test
    fun downloadRejectsMismatchedOrInvalidImages() = runBlocking {
        val repository = repository()
        server.enqueue(MockResponse().setBody(Buffer().write(cleanPhoto)).setHeader("Content-Type", "image/png"))
        server.enqueue(MockResponse().setBody(Buffer().write(cleanPhoto)).setHeader("Content-Type", "text/html"))
        server.enqueue(MockResponse().setBody("<html>hola</html>").setHeader("Content-Type", "image/jpeg"))
        server.enqueue(MockResponse().setBody(Buffer().write(cleanPhoto)))
        server.enqueue(
            MockResponse().setBody(Buffer().write(cleanPhoto + ByteArray(ProfilePhotoPreparer.MAX_BYTES)))
                .setHeader("Content-Type", "image/jpeg")
        )
        repeat(5) {
            assertEquals(ProfilePhotoFailure.InvalidResponse, reason(repository.download()))
        }
    }

    @Test
    fun downloadMapsSessionAndAvailabilityFailures() = runBlocking {
        val repository = repository()
        status(401)
        assertEquals(ProfilePhotoFailure.SessionRequired, reason(repository.download()))
        status(503, "", "Retry-After" to "10")
        assertEquals(ProfilePhotoFailure.Unavailable(10), reason(repository.download()))
    }

    @Test
    fun removeSendsDeleteAndAcceptsOnly204() = runBlocking {
        val repository = repository()
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

        assertEquals(ProfilePhotoResult.Removed, repository.remove())
        assertEquals(ProfilePhotoResult.Removed, repository.remove())
        assertEquals(ProfilePhotoFailure.InvalidResponse, reason(repository.remove()))

        val request = recorded()
        assertEquals("DELETE", request.method)
        assertEquals("/api/v1/users/me/photo", request.path)
        assertEquals("Bearer synthetic-token", request.getHeader("Authorization"))
        assertEquals(0L, request.bodySize)
    }

    @Test
    fun removeWithoutSessionIsReported() = runBlocking {
        status(401)
        assertEquals(ProfilePhotoFailure.SessionRequired, reason(repository().remove()))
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
            MockResponse().setBody(stored("ph_old"))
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
        assertEquals(PhotoFormat.PNG, ProfilePhotoRepository.formatOf("IMAGE/PNG; charset=binary"))
        assertNull(ProfilePhotoRepository.formatOf("image/webp"))
    }
}
