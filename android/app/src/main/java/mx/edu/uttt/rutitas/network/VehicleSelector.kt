package mx.edu.uttt.rutitas.network

import com.google.gson.Gson
import com.google.gson.JsonParseException
import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import retrofit2.http.Tag

/**
 * Selector de vehiculos del conductor, contrato candidato 018 (Mark):
 * GET /vehicles/me?scope=eligible devuelve los vehiculos verificados del actor del
 * JWT con su vehicleId persistente y plazas autorizadas. Ese vehicleId es el que
 * pide el contrato de programacion de viajes. Lectura apagada por defecto.
 */
interface VehicleApiService {
    @GET("vehicles/me")
    suspend fun listMyVehicles(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Query("scope") scope: String = "eligible"
    ): Response<ResponseBody>
}

/** Proyeccion publica: sin placas, ano ni datos del propietario. */
data class VehiclePublicDto(
    val vehicleId: String,
    val make: String,
    val model: String,
    val color: String,
    val enabledPassengerSeats: Int
)

data class VehicleListDto(val items: List<VehiclePublicDto>)

class VehicleSelectorRepository(
    private val api: VehicleApiService,
    private val session: BackendSessionState,
    private val tokenStore: SecureTokenStore,
    val enabled: Boolean
) {
    private val gson = Gson()

    suspend fun eligibleVehicles(): List<VehiclePublicDto> {
        ensureState(enabled) { "La seleccion de vehiculos todavia no esta disponible." }
        val binding = try {
            session.bind(tokenStore.read())
        } catch (_: IllegalStateException) {
            throw BackendClientStateException("Inicia sesion para consultar tus vehiculos.")
        }
        val response = api.listMyVehicles(binding.authorizationHeader(), binding)
        if (!response.isSuccessful) {
            response.errorBody()?.close()
            throw BackendHttpStatusException(response.code(), "vehiculos")
        }
        val text = response.body()?.use { body ->
            val source = body.source()
            source.request(MAX_BYTES + 1)
            if (source.buffer.size > MAX_BYTES) throw JsonParseException("Respuesta de vehiculos demasiado grande")
            source.buffer.readUtf8()
        } ?: throw JsonParseException("Respuesta de vehiculos vacia")
        val list = validate(gson.fromJson(text, VehicleListDto::class.java))
        if (!session.isCurrent(binding) || !binding.matchesToken(tokenStore.read())) {
            throw BackendSessionChangedException("La sesion cambio durante la consulta de vehiculos.")
        }
        return list.items
    }

    @Suppress("SENSELESS_COMPARISON")
    private fun validate(dto: VehicleListDto?): VehicleListDto {
        if (dto == null || dto.items == null) throw JsonParseException("Lista de vehiculos ausente")
        if (dto.items.size > MAX_ITEMS) throw JsonParseException("Demasiados vehiculos")
        dto.items.forEach { v ->
            val ok = v != null &&
                v.vehicleId != null && ID.matches(v.vehicleId) &&
                text(v.make, 80) && text(v.model, 80) && text(v.color, 60) &&
                v.enabledPassengerSeats in 1..4
            if (!ok) throw JsonParseException("Vehiculo invalido")
        }
        if (dto.items.map { it.vehicleId }.toSet().size != dto.items.size) {
            throw JsonParseException("vehicleId repetido")
        }
        return dto
    }

    @Suppress("SENSELESS_COMPARISON")
    private fun text(value: String?, max: Int) = value != null && value.isNotBlank() && value.length <= max

    private companion object {
        val ID = Regex("^[A-Za-z0-9_-]{1,64}$")
        const val MAX_ITEMS = 50
        const val MAX_BYTES = 64L * 1024L
    }
}
