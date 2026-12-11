package mx.edu.uttt.rutitas

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.ACCOUNT_DELETION_CONFIRM_HEADER
import mx.edu.uttt.rutitas.network.AccountDeletionApiService
import mx.edu.uttt.rutitas.network.AccountDeletionMessages
import mx.edu.uttt.rutitas.network.AccountDeletionRepository
import mx.edu.uttt.rutitas.network.BackendAccountLocalDataCleaner
import mx.edu.uttt.rutitas.network.BackendApiService
import mx.edu.uttt.rutitas.network.BackendAuthInterceptor
import mx.edu.uttt.rutitas.network.BackendRecurringSessionInterceptor
import mx.edu.uttt.rutitas.network.BackendUnauthorizedInterceptor
import mx.edu.uttt.rutitas.network.BackendUserDto
import mx.edu.uttt.rutitas.network.SharedPreferencesDeletionPendingMarker
import mx.edu.uttt.rutitas.repository.BackendProfileRepository
import mx.edu.uttt.rutitas.ui.screens.BackendProfileScreen
import mx.edu.uttt.rutitas.viewmodel.AccountDeletionUiState
import mx.edu.uttt.rutitas.viewmodel.AccountDeletionViewModel
import mx.edu.uttt.rutitas.viewmodel.BackendProfileViewModel
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * DELETE-001 V2 en la pantalla de Perfil, de punta a punta con servidor simulado HTTPS local:
 * confirmacion, HTTP 204, limpieza local, dialogo de resultado y regreso al login.
 * Responde DELETE-ANDROID-OBS-01 y OBS-02. La bandera solo se activa dentro de la prueba;
 * ACCOUNT_DELETION_ENABLED sigue en false en todas las variantes. Cuentas sinteticas.
 */
@RunWith(AndroidJUnit4::class)
class BackendAccountDeletionScreenUiTest {

    @get:Rule val compose = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val tokenStore = SecureTokenStore(context)
    private val session = BackendSessionState()
    private var server: MockWebServer? = null
    private val requests = CopyOnWriteArrayList<RecordedRequest>()
    private val clearedIntents = CopyOnWriteArrayList<String>()
    private val photosDir = File(context.cacheDir, "delete_ui_test/photos")
    private lateinit var cameraTemp: File
    private val finished = AtomicBoolean(false)
    private val pending = SharedPreferencesDeletionPendingMarker(context)

    @After fun tearDown() {
        server?.shutdown()
        tokenStore.clear()
        session.clear()
        pending.clearIf("acct-delete")
        File(context.cacheDir, "delete_ui_test").deleteRecursively()
    }

    private fun userDto(id: String, email: String) =
        BackendUserDto(id, email, "Synthetic Delete", null, "USER", "2026-12-10T00:00:00Z")

    private fun userJson(id: String = "acct-delete") =
        """{"id":"$id","email":"$id@example.invalid","displayName":"Synthetic Delete","phone":null,"role":"USER","createdAt":"2026-12-10T00:00:00Z"}"""

    private fun json(body: String, code: Int = 200) = MockResponse().setResponseCode(code)
        .addHeader("Content-Type", "application/json").addHeader("Cache-Control", "no-store").setBody(body)

    private fun start(onDelete: (RecordedRequest) -> MockResponse): Pair<BackendProfileViewModel, AccountDeletionViewModel> {
        pending.clearIf("acct-delete")
        tokenStore.clear()
        tokenStore.save("synthetic-delete-token", 3600)
        session.beginSession(userDto("acct-delete", "acct-delete@example.invalid"))
        photosDir.mkdirs()
        cameraTemp = File(photosDir, "tmp_1733800000.jpg").apply { writeText("synthetic") }

        val mock = MockWebServer().apply {
            useHttps(LocalTestTls.serverSocketFactory(), false)
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    requests += request
                    return when (request.method) {
                        "GET" -> json(userJson(session.user.value?.id ?: "acct-delete"))
                        "DELETE" -> onDelete(request)
                        else -> MockResponse().setResponseCode(405)
                    }
                }
            }
            start()
        }
        server = mock

        val base = OkHttpClient.Builder()
            .callTimeout(15, TimeUnit.SECONDS)
            .sslSocketFactory(LocalTestTls.clientSocketFactory(), LocalTestTls.trustManager)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
        val profileClient = base.newBuilder()
            .addInterceptor(BackendAuthInterceptor(tokenStore))
            .addInterceptor(BackendUnauthorizedInterceptor(tokenStore, session))
            .build()
        // Igual que AccountDeletionModule: vinculacion de sesion y 401 centralizado, sin reintentos.
        val deletionClient = base.newBuilder()
            .addInterceptor(BackendRecurringSessionInterceptor(session, tokenStore))
            .addInterceptor(BackendUnauthorizedInterceptor(tokenStore, session))
            .build()
        val retrofit = Retrofit.Builder().baseUrl(mock.url("/api/v1/"))
            .addConverterFactory(GsonConverterFactory.create())
        val profileApi = retrofit.client(profileClient).build().create(BackendApiService::class.java)
        val deletionApi = retrofit.client(deletionClient).build().create(AccountDeletionApiService::class.java)

        val cleaner = BackendAccountLocalDataCleaner(
            photoTempDir = photosDir,
            clearBookingIntent = { clearedIntents += it; true },
            anotherSessionActive = { session.user.value != null }
        )
        val repository = AccountDeletionRepository(
            api = deletionApi,
            session = session,
            tokenStore = tokenStore,
            enabled = true,
            pending = pending,
            localCleaner = cleaner
        )
        return BackendProfileViewModel(BackendProfileRepository(profileApi, tokenStore, session), session) to
            AccountDeletionViewModel(repository)
    }

    private fun show(profile: BackendProfileViewModel, deletion: AccountDeletionViewModel) {
        compose.setContent {
            MaterialTheme {
                BackendProfileScreen(
                    onBack = {},
                    onAccountDeleted = { finished.set(true) },
                    vm = profile,
                    accountDeletionEnabled = true,
                    deletionVm = deletion
                )
            }
        }
        compose.waitUntil(10_000) { !profile.ui.value.loading }
    }

    private fun requestAndConfirm() {
        compose.onNodeWithText(AccountDeletionMessages.TITLE).performScrollTo().performClick()
        compose.onNodeWithText(AccountDeletionMessages.CONFIRM_BODY).assertExists()
        compose.onNodeWithText(AccountDeletionMessages.CONFIRM).performClick()
    }

    private fun waitForState(vm: AccountDeletionViewModel, predicate: (AccountDeletionUiState) -> Boolean) {
        compose.waitUntil(15_000) { predicate(vm.state.value) }
        compose.waitForIdle()
    }

    @Test fun confirm204CleansLocalDataKeepsResultVisibleAndReturnsToLogin() {
        val (profile, deletion) = start { MockResponse().setResponseCode(204) }
        show(profile, deletion)

        requestAndConfirm()
        waitForState(deletion) { it is AccountDeletionUiState.Deleted }

        // Contrato: un solo DELETE users/me con Bearer y confirmacion explicita.
        val delete = requests.single { it.method == "DELETE" }
        assertEquals("/api/v1/users/me", delete.requestUrl!!.encodedPath)
        assertEquals("Bearer synthetic-delete-token", delete.getHeader("Authorization"))
        assertEquals("true", delete.getHeader(ACCOUNT_DELETION_CONFIRM_HEADER))

        // Limpieza local de ESA cuenta.
        assertNull(session.user.value)
        assertNull(tokenStore.read())
        assertEquals(listOf("acct-delete"), clearedIntents.toList())
        assertFalse(cameraTemp.exists())

        // OBS-02: con user en null, el resultado sigue visible y no se navega solo.
        compose.onNodeWithText(AccountDeletionMessages.DELETED).assertExists()
        assertFalse(finished.get())
        compose.onNodeWithText("Aceptar").performClick()
        compose.waitForIdle()
        assertTrue(finished.get())
    }

    @Test fun cancelSendsNothingAndKeepsSession() {
        val (profile, deletion) = start { MockResponse().setResponseCode(204) }
        show(profile, deletion)

        compose.onNodeWithText(AccountDeletionMessages.TITLE).performScrollTo().performClick()
        compose.onNodeWithText(AccountDeletionMessages.CANCEL).performClick()
        compose.waitForIdle()

        assertTrue(requests.none { it.method == "DELETE" })
        assertEquals("acct-delete", session.user.value?.id)
        assertEquals("synthetic-delete-token", tokenStore.read())
        assertTrue(cameraTemp.exists())
        assertFalse(finished.get())
    }

    @Test fun uncertain503KeepsEncryptedTokenOffersManualRetryAnd204Completes() {
        val deletes = java.util.concurrent.atomic.AtomicInteger(0)
        val (profile, deletion) = start {
            if (deletes.incrementAndGet() == 1) json("""{"detail":"internal-host down"}""", 503)
            else MockResponse().setResponseCode(204)
        }
        show(profile, deletion)

        requestAndConfirm()
        waitForState(deletion) { it is AccountDeletionUiState.RetryAvailable }

        // Opcion A: sin 204 no se afirma el borrado; se conserva la sesion y el JWT cifrado.
        assertEquals("acct-delete", session.user.value?.id)
        assertEquals("synthetic-delete-token", tokenStore.read())
        assertEquals("acct-delete", pending.pendingAccount())
        assertTrue(clearedIntents.isEmpty())
        assertTrue(cameraTemp.exists())
        compose.onNodeWithText(AccountDeletionMessages.UNCERTAIN).assertExists()
        assertEquals("Sin reintentos automaticos", 1, requests.count { it.method == "DELETE" })
        assertFalse(finished.get())

        // Reintento manual: exige una nueva confirmacion explicita.
        compose.onNodeWithText(AccountDeletionMessages.RETRY).performScrollTo().performClick()
        compose.onNodeWithText(AccountDeletionMessages.CONFIRM_BODY).assertExists()
        compose.onNodeWithText(AccountDeletionMessages.CONFIRM).performClick()
        waitForState(deletion) { it is AccountDeletionUiState.Deleted }

        val all = requests.filter { it.method == "DELETE" }
        assertEquals(2, all.size)
        all.forEach {
            assertEquals("Bearer synthetic-delete-token", it.getHeader("Authorization"))
            assertEquals("true", it.getHeader(ACCOUNT_DELETION_CONFIRM_HEADER))
        }
        assertNull(session.user.value)
        assertNull(tokenStore.read())
        assertNull(pending.pendingAccount())
        assertEquals(listOf("acct-delete"), clearedIntents.toList())
        compose.onNodeWithText(AccountDeletionMessages.DELETED).assertExists()
    }

    @Test fun accountSwitchDuringDeletionDoesNotTouchTheNewAccount() {
        val deleteArrived = CountDownLatch(1)
        val switched = CountDownLatch(1)
        val (profile, deletion) = start {
            deleteArrived.countDown()
            switched.await(10, TimeUnit.SECONDS)
            MockResponse().setResponseCode(204)
        }
        show(profile, deletion)

        requestAndConfirm()
        assertTrue(deleteArrived.await(10, TimeUnit.SECONDS))
        // Mientras Backend responde, entra otra cuenta sintetica.
        tokenStore.save("synthetic-token-b", 3600)
        session.beginSession(userDto("acct-b", "acct-b@example.invalid"))
        switched.countDown()

        waitForState(deletion) { it is AccountDeletionUiState.Deleted }

        // La cuenta B conserva su sesion, su token y sus temporales.
        assertEquals("acct-b", session.user.value?.id)
        assertEquals("synthetic-token-b", tokenStore.read())
        assertTrue(cameraTemp.exists())
        // Solo se limpia la intencion de reserva de la cuenta eliminada.
        assertEquals(listOf("acct-delete"), clearedIntents.toList())
    }
}
