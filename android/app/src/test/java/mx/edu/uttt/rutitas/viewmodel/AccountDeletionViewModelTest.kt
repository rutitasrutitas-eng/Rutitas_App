package mx.edu.uttt.rutitas.viewmodel

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.AccountDeletionApiService
import mx.edu.uttt.rutitas.network.AccountDeletionMessages
import mx.edu.uttt.rutitas.network.AccountDeletionRepository
import mx.edu.uttt.rutitas.network.BackendUserDto
import mx.edu.uttt.rutitas.network.InMemoryDeletionPendingMarker
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import retrofit2.Response
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
class AccountDeletionViewModelTest {

    private class FakeApi(private val reply: () -> Response<ResponseBody>) : AccountDeletionApiService {
        var calls = 0
        override suspend fun deleteMyAccountImmediately(
            authorization: String,
            confirmation: String,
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

    private val pending = InMemoryDeletionPendingMarker()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    private fun error(code: Int): Response<ResponseBody> = Response.error(code, "".toResponseBody())

    private fun vm(api: FakeApi, enabled: Boolean = true) =
        AccountDeletionViewModel(AccountDeletionRepository(api, session, tokenStore, enabled, pending))

    @Test fun cancelReturnsToIdleWithoutCallingBackend() {
        val api = FakeApi { Response.success(204, "".toResponseBody()) }
        val vm = vm(api)
        vm.requestDeletion()
        assertEquals(AccountDeletionUiState.Confirming, vm.state.value)
        vm.cancel()
        assertEquals(AccountDeletionUiState.Idle, vm.state.value)
        assertEquals(0, api.calls)
    }

    @Test fun confirmWithoutWarningDoesNothing() {
        val api = FakeApi { Response.success(204, "".toResponseBody()) }
        val vm = vm(api)
        vm.confirm()
        assertEquals(AccountDeletionUiState.Idle, vm.state.value)
        assertEquals(0, api.calls)
    }

    @Test fun deletedOnlyAfter204() {
        val api = FakeApi { Response.success(204, "".toResponseBody()) }
        val vm = vm(api)
        vm.requestDeletion()
        vm.confirm()
        assertEquals(AccountDeletionUiState.Deleted, vm.state.value)
        assertEquals(1, api.calls)
    }

    @Test fun repeatedConfirmSendsOnlyOneRequest() {
        val api = FakeApi { Response.success(204, "".toResponseBody()) }
        val vm = vm(api)
        vm.requestDeletion()
        vm.confirm()
        vm.confirm()
        assertEquals(1, api.calls)
    }

    @Test fun serviceUnavailableOffersManualRetryWithoutClaimingDeletion() {
        val api = FakeApi { error(503) }
        val vm = vm(api)
        vm.requestDeletion()
        vm.confirm()
        assertEquals(AccountDeletionUiState.RetryAvailable(AccountDeletionMessages.UNCERTAIN), vm.state.value)
        assertEquals("Sin reintentos automaticos", 1, api.calls)
        assertEquals("acct-a", session.user.value?.id)
    }

    @Test fun lostConnectionOffersManualRetryWithoutClaimingDeletion() {
        val vm = vm(FakeApi { throw IOException("synthetic disconnect") })
        vm.requestDeletion()
        vm.confirm()
        assertEquals(AccountDeletionUiState.RetryAvailable(AccountDeletionMessages.UNCERTAIN), vm.state.value)
    }

    @Test fun retryRequiresNewConfirmationAndOnly204Deletes() {
        var reply: () -> Response<ResponseBody> = { error(503) }
        val api = FakeApi { reply() }
        val vm = vm(api)
        vm.requestDeletion(); vm.confirm()
        assertEquals(AccountDeletionUiState.RetryAvailable(AccountDeletionMessages.UNCERTAIN), vm.state.value)

        // Confirmar sin abrir la advertencia no envia nada.
        vm.confirm()
        assertEquals(1, api.calls)

        // Cancelar la advertencia regresa al reintento, no al estado normal.
        vm.requestDeletion(); vm.cancel()
        assertEquals(AccountDeletionUiState.RetryAvailable(AccountDeletionMessages.UNCERTAIN), vm.state.value)
        assertEquals(1, api.calls)

        reply = { Response.success(204, "".toResponseBody()) }
        vm.requestDeletion()
        assertEquals(AccountDeletionUiState.Confirming, vm.state.value)
        vm.confirm()
        assertEquals(AccountDeletionUiState.Deleted, vm.state.value)
        assertEquals(2, api.calls)
    }

    @Test fun pendingDeletionIsShownWhenScreenOpens() {
        pending.mark("acct-a")
        val vm = vm(FakeApi { Response.success(204, "".toResponseBody()) })
        assertEquals(AccountDeletionUiState.RetryAvailable(AccountDeletionMessages.UNCERTAIN), vm.state.value)
    }

    @Test fun unauthorizedWhilePendingEndsSessionAsUncertain() {
        pending.mark("acct-a")
        val vm = vm(FakeApi { error(401) })
        vm.requestDeletion(); vm.confirm()
        assertEquals(AccountDeletionUiState.SessionEnded(AccountDeletionMessages.UNCERTAIN_NO_CREDENTIAL), vm.state.value)
    }

    @Test fun unauthorizedEndsSessionWithoutClaimingDeletion() {
        val vm = vm(FakeApi { error(401) })
        vm.requestDeletion()
        vm.confirm()
        assertEquals(AccountDeletionUiState.SessionEnded(AccountDeletionMessages.SESSION), vm.state.value)
    }

    @Test fun conflictKeepsUserInsideWithSafeMessage() {
        val vm = vm(FakeApi { error(409) })
        vm.requestDeletion()
        vm.confirm()
        assertEquals(AccountDeletionUiState.Error(AccountDeletionMessages.CONFLICT), vm.state.value)
        vm.dismissError()
        assertEquals(AccountDeletionUiState.Idle, vm.state.value)
    }

    @Test fun disabledFeatureNeverCallsBackend() {
        val api = FakeApi { Response.success(204, "".toResponseBody()) }
        val vm = vm(api, enabled = false)
        vm.requestDeletion()
        vm.confirm()
        assertEquals(AccountDeletionUiState.Error(AccountDeletionMessages.DISABLED), vm.state.value)
        assertEquals(0, api.calls)
    }

    @Test fun messagesNeverMentionGracePeriodOrRecovery() {
        val texts = listOf(
            AccountDeletionMessages.CONFIRM_BODY, AccountDeletionMessages.DELETED, AccountDeletionMessages.UNCERTAIN,
            AccountDeletionMessages.SESSION, AccountDeletionMessages.CONFLICT, AccountDeletionMessages.PROCESSING,
            AccountDeletionMessages.UNCERTAIN_NO_CREDENTIAL, AccountDeletionMessages.RETRY
        ).joinToString(" ").lowercase()
        listOf("7 días", "siete días", "periodo de gracia", "recuperar tu cuenta", "cancelar la eliminación").forEach {
            assertTrue("Texto prohibido: $it", !texts.contains(it))
        }
    }
}
