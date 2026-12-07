package mx.edu.uttt.rutitas.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import mx.edu.uttt.rutitas.ui.components.BackendSeatSelector
import mx.edu.uttt.rutitas.ui.components.BackendPickupPointSelector
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.google.gson.JsonObject
import mx.edu.uttt.rutitas.network.BackendPublishedRouteReadDto
import mx.edu.uttt.rutitas.network.BackendTripInstanceReadDto
import mx.edu.uttt.rutitas.viewmodel.BackendRecurringTripsViewModel
import mx.edu.uttt.rutitas.ui.components.RutitasTopBar
import mx.edu.uttt.rutitas.ui.components.PrimaryButton
import mx.edu.uttt.rutitas.ui.components.InfoCard
import mx.edu.uttt.rutitas.ui.theme.RColors
import java.time.LocalDate

private val rutitasBlue = RColors.Blue
private val rutitasNavy = RColors.Text


private fun placeLabel(location: JsonObject): String {
    for (field in listOf("name", "label", "address", "description")) {
        val value = location.get(field)
        if (value != null && value.isJsonPrimitive) {
            val label = runCatching { value.asString }.getOrNull()
            if (!label.isNullOrBlank()) return label
        }
    }
    return "Ubicacion por consultar"
}

@Composable
fun BackendRecurringTripsScreen(
    onBack: () -> Unit,
    vm: BackendRecurringTripsViewModel = hiltViewModel()
) {
    val ui by vm.uiState.collectAsState()

    var showQaPreview058 by remember {
        mutableStateOf(false)
    }
    val initialDate = remember { LocalDate.now().toString() }
    var tripRangeFrom by remember { mutableStateOf(initialDate) }
    var tripRangeTo by remember { mutableStateOf(initialDate) }

    Scaffold(
        topBar = {
            RutitasTopBar("Viajes disponibles", onBack)
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {

            item {
                Text(
                    text = "Encuentra tu proximo viaje",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = rutitasNavy
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = "Consulta rutas, horarios y lugares disponibles.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFF475569)
                )
            }

            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = Color(0xFFEFF6FF)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Viajes recurrentes",
                            fontWeight = FontWeight.Bold,
                            color = rutitasNavy
                        )

                        Text(
                            text = "Las consultas del Backend candidato " +
                                "permanecen protegidas hasta su habilitacion en Testing.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF475569)
                        )

                        Text(
                            text = "Periodo de salidas (máximo 30 días)",
                            style = MaterialTheme.typography.labelMedium,
                            color = rutitasNavy
                        )
                        OutlinedTextField(
                            value = tripRangeFrom,
                            onValueChange = { if (it.length <= 10) tripRangeFrom = it },
                            label = { Text("Desde (AAAA-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = tripRangeTo,
                            onValueChange = { if (it.length <= 10) tripRangeTo = it },
                            label = { Text("Hasta (AAAA-MM-DD)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        PrimaryButton(
                            text = "Consultar rutas disponibles",
                            loading = ui.loading,
                            enabled = !ui.loading,
                            onClick = vm::loadPublications
                        )
                    }
                }
            }

            if (
                mx.edu.uttt.rutitas.BuildConfig.DEBUG &&
                !mx.edu.uttt.rutitas.BuildConfig.DEMO_MODE
            ) {
                item {
                    OutlinedButton(
                        onClick = {
                            showQaPreview058 = !showQaPreview058
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (showQaPreview058)
                                "Ocultar ejemplo de reserva"
                            else
                                "Ver ejemplo de reserva (Testing)"
                        )
                    }
                }

                if (showQaPreview058) {
                    item {
                        Text(
                            text = "EJEMPLO LOCAL - NO ES UN VIAJE REAL",
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium
                        )

                        Spacer(Modifier.height(12.dp))

                        SelectedTripCard(
                            trip = qaPreviewTrip058(),
                            onClose = {
                                showQaPreview058 = false
                            }
                        )
                    }
                }
            }

            if (ui.errorMessage != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFFFF1F2)
                        ),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Text(
                            text = ui.errorMessage ?: "",
                            color = Color(0xFF9F1239),
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            if (ui.hasLoadedPublications && ui.publications.isEmpty()) {
                item {
                    Text("No hay publicaciones disponibles.")
                }
            }

            items(
                items = ui.publications,
                key = { it.publishedRouteId }
            ) { publication ->
                PublishedRouteCard(
                    publication = publication,
                    enabled = !ui.loading &&
                        publication.status == "PUBLISHED",
                    onSelect = {
                        vm.selectPublication(
                            publication.publishedRouteId,
                            tripRangeFrom,
                            tripRangeTo
                        )
                    }
                )
            }

            if (ui.selectedPublicationId != null) {
                item {
                    Text(
                        text = "Proximas salidas",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = rutitasNavy
                    )
                }

                items(
                    items = ui.trips,
                    key = { it.tripInstanceId }
                ) { trip ->
                    TripOptionCard(
                        trip = trip,
                        enabled = !ui.loading &&
                            trip.status == "SCHEDULED" &&
                            trip.bookingEnabled &&
                            trip.availableSeats > 0,
                        onSelect = {
                            vm.selectTrip(trip.tripInstanceId)
                        }
                    )
                }
            }

            ui.selectedTrip?.let { trip ->
                item {
                    SelectedTripCard(
                        trip = trip,
                        onClose = vm::clearSelection
                    )
                }
            }
        }
    }
}

@Composable
private fun PublishedRouteCard(
    publication: BackendPublishedRouteReadDto,
    enabled: Boolean,
    onSelect: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text(
                text = "${placeLabel(publication.origin)}  →  " +
                    placeLabel(publication.destination),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = rutitasNavy
            )

            Text(
                text = "Salida: ${publication.departureLocalTime}",
                color = Color(0xFF475569)
            )

            Text(
                text = "Dias: ${publication.days.joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall
            )

            Button(
                onClick = onSelect,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Ver proximas salidas")
            }
        }
    }
}

@Composable
private fun TripOptionCard(
    trip: BackendTripInstanceReadDto,
    enabled: Boolean,
    onSelect: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text(
                text = "Salida ${trip.serviceDate}",
                fontWeight = FontWeight.Bold,
                color = rutitasNavy
            )

            Text("Horario: ${trip.departureLocalTime}")

            Text(
                text = "Asientos disponibles: ${trip.availableSeats}",
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) rutitasBlue
                    else Color(0xFF64748B)
            )

            if (!enabled) {
                Text(
                    text = "Reserva no disponible",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            OutlinedButton(
                onClick = onSelect,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Ver detalles del viaje")
            }
        }
    }
}

@Composable
internal fun SelectedTripCard(
    trip: BackendTripInstanceReadDto,
    onClose: () -> Unit
) {
    var seats by remember(trip.tripInstanceId) {
        mutableIntStateOf(1)
    }

    var pickupId by remember(trip.tripInstanceId) {
        mutableStateOf<String?>(null)
    }

    val limit = trip.availableSeats.coerceIn(0, 4)

    val validPickup = trip.pickupPoints.any {
        it.pickupPointId.isNotBlank() &&
            it.pickupPointId == pickupId
    }

    val validSeats = seats in 1..limit

    val canPrepare =
        trip.status == "SCHEDULED" &&
        trip.bookingEnabled &&
        validPickup &&
        validSeats &&
        trip.conditionsVersion > 0

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFFDBEAFE)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Tu proximo viaje",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = rutitasNavy
                )

                Text(
                    text = "${placeLabel(trip.origin)} → " +
                        placeLabel(trip.destination)
                )

                Text(
                    text = "Salida: ${trip.serviceDate} · " +
                        trip.departureLocalTime
                )

                Text(
                    text = "Lugares disponibles: ${trip.availableSeats}"
                )
            }
        }

        BackendPickupPointSelector(
            points = trip.pickupPoints,
            selectedPointId = pickupId,
            onPointSelected = { pickupId = it }
        )

        BackendSeatSelector(
            selectedSeats = seats,
            availableSeats = trip.availableSeats,
            onSeatsChange = { seats = it }
        )

        InfoCard {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Resumen de tu seleccion",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                Text("Pasajeros: $seats")

                Text(
                    text = if (validPickup) {
                        "Punto de encuentro seleccionado"
                    } else {
                        "Elige tu punto de encuentro"
                    }
                )

                Text(
                    text = if (canPrepare) {
                        "Seleccion completa. La reserva " +
                            "seguira deshabilitada hasta " +
                            "autorizar Backend Testing."
                    } else {
                        "Completa una seleccion valida " +
                            "para continuar cuando el " +
                            "servicio este disponible."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF475569)
                )
            }
        }

        PrimaryButton(
            text = "Reservar asiento",
            enabled = false,
            onClick = {}
        )

        OutlinedButton(
            onClick = onClose,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Volver a los viajes")
        }
    }
}

/**
 * Exclusivamente para QA visual.
 * Nunca se utiliza para una solicitud HTTP ni una reserva.
 */
internal fun qaPreviewTrip058(): BackendTripInstanceReadDto {
    fun location(name: String): JsonObject =
        JsonObject().apply {
            addProperty("name", name)
        }

    return BackendTripInstanceReadDto(
        tripInstanceId = "QA_PREVIEW_TRIP_058",
        publishedRouteId = "QA_PREVIEW_ROUTE_058",
        serviceDate = "2026-12-07",
        departureAtUtc = "2026-12-07T14:00:00Z",
        timeZoneId = "America/Mexico_City",
        capacity = 4,
        availableSeats = 3,
        occupiedSeats = 1,
        status = "SCHEDULED",
        bookingEnabled = true,
        bookingDisabledReason = null,
        version = 1L,
        conditionsVersion = 1L,
        departureLocalTime = "08:00",
        origin = location("Tepeji del Rio"),
        destination = location("UTTT"),
        pickupPoints = listOf(
            mx.edu.uttt.rutitas.network.BackendRecurringPickupPointDto(
                pickupPointId = "QA_PREVIEW_PICKUP_1",
                location = location("Centro de Tepeji"),
                order = 0
            ),
            mx.edu.uttt.rutitas.network.BackendRecurringPickupPointDto(
                pickupPointId = "QA_PREVIEW_PICKUP_2",
                location = location("El Carmen"),
                order = 1
            )
        )
    )
}
