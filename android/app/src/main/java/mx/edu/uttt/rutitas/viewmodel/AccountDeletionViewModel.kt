package mx.edu.uttt.rutitas.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import mx.edu.uttt.rutitas.network.AccountDeletionMessages
import mx.edu.uttt.rutitas.network.AccountDeletionRepository
import mx.edu.uttt.rutitas.network.BackendErrorHandler
import mx.edu.uttt.rutitas.network.DeletionOutcome
import javax.inject.Inject

/** Estados de la pantalla de eliminacion inmediata de cuenta (DELETE-001 V2). */
sealed interface AccountDeletionUiState {
    data object Idle : AccountDeletionUiState
    data object Confirming : AccountDeletionUiState
    data object Processing : AccountDeletionUiState
    /** Solo con HTTP 204. Al aceptar, la app regresa al login. */
    data object Deleted : AccountDeletionUiState
    /** La sesion se cerro sin acreditar borrado (401, 503, sin conexion). Al aceptar, regresa al login. */
    data class SessionEnded(val message: String) : AccountDeletionUiState
    /** La cuenta no cambio; el usuario sigue dentro. */
    data class Error(val message: String) : AccountDeletionUiState
    /**
     * Opcion A (laboratorio): resultado incierto. La sesion se conserva, las demas funciones quedan
     * pausadas y la unica accion es reintentar la eliminacion con una nueva confirmacion explicita.
     */
    data class RetryAvailable(val message: String) : AccountDeletionUiState
}

@HiltViewModel
class AccountDeletionViewModel @Inject constructor(
    private val repository: AccountDeletionRepository
) : ViewModel() {

    private val mutableState = MutableStateFlow(restingState())
    val state: StateFlow<AccountDeletionUiState> = mutableState.asStateFlow()

    val available: Boolean get() = repository.enabled

    /** Estado de reposo: si la cuenta actual tiene una eliminacion por confirmar, solo se ofrece reintentar. */
    private fun restingState(): AccountDeletionUiState =
        if (repository.pendingForCurrentAccount()) AccountDeletionUiState.RetryAvailable(AccountDeletionMessages.UNCERTAIN)
        else AccountDeletionUiState.Idle

    /** Boton "Eliminar cuenta" o "Reintentar eliminación": solo abre la advertencia, no envia nada. */
    fun requestDeletion() {
        val current = mutableState.value
        if (current is AccountDeletionUiState.Idle || current is AccountDeletionUiState.Error ||
            current is AccountDeletionUiState.RetryAvailable
        ) {
            mutableState.value = AccountDeletionUiState.Confirming
        }
    }

    /** Boton "Cancelar" de la advertencia. */
    fun cancel() {
        if (mutableState.value is AccountDeletionUiState.Confirming) {
            mutableState.value = restingState()
        }
    }

    /** Boton "Eliminar definitivamente". Ignora pulsaciones repetidas mientras procesa. */
    fun confirm() {
        if (mutableState.value !is AccountDeletionUiState.Confirming) return
        mutableState.value = AccountDeletionUiState.Processing
        viewModelScope.launch {
            mutableState.value = map(repository.deleteImmediately(userConfirmed = true))
        }
    }

    /** Cierra un mensaje de error y vuelve al estado inicial. */
    fun dismissError() {
        if (mutableState.value is AccountDeletionUiState.Error) {
            mutableState.value = restingState()
        }
    }

    private fun map(outcome: DeletionOutcome): AccountDeletionUiState = when (outcome) {
        DeletionOutcome.Deleted -> AccountDeletionUiState.Deleted
        DeletionOutcome.Uncertain -> AccountDeletionUiState.RetryAvailable(AccountDeletionMessages.UNCERTAIN)
        DeletionOutcome.UncertainSessionEnded ->
            AccountDeletionUiState.SessionEnded(AccountDeletionMessages.UNCERTAIN_NO_CREDENTIAL)
        DeletionOutcome.SessionInvalid -> AccountDeletionUiState.SessionEnded(AccountDeletionMessages.SESSION)
        DeletionOutcome.Conflict -> AccountDeletionUiState.Error(AccountDeletionMessages.CONFLICT)
        DeletionOutcome.InvalidConfirmation -> AccountDeletionUiState.Error(AccountDeletionMessages.INVALID_CONFIRMATION)
        DeletionOutcome.Disabled -> AccountDeletionUiState.Error(AccountDeletionMessages.DISABLED)
        DeletionOutcome.NotConfirmed -> restingState()
        DeletionOutcome.InProgress -> AccountDeletionUiState.Error(AccountDeletionMessages.IN_PROGRESS)
        is DeletionOutcome.RateLimited ->
            AccountDeletionUiState.Error(BackendErrorHandler.messageFor(429, outcome.retryAfterSeconds))
        is DeletionOutcome.Failed -> AccountDeletionUiState.Error(outcome.message)
    }
}
