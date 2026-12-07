package mx.edu.uttt.rutitas.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import mx.edu.uttt.rutitas.ui.theme.RColors

/**
 * Selector de asientos reutilizable.
 * No realiza operaciones HTTP ni crea reservas.
 */
@Composable
fun BackendSeatSelector(
    selectedSeats: Int,
    availableSeats: Int,
    onSeatsChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val limit = availableSeats.coerceIn(0, 4)
    val validSelection = selectedSeats in 1..limit

    InfoCard {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Lugares para tu viaje",
                style = MaterialTheme.typography.titleMedium
            )

            Text(
                text = if (limit == 0) {
                    "No hay asientos disponibles"
                } else {
                    "$limit disponibles"
                },
                color = RColors.Muted
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Pasajeros",
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    enabled = validSelection && selectedSeats > 1,
                    onClick = { onSeatsChange(selectedSeats - 1) }
                ) {
                    Icon(
                        Icons.Filled.Remove,
                        contentDescription = "Quitar asiento"
                    )
                }

                Text(
                    text = "$selectedSeats",
                    style = MaterialTheme.typography.titleLarge
                )

                IconButton(
                    enabled = validSelection && selectedSeats < limit,
                    onClick = { onSeatsChange(selectedSeats + 1) }
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = "Agregar asiento"
                    )
                }
            }

            if (!validSelection) {
                Text(
                    text = "Seleccion no disponible. Consulta los lugares del viaje.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}