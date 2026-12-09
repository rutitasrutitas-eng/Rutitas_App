package mx.edu.uttt.rutitas.moderation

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

/** Solo laboratorios sin DEMO hasta acreditar el proveedor real en Azure Testing. */
internal fun textModerationEnabledFor(debug: Boolean, demoMode: Boolean): Boolean =
    debug && !demoMode

@Module
@InstallIn(SingletonComponent::class)
object TextModerationModule {

    @Provides
    @Singleton
    fun textModerationApi(
        retrofit: Retrofit,
        client: OkHttpClient,
        sessionInterceptor: BackendRecurringSessionInterceptor,
        unauthorizedInterceptor: BackendUnauthorizedInterceptor
    ): TextModerationApiService {
        val moderationClient = client.newBuilder()
            .callTimeout(25, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(sessionInterceptor)
            .addInterceptor(unauthorizedInterceptor)
            .build()

        return retrofit.newBuilder()
            .baseUrl(BuildConfig.BACKEND_BASE_URL)
            .client(moderationClient)
            .build()
            .create(TextModerationApiService::class.java)
    }

    @Provides
    @Singleton
    fun textModerationRepository(
        api: TextModerationApiService,
        session: BackendSessionState,
        tokenStore: SecureTokenStore
    ): TextModerationRepository = TextModerationRepository(
        api = api,
        session = session,
        tokenStore = tokenStore,
        enabled = textModerationEnabledFor(BuildConfig.DEBUG, BuildConfig.DEMO_MODE)
    )
}
