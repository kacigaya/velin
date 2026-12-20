package app.velin.navigation

import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.kit.theme.KitTheme
import app.kit.update.LastCheck
import app.velin.core.designsystem.theme.VelinBrand
import app.velin.core.domain.AuthRepository
import app.velin.core.domain.AuthState
import app.velin.settings.UpdateStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class UpdateCheckTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun noAutomaticCheckBeforeSignIn() {
        val updates = UpdateStore(RuntimeEnvironment.getApplication())
        val signedOut = object : AppGraph by FakeGraph {
            override val auth = object : AuthRepository by FakeGraph.auth {
                override val state: Flow<AuthState> = flowOf(AuthState.Credentials(emptyList()))
            }
        }
        compose.setContent { KitTheme(VelinBrand, dynamicColor = false) { VelinApp(signedOut, updates = updates) } }
        compose.waitForIdle()
        assertEquals(LastCheck.Never, updates.controller.lastCheck.value)
    }

    @Test
    fun noAutomaticCheckWhenTurnedOff() {
        val updates = UpdateStore(RuntimeEnvironment.getApplication())
        updates.setAutoCheck(false)
        compose.setContent { KitTheme(VelinBrand, dynamicColor = false) { VelinApp(FakeGraph, updates = updates) } }
        compose.waitForIdle()
        assertEquals(LastCheck.Never, updates.controller.lastCheck.value)
    }
}
