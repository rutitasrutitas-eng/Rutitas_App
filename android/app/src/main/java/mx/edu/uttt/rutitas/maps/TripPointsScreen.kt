package mx.edu.uttt.rutitas.maps

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mx.edu.uttt.rutitas.ui.components.ChipGroup
import mx.edu.uttt.rutitas.ui.components.InfoCard
import mx.edu.uttt.rutitas.ui.components.PrimaryButton
import mx.edu.uttt.rutitas.ui.components.RutitasField
import mx.edu.uttt.rutitas.ui.components.RutitasTopBar
import mx.edu.uttt.rutitas.ui.components.SecondaryButton
import mx.edu.uttt.rutitas.ui.components.TagChip

private val locationPermissions = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION
)

private val targetLabels = linkedMapOf(
    PointTarget.START to "Origen",
    PointTarget.END to "Destino",
    PointTarget.BOARDING to "Abordaje"
)

private val travelLabels = linkedMapOf(
    TravelMode.DRIVING to "En auto",
    TravelMode.WALKING to "A pie"
)

/** Puntos del viaje. En labAzureMapsQa se abre desde Cuenta; en labMapsQa, desde MapsLabActivity. */
@Composable
fun TripPointsScreen(onBack: () -> Unit, vm: TripPointsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) vm.useMyLocation() else vm.locationPermissionDenied()
    }

    TripPointsContent(
        ui = ui,
        onBack = onBack,
        onTarget = vm::setTarget,
        onUseMyLocation = {
            if (hasLocationPermission(context)) {
                vm.useMyLocation()
            } else {
                permissionLauncher.launch(locationPermissions)
            }
        },
        onSearch = vm::search,
        onChoose = vm::choose,
        onRemoveBoarding = vm::removeBoardingPoint,
        onTravelMode = vm::setTravelMode,
        onCalculate = vm::calculateRoute
    )
}

@Composable
private fun TripPointsContent(
    ui: TripPointsUiState,
    onBack: () -> Unit,
    onTarget: (PointTarget) -> Unit,
    onUseMyLocation: () -> Unit,
    onSearch: (String) -> Unit,
    onChoose: (MapsPlace) -> Unit,
    onRemoveBoarding: (Int) -> Unit,
    onTravelMode: (TravelMode) -> Unit,
    onCalculate: () -> Unit
) {
    // La búsqueda no se guarda: puede contener una dirección personal.
    var query by remember { mutableStateOf("") }
    val idle = ui.task == null
    val mapsEnabled = ui.mode != MapsMode.DISABLED

    Scaffold(topBar = { RutitasTopBar("Puntos del viaje", onBack) }) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (ui.mode == MapsMode.MOCK) {
                TagChip("Mapas simulados: no son lugares reales")
            }

            SelectedPoints(ui.selection, idle, onRemoveBoarding)

            // MAPS-002: puntos elegidos y recorrido calculado por el Backend (Azure Maps).
            TripRouteMap(tripMapModel(ui.selection, ui.route), Modifier.fillMaxWidth())

            Text("¿Qué punto quieres elegir?", style = MaterialTheme.typography.titleMedium)
            ChipGroup(targetLabels.values.toList(), setOf(targetLabels.getValue(ui.target))) { label ->
                targetLabels.entries.first { it.value == label }.let { onTarget(it.key) }
            }

            SecondaryButton(
                text = if (ui.task == TripPointsTask.LOCATION) {
                    "Buscando tu ubicación..."
                } else {
                    "Usar mi ubicación"
                },
                onClick = onUseMyLocation,
                enabled = idle
            )

            if (mapsEnabled) {
                RutitasField(query, { query = it }, "Buscar un lugar", enabled = idle)
                PrimaryButton(
                    text = "Buscar",
                    onClick = { onSearch(query) },
                    enabled = idle && query.trim().length >= 2,
                    loading = ui.task == TripPointsTask.SEARCH
                )
                ui.results.forEach { place -> PlaceResult(place, idle, onChoose) }
            } else {
                Text(
                    MapsFailure.Disabled.userMessage,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            ui.message?.let { Text(it, color = MaterialTheme.colorScheme.onSurface) }

            if (mapsEnabled) {
                ChipGroup(
                    travelLabels.values.toList(),
                    setOf(travelLabels.getValue(ui.travelMode))
                ) { label ->
                    travelLabels.entries.first { it.value == label }.let { onTravelMode(it.key) }
                }
                PrimaryButton(
                    text = "Calcular recorrido",
                    onClick = onCalculate,
                    enabled = idle && ui.selection.start != null && ui.selection.end != null,
                    loading = ui.task == TripPointsTask.ROUTE
                )
                ui.route?.let { RouteSummary(it) }
            }
        }
    }
}

@Composable
private fun SelectedPoints(
    selection: TripPointsSelection,
    enabled: Boolean,
    onRemoveBoarding: (Int) -> Unit
) {
    InfoCard {
        Text("Origen: ${selection.start?.label ?: "Sin elegir"}")
        selection.boardingPoints.forEachIndexed { index, point ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Abordaje ${index + 1}: ${point.label}", modifier = Modifier.weight(1f))
                TextButton(onClick = { onRemoveBoarding(index) }, enabled = enabled) {
                    Text("Quitar")
                }
            }
        }
        Text("Destino: ${selection.end?.label ?: "Sin elegir"}")
    }
}

@Composable
private fun PlaceResult(place: MapsPlace, enabled: Boolean, onChoose: (MapsPlace) -> Unit) {
    InfoCard {
        Text(place.label, style = MaterialTheme.typography.titleMedium)
        place.formattedAddress?.let {
            Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = { onChoose(place) }, enabled = enabled) { Text("Elegir") }
    }
}

@Composable
private fun RouteSummary(route: MapsRoute) {
    InfoCard {
        Text("Recorrido", style = MaterialTheme.typography.titleMedium)
        Text("Distancia: ${formatDistance(route.distanceMeters)}")
        Text("Tiempo estimado: ${formatDuration(route.durationSeconds)}")
        if (route.source == MapsSource.MOCK) {
            TagChip("Recorrido simulado")
        }
    }
}

private fun hasLocationPermission(context: Context): Boolean = locationPermissions.any {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}
