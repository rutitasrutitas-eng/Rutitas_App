package mx.edu.uttt.rutitas.network

import com.google.gson.JsonParseException

/**
 * Gson no respeta la nulabilidad de Kotlin: un campo obligatorio ausente llega
 * como null a una propiedad no nula y falla despues, en la pantalla. Estas
 * comprobaciones aplican los campos requeridos del contrato candidato
 * openapi-recurring-v03 antes de entregar la respuesta, para que una respuesta
 * incompleta se trate como "respuesta invalida" y no como un cierre de la app.
 */
@Suppress("SENSELESS_COMPARISON")
internal object BackendRecurringReadValidation {

    private const val MAX_PAGE_ITEMS = 100

    private fun invalid(what: String): Nothing =
        throw JsonParseException("Respuesta incompleta: $what")

    private fun require(value: Boolean, what: String) {
        if (!value) invalid(what)
    }

    private fun page(items: List<*>?, page: Int, pageSize: Int, total: Long, totalPages: Long, what: String) {
        require(items != null, "$what.items")
        require(page >= 1 && pageSize in 1..MAX_PAGE_ITEMS, "$what.page")
        require(total >= 0 && totalPages >= 0, "$what.total")
        require(items!!.size <= pageSize, "$what.items excede pageSize")
        require(items.none { it == null }, "$what.items contiene null")
    }

    private fun location(value: BackendRecurringLocationDto?, what: String) {
        require(value != null && value.name != null, what)
        require(value!!.lat in -90.0..90.0 && value.lng in -180.0..180.0, "$what coordenadas")
    }

    private fun pickupPoints(values: List<BackendRecurringPickupPointDto>?, what: String) {
        require(values != null, what)
        values!!.forEach {
            require(it != null && it.pickupPointId != null, what)
            location(it.location, "$what.location")
        }
    }

    fun publication(dto: BackendPublishedRouteReadDto): BackendPublishedRouteReadDto = dto.also {
        require(it.publishedRouteId != null && it.status != null, "publicacion")
        require(it.days != null && it.departureLocalTime != null && it.timeZoneId != null, "publicacion.horario")
        location(it.origin, "publicacion.origin")
        location(it.destination, "publicacion.destination")
        pickupPoints(it.pickupPoints, "publicacion.pickupPoints")
    }

    fun trip(dto: BackendTripInstanceReadDto): BackendTripInstanceReadDto = dto.also {
        require(it.tripInstanceId != null && it.publishedRouteId != null && it.status != null, "viaje")
        require(it.serviceDate != null && it.departureAtUtc != null && it.timeZoneId != null, "viaje.fecha")
        require(it.departureLocalTime != null, "viaje.hora")
        require(it.capacity >= 0 && it.availableSeats >= 0 && it.occupiedSeats >= 0, "viaje.asientos")
        location(it.origin, "viaje.origin")
        location(it.destination, "viaje.destination")
        pickupPoints(it.pickupPoints, "viaje.pickupPoints")
    }

    fun booking(dto: BackendBookingReadDto): BackendBookingReadDto = dto.also {
        require(it.bookingId != null && it.tripInstanceId != null, "reservacion")
        require(it.status != null && it.createdAtUtc != null && it.seats >= 1, "reservacion.estado")
        require(it.acceptedConditions != null, "reservacion.acceptedConditions")
    }

    fun driverBooking(dto: BackendDriverBookingReadDto): BackendDriverBookingReadDto = dto.also {
        require(it.bookingId != null && it.tripInstanceId != null, "reservacion del viaje")
        require(it.status != null && it.createdAtUtc != null && it.seats >= 1, "reservacion del viaje.estado")
    }

    fun publications(dto: BackendPublishedRoutePageReadDto) = dto.also {
        page(it.items, it.page, it.pageSize, it.total, it.totalPages, "publicaciones")
        it.items.forEach(::publication)
    }

    fun trips(dto: BackendTripPageReadDto) = dto.also {
        page(it.items, it.page, it.pageSize, it.total, it.totalPages, "viajes")
        it.items.forEach(::trip)
    }

    fun myBookings(dto: BackendBookingPageReadDto) = dto.also {
        page(it.items, it.page, it.pageSize, it.total, it.totalPages, "reservaciones")
        it.items.forEach(::booking)
    }

    fun driverBookings(dto: BackendDriverBookingPageReadDto) = dto.also {
        page(it.items, it.page, it.pageSize, it.total, it.totalPages, "reservaciones del viaje")
        it.items.forEach(::driverBooking)
    }
}
