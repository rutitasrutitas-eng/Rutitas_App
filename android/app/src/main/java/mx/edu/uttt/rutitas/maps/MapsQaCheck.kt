package mx.edu.uttt.rutitas.maps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import mx.edu.uttt.rutitas.network.MapsCoordinateDto
import mx.edu.uttt.rutitas.network.MapsDirectionsRequestDto
import javax.inject.Inject

/**
 * MAPS-001 — validacion de Azure Maps real (solo variante labAzureMapsQa).
 *
 * Cuatro comprobaciones con lugares PUBLICOS fijos (sin ubicacion del dispositivo ni datos
 * personales). La pantalla muestra solo el resultado de cada operacion: estado, proveedor y
 * conteos; nunca coordenadas ni direcciones completas.
 */
object MapsQaFixtures {
    /** Universidad Tecnologica de Tula-Tepeji (lugar publico). */
    val UTTT = MapsCoordinateDto(20.0911, -99.3125)
    /** Centro de Tula de Allende (lugar publico). */
    val TULA_CENTRO = MapsCoordinateDto(20.0534, -99.3418)
    const val SEARCH_QUERY = "Tula de Allende"
    const val GEOCODE_ADDRESS = "Tula de Allende, Hidalgo"
}

data class MapsQaCheck(val name: String, val status: String, val ok: Boolean?)

data class MapsQaUiState(
    val mode: MapsMode,
    val running: Boolean = false,
    val checks: List<MapsQaCheck> = listOf(
        MapsQaCheck("1. GET maps/search", "Sin ejecutar", null),
        MapsQaCheck("2. GET maps/geocode", "Sin ejecutar", null),
        MapsQaCheck("3. GET maps/reverse-geocode", "Sin ejecutar", null),
        MapsQaCheck("4. POST maps/directions", "Sin ejecutar", null)
    )
)

@HiltViewModel
class MapsQaCheckViewModel @Inject constructor(
    private val maps: MapsRepository
) : ViewModel() {

    private val mutable = MutableStateFlow(MapsQaUiState(mode = maps.mode))
    val ui: StateFlow<MapsQaUiState> = mutable.asStateFlow()

    /** Ejecuta las cuatro operaciones una vez, en orden, sin reintentos. */
    fun runAll() {
        if (mutable.value.running || maps.mode != MapsMode.REAL) return
        mutable.update { it.copy(running = true) }
        viewModelScope.launch {
            set(0, summarize(maps.search(MapsQaFixtures.SEARCH_QUERY, limit = 3)) { "${it.size} resultado(s)" })
            set(1, summarize(maps.geocode(MapsQaFixtures.GEOCODE_ADDRESS)) { "lugar resuelto (${it.resultType ?: "sin tipo"})" })
            set(2, summarize(maps.reverseGeocode(MapsQaFixtures.UTTT)) { "lugar resuelto (${it.resultType ?: "sin tipo"})" })
            set(3, summarize(
                maps.directions(MapsDirectionsRequestDto(MapsQaFixtures.TULA_CENTRO, MapsQaFixtures.UTTT, "driving"))
            ) { "${it.distanceMeters / 1000.0} km, ${it.durationSeconds / 60} min, ${it.lines.size} tramo(s)" })
            mutable.update { it.copy(running = false) }
        }
    }

    private fun set(index: Int, check: Pair<String, Boolean>) = mutable.update { state ->
        state.copy(checks = state.checks.mapIndexed { i, c -> if (i == index) c.copy(status = check.first, ok = check.second) else c })
    }

    private fun <T> summarize(result: MapsResult<T>, ok: (T) -> String): Pair<String, Boolean> = when (result) {
        is MapsResult.Success -> "PASS · ${ok(result.value)}" to true
        is MapsResult.Failure -> "FAIL · ${result.reason.userMessage}" to false
    }
}

@Composable
fun MapsQaCheckScreen(onBack: () -> Unit, vm: MapsQaCheckViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TextButton(onClick = onBack) { Text("Volver") }
        Text("Mapas reales — validación QA (MAPS-001)", style = MaterialTheme.typography.titleMedium)
        Text(
            "Variante de laboratorio. Usa lugares públicos fijos; no usa tu ubicación. Modo: ${ui.mode}",
            style = MaterialTheme.typography.bodySmall
        )
        Button(
            onClick = vm::runAll,
            enabled = !ui.running && ui.mode == MapsMode.REAL,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (ui.running) "Ejecutando…" else "Ejecutar las 4 operaciones") }
        ui.checks.forEach { check ->
            Text(
                "${check.name}: ${check.status}",
                color = when (check.ok) {
                    true -> MaterialTheme.colorScheme.primary
                    false -> MaterialTheme.colorScheme.error
                    null -> MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}
