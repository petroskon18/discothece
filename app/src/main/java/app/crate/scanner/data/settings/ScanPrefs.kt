package app.crate.scanner.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ScanPrefs @Inject constructor(private val dataStore: DataStore<Preferences>) {
    private val soundKey = booleanPreferencesKey("scan_sound")

    val sound: Flow<Boolean> = dataStore.data.map { it[soundKey] ?: true }

    suspend fun setSound(on: Boolean) {
        dataStore.edit { it[soundKey] = on }
    }
}
