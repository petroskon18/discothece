package app.crate.scanner.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import app.crate.scanner.BuildConfig
import androidx.room.Room
import app.crate.scanner.data.auth.CredentialHolder
import app.crate.scanner.data.local.CrateDatabase
import app.crate.scanner.data.local.LibraryDao
import app.crate.scanner.data.local.OutboxDao
import app.crate.scanner.data.local.ScanDao
import app.crate.scanner.data.local.SyncDao
import app.crate.scanner.data.remote.DISCOGS_API_BASE
import app.crate.scanner.data.remote.DiscogsApi
import app.crate.scanner.data.remote.DiscogsHeadersInterceptor
import app.crate.scanner.data.remote.RateLimitInterceptor
import app.crate.scanner.data.remote.RateLimiter
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import okio.Path.Companion.toOkioPath
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides @Singleton @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides @Singleton
    fun dataStore(@ApplicationContext context: Context): DataStore<Preferences> = context.settingsDataStore

    @Provides @Singleton
    fun json(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    @Provides @Singleton
    fun rateLimiter(): RateLimiter = RateLimiter()

    @Provides @Singleton
    fun okHttp(holder: CredentialHolder, limiter: RateLimiter): OkHttpClient = OkHttpClient.Builder()
        // Limiter first, so a request held back (or retried after a 429) gets its auth header,
        // with a fresh OAuth nonce and timestamp, only when it actually goes out.
        .addInterceptor(RateLimitInterceptor(limiter))
        .addInterceptor(DiscogsHeadersInterceptor(BuildConfig.USER_AGENT, holder))
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    @Provides @Singleton
    fun discogsApi(client: OkHttpClient, json: Json): DiscogsApi = Retrofit.Builder()
        .baseUrl(DISCOGS_API_BASE)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(DiscogsApi::class.java)

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): CrateDatabase =
        Room.databaseBuilder(context, CrateDatabase::class.java, "crate.db").build()

    @Provides
    fun syncDao(db: CrateDatabase): SyncDao = db.syncDao()

    @Provides
    fun libraryDao(db: CrateDatabase): LibraryDao = db.libraryDao()

    @Provides
    fun scanDao(db: CrateDatabase): ScanDao = db.scanDao()

    @Provides
    fun outboxDao(db: CrateDatabase): OutboxDao = db.outboxDao()

    /**
     * Covers: signed i.discogs.com URLs that need no credentials (Discogs docs, Images). They are
     * not API calls, so they skip the API rate limiter and never carry the token.
     */
    @Provides @Singleton
    fun imageLoader(@ApplicationContext context: Context): ImageLoader {
        val client = OkHttpClient.Builder()
            .addInterceptor(DiscogsHeadersInterceptor(BuildConfig.USER_AGENT, { null }))
            .build()
        return ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { client })) }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("covers").toOkioPath())
                    .maxSizeBytes(256L * 1024 * 1024)
                    .build()
            }
            .build()
    }
}
