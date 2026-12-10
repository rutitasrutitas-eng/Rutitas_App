package mx.edu.uttt.rutitas.network

import kotlinx.coroutines.runBlocking
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit

/** ANDROID-071.21: selector de vehiculos (contrato 018 candidato), solo simulado. */
class VehicleSelectorRepositoryTest {

    private val server = MockWebServer().apply { start() }
    private val session = BackendSessionState().apply {
        beginSession(BackendUserDto("driver-a", "driver-a@example.invalid", "Synthetic", null, "USER", "2026-12-09T00:00:00Z"))
    }
    private val tokenStore = Mockito.mock(SecureTokenStore::class.java).also {
        Mockito.`when`(it.read()).thenReturn("synthetic-token-a")
    }

    @After fun tearDown() = server.shutdown()

    private fun repository(enabled: Boolean = true): VehicleSelectorRepository {
        val client = OkHttpClient.Builder()
            .callTimeout(5, TimeUnit.SECONDS)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(BackendRecurringSessionInterceptor(session, tokenStore))
            .build()
        val api = Retrofit.Builder().baseUrl(server.url("/api/v1/")).client(client).build()
            .create(VehicleApiService::class.java)
        return VehicleSelectorRepository(api, session, tokenStore, enabled)
    }

    private fun json(body: String) = MockResponse().setResponseCode(200)
        .addHeader("Content-Type", "application/json").addHeader("Cache-Control", "no-store").setBody(body)

    private val vehicle = """{"vehicleId":"veh_01","make":"Nissan","model":"Versa","color":"Gris","enabledPassengerSeats":3}"""

    @Test fun disabledSelectorNeverCallsBackend() {
        val error = assertThrows(BackendClientStateException::class.java) { runBlocking { repository(enabled = false).eligibleVehicles() } }
        assertEquals("La seleccion de vehiculos todavia no esta disponible.", BackendErrorHandler.from(error).message)
        assertEquals(0, server.requestCount)
    }

    @Test fun eligibleVehiclesUseContractPathScopeAndToken() = runBlocking {
        server.enqueue(json("""{"items":[$vehicle]}"""))
        val items = repository().eligibleVehicles()
        assertEquals("veh_01", items.single().vehicleId)
        assertEquals(3, items.single().enabledPassengerSeats)
        val request = server.takeRequest(2, TimeUnit.SECONDS)!!
        assertEquals("/api/v1/vehicles/me", request.requestUrl!!.encodedPath)
        assertEquals("eligible", request.requestUrl!!.queryParameter("scope"))
        assertEquals("Bearer synthetic-token-a", request.getHeader("Authorization"))
    }

    @Test fun emptyListIsValid() = runBlocking {
        server.enqueue(json("""{"items":[]}"""))
        assertEquals(0, repository().eligibleVehicles().size)
    }

    @Test fun invalidVehiclesAreRejectedAsInvalidResponse() {
        listOf(
            """{"items":[${vehicle.replace("\"enabledPassengerSeats\":3", "\"enabledPassengerSeats\":5")}]}""",
            """{"items":[${vehicle.replace("veh_01", "../otro")}]}""",
            """{"items":[${vehicle.replace("\"make\":\"Nissan\",", "")}]}""",
            """{"items":[$vehicle,$vehicle]}""",
            """{"vehicles":[]}"""
        ).forEach { body ->
            server.enqueue(json(body))
            val error = assertThrows(Exception::class.java) { runBlocking { repository().eligibleVehicles() } }
            assertEquals(body, BackendErrorHandler.INVALID_RESPONSE, BackendErrorHandler.from(error).message)
        }
    }

    @Test fun disabledFlagOnServerIs404WithSafeMessage() {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"code":"NOT_FOUND"}"""))
        val error = assertThrows(BackendHttpStatusException::class.java) { runBlocking { repository().eligibleVehicles() } }
        assertEquals(BackendErrorHandler.messageFor(404), BackendErrorHandler.from(error).message)
    }

    @Test fun withoutSessionNothingIsSent() {
        session.clear()
        val error = assertThrows(BackendClientStateException::class.java) { runBlocking { repository().eligibleVehicles() } }
        assertEquals("Inicia sesion para consultar tus vehiculos.", BackendErrorHandler.from(error).message)
        assertEquals(0, server.requestCount)
    }
}
