package app.velin.feature.mail.mailbox

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import app.kit.theme.KitTheme
import app.velin.core.designsystem.theme.VelinBrand
import app.velin.feature.mail.screenshot.SampleMail
import kotlinx.collections.immutable.toPersistentList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class MailboxRefreshTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun firstPullAfterLoadingKeepsTheRowsInPlace() = verifyRefresh(startLoading = true)

    @Test
    fun repeatedPullsWithMailAlreadyVisibleKeepTheRowsInPlace() = verifyRefresh(startLoading = false)

    private fun verifyRefresh(startLoading: Boolean) {
        val mails = List(25) { SampleMail.mails.first().copy(id = "mail-$it", subject = "Mail number $it") }
            .toPersistentList()
        val loaded = MailboxUiState(folder = SampleMail.inbox, mails = mails, loading = false)
        val state = mutableStateOf(if (startLoading) MailboxUiState() else loaded)
        var requests = 0
        compose.setContent {
            KitTheme(VelinBrand, dynamicColor = false) {
                MailboxScreen(state.value, onEvent = {
                    if (it == MailboxEvent.Refresh) {
                        requests++
                        state.value = state.value.copy(refreshing = true)
                    }
                })
            }
        }
        compose.runOnIdle { state.value = loaded }
        val list = compose.onNode(hasScrollToIndexAction())
        val firstMail = compose.onNodeWithContentDescription("Mail number 0,", substring = true)
        val indicator = compose.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate),
        )
        val progress = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        val top = firstMail.assertIsDisplayed().getUnclippedBoundsInRoot().top
        repeat(if (startLoading) 1 else 2) { index ->
            list.performTouchInput {
                down(Offset(centerX, height * 0.15f))
                repeat(15) { step ->
                    moveTo(Offset(centerX, height * (0.15f + (step + 1) * 0.04f)), delayMillis = 30)
                }
            }
            progress.assertIsDisplayed()
            firstMail.assertIsDisplayed()
            assertEquals(top, firstMail.getUnclippedBoundsInRoot().top)
            list.performTouchInput { up() }
            compose.runOnIdle { assertEquals(index + 1, requests) }
            indicator.assertIsDisplayed()
            firstMail.assertIsDisplayed()
            assertEquals(top, firstMail.getUnclippedBoundsInRoot().top)
            compose.runOnIdle { state.value = state.value.copy(refreshing = false) }
            indicator.assertDoesNotExist()
            progress.assertDoesNotExist()
            firstMail.assertIsDisplayed()
            assertEquals(top, firstMail.getUnclippedBoundsInRoot().top)
        }
    }
}
