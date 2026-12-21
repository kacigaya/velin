package app.velin.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kit.theme.KitTheme
import app.kit.theme.ThemeMode
import app.velin.core.designsystem.theme.VelinBrand
import app.velin.core.domain.Account
import app.velin.core.domain.AccountId
import app.velin.core.domain.Address
import app.velin.core.domain.ElementId
import app.velin.BuildConfig
import app.velin.feature.mail.settings.MailSettingsPage
import app.velin.settings.Appearance
import app.velin.settings.UpdateStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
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
            KitTheme(VelinBrand, dynamicColor = false) {
                SettingsScreen(
                    account, false, SnackbarHostState(), Appearance(), {}, {}, { about++ },
                    { display++ }, { accessibility++ }, { signOut++ },
                )
            }
        }
        compose.onNodeWithText("Display and text size").performClick()
        compose.onNodeWithText("Contrast and accessibility").performClick()
        compose.onNodeWithText("Remote images").assertHasNoClickAction()
        compose.onNodeWithText("About").performScrollTo().performClick()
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
            KitTheme(VelinBrand, dynamicColor = false) {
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
    fun automaticUpdateCheckCanBeTurnedOff() {
        val context = RuntimeEnvironment.getApplication()
        val updates = UpdateStore(context)
        compose.setContent {
            KitTheme(VelinBrand, dynamicColor = false) {
                SettingsScreen(account, false, SnackbarHostState(), Appearance(), {}, {}, {}, {}, {}, {}, updates)
            }
        }
        compose.onNodeWithText("Velin ${BuildConfig.VERSION_NAME}").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Not checked yet").assertIsDisplayed()
        compose.onNodeWithText("Check automatically").performScrollTo().assertIsOn().performClick()
        assertFalse(updates.autoCheck.value)
        assertFalse(UpdateStore(context).autoCheck.value)
    }

    @Test
    fun newMailNotificationsSwitchAndBlockedSummary() {
        var enabled by mutableStateOf(true)
        var blocked by mutableStateOf(false)
        compose.setContent {
            KitTheme(VelinBrand, dynamicColor = false) {
                SettingsScreen(account, false, SnackbarHostState(), Appearance(), {}, {}, {}, {}, {}, {},
                    notifications = enabled && !blocked, notificationsBlocked = blocked, onNotificationsChange = { enabled = it })
            }
        }
        compose.onNodeWithText("Notify while Velin is in the background").assertIsDisplayed()
        compose.onNodeWithText("New mail").performScrollTo().assertIsOn().performClick()
        assertFalse(enabled)
        compose.onNodeWithText("New mail").assertIsOff()
        enabled = true
        blocked = true
        compose.onNodeWithText("Turned off in Android settings").assertIsDisplayed()
        compose.onNodeWithText("New mail").assertIsOff()
    }

    @Test
    fun mailGroupOpensEachMailSettingsPage() {
        val opened = mutableListOf<MailSettingsPage>()
        compose.setContent {
            KitTheme(VelinBrand, dynamicColor = false) {
                SettingsScreen(account, false, SnackbarHostState(), Appearance(), {}, {}, {}, {}, {}, {}, onMailSettings = { opened += it })
            }
        }
        compose.onNodeWithText("Signature").performScrollTo().performClick()
        compose.onNodeWithText("Sender addresses").performScrollTo().performClick()
        compose.onNodeWithText("Inbox rules").performScrollTo().performClick()
        assertEquals(listOf(MailSettingsPage.Signature, MailSettingsPage.Senders, MailSettingsPage.InboxRules), opened)
    }

    @Test
    fun mailGroupIsHiddenWithoutSettings() {
        compose.setContent {
            KitTheme(VelinBrand, dynamicColor = false) {
                SettingsScreen(account, false, SnackbarHostState(), Appearance(), {}, {}, {}, {}, {}, {})
            }
        }
        compose.onNodeWithText("Inbox rules").assertDoesNotExist()
    }

    @Test
    fun light() = capture(false)

    @Test
    fun dark() = capture(true)

    private fun capture(dark: Boolean) {
        compose.setContent {
            KitTheme(VelinBrand, if (dark) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false) {
                SettingsScreen(
                    account, false, SnackbarHostState(), Appearance(), {}, {}, {}, {}, {}, {},
                    UpdateStore(RuntimeEnvironment.getApplication()), notifications = true, onMailSettings = {},
                )
            }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings_${if (dark) "dark" else "light"}.png")
    }
}
