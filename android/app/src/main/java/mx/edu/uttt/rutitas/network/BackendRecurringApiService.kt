package mx.edu.uttt.rutitas.network

import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Tag
import mx.edu.uttt.rutitas.data.BackendSessionBinding

/**
 * Contratos HTTP recurrentes para Testing aislado.
 *
 * No habilita endpoints ni modifica el modo DEMO.
 * Los DTOs definitivos se incorporaran al validar
 * los esquemas OpenAPI y las respuestas del laboratorio.
 */
interface BackendRecurringApiService {

    // Publicaciones
    @GET("published-routes")
    suspend fun listPublications(): Response<ResponseBody>

    @GET("published-routes/{id}")
    suspend fun getPublication(
        @Path("id") id: String
    ): Response<ResponseBody>

    @POST("published-routes")
    suspend fun createPublication(
        @Header("Idempotency-Key") key: String,
        @Body body: RequestBody
    ): Response<ResponseBody>

    @PATCH("published-routes/{id}")
    suspend fun updatePublication(
        @Path("id") id: String,
        @Header("Idempotency-Key") key: String,
        @Body body: RequestBody
    ): Response<ResponseBody>

    // Viajes programados
    @GET("published-routes/{id}/trips")
    suspend fun listTrips(
        @Path("id") publicationId: String
    ): Response<ResponseBody>

    @GET("trips/{id}")
    suspend fun getTrip(
        @Path("id") tripId: String
    ): Response<ResponseBody>

    @POST("published-routes/{id}/trips")
    suspend fun createTrip(
        @Path("id") publicationId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: RequestBody
    ): Response<ResponseBody>

    @PATCH("trips/{id}")
    suspend fun updateTrip(
        @Path("id") tripId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: RequestBody
    ): Response<ResponseBody>

    @POST("trips/{id}/cancel")
    suspend fun cancelTrip(
        @Path("id") tripId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: RequestBody
    ): Response<ResponseBody>

    // Reservas
    @POST("trips/{id}/bookings")
    suspend fun createBooking(
        @Path("id") tripId: String,
        @Header("Idempotency-Key") key: String,
        @Body body: RequestBody
    ): Response<ResponseBody>

    @POST("bookings/{id}/cancel")
    suspend fun cancelBooking(
        @Path("id") bookingId: String,
        @Header("Idempotency-Key") key: String
    ): Response<ResponseBody>

    @GET("bookings/me")
    suspend fun getMyBookings(): Response<ResponseBody>

    @GET("trips/{id}/bookings")
    suspend fun getTripBookings(
        @Path("id") tripId: String
    ): Response<ResponseBody>

    // Emision de credenciales de idempotencia
    @POST("idempotency/keys")
    suspend fun issueIdempotencyKey(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Body body: BackendIdempotencyIssueRequestDto
    ): Response<BackendIdempotencyIssueResultDto>

    /**
     * Reserva tipada para el Backend aislado.
     * La clave debe obtenerse mediante el emisor autorizado.
     */
    @POST("trips/{id}/bookings")
    suspend fun createBookingTyped(
        @Path("id") tripId: String,
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Header("Idempotency-Key") key: String,
        @Body body: CreateBackendBookingRequestDto
    ): Response<BackendBookingDto>

    @GET("bookings/me")
    suspend fun getMyBookingsRaw(): Response<ResponseBody>

    // Lecturas tipadas del contrato recurrente candidato.
    // No habilitan conexiones ni operaciones de escritura.

    @GET("published-routes")
    suspend fun listPublishedRoutesTyped(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding
    ):
        Response<BackendPublishedRoutePageReadDto>

    @GET("published-routes/{id}/trips")
    suspend fun listTripInstancesTyped(
        @Path("id") publicationId: String,
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding
    ): Response<BackendTripPageReadDto>

    @GET("trips/{id}")
    suspend fun getTripInstanceTyped(
        @Path("id") tripId: String,
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding
    ): Response<BackendTripInstanceReadDto>
}
