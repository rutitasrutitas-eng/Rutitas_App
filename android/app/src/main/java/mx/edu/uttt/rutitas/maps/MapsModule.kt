package mx.edu.uttt.rutitas.maps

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
 * Solo habilita el mock en laboratorios. MapsMode.REAL no se devuelve aqui
 * hasta que Seguridad acredite el proveedor real en Azure Testing.
 */
internal fun mapsModeFor(
    debug: Boolean,
    demoMode: Boolean,
    mapsMockEnabled: Boolean
): MapsMode =
    if (debug && !demoMode && mapsMockEnabled) MapsMode.MOCK else MapsMode.DISABLED

@Module
@InstallIn(SingletonComponent::class)
object MapsModule {

    @Provides
    @Singleton
    fun mapsApi(
        retrofit: Retrofit,
        client: OkHttpClient,
        sessionInterceptor: BackendRecurringSessionInterceptor,
        unauthorizedInterceptor: BackendUnauthorizedInterceptor
    ): MapsApiService {
        val mapsClient = client.newBuilder()
            .callTimeout(25, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(sessionInterceptor)
            .addInterceptor(unauthorizedInterceptor)
            .build()

        return retrofit.newBuilder()
            .baseUrl(BuildConfig.MAPS_MOCK_BASE_URL)
            .client(mapsClient)
            .build()
            .create(MapsApiService::class.java)
    }

    @Provides
    @Singleton
    fun mapsRepository(
        api: MapsApiService,
        session: BackendSessionState,
        tokenStore: SecureTokenStore
    ): MapsRepository = MapsRepository(
        api = api,
        session = session,
        tokenStore = tokenStore,
        mode = mapsModeFor(
            debug = BuildConfig.DEBUG,
            demoMode = BuildConfig.DEMO_MODE,
            mapsMockEnabled = BuildConfig.ENABLE_MAPS_MOCK
        )
    )
}
