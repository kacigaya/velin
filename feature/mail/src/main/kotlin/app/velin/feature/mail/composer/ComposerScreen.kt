package app.velin.feature.mail.composer

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.velin.core.designsystem.component.SenderAvatar
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.velin.core.designsystem.icon.VelinIcons
import app.velin.core.domain.Failure
import app.velin.core.domain.NewAttachment
import app.velin.core.domain.RecipientResolutionReason
import app.velin.core.domain.SendBlockReason
import app.velin.core.domain.UnsupportedReason
import app.velin.feature.mail.R
import app.velin.feature.mail.model.AttachmentUi
import app.velin.feature.mail.model.RecipientUi
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.delay

enum class RecipientField { To, Cc, Bcc }

@Immutable
data class ComposerRecipientUi(
    val recipient: RecipientUi,
    /** Not a Tuta address: confidential mail to it needs a password. */
    val external: Boolean,
    /** A Tuta address: confidential mail to it is end-to-end encrypted without a password. */
    val internal: Boolean = false,
    /** Address failed validation or lookup. */
    val invalid: Boolean = false,
    /** Address lookup in progress; sending waits for it. */
    val resolving: Boolean = false,
    /** The recipient's key does not match the trusted one. Sending is blocked. */
    val keyChanged: Boolean = false,
    /** The user said the fingerprint does not match. Sending is blocked until the recipient is removed. */
    val keyRejected: Boolean = false,
    /** Identity trust of a resolved Tuta recipient; null before lookup and for external addresses. */
    val trust: KeyTrustUi? = null,
)

/** How Velin trusts a recipient's identity key. */
enum class KeyTrustUi { FirstUse, Verified, Changed, NoKey, Unsupported }

/**
 * The open key sheet. [fingerprint] is the pinned identity, null while it loads or when there is none.
 * [rejected]: the user said the fingerprint does not match.
 */
@Immutable
data class RecipientKeyUi(
    val field: RecipientField,
    val address: String,
    val trust: KeyTrustUi,
    val fingerprint: String? = null,
    val busy: Boolean = false,
    val failed: Boolean = false,
    val rejected: Boolean = false,
)

/** Composer failures with a specific message; null means the caller's generic text. */
@StringRes
fun composerFailureMessage(failure: Failure): Int? = when (failure) {
    is Failure.SendBlocked -> when (failure.reason) {
        SendBlockReason.KeyMismatch -> R.string.composer_error_key_changed
        SendBlockReason.RecipientNotFound -> R.string.composer_error_not_found
        SendBlockReason.PasswordMissing -> R.string.composer_error_password_missing
        SendBlockReason.SharedMailbox -> R.string.composer_error_shared_mailbox
    }
    is Failure.RecipientResolution -> when (failure.reason) {
        RecipientResolutionReason.RateLimited -> R.string.composer_error_rate_limited
        RecipientResolutionReason.KeyMismatch -> R.string.composer_error_key_changed
        RecipientResolutionReason.TrustStorageUnavailable -> R.string.composer_error_trust_storage
        RecipientResolutionReason.InvalidAddress, RecipientResolutionReason.InvalidKeyData -> R.string.composer_error_lookup
    }
    is Failure.Unsupported -> when (failure.reason) {
        UnsupportedReason.Attachments -> R.string.composer_error_attachments
        else -> null
    }
    else -> null
}

data class ComposerUiState(
    val senders: ImmutableList<String> = persistentListOf(),
    val sender: String = "",
    /** Sender name of each address in [senders]; blank when it has none. */
    val senderNames: Map<String, String> = emptyMap(),
    val to: ImmutableList<ComposerRecipientUi> = persistentListOf(),
    val cc: ImmutableList<ComposerRecipientUi> = persistentListOf(),
    val bcc: ImmutableList<ComposerRecipientUi> = persistentListOf(),
    val suggestions: ImmutableList<RecipientUi> = persistentListOf(),
    val attachments: ImmutableList<AttachmentUi> = persistentListOf(),
    val confidential: Boolean = true,
    /** Password per external address, required when [confidential] is on. */
    val externalPasswords: Map<String, String> = emptyMap(),
    val sending: Boolean = false,
    val uploading: Boolean = false,
    val canSend: Boolean = false,
    val recipientKey: RecipientKeyUi? = null,
    /** The open send-later dialog. */
    val schedule: ScheduleUi? = null,
    /** A password for external mail is weak: send only after the user confirms. */
    val confirmWeakPasswords: Boolean = false,
)

enum class ScheduleError { TooSoon, TooLate }

/** [initialMillis] is the suggested send time. [error] explains why the picked time was refused. */
@Immutable
data class ScheduleUi(val initialMillis: Long, val error: ScheduleError? = null)

sealed interface ComposerEvent {
    data object Close : ComposerEvent
    data object Send : ComposerEvent
    /** Opens the send-later dialog. */
    data object SendLater : ComposerEvent
    data class ScheduleSend(val at: java.time.Instant) : ComposerEvent
    data object CancelSchedule : ComposerEvent
    /** Send although a password is weak. */
    data object ConfirmWeakPasswords : ComposerEvent
    data object CancelWeakPasswords : ComposerEvent
    /** The app went to the background: save now, the process may be stopped. */
    data object Background : ComposerEvent
    data object Attach : ComposerEvent
    data object DiscardDraft : ComposerEvent
    data class SelectSender(val address: String) : ComposerEvent
    data class QueryRecipients(val field: RecipientField, val query: String) : ComposerEvent
    data class AddRecipient(val field: RecipientField, val recipient: RecipientUi) : ComposerEvent
    data class RemoveRecipient(val field: RecipientField, val address: String) : ComposerEvent
    data class RemoveAttachment(val id: String) : ComposerEvent
    data class AddAttachments(val files: List<NewAttachment>) : ComposerEvent
    data class SetConfidential(val confidential: Boolean) : ComposerEvent
    data class SetExternalPassword(val address: String, val password: String) : ComposerEvent
    data class OpenRecipientKey(val field: RecipientField, val address: String) : ComposerEvent
    data object CloseRecipientKey : ComposerEvent
    /** The fingerprint matches the one the recipient sees in their own app. */
    data object ConfirmRecipientKey : ComposerEvent
    data object RejectRecipientKey : ComposerEvent
    /** Drop a changed pinned identity and trust the current key on first use. */
    data object ResetRecipientKey : ComposerEvent
}

/**
 * Mail editor. [subject] and [body] are owned by the caller so text survives recomposition and
 * process death through the draft store, and so typing never round-trips through [state].
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ComposerScreen(
    state: ComposerUiState,
    subject: TextFieldState,
    body: TextFieldState,
    onEvent: (ComposerEvent) -> Unit,
    modifier: Modifier = Modifier,
    /** The composer covers the whole window, so it shows the app's messages itself. */
    snackbarHostState: SnackbarHostState? = null,
    containerColor: Color = MaterialTheme.colorScheme.background,
) {
    var ccRequested by rememberSaveable { mutableStateOf(false) }
    var bccRequested by rememberSaveable { mutableStateOf(false) }
    var focusField by remember { mutableStateOf<RecipientField?>(null) }
    val showCc = ccRequested || state.cc.isNotEmpty()
    val showBcc = bccRequested || state.bcc.isNotEmpty()
    val addFields: @Composable () -> Unit = {
        if (!showCc) {
            AddFieldButton(R.string.composer_cc, R.string.composer_add_cc) { ccRequested = true; focusField = RecipientField.Cc }
        }
        if (!showBcc) {
            AddFieldButton(R.string.composer_bcc, R.string.composer_add_bcc) { bccRequested = true; focusField = RecipientField.Bcc }
        }
    }
    Scaffold(
        modifier = modifier.imePadding(),
        containerColor = containerColor,
        snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
        topBar = {
            Column {
                TopAppBar(
                    title = {},
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = containerColor),
                    navigationIcon = {
                        IconButton(onClick = { onEvent(ComposerEvent.Close) }) {
                            Icon(painterResource(VelinIcons.Close), stringResource(R.string.composer_close))
                        }
                    },
                    actions = {
                        IconButton(onClick = { onEvent(ComposerEvent.Attach) }) {
                            Icon(painterResource(VelinIcons.AttachFile), stringResource(R.string.composer_attach))
                        }
                        SendSplitButton(state, onEvent, Modifier.padding(end = 8.dp))
                    },
                )
                if (state.uploading) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.widthIn(max = 840.dp).fillMaxWidth()) {
                SenderRow(state, onEvent)
                FieldDivider()
                RecipientRow(RecipientField.To, state.to, state, onEvent, trailing = if (!showCc) addFields else ({}))
                AnimatedVisibility(showCc) {
                    Column {
                        FieldDivider()
                        RecipientRow(
                            RecipientField.Cc, state.cc, state, onEvent,
                            focusOnShow = focusField == RecipientField.Cc,
                            trailing = addFields,
                        )
                    }
                }
                AnimatedVisibility(showBcc) {
                    Column {
                        FieldDivider()
                        RecipientRow(RecipientField.Bcc, state.bcc, state, onEvent, focusOnShow = focusField == RecipientField.Bcc)
                    }
                }
                FieldDivider()
                EncryptionCard(state, onEvent)
                FieldDivider()
                PlainField(
                    state = subject,
                    placeholder = stringResource(R.string.composer_subject),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium,
                )
                FieldDivider()
                if (state.attachments.isNotEmpty()) {
                    AttachmentChips(state.attachments, enabled = !state.uploading && !state.sending, onEvent)
                    FieldDivider()
                }
                PlainField(
                    state = body,
                    placeholder = stringResource(R.string.composer_body),
                    singleLine = false,
                    modifier = Modifier.heightIn(min = 240.dp),
                )
            }
        }
    }
    state.recipientKey?.let { RecipientKeySheet(it, onEvent) }
    state.schedule?.let { ScheduleSendDialog(it, onEvent) }
    if (state.confirmWeakPasswords) WeakPasswordDialog(onEvent)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onEvent(ComposerEvent.Background) }
}

@Composable
private fun WeakPasswordDialog(onEvent: (ComposerEvent) -> Unit) {
    val cancel = { onEvent(ComposerEvent.CancelWeakPasswords) }
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(stringResource(R.string.composer_weak_password_title)) },
        text = { Text(stringResource(R.string.composer_weak_password_message)) },
        confirmButton = {
            TextButton(onClick = { onEvent(ComposerEvent.ConfirmWeakPasswords) }) {
                Text(stringResource(R.string.composer_weak_password_send))
            }
        },
        dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.action_cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SendSplitButton(state: ComposerUiState, onEvent: (ComposerEvent) -> Unit, modifier: Modifier = Modifier) {
    var menuOpen by remember { mutableStateOf(false) }
    val enabled = state.canSend && !state.sending
    val sendingLabel = stringResource(R.string.composer_sending)
    SplitButtonLayout(
        modifier = modifier,
        leadingButton = {
            SplitButtonDefaults.LeadingButton(
                onClick = { onEvent(ComposerEvent.Send) },
                enabled = enabled,
                modifier = Modifier.semantics { if (state.sending) contentDescription = sendingLabel },
            ) {
                AnimatedContent(targetState = state.sending, label = "sendProgress") { sending ->
                    val iconSize = Modifier.size(SplitButtonDefaults.LeadingIconSize)
                    if (sending) LoadingIndicator(iconSize, color = MaterialTheme.colorScheme.onSurface)
                    else Icon(painterResource(VelinIcons.Send), contentDescription = null, iconSize)
                }
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.composer_send))
            }
        },
        trailingButton = {
            val moreLabel = stringResource(R.string.composer_send_options)
            val menuState = stringResource(if (menuOpen) R.string.reader_expanded else R.string.reader_collapsed)
            Column {
                SplitButtonDefaults.TrailingButton(
                    checked = menuOpen,
                    onCheckedChange = { menuOpen = it },
                    enabled = enabled,
                    modifier = Modifier.semantics {
                        contentDescription = moreLabel
                        stateDescription = menuState
                    },
                ) {
                    Icon(painterResource(VelinIcons.ExpandMore), contentDescription = null, Modifier.size(SplitButtonDefaults.TrailingIconSize))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.composer_send_later)) },
                        leadingIcon = { Icon(painterResource(VelinIcons.ScheduleSend), contentDescription = null) },
                        onClick = { menuOpen = false; onEvent(ComposerEvent.SendLater) },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.composer_discard)) },
                        leadingIcon = { Icon(painterResource(VelinIcons.Delete), contentDescription = null) },
                        onClick = { menuOpen = false; onEvent(ComposerEvent.DiscardDraft) },
                    )
                }
            }
        },
    )
}

private fun ComposerUiState.senderLabel(address: String): String =
    senderNames[address]?.takeIf { it.isNotBlank() }?.let { "$it <$address>" } ?: address

@Composable
private fun SenderRow(state: ComposerUiState, onEvent: (ComposerEvent) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val canChoose = state.senders.size > 1
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (canChoose) Modifier.clickable { open = true } else Modifier)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FieldLabel(stringResource(R.string.composer_from))
        Text(state.senderLabel(state.sender), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (canChoose) {
            Icon(painterResource(VelinIcons.ExpandMore), contentDescription = null)
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                state.senders.forEach { address ->
                    DropdownMenuItem(text = { Text(state.senderLabel(address)) }, onClick = { open = false; onEvent(ComposerEvent.SelectSender(address)) })
                }
            }
        }
    }
}

@Composable
private fun AddFieldButton(@StringRes text: Int, @StringRes description: Int, onClick: () -> Unit) {
    val label = stringResource(description)
    TextButton(onClick = onClick, modifier = Modifier.semantics { contentDescription = label }) {
        Text(stringResource(text))
    }
}

/**
 * The text input shows only when the row is empty or being edited, so a row of chips stays one line.
 * A tap on the row opens the input.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipientRow(
    field: RecipientField,
    recipients: List<ComposerRecipientUi>,
    state: ComposerUiState,
    onEvent: (ComposerEvent) -> Unit,
    focusOnShow: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    val query = rememberTextFieldState()
    var focused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(focusOnShow) }
    val focusRequester = remember { FocusRequester() }
    val label = when (field) {
        RecipientField.To -> stringResource(R.string.composer_to)
        RecipientField.Cc -> stringResource(R.string.composer_cc)
        RecipientField.Bcc -> stringResource(R.string.composer_bcc)
    }
    val addLabel = stringResource(R.string.composer_add_recipient, label)
    val showInput = recipients.isEmpty() || editing || query.text.isNotEmpty()
    LaunchedEffect(editing) {
        if (editing) focusRequester.requestFocus()
    }
    Column {
        // Top-aligned so the label stays on the first chip line when recipients wrap.
        Row(
            Modifier
                .clickable(onClickLabel = addLabel) {
                    if (editing) focusRequester.requestFocus() else editing = true
                }
                .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            FieldLabel(label, Modifier.padding(end = 12.dp).heightIn(min = 32.dp).wrapContentHeight())
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                recipients.forEach { item -> RecipientChip(field, item, state.confidential, onEvent) }
                if (showInput) {
                    val removeLast = remember(recipients) { recipients.lastOrNull()?.recipient?.address }
                    BasicTextField(
                        state = query,
                        modifier = Modifier
                            .widthIn(min = 120.dp)
                            .weight(1f)
                            .height(32.dp)
                            .wrapContentHeight()
                            .focusRequester(focusRequester)
                            .onFocusChanged {
                                if (it.isFocused) editing = true else if (focused) editing = false
                                focused = it.isFocused
                            }
                            .semantics { contentDescription = label }
                            .onBackspaceWhenEmpty(query) { removeLast?.let { onEvent(ComposerEvent.RemoveRecipient(field, it)) } },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                        onKeyboardAction = {
                            val text = query.text.toString().trim()
                            if (text.isNotEmpty()) {
                                onEvent(ComposerEvent.AddRecipient(field, RecipientUi(name = "", address = text)))
                                query.clearText()
                            }
                        },
                    )
                }
            }
            Box(Modifier.heightIn(min = 32.dp), contentAlignment = Alignment.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) { trailing() }
            }
        }
        // Suggestions belong to the field being edited only.
        val text = query.text.toString()
        LaunchedQuery(field, text, onEvent)
        if (focused && text.isNotBlank() && state.suggestions.isNotEmpty()) {
            Suggestions(state.suggestions) { picked ->
                onEvent(ComposerEvent.AddRecipient(field, picked))
                query.clearText()
            }
        }
    }
}

@Composable
private fun RecipientChip(field: RecipientField, item: ComposerRecipientUi, confidential: Boolean, onEvent: (ComposerEvent) -> Unit) {
    val removeLabel = stringResource(R.string.composer_remove_recipient, item.recipient.address)
    val resolvingLabel = stringResource(R.string.composer_resolving)
    val colors = MaterialTheme.colorScheme
    // A resolved Tuta recipient opens its key; the close icon still removes it. Other chips remove on tap.
    val hasKey = item.trust != null && !item.resolving
    val remove = { onEvent(ComposerEvent.RemoveRecipient(field, item.recipient.address)) }
    InputChip(
        selected = false,
        onClick = if (hasKey) ({ onEvent(ComposerEvent.OpenRecipientKey(field, item.recipient.address)) }) else remove,
        label = { Text(item.recipient.name.ifBlank { item.recipient.address }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        avatar = {
            when {
                item.resolving -> CircularProgressIndicator(
                    modifier = Modifier
                        .size(18.dp)
                        .semantics { contentDescription = resolvingLabel },
                    strokeWidth = 2.dp,
                )
                item.keyChanged || item.keyRejected -> Icon(
                    painterResource(VelinIcons.Warning),
                    contentDescription = stringResource(if (item.keyRejected) R.string.key_trust_rejected else R.string.composer_key_changed),
                    modifier = Modifier.size(18.dp),
                )
                confidential && item.internal -> Icon(
                    painterResource(VelinIcons.Lock),
                    contentDescription = stringResource(R.string.mail_confidential),
                    modifier = Modifier.size(18.dp),
                )
                else -> SenderAvatar(item.recipient.name, item.recipient.address, size = 24.dp)
            }
        },
        trailingIcon = {
            if (hasKey) {
                Icon(painterResource(VelinIcons.Close), removeLabel, Modifier.size(18.dp).clickable(
                    onClickLabel = removeLabel, role = Role.Button, onClick = remove,
                ))
            } else {
                Icon(painterResource(VelinIcons.Close), removeLabel, Modifier.size(18.dp))
            }
        },
        colors = if (item.invalid || item.keyChanged || item.keyRejected) {
            InputChipDefaults.inputChipColors(containerColor = colors.errorContainer, labelColor = colors.onErrorContainer)
        } else {
            InputChipDefaults.inputChipColors()
        },
    )
}

@Composable
private fun Suggestions(suggestions: List<RecipientUi>, onPick: (RecipientUi) -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Column(Modifier.padding(vertical = 8.dp)) {
            suggestions.take(MAX_SUGGESTIONS).forEach { recipient ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(recipient) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SenderAvatar(recipient.name, recipient.address, size = 32.dp)
                    Column {
                        if (recipient.name.isNotBlank()) Text(recipient.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                        Text(
                            recipient.address,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The encryption switch, with the password field for each recipient without a Tuta address. Confidential mail to
 * them is protected by a password shared out of band.
 */
@Composable
private fun EncryptionCard(state: ComposerUiState, onEvent: (ComposerEvent) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val external = if (state.confidential) (state.to + state.cc + state.bcc).filter { it.external && !it.invalid } else emptyList()
    Surface(
        color = colors.secondaryContainer,
        shape = MaterialTheme.shapes.largeIncreased,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .toggleable(
                        value = state.confidential,
                        role = Role.Switch,
                        onValueChange = { onEvent(ComposerEvent.SetConfidential(it)) },
                    )
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .background(if (state.confidential) colors.primary else colors.surfaceContainerHighest, MaterialTheme.shapes.medium),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(if (state.confidential) VelinIcons.Lock else VelinIcons.LockOpen),
                        contentDescription = null,
                        tint = if (state.confidential) colors.onPrimary else colors.onSurfaceVariant,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.composer_confidential), style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                    Text(
                        stringResource(if (state.confidential) R.string.composer_confidential_on else R.string.composer_confidential_off),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Switch(
                    checked = state.confidential,
                    onCheckedChange = null,
                    thumbContent = if (state.confidential) {
                        { Icon(painterResource(VelinIcons.Check), contentDescription = null, Modifier.size(SwitchDefaults.IconSize)) }
                    } else null,
                )
            }
            if (external.isNotEmpty()) {
                // Inner corner 8dp: the card's 20dp corner minus its 12dp padding.
                Surface(color = colors.surface, shape = MaterialTheme.shapes.small, modifier = Modifier.padding(top = 8.dp)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        external.forEach { item -> PasswordField(item.recipient.address, state.externalPasswords[item.recipient.address].orEmpty(), onEvent) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PasswordField(address: String, password: String, onEvent: (ComposerEvent) -> Unit) {
    var visible by rememberSaveable(address) { mutableStateOf(false) }
    val showLabel = stringResource(R.string.composer_show_password)
    OutlinedTextField(
        value = password,
        onValueChange = { onEvent(ComposerEvent.SetExternalPassword(address, it)) },
        label = { Text(stringResource(R.string.composer_password_for, address), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingText = { Text(stringResource(R.string.composer_external_password_help)) },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconToggleButton(checked = visible, onCheckedChange = { visible = it }) {
                Icon(painterResource(VelinIcons.Visibility), showLabel)
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttachmentChips(attachments: List<AttachmentUi>, enabled: Boolean, onEvent: (ComposerEvent) -> Unit) {
    val context = LocalContext.current
    FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        attachments.forEach { attachment ->
            val removeLabel = stringResource(R.string.composer_remove_attachment, attachment.name)
            InputChip(
                selected = false,
                onClick = { onEvent(ComposerEvent.RemoveAttachment(attachment.id)) },
                enabled = enabled,
                label = {
                    Text(
                        "${attachment.name} · ${Formatter.formatShortFileSize(context, attachment.sizeBytes)}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = { Icon(painterResource(VelinIcons.AttachFile), contentDescription = null, Modifier.size(18.dp)) },
                trailingIcon = { Icon(painterResource(VelinIcons.Close), removeLabel, Modifier.size(18.dp)) },
            )
        }
    }
}

@Composable
private fun PlainField(
    state: TextFieldState,
    placeholder: String,
    singleLine: Boolean,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
) {
    TextField(
        state = state,
        modifier = modifier.fillMaxWidth(),
        placeholder = { Text(placeholder) },
        textStyle = textStyle,
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(),
        colors = transparentFieldColors(),
    )
}

@Composable
private fun FieldLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
private fun FieldDivider() = HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun transparentFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Color.Transparent,
    unfocusedContainerColor = Color.Transparent,
    disabledContainerColor = Color.Transparent,
    focusedIndicatorColor = Color.Transparent,
    unfocusedIndicatorColor = Color.Transparent,
)

/** Backspace in an empty recipient field removes the last chip, as in other mail apps. */
private fun Modifier.onBackspaceWhenEmpty(state: TextFieldState, action: () -> Unit) = onPreviewKeyEvent { event ->
    if (event.type == KeyEventType.KeyDown && event.key == Key.Backspace && state.text.isEmpty()) {
        action()
        true
    } else {
        false
    }
}

/** Debounced so contact search does not run on every keystroke. */
@Composable
private fun LaunchedQuery(field: RecipientField, text: String, onEvent: (ComposerEvent) -> Unit) {
    LaunchedEffect(field, text) {
        if (text.isBlank()) return@LaunchedEffect
        delay(SUGGESTION_DEBOUNCE_MS)
        onEvent(ComposerEvent.QueryRecipients(field, text.trim()))
    }
}

private const val MAX_SUGGESTIONS = 5
private const val SUGGESTION_DEBOUNCE_MS = 150L
