package mx.edu.uttt.rutitas.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.MapsCoordinateDto
import mx.edu.uttt.rutitas.network.MapsDirectionsRequestDto
import mx.edu.uttt.rutitas.network.MapsMockApiService
import mx.edu.uttt.rutitas.network.MapsMockRepository
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject

data class BackendMapsMockUiState(
    val loading: Boolean = false,
    val operation: String = "",
    val result: String = "",
    val error: String? = null
)

@HiltViewModel
class BackendMapsMockViewModel @Inject constructor(
    api: MapsMockApiService,
    session: BackendSessionState,
    tokenStore: SecureTokenStore
) : ViewModel() {

    private val repository = MapsMockRepository(
        api = api,
        session = session,
        tokenStore = tokenStore,
        enabled = BuildConfig.ENABLE_MAPS_MOCK
    )

    private val _ui = MutableStateFlow(BackendMapsMockUiState())

    val ui: StateFlow<BackendMapsMockUiState> = _ui.asStateFlow()

    private fun execute(
        operation: String,
        action: suspend () -> String
    ) {
        if (_ui.value.loading) return

        viewModelScope.launch {
            _ui.value = BackendMapsMockUiState(
                loading = true,
                operation = operation
            )

            try {
                val result = action()

                _ui.value = BackendMapsMockUiState(
                    operation = operation,
                    result = result
                )

            } catch (e: CancellationException) {
                throw e

            } catch (e: HttpException) {
                val message = when (e.code()) {
                    400 -> "Solicitud rechazada por Backend (400)."
                    401 -> "Sesion no autorizada (401). Inicia sesion nuevamente."
                    403 -> "Acceso denegado (403)."
                    404 -> "Lugar no encontrado (404)."
                    429 -> "Demasiadas solicitudes (429)."
                    502, 503, 504 ->
                        "Servicio Maps no disponible (${e.code()})."
                    else -> "Error HTTP ${e.code()}."
                }

                _ui.value = BackendMapsMockUiState(
                    operation = operation,
                    error = message
                )

            } catch (e: IllegalArgumentException) {
                _ui.value = BackendMapsMockUiState(
                    operation = operation,
                    error = "Datos invalidos o respuesta Maps incorrecta."
                )

            } catch (e: IOException) {
                _ui.value = BackendMapsMockUiState(
                    operation = operation,
                    error = mx.edu.uttt.rutitas.network.BackendErrorHandler.from(e).message
                )

            } catch (e: Exception) {
                _ui.value = BackendMapsMockUiState(
                    operation = operation,
                    error = "No fue posible completar la operacion Maps."
                )
            }
        }
    }

    fun search(query: String) = execute("Maps Search") {
        val response = repository.search(query.trim())

        if (response.items.isEmpty()) {
            "No se encontraron lugares."
        } else {
            response.items.joinToString("\n\n") { place ->
                "${place.label}\n" +
                "Latitud: ${place.position.latitude}\n" +
                "Longitud: ${place.position.longitude}\n" +
                "Direccion: ${place.formattedAddress ?: "Sin direccion"}"
            }
        }
    }

    fun geocode(address: String) = execute("Maps Geocode") {
        val place = repository.geocode(address.trim())

        "${place.label}\n" +
        "Latitud: ${place.position.latitude}\n" +
        "Longitud: ${place.position.longitude}\n" +
        "Direccion: ${place.formattedAddress ?: "Sin direccion"}"
    }

    fun reverseGeocode(
        latitude: Double,
        longitude: Double
    ) = execute("Maps Reverse Geocode") {
        val place = repository.reverseGeocode(latitude, longitude)

        "${place.label}\n" +
        "Direccion: ${place.formattedAddress ?: "Sin direccion"}\n" +
        "Latitud: ${place.position.latitude}\n" +
        "Longitud: ${place.position.longitude}"
    }

    fun directions(
        originLat: Double,
        originLon: Double,
        destinationLat: Double,
        destinationLon: Double
    ) = execute("Maps Directions") {

        val response = repository.directions(
            MapsDirectionsRequestDto(
                origin = MapsCoordinateDto(
                    originLat,
                    originLon
                ),
                destination = MapsCoordinateDto(
                    destinationLat,
                    destinationLon
                ),
                travelMode = "driving"
            )
        )

        "Proveedor: ${response.provider}\n" +
        "Distancia: ${response.distanceMeters} metros\n" +
        "Duracion: ${response.durationSeconds} segundos\n" +
        "Geometria: ${response.geometry.get("type").asString}\n" +
        "Calculado: ${response.calculatedAtUtc}"
    }

    fun inputError() {
        if (_ui.value.loading) return

        _ui.value = BackendMapsMockUiState(
            error = "Introduce coordenadas numericas validas."
        )
    }
}
