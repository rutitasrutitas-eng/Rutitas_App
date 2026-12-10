package mx.edu.uttt.rutitas.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import mx.edu.uttt.rutitas.network.departureDifferenceLabel
import mx.edu.uttt.rutitas.viewmodel.RecommendationsUiState
import java.util.Locale

/**
 * Sugerencias de viaje (ML04). Siempre se rotulan como EXPERIMENTALES y, si Backend
 * declara fuente sintetica, como datos sinteticos: nunca se presentan como servicio productivo.
 */
@Composable
fun RouteRecommendationsList(state: RecommendationsUiState, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Sugerencias de viaje (experimental)",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.semantics { heading() }
        )
        when (state) {
            RecommendationsUiState.Idle -> Unit
            RecommendationsUiState.Loading -> {
                CircularProgressIndicator()
                Text("Buscando sugerencias…", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            }
            RecommendationsUiState.Empty -> Text(
                "No hay viajes sugeridos para tu búsqueda.",
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            is RecommendationsUiState.Error -> Text(
                state.message,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            is RecommendationsUiState.SessionEnded -> Text(
                state.message,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }
            )
            is RecommendationsUiState.Results -> {
                val r = state.result
                Text(
                    buildString {
                        append(if (r.trainedModel) "Ordenadas por el modelo de IA ${r.algorithmVersion}" else "Ordenadas por reglas ${r.algorithmVersion}")
                        if (r.syntheticSource) append(" · datos sintéticos de laboratorio")
                    },
                    style = MaterialTheme.typography.bodySmall
                )
                r.items.forEachIndexed { index, item ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Opción ${index + 1} · compatibilidad ${String.format(Locale.US, "%.0f", item.score)} de 100")
                            Text("Recogida a ${String.format(Locale.US, "%.1f", item.pickupDistanceKm)} km · destino a ${String.format(Locale.US, "%.1f", item.dropoffDistanceKm)} km")
                            Text("${departureDifferenceLabel(item.departureDifferenceMinutes)} · ${item.availableSeats} lugar(es)")
                            item.reasons.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        }
    }
}
