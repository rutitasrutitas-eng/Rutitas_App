package mx.edu.uttt.rutitas.viewmodel

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendUserDto
import mx.edu.uttt.rutitas.network.GeoPointDto
import mx.edu.uttt.rutitas.network.RecommendationRequestDto
import mx.edu.uttt.rutitas.network.RouteRecommendationApiService
import mx.edu.uttt.rutitas.network.RouteRecommendationMessages
import mx.edu.uttt.rutitas.network.RouteRecommendationRepository
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Response
import java.time.OffsetDateTime
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class RouteRecommendationsViewModelTest {

    private class FakeApi(var reply: suspend () -> Response<ResponseBody>) : RouteRecommendationApiService {
        var calls = 0
        override suspend fun recommendRoutes(
            authorization: String,
            request: RecommendationRequestDto,
            binding: BackendSessionBinding
        ): Response<ResponseBody> {
            calls++
            return reply()
        }
    }

    private val session = BackendSessionState().apply {
        beginSession(BackendUserDto("acct-a", "acct-a@example.invalid", "Synthetic", null, "USER", "2026-12-10T00:00:00Z"))
    }
    private val tokenStore = Mockito.mock(SecureTokenStore::class.java).also {
        Mockito.`when`(it.read()).thenReturn("synthetic-token-a")
    }
    private val now = OffsetDateTime.of(2026, 12, 10, 12, 0, 0, 0, ZoneOffset.ofHours(-6))
    private val a = GeoPointDto(20.0534, -99.3418)
    private val b = GeoPointDto(20.0911, -99.3125)

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun vm(api: FakeApi, enabled: Boolean = true) =
        RouteRecommendationsViewModel(RouteRecommendationRepository(api, session, tokenStore, enabled) { now }, session)

    private fun body(json: String): Response<ResponseBody> = Response.success(200, json.toResponseBody())

    private val one = """{"recommendations":[{"tripId":"SYN-ML04-001","score":90,"pickupDistanceKm":0.3,"dropoffDistanceKm":0.5,"departureDifferenceMinutes":5,"availableSeats":3,"reasons":["synthetic_model_rank"],"algorithmVersion":"synthetic-logreg-v1"}],"algorithmVersion":"synthetic-logreg-v1"}"""

    @Test fun resultsAreShown() {
        val vm = vm(FakeApi { body(one) })
        vm.search(a, b, now.plusHours(1), 1)
        val state = vm.state.value as RecommendationsUiState.Results
        assertEquals("SYN-ML04-001", state.result.items.single().tripId)
    }

    @Test fun emptyResultShowsEmptyState() {
        val vm = vm(FakeApi { body("""{"recommendations":[],"algorithmVersion":"content-rules-v1"}""") })
        vm.search(a, b, now.plusHours(1), 1)
        assertEquals(RecommendationsUiState.Empty, vm.state.value)
    }

    @Test fun unauthorizedEndsSession() {
        val vm = vm(FakeApi { Response.error(401, "".toResponseBody()) })
        vm.search(a, b, now.plusHours(1), 1)
        assertEquals(RecommendationsUiState.SessionEnded(RouteRecommendationMessages.SESSION), vm.state.value)
    }

    @Test fun disabledShowsMessageWithoutCallingBackend() {
        val api = FakeApi { body(one) }
        val vm = vm(api, enabled = false)
        vm.search(a, b, now.plusHours(1), 1)
        assertEquals(RecommendationsUiState.Error(RouteRecommendationMessages.DISABLED), vm.state.value)
        assertEquals(0, api.calls)
    }

    @Test fun lateResponseFromPreviousAccountIsDiscarded() {
        val gate = CompletableDeferred<Unit>()
        val api = FakeApi { gate.await(); body(one) }
        val vm = vm(api)
        vm.search(a, b, now.plusHours(1), 1)
        assertEquals(RecommendationsUiState.Loading, vm.state.value)
        session.beginSession(BackendUserDto("acct-b", "acct-b@example.invalid", "Synthetic B", null, "USER", "2026-12-10T00:00:00Z"))
        gate.complete(Unit)
        assertTrue("No debe mostrar sugerencias de la cuenta A", vm.state.value !is RecommendationsUiState.Results)
    }

    @Test fun repeatedSearchWhileLoadingSendsOneRequest() {
        val gate = CompletableDeferred<Unit>()
        val api = FakeApi { gate.await(); body(one) }
        val vm = vm(api)
        vm.search(a, b, now.plusHours(1), 1)
        vm.search(a, b, now.plusHours(1), 1)
        gate.complete(Unit)
        assertEquals(1, api.calls)
    }
}
