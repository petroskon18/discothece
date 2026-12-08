package app.crate.scanner.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crate.scanner.data.auth.AuthState
import app.crate.scanner.data.auth.CredentialSource
import app.crate.scanner.data.settings.Appearance
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role

@Composable
fun SettingsScreen(onBack: () -> Unit, vm: SettingsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val auth by vm.authState.collectAsStateWithLifecycle()
    val appearance by vm.appearance.collectAsStateWithLifecycle()
    var token by rememberSaveable { mutableStateOf("") }
    val colors = MaterialTheme.colorScheme

    Column(
        Modifier.fillMaxSize().background(colors.background).safeDrawingPadding().padding(horizontal = 24.dp),
    ) {
        TextButton(onClick = onBack, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) { Text("Back") }
        Spacer(Modifier.height(8.dp))
        Text("Settings", style = MaterialTheme.typography.headlineLarge, color = colors.onBackground)
        Spacer(Modifier.height(28.dp))

        Text("Discogs token", style = MaterialTheme.typography.titleLarge, color = colors.onBackground)
        Spacer(Modifier.height(6.dp))
        Text(
            "Generate one on discogs.com under Settings → Developers. It's checked with Discogs, then stored encrypted on this phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = token,
            onValueChange = { token = it },
            label = { Text("Personal access token") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { vm.saveToken(token); token = "" },
                enabled = token.isNotBlank() && !ui.checking,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.heightIn(min = 48.dp),
            ) { Text(if (ui.checking) "Checking…" else "Save and check") }
            val savedToken = (auth as? AuthState.SignedIn)?.source == CredentialSource.Saved
            if (savedToken) {
                TextButton(onClick = vm::signOut, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove saved token") }
            }
        }
        ui.message?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }

        Spacer(Modifier.height(36.dp))
        Text("Appearance", style = MaterialTheme.typography.titleLarge, color = colors.onBackground)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Appearance.entries.forEach { a ->
                val selected = a == appearance
                Column(Modifier.heightIn(min = 48.dp).clickable(role = Role.RadioButton) { vm.setAppearance(a) }, verticalArrangement = Arrangement.Center) {
                    Text(
                        when (a) { Appearance.System -> "Match phone"; Appearance.Light -> "Light"; Appearance.Dark -> "Dark" },
                        style = MaterialTheme.typography.titleMedium,
                        color = if (selected) colors.onBackground else colors.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(Modifier.width(24.dp).height(2.dp).background(if (selected) colors.primary else Color.Transparent))
                }
            }
        }
    }
}
