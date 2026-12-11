package mx.edu.uttt.rutitas.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mx.edu.uttt.rutitas.viewmodel.BackendHomeViewModel

@Composable
fun BackendHomeScreen(
    onOpenRoutes: () -> Unit,
    onOpenBookings: () -> Unit,
    onOpenMaps: () -> Unit,
    onOpenMapsQa: () -> Unit = {},
    onOpenTripPoints: () -> Unit = {},
    onOpenProfile: () -> Unit,
    onLoggedOut: () -> Unit,
    vm: BackendHomeViewModel = hiltViewModel()
) {
    val user by vm.user.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            Surface(tonalElevation = 2.dp) {
                Text(
                    "Rutitas - Cuenta",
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
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Cuenta conectada al Backend",
                style = MaterialTheme.typography.headlineSmall
            )

            if (user != null) {
                Text("Nombre: ${user?.displayName.orEmpty()}")
                Text("Correo: ${user?.email.orEmpty()}")

                OutlinedButton(
                    onClick = onOpenProfile,
                    enabled = !ui.loading
                ) {
                    Text("Consultar y editar perfil")
                }

                OutlinedButton(
                    onClick = onOpenRoutes,
                    enabled = !ui.loading
                ) {
                    Text("Consultar rutas Backend")
                }

                OutlinedButton(
                    onClick = onOpenBookings,
                    enabled = !ui.loading
                ) {
                    Text("Mis reservaciones")
                }

                if (mx.edu.uttt.rutitas.BuildConfig.MAPS_REAL_ENABLED) {
                    OutlinedButton(
                        onClick = onOpenMapsQa,
                        enabled = !ui.loading
                    ) {
                        Text("Mapas reales - validación QA")
                    }

                    OutlinedButton(
                        onClick = onOpenTripPoints,
                        enabled = !ui.loading
                    ) {
                        Text("Puntos del viaje - mapas reales (QA)")
                    }
                }

                if (mx.edu.uttt.rutitas.BuildConfig.ENABLE_MAPS_MOCK) {
                    OutlinedButton(
                        onClick = onOpenMaps,
                        enabled = !ui.loading
                    ) {
                        Text("Maps Mock - Testing")
                    }
                }
            } else {
                Text("No hay una sesion activa.")
            }

            Text(
                "Las escrituras recurrentes siguen deshabilitadas; las consultas dependen de la disponibilidad de Testing.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            ui.error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Button(
                onClick = {
                    if (user == null || ui.error != null) {
                        onLoggedOut()
                    } else {
                        vm.logout(onLoggedOut)
                    }
                },
                enabled = !ui.loading
            ) {
                Text(
                    when {
                        ui.loading -> "Cerrando sesion..."
                        user == null || ui.error != null ->
                            "Volver al inicio de sesion"
                        else -> "Cerrar sesion"
                    }
                )
            }
        }
    }
}
