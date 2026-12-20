package app.velin.feature.mail.mailbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.velin.core.domain.Account
import app.velin.core.domain.Failure
import app.velin.core.domain.Folder
import app.velin.core.domain.FolderId
import app.velin.core.domain.LabelId
import app.velin.core.domain.FolderKind as DomainFolderKind
import app.velin.core.domain.MailId
import app.velin.core.domain.MailPage
import app.velin.core.domain.MailReportType
import app.velin.core.domain.MailRepository
import app.velin.core.domain.MailboxRepository
import app.velin.core.domain.Outcome
import app.velin.core.domain.PageCursor
import app.velin.core.domain.SyncState
import app.velin.feature.mail.model.AccountUi
import app.velin.feature.mail.model.FolderKind
import app.velin.feature.mail.model.FolderUi
import app.velin.feature.mail.model.entityIdOf
import app.velin.feature.mail.model.toUi
import app.velin.feature.mail.model.toUiId
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One-off results the screen host handles: navigation, pickers and messages. */
sealed interface MailboxEffect {
    data class OpenConversation(val conversationId: String) : MailboxEffect
    data object OpenComposer : MailboxEffect
    data object OpenFolders : MailboxEffect
    data object OpenAccount : MailboxEffect
    data object OpenSearch : MailboxEffect
    data class PickFolder(val mailIds: Set<String>) : MailboxEffect
    data class PickLabels(val mailIds: Set<String>) : MailboxEffect
    data class ActionFailed(val failure: Failure) : MailboxEffect
    /**
     * Mails left the current folder; the host offers [MailboxViewModel.undoLastMove]. When the offer ends without
     * an undo, the host passes [report] to [MailboxViewModel.reportSpam] (MailGuiUtils.ts:323-350).
     */
    data class Moved(val count: Int, val target: FolderUi, val report: Set<String> = emptySet()) : MailboxEffect
    /** Trash or Spam: deleting is permanent, so the host asks before [MailboxViewModel.deleteForever]. */
    data class ConfirmDelete(val mailIds: Set<String>) : MailboxEffect
    /** A mail would end up with more labels than Tuta allows. */
    data object TooManyLabels : MailboxEffect
    /** A move to Spam can also report the mails to Tuta; the host asks, then calls [MailboxViewModel.moveToSpam]. */
    data class ConfirmSpamReport(val mailIds: Set<String>) : MailboxEffect
}

private data class SelectionState(
    val selected: Set<String>,
    val openMailId: String?,
    val refreshing: Boolean,
    val filters: MailFilters,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MailboxViewModel(
    private val account: Account,
    private val mailbox: MailboxRepository,
    private val mail: MailRepository,
) : ViewModel() {
    private val selectedFolderId = MutableStateFlow<FolderId?>(null)
    private val selection = MutableStateFlow(persistentSetOf<String>())
    private val openMailId = MutableStateFlow<String?>(null)
    private val refreshing = MutableStateFlow(false)
    private val filters = MutableStateFlow(MailFilters())
    private val effectChannel = Channel<MailboxEffect>(Channel.BUFFERED)
    val effects: Flow<MailboxEffect> = effectChannel.receiveAsFlow()

    private val folders = mailbox.folders(account.id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    /** The selected folder, or the inbox until the user picks one. */
    private val currentFolder = combine(folders, selectedFolderId) { all, selected ->
        all.firstOrNull { it.id == selected } ?: all.firstOrNull { it.kind == DomainFolderKind.Inbox }
    }

    // Shared so paging reads the same page the screen shows.
    private val page: StateFlow<Pair<FolderId, MailPage>?> = currentFolder
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) emptyFlow() else mail.messages(account.id, id).map { id to it } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val folderPane: StateFlow<FolderPaneState> = combine(folders, mailbox.labels(account.id), currentFolder) { all, labels, current ->
        FolderPaneState(
            account = accountUi,
            // Fixed order like other mail apps; the server returns system folders unordered.
            systemFolders = all.filter { it.kind != DomainFolderKind.Custom }.sortedBy { it.kind.ordinal }.map { it.toUi() }.toImmutableList(),
            customFolders = all.filter { it.kind == DomainFolderKind.Custom }.map { it.toUi() }.toImmutableList(),
            labels = labels.map { it.toUi() }.toImmutableList(),
            selectedId = current?.id?.value?.toUiId(),
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        FolderPaneState(accountUi, persistentListOf(), persistentListOf(), persistentListOf(), null),
    )

    val state: StateFlow<MailboxUiState> = combine(
        currentFolder,
        page,
        mailbox.syncState(account.id),
        combine(selection, openMailId, refreshing, filters, ::SelectionState),
    ) { folder, loadedPage, sync, (selected, open, isRefreshing, filter) ->
        val page = loadedPage?.takeIf { it.first == folder?.id }?.second
        val mails = page?.mails.orEmpty().map { it.toUi() }.filter(filter::matches).toImmutableList()
        MailboxUiState(
            filters = filter,
            account = accountUi,
            folder = folder?.toUi(),
            mails = mails,
            loading = page == null,
            refreshing = isRefreshing || sync is SyncState.Syncing,
            offline = sync is SyncState.Offline,
            canLoadMore = page?.next != null,
            // Drop ids that left the list, e.g. after a move from another device.
            selectedIds = selected.filter { id -> mails.any { it.id == id } }.toImmutableSet(),
            openMailId = open,
        )
    }.onEach(::fillFilteredList).stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MailboxUiState(account = accountUi))

    init {
        // Repositories load folders on sync; the first sync happens when the mailbox opens.
        viewModelScope.launch { report(mailbox.sync(account.id)) }
    }

    private var requestedCursor: PageCursor? = null
    private var filledPages = 0

    /**
     * Filters apply to loaded pages, so a filter that leaves few rows loads the next page. It stops when all unread
     * mail is loaded, and after [MAX_FILLED_PAGES] pages per filter change; scrolling loads the rest.
     */
    private fun fillFilteredList(ui: MailboxUiState) {
        val filters = ui.filters
        if (!filters.active || ui.loading || !ui.canLoadMore || ui.mails.size >= MIN_FILTERED_ROWS) return
        if (filters.unread && !filters.attachments && ui.mails.size >= (ui.folder?.unreadCount ?: 0)) return
        if (filledPages >= MAX_FILLED_PAGES) return
        val folderId = FolderId(entityIdOf(ui.folder?.id ?: return))
        val cursor = page.value?.takeIf { it.first == folderId }?.second?.next ?: return
        if (loadPage(folderId, cursor)) filledPages++
    }

    /** Loads the page at [cursor] unless that load already runs: the filter fill and scrolling can ask at once. */
    private fun loadPage(folderId: FolderId, cursor: PageCursor): Boolean {
        if (cursor == requestedCursor) return false
        requestedCursor = cursor
        viewModelScope.launch {
            try {
                report(mail.loadMore(account.id, folderId, cursor))
            } finally {
                if (requestedCursor == cursor) requestedCursor = null
            }
        }
        return true
    }

    private val accountUi get() = AccountUi(account.id.value.value, account.address.name, account.address.address)

    fun selectFolder(folderUiId: String) {
        selectedFolderId.value = FolderId(entityIdOf(folderUiId))
        selection.value = persistentSetOf()
        setFilters(MailFilters())
    }

    private fun setFilters(value: MailFilters) {
        filledPages = 0
        filters.value = value
    }

    fun onEvent(event: MailboxEvent) {
        when (event) {
            is MailboxEvent.Open -> {
                openMailId.value = event.mail.id
                effectChannel.trySend(MailboxEffect.OpenConversation(event.mail.conversationId))
            }
            is MailboxEvent.ToggleSelection -> selection.update { if (event.mailId in it) it.removing(event.mailId) else it.adding(event.mailId) }
            MailboxEvent.ClearSelection -> selection.value = persistentSetOf()
            MailboxEvent.Refresh -> viewModelScope.launch {
                if (!refreshing.compareAndSet(expect = false, update = true)) return@launch
                try {
                    report(mailbox.sync(account.id))
                } finally {
                    refreshing.value = false
                }
            }
            MailboxEvent.LoadMore -> viewModelScope.launch {
                val folder = state.value.folder ?: return@launch
                val folderId = FolderId(entityIdOf(folder.id))
                val cursor = page.value?.takeIf { it.first == folderId }?.second?.next ?: return@launch
                loadPage(folderId, cursor)
            }
            MailboxEvent.Compose -> effectChannel.trySend(MailboxEffect.OpenComposer)
            MailboxEvent.OpenFolders -> effectChannel.trySend(MailboxEffect.OpenFolders)
            MailboxEvent.OpenAccount -> effectChannel.trySend(MailboxEffect.OpenAccount)
            MailboxEvent.OpenSearch -> effectChannel.trySend(MailboxEffect.OpenSearch)
            MailboxEvent.ToggleUnreadFilter -> setFilters(filters.value.copy(unread = !filters.value.unread))
            MailboxEvent.ToggleAttachmentFilter -> setFilters(filters.value.copy(attachments = !filters.value.attachments))
            is MailboxEvent.Archive -> moveTo(event.mailIds, DomainFolderKind.Archive)
            is MailboxEvent.Trash -> if (inPermanentDeleteFolder()) {
                effectChannel.trySend(MailboxEffect.ConfirmDelete(event.mailIds))
            } else {
                moveTo(event.mailIds, DomainFolderKind.Trash)
            }
            is MailboxEvent.ReportSpam -> moveTo(event.mailIds, DomainFolderKind.Spam)
            is MailboxEvent.SetUnread -> act(event.mailIds) { mail.setUnread(account.id, it, event.unread) }
            is MailboxEvent.RestoreToInbox -> moveTo(event.mailIds, DomainFolderKind.Inbox)
            is MailboxEvent.Move -> effectChannel.trySend(MailboxEffect.PickFolder(event.mailIds))
            is MailboxEvent.Label -> effectChannel.trySend(MailboxEffect.PickLabels(event.mailIds))
        }
    }

    fun moveToFolder(mailIds: Set<String>, folderUiId: String) {
        val target = folders.value.firstOrNull { it.id.value.toUiId() == folderUiId } ?: return
        moveMails(mailIds, target)
    }

    /**
     * Folders a move can target: every folder except the one the mails are in and the read-only
     * Scheduled folder (upstream MailUtils.ts READ_ONLY_SYSTEM_FOLDERS).
     */
    fun moveTargets(): List<FolderUi> {
        val current = state.value.folder?.id
        return folders.value
            .filter { it.kind != DomainFolderKind.Scheduled }
            .sortedWith(compareBy({ it.kind == DomainFolderKind.Custom }, { it.kind.ordinal }))
            .map { it.toUi() }
            .filter { it.id != current }
    }

    /** Moves the mails of the last successful move back to the folder they came from. */
    fun undoLastMove() {
        val (ids, source) = lastMove ?: return
        lastMove = null
        viewModelScope.launch { report(mail.move(account.id, ids, source)) }
    }

    private var lastMove: Pair<List<MailId>, FolderId>? = null

    /** Deletes for good. Only offered in Trash and Spam (upstream isPermanentDeleteAllowedMailSetKind). */
    fun deleteForever(mailIds: Set<String>) {
        if (!inPermanentDeleteFolder()) return
        act(mailIds) { mail.delete(account.id, it) }
    }

    private fun inPermanentDeleteFolder(): Boolean =
        state.value.folder?.kind.let { it == FolderKind.Trash || it == FolderKind.Spam }

    /** Label states for the label sheet, from the labels the selected mails carry now. */
    fun labelChoices(mailIds: Set<String>): List<LabelChoice> {
        val selected = state.value.mails.filter { it.id in mailIds }.map { mail -> mail.labels.map { it.id }.toSet() }
        return labelChoices(folderPane.value.labels, selected)
    }

    /**
     * Applies label changes. Tuta replaces the whole label set per mail, so each mail gets its
     * current labels minus [removed] plus [added]; mails that end with the same set share a call.
     */
    fun applyLabels(mailIds: Set<String>, added: Set<String>, removed: Set<String>) {
        if (added.isEmpty() && removed.isEmpty()) return
        val finals = state.value.mails.filter { it.id in mailIds }
            .associate { mail -> mail.id to (mail.labels.map { it.id }.toSet() - removed + added) }
        if (finals.values.any { it.size > MAX_LABELS_PER_MAIL }) {
            effectChannel.trySend(MailboxEffect.TooManyLabels)
            return
        }
        selection.value = persistentSetOf()
        viewModelScope.launch {
            for ((labels, group) in finals.entries.groupBy({ it.value }, { it.key })) {
                val outcome = mail.setLabels(account.id, group.map { MailId(entityIdOf(it)) }, labels.map { LabelId(entityIdOf(it)) })
                report(outcome)
                if (outcome is Outcome.Failed) break
            }
        }
    }

    private fun moveTo(mailIds: Set<String>, kind: DomainFolderKind) {
        val target = folders.value.firstOrNull { it.kind == kind } ?: return
        moveMails(mailIds, target)
    }

    /**
     * Moves the mails to Spam. With [sendReport] it also reports each mail to Tuta, which sends the mail's session
     * key (MailReportDialog.ts). Dismissing the question cancels the move.
     */
    fun moveToSpam(mailIds: Set<String>, sendReport: Boolean) {
        val target = folders.value.firstOrNull { it.kind == DomainFolderKind.Spam } ?: return
        moveMails(mailIds, target, sendReport)
    }

    /** Reports mails the user agreed to report, once their move to Spam can no longer be undone. */
    fun reportSpam(mailIds: Set<String>) {
        if (mailIds.isEmpty()) return
        viewModelScope.launch { report(mail.report(account.id, mailIds.map { MailId(entityIdOf(it)) }, MailReportType.Spam)) }
    }

    /** [sendReport] is null until the user answered whether a move to Spam reports the mails. */
    private fun moveMails(mailIds: Set<String>, target: Folder, sendReport: Boolean? = null) {
        val source = state.value.folder?.let { FolderId(entityIdOf(it.id)) } ?: return
        if (mailIds.isEmpty() || source == target.id) return
        if (target.kind == DomainFolderKind.Spam && sendReport == null) {
            effectChannel.trySend(MailboxEffect.ConfirmSpamReport(mailIds))
            return
        }
        val ids = mailIds.map { MailId(entityIdOf(it)) }
        selection.value = persistentSetOf()
        viewModelScope.launch {
            val outcome = mail.move(account.id, ids, target.id)
            report(outcome)
            if (outcome is Outcome.Success) {
                lastMove = ids to source
                effectChannel.trySend(MailboxEffect.Moved(ids.size, target.toUi(), if (sendReport == true) mailIds else emptySet()))
            }
        }
    }

    private fun act(mailIds: Set<String>, action: suspend (List<MailId>) -> Outcome<Unit>) {
        if (mailIds.isEmpty()) return
        selection.value = persistentSetOf()
        viewModelScope.launch { report(action(mailIds.map { MailId(entityIdOf(it)) })) }
    }

    private fun report(outcome: Outcome<Unit>) {
        if (outcome is Outcome.Failed) effectChannel.trySend(MailboxEffect.ActionFailed(outcome.failure))
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L

        const val MIN_FILTERED_ROWS = 20
        const val MAX_FILLED_PAGES = 10

        // Upstream limit on labels per mail, enforced again by the repository.
        const val MAX_LABELS_PER_MAIL = 5
    }
}
