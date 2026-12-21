package app.velin.feature.mail

import app.velin.core.domain.Account
import app.velin.core.domain.AccountId
import app.velin.core.domain.Address
import app.velin.core.domain.AttachmentId
import app.velin.core.domain.Conversation
import app.velin.core.domain.ConversationId
import app.velin.core.domain.Draft
import app.velin.core.domain.DraftId
import app.velin.core.domain.ElementId
import app.velin.core.domain.EntityId
import app.velin.core.domain.Folder
import app.velin.core.domain.FolderId
import app.velin.core.domain.FolderKind
import app.velin.core.domain.Label
import app.velin.core.domain.LabelId
import app.velin.core.domain.ListId
import app.velin.core.domain.MailId
import app.velin.core.domain.MailMessage
import app.velin.core.domain.MailPage
import app.velin.core.domain.MailRepository
import app.velin.core.domain.MailSummary
import app.velin.core.domain.MailboxRepository
import app.velin.core.domain.Outcome
import app.velin.core.domain.PageCursor
import app.velin.core.domain.Recipient
import app.velin.core.domain.ReplyType
import app.velin.core.domain.SenderAlias
import app.velin.core.domain.SyncState
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

internal fun eid(list: String, element: String) = EntityId(ListId(list), ElementId(element))

internal val testAccount = Account(AccountId(ElementId("u1")), Address("alex@tuta.com", "Alex"))

internal fun folder(id: String, kind: FolderKind, unread: Int = 0) = Folder(FolderId(eid("folders", id)), id, kind, unread)

internal fun label(id: String) = Label(LabelId(eid("labels", id)), id, null)

internal fun summary(id: String, unread: Boolean = false, labels: List<Label> = emptyList()) = MailSummary(
    id = MailId(eid("mails", id)),
    conversationId = ConversationId(eid("conv", id)),
    heading = listOf(Address("lena@tuta.com", "Lena")),
    subject = "Subject $id",
    receivedAt = Instant.parse("2026-11-08T10:00:00Z"),
    unread = unread,
    hasAttachments = false,
    confidential = true,
    replyType = ReplyType.None,
    labels = labels,
    conversationSize = 1,
)

internal class FakeMailbox(folders: List<Folder>) : MailboxRepository {
    val folders = MutableStateFlow(folders)
    val sync = MutableStateFlow<SyncState>(SyncState.Idle)
    override fun folders(account: AccountId): Flow<List<Folder>> = folders
    override fun labels(account: AccountId): Flow<List<Label>> = flowOf(emptyList())
    val senderList = MutableStateFlow(listOf(SenderAlias(Address("alex@tuta.com", "Alex"), enabled = true)))
    override fun senders(account: AccountId): Flow<List<SenderAlias>> = senderList
    override fun syncState(account: AccountId): Flow<SyncState> = sync
    var syncs = 0
    override suspend fun sync(account: AccountId): Outcome<Unit> { syncs++; return Outcome.Success(Unit) }
}

internal class FakeMailRepo : MailRepository {
    var signature = ""
    override suspend fun newMailText(account: AccountId): String = signature
    val pages = mutableMapOf<FolderId, MutableStateFlow<MailPage>>()
    val moves = mutableListOf<Pair<List<MailId>, FolderId>>()
    var moveResult: Outcome<Unit> = Outcome.Success(Unit)
    val consents = mutableListOf<MailId>()
    var inline: Outcome<app.velin.core.domain.InlineImage> = Outcome.Failed(app.velin.core.domain.Failure.Unsupported)
    override suspend fun allowExternalContent(account: AccountId, mailId: MailId): Outcome<Unit> {
        consents += mailId
        return Outcome.Success(Unit)
    }
    override suspend fun inlineImage(account: AccountId, id: AttachmentId): Outcome<app.velin.core.domain.InlineImage> = inline
    val conversation = MutableStateFlow<Outcome<Conversation>>(Outcome.Failed(app.velin.core.domain.Failure.Offline))

    override fun messages(account: AccountId, folder: FolderId): Flow<MailPage> =
        pages.getOrPut(folder) { MutableStateFlow(MailPage(emptyList(), null)) }
    override fun conversation(account: AccountId, id: ConversationId): Flow<Outcome<Conversation>> = conversation
    override suspend fun loadMore(account: AccountId, folder: FolderId, cursor: PageCursor): Outcome<Unit> = Outcome.Success(Unit)
    override suspend fun load(account: AccountId, id: MailId): Outcome<MailMessage> = Outcome.Failed(app.velin.core.domain.Failure.Unsupported)
    val unreadCalls = mutableListOf<Pair<List<MailId>, Boolean>>()
    override suspend fun setUnread(account: AccountId, ids: List<MailId>, unread: Boolean): Outcome<Unit> {
        unreadCalls += ids to unread
        return Outcome.Success(Unit)
    }
    override suspend fun move(account: AccountId, ids: List<MailId>, target: FolderId): Outcome<Unit> {
        moves += ids to target
        return moveResult
    }
    val reports = mutableListOf<Pair<List<MailId>, app.velin.core.domain.MailReportType>>()
    val phishingMarks = mutableListOf<MailId>()
    override suspend fun report(account: AccountId, ids: List<MailId>, type: app.velin.core.domain.MailReportType): Outcome<Unit> {
        reports += ids to type
        return Outcome.Success(Unit)
    }
    override suspend fun markPhishing(account: AccountId, id: MailId): Outcome<Unit> {
        phishingMarks += id
        return moveResult
    }
    val labelCalls = mutableListOf<Pair<Set<MailId>, Set<LabelId>>>()
    val deletes = mutableListOf<List<MailId>>()
    override suspend fun setLabels(account: AccountId, ids: List<MailId>, labels: List<LabelId>): Outcome<Unit> {
        labelCalls += ids.toSet() to labels.toSet()
        return Outcome.Success(Unit)
    }
    override suspend fun delete(account: AccountId, ids: List<MailId>): Outcome<Unit> {
        deletes += ids
        return Outcome.Success(Unit)
    }
    var storedDraft: Draft? = null
    val loadedDrafts = mutableListOf<MailId>()
    override suspend fun loadDraft(account: AccountId, id: MailId): Outcome<Draft> {
        loadedDrafts += id
        return storedDraft?.let { Outcome.Success(it) } ?: Outcome.Failed(app.velin.core.domain.Failure.Unsupported)
    }
    var response: Outcome<Draft> = Outcome.Failed(app.velin.core.domain.Failure.Unsupported)
    val responseCalls = mutableListOf<Pair<MailId, app.velin.core.domain.ResponseKind>>()
    override suspend fun prepareResponse(account: AccountId, previous: MailId, kind: app.velin.core.domain.ResponseKind) =
        response.also { responseCalls += previous to kind }
    var saveGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    val draftKeys = mutableMapOf<String, MailId>()
    override suspend fun draftForKey(account: AccountId, key: String): MailId? = draftKeys[key]
    var saveFailure: app.velin.core.domain.Failure? = null
    val savedDrafts = mutableListOf<Draft>()
    val sentDrafts = mutableListOf<DraftId>()
    private val responseDrafts = mutableSetOf<MailId>()
    private var nextFile = 0
    override suspend fun saveDraft(account: AccountId, draft: Draft): Outcome<app.velin.core.domain.SavedDraft> {
        savedDrafts += draft
        saveGate?.await()
        saveFailure?.let { return Outcome.Failed(it) }
        val id = draft.id ?: DraftId(MailId(eid("drafts", "d${savedDrafts.size}")))
        draft.localKey?.let { draftKeys[it] = id.value }
        if (draft.response != null) responseDrafts += id.value
        fun stored(name: String, mimeType: String, size: Long) =
            app.velin.core.domain.Attachment(app.velin.core.domain.AttachmentId(eid("files", "f${nextFile++}")), name, mimeType, size)
        val kept = if (draft.id == null && draft.response?.kind == app.velin.core.domain.ResponseKind.Forward) {
            draft.attachments.map { stored(it.name, it.mimeType, it.sizeBytes) }
        } else draft.attachments
        return Outcome.Success(app.velin.core.domain.SavedDraft(id,
            kept + draft.newAttachments.map { stored(it.name, it.mimeType, it.bytes.size.toLong()) }))
    }
    /** Null sends succeed with a receipt for the sent draft. */
    var sendOutcome: Outcome<app.velin.core.domain.SendReceipt>? = null
    val sendOptions = mutableListOf<app.velin.core.domain.SendOptions>()
    val cancelled = mutableListOf<Pair<MailId, app.velin.core.domain.EntityId?>>()
    override suspend fun cancelSend(account: AccountId, mail: MailId, sendJob: app.velin.core.domain.EntityId?): Outcome<Unit> {
        cancelled += mail to sendJob
        return cancelOutcome
    }
    var cancelOutcome: Outcome<Unit> = Outcome.Success(Unit)
    val responded = mutableListOf<MailId>()
    /** Every mark, also for mail that answers nothing. */
    val markCalls = mutableListOf<MailId>()
    var respondGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    override suspend fun markResponded(account: AccountId, sent: MailId): Outcome<Unit> {
        respondGate?.await()
        markCalls += sent
        if (sent in responseDrafts) responded += sent
        return Outcome.Success(Unit)
    }
    override suspend fun sendDraft(account: AccountId, id: DraftId, options: app.velin.core.domain.SendOptions): Outcome<app.velin.core.domain.SendReceipt> {
        sentDrafts += id
        sendOptions += options
        return sendOutcome ?: Outcome.Success(app.velin.core.domain.SendReceipt(id.value))
    }
    var fingerprint: Outcome<String> = Outcome.Success("ab".repeat(32))
    val verifications = mutableListOf<Pair<String, String>>()
    var verifyOutcome: Outcome<Unit> = Outcome.Success(Unit)
    val untrusted = mutableListOf<String>()
    override suspend fun recipientFingerprint(account: AccountId, address: String): Outcome<String> = fingerprint
    override suspend fun verifyRecipient(account: AccountId, address: String, fingerprint: String): Outcome<Unit> =
        verifyOutcome.also { verifications += address to fingerprint }
    override suspend fun untrustRecipient(account: AccountId, address: String): Outcome<Unit> =
        Outcome.Success(Unit).also { untrusted += address }
    /** Lookup results by lowercase address; others fail as unsupported, like the interface default. */
    val resolved = mutableMapOf<String, Recipient>()
    override suspend fun resolveRecipient(account: AccountId, address: String): Outcome<Recipient> =
        resolved[address.lowercase()]?.let { Outcome.Success(it) } ?: Outcome.Failed(app.velin.core.domain.Failure.Unsupported)
    var download: Outcome<File> = Outcome.Failed(app.velin.core.domain.Failure.Unsupported)
    val downloads = mutableListOf<AttachmentId>()
    override suspend fun downloadAttachment(account: AccountId, id: AttachmentId): Outcome<File> = download.also { downloads += id }
    val searches = mutableListOf<String>()
    var searchResult: (String) -> Outcome<List<MailSummary>> = { Outcome.Success(emptyList()) }
    val coverage = MutableStateFlow(app.velin.core.domain.SearchCoverage(0, null, 0))
    var olderResult: Outcome<Unit> = Outcome.Success(Unit)
    var olderCalls = 0
    override fun search(account: AccountId, query: String): Flow<Outcome<List<MailSummary>>> {
        searches += query
        return flowOf(searchResult(query))
    }
    override fun searchCoverage(account: AccountId): Flow<app.velin.core.domain.SearchCoverage> = coverage
    override suspend fun loadOlderMail(account: AccountId): Outcome<Unit> { olderCalls++; return olderResult }
    override fun suggestRecipients(account: AccountId, query: String): Flow<List<Recipient>> = flowOf(emptyList())
}
