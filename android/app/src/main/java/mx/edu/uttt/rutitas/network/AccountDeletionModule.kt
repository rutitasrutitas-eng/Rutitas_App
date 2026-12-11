package mx.edu.uttt.rutitas.network

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.data.BackendBookingIntentStore
import mx.edu.uttt.rutitas.data.BackendSessionState
import mx.edu.uttt.rutitas.data.SecureTokenStore
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

/**
 * DELETE-001 V2 (OpenAPI 0.5.2-candidate.cascade): cableado detras de ACCOUNT_DELETION_ENABLED,
 * que es false en todas las variantes hasta acreditar el flujo conectado.
 */
@Module
@InstallIn(SingletonComponent::class)
object AccountDeletionModule {

    @Provides
    @Singleton
    fun accountDeletionApi(
        retrofit: Retrofit,
        client: OkHttpClient,
        sessionInterceptor: BackendRecurringSessionInterceptor,
        unauthorizedInterceptor: BackendUnauthorizedInterceptor
    ): AccountDeletionApiService {
        // Un solo intento: sin reintentos ni redirecciones. La respuesta perdida se trata como incierta.
        val deletionClient = client.newBuilder()
            .callTimeout(30, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(sessionInterceptor)
            .addInterceptor(unauthorizedInterceptor)
            .build()

        return retrofit.newBuilder()
            .baseUrl(BuildConfig.BACKEND_BASE_URL)
            .client(deletionClient)
            .build()
            .create(AccountDeletionApiService::class.java)
    }

    @Provides
    @Singleton
    fun localAccountDataCleaner(
        @ApplicationContext context: Context,
        bookingIntents: BackendBookingIntentStore,
        session: BackendSessionState
    ): LocalAccountDataCleaner = BackendAccountLocalDataCleaner(
        // Tokens y sesion ya los limpia AccountDeletionRepository con el 204.
        // DELETE-ANDROID-OBS-01: solo datos de ESA cuenta; nunca todo cacheDir.
        photoTempDir = java.io.File(context.cacheDir, "photos"),
        clearBookingIntent = { accountId -> bookingIntents.clearIfOwnedBy(accountId) },
        anotherSessionActive = { session.user.value != null }
    )

    /** Opcion A: marca de eliminacion por confirmar. Sin la bandera no existe ninguna marca. */
    @Provides
    @Singleton
    fun deletionPendingMarker(@ApplicationContext context: Context): DeletionPendingMarker =
        if (BuildConfig.ACCOUNT_DELETION_ENABLED && !BuildConfig.DEMO_MODE) SharedPreferencesDeletionPendingMarker(context)
        else NoDeletionPendingMarker

    @Provides
    @Singleton
    fun accountDeletionRepository(
        api: AccountDeletionApiService,
        session: BackendSessionState,
        tokenStore: SecureTokenStore,
        pending: DeletionPendingMarker,
        cleaner: LocalAccountDataCleaner
    ): AccountDeletionRepository = AccountDeletionRepository(
        api = api,
        session = session,
        tokenStore = tokenStore,
        enabled = BuildConfig.ACCOUNT_DELETION_ENABLED && !BuildConfig.DEMO_MODE,
        pending = pending,
        localCleaner = cleaner
    )
}
