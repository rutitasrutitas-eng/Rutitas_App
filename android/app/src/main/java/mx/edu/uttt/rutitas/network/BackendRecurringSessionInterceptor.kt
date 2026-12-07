package mx.edu.uttt.rutitas.network

import mx.edu.uttt.rutitas.data.BackendSessionBinding
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException
import javax.inject.Inject

/** Rejects unbound or stale recurrent requests before they reach the host. */
class BackendRecurringSessionInterceptor @Inject constructor(
    private val session: BackendSessionState,
    private val tokenStore: SecureTokenStore
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val binding = request.tag(BackendSessionBinding::class.java)
            ?: throw IOException("Falta la vinculacion de sesion recurrente.")
        val authorization = request.header("Authorization")
            ?: throw IOException("Falta la autenticacion de sesion.")

        if (authorization != binding.authorizationHeader()) {
            throw IOException("La solicitud no coincide con su sesion.")
        }

        if (!session.isCurrent(binding) ||
            !binding.matchesToken(tokenStore.read())
        ) {
            throw IOException("La sesion cambio antes del envio.")
        }

        return chain.proceed(request)
    }
}
