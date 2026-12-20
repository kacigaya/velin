package app.velin.feature.mail.reader

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateTo
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.VerticalDivider
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarDefaults.ScreenOffset
import androidx.compose.material3.FloatingToolbarExitDirection
import androidx.compose.material3.FloatingToolbarScrollBehavior
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Velocity
import app.kit.ui.LoadingPane
import app.velin.core.designsystem.component.SenderAvatar
import app.kit.ui.StatusMessage
import app.velin.core.designsystem.icon.VelinIcons
import app.velin.feature.mail.R
import app.velin.feature.mail.mailbox.LabelChip
import app.velin.feature.mail.mailbox.OverflowAction
import app.velin.feature.mail.mailbox.OverflowMenu
import app.kit.ui.formatListDate
import app.kit.ui.rememberTimeFormatter
import app.velin.feature.mail.model.AttachmentUi
import app.velin.feature.mail.model.BodyUi
import app.velin.feature.mail.model.ConversationUi
import app.velin.feature.mail.model.FolderKind
import app.velin.feature.mail.model.MailBannerUi
import app.velin.feature.mail.model.MessageUi
import app.velin.feature.mail.model.RecipientUi
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.flow.collectLatest

sealed interface ConversationUiState {
    data object Loading : ConversationUiState
    data object NotFound : ConversationUiState
    /** The conversation exists but this Velin version cannot open it yet. */
    data object Unsupported : ConversationUiState
    /** Loading failed, for example offline; retrying can help. */
    data object Failed : ConversationUiState
    data class Loaded(
        val conversation: ConversationUi,
        /** Messages whose remote content the user allowed for this view. */
        val remoteContentAllowed: Set<String> = emptySet(),
    ) : ConversationUiState
}

sealed interface ConversationEvent {
    data object Back : ConversationEvent
    data object Archive : ConversationEvent
    data object Trash : ConversationEvent
    data object MarkUnread : ConversationEvent
    data object Move : ConversationEvent
    data object Label : ConversationEvent
    data object ReportSpam : ConversationEvent
    data object ReportPhishing : ConversationEvent
    data class Reply(val messageId: String) : ConversationEvent
    data class ReplyAll(val messageId: String) : ConversationEvent
    data class Forward(val messageId: String) : ConversationEvent
    data class EditDraft(val messageId: String) : ConversationEvent
    data class ShowRemoteContent(val messageId: String) : ConversationEvent
    data class OpenAttachment(val messageId: String, val attachment: AttachmentUi) : ConversationEvent
    data class SaveAttachment(val messageId: String, val attachment: AttachmentUi) : ConversationEvent
    data class OpenLink(val uri: Uri) : ConversationEvent
    data class RetryBody(val messageId: String) : ConversationEvent
    data class CancelScheduledSend(val messageId: String) : ConversationEvent
}

/**
 * Conversation detail pane. The newest message starts expanded; older ones collapse to a header
 * row. [showBack] is false when the list pane is visible beside it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ConversationScreen(
    state: ConversationUiState,
    onEvent: (ConversationEvent) -> Unit,
    modifier: Modifier = Modifier,
    showBack: Boolean = true,
    /** Loads inline image bytes by attachment id. Called off the main thread. */
    loadAttachmentImage: (attachmentId: String) -> InlineImageData? = { null },
    /** Set when the conversation covers the list; beside the list, the list shows messages. */
    snackbarHostState: SnackbarHostState? = null,
    showActions: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.background,
) {
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val listState = rememberLazyListState()
    val toolbarScrollBehavior = FloatingToolbarDefaults.exitAlwaysScrollBehavior(exitDirection = FloatingToolbarExitDirection.Bottom)
    val toolbarCanTranslate by remember(listState, toolbarScrollBehavior) {
        derivedStateOf { listState.canScrollForward || toolbarScrollBehavior.state.offset < 0f }
    }
    val toolbarScrollConnection = remember(listState, toolbarScrollBehavior) {
        object : NestedScrollConnection by toolbarScrollBehavior {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (listState.canScrollForward) toolbarScrollBehavior.onPostScroll(consumed, available, source)
                else Offset.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                if (listState.canScrollForward) toolbarScrollBehavior.onPostFling(consumed, available)
                else Velocity.Zero
        }
    }
    LaunchedEffect(listState, toolbarScrollBehavior) {
        val toolbarState = toolbarScrollBehavior.state
        snapshotFlow { !listState.canScrollForward && toolbarState.offset < 0f }.collectLatest { reveal ->
            if (reveal) {
                AnimationState(toolbarState.offset).animateTo(0f, toolbarScrollBehavior.snapAnimationSpec) {
                    toolbarState.offset = value
                }
            }
        }
    }
    // The toolbar with Archive and Delete needs about 360dp; below that, Forward moves to the menu.
    BoxWithConstraints(modifier) {
        val narrow = maxWidth < NARROW_TOOLBAR_WIDTH
        Scaffold(
            modifier = Modifier
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .nestedScroll(toolbarScrollConnection),
            snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
            containerColor = containerColor,
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom),
            topBar = {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        if (showBack) {
                            IconButton(onClick = { onEvent(ConversationEvent.Back) }, shapes = IconButtonDefaults.shapes()) {
                                Icon(painterResource(VelinIcons.ArrowBack), stringResource(R.string.action_back))
                            }
                        }
                    },
                    actions = {
                        if (showActions && state is ConversationUiState.Loaded) {
                            val latest = state.conversation.messages.lastOrNull { !it.isDraft }
                            ConversationActions(state.conversation, latest?.id, narrow, onEvent)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = containerColor),
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).clipToBounds()) {
                when (state) {
                    ConversationUiState.Loading -> LoadingPane(stringResource(R.string.reader_loading), Modifier.fillMaxSize())
                    ConversationUiState.NotFound -> StatusMessage(
                        modifier = Modifier.fillMaxSize(),
                        icon = painterResource(VelinIcons.Mail),
                        title = stringResource(R.string.reader_not_found),
                    )
                    ConversationUiState.Unsupported -> StatusMessage(
                        modifier = Modifier.fillMaxSize(),
                        icon = painterResource(VelinIcons.Mail),
                        title = stringResource(R.string.reader_unsupported),
                    )
                    ConversationUiState.Failed -> StatusMessage(
                        modifier = Modifier.fillMaxSize(),
                        icon = painterResource(VelinIcons.CloudOff),
                        title = stringResource(R.string.reader_failed),
                    )
                    is ConversationUiState.Loaded -> {
                        val latest = state.conversation.messages.lastOrNull { !it.isDraft }
                        MessageList(state, listState, onEvent, loadAttachmentImage, showActions, showActions && latest != null)
                        if (showActions && latest != null) {
                            ReplyToolbar(
                                messageId = latest.id,
                                canReplyAll = latest.to.size + latest.cc.size > 1,
                                showForward = !narrow,
                                canArchive = state.conversation.folderKind != FolderKind.Archive,
                                onEvent = onEvent,
                                scrollBehavior = if (toolbarCanTranslate) toolbarScrollBehavior else null,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .offset(y = -ScreenOffset),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Archive and Delete live in the reply toolbar. Without [latestId], a conversation of drafts only, there is no
 * toolbar, so they show here. When [narrow], Forward moves from the toolbar to the menu.
 */
@Composable
private fun ConversationActions(conversation: ConversationUi, latestId: String?, narrow: Boolean, onEvent: (ConversationEvent) -> Unit) {
    if (latestId == null) {
        if (conversation.folderKind != FolderKind.Archive) {
            IconButton(onClick = { onEvent(ConversationEvent.Archive) }, shapes = IconButtonDefaults.shapes()) {
                Icon(painterResource(VelinIcons.Archive), stringResource(R.string.action_archive))
            }
        }
        IconButton(onClick = { onEvent(ConversationEvent.Trash) }, shapes = IconButtonDefaults.shapes()) {
            Icon(painterResource(VelinIcons.Delete), stringResource(R.string.action_trash))
        }
    }
    IconButton(onClick = { onEvent(ConversationEvent.MarkUnread) }, shapes = IconButtonDefaults.shapes()) {
        Icon(painterResource(VelinIcons.MarkUnread), stringResource(R.string.action_mark_unread))
    }
    OverflowMenu(
        buildList {
            if (narrow && latestId != null) {
                add(OverflowAction(stringResource(R.string.action_forward), VelinIcons.Forward) { onEvent(ConversationEvent.Forward(latestId)) })
            }
            add(OverflowAction(stringResource(R.string.action_move), VelinIcons.Move) { onEvent(ConversationEvent.Move) })
            add(OverflowAction(stringResource(R.string.action_label), VelinIcons.Label) { onEvent(ConversationEvent.Label) })
            add(OverflowAction(stringResource(R.string.action_report_spam), VelinIcons.Report) { onEvent(ConversationEvent.ReportSpam) })
            if (conversation.messages.any { it.phishingReportable }) {
                add(OverflowAction(stringResource(R.string.action_report_phishing), VelinIcons.Warning) { onEvent(ConversationEvent.ReportPhishing) })
            }
        },
    )
}

@Composable
private fun MessageList(
    state: ConversationUiState.Loaded,
    listState: LazyListState,
    onEvent: (ConversationEvent) -> Unit,
    loadAttachmentImage: (String) -> InlineImageData?,
    canEditDraft: Boolean,
    showReplyToolbar: Boolean,
) {
    val conversation = state.conversation
    val lastId = conversation.messages.lastOrNull()?.id
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        // Space for the floating reply toolbar.
        contentPadding = PaddingValues(bottom = if (showReplyToolbar) 112.dp else 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
    ) {
        item(key = "subject") { SubjectHeader(conversation) }
        itemsIndexed(conversation.messages, key = { _, message -> message.id }) { index, message ->
            MessageCard(
                message = message,
                initiallyExpanded = message.id == lastId || message.unread || message.isDraft,
                remoteContentAllowed = message.id in state.remoteContentAllowed,
                onEvent = onEvent,
                loadAttachmentImage = loadAttachmentImage,
                modifier = Modifier
                    .widthIn(max = READING_WIDTH)
                    .padding(horizontal = 16.dp),
                shape = ListItemDefaults.segmentedShapes(index, conversation.messages.size).shape,
                canEditDraft = canEditDraft,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubjectHeader(conversation: ConversationUi) {
    Column(
        modifier = Modifier
            .widthIn(max = READING_WIDTH)
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = conversation.subject.ifBlank { stringResource(R.string.mail_no_subject) },
            style = MaterialTheme.typography.headlineMediumEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        if (conversation.labels.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                conversation.labels.forEach { LabelChip(it) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MessageCard(
    message: MessageUi,
    initiallyExpanded: Boolean,
    remoteContentAllowed: Boolean,
    onEvent: (ConversationEvent) -> Unit,
    loadAttachmentImage: (String) -> InlineImageData?,
    modifier: Modifier = Modifier,
    shape: Shape,
    canEditDraft: Boolean,
) {
    var expanded by rememberSaveable(message.id) { mutableStateOf(initiallyExpanded) }
    val expandedLabel = stringResource(R.string.reader_expanded)
    val collapsedLabel = stringResource(R.string.reader_collapsed)
    Surface(
        // No animateContentSize here: AnimatedVisibility below animates expanding, and a second size
        // animation kept a stale height in the two-pane layout when the WebView body grew after loading.
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        color = if (expanded) MaterialTheme.colorScheme.surfaceBright else MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column {
            MessageHeader(
                message = message,
                expanded = expanded,
                modifier = Modifier
                    .clickable { expanded = !expanded }
                    .semantics { stateDescription = if (expanded) expandedLabel else collapsedLabel },
            )
            AnimatedVisibility(visible = expanded) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    message.banners.forEach { banner ->
                        MailBanner(banner, message.id, onEvent, Modifier.padding(bottom = 12.dp))
                    }
                    when (val body = message.body) {
                        BodyUi.Loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            LoadingIndicator()
                        }
                        BodyUi.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.reader_body_failed),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { onEvent(ConversationEvent.RetryBody(message.id)) }) {
                                Text(stringResource(R.string.action_retry))
                            }
                        }
                        is BodyUi.Loaded -> MailBody(
                            html = body.html,
                            allowRemoteContent = remoteContentAllowed,
                            onLinkClick = { onEvent(ConversationEvent.OpenLink(it)) },
                            // Unknown placeholders resolve to nothing: never guess an attachment.
                            loadInlineImage = { url -> body.inlineImages[url]?.let(loadAttachmentImage) },
                        )
                    }
                    if (message.attachments.isNotEmpty()) {
                        Attachments(message, onEvent, Modifier.padding(top = 12.dp))
                    }
                    if (message.isDraft) {
                        FilledTonalButton(
                            onClick = { onEvent(ConversationEvent.EditDraft(message.id)) },
                            enabled = canEditDraft,
                            modifier = Modifier.padding(top = 12.dp),
                        ) { Text(stringResource(R.string.reader_edit_draft)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageHeader(message: MessageUi, expanded: Boolean, modifier: Modifier = Modifier) {
    var showDetails by rememberSaveable(message.id) { mutableStateOf(false) }
    Column(modifier.fillMaxWidth().padding(16.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            SenderAvatar(name = message.sender.name, address = message.sender.address)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = message.sender.name.ifBlank { message.sender.address },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (message.confidential) {
                        Icon(
                            painter = painterResource(VelinIcons.Lock),
                            contentDescription = stringResource(R.string.mail_confidential),
                            modifier = Modifier.padding(start = 6.dp).size(16.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text(
                    text = if (expanded) recipientsLine(message) else message.sender.address,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = formatListDate(message.sentAt, rememberTimeFormatter()),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (expanded) {
                IconButton(onClick = { showDetails = !showDetails }) {
                    Icon(
                        painterResource(if (showDetails) VelinIcons.ExpandLess else VelinIcons.ExpandMore),
                        stringResource(if (showDetails) R.string.reader_hide_details else R.string.reader_show_details),
                    )
                }
            }
        }
        AnimatedVisibility(visible = expanded && showDetails) { HeaderDetails(message) }
    }
}

@Composable
private fun recipientsLine(message: MessageUi): String {
    val names = (message.to + message.cc).joinToString { it.name.ifBlank { it.address } }
    return stringResource(R.string.reader_to_line, names)
}

@Composable
private fun HeaderDetails(message: MessageUi) {
    val zone = ZoneId.systemDefault()
    val full = remember(message.sentAt) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).format(message.sentAt.atZone(zone))
    }
    Column(Modifier.padding(start = 52.dp, top = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        DetailLine(stringResource(R.string.reader_from), listOf(message.sender))
        DetailLine(stringResource(R.string.reader_to), message.to)
        DetailLine(stringResource(R.string.reader_cc), message.cc)
        DetailLine(stringResource(R.string.reader_bcc), message.bcc)
        DetailLine(stringResource(R.string.reader_reply_to), message.replyTo)
        Text(full, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = stringResource(if (message.confidential) R.string.mail_confidential else R.string.reader_not_confidential),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DetailLine(label: String, recipients: List<RecipientUi>) {
    if (recipients.isEmpty()) return
    Text(
        text = label + " " + recipients.joinToString { if (it.name.isBlank()) it.address else "${it.name} <${it.address}>" },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun MailBanner(banner: MailBannerUi, messageId: String, onEvent: (ConversationEvent) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    data class Spec(val icon: Int, val text: String, val container: Color, val content: Color, val action: Pair<String, ConversationEvent>?)
    val spec = when (banner) {
        MailBannerUi.Phishing -> Spec(
            VelinIcons.Phishing, stringResource(R.string.banner_phishing), colors.errorContainer, colors.onErrorContainer, null,
        )
        MailBannerUi.AuthenticationFailed -> Spec(
            VelinIcons.Warning, stringResource(R.string.banner_auth_failed), colors.errorContainer, colors.onErrorContainer, null,
        )
        MailBannerUi.AuthenticationUncertain -> Spec(
            VelinIcons.Warning, stringResource(R.string.banner_auth_uncertain), colors.tertiaryContainer, colors.onTertiaryContainer, null,
        )
        MailBannerUi.SenderKeyMismatch -> Spec(
            VelinIcons.Key, stringResource(R.string.banner_sender_key_mismatch), colors.errorContainer, colors.onErrorContainer, null,
        )
        MailBannerUi.DeprecatedSenderKey -> Spec(
            VelinIcons.Key, stringResource(R.string.banner_deprecated_key), colors.tertiaryContainer, colors.onTertiaryContainer, null,
        )
        MailBannerUi.ExternalContentBlocked -> Spec(
            VelinIcons.Image, stringResource(R.string.banner_remote_blocked), colors.secondaryContainer, colors.onSecondaryContainer,
            stringResource(R.string.action_show) to ConversationEvent.ShowRemoteContent(messageId),
        )
        is MailBannerUi.ScheduledSend -> Spec(
            VelinIcons.ScheduleSend,
            stringResource(
                R.string.banner_scheduled,
                DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).format(banner.sendAt.atZone(ZoneId.systemDefault())),
            ),
            colors.secondaryContainer, colors.onSecondaryContainer,
            stringResource(R.string.action_cancel_send) to ConversationEvent.CancelScheduledSend(messageId),
        )
    }
    Surface(color = spec.container, contentColor = spec.content, shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(spec.icon), contentDescription = null)
            Text(spec.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            spec.action?.let { (label, event) ->
                TextButton(onClick = { onEvent(event) }) { Text(label, color = spec.content) }
            }
        }
    }
}

@Composable
private fun Attachments(message: MessageUi, onEvent: (ConversationEvent) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val count = message.attachments.size
    Column(modifier, verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        Text(
            text = pluralStringResource(R.plurals.reader_attachment_count, count, count),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        message.attachments.forEachIndexed { index, attachment ->
            val label = stringResource(R.string.reader_open_attachment, attachment.name)
            val type = fileTypeLabel(attachment)
            val size = Formatter.formatShortFileSize(context, attachment.sizeBytes)
            SegmentedListItem(
                onClick = { onEvent(ConversationEvent.OpenAttachment(message.id, attachment)) },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                shapes = ListItemDefaults.segmentedShapes(index, count),
                colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                supportingContent = { Text(if (type == null) size else "$type · $size") },
                leadingContent = {
                    Box(
                        Modifier
                            .size(40.dp)
                            .background(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.shapes.medium),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (type == null) {
                            Icon(painterResource(VelinIcons.AttachFile), null, Modifier.size(20.dp), MaterialTheme.colorScheme.onTertiaryContainer)
                        } else {
                            Text(
                                text = type,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                maxLines = 1,
                            )
                        }
                    }
                },
                trailingContent = {
                    FilledTonalIconButton(onClick = { onEvent(ConversationEvent.SaveAttachment(message.id, attachment)) }) {
                        Icon(painterResource(VelinIcons.Download), stringResource(R.string.reader_save_attachment, attachment.name), Modifier.size(20.dp))
                    }
                },
            ) {
                Text(attachment.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** The file extension in capitals, for example "PDF", when it is short enough for the type tile. */
private fun fileTypeLabel(attachment: AttachmentUi): String? =
    attachment.name.substringAfterLast('.', "").uppercase().takeIf { it.length in 1..4 && it.all(Char::isLetterOrDigit) }

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ReplyToolbar(
    messageId: String,
    canReplyAll: Boolean,
    showForward: Boolean,
    canArchive: Boolean,
    onEvent: (ConversationEvent) -> Unit,
    scrollBehavior: FloatingToolbarScrollBehavior?,
    modifier: Modifier = Modifier,
) {
    HorizontalFloatingToolbar(
        expanded = true,
        modifier = modifier,
        scrollBehavior = scrollBehavior,
        colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
    ) {
        Button(onClick = { onEvent(ConversationEvent.Reply(messageId)) }) {
            Icon(painterResource(VelinIcons.Reply), null, Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.action_reply))
        }
        Spacer(Modifier.width(4.dp))
        if (canReplyAll) {
            IconButton(onClick = { onEvent(ConversationEvent.ReplyAll(messageId)) }) {
                Icon(painterResource(VelinIcons.ReplyAll), stringResource(R.string.action_reply_all))
            }
        }
        if (showForward) {
            IconButton(onClick = { onEvent(ConversationEvent.Forward(messageId)) }) {
                Icon(painterResource(VelinIcons.Forward), stringResource(R.string.action_forward))
            }
        }
        VerticalDivider(
            modifier = Modifier.height(28.dp).padding(horizontal = 6.dp),
            color = LocalContentColor.current.copy(alpha = 0.3f),
        )
        if (canArchive) {
            IconButton(onClick = { onEvent(ConversationEvent.Archive) }) {
                Icon(painterResource(VelinIcons.Archive), stringResource(R.string.action_archive))
            }
        }
        IconButton(onClick = { onEvent(ConversationEvent.Trash) }) {
            Icon(painterResource(VelinIcons.Delete), stringResource(R.string.action_trash))
        }
    }
}

private val READING_WIDTH = 840.dp
private val NARROW_TOOLBAR_WIDTH = 360.dp
