package app.velin.feature.mail.mailbox

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import app.kit.theme.KitTheme
import app.kit.theme.ThemeMode
import app.velin.core.designsystem.theme.VelinBrand
import app.velin.feature.mail.screenshot.SampleMail
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class MailRowActionsTest {
    @get:Rule
    val compose = createComposeRule()

    private fun labels(trashDeletes: Boolean): List<String> {
        compose.setContent {
            KitTheme(VelinBrand, ThemeMode.Light, dynamicColor = false) {
                MailRow(SampleMail.mails.first(), selected = false, selectionMode = false, onClick = {}, onLongClick = {},
                    actions = MailRowActions({}, {}, {}, trashDeletes = trashDeletes))
            }
        }
        return compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)).fetchSemanticsNodes()
            .single().config.getOrNull(SemanticsActions.CustomActions).orEmpty().map { it.label }
    }

    @Test
    fun trashActionSaysWhenItDeletesPermanently() {
        assertEquals(listOf("Archive", "Delete permanently", "Mark as read"), labels(trashDeletes = true))
    }

    @Test
    fun trashActionMovesToTrashElsewhere() {
        assertEquals(listOf("Archive", "Move to trash", "Mark as read"), labels(trashDeletes = false))
    }

    @Test
    @Config(qualifiers = "w320dp-h800dp-xhdpi")
    fun tappingAvatarSelectsMailAndKeepsLabelsInOverflow() {
        val mail = SampleMail.mails.first()
        var state by mutableStateOf(MailboxUiState(mails = persistentListOf(mail), loading = false))
        var label: MailboxEvent.Label? = null
        compose.setContent {
            KitTheme(VelinBrand, ThemeMode.Light, dynamicColor = false) {
                MailboxScreen(state, onEvent = { event ->
                    when (event) {
                        is MailboxEvent.ToggleSelection -> state = state.copy(selectedIds = persistentSetOf(event.mailId))
                        is MailboxEvent.Label -> label = event
                        else -> Unit
                    }
                })
            }
        }
        compose.onNodeWithContentDescription("Select mail").performClick()
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Label").performClick()
        assertEquals(MailboxEvent.Label(setOf(mail.id)), label)
    }
}
