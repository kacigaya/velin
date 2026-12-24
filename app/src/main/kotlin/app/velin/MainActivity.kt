package app.velin

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.kit.theme.KitTheme
import app.kit.theme.ThemeMode
import app.kit.theme.setAppNightMode
import app.kit.update.UpdateDialog
import app.kit.update.UpdateStrings
import app.velin.core.designsystem.icon.VelinIcons
import app.velin.core.designsystem.theme.VelinBrand
import app.velin.navigation.VelinApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val graph = application as VelinApplication
        setAppNightMode(this, graph.appearance.appearance.value.theme)
        graph.push.start()
        if (savedInstanceState == null) graph.push.open(intent)
        setContent {
            val appearance by graph.appearance.appearance.collectAsStateWithLifecycle()
            val dark = when (appearance.theme) {
                ThemeMode.System -> isSystemInDarkTheme()
                ThemeMode.Light -> false
                ThemeMode.Dark -> true
            }
            // On Android 12+ the system applies the choice to the activity theme too, so the window background
            // matches it.
            LaunchedEffect(appearance.theme) { setAppNightMode(this@MainActivity, appearance.theme) }
            // The system bar icons follow the app theme, which can differ from the system theme.
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
                onDispose {}
            }
            KitTheme(VelinBrand, appearance.theme, dynamicColor = appearance.wallpaperColors) {
                VelinApp(graph, appearance, graph.appearance::update, graph.updates, graph.push)
                val updateState by graph.updates.controller.state.collectAsStateWithLifecycle()
                UpdateDialog(
                    state = updateState,
                    strings = updateStrings(),
                    icon = painterResource(VelinIcons.Download),
                    onUpdate = graph.updates.controller::install,
                    onDismiss = graph.updates.controller::dismiss,
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        (application as VelinApplication).push.open(intent)
    }

    private companion object {
        // The scrims enableEdgeToEdge uses by default for three-button navigation.
        val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
    }
}

@Composable
private fun updateStrings(): UpdateStrings {
    val resources = LocalResources.current
    return UpdateStrings(
        title = { resources.getString(R.string.update_title, it) },
        message = stringResource(R.string.update_message, BuildConfig.VERSION_NAME),
        update = stringResource(R.string.update_update),
        install = stringResource(R.string.update_install),
        tryAgain = stringResource(R.string.update_try_again),
        later = stringResource(R.string.update_later),
        cancel = stringResource(R.string.settings_cancel),
        downloading = { resources.getString(R.string.update_downloading, it) },
        failed = stringResource(R.string.update_failed),
    )
}
