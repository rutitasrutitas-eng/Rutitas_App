package mx.edu.uttt.rutitas.maps

import mx.edu.uttt.rutitas.network.MapsCoordinateDto
import java.time.Instant

/** Origen comprobado de una respuesta. La interfaz debe rotular MOCK como simulado. */
enum class MapsSource { MOCK, AZURE_MAPS }

/** Proveedor que se espera del Backend. No existe cambio automatico entre modos. */
enum class MapsMode(val source: MapsSource?) {
    DISABLED(null),
    MOCK(MapsSource.MOCK),
    REAL(MapsSource.AZURE_MAPS)
}

data class MapsPlace(
    val label: String,
    val position: MapsCoordinateDto,
    val formattedAddress: String?,
    val providerId: String?,
    val countryCode: String?,
    val resultType: String?,
    val source: MapsSource
)

data class MapsRoute(
    val origin: MapsCoordinateDto,
    val destination: MapsCoordinateDto,
    val distanceMeters: Long,
    val durationSeconds: Long,
    /** Un elemento por tramo. Los tramos de MultiLineString no deben unirse entre si. */
    val lines: List<List<MapsCoordinateDto>>,
    val calculatedAt: Instant,
    val source: MapsSource
)

sealed interface MapsResult<out T> {
    data class Success<T>(val value: T) : MapsResult<T>
    data class Failure(val reason: MapsFailure) : MapsResult<Nothing>
}

/** Motivos de fallo. Ninguno provoca reintentos automaticos ni resultados simulados. */
sealed class MapsFailure(val userMessage: String) {
    object Disabled : MapsFailure("Los mapas aun no estan disponibles en esta version.")
    object InvalidRequest : MapsFailure("Revisa los datos de ubicacion e intenta de nuevo.")
    object SessionRequired : MapsFailure("Inicia sesion para usar los mapas.")
    object SessionChanged : MapsFailure("La sesion cambio. Vuelve a realizar la consulta.")
    object Forbidden : MapsFailure("Tu cuenta no tiene acceso a los mapas.")
    object NotFound : MapsFailure("No se encontro la ubicacion o el recorrido.")
    object PayloadTooLarge : MapsFailure("El recorrido tiene demasiados datos.")
    data class RateLimited(val retryAfterSeconds: Long) :
        MapsFailure("Demasiadas consultas. Espera $retryAfterSeconds segundos.")
    object ProviderError : MapsFailure("El servicio de mapas respondio con un error.")
    data class Unavailable(val retryAfterSeconds: Long?) :
        MapsFailure("El servicio de mapas no esta disponible por ahora.")
    object Timeout : MapsFailure("El servicio de mapas tardo demasiado en responder.")
    object Network : MapsFailure("No se pudo conectar. Revisa tu internet.")
    object InvalidResponse : MapsFailure("El servicio de mapas devolvio datos no validos.")
    data class Unexpected(val statusCode: Int) :
        MapsFailure("No fue posible consultar los mapas.")
}
