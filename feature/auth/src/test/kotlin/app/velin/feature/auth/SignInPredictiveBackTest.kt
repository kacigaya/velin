package app.velin.feature.auth

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import app.kit.theme.KitTheme
import app.velin.core.designsystem.theme.VelinBrand
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The sign-in form handles back itself, so a real gesture is the only way it can step back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SignInPredictiveBackTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var dispatcher: NavigationEventDispatcher
    private val input = DirectNavigationEventInput()

    private fun showNewEmail() {
        val accounts = persistentListOf(SavedAccountUi("1", "first@example.com"), SavedAccountUi("2", "second@example.com"))
        compose.setContent {
            dispatcher = checkNotNull(LocalNavigationEventDispatcherOwner.current).navigationEventDispatcher
            KitTheme(VelinBrand) { SignInScreen(SignInUiState.Credentials(savedAccounts = accounts), onEvent = {}) }
        }
        dispatcher.addInput(input)
        compose.onNodeWithText("Use another account").performClick()
        compose.onNodeWithText("Email address").assertIsDisplayed()
    }

    private fun DirectNavigationEventInput.drag(progress: Float) {
        backStarted(NavigationEvent(NavigationEvent.EDGE_LEFT, 0f, 0f, 0f))
        backProgressed(NavigationEvent(NavigationEvent.EDGE_LEFT, progress, 0f, 0f))
    }

    @Test
    fun cancelledGestureKeepsTheEmailStep() {
        showNewEmail()

        compose.runOnIdle {
            input.drag(0.7f)
            input.backCancelled()
        }
        compose.onNodeWithText("Email address").assertIsDisplayed()
    }

    @Test
    fun completedGestureReturnsToTheSavedAccounts() {
        showNewEmail()

        compose.runOnIdle {
            input.drag(0.7f)
            input.backCompleted()
        }
        compose.onNodeWithText("second@example.com").assertIsDisplayed()
        compose.onNodeWithText("Email address").assertDoesNotExist()
    }
}
