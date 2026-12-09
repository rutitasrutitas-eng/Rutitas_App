package mx.edu.uttt.rutitas.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mx.edu.uttt.rutitas.ui.components.RutitasTopBar
import mx.edu.uttt.rutitas.viewmodel.BackendMyBookingsViewModel

/** Ordinary connected-account screen. It shows only minimized booking status fields. */
@Composable
fun BackendMyBookingsScreen(
    onBack: () -> Unit,
    vm: BackendMyBookingsViewModel = hiltViewModel()
) {
    val ui by vm.uiState.collectAsStateWithLifecycle()
    val result = ui.page

    Scaffold(topBar = { RutitasTopBar("Mis reservaciones", onBack) }) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("Historial de la cuenta conectada", style = MaterialTheme.typography.headlineSmall)
                Text("La consulta utiliza la sesión activa y no guarda el resultado en Room.")
            }
            if (ui.loading) item { CircularProgressIndicator() }
            if (result != null) {
                if (result.items.isEmpty()) item { Text("No hay reservaciones en esta página.") }
                items(result.items, key = { it.bookingId }) { booking ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Estado: ${booking.status}", style = MaterialTheme.typography.titleMedium)
                            Text("Asientos: ${booking.seats}")
                            Text("Creada: ${booking.createdAtUtc}")
                            booking.cancelledAtUtc?.let { Text("Cancelada: $it") }
                        }
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { vm.load(result.page - 1) }, enabled = !ui.loading && result.page > 1) {
                            Text("Anterior")
                        }
                        Text("Página ${result.page} de ${result.totalPages}", modifier = Modifier.padding(top = 14.dp))
                        OutlinedButton(onClick = { vm.load(result.page + 1) }, enabled = !ui.loading && result.page.toLong() < result.totalPages) {
                            Text("Siguiente")
                        }
                    }
                    OutlinedButton(onClick = { vm.load(result.page) }, enabled = !ui.loading) { Text("Actualizar") }
                }
            }
            ui.error?.let { message ->
                item {
                    Text(message, color = MaterialTheme.colorScheme.error)
                    if (result == null) {
                        OutlinedButton(onClick = { vm.load() }, enabled = !ui.loading) { Text("Reintentar") }
                    }
                }
            }
        }
    }
}
