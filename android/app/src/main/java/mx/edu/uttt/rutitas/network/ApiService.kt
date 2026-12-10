package mx.edu.uttt.rutitas.network

import mx.edu.uttt.rutitas.database.RouteEntity
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST

/** Contrato del backend futuro. En modo DEMO no se invoca (ver AppConfig.DEMO_MODE). */
interface ApiService {
    @POST("auth/login") suspend fun login(@Body body: LoginRequest): LoginResponse
}

data class LoginRequest(val email: String, val password: String) {
    override fun toString(): String = "LoginRequest([redacted])"
}
data class LoginResponse(val token: String, val name: String, val email: String) {
    override fun toString(): String = "LoginResponse([redacted])"
}
