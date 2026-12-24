package app.velin.feature.mail.reader

import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import app.kit.theme.KitTheme
import app.kit.theme.ThemeMode
import app.kit.theme.setAppNightMode
import app.velin.core.designsystem.theme.VelinBrand
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MailBodyThemeTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun lightThemeGivesTheWebViewALightTheme() = assertEquals(true, webViewIsLight(ThemeMode.Light))

    @Test
    fun darkThemeGivesTheWebViewADarkTheme() = assertEquals(false, webViewIsLight(ThemeMode.Dark))

    private fun webViewIsLight(mode: ThemeMode): Boolean {
        compose.runOnUiThread { setAppNightMode(compose.activity, mode) }
        compose.setContent {
            KitTheme(VelinBrand, mode) {
                MailBody("<p>Hello</p>", allowRemoteContent = false, onLinkClick = {}, loadInlineImage = { null })
            }
        }
        return compose.runOnIdle {
            val webView = checkNotNull(compose.activity.window.decorView.findWebView())
            val value = TypedValue()
            check(webView.context.theme.resolveAttribute(android.R.attr.isLightTheme, value, true))
            value.data != 0
        }
    }

    private fun View.findWebView(): WebView? = when (this) {
        is WebView -> this
        is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).findWebView() }
        else -> null
    }
}
