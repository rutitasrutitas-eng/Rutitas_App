package mx.edu.uttt.rutitas.moderation

import com.google.gson.JsonParser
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Pruebas locales del contrato candidato CONTENT-SAFETY-001 con MockWebServer.
 * No acreditan Azure AI Content Safety ni Azure Testing.
 */
class TextModerationRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var session: BackendSessionState
    private lateinit var tokenStore: SecureTokenStore
    private lateinit var api: TextModerationApiService
    private var clock = 0L

    private val id = "3f2b8c1e-6a4d-4e2f-9b7a-1c2d3e4f5a6b"

    private fun result(
        decision: String = "approved",
        moderationId: String = id,
        policy: String = "cs-2026.12",
        at: String = "2026-12-09T07:45:00Z"
    ) = """{"moderationId":"$moderationId","decision":"$decision",
        "policyVersion":"$policy","evaluatedAtUtc":"$at"}"""

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        session = BackendSessionState().apply { beginSession(user("text-a")) }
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
            .create(TextModerationApiService::class.java)
    }

    @After
    fun tearDown() = server.shutdown()

    private fun user(id: String) = BackendUserDto(
        id, "$id@example.invalid", "Synthetic", null, "USER", "2026-01-01T00:00:00Z"
    )

    private fun repository(enabled: Boolean = true) = TextModerationRepository(
        api, session, tokenStore, enabled,
        monotonicMillis = { clock },
        now = { Instant.parse("2026-12-09T12:00:00Z") }
    )

    private fun recorded(): RecordedRequest = server.takeRequest(1, TimeUnit.SECONDS)!!

    private fun moderate(
        text: String = "Viajo de Tula a la UTTT, salgo a las 7:00.",
        context: ModerationContext = ModerationContext.PROFILE_DESCRIPTION,
        repository: TextModerationRepository = repository()
    ) = runBlocking { repository.moderate(context, text) }

    private fun reason(result: TextModerationResult) =
        (result as TextModerationResult.Failure).reason

    private fun status(code: Int, vararg headers: Pair<String, String>) {
        val response = MockResponse().setResponseCode(code)
            .setBody("""{"title":"Error","status":$code}""")
        headers.forEach { (name, value) -> response.setHeader(name, value) }
        server.enqueue(response)
    }

    @Test
    fun sendsContextAndExactTextWithSession() {
        server.enqueue(MockResponse().setBody(result()))
        val text = "  Hola, soy de Tepeji 🚗 "

        val evaluated = moderate(text, ModerationContext.REVIEW) as TextModerationResult.Evaluated

        assertEquals(
            TextModeration(
                UUID.fromString(id), ModerationDecision.APPROVED, "cs-2026.12",
                Instant.parse("2026-12-09T07:45:00Z")
            ),
            evaluated.moderation
        )
        val request = recorded()
        assertEquals("POST", request.method)
        assertEquals("/api/v1/moderation/text", request.path)
        assertEquals("Bearer synthetic-token", request.getHeader("Authorization"))
        assertTrue(request.getHeader("Content-Type")!!.startsWith("application/json"))
        val body = JsonParser.parseString(request.body.readUtf8()).asJsonObject
        assertEquals(setOf("context", "text"), body.keySet())
        assertEquals("review", body["context"].asString)
        assertEquals(text, body["text"].asString)
    }

    @Test
    fun allDecisionsAreParsedAndRejectionArrivesIn200() {
        server.enqueue(MockResponse().setBody(result("rejected")))
        server.enqueue(MockResponse().setBody(result("pending_review")))

        val rejected = moderate() as TextModerationResult.Evaluated
        val pending = moderate() as TextModerationResult.Evaluated

        assertEquals(ModerationDecision.REJECTED, rejected.moderation.decision)
        assertEquals(ModerationDecision.PENDING_REVIEW, pending.moderation.decision)
    }

    @Test
    fun contextsUseTheContractValues() {
        assertEquals(
            listOf("profile_description", "vehicle_description", "review"),
            ModerationContext.entries.map { it.wire }
        )
    }

    @Test
    fun invalidTextNeverReachesTheServer() {
        assertEquals(TextModerationFailure.EmptyText, reason(moderate("")))
        assertEquals(TextModerationFailure.EmptyText, reason(moderate(" \n\t ")))
        assertEquals(TextModerationFailure.TooLong, reason(moderate("a".repeat(2001))))
        assertEquals(TextModerationFailure.Disabled, reason(moderate(repository = repository(false))))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun limitCountsCharactersNotUtf16Units() {
        server.enqueue(MockResponse().setBody(result()))
        assertTrue(moderate("🚗".repeat(2000)) is TextModerationResult.Evaluated)
    }

    @Test
    fun invalidResultsAreRejected() {
        val bodies = listOf(
            "{}",
            result(moderationId = "no-es-uuid"),
            result(decision = "maybe"),
            result(policy = ""),
            result(policy = "p".repeat(65)),
            result(at = "2026-12-09T01:45:00-06:00"),
            result(at = "ayer"),
            "{roto"
        )
        bodies.forEach { server.enqueue(MockResponse().setBody(it)) }
        repeat(bodies.size) { assertEquals(TextModerationFailure.InvalidResponse, reason(moderate())) }
    }

    @Test
    fun contractStatusesMapToSpecificFailures() {
        listOf(400, 401, 403, 413, 415, 502, 503, 504, 500).forEach { status(it) }
        val expected = listOf(
            TextModerationFailure.InvalidRequest,
            TextModerationFailure.SessionRequired,
            TextModerationFailure.Forbidden,
            TextModerationFailure.TooLong,
            TextModerationFailure.UnsupportedMedia,
            TextModerationFailure.ProviderError,
            TextModerationFailure.Unavailable(null),
            TextModerationFailure.Timeout,
            TextModerationFailure.Unexpected(500)
        )
        expected.forEach { assertEquals(it, reason(moderate())) }
    }

    @Test
    fun rateLimitBlocksWithoutRetrying() {
        val repository = repository()
        status(429, "Retry-After" to "12")

        assertEquals(TextModerationFailure.RateLimited(12), reason(moderate(repository = repository)))
        clock += 2_000
        assertEquals(TextModerationFailure.RateLimited(10), reason(moderate(repository = repository)))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun withoutSessionNothingIsSent() {
        Mockito.`when`(tokenStore.read()).thenReturn(null)
        assertEquals(TextModerationFailure.SessionRequired, reason(moderate()))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun timeoutAndNetworkFailuresAreReported() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
        assertEquals(TextModerationFailure.Timeout, reason(moderate()))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertEquals(TextModerationFailure.Network, reason(moderate()))
    }

    @Test
    fun decisionIsDiscardedWhenTheAccountChanges() = runBlocking {
        server.enqueue(MockResponse().setBody(result()).setBodyDelay(200, TimeUnit.MILLISECONDS))
        val pending = async(Dispatchers.IO) {
            repository().moderate(ModerationContext.REVIEW, "Buen conductor")
        }
        recorded()
        session.beginSession(user("text-b"))

        assertEquals(TextModerationFailure.SessionChanged, reason(pending.await()))
    }

    @Test
    fun onlyNonDemoLaboratoriesEnableIt() {
        assertTrue(textModerationEnabledFor(debug = true, demoMode = false))
        assertFalse(textModerationEnabledFor(debug = true, demoMode = true))
        assertFalse(textModerationEnabledFor(debug = false, demoMode = false))
    }
}
