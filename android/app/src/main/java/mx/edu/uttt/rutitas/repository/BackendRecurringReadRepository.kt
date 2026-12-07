package mx.edu.uttt.rutitas.repository

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.network.BackendPublishedRoutePageReadDto
import mx.edu.uttt.rutitas.network.BackendRecurringApiService
import mx.edu.uttt.rutitas.network.BackendTripInstanceReadDto
import mx.edu.uttt.rutitas.network.BackendTripPageReadDto
import retrofit2.Response
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Consultas del contrato recurrente 0.3.0-candidate.
 *
 * No usa Room ni las rutas DEMO.
 * Las operaciones HTTP permanecen bloqueadas hasta contar
 * con un host recurrente de Testing autorizado.
 */
@Singleton
class BackendRecurringReadRepository @Inject constructor(
    private val api: BackendRecurringApiService,
    private val session: BackendSessionState
) {
    private val mutex = Mutex()

    private val candidateReadEnabled = false

    private fun requireTestingAccess() {
        check(BuildConfig.DEBUG && !BuildConfig.DEMO_MODE) {
            "Las consultas recurrentes solo se admiten en Testing."
        }

        check(!session.user.value?.id.isNullOrBlank()) {
            "Se requiere una sesion Backend verificada."
        }

        check(candidateReadEnabled) {
            "El servicio recurrente aun no esta disponible para Android Testing."
        }
    }

    private fun <T : Any> requireSuccess(
        response: Response<T>,
        operation: String
    ): T {
        check(response.isSuccessful) {
            "No se pudo completar $operation (HTTP ${response.code()})."
        }

        return requireNotNull(response.body()) {
            "Respuesta vacia en $operation."
        }
    }

    suspend fun publications(): BackendPublishedRoutePageReadDto =
        mutex.withLock {
            requireTestingAccess()

            requireSuccess(
                api.listPublishedRoutesTyped(),
                "consulta de publicaciones"
            )
        }

    suspend fun trips(
        publicationId: String
    ): BackendTripPageReadDto = mutex.withLock {
        require(publicationId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) {
            "Identificador de publicacion invalido."
        }

        requireTestingAccess()

        requireSuccess(
            api.listTripInstancesTyped(publicationId),
            "consulta de viajes"
        )
    }

    suspend fun tripDetail(
        tripId: String
    ): BackendTripInstanceReadDto = mutex.withLock {
        require(tripId.matches(Regex("[A-Za-z0-9_-]{1,64}"))) {
            "Identificador de viaje invalido."
        }

        requireTestingAccess()

        val trip = requireSuccess(
            api.getTripInstanceTyped(tripId),
            "detalle del viaje"
        )

        check(trip.tripInstanceId == tripId) {
            "El Backend devolvio un viaje diferente al solicitado."
        }

        trip
    }
}