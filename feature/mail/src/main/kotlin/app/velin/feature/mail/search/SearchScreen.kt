package app.velin.feature.mail.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kit.ui.LoadingPane
import app.kit.ui.StatusMessage
import app.kit.ui.rememberTimeFormatter
import app.velin.core.designsystem.icon.VelinIcons
import app.velin.feature.mail.R
import app.velin.feature.mail.mailbox.MailRow
import app.velin.feature.mail.model.MailSummaryUi
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** [completeSince] null and no missing folder: every saved folder is complete. */
data class SearchCoverageUi(val mails: Int, val completeSince: Instant?, val foldersNotLoaded: Int) {
    val complete: Boolean get() = completeSince == null && foldersNotLoaded == 0
}

data class SearchUiState(
    val query: String = "",
    val results: ImmutableList<MailSummaryUi> = persistentListOf(),
    val searching: Boolean = false,
    val failed: Boolean = false,
    val coverage: SearchCoverageUi? = null,
    val loadingOlder: Boolean = false,
    /** Mail shown in the detail pane, highlighted when both panes are visible. */
    val openMailId: String? = null,
)

sealed interface SearchEvent {
    data class QueryChanged(val query: String) : SearchEvent
    data class Open(val mail: MailSummaryUi) : SearchEvent
    data object LoadOlder : SearchEvent
    data object Close : SearchEvent
}

/** Search over saved mail. Stateless: the caller owns [state] and handles every [SearchEvent]. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SearchScreen(
    state: SearchUiState,
    onEvent: (SearchEvent) -> Unit,
    modifier: Modifier = Modifier,
    highlightOpenMail: Boolean = false,
    focusOnStart: Boolean = true,
    snackbarHostState: SnackbarHostState? = null,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { if (focusOnStart && state.query.isEmpty()) focus.requestFocus() }
    Scaffold(
        modifier = modifier,
        snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)
                    .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onEvent(SearchEvent.Close) }) {
                    Icon(painterResource(VelinIcons.ArrowBack), stringResource(R.string.search_close))
                }
                Surface(
                    shape = SearchBarDefaults.inputFieldShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.weight(1f),
                ) {
                    SearchBarDefaults.InputField(
                        query = state.query,
                        onQueryChange = { onEvent(SearchEvent.QueryChanged(it)) },
                        onSearch = { keyboard?.hide() },
                        expanded = false,
                        onExpandedChange = {},
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        placeholder = { Text(stringResource(R.string.search_hint)) },
                        leadingIcon = { Icon(painterResource(VelinIcons.Search), contentDescription = null) },
                        trailingIcon = if (state.query.isEmpty()) null else {
                            {
                                IconButton(onClick = {
                                    onEvent(SearchEvent.QueryChanged(""))
                                    focus.requestFocus()
                                }) {
                                    Icon(painterResource(VelinIcons.Close), stringResource(R.string.search_clear))
                                }
                            }
                        },
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            state.coverage?.let { Coverage(it, state.loadingOlder, onEvent) }
            Results(state, highlightOpenMail, onEvent)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Coverage(coverage: SearchCoverageUi, loading: Boolean, onEvent: (SearchEvent) -> Unit) {
    val text = when {
        coverage.complete -> pluralStringResource(R.plurals.search_coverage_all, coverage.mails, coverage.mails)
        coverage.foldersNotLoaded > 0 -> pluralStringResource(R.plurals.search_coverage_missing, coverage.mails, coverage.mails)
        else -> {
            val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
                .format(coverage.completeSince!!.atZone(ZoneId.systemDefault()))
            pluralStringResource(R.plurals.search_coverage_since, coverage.mails, coverage.mails, date)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (!coverage.complete) {
            if (loading) {
                val label = stringResource(R.string.search_loading_older)
                LoadingIndicator(Modifier.padding(horizontal = 12.dp).size(40.dp).semantics { contentDescription = label })
            } else {
                TextButton(onClick = { onEvent(SearchEvent.LoadOlder) }) { Text(stringResource(R.string.search_load_older)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Results(state: SearchUiState, highlightOpenMail: Boolean, onEvent: (SearchEvent) -> Unit) {
    val fill = Modifier.fillMaxSize()
    when {
        state.query.isBlank() -> StatusMessage(
            modifier = fill,
            icon = painterResource(VelinIcons.Search),
            title = stringResource(R.string.search_start_title),
            body = stringResource(R.string.search_start_body),
            iconShape = MaterialShapes.Cookie9Sided.toShape(),
        )
        state.failed -> StatusMessage(
            modifier = fill,
            icon = painterResource(VelinIcons.Error),
            title = stringResource(R.string.search_failed),
            iconShape = MaterialShapes.SoftBurst.toShape(),
        )
        state.results.isEmpty() && state.searching -> LoadingPane(stringResource(R.string.search_searching), fill)
        state.results.isEmpty() -> StatusMessage(
            modifier = fill.semantics { liveRegion = LiveRegionMode.Polite },
            icon = painterResource(VelinIcons.Search),
            title = stringResource(R.string.search_empty_title),
            body = stringResource(R.string.search_empty_body),
            iconShape = MaterialShapes.SoftBurst.toShape(),
        )
        else -> {
            val timeFormatter = rememberTimeFormatter()
            Text(
                text = pluralStringResource(R.plurals.search_results, state.results.size, state.results.size),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
            LazyColumn(fill, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp)) {
                itemsIndexed(state.results, key = { _, mail -> mail.id }, contentType = { _, _ -> "mail" }) { index, mail ->
                    MailRow(
                        mail = mail,
                        selected = highlightOpenMail && mail.id == state.openMailId,
                        selectionMode = false,
                        onClick = { onEvent(SearchEvent.Open(mail)) },
                        onLongClick = null,
                        actions = null,
                        shapes = ListItemDefaults.segmentedShapes(index = index, count = state.results.size),
                        timeFormatter = timeFormatter,
                        modifier = Modifier.animateItem().padding(bottom = ListItemDefaults.SegmentedGap),
                    )
                }
            }
        }
    }
}
