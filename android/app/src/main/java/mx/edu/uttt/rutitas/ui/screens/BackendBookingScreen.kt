package mx.edu.uttt.rutitas.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mx.edu.uttt.rutitas.viewmodel.BackendBookingViewModel

/**
 * Pantalla de preparacion de reservas para Testing.
 * No confirma reservas ni habilita operaciones HTTP.
 */
@Composable
fun BackendBookingScreen(
    onBack: () -> Unit,
    vm: BackendBookingViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsStateWithLifecycle()

    var tripId by rememberSaveable { mutableStateOf("") }
    var pickupId by rememberSaveable { mutableStateOf("") }
    var seatsText by rememberSaveable { mutableStateOf("1") }
    var versionText by rememberSaveable { mutableStateOf("") }

    val seats = seatsText.toIntOrNull()
    val version = versionText.toLongOrNull()

    val validForm = tripId.matches(Regex("[A-Za-z0-9_-]{1,64}")) &&
        pickupId.matches(Regex("[A-Za-z0-9_-]{1,64}")) &&
        seats != null && seats in 1..4 &&
        version != null && version in 1L..9007199254740991L

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        TextButton(onClick = onBack) {
            Text("Volver")
        }

        Text(
            "Reservas Backend",
            style = MaterialTheme.typography.headlineSmall
        )

        Text(
            "Entorno de preparacion. Guardar una intencion NO reserva " +
                "un asiento ni envia informacion al servidor."
        )

        if (ui.loading) {
            Text("Comprobando el estado de la reserva...")
        }

        if (ui.hasPending) {
            Text(
                "Operacion pendiente: ${ui.pendingState ?: "DESCONOCIDO"}",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "Viaje: ${ui.pendingTripId ?: "No disponible"}"
            )
            Text(
                "No prepares otra reserva. La intencion anterior " +
                    "requiere revision o conciliacion."
            )
        } else {
            OutlinedTextField(
                value = tripId,
                onValueChange = { tripId = it.trim() },
                label = { Text("ID del viaje Backend") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = pickupId,
                onValueChange = { pickupId = it.trim() },
                label = { Text("ID del punto de abordaje") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = seatsText,
                onValueChange = { seatsText = it },
                label = { Text("Asientos (1 a 4)") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = versionText,
                onValueChange = { versionText = it },
                label = { Text("Version de condiciones del Backend") },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number
                ),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    vm.prepareBooking(
                        tripId = tripId,
                        pickupPointId = pickupId,
                        seats = requireNotNull(seats),
                        conditionsVersion = requireNotNull(version)
                    )
                },
                enabled = validForm && !ui.loading,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Guardar intencion cifrada")
            }
        }

        ui.message?.let { message ->
            Text(message)
        }

        TextButton(
            onClick = vm::refreshPending,
            enabled = !ui.loading
        ) {
            Text("Consultar intencion pendiente")
        }
    }
}