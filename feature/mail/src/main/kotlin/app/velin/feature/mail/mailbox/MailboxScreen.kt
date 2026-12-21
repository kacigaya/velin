package app.velin.feature.mail.mailbox

import java.time.format.DateTimeFormatter
import app.kit.ui.rememberTimeFormatter
import app.kit.ui.dayGroup
import app.kit.ui.DayGroup
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberOverscrollEffect
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.toShape
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kit.ui.LoadingPane
import app.kit.ui.StatusMessage
import app.velin.core.designsystem.icon.VelinIcons
import app.velin.feature.mail.R
import app.velin.feature.mail.model.AccountUi
import app.velin.feature.mail.model.FolderKind
import app.velin.feature.mail.model.FolderUi
import app.velin.feature.mail.model.MailSummaryUi
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

data class MailboxUiState(
    val account: AccountUi? = null,
    val folder: FolderUi? = null,
    val mails: ImmutableList<MailSummaryUi> = persistentListOf(),
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val offline: Boolean = false,
    val canLoadMore: Boolean = false,
    val selectedIds: ImmutableSet<String> = persistentSetOf(),
    /** Mail shown in the detail pane, highlighted when both panes are visible. */
    val openMailId: String? = null,
    val filters: MailFilters = MailFilters(),
)

/** Filters on the loaded mails of the current folder. */
data class MailFilters(val unread: Boolean = false, val attachments: Boolean = false) {
    val active: Boolean get() = unread || attachments

    fun matches(mail: MailSummaryUi): Boolean = (!unread || mail.unread) && (!attachments || mail.hasAttachments)
}

sealed interface MailboxEvent {
    data class Open(val mail: MailSummaryUi) : MailboxEvent
    data class ToggleSelection(val mailId: String) : MailboxEvent
    data object ClearSelection : MailboxEvent
    data object Refresh : MailboxEvent
    data object LoadMore : MailboxEvent
    data object Compose : MailboxEvent
    data object OpenFolders : MailboxEvent
    data object OpenAccount : MailboxEvent
    data object OpenSearch : MailboxEvent
    data object ToggleUnreadFilter : MailboxEvent
    data object ToggleAttachmentFilter : MailboxEvent
    data class Archive(val mailIds: Set<String>) : MailboxEvent
    data class Trash(val mailIds: Set<String>) : MailboxEvent
    data class SetUnread(val mailIds: Set<String>, val unread: Boolean) : MailboxEvent
    data class ReportSpam(val mailIds: Set<String>) : MailboxEvent
    data class Move(val mailIds: Set<String>) : MailboxEvent
    data class RestoreToInbox(val mailIds: Set<String>) : MailboxEvent
    data class Label(val mailIds: Set<String>) : MailboxEvent
}

/**
 * Mail list pane. Stateless: the caller owns [state] and handles every [MailboxEvent].
 * [showFolderButton] is false when the folder pane is permanently visible.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MailboxScreen(
    state: MailboxUiState,
    onEvent: (MailboxEvent) -> Unit,
    modifier: Modifier = Modifier,
    showFolderButton: Boolean = true,
    snackbarHostState: SnackbarHostState? = remember { SnackbarHostState() },
    /** True when the open conversation shows beside the list, so its row stays marked. */
    highlightOpenMail: Boolean = false,
    showComposeButton: Boolean = true,
    rowsEnabled: Boolean = true,
) {
    val listState = rememberLazyListState()
    // Keyed rows keep the first visible row in place, so a new mail above it stays out of view. A list at the top
    // stays at the top. This runs before the next layout.
    val newestMail = state.mails.firstOrNull()?.id
    remember(newestMail) {
        Snapshot.withoutReadObservation {
            if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) listState.requestScrollToItem(0)
        }
    }
    val selectionMode = rowsEnabled && state.selectedIds.isNotEmpty()
    val fabExpanded by remember {
        derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0 }
    }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val motion = MaterialTheme.motionScheme
    val fabAlignment by animateFloatAsState(
        targetValue = if (selectionMode) 0f else 1f,
        animationSpec = motion.fastSpatialSpec(),
        label = "mailboxActionsAlignment",
    )

    LoadMoreEffect(listState, state, onEvent)

    Scaffold(
        modifier = modifier,
        topBar = {
            AnimatedContent(
                targetState = selectionMode,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "mailboxTopBar",
            ) { selecting ->
                if (selecting) {
                    SelectionTopBar(state, onEvent)
                } else {
                    FolderTopBar(state, onEvent, showFolderButton, scrollBehavior)
                }
            }
        },
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                contentAlignment = BiasAlignment(fabAlignment.coerceIn(0f, 1f), 0f),
            ) {
                AnimatedContent(
                    targetState = selectionMode,
                    transitionSpec = {
                        (fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()))
                            .using(SizeTransform { _, _ -> motion.fastSpatialSpec() })
                    },
                    label = "mailboxActions",
                ) { selecting ->
                    if (selecting) {
                        SelectionToolbar(state, onEvent)
                    } else if (showComposeButton) {
                        val composeLabel = stringResource(R.string.mailbox_compose)
                        ExtendedFloatingActionButton(
                            text = { Text(composeLabel) },
                            icon = { Icon(painterResource(VelinIcons.Edit), contentDescription = null) },
                            onClick = { onEvent(MailboxEvent.Compose) },
                            expanded = fabExpanded,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.semantics { contentDescription = composeLabel },
                        )
                    }
                }
            }
        },
        snackbarHost = { snackbarHostState?.let { SnackbarHost(it) } },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            FilterChips(state, onEvent)
            MailList(state, listState, scrollBehavior, selectionMode, highlightOpenMail, showComposeButton, rowsEnabled, onEvent)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MailList(
    state: MailboxUiState,
    listState: LazyListState,
    scrollBehavior: TopAppBarScrollBehavior,
    selectionMode: Boolean,
    highlightOpenMail: Boolean,
    showComposeButton: Boolean,
    rowsEnabled: Boolean,
    onEvent: (MailboxEvent) -> Unit,
) {
    val refreshState = rememberPullToRefreshState()
    val pulling by remember(refreshState) { derivedStateOf { refreshState.distanceFraction > 0f } }
    val initialLoading = state.loading && state.mails.isEmpty()
    val refreshing = state.refreshing && !initialLoading
    PullToRefreshBox(
        modifier = Modifier.fillMaxSize(),
        isRefreshing = refreshing,
        enabled = !initialLoading,
        onRefresh = { onEvent(MailboxEvent.Refresh) },
        state = refreshState,
        indicator = {
            if (pulling || refreshing) {
                PullToRefreshDefaults.LoadingIndicator(
                    state = refreshState,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        },
    ) {
        if (initialLoading) {
            LoadingPane(stringResource(R.string.mailbox_loading), Modifier.fillMaxSize())
            return@PullToRefreshBox
        }
        if (state.mails.isEmpty()) {
            StatusMessage(
                modifier = Modifier.fillMaxSize(),
                icon = painterResource(state.folder?.kind?.let(::folderIcon) ?: VelinIcons.Inbox),
                title = stringResource(R.string.mailbox_empty_title),
                body = stringResource(if (state.filters.active) R.string.mailbox_filter_empty_body else R.string.mailbox_empty_body),
                iconShape = MaterialShapes.SoftBurst.toShape(),
                animateIcon = (state.folder?.kind ?: FolderKind.Inbox) == FolderKind.Inbox,
            )
            return@PullToRefreshBox
        }
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val timeFormatter = rememberTimeFormatter()
        LazyColumn(
            state = listState,
            // Inside the refresh box, so a drag down expands the title before it starts a refresh.
            modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
            overscrollEffect = if (refreshing && !listState.canScrollBackward) null else rememberOverscrollEffect(),
            // Room for the FAB so the last row stays reachable.
            contentPadding = PaddingValues(bottom = if (selectionMode || showComposeButton) 96.dp else 16.dp),
        ) {
            itemsIndexed(state.mails, key = { _, mail -> mail.id }, contentType = { _, _ -> "mail" }) { index, mail ->
                val group = dayGroup(mail.receivedAt, today, zone)
                val firstInGroup = index == 0 || dayGroup(state.mails[index - 1].receivedAt, today, zone) != group
                val lastInGroup = index == state.mails.lastIndex || dayGroup(state.mails[index + 1].receivedAt, today, zone) != group
                Column(Modifier.animateItem()) {
                    if (index == 0) {
                        AnimatedVisibility(
                            visible = state.offline,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut(),
                        ) { OfflineBanner() }
                    }
                    if (firstInGroup) {
                        Text(
                            text = stringResource(
                                when (group) {
                                    DayGroup.Today -> R.string.mailbox_today
                                    DayGroup.Yesterday -> R.string.mailbox_yesterday
                                    DayGroup.Earlier -> R.string.mailbox_earlier
                                },
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp)
                                .semantics { heading() },
                        )
                    }
                    SwipeableMailRow(
                        mail = mail,
                        folderKind = state.folder?.kind,
                        timeFormatter = timeFormatter,
                        selected = if (selectionMode) mail.id in state.selectedIds
                            else highlightOpenMail && mail.id == state.openMailId,
                        selectionMode = selectionMode,
                        enabled = rowsEnabled,
                        onEvent = onEvent,
                        shapes = ListItemDefaults.segmentedShapes(
                            index = if (firstInGroup) 0 else if (lastInGroup) 2 else 1,
                            count = if (firstInGroup && lastInGroup) 1 else 3,
                        ),
                        modifier = Modifier.padding(
                            start = 12.dp,
                            end = 12.dp,
                            bottom = if (lastInGroup) 0.dp else ListItemDefaults.SegmentedGap,
                        ),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableMailRow(
    mail: MailSummaryUi,
    folderKind: FolderKind?,
    timeFormatter: DateTimeFormatter,
    selected: Boolean,
    selectionMode: Boolean,
    enabled: Boolean,
    onEvent: (MailboxEvent) -> Unit,
    shapes: ListItemShapes,
    modifier: Modifier = Modifier,
) {
    val ids = setOf(mail.id)
    // Matches the official client: start-to-end archives (or restores to inbox from the
    // archive), end-to-start moves to trash.
    val archiveEvent = if (folderKind == FolderKind.Archive) MailboxEvent.RestoreToInbox(ids) else MailboxEvent.Archive(ids)
    val actions = MailRowActions(
        onArchive = { onEvent(archiveEvent) },
        onTrash = { onEvent(MailboxEvent.Trash(ids)) },
        onToggleRead = { onEvent(MailboxEvent.SetUnread(ids, !mail.unread)) },
        trashDeletes = folderKind == FolderKind.Trash || folderKind == FolderKind.Spam,
    )
    val swipeState = rememberSwipeToDismissBoxState()
    val scope = rememberCoroutineScope()
    SwipeToDismissBox(
        state = swipeState,
        modifier = modifier,
        gesturesEnabled = enabled && !selectionMode,
        backgroundContent = { SwipeBackground(swipeState.dismissDirection, folderKind) },
        onDismiss = { direction ->
            when (direction) {
                SwipeToDismissBoxValue.StartToEnd -> actions.onArchive()
                SwipeToDismissBoxValue.EndToStart -> actions.onTrash()
                SwipeToDismissBoxValue.Settled -> Unit
            }
            // The row leaves the list on success. If the action fails or is undone it stays,
            // so it must not remain swiped away.
            scope.launch { swipeState.reset() }
        },
    ) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            MailRow(
                mail = mail,
                selected = selected,
                selectionMode = selectionMode,
                enabled = enabled,
                onClick = {
                    if (selectionMode) onEvent(MailboxEvent.ToggleSelection(mail.id)) else onEvent(MailboxEvent.Open(mail))
                },
                onLongClick = { onEvent(MailboxEvent.ToggleSelection(mail.id)) },
                actions = actions,
                shapes = shapes,
                timeFormatter = timeFormatter,
            )
        }
    }
}

@Composable
private fun SwipeBackground(direction: SwipeToDismissBoxValue, folderKind: FolderKind?) {
    val colors = MaterialTheme.colorScheme
    val (container, content, icon) = when (direction) {
        SwipeToDismissBoxValue.StartToEnd -> Triple(
            colors.tertiaryContainer,
            colors.onTertiaryContainer,
            if (folderKind == FolderKind.Archive) VelinIcons.MoveToInbox else VelinIcons.Archive,
        )
        SwipeToDismissBoxValue.EndToStart -> Triple(colors.errorContainer, colors.onErrorContainer, VelinIcons.Delete)
        SwipeToDismissBoxValue.Settled -> Triple(Color.Transparent, Color.Transparent, null)
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(MaterialTheme.shapes.large)
            .background(container)
            .padding(horizontal = 24.dp),
        contentAlignment = if (direction == SwipeToDismissBoxValue.EndToStart) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        if (icon != null) Icon(painterResource(icon), contentDescription = null, tint = content)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FolderTopBar(
    state: MailboxUiState,
    onEvent: (MailboxEvent) -> Unit,
    showFolderButton: Boolean,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    LargeFlexibleTopAppBar(
        title = {
            Text(
                text = state.folder?.let { folderName(it) } ?: stringResource(R.string.folder_inbox),
                modifier = Modifier.semantics { heading() },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            if (showFolderButton) {
                IconButton(onClick = { onEvent(MailboxEvent.OpenFolders) }) {
                    Icon(painterResource(VelinIcons.Menu), stringResource(R.string.mailbox_open_folders))
                }
            }
        },
        actions = {
            IconButton(onClick = { onEvent(MailboxEvent.OpenSearch) }) {
                Icon(painterResource(VelinIcons.Search), stringResource(R.string.search_open))
            }
        },
        scrollBehavior = scrollBehavior,
    )
}

@Composable
private fun FilterChips(state: MailboxUiState, onEvent: (MailboxEvent) -> Unit) {
    val unread = state.folder?.unreadCount ?: 0
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = state.filters.unread,
            onClick = { onEvent(MailboxEvent.ToggleUnreadFilter) },
            label = { Text(stringResource(R.string.mailbox_filter_unread)) },
            leadingIcon = if (state.filters.unread) {
                { Icon(painterResource(VelinIcons.Check), null, Modifier.size(FilterChipDefaults.IconSize)) }
            } else null,
            trailingIcon = if (unread > 0) {
                {
                    Text(
                        text = unread.toString(),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer)
                            .padding(horizontal = 6.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            } else null,
        )
        FilterChip(
            selected = state.filters.attachments,
            onClick = { onEvent(MailboxEvent.ToggleAttachmentFilter) },
            label = { Text(stringResource(R.string.mailbox_filter_attachments)) },
            leadingIcon = {
                Icon(
                    painterResource(if (state.filters.attachments) VelinIcons.Check else VelinIcons.AttachFile),
                    null,
                    Modifier.size(FilterChipDefaults.IconSize),
                )
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(state: MailboxUiState, onEvent: (MailboxEvent) -> Unit) {
    TopAppBar(
        title = {
            Text(
                stringResource(R.string.mailbox_selected_count, state.selectedIds.size),
                style = MaterialTheme.typography.titleLargeEmphasized,
            )
        },
        navigationIcon = {
            IconButton(onClick = { onEvent(MailboxEvent.ClearSelection) }) {
                Icon(painterResource(VelinIcons.Close), stringResource(R.string.mailbox_clear_selection))
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionToolbar(state: MailboxUiState, onEvent: (MailboxEvent) -> Unit) {
    val ids = state.selectedIds
    val anyUnread = state.mails.any { it.id in ids && it.unread }
    val deletes = state.folder?.kind in setOf(FolderKind.Trash, FolderKind.Spam)
    val actions = listOf(
        OverflowAction(stringResource(R.string.action_archive), VelinIcons.Archive) { onEvent(MailboxEvent.Archive(ids)) },
        OverflowAction(
            stringResource(if (deletes) R.string.action_delete_forever else R.string.action_trash), VelinIcons.Delete,
        ) { onEvent(MailboxEvent.Trash(ids)) },
        OverflowAction(
            stringResource(if (anyUnread) R.string.action_mark_read else R.string.action_mark_unread),
            if (anyUnread) VelinIcons.MarkRead else VelinIcons.MarkUnread,
        ) { onEvent(MailboxEvent.SetUnread(ids, !anyUnread)) },
        OverflowAction(stringResource(R.string.action_move), VelinIcons.Move) { onEvent(MailboxEvent.Move(ids)) },
        OverflowAction(stringResource(R.string.action_label), VelinIcons.Label) { onEvent(MailboxEvent.Label(ids)) },
        OverflowAction(stringResource(R.string.action_report_spam), VelinIcons.Report) { onEvent(MailboxEvent.ReportSpam(ids)) },
    )
    BoxWithConstraints {
        val visible = ((maxWidth - 32.dp) / 48.dp).toInt().minus(1).coerceIn(0, actions.lastIndex)
        HorizontalFloatingToolbar(expanded = true, colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()) {
            actions.take(visible).forEach { action ->
                TooltipBox(
                    positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                    tooltip = { PlainTooltip { Text(action.label) } },
                    state = rememberTooltipState(),
                ) {
                    IconButton(onClick = action.onClick, enabled = ids.isNotEmpty()) {
                        Icon(painterResource(action.icon), action.label)
                    }
                }
            }
            if (ids.isNotEmpty()) OverflowMenu(actions.drop(visible))
        }
    }
}

@Composable
private fun OfflineBanner() {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(VelinIcons.CloudOff), contentDescription = null)
            Text(stringResource(R.string.mailbox_offline), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** Requests the next page when the last visible row is within [PREFETCH_DISTANCE] of the end. */
@Composable
private fun LoadMoreEffect(listState: LazyListState, state: MailboxUiState, onEvent: (MailboxEvent) -> Unit) {
    LaunchedEffect(listState, state.canLoadMore) {
        if (!state.canLoadMore) return@LaunchedEffect
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            info.totalItemsCount > 0 && last >= info.totalItemsCount - PREFETCH_DISTANCE
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { onEvent(MailboxEvent.LoadMore) }
    }
}

private const val PREFETCH_DISTANCE = 10
