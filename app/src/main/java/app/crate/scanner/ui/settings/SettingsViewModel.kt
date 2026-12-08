package app.crate.scanner.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crate.scanner.data.auth.AuthRepository
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.settings.Appearance
import app.crate.scanner.data.settings.AppearancePrefs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUi(val checking: Boolean = false, val message: String? = null)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val auth: AuthRepository,
    private val appearancePrefs: AppearancePrefs,
) : ViewModel() {
    val appearance: StateFlow<Appearance> =
        appearancePrefs.appearance.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Appearance.System)

    fun setAppearance(a: Appearance) = viewModelScope.launch { appearancePrefs.set(a) }

    val authState: StateFlow<AuthState> = auth.state
    private val _ui = MutableStateFlow(SettingsUi())
    val ui: StateFlow<SettingsUi> = _ui.asStateFlow()

    fun saveToken(token: String) = viewModelScope.launch {
        if (token.isBlank()) return@launch
        _ui.value = SettingsUi(checking = true)
        val result = auth.usePersonalToken(token)
        _ui.value = SettingsUi(
            message = when (result) {
                is AuthState.SignedIn -> "Saved. Signed in as ${result.username}."
                AuthState.Rejected -> "Discogs didn't accept that token."
                else -> "Couldn't reach Discogs. Nothing was saved."
            },
        )
    }

    fun signOut() = viewModelScope.launch {
        auth.signOut()
        _ui.value = SettingsUi(message = "Saved token removed from this phone.")
    }
}
