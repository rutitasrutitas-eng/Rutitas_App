package mx.edu.uttt.rutitas

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendApiService
import mx.edu.uttt.rutitas.network.BackendAuthInterceptor
import mx.edu.uttt.rutitas.network.BackendUnauthorizedInterceptor
import mx.edu.uttt.rutitas.network.BackendUserDto
import mx.edu.uttt.rutitas.repository.BackendProfileRepository
import mx.edu.uttt.rutitas.ui.screens.BackendProfileScreen
import mx.edu.uttt.rutitas.viewmodel.BackendProfileViewModel
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * Pantalla de Perfil (Backend) consumiendo GET y PATCH users/me contra un MockWebServer HTTPS local.
 * Responde la pregunta de la auditoría sobre pantallas con consumo de endpoints sin pruebas.
 * Cuenta sintética; sin Azure ni credenciales reales.
 */
@RunWith(AndroidJUnit4::class)
class BackendProfileScreenUiTest {

    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val tokenStore = SecureTokenStore(context)
    private val session = BackendSessionState()
    private var server: MockWebServer? = null
    private val requests = CopyOnWriteArrayList<RecordedRequest>()

    @After fun tearDown() {
        server?.shutdown()
        tokenStore.clear()
        session.clear()
    }

    private fun user(name: String = "Synthetic Profile", phone: String? = null) =
        """{"id":"acct-profile","email":"profile@example.invalid","displayName":"$name","phone":${phone?.let { "\"$it\"" } ?: "null"},"role":"USER","createdAt":"2026-12-10T00:00:00Z"}"""

    private fun json(body: String, code: Int = 200) = MockResponse().setResponseCode(code)
        .addHeader("Content-Type", "application/json").addHeader("Cache-Control", "no-store").setBody(body)

    private fun start(onGet: () -> MockResponse, onPatch: (RecordedRequest) -> MockResponse = { json(user()) }): BackendProfileViewModel {
        tokenStore.clear()
        tokenStore.save("synthetic-profile-token", 3600)
        session.beginSession(BackendUserDto("acct-profile", "profile@example.invalid", "Synthetic Profile", null, "USER", "2026-12-10T00:00:00Z"))
        val mock = MockWebServer().apply {
            useHttps(LocalTestTls.serverSocketFactory(), false)
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    return when (request.method) {
                        "GET" -> onGet()
                        "PATCH" -> onPatch(request)
                        else -> MockResponse().setResponseCode(405)
                    }
                }
            }
            start()
        }
        server = mock
        val client = OkHttpClient.Builder()
            .callTimeout(15, TimeUnit.SECONDS)
            .sslSocketFactory(LocalTestTls.clientSocketFactory(), LocalTestTls.trustManager)
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(BackendAuthInterceptor(tokenStore))
            .addInterceptor(BackendUnauthorizedInterceptor(tokenStore, session))
            .build()
        val api = Retrofit.Builder().baseUrl(mock.url("/api/v1/")).client(client)
            .addConverterFactory(GsonConverterFactory.create()).build()
            .create(BackendApiService::class.java)
        return BackendProfileViewModel(BackendProfileRepository(api, tokenStore, session), session)
    }

    private fun show(vm: BackendProfileViewModel) {
        compose.setContent { MaterialTheme { BackendProfileScreen(onBack = {}, vm = vm) } }
        compose.waitUntil(10_000) { !vm.ui.value.loading }
    }

    @Test fun loadsProfileWithBearerAndShowsIt() {
        val vm = start(onGet = { json(user("Ana Synthetic")) })
        show(vm)
        compose.onNodeWithText("Correo: profile@example.invalid").assertExists()
        assertEquals("Ana Synthetic", vm.ui.value.displayName)
        val get = requests.first()
        assertEquals("/api/v1/users/me", get.requestUrl!!.encodedPath)
        assertEquals("Bearer synthetic-profile-token", get.getHeader("Authorization"))
    }

    @Test fun saveSendsPatchAndShowsSuccess() {
        val vm = start(onGet = { json(user()) }, onPatch = { json(user("Nombre Nuevo")) })
        show(vm)
        compose.onNodeWithText("Synthetic Profile").performTextReplacement("Nombre Nuevo")
        compose.onNodeWithText("Guardar cambios").performScrollTo().performClick()
        compose.waitUntil(10_000) { vm.ui.value.message != null || vm.ui.value.error != null }
        compose.onNodeWithText("Perfil actualizado correctamente.").assertExists()
        val patch = requests.single { it.method == "PATCH" }
        assertTrue(patch.body.readUtf8().contains("\"displayName\":\"Nombre Nuevo\""))
    }

    @Test fun invalidPhoneIsRejectedBeforeAnyPatch() {
        val vm = start(onGet = { json(user()) })
        show(vm)
        compose.onNodeWithText("Telefono internacional").performTextReplacement("5512")
        compose.onNodeWithText("Guardar cambios").performScrollTo().performClick()
        compose.onNodeWithText("Usa un telefono internacional, por ejemplo +525512345678.").assertExists()
        assertTrue(requests.none { it.method == "PATCH" })
    }

    @Test fun serverErrorShowsSafeMessageWithoutInternalDetails() {
        val vm = start(onGet = { json("""{"detail":"stack trace at internal-host:8080"}""", 500) })
        show(vm)
        assertTrue(vm.ui.value.error != null)
        assertTrue(compose.onAllNodesWithText("internal-host", substring = true).fetchSemanticsNodes().isEmpty())
        compose.onNodeWithText("Reintentar consulta").assertExists()
    }

    @Test fun unauthorizedEndsSessionAndShowsNoProfile() {
        val vm = start(onGet = { MockResponse().setResponseCode(401) })
        show(vm)
        compose.waitUntil(10_000) { session.user.value == null }
        assertNull(tokenStore.read())
        compose.onNodeWithText("No hay una sesion activa.").assertExists()
        assertTrue(compose.onAllNodesWithText("profile@example.invalid", substring = true).fetchSemanticsNodes().isEmpty())
    }
}
