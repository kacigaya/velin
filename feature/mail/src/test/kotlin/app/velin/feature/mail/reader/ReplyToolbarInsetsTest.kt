package app.velin.feature.mail.reader

import androidx.activity.ComponentActivity
import android.graphics.Insets
import android.view.WindowInsets as PlatformWindowInsets
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import app.kit.theme.KitTheme
import app.velin.core.designsystem.theme.VelinBrand
import app.velin.feature.mail.model.BodyUi
import app.velin.feature.mail.screenshot.SampleMail
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ReplyToolbarInsetsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun replyReturnsAboveGestureNavigationAtTheEnd() = verifyReplyAtEnd(24)

    @Test
    fun replyReturnsAboveThreeButtonNavigationAtTheEnd() = verifyReplyAtEnd(48)

    private fun verifyReplyAtEnd(navBarDp: Int) {
        val message = SampleMail.conversation.messages.last()
        val messages = List(25) { index ->
            message.copy(
                id = "message-$index",
                unread = false,
                body = BodyUi.Failed,
                banners = persistentListOf(),
                attachments = persistentListOf(),
            )
        }.toPersistentList()
        var event: ConversationEvent? = null
        var appliedInset = 0.dp
        lateinit var composeView: android.view.View
        compose.runOnUiThread { compose.activity.window.setDecorFitsSystemWindows(false) }
        compose.setContent {
            val view = LocalView.current
            val density = LocalDensity.current
            val inset = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
            SideEffect { composeView = view; appliedInset = inset }
            KitTheme(VelinBrand, dynamicColor = false) {
                ConversationScreen(
                    state = ConversationUiState.Loaded(SampleMail.conversation.copy(messages = messages)),
                    onEvent = { event = it },
                )
            }
        }
        compose.runOnIdle {
            val type = PlatformWindowInsets.Type.navigationBars()
            composeView.dispatchApplyWindowInsets(
                PlatformWindowInsets.Builder()
                    .setInsets(type, Insets.of(0, 0, 0, navBarDp * 3))
                    .setVisible(type, true)
                    .build(),
            )
        }
        compose.runOnIdle { assertEquals(navBarDp.dp, appliedInset) }

        val list = compose.onNode(hasScrollToIndexAction())
        val reply = compose.onNodeWithText("Reply")
        val safeBottom = compose.onRoot().getUnclippedBoundsInRoot().bottom - navBarDp.dp
        assertTrue(reply.assertIsDisplayed().getUnclippedBoundsInRoot().bottom < safeBottom)
        list.performTouchInput { swipeUp(durationMillis = 600) }
        reply.assertIsNotDisplayed()
        repeat(5) { list.performTouchInput { swipeUp(durationMillis = 600) } }

        compose.onNodeWithText("Retry").assertIsDisplayed()
        assertTrue(reply.assertIsDisplayed().getUnclippedBoundsInRoot().bottom < safeBottom)
        reply.performClick()
        assertEquals(ConversationEvent.Reply(messages.last().id), event)
    }
}
