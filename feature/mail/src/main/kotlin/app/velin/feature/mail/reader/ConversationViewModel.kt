package app.velin.feature.mail.reader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.velin.core.domain.Account
import app.velin.core.domain.AttachmentId
import app.velin.core.domain.ConversationId
import app.velin.core.domain.Failure
import app.velin.core.domain.FolderKind
import app.velin.core.domain.MailId
import app.velin.core.domain.MailReportType
import app.velin.core.domain.MailRepository
import app.velin.core.domain.MailboxRepository
import app.velin.core.domain.Outcome
import app.velin.feature.mail.model.FolderUi
import app.velin.feature.mail.model.entityIdOf
import app.velin.feature.mail.model.toUi
import app.velin.feature.mail.model.toUiId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

sealed interface ConversationEffect {
    data object Close : ConversationEffect
    data class Reply(val messageId: String, val all: Boolean) : ConversationEffect
    data class Forward(val messageId: String) : ConversationEffect
    data class EditDraft(val messageId: String) : ConversationEffect
    data class OpenLink(val uri: android.net.Uri) : ConversationEffect
    /** A downloaded attachment. [mimeType] comes from the sender; the app checks it before use. */
    data class OpenAttachment(val file: java.io.File, val mimeType: String) : ConversationEffect
    /** The host asks where to save the downloaded [file], then copies it there. */
    data class SaveAttachment(val file: java.io.File, val name: String) : ConversationEffect
    data object PickFolder : ConversationEffect
    data object PickLabels : ConversationEffect
    data class ActionFailed(val failure: Failure) : ConversationEffect
    /** A move to Spam can also report the mails to Tuta; the host asks, then calls [ConversationViewModel.moveToSpam]. */
    data object ConfirmSpamReport : ConversationEffect
    /** The host asks, then calls [ConversationViewModel.reportPhishing]. */
    data object ConfirmPhishingReport : ConversationEffect
}

class ConversationViewModel(
    private val account: Account,
    conversationUiId: String,
    private val mailbox: MailboxRepository,
    private val mail: MailRepository,
) : ViewModel() {
    private val conversationId = ConversationId(entityIdOf(conversationUiId))
    private val remoteAllowed = MutableStateFlow(emptySet<String>())
    private val effectChannel = Channel<ConversationEffect>(Channel.BUFFERED)
    val effects: Flow<ConversationEffect> = effectChannel.receiveAsFlow()

    // Only read through .value by the actions, so it must not wait for a subscriber.
    private val folders = mailbox.folders(account.id)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val state: StateFlow<ConversationUiState> = combine(mail.conversation(account.id, conversationId), remoteAllowed) { outcome, allowed ->
        when (outcome) {
            is Outcome.Success -> ConversationUiState.Loaded(outcome.value.toUi(), allowed)
            is Outcome.Failed -> when (val failure = outcome.failure) {
                is Failure.Unsupported -> ConversationUiState.Unsupported
                is Failure.Protocol -> if (failure.status == 404) ConversationUiState.NotFound else ConversationUiState.Failed
                else -> ConversationUiState.Failed
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ConversationUiState.Loading)

    /** Messages already marked read here, so a refreshed conversation does not mark them again. */
    private val markedRead = mutableSetOf<MailId>()

    init {
        // Opening a conversation reads it: unread messages start expanded, and upstream marks a
        // message read when it expands (MailViewerViewModel.expandMail). Drafts have no read state.
        viewModelScope.launch {
            mail.conversation(account.id, conversationId).collect { outcome ->
                val messages = (outcome as? Outcome.Success)?.value?.messages ?: return@collect
                val unread = messages.filter { it.unread && !it.isDraft && it.id !in markedRead }.map { it.id }
                if (unread.isEmpty()) return@collect
                markedRead += unread
                // Best effort, like upstream: an automatic mark is not worth an error message.
                mail.setUnread(account.id, unread, false)
            }
        }
    }

    fun onEvent(event: ConversationEvent) {
        when (event) {
            ConversationEvent.Back -> effectChannel.trySend(ConversationEffect.Close)
            ConversationEvent.Archive -> moveAll(FolderKind.Archive, close = true)
            ConversationEvent.Trash -> moveAll(FolderKind.Trash, close = true)
            ConversationEvent.ReportSpam -> effectChannel.trySend(ConversationEffect.ConfirmSpamReport)
            ConversationEvent.ReportPhishing -> if (phishingTarget() != null) effectChannel.trySend(ConversationEffect.ConfirmPhishingReport)
            ConversationEvent.MarkUnread -> act(close = true) { ids -> mail.setUnread(account.id, ids.takeLast(1), true) }
            ConversationEvent.Move -> effectChannel.trySend(ConversationEffect.PickFolder)
            ConversationEvent.Label -> effectChannel.trySend(ConversationEffect.PickLabels)
            is ConversationEvent.Reply -> effectChannel.trySend(ConversationEffect.Reply(event.messageId, all = false))
            is ConversationEvent.ReplyAll -> effectChannel.trySend(ConversationEffect.Reply(event.messageId, all = true))
            is ConversationEvent.Forward -> effectChannel.trySend(ConversationEffect.Forward(event.messageId))
            is ConversationEvent.EditDraft -> effectChannel.trySend(ConversationEffect.EditDraft(event.messageId))
            is ConversationEvent.OpenLink -> effectChannel.trySend(ConversationEffect.OpenLink(event.uri))
            is ConversationEvent.OpenAttachment -> viewModelScope.launch {
                when (val file = mail.downloadAttachment(account.id, AttachmentId(entityIdOf(event.attachment.id)))) {
                    is Outcome.Success -> effectChannel.send(ConversationEffect.OpenAttachment(file.value, event.attachment.mimeType))
                    is Outcome.Failed -> effectChannel.send(ConversationEffect.ActionFailed(file.failure))
                }
            }
            is ConversationEvent.SaveAttachment -> viewModelScope.launch {
                when (val file = mail.downloadAttachment(account.id, AttachmentId(entityIdOf(event.attachment.id)))) {
                    is Outcome.Success -> effectChannel.send(ConversationEffect.SaveAttachment(file.value, event.attachment.name))
                    is Outcome.Failed -> effectChannel.send(ConversationEffect.ActionFailed(file.failure))
                }
            }
            // Per message and per view. The data layer re-sends the body with remote images kept.
            is ConversationEvent.ShowRemoteContent -> viewModelScope.launch {
                val outcome = mail.allowExternalContent(account.id, MailId(entityIdOf(event.messageId)))
                if (outcome is Outcome.Success) remoteAllowed.update { it + event.messageId }
                report(outcome)
            }
            is ConversationEvent.RetryBody -> viewModelScope.launch {
                report(mail.load(account.id, MailId(entityIdOf(event.messageId))))
            }
            // MailViewerViewModel.ts:372: the server stops delivery and returns the mail to Drafts.
            is ConversationEvent.CancelScheduledSend -> viewModelScope.launch {
                val outcome = mail.cancelSend(account.id, MailId(entityIdOf(event.messageId)))
                report(outcome)
                if (outcome is Outcome.Success) {
                    mailbox.sync(account.id)
                    effectChannel.send(ConversationEffect.Close)
                }
            }
        }
    }

    /**
     * Blocking: the WebView calls this on its own background thread. Bounded so a slow
     * download cannot hold that thread forever.
     */
    fun loadAttachmentImage(attachmentUiId: String): InlineImageData? = runBlocking(Dispatchers.IO) {
        val outcome = withTimeoutOrNull(INLINE_IMAGE_TIMEOUT_MS) {
            mail.inlineImage(account.id, AttachmentId(entityIdOf(attachmentUiId)))
        }
        (outcome as? Outcome.Success)?.value?.let { InlineImageData(it.bytes, it.mimeType) }
    }

    /** Folders a move can target: all except the one shown from and the read-only Scheduled folder. */
    fun moveTargets(): List<FolderUi> {
        val shownIn = (state.value as? ConversationUiState.Loaded)?.conversation?.folderKind
        return folders.value
            .filter { it.kind != FolderKind.Scheduled }
            .sortedWith(compareBy({ it.kind == FolderKind.Custom }, { it.kind.ordinal }))
            .filter { it.kind == FolderKind.Custom || it.kind.toUi() != shownIn }
            .map { it.toUi() }
    }

    /** Moves every message of the conversation to a folder chosen in a picker, then closes. */
    fun moveToFolder(folderUiId: String) {
        val target = folders.value.firstOrNull { it.id.value.toUiId() == folderUiId } ?: return
        if (target.kind == FolderKind.Spam) {
            effectChannel.trySend(ConversationEffect.ConfirmSpamReport)
            return
        }
        act(close = true) { ids -> mail.move(account.id, ids, target.id) }
    }

    /**
     * Moves the conversation to Spam. With [sendReport] it also reports each mail to Tuta, which sends the mail's
     * session key (MailReportDialog.ts). Dismissing the question cancels the move.
     */
    fun moveToSpam(sendReport: Boolean) {
        val target = folders.value.firstOrNull { it.kind == FolderKind.Spam } ?: return
        act(close = true) { ids ->
            val moved = mail.move(account.id, ids, target.id)
            if (moved is Outcome.Success && sendReport) mail.report(account.id, ids, MailReportType.Spam) else moved
        }
    }

    /**
     * MailViewerViewModel.ts:631-639: marks the newest reportable mail as phishing, moves it to Spam and reports it.
     * There is no undo.
     */
    fun reportPhishing() {
        val target = phishingTarget() ?: return
        val spam = folders.value.firstOrNull { it.kind == FolderKind.Spam } ?: return
        val id = MailId(entityIdOf(target))
        viewModelScope.launch {
            val outcome = mail.markPhishing(account.id, id).then { mail.move(account.id, listOf(id), spam.id) }
                .then { mail.report(account.id, listOf(id), MailReportType.Phishing) }
            report(outcome)
            if (outcome is Outcome.Success) effectChannel.trySend(ConversationEffect.Close)
        }
    }

    private fun phishingTarget(): String? =
        (state.value as? ConversationUiState.Loaded)?.conversation?.messages?.lastOrNull { it.phishingReportable }?.id

    private fun moveAll(kind: FolderKind, close: Boolean) {
        val target = folders.value.firstOrNull { it.kind == kind } ?: return
        act(close) { ids -> mail.move(account.id, ids, target.id) }
    }

    private fun act(close: Boolean, action: suspend (List<MailId>) -> Outcome<Unit>) {
        val loaded = state.value as? ConversationUiState.Loaded ?: return
        val ids = loaded.conversation.messages.map { MailId(entityIdOf(it.id)) }
        viewModelScope.launch {
            val outcome = action(ids)
            report(outcome)
            if (close && outcome is Outcome.Success) effectChannel.trySend(ConversationEffect.Close)
        }
    }

    private fun report(outcome: Outcome<*>) {
        if (outcome is Outcome.Failed) effectChannel.trySend(ConversationEffect.ActionFailed(outcome.failure))
    }

    private inline fun Outcome<Unit>.then(next: () -> Outcome<Unit>): Outcome<Unit> = if (this is Outcome.Success) next() else this

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val INLINE_IMAGE_TIMEOUT_MS = 15_000L
    }
}
