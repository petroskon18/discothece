package app.crate.scanner

import android.content.Intent
import android.os.Bundle
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crate.scanner.data.auth.AuthRepository
import app.crate.scanner.data.settings.Appearance
import app.crate.scanner.data.settings.AppearancePrefs
import app.crate.scanner.ui.CrateNavHost
import app.crate.scanner.ui.theme.CrateTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var appearancePrefs: AppearancePrefs
    @Inject lateinit var auth: AuthRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleOAuthCallback(intent)
        enableEdgeToEdge()
        setContent {
            val appearance by appearancePrefs.appearance.collectAsStateWithLifecycle(Appearance.System)
            val dark = when (appearance) {
                Appearance.System -> isSystemInDarkTheme()
                Appearance.Light -> false
                Appearance.Dark -> true
            }
            // Status/navigation bar icons follow the app's theme, not the phone's.
            LaunchedEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            CrateTheme(dark = dark) {
                CrateNavHost()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleOAuthCallback(intent)
    }

    /** crate-scanner://oauth?oauth_token=…&oauth_verifier=… (or ?denied=…) from the Discogs page. */
    private fun handleOAuthCallback(intent: Intent?) {
        val uri = intent?.data ?: return
        if (intent.action != Intent.ACTION_VIEW || uri.scheme != "crate-scanner" || uri.host != "oauth") return
        auth.onCallback(uri.queryParameterNames.associateWith { uri.getQueryParameter(it) })
        setIntent(Intent(this, MainActivity::class.java)) // don't replay it on rotation
    }
}
