package app.crate.scanner.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

enum class Appearance { System, Light, Dark }

/** In-app light/dark choice; never touches the phone's own setting. */
@Singleton
class AppearancePrefs @Inject constructor(private val dataStore: DataStore<Preferences>) {
    private val key = stringPreferencesKey("appearance")

    val appearance: Flow<Appearance> = dataStore.data.map { p ->
        p[key]?.let { runCatching { Appearance.valueOf(it) }.getOrNull() } ?: Appearance.System
    }

    suspend fun set(value: Appearance) {
        dataStore.edit { it[key] = value.name }
    }
}
