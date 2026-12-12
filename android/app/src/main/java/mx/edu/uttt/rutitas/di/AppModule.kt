package mx.edu.uttt.rutitas.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import mx.edu.uttt.rutitas.BuildConfig
import mx.edu.uttt.rutitas.database.*
import mx.edu.uttt.rutitas.network.ApiService
import mx.edu.uttt.rutitas.network.BackendApiService
import mx.edu.uttt.rutitas.network.BackendRecurringApiService
import mx.edu.uttt.rutitas.network.CertificatePinning
import mx.edu.uttt.rutitas.network.ConnectedEvidenceInterceptor
import mx.edu.uttt.rutitas.network.LabCertificatePins
import mx.edu.uttt.rutitas.network.MapsMockApiService
import mx.edu.uttt.rutitas.repository.CandidateRecurringReadAccess
import mx.edu.uttt.rutitas.network.BackendAuthInterceptor
import mx.edu.uttt.rutitas.network.BackendRecurringSessionInterceptor
import mx.edu.uttt.rutitas.network.BackendUnauthorizedInterceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "rutitas.db")
            .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
            // Sin borrado destructivo de datos: versiones anteriores a 3 requieren migraciÃƒÆ’Ã‚Â³n aprobada.
            .build()

    @Provides fun routeDao(db: AppDatabase): RouteDao = db.routeDao()
    @Provides fun bookingDao(db: AppDatabase): BookingDao = db.bookingDao()
    @Provides fun requestDao(db: AppDatabase): RequestDao = db.requestDao()
    @Provides fun userDao(db: AppDatabase): UserDao = db.userDao()
    @Provides fun reviewDao(db: AppDatabase): ReviewDao = db.reviewDao()
}

@Module
@InstallIn(SingletonComponent::class)
object NetworkModule {
    @Provides
    @Singleton
    fun candidateRecurringReadAccess(): CandidateRecurringReadAccess =
        CandidateRecurringReadAccess { BuildConfig.DEBUG && !BuildConfig.DEMO_MODE && BuildConfig.RECURRING_READS_ENABLED }

    @Provides @Singleton
    fun okHttp(
        session: mx.edu.uttt.rutitas.data.BackendSessionState,
        deletionPending: mx.edu.uttt.rutitas.network.DeletionPendingMarker
    ): OkHttpClient = OkHttpClient.Builder()
        .apply {
            // DELETE-001 opcion A (laboratorio): con una eliminacion por confirmar solo sale el DELETE
            // confirmado. Solo existe con ACCOUNT_DELETION_ENABLED (false en todas las variantes).
            if (BuildConfig.ACCOUNT_DELETION_ENABLED) addInterceptor(
                mx.edu.uttt.rutitas.network.DeletionPendingGuardInterceptor(deletionPending) { session.user.value?.id }
            )
        }
        .apply {
            // Solo labAzureReads: primero el candado; lo prohibido no sale del dispositivo.
            // Todos los clientes derivan de este con newBuilder(), asi lo heredan.
            if (BuildConfig.LAB_READ_ONLY_GUARD) addInterceptor(
                // Origen estricto: HTTPS al host de Testing autorizado; si la URL no es valida, bloquea todo.
                mx.edu.uttt.rutitas.network.LabReadOnlyGuardInterceptor(
                    okhttp3.HttpUrl.Companion.run { BuildConfig.BACKEND_BASE_URL.toHttpUrlOrNull() }
                )
            )
        }
        .addInterceptor(HttpLoggingInterceptor().apply {
            // labAzureReads usa solo el registro de evidencia con lista cerrada de campos: el BASIC
            // escribiria URL completas con host y consulta (ajuste 4 de Coordinacion).
            level = if (BuildConfig.DEBUG && !BuildConfig.CONNECTED_EVIDENCE_LOG) HttpLoggingInterceptor.Level.BASIC
            else HttpLoggingInterceptor.Level.NONE
        })
        .apply {
            // Todos los clientes derivan de este con newBuilder(), asi heredan el pinning.
            CertificatePinning.pinnerFor(
                BuildConfig.BACKEND_BASE_URL,
                LabCertificatePins.ALL,
                BuildConfig.CERT_PINNING_ENABLED
            )?.let(::certificatePinner)
        }
        .apply {
            // Solo labAzureReads: una linea de evidencia por solicitud, sin secretos ni cuerpos.
            if (BuildConfig.CONNECTED_EVIDENCE_LOG) addInterceptor(ConnectedEvidenceInterceptor(session))
        }
        .build()

    @Provides @Singleton
    fun retrofit(client: OkHttpClient): Retrofit = Retrofit.Builder()
        .baseUrl(BuildConfig.BASE_URL)
        .client(client)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    @Provides @Singleton
    fun api(retrofit: Retrofit): ApiService = retrofit.create(ApiService::class.java)

    @Provides @Singleton
    fun backendApi(
        retrofit: Retrofit,
        client: OkHttpClient,
        authInterceptor: BackendAuthInterceptor,
        unauthorizedInterceptor: BackendUnauthorizedInterceptor
    ): BackendApiService {
        val backendClient = client.newBuilder()
            .callTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
            // Login, registro y perfil: sin redirecciones ni reintentos, como los demas clientes (control 10).
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(authInterceptor)
            .addInterceptor(unauthorizedInterceptor)
            .build()

        return retrofit.newBuilder()
            .baseUrl(BuildConfig.BACKEND_BASE_URL)
            .client(backendClient)
            .build()
            .create(BackendApiService::class.java)
    }


    @Provides
    @Singleton
    fun backendRecurringApi(
        retrofit: Retrofit,
        client: OkHttpClient,
        sessionInterceptor: BackendRecurringSessionInterceptor,
        unauthorizedInterceptor: BackendUnauthorizedInterceptor
    ): BackendRecurringApiService {
        val backendClient = client.newBuilder()
            .callTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .addInterceptor(sessionInterceptor)
            .addInterceptor(unauthorizedInterceptor)
            .build()

        return retrofit.newBuilder()
            .baseUrl(BuildConfig.RECURRING_BACKEND_BASE_URL)
            .client(backendClient)
            .build()
            .create(BackendRecurringApiService::class.java)
    }

    @Provides
    @Singleton
    fun mapsMockApi(
        retrofit: Retrofit,
        client: OkHttpClient,
        sessionInterceptor: BackendRecurringSessionInterceptor,
        unauthorizedInterceptor: BackendUnauthorizedInterceptor
    ): MapsMockApiService {
        val mapsClient = client.newBuilder()
            .callTimeout(25, java.util.concurrent.TimeUnit.SECONDS)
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
            .create(MapsMockApiService::class.java)
    }
}
