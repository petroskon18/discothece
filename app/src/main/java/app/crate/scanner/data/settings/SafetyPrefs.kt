package app.crate.scanner.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Brief 0.5: until the user says otherwise, changes on Discogs stay inside "Scanner Test" folders.
 * On by default; only the user turns it off, in Settings.
 */
@Singleton
class SafetyPrefs @Inject constructor(private val dataStore: DataStore<Preferences>) {
    private val testOnlyKey = booleanPreferencesKey("test_folders_only")

    val testOnly: Flow<Boolean> = dataStore.data.map { it[testOnlyKey] ?: true }

    suspend fun setTestOnly(on: Boolean) {
        dataStore.edit { it[testOnlyKey] = on }
    }
}
