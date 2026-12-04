package mx.edu.uttt.rutitas.network

import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

class BackendProfilePhoneContractTest {

    private lateinit var server: MockWebServer
    private lateinit var api: BackendApiService

    @Before
    fun setup() {
        server = MockWebServer()
        server.start()

        api = Retrofit.Builder()
            .baseUrl(server.url("/api/v1/"))
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(BackendApiService::class.java)
    }

    @After
    fun teardown() {
        server.shutdown()
    }

    private fun respondWithProfile(phone: String?) {
        val phoneJson = phone?.let { "\"$it\"" } ?: "null"

        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(
                    """
                    {
                      "id": "test-user-001",
                      "email": "test@example.invalid",
                      "displayName": "Usuario de prueba",
                      "phone": $phoneJson,
                      "role": "student",
                      "createdAt": "2026-12-04T00:00:00Z"
                    }
                    """.trimIndent()
                )
        )
    }

    @Test
    fun keepPhoneOmitsPhoneProperty() = runBlocking {
        respondWithProfile("+525512345678")

        val body = JsonObject().apply {
            addProperty("displayName", "Usuario de prueba")
        }

        val result = api.updateMyProfileJson(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        val request = server.takeRequest()
        val sent = JsonParser.parseString(request.body.readUtf8()).asJsonObject

        assertEquals("PATCH", request.method)
        assertEquals("/api/v1/users/me", request.path)
        assertFalse(sent.has("phone"))
        assertEquals("+525512345678", result.phone)
    }

    @Test
    fun removePhoneSendsExplicitJsonNull() = runBlocking {
        respondWithProfile(null)

        val body = JsonObject().apply {
            addProperty("displayName", "Usuario de prueba")
            add("phone", JsonNull.INSTANCE)
        }

        val result = api.updateMyProfileJson(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
        val request = server.takeRequest()
        val sent = JsonParser.parseString(request.body.readUtf8()).asJsonObject

        assertEquals("PATCH", request.method)
        assertEquals("/api/v1/users/me", request.path)
        assertTrue("La propiedad phone debe existir", sent.has("phone"))
        assertTrue("phone debe ser JSON null", sent.get("phone").isJsonNull)
        assertNull(result.phone)
    }
}
