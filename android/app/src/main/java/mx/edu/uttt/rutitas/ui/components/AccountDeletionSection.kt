package mx.edu.uttt.rutitas.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import mx.edu.uttt.rutitas.network.AccountDeletionMessages
import mx.edu.uttt.rutitas.viewmodel.AccountDeletionUiState

/**
 * Seccion "Eliminar cuenta" (DELETE-001 V2). Componente sin estado propio:
 * el estado viene de AccountDeletionViewModel.
 *
 * onFinished se llama al aceptar "Cuenta eliminada" o "Sesion cerrada":
 * la navegacion debe regresar al login y limpiar la pila.
 */
@Composable
fun AccountDeletionSection(
    state: AccountDeletionUiState,
    onRequest: () -> Unit,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    onDismissError: () -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = onRequest,
            enabled = state is AccountDeletionUiState.Idle || state is AccountDeletionUiState.Error ||
                state is AccountDeletionUiState.RetryAvailable,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(if (state is AccountDeletionUiState.RetryAvailable) AccountDeletionMessages.RETRY else AccountDeletionMessages.TITLE)
        }

        if (state is AccountDeletionUiState.RetryAvailable) {
            // Opcion A: resultado incierto; solo se ofrece el reintento manual con nueva confirmacion.
            Text(
                text = state.message,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }

        if (state is AccountDeletionUiState.Error) {
            Text(
                text = state.message,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            TextButton(onClick = onDismissError) { Text("Entendido") }
        }
    }

    when (state) {
        AccountDeletionUiState.Confirming -> AlertDialog(
            onDismissRequest = onCancel,
            title = { Text(AccountDeletionMessages.TITLE) },
            text = { Text(AccountDeletionMessages.CONFIRM_BODY) },
            dismissButton = {
                TextButton(onClick = onCancel) { Text(AccountDeletionMessages.CANCEL) }
            },
            confirmButton = {
                Button(
                    onClick = onConfirm,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) { Text(AccountDeletionMessages.CONFIRM) }
            }
        )

        AccountDeletionUiState.Processing -> AlertDialog(
            // No se puede cerrar mientras Backend responde.
            onDismissRequest = {},
            title = { Text(AccountDeletionMessages.TITLE) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator()
                    Text(
                        AccountDeletionMessages.PROCESSING,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            },
            confirmButton = {}
        )

        AccountDeletionUiState.Deleted -> AlertDialog(
            onDismissRequest = {},
            title = { Text(AccountDeletionMessages.TITLE) },
            text = {
                Text(
                    AccountDeletionMessages.DELETED,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                )
            },
            confirmButton = { Button(onClick = onFinished) { Text("Aceptar") } }
        )

        is AccountDeletionUiState.SessionEnded -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Sesión cerrada") },
            text = {
                Text(
                    state.message,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
                )
            },
            confirmButton = { Button(onClick = onFinished) { Text("Ir a iniciar sesión") } }
        )

        else -> Unit
    }
}
