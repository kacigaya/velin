package app.velin.feature.mail.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.velin.core.domain.Account
import app.velin.core.domain.Failure
import app.velin.core.domain.MailRepository
import app.velin.core.domain.MailSummary
import app.velin.core.domain.Outcome
import app.velin.feature.mail.model.toUi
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
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SearchEffect {
    data class OpenConversation(val conversationId: String) : SearchEffect
    data object Close : SearchEffect
    data class LoadOlderFailed(val failure: Failure) : SearchEffect
}

private sealed interface SearchRun {
    data object Idle : SearchRun
    data object Running : SearchRun
    data class Done(val outcome: Outcome<List<MailSummary>>) : SearchRun
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class SearchViewModel(
    private val account: Account,
    private val mail: MailRepository,
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    private val query = savedState.getStateFlow(QUERY_KEY, "")
    private val openMailId = MutableStateFlow<String?>(null)
    private val loadingOlder = MutableStateFlow(false)
    private val effectChannel = Channel<SearchEffect>(Channel.BUFFERED)
    val effects: Flow<SearchEffect> = effectChannel.receiveAsFlow()

    private val run = query.map { it.trim() }.distinctUntilChanged().debounce { if (it.isEmpty()) 0L else DEBOUNCE_MS }.flatMapLatest { text ->
        if (text.isEmpty()) flowOf(SearchRun.Idle)
        else mail.search(account.id, text).map<Outcome<List<MailSummary>>, SearchRun> { SearchRun.Done(it) }.onStart { emit(SearchRun.Running) }
    }.onStart { emit(SearchRun.Idle) }

    private val coverage = mail.searchCoverage(account.id).map { SearchCoverageUi(it.mails, it.completeSince, it.foldersNotLoaded) }

    val state: StateFlow<SearchUiState> = combine(query, run, coverage, loadingOlder, openMailId) { text, current, covered, older, open ->
        val done = (current as? SearchRun.Done)?.outcome
        SearchUiState(
            query = text,
            results = ((done as? Outcome.Success)?.value.orEmpty()).map { it.toUi() }.toImmutableList(),
            searching = current == SearchRun.Running || text.isNotBlank() && current == SearchRun.Idle,
            failed = done is Outcome.Failed,
            coverage = covered,
            loadingOlder = older,
            openMailId = open,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SearchUiState())

    fun onEvent(event: SearchEvent) {
        when (event) {
            is SearchEvent.QueryChanged -> savedState[QUERY_KEY] = event.query
            is SearchEvent.Open -> {
                openMailId.value = event.mail.id
                effectChannel.trySend(SearchEffect.OpenConversation(event.mail.conversationId))
            }
            SearchEvent.LoadOlder -> if (loadingOlder.compareAndSet(expect = false, update = true)) viewModelScope.launch {
                try {
                    val outcome = mail.loadOlderMail(account.id)
                    if (outcome is Outcome.Failed) effectChannel.trySend(SearchEffect.LoadOlderFailed(outcome.failure))
                } finally {
                    loadingOlder.value = false
                }
            }
            SearchEvent.Close -> effectChannel.trySend(SearchEffect.Close)
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        const val DEBOUNCE_MS = 250L
        const val QUERY_KEY = "query"
    }
}
