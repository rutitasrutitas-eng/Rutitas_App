package mx.edu.uttt.rutitas.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mx.edu.uttt.rutitas.repository.PhoneAction
import mx.edu.uttt.rutitas.viewmodel.AccountDeletionUiState
import mx.edu.uttt.rutitas.viewmodel.AccountDeletionViewModel
import mx.edu.uttt.rutitas.viewmodel.BackendProfileViewModel

@Composable
fun BackendProfileScreen(
    onBack: () -> Unit,
    onAccountDeleted: () -> Unit = {},
    vm: BackendProfileViewModel = hiltViewModel(),
    // DELETE-001 V2: false en todas las variantes (ACCOUNT_DELETION_ENABLED) y nunca en solo lectura.
    // Las pruebas de pantalla lo activan solo dentro de la prueba, con servidor simulado.
    accountDeletionEnabled: Boolean = mx.edu.uttt.rutitas.BuildConfig.ACCOUNT_DELETION_ENABLED &&
        !mx.edu.uttt.rutitas.BuildConfig.LAB_READ_ONLY_GUARD,
    deletionVm: AccountDeletionViewModel? = if (accountDeletionEnabled) hiltViewModel() else null
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val user by vm.user.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            Surface(tonalElevation = 2.dp) {
                Text(
                    "Mi perfil - Backend",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            TextButton(onClick = onBack) {
                Text("Volver a mi cuenta")
            }

            if (ui.loading) {
                CircularProgressIndicator()
                Text("Consultando perfil del servidor...")
            } else if (user == null) {
                Text("No hay una sesion activa.")
            } else if (mx.edu.uttt.rutitas.BuildConfig.LAB_READ_ONLY_GUARD) {
                // Variante de solo lectura: se muestra el perfil sin opciones para modificarlo.
                Text("Correo: ${user?.email.orEmpty()}")
                Text("Nombre: ${ui.displayName}")
                Text("Edicion de perfil deshabilitada en esta variante de solo lectura.")
            } else {
                Text("Correo: ${user?.email.orEmpty()}")

                OutlinedTextField(
                    value = ui.displayName,
                    onValueChange = vm::changeName,
                    label = { Text("Nombre") },
                    singleLine = true,
                    enabled = !ui.saving,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = ui.phone,
                    onValueChange = vm::changePhone,
                    label = { Text("Telefono internacional") },
                    singleLine = true,
                    enabled = !ui.saving &&
                        ui.phoneAction != PhoneAction.REMOVE,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Que deseas hacer con el telefono?")

                Text(
                    when (ui.phoneAction) {
                        PhoneAction.KEEP -> "Conservar telefono actual"
                        PhoneAction.UPDATE -> "Actualizar telefono"
                        PhoneAction.REMOVE -> "Eliminar telefono"
                    }
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = vm::keepPhone,
                        enabled = !ui.saving
                    ) {
                        Text("Conservar")
                    }

                    OutlinedButton(
                        onClick = vm::removePhone,
                        enabled = !ui.saving
                    ) {
                        Text("Eliminar")
                    }
                }

                Button(
                    onClick = vm::save,
                    enabled = !ui.saving,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (ui.saving) "Guardando..." else "Guardar cambios")
                }
            }

            ui.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error)
            }

            ui.message?.let {
                Text(it, color = MaterialTheme.colorScheme.primary)
            }

            if (ui.error != null && user != null) {
                TextButton(onClick = vm::refresh) {
                    Text("Reintentar consulta")
                }
            }

            // DELETE-001 V2: solo con la bandera activa y nunca en la variante de solo lectura.
            // DELETE-ANDROID-OBS-02: al cerrar la sesion, user pasa a null; el resultado
            // ("Cuenta eliminada" o "Sesion cerrada") debe seguir visible hasta que el usuario
            // acepte y la app regrese al login.
            if (accountDeletionEnabled && deletionVm != null) {
                val deletionState by deletionVm.state.collectAsStateWithLifecycle()
                val resultPending = deletionState is AccountDeletionUiState.Processing ||
                    deletionState is AccountDeletionUiState.Deleted ||
                    deletionState is AccountDeletionUiState.SessionEnded
                if (user != null || resultPending) {
                    mx.edu.uttt.rutitas.ui.components.AccountDeletionSection(
                        state = deletionState,
                        onRequest = deletionVm::requestDeletion,
                        onCancel = deletionVm::cancel,
                        onConfirm = deletionVm::confirm,
                        onDismissError = deletionVm::dismissError,
                        onFinished = onAccountDeleted
                    )
                }
            }
        }
    }
}
