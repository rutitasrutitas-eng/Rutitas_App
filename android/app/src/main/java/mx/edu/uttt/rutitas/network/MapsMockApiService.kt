package mx.edu.uttt.rutitas.network

import mx.edu.uttt.rutitas.data.BackendSessionBinding
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Query
import retrofit2.http.Tag

/**
 * Existing MAPS-001 mock routes on their own laboratory origin.
 * The paths and DTOs are retained from BackendApiService; this interface
 * prevents the Maps host from replacing the main Backend origin.
 */
interface MapsMockApiService {
    @GET("maps/search")
    suspend fun search(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Query("q") query: String,
        @Query("limit") limit: Int = 5,
        @Query("countryCode") countryCode: String = "MX",
        @Query("latitude") latitude: Double? = null,
        @Query("longitude") longitude: Double? = null
    ): MapsSearchResponseDto

    @GET("maps/geocode")
    suspend fun geocode(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Query("address") address: String,
        @Query("countryCode") countryCode: String = "MX"
    ): MapsPlaceDto

    @GET("maps/reverse-geocode")
    suspend fun reverseGeocode(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double
    ): MapsPlaceDto

    @POST("maps/directions")
    suspend fun directions(
        @Header("Authorization") authorization: String,
        @Tag binding: BackendSessionBinding,
        @Body request: MapsDirectionsRequestDto
    ): MapsDirectionsResponseDto
}
