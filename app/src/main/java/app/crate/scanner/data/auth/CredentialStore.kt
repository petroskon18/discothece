package app.crate.scanner.data.auth

import android.content.Context
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Credentials encrypted with AES-256-GCM (Tink); the Tink keyset is itself wrapped by a
 * key that lives in the Android Keystore. Only the ciphertext is written to DataStore.
 */
@Singleton
class CredentialStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dataStore: DataStore<Preferences>,
    private val json: Json,
) {
    private val key = stringPreferencesKey("credentials_v1")
    private val associatedData = "crate.credentials".toByteArray()

    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context, "crate_keyset", "crate_keyset_prefs")
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri("android-keystore://crate_master_key")
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    suspend fun load(): Credentials? = withContext(Dispatchers.IO) {
        val blob = dataStore.data.first()[key] ?: return@withContext null
        val plain = aead.decrypt(Base64.decode(blob, Base64.NO_WRAP), associatedData)
        json.decodeFromString(Credentials.serializer(), plain.decodeToString())
    }

    suspend fun save(credentials: Credentials) = withContext(Dispatchers.IO) {
        val plain = json.encodeToString(Credentials.serializer(), credentials).toByteArray()
        val blob = Base64.encodeToString(aead.encrypt(plain, associatedData), Base64.NO_WRAP)
        dataStore.edit { it[key] = blob }
    }

    suspend fun clear() {
        dataStore.edit { it.remove(key) }
    }

    // --- The request token while the user is in the browser (the app may be killed meanwhile) ---
    private val pendingKey = stringPreferencesKey("oauth_pending_v1")

    suspend fun savePending(token: RequestToken) = withContext(Dispatchers.IO) {
        val plain = "${token.token}\n${token.secret}".toByteArray()
        val blob = Base64.encodeToString(aead.encrypt(plain, "crate.oauth.pending".toByteArray()), Base64.NO_WRAP)
        dataStore.edit { it[pendingKey] = blob }
    }

    suspend fun loadPending(): RequestToken? = withContext(Dispatchers.IO) {
        val blob = dataStore.data.first()[pendingKey] ?: return@withContext null
        val parts = aead.decrypt(Base64.decode(blob, Base64.NO_WRAP), "crate.oauth.pending".toByteArray()).decodeToString().split('\n')
        if (parts.size == 2) RequestToken(parts[0], parts[1]) else null
    }

    suspend fun clearPending() {
        dataStore.edit { it.remove(pendingKey) }
    }

    // --- The user's own Discogs app key (bring your own key) ---
    private val consumerKey = stringPreferencesKey("consumer_key_v1")
    private val consumerAd = "crate.consumer".toByteArray()

    suspend fun saveConsumer(k: ConsumerKey) = withContext(Dispatchers.IO) {
        val plain = "${k.key}\n${k.secret}".toByteArray()
        val blob = Base64.encodeToString(aead.encrypt(plain, consumerAd), Base64.NO_WRAP)
        dataStore.edit { it[consumerKey] = blob }
    }

    suspend fun loadConsumer(): ConsumerKey? = withContext(Dispatchers.IO) {
        val blob = dataStore.data.first()[consumerKey] ?: return@withContext null
        val parts = aead.decrypt(Base64.decode(blob, Base64.NO_WRAP), consumerAd).decodeToString().split('\n')
        if (parts.size == 2) ConsumerKey(parts[0], parts[1]) else null
    }

    suspend fun clearConsumer() {
        dataStore.edit { it.remove(consumerKey) }
    }
}
