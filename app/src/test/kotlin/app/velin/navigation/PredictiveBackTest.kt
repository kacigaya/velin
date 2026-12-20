package app.velin.navigation

import android.os.Looper
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import app.kit.theme.KitTheme
import app.kit.theme.ThemeMode
import app.velin.core.designsystem.theme.VelinBrand
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Drives navigation events directly, so these tests cover the predictive back life cycle
 * (start, progress, cancel or complete) rather than the older onBackPressed callbacks.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class PredictiveBackTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var dispatcher: NavigationEventDispatcher
    private lateinit var input: DirectNavigationEventInput

    private fun start() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            dispatcher = checkNotNull(LocalNavigationEventDispatcherOwner.current).navigationEventDispatcher
            KitTheme(VelinBrand, ThemeMode.Light, dynamicColor = false) { VelinApp(FakeGraph) }
        }
        settle()
        input = DirectNavigationEventInput().also { dispatcher.addInput(it) }
    }

    private fun settle() {
        // View model coroutines run on the main looper, which Robolectric pauses.
        repeat(3) {
            shadowOf(Looper.getMainLooper()).idle()
            compose.mainClock.advanceTimeBy(500)
        }
    }

    private fun openComposer() {
        compose.onNodeWithText("Design review moved to Thursday").performClick()
        settle()
        compose.onNodeWithText("Reply").performClick()
        settle()
        compose.onNodeWithContentDescription("Save draft and close").assertIsDisplayed()
    }

    private fun dragBack() {
        input.backStarted(NavigationEvent(NavigationEvent.EDGE_LEFT, 0f, 0f, 0f))
        input.backProgressed(NavigationEvent(NavigationEvent.EDGE_LEFT, 0.6f, 0f, 0f))
        settle()
    }

    @Test
    fun cancelledGestureKeepsTheComposerOpen() {
        start()
        openComposer()
        dragBack()
        input.backCancelled()
        settle()
        compose.onNodeWithContentDescription("Save draft and close").assertIsDisplayed()
        dragBack()
        input.backCompleted()
        settle()
        compose.onNodeWithContentDescription("Save draft and close").assertDoesNotExist()
    }

    @Test
    fun completedGestureClosesTheComposer() {
        start()
        openComposer()
        dragBack()
        input.backCompleted()
        settle()
        compose.onNodeWithContentDescription("Save draft and close").assertDoesNotExist()
        compose.onNodeWithText("Design review moved to Thursday").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [35], qualifiers = "w1280dp-h800dp-mdpi")
    fun completedGestureCollapsesTheFolderPane() {
        start()
        compose.onNodeWithContentDescription("Open folders").performClick()
        settle()
        compose.onNodeWithText("Projects").assertIsDisplayed()
        dragBack()
        input.backCompleted()
        settle()
        compose.onNodeWithText("Projects").assertDoesNotExist()
        compose.onNode(hasText("Inbox") and isHeading()).assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun composerShrinksWithTheGesture() {
        start()
        openComposer()
        dragBack()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/shell_composer_dragging.png")
        input.backCancelled()
        settle()
        compose.onNodeWithContentDescription("Save draft and close").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [35], qualifiers = "w1280dp-h800dp-mdpi")
    fun expandedFoldersNarrowWithTheGesture() {
        start()
        compose.onNodeWithContentDescription("Open folders").performClick()
        settle()
        dragBack()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/shell_tablet_folders_dragging.png")
        input.backCancelled()
        settle()
        compose.onNodeWithText("Projects").assertIsDisplayed()
    }
}
