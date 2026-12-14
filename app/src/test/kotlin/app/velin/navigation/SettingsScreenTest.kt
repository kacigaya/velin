package app.velin.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.velin.core.designsystem.theme.VelinTheme
import app.velin.core.domain.Account
import app.velin.core.domain.AccountId
import app.velin.core.domain.Address
import app.velin.core.domain.ElementId
import app.velin.settings.Appearance
import app.velin.settings.ThemeMode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class SettingsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val account = Account(AccountId(ElementId("test")), Address("alex@tuta.com", "Alex Martin"))

    @Test
    fun systemSettingsActionsAndSignOutConfirmation() {
        var display = 0
        var accessibility = 0
        var about = 0
        var signOut = 0
        compose.setContent {
            VelinTheme(dynamicColor = false) {
                SettingsScreen(
                    account, false, SnackbarHostState(), Appearance(), {}, {}, { about++ },
                    { display++ }, { accessibility++ }, { signOut++ },
                )
            }
        }
        compose.onNodeWithText("Display and text size").performClick()
        compose.onNodeWithText("Contrast and accessibility").performClick()
        compose.onNodeWithText("Remote images").assertHasNoClickAction()
        compose.onNodeWithText("About Velin").performScrollTo().performClick()
        assertEquals(1, display)
        assertEquals(1, accessibility)
        assertEquals(1, about)
        compose.onNodeWithText("Sign out").performScrollTo().performClick()
        compose.onNodeWithText("Sign out?").assertIsDisplayed()
        assertEquals(0, signOut)
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Sign out?").assertDoesNotExist()
        assertEquals(0, signOut)
        compose.onNodeWithText("Sign out").performClick()
        compose.onAllNodesWithText("Sign out")[1].performClick()
        assertEquals(1, signOut)
    }

    @Test
    fun themeAndWallpaperColorsChangeTheAppearance() {
        var appearance by mutableStateOf(Appearance())
        compose.setContent {
            VelinTheme(dynamicColor = false) {
                SettingsScreen(account, false, SnackbarHostState(), appearance, { appearance = it }, {}, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("System").assertIsOn()
        compose.onNodeWithText("Dark").performClick()
        assertEquals(ThemeMode.Dark, appearance.theme)
        compose.onNodeWithText("Dark").assertIsOn()
        compose.onNodeWithText("System").assertIsOff()
        compose.onNodeWithText("Wallpaper colors").performClick()
        assertEquals(Appearance(ThemeMode.Dark, wallpaperColors = false), appearance)
    }

    @Test
    fun light() = capture(false)

    @Test
    fun dark() = capture(true)

    private fun capture(dark: Boolean) {
        compose.setContent {
            VelinTheme(darkTheme = dark, dynamicColor = false) {
                SettingsScreen(account, false, SnackbarHostState(), Appearance(), {}, {}, {}, {}, {}, {})
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings_${if (dark) "dark" else "light"}.png")
    }

    @Test
    fun about() {
        compose.setContent {
            VelinTheme(dynamicColor = false) { AboutScreen({}, {}) }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/about_light.png")
    }
}
