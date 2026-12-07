package mx.edu.uttt.rutitas.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.gson.JsonObject
import mx.edu.uttt.rutitas.network.BackendRecurringPickupPointDto
import mx.edu.uttt.rutitas.ui.theme.RColors

/**
 * Selector visual de puntos de abordaje.
 * Mantiene el ID real sin mostrarlo al pasajero.
 * No realiza llamadas HTTP ni guarda reservas.
 */
@Composable
fun BackendPickupPointSelector(
    points: List<BackendRecurringPickupPointDto>,
    selectedPointId: String?,
    onPointSelected: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val orderedPoints = points.sortedBy { it.order }

    InfoCard {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "¿Dónde subirás?",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = "Selecciona tu punto de encuentro.",
                color = RColors.Muted,
                style = MaterialTheme.typography.bodySmall
            )

            if (orderedPoints.isEmpty()) {
                Text(
                    text = "Este viaje no tiene puntos de abordaje disponibles.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            orderedPoints.forEachIndexed { index, point ->
                val selected = point.pickupPointId == selectedPointId
                val enabled = point.pickupPointId.isNotBlank()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(enabled = enabled) {
                            onPointSelected(point.pickupPointId)
                        }
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(
                        selected = selected,
                        onClick = {
                            if (enabled) {
                                onPointSelected(point.pickupPointId)
                            }
                        },
                        enabled = enabled
                    )

                    Spacer(Modifier.width(8.dp))

                    Column {
                        Text(
                            text = pickupLabel(point.location, index),
                            style = MaterialTheme.typography.bodyLarge
                        )

                        Text(
                            text = "Parada ${index + 1}",
                            color = RColors.Muted,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

private fun pickupLabel(location: JsonObject, index: Int): String {
    for (field in listOf("name", "label", "address", "description")) {
        val value = location.get(field)

        if (value != null && value.isJsonPrimitive) {
            val text = runCatching { value.asString }.getOrNull()

            if (!text.isNullOrBlank()) {
                return text
            }
        }
    }

    return "Punto de encuentro ${index + 1}"
}