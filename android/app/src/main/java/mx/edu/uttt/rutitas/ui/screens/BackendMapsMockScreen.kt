package mx.edu.uttt.rutitas.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mx.edu.uttt.rutitas.viewmodel.BackendMapsMockViewModel

@Composable
fun BackendMapsMockScreen(
    onBack: () -> Unit,
    vm: BackendMapsMockViewModel = hiltViewModel()
) {
    val ui by vm.ui.collectAsStateWithLifecycle()

    var query by rememberSaveable {
        mutableStateOf("MOCK")
    }

    var address by rememberSaveable {
        mutableStateOf("Direccion sintetica")
    }

    var latitude by rememberSaveable {
        mutableStateOf("20.0")
    }

    var longitude by rememberSaveable {
        mutableStateOf("-99.0")
    }

    var destinationLat by rememberSaveable {
        mutableStateOf("20.02")
    }

    var destinationLon by rememberSaveable {
        mutableStateOf("-99.02")
    }

    Scaffold(
        topBar = {
            Surface(tonalElevation = 2.dp) {
                Text(
                    "Rutitas - Maps Mock",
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

            TextButton(onClick = onBack) {
                Text("Volver a mi cuenta")
            }

            Text(
                "Proveedor configurado: Maps Mock - entorno Testing",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                "Las respuestas MOCK no representan recorridos reales.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            HorizontalDivider()

            // ----------------------------------------------------
            // MAPS SEARCH
            // ----------------------------------------------------

            Text("1. Buscar lugares")

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Texto de busqueda") },
                singleLine = true,
                enabled = !ui.loading,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    vm.search(query)
                },
                enabled = !ui.loading && query.isNotBlank()
            ) {
                Text("Maps Search")
            }

            HorizontalDivider()

            // ----------------------------------------------------
            // MAPS GEOCODE
            // ----------------------------------------------------

            Text("2. Geocodificar direccion")

            OutlinedTextField(
                value = address,
                onValueChange = { address = it },
                label = { Text("Direccion sintetica") },
                enabled = !ui.loading,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    vm.geocode(address)
                },
                enabled = !ui.loading && address.isNotBlank()
            ) {
                Text("Maps Geocode")
            }

            HorizontalDivider()

            // ----------------------------------------------------
            // MAPS REVERSE GEOCODE
            // ----------------------------------------------------

            Text("3. Consultar coordenadas")

            OutlinedTextField(
                value = latitude,
                onValueChange = { latitude = it },
                label = { Text("Latitud origen") },
                singleLine = true,
                enabled = !ui.loading,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = longitude,
                onValueChange = { longitude = it },
                label = { Text("Longitud origen") },
                singleLine = true,
                enabled = !ui.loading,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    val lat = latitude.toDoubleOrNull()
                    val lon = longitude.toDoubleOrNull()

                    if (lat == null || lon == null) {
                        vm.inputError()
                    } else {
                        vm.reverseGeocode(lat, lon)
                    }
                },
                enabled = !ui.loading
            ) {
                Text("Maps Reverse Geocode")
            }

            HorizontalDivider()

            // ----------------------------------------------------
            // MAPS DIRECTIONS
            // ----------------------------------------------------

            Text("4. Calcular recorrido MOCK")

            OutlinedTextField(
                value = destinationLat,
                onValueChange = { destinationLat = it },
                label = { Text("Latitud destino") },
                singleLine = true,
                enabled = !ui.loading,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = destinationLon,
                onValueChange = { destinationLon = it },
                label = { Text("Longitud destino") },
                singleLine = true,
                enabled = !ui.loading,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    val originLat = latitude.toDoubleOrNull()
                    val originLon = longitude.toDoubleOrNull()
                    val destLat = destinationLat.toDoubleOrNull()
                    val destLon = destinationLon.toDoubleOrNull()

                    if (
                        originLat == null ||
                        originLon == null ||
                        destLat == null ||
                        destLon == null
                    ) {
                        vm.inputError()
                    } else {
                        vm.directions(
                            originLat,
                            originLon,
                            destLat,
                            destLon
                        )
                    }
                },
                enabled = !ui.loading
            ) {
                Text("Maps Directions")
            }

            HorizontalDivider()

            // ----------------------------------------------------
            // RESULTADOS Y ERRORES
            // ----------------------------------------------------

            if (ui.loading) {
                CircularProgressIndicator()

                Text("Consultando ${ui.operation}...")
            }

            ui.error?.let { error ->
                Text(
                    error,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (ui.result.isNotBlank()) {
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            ui.operation,
                            style = MaterialTheme.typography.titleMedium
                        )

                        Text(ui.result)
                    }
                }
            }
        }
    }
}