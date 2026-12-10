package mx.edu.uttt.rutitas.maps

import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.network.MapsDirectionsRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.Tag

/**
 * Cuatro operaciones de MAPS-001 a traves del Backend de Rutitas.
 * Android envia el JWT de la sesion; nunca una clave de Azure Maps.
 */
interface MapsApiService {

    @GET("maps/search")
    suspend fun search(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Query("q") query: String,
        @Query("limit") limit: Int,
        @Query("countryCode") countryCode: String,
        @Query("latitude") latitude: Double?,
        @Query("longitude") longitude: Double?
    ): Response<MapsSearchWire>

    @GET("maps/geocode")
    suspend fun geocode(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Query("address") address: String,
        @Query("countryCode") countryCode: String
    ): Response<MapsPlaceWire>

    @GET("maps/reverse-geocode")
    suspend fun reverseGeocode(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double
    ): Response<MapsPlaceWire>

    @POST("maps/directions")
    suspend fun directions(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Body request: MapsDirectionsRequestDto
    ): Response<MapsDirectionsWire>
}
