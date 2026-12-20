package app.velin.navigation

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.kit.theme.KitTheme
import app.kit.theme.ThemeMode
import app.velin.BuildConfig
import app.velin.core.designsystem.theme.VelinBrand
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class AboutScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun everyLicenseHasATextAndComponents() {
        val resources = RuntimeEnvironment.getApplication().resources
        for ((license, components) in LicenseGroups) {
            assertTrue("${license.title} has no components", components.isNotEmpty())
            val text = resources.openRawResource(license.text).bufferedReader().use { it.readText() }
            assertTrue("${license.title} has no text", text.isNotBlank())
        }
        assertTrue(resources.openRawResource(AppLicenseText).bufferedReader().use { it.readText() }.contains("GNU GENERAL PUBLIC LICENSE"))
        assertEquals(Components.size, Components.distinctBy { it.name to it.license }.size)
        assertTrue(Components.all { it.version != null || it.parts.isNotEmpty() })
    }

    @Test
    fun paragraphsJoinWrappedLines() {
        assertEquals(listOf("one two", "three"), licenseParagraphs("one\n  two\n\n \nthree\n"))
    }

    @Test
    fun rowsOpenTheirDestinations() {
        val links = mutableListOf<String>()
        var appLicense = 0
        var licenses = 0
        compose.setContent {
            KitTheme(VelinBrand, dynamicColor = false) { AboutScreen({}, { links += it }, { appLicense++ }, { licenses++ }) }
        }
        compose.onNodeWithText("What’s new").performClick()
        compose.onNodeWithText("Gaya KACI").performClick()
        compose.onNodeWithText("Report a problem").performClick()
        compose.onNodeWithText("Privacy policy").performClick()
        compose.onNodeWithText("Source code").performScrollTo().performClick()
        compose.onNodeWithText("Velin license").performScrollTo().performClick()
        compose.onNodeWithText("Open-source licenses").performScrollTo().performClick()
        val repo = "https://github.com/kacigaya/velin"
        assertEquals(
            listOf(
                "$repo/releases/tag/v${BuildConfig.VERSION_NAME}", "https://github.com/kacigaya",
                "$repo/issues", "$repo/blob/main/PRIVACY.md", repo,
            ),
            links,
        )
        assertEquals(1, appLicense)
        assertEquals(1, licenses)
    }

    @Test
    fun aboutLight() = captureAbout(false)

    @Test
    fun aboutDark() = captureAbout(true)

    @Test
    fun licensesLight() = captureLicenses(false)

    @Test
    fun licensesDark() = captureLicenses(true)

    private fun captureAbout(dark: Boolean) {
        compose.setContent {
            KitTheme(VelinBrand, if (dark) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false) { AboutScreen({}, {}, {}, {}) }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/about_${if (dark) "dark" else "light"}.png")
    }

    private fun captureLicenses(dark: Boolean) {
        compose.setContent {
            KitTheme(VelinBrand, if (dark) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false) { OpenSourceLicensesScreen({}, {}) }
        }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/licenses_${if (dark) "dark" else "light"}.png")
    }
}
