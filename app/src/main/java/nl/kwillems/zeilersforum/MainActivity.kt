package nl.kwillems.zeilersforum

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import nl.kwillems.zeilersforum.data.Settings
import nl.kwillems.zeilersforum.ui.ZfNavHost
import nl.kwillems.zeilersforum.ui.ZfTheme

class MainActivity : ComponentActivity() {

    /** Link naar een onderwerp waarmee de app geopend werd. */
    private val deepLink = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge(
            // Witte pictogrammen in de statusbalk: die staat boven de blauwe kopbalk (huisstijl van het forum).
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) deepLink.value = intent.topicLink()

        val app = application as ZfApp
        // Schermen van Android voor het installeren van een update (bevestigen); alleen vanuit de zichtbare app.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                app.updates.launches.collect { runCatching { startActivity(it) } }
            }
        }
        setContent {
            val settings by app.settings.settings.collectAsStateWithLifecycle(initialValue = Settings())
            // Elke link in tekst (ook leesmee-namen e.d.) via dezelfde regel: alleen https, http en mailto.
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalUriHandler provides nl.kwillems.zeilersforum.ui.ForumLinks.SafeUriHandler(this),
            ) {
                ZfTheme(themeMode = settings.themeMode, style = settings.style) {
                    ZfNavHost(
                        app = app,
                        deepLink = deepLink.value,
                        onDeepLinkHandled = { deepLink.value = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.topicLink()?.let { deepLink.value = it }
    }

    /**
     * Alleen links naar het forum zelf openen in de app. Een andere app kan deze activity ook rechtstreeks
     * aanroepen met een willekeurig adres; dat wordt hier geweigerd (veiligheidsreview 3.1.0, H-01).
     */
    private fun Intent.topicLink(): String? =
        if (action == Intent.ACTION_VIEW) nl.kwillems.zeilersforum.data.ForumUrls.deepLink(dataString) else null
}
