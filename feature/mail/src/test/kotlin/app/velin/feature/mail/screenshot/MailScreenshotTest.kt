package app.velin.feature.mail.screenshot

import androidx.compose.foundation.layout.width
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.kit.theme.KitTheme
import app.kit.theme.ThemeMode
import app.velin.core.designsystem.theme.VelinBrand
import androidx.compose.foundation.text.input.rememberTextFieldState
import app.velin.feature.mail.composer.ComposerRecipientUi
import app.velin.feature.mail.composer.ComposerScreen
import app.velin.feature.mail.composer.ComposerUiState
import app.velin.feature.mail.composer.ScheduleSendDialog
import app.velin.feature.mail.composer.ScheduleUi
import app.velin.feature.mail.mailbox.FolderPane
import app.velin.feature.mail.model.AttachmentUi
import app.velin.feature.mail.model.RecipientUi
import kotlinx.collections.immutable.persistentListOf
import app.velin.feature.mail.mailbox.FolderPaneState
import app.velin.feature.mail.mailbox.MailboxScreen
import app.velin.feature.mail.mailbox.MailboxUiState
import app.velin.feature.mail.reader.ConversationScreen
import app.velin.feature.mail.reader.ConversationUiState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import app.velin.feature.mail.mailbox.LabelSheet
import app.velin.feature.mail.mailbox.MoveToSheet
import app.velin.feature.mail.mailbox.labelChoices
import org.junit.Rule
import androidx.compose.material3.SnackbarHostState
import app.velin.core.domain.InboxRuleField
import app.velin.core.domain.SignatureType
import app.velin.feature.mail.settings.InboxRuleUi
import app.velin.feature.mail.settings.MailSettingsPage
import app.velin.feature.mail.settings.MailSettingsScreen
import app.velin.feature.mail.settings.MailSettingsUiState
import app.velin.feature.mail.settings.SenderNameUi
import kotlinx.collections.immutable.persistentSetOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders key screens in light and dark for design review. Output: build/outputs/roborazzi. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class MailScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    // The clock is paused: loading indicators animate forever and would keep Compose from idling.
    private fun capture(name: String, content: @Composable () -> Unit) {
        var dark by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { KitTheme(VelinBrand, if (dark) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false, content = content) }
        for (theme in listOf("light", "dark")) {
            dark = theme == "dark"
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(SETTLE_MS)
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/${name}_$theme.png")
        }
    }

    @Test
    fun mailbox() = capture("mailbox") {
        MailboxScreen(
            state = MailboxUiState(
                account = SampleMail.account,
                folder = SampleMail.inbox,
                mails = SampleMail.mails,
                loading = false,
            ),
            onEvent = {},
        )
    }

    @Test
    @Config(sdk = [35], qualifiers = "w320dp-h800dp-xhdpi")
    fun mailboxNarrow() = capture("mailbox_narrow") {
        MailboxScreen(
            state = MailboxUiState(folder = SampleMail.inbox, mails = SampleMail.mails, loading = false),
            onEvent = {},
        )
    }

    @Test
    fun mailboxEmpty() = capture("mailbox_empty") {
        MailboxScreen(state = MailboxUiState(folder = SampleMail.inbox, loading = false), onEvent = {})
    }

    @Test
    fun mailboxLargeText() = capture("mailbox_large_text") {
        val density = androidx.compose.ui.platform.LocalDensity.current
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 2f),
        ) {
            MailboxScreen(
                state = MailboxUiState(folder = SampleMail.inbox, mails = SampleMail.mails, loading = false),
                onEvent = {},
            )
        }
    }

    @Test
    fun mailboxSelection() = capture("mailbox_selection") {
        MailboxScreen(
            state = MailboxUiState(
                folder = SampleMail.inbox,
                mails = SampleMail.mails,
                loading = false,
                offline = true,
                selectedIds = persistentSetOf("m2", "m3"),
            ),
            onEvent = {},
        )
    }

    @Test
    fun folderDrawer() = capture("folders") {
        ModalDrawerSheet(Modifier.width(320.dp)) {
            FolderPane(
                state = FolderPaneState(
                    account = SampleMail.account,
                    systemFolders = SampleMail.systemFolders,
                    customFolders = SampleMail.customFolders,
                    labels = SampleMail.labels,
                    selectedId = SampleMail.inbox.id,
                ),
                onFolderClick = {},
                onLabelClick = {},
                onSettingsClick = {},
            )
        }
    }

    @Test
    fun conversation() = capture("conversation") {
        ConversationScreen(state = ConversationUiState.Loaded(SampleMail.conversation), onEvent = {})
    }

    @Test
    fun composer() = capture("composer") {
        ComposerScreen(
            state = ComposerUiState(
                senders = persistentListOf("alex@tuta.com", "alex@tutanota.de"),
                sender = "alex@tuta.com",
                to = persistentListOf(
                    ComposerRecipientUi(RecipientUi("Lena Fischer", "lena@tuta.com"), external = false, internal = true),
                    ComposerRecipientUi(RecipientUi("", "friend@example.com"), external = true),
                ),
                cc = persistentListOf(
                    ComposerRecipientUi(RecipientUi("", "max@tuta.com"), external = false, resolving = true),
                    ComposerRecipientUi(RecipientUi("Sam", "sam@tuta.com"), external = false, internal = true, keyChanged = true),
                ),
                attachments = persistentListOf(AttachmentUi("a1", "itinerary.pdf", "application/pdf", 182_000)),
                confidential = true,
                canSend = true,
            ),
            subject = rememberTextFieldState("Trip plans"),
            body = rememberTextFieldState("Hi both,\n\nHere is the plan for Saturday."),
            onEvent = {},
        )
    }

    // Sheets draw in their own window, so capture the whole screen, not the root node.
    private fun captureScreen(name: String, content: @Composable () -> Unit) {
        var dark by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent { KitTheme(VelinBrand, if (dark) ThemeMode.Dark else ThemeMode.Light, dynamicColor = false, content = content) }
        for (theme in listOf("light", "dark")) {
            dark = theme == "dark"
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(SETTLE_MS)
            captureScreenRoboImage("build/outputs/roborazzi/${name}_$theme.png")
        }
    }

    @Test
    fun sendLaterDialog() = captureScreen("send_later") {
        ScheduleSendDialog(ScheduleUi(java.time.Instant.now().plus(java.time.Duration.ofDays(1)).toEpochMilli()), onEvent = {})
    }

    @Test
    fun moveSheet() = captureScreen("move_sheet") {
        MoveToSheet(
            folders = SampleMail.systemFolders.drop(1) + SampleMail.customFolders,
            onPick = {},
            onDismiss = {},
        )
    }

    @Test
    fun labelSheet() = captureScreen("label_sheet") {
        LabelSheet(
            choices = labelChoices(SampleMail.labels, listOf(setOf("l1", "l2"), setOf("l1"))),
            onApply = { _, _ -> },
            onDismiss = {},
        )
    }

    private val mailSettings = MailSettingsUiState(
        loading = false,
        signatureType = SignatureType.Custom,
        customSignature = "Alex Martin\nVelin team",
        defaultSender = "alex@tuta.com",
        senders = persistentListOf(SenderNameUi("alex@tuta.com", "Alex Martin", true),
            SenderNameUi("alex.m@tutamail.com", "", true), SenderNameUi("team@tuta.com", "Velin team", false)),
        rules = persistentListOf(
            InboxRuleUi("r1", InboxRuleField.From, "news@example.com", SampleMail.systemFolders[4], false),
            InboxRuleUi("r2", InboxRuleField.SubjectContains, "/invoice/i", null, true)),
        rulesAvailable = true,
        folders = SampleMail.systemFolders,
    )

    private fun mailSettings(name: String, page: MailSettingsPage, state: MailSettingsUiState = mailSettings) = capture(name) {
        MailSettingsScreen(page, state, {}, { _, _ -> null }, SnackbarHostState(), {})
    }

    @Test
    fun signatureSettings() = mailSettings("settings_signature", MailSettingsPage.Signature)

    @Test
    fun senderSettings() = mailSettings("settings_senders", MailSettingsPage.Senders)

    @Test
    fun inboxRuleSettings() = mailSettings("settings_inbox_rules", MailSettingsPage.InboxRules)

    @Test
    fun inboxRuleSettingsFree() = mailSettings("settings_inbox_rules_free", MailSettingsPage.InboxRules,
        MailSettingsUiState(loading = false, rulesAvailable = false))
}

private const val SETTLE_MS = 1_000L
