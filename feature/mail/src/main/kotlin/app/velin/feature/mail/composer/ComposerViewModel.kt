package app.velin.feature.mail.composer

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.velin.core.domain.Account
import app.velin.core.domain.Address
import app.velin.core.domain.Attachment
import app.velin.core.domain.Draft
import app.velin.core.domain.DraftId
import app.velin.core.domain.DraftResponse
import app.velin.core.domain.Failure
import app.velin.core.domain.FolderKind
import app.velin.core.domain.MAX_ATTACHMENTS_BYTES
import app.velin.core.domain.MailId
import app.velin.core.domain.MailRepository
import app.velin.core.domain.MailboxRepository
import app.velin.core.domain.NewAttachment
import app.velin.core.domain.Outcome
import app.velin.core.domain.Recipient
import app.velin.core.domain.RecipientKeyState
import app.velin.core.domain.RecipientResolutionReason
import app.velin.core.domain.RecipientType
import app.velin.core.domain.ResponseKind
import app.velin.core.domain.SavedDraft
import app.velin.core.domain.SendOptions
import app.velin.core.domain.SendReceipt
import app.velin.core.domain.SendBlockReason
import app.velin.core.domain.SenderAlias
import app.velin.feature.mail.model.AttachmentUi
import app.velin.feature.mail.model.RecipientUi
import app.velin.feature.mail.model.entityIdOf
import app.velin.feature.mail.model.toUi
import app.velin.feature.mail.model.toUiId
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface ComposerEffect {
    data object Close : ComposerEffect
    /** [undo] is set while the server holds the mail; undo then reopens [UndoSend.draftId]. */
    data class Sent(val undo: UndoSend? = null, val scheduled: Boolean = false) : ComposerEffect
    data class Failed(val failure: Failure) : ComposerEffect
    data object PickFiles : ComposerEffect
    data object AttachmentsTooLarge : ComposerEffect
}

private class PendingFile(val id: String, val file: NewAttachment)

private class WeakPasswordSend(val at: Instant?)

/** An undoable send at [sentAt]: cancel [receipt] to stop it, then reopen the draft [draftId] (UI id). See [UndoSends]. */
data class UndoSend(val receipt: SendReceipt, val draftId: String, val sentAt: Instant)

/**
 * Composer state and draft lifecycle. The draft autosaves [AUTOSAVE_DELAY_MS] after the last
 * change and is always updated in place once it exists. Sending saves first, then sends.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class ComposerViewModel(
    private val account: Account,
    private val mailbox: MailboxRepository,
    private val mail: MailRepository,
    /** UI id of an existing draft to edit; null starts a new mail. */
    draftToOpen: String? = null,
    /** UI id of the mail to reply to or forward with [responseKind]. Ignored when [draftToOpen] is set. */
    respondTo: String? = null,
    responseKind: ResponseKind = ResponseKind.Reply,
    /**
     * Keeps the draft id and a composer key across process death, so the composer reopens the saved draft.
     * The key finds a draft whose first save returned after the state was saved. Never holds mail content.
     */
    private val savedState: SavedStateHandle = SavedStateHandle(),
    private val clock: () -> Instant = Instant::now,
    private val zone: ZoneId = ZoneId.systemDefault(),
) : ViewModel() {
    val subject = TextFieldState()
    val body = TextFieldState()

    private val draftId = MutableStateFlow<DraftId?>(null)
    private val restoredKey = savedState.get<String>(LOCAL_KEY)
    private val localKey = restoredKey ?: UUID.randomUUID().toString().also { savedState[LOCAL_KEY] = it }
    private val sender = MutableStateFlow<SenderAlias?>(null)
    private val recipients = MutableStateFlow(
        mapOf(RecipientField.To to emptyList<Recipient>(), RecipientField.Cc to emptyList(), RecipientField.Bcc to emptyList()),
    )
    private val confidential = MutableStateFlow(true)
    /** HTML of a reopened draft; the backend keeps it when the plain text is unchanged. */
    private var originalHtml: String? = null
    private val attachments = MutableStateFlow(emptyList<Attachment>())
    private val pending = MutableStateFlow(emptyList<PendingFile>())
    private var nextPending = 0
    private val uploading = MutableStateFlow(false)
    private val fileEdits = MutableStateFlow(0)
    /** Set for a new reply or forward until its draft exists. */
    private var response: DraftResponse? = null
    /** False until the user changes the loaded content. */
    private var edited = false
    /** A new mail that starts with the signature closes without a draft until it is edited. */
    private var prefilled = false
    /** Lowercase addresses with a key lookup in flight. */
    private val resolving = MutableStateFlow(emptySet<String>())
    private val passwords = MutableStateFlow(emptyMap<String, String>())
    private val query = MutableStateFlow<String?>(null)
    private val sending = MutableStateFlow(false)
    private val schedule = MutableStateFlow<ScheduleUi?>(null)
    /** A send waiting for the user to accept weak passwords; holds its send time, if scheduled. */
    private val weakSend = MutableStateFlow<WeakPasswordSend?>(null)
    private val recipientKey = MutableStateFlow<RecipientKeyUi?>(null)
    /** Lowercase addresses whose fingerprint the user rejected. They block sending until removed. */
    private val rejected = MutableStateFlow(emptySet<String>())
    private val saveLock = Mutex()
    private val effectChannel = Channel<ComposerEffect>(Channel.BUFFERED)
    val effects: Flow<ComposerEffect> = effectChannel.receiveAsFlow()

    private val senders = mailbox.senders(account.id)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val suggestions = query.flatMapLatest { text ->
        if (text.isNullOrBlank()) emptyFlow() else mail.suggestRecipients(account.id, text)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val state: StateFlow<ComposerUiState> = combine(
        combine(senders, sender, ::Pair),
        combine(recipients, resolving, rejected, ::Triple),
        combine(confidential, passwords, combine(attachments, pending, uploading, ::Triple), ::Triple),
        suggestions,
        combine(sending, recipientKey, combine(schedule, weakSend, ::Pair), ::Triple),
    ) { (all, chosen), (fields, inFlight, rejectedKeys), (isConfidential, externalPasswords, files), suggested, (isSending, key, dialogs) ->
        val (scheduling, weak) = dialogs
        val (saved, picked, isUploading) = files
        val active = all.filter { it.enabled }
        val from = chosen ?: active.firstOrNull()
        val everyone = fields.values.flatten()
        val external = everyone.filter { it.type == RecipientType.External && !it.invalid }
        val passwordsComplete = !isConfidential || external.all { externalPasswords[it.address.address].orEmpty().isNotBlank() }
        ComposerUiState(
            senders = active.map { it.address.address }.toImmutableList(),
            sender = from?.address?.address.orEmpty(),
            senderNames = active.associate { it.address.address to it.address.name },
            to = fields.getValue(RecipientField.To).map { it.toUi(inFlight, rejectedKeys) }.toImmutableList(),
            cc = fields.getValue(RecipientField.Cc).map { it.toUi(inFlight, rejectedKeys) }.toImmutableList(),
            bcc = fields.getValue(RecipientField.Bcc).map { it.toUi(inFlight, rejectedKeys) }.toImmutableList(),
            suggestions = suggested.map { RecipientUi(it.address.name, it.address.address) }.toImmutableList(),
            attachments = (saved.map { it.toUi() } +
                picked.map { AttachmentUi(it.id, it.file.name, it.file.mimeType, it.file.bytes.size.toLong()) }).toImmutableList(),
            uploading = isUploading,
            confidential = isConfidential,
            externalPasswords = externalPasswords,
            sending = isSending,
            // A changed key blocks sending, as upstream does; the backend checks keys again on send.
            canSend = from != null && everyone.isNotEmpty() &&
                everyone.none { it.invalid || it.keyState == RecipientKeyState.Mismatch || it.address.address.lowercase() in rejectedKeys } &&
                inFlight.isEmpty() && passwordsComplete && !isSending,
            recipientKey = key,
            schedule = scheduling,
            confirmWeakPasswords = weak != null,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ComposerUiState())

    init {
        viewModelScope.launch {
            val open = (savedState.get<String>(DRAFT_KEY) ?: draftToOpen)?.let { MailId(entityIdOf(it)) }
                ?: restoredKey?.let { mail.draftForKey(account.id, it) }
            if (open != null) {
                when (val loaded = mail.loadDraft(account.id, open)) {
                    is Outcome.Success -> fill(loaded.value)
                    is Outcome.Failed -> effectChannel.send(ComposerEffect.Failed(loaded.failure))
                }
            } else if (respondTo != null) {
                val previous = MailId(entityIdOf(respondTo))
                when (val prepared = mail.prepareResponse(account.id, previous, responseKind)) {
                    is Outcome.Success -> {
                        response = DraftResponse(previous, responseKind)
                        fill(prepared.value, cursorAtStart = true)
                    }
                    is Outcome.Failed -> {
                        // An empty composer here would send a new mail outside the conversation.
                        effectChannel.send(ComposerEffect.Failed(prepared.failure))
                        effectChannel.send(ComposerEffect.Close)
                        return@launch
                    }
                }
            } else {
                val text = mail.newMailText(account.id)
                // Text typed while the signature loaded wins.
                if (text.isNotEmpty() && body.text.isEmpty()) {
                    prefilled = true
                    body.setTextAndPlaceCursorAtEnd(text)
                    body.edit { placeCursorBeforeCharAt(0) }
                    Snapshot.sendApplyNotifications()
                }
            }
            // The first emission is the loaded draft, so reopening never saves it unchanged.
            // Only addresses count: a finished key lookup is not an edit.
            combine(
                snapshotFlow { subject.text.toString() to body.text.toString() },
                recipients.map { fields -> fields.mapValues { (_, list) -> list.map { it.address } } }.distinctUntilChanged(),
                sender,
                combine(confidential, rejected, ::Pair),
                fileEdits,
            ) { _, _, _, _, _ -> Unit }
                .drop(1)
                .onEach { edited = true }
                .debounce(AUTOSAVE_DELAY_MS)
                .collect { if (!sending.value && hasContent()) save() }
        }
    }

    /** A response starts with the cursor above the quote. */
    private fun fill(draft: Draft, cursorAtStart: Boolean = false) {
        draftId.value = draft.id
        sender.value = draft.sender
        rejected.value = draft.rejectedRecipients.map { it.lowercase() }.toSet()
        recipients.value = mapOf(RecipientField.To to draft.to, RecipientField.Cc to draft.cc, RecipientField.Bcc to draft.bcc)
        confidential.value = draft.confidential
        originalHtml = draft.htmlBody
        attachments.value = draft.attachments
        subject.setTextAndPlaceCursorAtEnd(draft.subject)
        body.setTextAndPlaceCursorAtEnd(draft.plainText)
        if (cursorAtStart) body.edit { placeCursorBeforeCharAt(0) }
        Snapshot.sendApplyNotifications()
        // Saved drafts do not keep the recipient type, so look every address up again.
        (draft.to + draft.cc + draft.bcc).filterNot { it.invalid }.forEach { resolve(it.address.address) }
    }

    fun onEvent(event: ComposerEvent) {
        when (event) {
            ComposerEvent.Close -> viewModelScope.launch {
                // An untouched reply or forward closes without a draft.
                if (hasContent() && (edited || (response == null && !prefilled))) {
                    val saved = save()
                    if (saved is Outcome.Failed) {
                        report(saved)
                        return@launch
                    }
                }
                effectChannel.send(ComposerEffect.Close)
            }
            ComposerEvent.Send -> send()
            ComposerEvent.DiscardDraft -> discard()
            is ComposerEvent.SelectSender -> sender.value = senders.value.firstOrNull { it.address.address == event.address }
            is ComposerEvent.QueryRecipients -> query.value = event.query
            is ComposerEvent.AddRecipient -> addRecipient(event.field, event.recipient)
            is ComposerEvent.RemoveRecipient -> {
                recipients.update { fields ->
                    fields + (event.field to fields.getValue(event.field).filterNot { it.address.address == event.address })
                }
                if (recipient(event.address) == null) rejected.update { it - event.address.lowercase() }
                if (recipientKey.value?.address == event.address) recipientKey.value = null
            }
            is ComposerEvent.SetConfidential -> confidential.value = event.confidential
            is ComposerEvent.SetExternalPassword -> passwords.update { it + (event.address to event.password) }
            is ComposerEvent.OpenRecipientKey -> openKey(event.field, event.address)
            ComposerEvent.CloseRecipientKey -> recipientKey.value = null
            ComposerEvent.ConfirmRecipientKey -> confirmKey()
            ComposerEvent.RejectRecipientKey -> recipientKey.value?.let { key ->
                rejected.update { it + key.address.lowercase() }
                recipientKey.value = key.copy(rejected = true)
            }
            ComposerEvent.ResetRecipientKey -> resetKey()
            ComposerEvent.Attach -> effectChannel.trySend(ComposerEffect.PickFiles)
            is ComposerEvent.AddAttachments -> addAttachments(event.files)
            is ComposerEvent.RemoveAttachment -> removeAttachment(event.id)
            ComposerEvent.SendLater -> if (state.value.canSend) schedule.value = ScheduleUi(defaultSendAt().toEpochMilli())
            is ComposerEvent.ScheduleSend -> scheduleSend(event.at)
            ComposerEvent.CancelSchedule -> schedule.value = null
            ComposerEvent.ConfirmWeakPasswords -> weakSend.value?.let {
                weakSend.value = null
                send(it.at, weakAccepted = true)
            }
            ComposerEvent.CancelWeakPasswords -> weakSend.value = null
            ComposerEvent.Background -> viewModelScope.launch { if (edited && !sending.value && hasContent()) report(save()) }
        }
    }

    private fun addAttachments(files: List<NewAttachment>) {
        if (files.isEmpty() || sending.value) return
        val total = attachments.value.sumOf { it.sizeBytes } + pending.value.sumOf { it.file.bytes.size.toLong() } +
            files.sumOf { it.bytes.size.toLong() }
        if (total > MAX_ATTACHMENTS_BYTES) {
            effectChannel.trySend(ComposerEffect.AttachmentsTooLarge)
            return
        }
        pending.update { current -> current + files.map { PendingFile("$PENDING_PREFIX${nextPending++}", it) } }
        fileEdits.update { it + 1 }
    }

    private fun removeAttachment(id: String) {
        if (uploading.value || sending.value) return
        if (id.startsWith(PENDING_PREFIX)) pending.update { current -> current.filterNot { it.id == id } }
        else attachments.update { current -> current.filterNot { it.toUi().id == id } }
        fileEdits.update { it + 1 }
    }

    private fun addRecipient(field: RecipientField, recipient: RecipientUi) {
        val address = recipient.address.trim()
        if (address.isEmpty()) return
        recipients.update { fields ->
            if (fields.values.flatten().any { it.address.address.equals(address, ignoreCase = true) }) return@update fields
            val added = Recipient(Address(address, recipient.name), RecipientType.Unknown, invalid = !isValidAddress(address))
            fields + (field to fields.getValue(field) + added)
        }
        query.value = null
        if (isValidAddress(address)) resolve(address)
    }

    /** Looks up whether [address] is a Tuta address and the state of its key. */
    private fun resolve(address: String) {
        if (address.lowercase() in resolving.value) return
        viewModelScope.launch { lookup(address) }
    }

    /** Returns the key state after the lookup, or null when it failed. */
    private suspend fun lookup(address: String): RecipientKeyState? {
        val key = address.lowercase()
        resolving.update { it + key }
        try {
            when (val outcome = mail.resolveRecipient(account.id, address)) {
                is Outcome.Success -> {
                    updateRecipient(address) { it.copy(type = outcome.value.type, keyState = outcome.value.keyState) }
                    return outcome.value.keyState
                }
                is Outcome.Failed -> {
                    val failure = outcome.failure
                    if (failure is Failure.RecipientResolution && failure.reason == RecipientResolutionReason.InvalidAddress) {
                        updateRecipient(address) { it.copy(invalid = true) }
                    } else if (failure !is Failure.Unsupported) {
                        // The type stays unknown; send resolves again and reports what blocks it.
                        effectChannel.send(ComposerEffect.Failed(failure))
                    }
                    return null
                }
            }
        } finally {
            resolving.update { it - key }
        }
    }

    private fun recipient(address: String) =
        recipients.value.values.flatten().firstOrNull { it.address.address.equals(address, ignoreCase = true) }

    private fun openKey(field: RecipientField, address: String) {
        val trust = recipient(address)?.toTrust() ?: return
        if (address.lowercase() in rejected.value) {
            recipientKey.value = RecipientKeyUi(field, address, trust, rejected = true)
            return
        }
        recipientKey.value = RecipientKeyUi(field, address, trust)
        if (trust == KeyTrustUi.FirstUse || trust == KeyTrustUi.Verified) loadFingerprint(address)
    }

    private fun loadFingerprint(address: String) = viewModelScope.launch {
        val outcome = mail.recipientFingerprint(account.id, address)
        recipientKey.update { key ->
            if (key?.address != address) key
            else when (outcome) {
                is Outcome.Success -> key.copy(fingerprint = outcome.value, failed = false)
                is Outcome.Failed -> key.copy(failed = true)
            }
        }
    }

    /** Pins the shown fingerprint as checked by hand. The backend refuses it if the key changed meanwhile. */
    private fun confirmKey() {
        val key = recipientKey.value ?: return
        val fingerprint = key.fingerprint ?: return
        if (key.busy) return
        recipientKey.value = key.copy(busy = true, failed = false)
        viewModelScope.launch {
            val outcome = mail.verifyRecipient(account.id, key.address, fingerprint)
            val state = lookup(key.address)
            recipientKey.update { current ->
                if (current?.address != key.address) current
                else current.copy(busy = false, failed = outcome is Outcome.Failed,
                    trust = state?.toTrust() ?: current.trust)
            }
        }
    }

    /**
     * Drops a changed pinned identity, then trusts the current key on first use. Only offered for a changed key:
     * on a checked key it would silently accept whatever key the server sends now.
     */
    private fun resetKey() {
        val key = recipientKey.value ?: return
        if (key.busy || key.trust != KeyTrustUi.Changed) return
        recipientKey.value = key.copy(busy = true, failed = false)
        viewModelScope.launch {
            val outcome = mail.untrustRecipient(account.id, key.address)
            val state = if (outcome is Outcome.Success) lookup(key.address) else null
            val trust = state?.toTrust()
            recipientKey.update { current ->
                if (current?.address != key.address) current
                else current.copy(busy = false, failed = trust == null, trust = trust ?: current.trust, fingerprint = null, rejected = false)
            }
            if (trust == KeyTrustUi.FirstUse || trust == KeyTrustUi.Verified) loadFingerprint(key.address)
        }
    }

    private fun updateRecipient(address: String, change: (Recipient) -> Recipient) = recipients.update { fields ->
        fields.mapValues { (_, list) -> list.map { if (it.address.address.equals(address, ignoreCase = true)) change(it) else it } }
    }

    /** SendMailModel.ts:910: tomorrow at 08:00. */
    private fun defaultSendAt(): Instant = clock().atZone(zone).toLocalDate().plusDays(1).atTime(LocalTime.of(8, 0)).atZone(zone).toInstant()

    /** SendMailModel.ts:944: at least 2 minutes and at most 31 days ahead. The server checks again. */
    private fun scheduleSend(at: Instant) {
        val current = schedule.value ?: return
        val now = clock()
        val error = when {
            at < now + Duration.ofMinutes(SEND_LATER_MIN_MINUTES) -> ScheduleError.TooSoon
            at > now + Duration.ofDays(SEND_LATER_MAX_DAYS) -> ScheduleError.TooLate
            else -> null
        }
        if (error != null) {
            schedule.value = current.copy(error = error)
            return
        }
        schedule.value = null
        send(at)
    }

    private fun send(sendAt: Instant? = null, weakAccepted: Boolean = false) {
        if (!state.value.canSend || sending.value || rejected.value.isNotEmpty()) return
        if (!weakAccepted && hasInsecurePasswords()) {
            weakSend.value = WeakPasswordSend(sendAt)
            return
        }
        sending.value = true
        viewModelScope.launch {
            val saved = save()
            if (rejected.value.isNotEmpty()) {
                // A fingerprint can be rejected while the network save is in flight.
                save()
                sending.value = false
                return@launch
            }
            // Passwords go only to this send; they are never saved with the draft.
            val options = SendOptions(passwords.value.filterValues { it.isNotBlank() }, sendAt, allowUndo = true)
            val outcome = if (saved is Outcome.Success) mail.sendDraft(account.id, saved.value.id, options) else saved.toReceiptOutcome()
            when (outcome) {
                is Outcome.Success -> {
                    val receipt = outcome.value
                    // Best effort, like the automatic mark-read: the mail is already sent. Sending stays on until the
                    // composer closes, so the sent draft cannot be sent again meanwhile. An undoable send marks the
                    // previous mail only after the undo time, as upstream does.
                    if (receipt.sendJob == null) mail.markResponded(account.id, receipt.mail)
                    savedState.remove<String>(DRAFT_KEY)
                    val undo = receipt.takeIf { it.sendJob != null }?.let { UndoSend(it, it.mail.value.toUiId(), clock()) }
                    effectChannel.send(ComposerEffect.Sent(undo, scheduled = sendAt != null))
                    effectChannel.send(ComposerEffect.Close)
                }
                is Outcome.Failed -> {
                    sending.value = false
                    (outcome.failure as? Failure.SendBlocked)?.let(::markBlocked)
                    effectChannel.send(ComposerEffect.Failed(outcome.failure))
                }
            }
        }
    }

    /**
     * SendMailModel.ts hasInsecurePasswords: a password of confidential external mail is weaker than
     * [PASSWORD_MIN_SECURE_VALUE]. The user's own addresses and the recipient's address and name count as bad strings.
     */
    private fun hasInsecurePasswords(): Boolean {
        if (!confidential.value) return false
        val own = senders.value.filter { it.enabled }.map { it.address.address } + account.address.address
        return recipients.value.values.flatten().filter { it.type == RecipientType.External && !it.invalid }.any { recipient ->
            val password = passwords.value[recipient.address.address].orEmpty()
            password.isNotEmpty() &&
                passwordStrength(password, own + recipient.address.address + recipient.address.name) < PASSWORD_MIN_SECURE_VALUE
        }
    }

    /** Marks the recipients the server refused. Indices count To, then Cc, then Bcc. */
    private fun markBlocked(blocked: Failure.SendBlocked) {
        val fields = recipients.value
        val ordered = RecipientField.entries.flatMap { field -> fields.getValue(field) }
        blocked.recipientIndices.mapNotNull { ordered.getOrNull(it)?.address?.address }.forEach { address ->
            updateRecipient(address) {
                when (blocked.reason) {
                    SendBlockReason.KeyMismatch -> it.copy(keyState = RecipientKeyState.Mismatch)
                    SendBlockReason.RecipientNotFound -> it.copy(invalid = true)
                    SendBlockReason.PasswordMissing, SendBlockReason.SharedMailbox -> it
                }
            }
        }
    }

    /** Moves an existing draft to Trash (reversible) and closes; an unsaved draft just closes. */
    private fun discard() {
        viewModelScope.launch {
            val id = saveLock.withLock { draftId.value }
            if (id != null) {
                val trash = mailbox.folders(account.id).first().firstOrNull { it.kind == FolderKind.Trash }
                if (trash != null) report(mail.move(account.id, listOf(id.value), trash.id))
            }
            effectChannel.send(ComposerEffect.Close)
        }
    }

    /** Creates the draft once, then updates the same draft. Serialized so saves never race. */
    private suspend fun save(): Outcome<SavedDraft> = saveLock.withLock {
        val from = sender.value ?: senders.value.firstOrNull { it.enabled }
            ?: return@withLock Outcome.Failed(Failure.Unsupported)
        val fields = recipients.value
        val files = pending.value
        val kept = attachments.value
        val upload = files.isNotEmpty() || (draftId.value == null && response?.kind == ResponseKind.Forward && kept.isNotEmpty())
        val draft = Draft(
            id = draftId.value,
            sender = from,
            to = fields.getValue(RecipientField.To),
            cc = fields.getValue(RecipientField.Cc),
            bcc = fields.getValue(RecipientField.Bcc),
            subject = subject.text.toString(),
            plainText = body.text.toString(),
            // SendMailModel.ts:897: mail without external recipients is always confidential.
            confidential = confidential.value || fields.values.flatten().none { it.type == RecipientType.External },
            attachments = kept,
            scheduledSendAt = null,
            htmlBody = originalHtml,
            response = response,
            rejectedRecipients = rejected.value,
            newAttachments = files.map { it.file },
            localKey = localKey,
        )
        uploading.value = upload
        val outcome = try { mail.saveDraft(account.id, draft) } finally { uploading.value = false }
        val persistence = (outcome as? Outcome.Failed)?.failure as? Failure.DraftPersistence
        persistence?.let {
            draftId.value = it.id
            savedState[DRAFT_KEY] = it.id.value.value.toUiId()
            response = null
        }
        val saved = (outcome as? Outcome.Success)?.value ?: persistence?.saved
        if (saved != null) {
            draftId.value = saved.id
            savedState[DRAFT_KEY] = saved.id.value.value.toUiId()
            response = null
            if (upload) {
                attachments.value = saved.attachments
                pending.update { current -> current - files.toSet() }
            }
        }
        outcome
    }

    private fun hasContent(): Boolean =
        subject.text.isNotBlank() || body.text.isNotBlank() || recipients.value.values.any { it.isNotEmpty() } ||
            attachments.value.isNotEmpty() || pending.value.isNotEmpty()

    private fun report(outcome: Outcome<*>) {
        if (outcome is Outcome.Failed) effectChannel.trySend(ComposerEffect.Failed(outcome.failure))
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val AUTOSAVE_DELAY_MS = 2_000L
        const val PENDING_PREFIX = "new:"
        const val DRAFT_KEY = "draftId"
        const val LOCAL_KEY = "composerKey"
        const val SEND_LATER_MIN_MINUTES = 2L
        const val SEND_LATER_MAX_DAYS = 31L
    }
}

private fun Recipient.toTrust(): KeyTrustUi? = if (type != RecipientType.Internal) null else keyState.toTrust()

private fun RecipientKeyState.toTrust(): KeyTrustUi? = when (this) {
    RecipientKeyState.VerifiedTofu -> KeyTrustUi.FirstUse
    RecipientKeyState.VerifiedManual -> KeyTrustUi.Verified
    RecipientKeyState.Mismatch -> KeyTrustUi.Changed
    RecipientKeyState.NoEntry -> KeyTrustUi.NoKey
    RecipientKeyState.TrustStoreUnsupported -> KeyTrustUi.Unsupported
    RecipientKeyState.Unresolved -> null
}

private fun Recipient.toUi(inFlight: Set<String>, rejected: Set<String>) = ComposerRecipientUi(
    recipient = RecipientUi(address.name, address.address),
    external = type == RecipientType.External,
    internal = type == RecipientType.Internal,
    invalid = invalid,
    resolving = address.address.lowercase() in inFlight,
    keyChanged = keyState == RecipientKeyState.Mismatch,
    keyRejected = address.address.lowercase() in rejected,
    trust = toTrust(),
)

private fun Outcome<SavedDraft>.toReceiptOutcome(): Outcome<SendReceipt> = when (this) {
    is Outcome.Success -> Outcome.Success(SendReceipt(value.id.value))
    is Outcome.Failed -> this
}

/**
 * Basic shape check only: one @, a non-empty local part and a dotted domain without spaces.
 * The server decides whether the address exists.
 */
internal fun isValidAddress(address: String): Boolean {
    val at = address.lastIndexOf('@')
    if (at <= 0 || at == address.length - 1 || address.any { it.isWhitespace() }) return false
    val domain = address.substring(at + 1)
    return '.' in domain && !domain.startsWith('.') && !domain.endsWith('.') && address.count { it == '@' } == 1
}
