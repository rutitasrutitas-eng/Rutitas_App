package mx.edu.uttt.rutitas.profilephoto

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import mx.edu.uttt.rutitas.network.BackendRecurringSessionInterceptor
import mx.edu.uttt.rutitas.network.BackendUnauthorizedInterceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * Solo laboratorios sin DEMO. Release queda apagado hasta que el contrato de
 * Mark este desplegado y Seguridad acredite la moderacion en Azure Testing.
 */
internal fun profilePhotoEnabledFor(debug: Boolean, demoMode: Boolean): Boolean =
    debug && !demoMode

@Module
@InstallIn(SingletonComponent::class)
object ProfilePhotoModule {

    @Provides
    @Singleton
    fun profilePhotoApi(
        retrofit: Retrofit,
        client: OkHttpClient,
        sessionInterceptor: BackendRecurringSessionInterceptor,
        unauthorizedInterceptor: BackendUnauthorizedInterceptor
    ): ProfilePhotoApiService {
        // Hasta 4 MiB de subida: plazo mayor que el de las consultas, sin reintentos.
        val photoClient = client.newBuilder()
            .callTimeout(60, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(sessionInterceptor)
            .addInterceptor(unauthorizedInterceptor)
            .build()

        return retrofit.newBuilder()
            .baseUrl(BuildConfig.BACKEND_BASE_URL)
            .client(photoClient)
            .build()
            .create(ProfilePhotoApiService::class.java)
    }

    @Provides
    @Singleton
    fun profilePhotoRepository(
        api: ProfilePhotoApiService,
        session: BackendSessionState,
        tokenStore: SecureTokenStore
    ): ProfilePhotoRepository = ProfilePhotoRepository(
        api = api,
        session = session,
        tokenStore = tokenStore,
        enabled = profilePhotoEnabledFor(BuildConfig.DEBUG, BuildConfig.DEMO_MODE)
    )
}
