package app.velin.navigation

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.res.painterResource
import android.content.ActivityNotFoundException
import android.content.Intent
import android.Manifest
import android.os.Build
import android.provider.Settings
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.velin.core.notifications.PushNotifications
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.ThreePaneScaffoldRole
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.LocalListDetailSceneScope
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.toShape
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_LARGE_LOWER_BOUND
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_MEDIUM_LOWER_BOUND
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.kit.ui.openLink
import app.velin.R
import app.velin.settings.Appearance
import app.velin.settings.UpdateStore
import app.kit.ui.StatusMessage
import app.velin.core.designsystem.icon.VelinIcons
import app.velin.core.designsystem.motion.backGestureProgress
import app.velin.core.domain.Account
import app.velin.core.domain.AccountId
import app.velin.core.domain.ElementId
import app.velin.feature.mail.mailbox.AccountSheet
import kotlinx.coroutines.CoroutineScope
import app.velin.core.domain.AuthRepository
import app.velin.core.domain.AuthState
import app.velin.core.domain.MailRepository
import app.velin.core.domain.MailboxRepository
import app.velin.core.domain.Outcome
import app.velin.core.domain.ResponseKind
import app.velin.core.domain.SettingsRepository
import app.velin.feature.auth.SignInScreen
import app.velin.feature.auth.SignInViewModel
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import app.velin.core.domain.Failure
import app.velin.feature.mail.composer.ComposerEffect
import app.velin.feature.mail.composer.ComposerEvent
import app.velin.feature.mail.composer.ComposerScreen
import app.velin.feature.mail.composer.ComposerViewModel
import app.velin.feature.mail.composer.UndoSends
import app.velin.feature.mail.settings.MailSettingsEffect
import app.velin.feature.mail.settings.MailSettingsPage
import app.velin.feature.mail.settings.MailSettingsScreen
import app.velin.feature.mail.settings.MailSettingsViewModel
import app.velin.feature.mail.composer.composerFailureMessage
import app.velin.feature.mail.mailbox.FolderPane
import app.velin.feature.mail.mailbox.DeleteForeverDialog
import app.velin.feature.mail.mailbox.LabelSheet
import app.velin.feature.mail.mailbox.MoveToSheet
import app.velin.feature.mail.mailbox.PhishingReportDialog
import app.velin.feature.mail.mailbox.SpamReportDialog
import app.velin.feature.mail.mailbox.folderName
import app.velin.feature.mail.R as MailR
import app.velin.feature.mail.mailbox.MailboxEffect
import app.velin.feature.mail.mailbox.MailboxEvent
import app.velin.feature.mail.mailbox.MailboxScreen
import app.velin.feature.mail.mailbox.MailboxViewModel
import app.velin.feature.mail.search.SearchEffect
import app.velin.feature.mail.search.SearchEvent
import app.velin.feature.mail.search.SearchScreen
import app.velin.feature.mail.search.SearchViewModel
import app.velin.feature.mail.mailbox.SystemFolderRailItems
import app.velin.feature.mail.model.FolderUi
import app.velin.feature.mail.reader.ConversationEffect
import app.velin.feature.mail.reader.ConversationScreen
import app.velin.feature.mail.reader.ConversationUiState
import app.velin.feature.mail.reader.ConversationViewModel
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Backend entry points. :app builds the real graph; tests can pass fakes. */
interface AppGraph {
    val auth: AuthRepository
    /** Null without a mail backend; the app then offers only sign-out. */
    val mailbox: MailboxRepository?
    val mail: MailRepository?
    val settings: SettingsRepository? get() = null
    /** Lives as long as the process, so work started on a screen finishes after rotation or a closed screen. */
    val scope: CoroutineScope
}

@Composable
fun VelinApp(
    graph: AppGraph,
    appearance: Appearance = Appearance(),
    onAppearanceChange: (Appearance) -> Unit = {},
    updates: UpdateStore? = null,
    push: PushNotifications? = null,
) {
    val authState by graph.auth.state.collectAsStateWithLifecycle(initialValue = null)
    val accounts by graph.auth.accounts.collectAsStateWithLifecycle(initialValue = null)
    val mailbox = graph.mailbox
    val mail = graph.mail
    // Outlives MailApp: switching and sign-out end the open account, and with it MailApp's own scope.
    val appScope = rememberCoroutineScope()
    val undoSends = remember(graph) { UndoSends(graph.scope) }
    var addingAccount by rememberSaveable { mutableStateOf(false) }
    val active = (authState as? AuthState.Active)?.account
    LaunchedEffect(active == null) { if (active == null) addingAccount = false }
    val openRequest = push?.openRequests?.collectAsStateWithLifecycle()?.value
    val taps = remember { TapSwitch() }
    var composing by remember { mutableStateOf(false) }
    LaunchedEffect(openRequest, active, accounts, composing) {
        val request = openRequest ?: return@LaunchedEffect
        val current = active ?: return@LaunchedEffect
        val saved = accounts ?: return@LaunchedEffect
        when (val step = taps.next(request, current.id, saved, composing)) {
            TapSwitch.Step.Wait -> Unit
            TapSwitch.Step.Drop -> push?.opened()
            is TapSwitch.Step.Open -> appScope.launch { graph.auth.resume(step.account) }
        }
    }
    val focus = LocalFocusManager.current
    // First emission is immediate; nothing to draw before it.
    val state = authState ?: return
    Box(Modifier.fillMaxSize(), propagateMinConstraints = true) {
        if (state is AuthState.Active) key(state.account.id) {
            if (mailbox != null && mail != null) {
                CompositionLocalProvider(LocalViewModelStoreOwner provides rememberViewModelStoreOwner()) {
                    Box(if (addingAccount) Modifier.inert() else Modifier, propagateMinConstraints = true) {
                        MailApp(state.account, graph.auth, mailbox, mail, appearance, onAppearanceChange, updates, push, graph.settings,
                            accounts.orEmpty(), appScope, undoSends, onAddAccount = { focus.clearFocus(); addingAccount = true },
                            onComposingChange = { composing = it })
                    }
                }
            } else {
                SignedInWithoutMail(state.account, graph.auth)
            }
        }
        // One call site for both, so an add-account sign-in keeps its typed address when the open account closes.
        if (state !is AuthState.Active || addingAccount) {
            val viewModel = viewModel { SignInViewModel(graph.auth) }
            val uiState by viewModel.state.collectAsStateWithLifecycle()
            SignInScreen(uiState, viewModel::onEvent, onCancel = if (state is AuthState.Active) {
                { addingAccount = false }
            } else {
                null
            })
        }
    }
}

private fun Modifier.inert() = clearAndSetSemantics {}.focusProperties { onEnter = { cancelFocusChange() } }.focusGroup()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3AdaptiveApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun MailApp(
    account: Account,
    auth: AuthRepository,
    mailbox: MailboxRepository,
    mail: MailRepository,
    appearance: Appearance,
    onAppearanceChange: (Appearance) -> Unit,
    updates: UpdateStore?,
    push: PushNotifications?,
    settings: SettingsRepository? = null,
    accounts: List<Account> = listOf(account),
    appScope: CoroutineScope = rememberCoroutineScope(),
    undoSends: UndoSends,
    onAddAccount: () -> Unit = {},
    onComposingChange: (Boolean) -> Unit = {},
) {
    LaunchedEffect(updates) { updates?.checkAtLaunch() }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) push?.start()
    }
    fun askNotificationPermission(): Boolean {
        if (push == null || Build.VERSION.SDK_INT < 33 || push.permissionAsked) return false
        push.permissionAsked = true
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        return true
    }
    // The first mailbox after sign-in is when new-mail notifications start to matter.
    LaunchedEffect(push) { if (push != null && push.enabled.value && push.blocked) askNotificationPermission() }
    val mailboxViewModel = viewModel(key = "mailbox-${account.id.value.value}") {
        MailboxViewModel(account, mailbox, mail)
    }
    val backStack = rememberNavBackStack(MailboxRoute)
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val configuration = LocalConfiguration.current
    val showRail = adaptiveInfo.windowSizeClass.isWidthAtLeastBreakpoint(WIDTH_DP_MEDIUM_LOWER_BOUND) &&
        configuration.screenHeightDp >= 648 * configuration.fontScale.coerceAtLeast(1f)
    val baseDirective = calculatePaneScaffoldDirective(adaptiveInfo)
    val directive = baseDirective.copy(maxHorizontalPartitions = baseDirective.maxHorizontalPartitions.coerceAtMost(2))
    val twoPanes = directive.maxHorizontalPartitions > 1
    val transitions = navTransitions(twoPanes)
    val paneWidth = configuration.screenWidthDp.dp - if (showRail) FolderRailWidth else 0.dp
    val replyWidth = (paneWidth - directive.horizontalPartitionSpacerSize) / 2
    val canExpandFolders = showRail &&
        adaptiveInfo.windowSizeClass.isWidthAtLeastBreakpoint(WIDTH_DP_LARGE_LOWER_BOUND)
    var foldersExpanded by rememberSaveable { mutableStateOf(false) }
    val folderBack = rememberNavigationEventState(NavigationEventInfo.None)
    val folderProgress = folderBack.backGestureProgress()
    val composing = backStack.lastOrNull() is ComposerRoute
    DisposableEffect(composing) {
        onComposingChange(composing)
        onDispose { onComposingChange(false) }
    }
    val expanded = canExpandFolders && foldersExpanded && !composing
    LaunchedEffect(canExpandFolders) {
        if (canExpandFolders && (drawerState.isOpen || drawerState.targetValue == DrawerValue.Open)) {
            drawerState.close()
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val notAvailable = stringResource(R.string.not_available_yet)
    val actionFailed = stringResource(R.string.action_failed)

    val undoLabel = stringResource(MailR.string.action_undo)
    var moveRequest by remember { mutableStateOf<Set<String>?>(null) }
    var labelRequest by remember { mutableStateOf<Set<String>?>(null) }
    var deleteRequest by remember { mutableStateOf<Set<String>?>(null) }
    var spamReportRequest by remember { mutableStateOf<Set<String>?>(null) }
    var signingOut by remember { mutableStateOf(false) }
    var showAccounts by remember { mutableStateOf(false) }
    var signOutRequest by remember { mutableStateOf<Account?>(null) }
    val openAccounts: () -> Unit = openAccounts@{
        if (backStack.lastOrNull() is ComposerRoute) return@openAccounts
        showAccounts = true
        foldersExpanded = false
        scope.launch { drawerState.close() }
    }
    val tooManyLabels = stringResource(MailR.string.too_many_labels)
    val mailSent = stringResource(MailR.string.composer_sent)
    val mailScheduled = stringResource(MailR.string.composer_scheduled)
    // Undo shows only while the server holds the mail. It stops the send and reopens the draft.
    suspend fun showSent(sent: ComposerEffect.Sent) {
        val undo = sent.undo
        val left = undo?.let { undoSends.start(account.id, mail, it) }
        if (undo == null || left == null || left.toMillis() <= 0) {
            snackbar.showSnackbar(if (sent.scheduled) mailScheduled else mailSent)
            return
        }
        val result = withTimeoutOrNull(left.toMillis()) {
            snackbar.showSnackbar(mailSent, actionLabel = undoLabel, duration = SnackbarDuration.Indefinite)
        }
        if (result != SnackbarResult.ActionPerformed) return
        when (val cancelled = undoSends.undo(account.id, mail, undo)?.await() ?: return) {
            is Outcome.Success -> backStack.showComposer(ComposerRoute(undo.draftId))
            is Outcome.Failed -> snackbar.showSnackbar(composerFailureMessage(cancelled.failure)?.let(context::getString) ?: actionFailed)
        }
    }
    val noViewer = stringResource(MailR.string.reader_no_viewer)
    val attachmentSaved = stringResource(R.string.attachment_saved)
    val attachmentNotSaved = stringResource(R.string.attachment_not_saved)
    val loadOlderFailed = stringResource(MailR.string.search_load_older_failed)

    val openRequest = push?.openRequests?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(openRequest, account) {
        val request = openRequest ?: return@LaunchedEffect
        if (request.account != account.id.value.value) return@LaunchedEffect
        push?.opened()
        request.conversation?.let { if (backStack.lastOrNull() !is ComposerRoute) backStack.showDetail(ConversationRoute(it)) }
    }

    LaunchedEffect(mailboxViewModel) {
        mailboxViewModel.effects.collect { effect ->
            // Suspending calls run in their own coroutine: a snackbar would stall navigation,
            // and a cancelled drawer open would end this collector.
            when (effect) {
                is MailboxEffect.OpenConversation -> if (backStack.lastOrNull() !is ComposerRoute) {
                    backStack.showDetail(ConversationRoute(effect.conversationId))
                }
                MailboxEffect.OpenFolders -> scope.launch { drawerState.open() }
                is MailboxEffect.PickFolder -> moveRequest = effect.mailIds
                is MailboxEffect.PickLabels -> labelRequest = effect.mailIds
                is MailboxEffect.ConfirmDelete -> deleteRequest = effect.mailIds
                is MailboxEffect.ConfirmSpamReport -> spamReportRequest = effect.mailIds
                MailboxEffect.TooManyLabels -> scope.launch { snackbar.showSnackbar(tooManyLabels) }
                is MailboxEffect.Moved -> scope.launch {
                    val resources = context.resources
                    val moved = resources.getQuantityString(
                        MailR.plurals.moved_to_folder, effect.count, effect.count, folderName(resources, effect.target),
                    )
                    val text = if (effect.report.isEmpty()) moved
                        else moved + " " + resources.getQuantityString(MailR.plurals.moved_will_report, effect.count)
                    val result = snackbar.showSnackbar(text, actionLabel = undoLabel, duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) mailboxViewModel.undoLastMove()
                    else mailboxViewModel.reportSpam(effect.report)
                }
                is MailboxEffect.ActionFailed -> scope.launch { snackbar.showSnackbar(actionFailed) }
                MailboxEffect.OpenComposer -> backStack.showComposer(ComposerRoute())
                MailboxEffect.OpenSearch -> if (backStack.lastOrNull() !is ComposerRoute) {
                    backStack.removeAll { it is ConversationRoute || it == SearchRoute }
                    backStack.add(SearchRoute)
                }
                MailboxEffect.OpenAccount -> if (backStack.lastOrNull() !is ComposerRoute) showAccounts = true
            }
        }
    }

    labelRequest?.let { ids ->
        LabelSheet(
            choices = remember(ids) { mailboxViewModel.labelChoices(ids) },
            onApply = { added, removed ->
                labelRequest = null
                mailboxViewModel.applyLabels(ids, added, removed)
            },
            onDismiss = { labelRequest = null },
        )
    }
    deleteRequest?.let { ids ->
        DeleteForeverDialog(
            count = ids.size,
            onConfirm = {
                deleteRequest = null
                mailboxViewModel.deleteForever(ids)
            },
            onDismiss = { deleteRequest = null },
        )
    }
    spamReportRequest?.let { ids ->
        SpamReportDialog(
            count = ids.size,
            onAnswer = { report ->
                spamReportRequest = null
                mailboxViewModel.moveToSpam(ids, report)
            },
            onDismiss = { spamReportRequest = null },
        )
    }
    moveRequest?.let { ids ->
        MoveToSheet(
            folders = mailboxViewModel.moveTargets(),
            onPick = { folder ->
                moveRequest = null
                mailboxViewModel.moveToFolder(ids, folder.id)
            },
            onDismiss = { moveRequest = null },
        )
    }

    if (showAccounts) {
        AccountSheet(
            current = account.toUi(),
            others = accounts.filter { it.id != account.id }.sortedBy { it.address.address }.map { it.toUi() },
            onSwitch = { picked ->
                showAccounts = false
                appScope.launch { auth.resume(AccountId(ElementId(picked.id))) }
            },
            onAdd = {
                showAccounts = false
                onAddAccount()
            },
            onSignOut = { picked ->
                showAccounts = false
                signOutRequest = accounts.firstOrNull { it.id.value.value == picked.id }
            },
            onDismiss = { showAccounts = false },
        )
    }
    signOutRequest?.let { other ->
        SignOutAccountDialog(
            address = other.address.address,
            onConfirm = {
                signOutRequest = null
                appScope.launch { if (auth.signOut(other.id) is Outcome.Failed) snackbar.showSnackbar(actionFailed) }
            },
            onDismiss = { signOutRequest = null },
        )
    }

    val folderPaneState by mailboxViewModel.folderPane.collectAsStateWithLifecycle()
    val selectFolder: (FolderUi) -> Unit = selectFolder@{ folder ->
        if (backStack.lastOrNull() is ComposerRoute) return@selectFolder
        mailboxViewModel.selectFolder(folder.id)
        backStack.popTo(MailboxRoute)
        foldersExpanded = false
        scope.launch { drawerState.close() }
    }
    val mailListPane = ListDetailSceneStrategy.listPane(
        detailPlaceholder = {
            MailPaneCard(rounded = true) {
                StatusMessage(
                    modifier = Modifier.fillMaxSize(),
                    icon = painterResource(VelinIcons.Mail),
                    title = stringResource(R.string.no_mail_selected),
                    iconShape = MaterialShapes.Cookie12Sided.toShape(),
                )
            }
        },
    ) + ListDetailSceneStrategy.preferredPaneSize(width = 400.dp)
    AdaptiveShell(
        drawerState = drawerState,
        showRail = showRail,
        useModalFolders = !canExpandFolders,
        expanded = expanded,
        collapseProgress = folderProgress,
        navigationEnabled = !composing,
        onMenu = {
            if (canExpandFolders) foldersExpanded = !foldersExpanded
            else scope.launch { drawerState.open() }
        },
        onCompose = {
            foldersExpanded = false
            mailboxViewModel.onEvent(MailboxEvent.Compose)
        },
        railItems = { SystemFolderRailItems(folderPaneState, !composing, selectFolder) },
        folderPane = { showAccount ->
            FolderPane(
                state = folderPaneState,
                onFolderClick = selectFolder,
                onLabelClick = { scope.launch { snackbar.showSnackbar(notAvailable) } },
                onSettingsClick = openSettings@{
                    if (backStack.lastOrNull() is ComposerRoute) return@openSettings
                    if (backStack.lastOrNull() != SettingsRoute) backStack.add(SettingsRoute)
                    foldersExpanded = false
                    scope.launch { drawerState.close() }
                },
                showAccount = showAccount,
                onAccountClick = openAccounts,
                windowInsets = WindowInsets.safeDrawing.only(
                    if (showAccount) WindowInsetsSides.Vertical else WindowInsetsSides.Bottom,
                ),
            )
        },
    ) {
        NavDisplay(
            backStack = backStack,
            entryDecorators = listOf(
                rememberSaveableStateHolderNavEntryDecorator(),
                rememberViewModelStoreNavEntryDecorator(),
            ),
            sceneStrategies = listOf(rememberListDetailSceneStrategy(directive = directive)),
            transitionSpec = transitions.push,
            popTransitionSpec = transitions.pop,
            predictivePopTransitionSpec = transitions.predictivePop,
            entryProvider = entryProvider {
                entry<MailboxRoute>(metadata = mailListPane) {
                    val state by mailboxViewModel.state.collectAsStateWithLifecycle()
                    MailboxScreen(
                        state = state,
                        onEvent = { event ->
                            if (!composing || event !is MailboxEvent.Open) mailboxViewModel.onEvent(event)
                        },
                        showFolderButton = !showRail && !composing,
                        snackbarHostState = snackbar.takeUnless { composing },
                        highlightOpenMail = twoPanes && backStack.lastOrNull() is ConversationRoute,
                        showComposeButton = !showRail && !composing,
                        rowsEnabled = !composing,
                    )
                }
                entry<SearchRoute>(metadata = mailListPane) {
                    val viewModel = viewModel(key = "search-${account.id.value.value}") { SearchViewModel(account, mail, createSavedStateHandle()) }
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    LaunchedEffect(viewModel) {
                        viewModel.effects.collect { effect ->
                            when (effect) {
                                is SearchEffect.OpenConversation -> if (backStack.lastOrNull() !is ComposerRoute) {
                                    backStack.showDetail(ConversationRoute(effect.conversationId))
                                }
                                SearchEffect.Close -> if (backStack.lastOrNull() !is ComposerRoute) backStack.popTo(MailboxRoute)
                                is SearchEffect.LoadOlderFailed -> scope.launch { snackbar.showSnackbar(loadOlderFailed) }
                            }
                        }
                    }
                    SearchScreen(
                        state = state,
                        onEvent = { event -> if (!composing || event !is SearchEvent.Open) viewModel.onEvent(event) },
                        highlightOpenMail = twoPanes && backStack.lastOrNull() is ConversationRoute,
                        snackbarHostState = snackbar.takeUnless { composing },
                    )
                }
                entry<ConversationRoute>(metadata = ListDetailSceneStrategy.detailPane()) { route ->
                    val viewModel = viewModel(key = "${account.id.value.value}-${route.conversationId}") {
                        ConversationViewModel(account, route.conversationId, mailbox, mail)
                    }
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    var pickingFolder by remember { mutableStateOf(false) }
                    var askingSpamReport by remember { mutableStateOf(false) }
                    var askingPhishingReport by remember { mutableStateOf(false) }
                    var pendingSave by rememberSaveable { mutableStateOf<String?>(null) }
                    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
                        val path = pendingSave ?: return@rememberLauncherForActivityResult
                        pendingSave = null
                        if (uri == null) return@rememberLauncherForActivityResult
                        scope.launch {
                            val saved = withContext(Dispatchers.IO) { saveAttachment(context.contentResolver, File(path), uri) }
                            snackbar.showSnackbar(if (saved) attachmentSaved else attachmentNotSaved)
                        }
                    }
                    LaunchedEffect(viewModel) {
                        viewModel.effects.collect { effect ->
                            when (effect) {
                                ConversationEffect.Close -> backStack.remove(route)
                                ConversationEffect.PickFolder -> pickingFolder = true
                                ConversationEffect.ConfirmSpamReport -> askingSpamReport = true
                                ConversationEffect.ConfirmPhishingReport -> askingPhishingReport = true
                                is ConversationEffect.EditDraft -> backStack.showComposer(ComposerRoute(effect.messageId))
                                is ConversationEffect.Reply -> backStack.showComposer(ComposerRoute(respondTo = effect.messageId,
                                    kind = if (effect.all) ResponseKind.ReplyAll else ResponseKind.Reply))
                                is ConversationEffect.Forward ->
                                    backStack.showComposer(ComposerRoute(respondTo = effect.messageId, kind = ResponseKind.Forward))
                                is ConversationEffect.OpenLink -> openLink(context, effect.uri)
                                is ConversationEffect.OpenAttachment -> if (!openAttachment(context, effect.file, effect.mimeType)) {
                                    scope.launch { snackbar.showSnackbar(noViewer) }
                                }
                                is ConversationEffect.SaveAttachment -> {
                                    pendingSave = effect.file.path
                                    saver.launch(fileName(effect.name))
                                }
                                is ConversationEffect.ActionFailed -> scope.launch { snackbar.showSnackbar(actionFailed) }
                                else -> scope.launch { snackbar.showSnackbar(notAvailable) }
                            }
                        }
                    }
                    if (pickingFolder) {
                        MoveToSheet(
                            folders = viewModel.moveTargets(),
                            onPick = { folder ->
                                pickingFolder = false
                                viewModel.moveToFolder(folder.id)
                            },
                            onDismiss = { pickingFolder = false },
                        )
                    }
                    if (askingSpamReport) {
                        val count = (state as? ConversationUiState.Loaded)?.conversation?.messages?.size ?: 1
                        SpamReportDialog(
                            count = count,
                            onAnswer = { report ->
                                askingSpamReport = false
                                viewModel.moveToSpam(report)
                            },
                            onDismiss = { askingSpamReport = false },
                        )
                    }
                    if (askingPhishingReport) {
                        PhishingReportDialog(
                            onConfirm = {
                                askingPhishingReport = false
                                viewModel.reportPhishing()
                            },
                            onDismiss = { askingPhishingReport = false },
                        )
                    }
                    val sideBySide = paneIsExpanded(ListDetailPaneScaffoldRole.List) ||
                        paneIsExpanded(ListDetailPaneScaffoldRole.Extra)
                    MailPaneCard(rounded = sideBySide) { containerColor ->
                        ConversationScreen(
                            state = state,
                            onEvent = viewModel::onEvent,
                            showBack = !sideBySide,
                            showActions = !composing,
                            loadAttachmentImage = viewModel::loadAttachmentImage,
                            snackbarHostState = snackbar.takeUnless { sideBySide || composing },
                            containerColor = containerColor,
                        )
                    }
                }
                entry<ComposerRoute>(metadata = { route ->
                    when {
                        route.respondTo != null -> ListDetailSceneStrategy.extraPane() +
                            ListDetailSceneStrategy.preferredPaneSize(width = replyWidth)
                        route.draftId == null -> ListDetailSceneStrategy.detailPane()
                        else -> emptyMap()
                    }
                }) { route ->
                    val viewModel = viewModel(key = "composer-${account.id.value.value}-${route.draftId}-${route.respondTo}-${route.kind}") {
                        ComposerViewModel(account, mailbox, mail, route.draftId, route.respondTo, route.kind ?: ResponseKind.Reply,
                            createSavedStateHandle())
                    }
                    val state by viewModel.state.collectAsStateWithLifecycle()
                    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                        if (uris.isEmpty()) return@rememberLauncherForActivityResult
                        scope.launch {
                            when (val picked = withContext(Dispatchers.IO) { readPickedFiles(context.contentResolver, uris) }) {
                                is PickedFiles.Read -> viewModel.onEvent(ComposerEvent.AddAttachments(picked.files))
                                PickedFiles.TooLarge -> snackbar.showSnackbar(context.getString(MailR.string.composer_attachments_too_large))
                                PickedFiles.Unreadable -> snackbar.showSnackbar(context.getString(MailR.string.composer_attachment_unreadable))
                            }
                        }
                    }
                    LaunchedEffect(viewModel) {
                        viewModel.effects.collect { effect ->
                            when (effect) {
                                ComposerEffect.Close -> backStack.remove(route)
                                is ComposerEffect.Sent -> scope.launch { showSent(effect) }
                                ComposerEffect.PickFiles -> picker.launch(arrayOf("*/*"))
                                ComposerEffect.AttachmentsTooLarge -> scope.launch {
                                    snackbar.showSnackbar(context.getString(MailR.string.composer_attachments_too_large))
                                }
                                is ComposerEffect.Failed -> scope.launch {
                                    val message = composerFailureMessage(effect.failure)?.let(context::getString)
                                        ?: if (effect.failure is Failure.Unsupported) notAvailable else actionFailed
                                    snackbar.showSnackbar(message)
                                }
                            }
                        }
                    }
                    // System back saves the draft too, like the close button.
                    val back = rememberNavigationEventState(NavigationEventInfo.None)
                    NavigationBackHandler(
                        state = back,
                        onBackCompleted = { viewModel.onEvent(ComposerEvent.Close) },
                    )
                    val backProgress = back.backGestureProgress()
                    val sideBySide = paneIsExpanded(
                        if (route.respondTo == null) ListDetailPaneScaffoldRole.List else ListDetailPaneScaffoldRole.Detail,
                    )
                    MailPaneCard(
                        rounded = sideBySide,
                        modifier = Modifier.graphicsLayer {
                            val scale = 1f - (1f - PredictiveBackScale) * backProgress
                            scaleX = scale
                            scaleY = scale
                            alpha = 1f - backProgress
                        },
                    ) { containerColor ->
                        ComposerScreen(
                            state = state,
                            subject = viewModel.subject,
                            body = viewModel.body,
                            onEvent = viewModel::onEvent,
                            snackbarHostState = snackbar,
                            containerColor = containerColor,
                        )
                    }
                }
                entry<SettingsRoute> {
                    fun openSystemSettings(action: String) {
                        try {
                            context.startActivity(Intent(action))
                        } catch (_: ActivityNotFoundException) {
                            scope.launch { snackbar.showSnackbar(notAvailable) }
                        }
                    }
                    val notificationsEnabled = push?.enabled?.collectAsStateWithLifecycle()?.value
                    var notificationsBlocked by remember { mutableStateOf(push?.blocked ?: false) }
                    LifecycleResumeEffect(push) {
                        notificationsBlocked = push?.blocked ?: false
                        onPauseOrDispose {}
                    }
                    SettingsScreen(
                        account = account,
                        notifications = notificationsEnabled?.let { it && !notificationsBlocked },
                        notificationsBlocked = notificationsBlocked,
                        onNotificationsChange = { on ->
                            push?.setEnabled(on)
                            if (on && notificationsBlocked && !askNotificationPermission()) {
                                try {
                                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                                } catch (_: ActivityNotFoundException) {
                                    scope.launch { snackbar.showSnackbar(notAvailable) }
                                }
                            }
                        },
                        signingOut = signingOut,
                        snackbar = snackbar,
                        appearance = appearance,
                        onAppearanceChange = onAppearanceChange,
                        updates = updates,
                        onBack = { backStack.removeLastOrNull() },
                        onAbout = { if (backStack.lastOrNull() == SettingsRoute) backStack.add(AboutRoute) },
                        onAccounts = openAccounts,
                        onMailSettings = settings?.let { { page: MailSettingsPage -> if (backStack.lastOrNull() == SettingsRoute) backStack.add(MailSettingsRoute(page)) } },
                        onDisplaySettings = { openSystemSettings(Settings.ACTION_DISPLAY_SETTINGS) },
                        onAccessibilitySettings = { openSystemSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
                        onSignOut = {
                            if (!signingOut) appScope.launch {
                                signingOut = true
                                try {
                                    if (auth.signOut(account.id) is Outcome.Failed) snackbar.showSnackbar(actionFailed)
                                } finally {
                                    signingOut = false
                                }
                            }
                        },
                    )
                }
                entry<MailSettingsRoute> { route ->
                    if (settings != null) {
                        val viewModel = viewModel(key = "mail-settings-${account.id.value.value}") { MailSettingsViewModel(account, settings, mailbox) }
                        val state by viewModel.state.collectAsStateWithLifecycle()
                        val saved = stringResource(MailR.string.mail_settings_saved)
                        val saveFailed = stringResource(MailR.string.mail_settings_save_failed)
                        LaunchedEffect(viewModel) {
                            viewModel.effects.collect { effect ->
                                snackbar.currentSnackbarData?.takeIf { it.visuals.actionLabel == null }?.dismiss()
                                scope.launch { snackbar.showSnackbar(if (effect is MailSettingsEffect.Saved) saved else saveFailed) }
                            }
                        }
                        MailSettingsScreen(route.page, state, viewModel::onEvent, viewModel::ruleProblem, snackbar,
                            onBack = { backStack.removeLastOrNull() })
                    }
                }
                entry<AboutRoute> {
                    AboutScreen(
                        onBack = { backStack.removeLastOrNull() },
                        onOpenLink = { openLink(context, it) },
                        onAppLicense = { if (backStack.lastOrNull() == AboutRoute) backStack.add(AppLicenseRoute) },
                        onLicenses = { if (backStack.lastOrNull() == AboutRoute) backStack.add(LicensesRoute) },
                    )
                }
                entry<AppLicenseRoute> {
                    AppLicenseScreen(onBack = { backStack.removeLastOrNull() })
                }
                entry<LicensesRoute> {
                    OpenSourceLicensesScreen(
                        onBack = { backStack.removeLastOrNull() },
                        onOpen = { if (backStack.lastOrNull() == LicensesRoute) backStack.add(LicenseTextRoute(it.name, it.license)) },
                    )
                }
                entry<LicenseTextRoute> { route ->
                    val component = Components.firstOrNull { it.name == route.component && it.license == route.license }
                    if (component == null) {
                        LaunchedEffect(Unit) { backStack.removeLastOrNull() }
                    } else {
                        ComponentLicenseScreen(component, onBack = { backStack.removeLastOrNull() })
                    }
                }
            },
        )
    }
    NavigationBackHandler(
        state = folderBack,
        isBackEnabled = expanded,
        onBackCompleted = { foldersExpanded = false },
    )
}

@Composable
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
private fun paneIsExpanded(role: ThreePaneScaffoldRole): Boolean =
    LocalListDetailSceneScope.current?.scaffoldTransitionScope?.scaffoldStateTransition
        ?.targetState?.get(role) == PaneAdaptedValue.Expanded

@Composable
private fun MailPaneCard(rounded: Boolean, modifier: Modifier = Modifier, content: @Composable (Color) -> Unit) {
    val containerColor = if (rounded) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.background
    Surface(
        modifier = modifier.then(if (rounded) Modifier.padding(end = 8.dp, bottom = 8.dp) else Modifier),
        shape = if (rounded) MaterialTheme.shapes.extraLarge else RectangleShape,
        color = containerColor,
    ) { content(containerColor) }
}

/** Screen after sign-in when the graph has no mail backend; it still allows sign-out. */
@Composable
private fun SignedInWithoutMail(account: Account, auth: AuthRepository) {
    val scope = rememberCoroutineScope()
    StatusMessage(
        modifier = Modifier.fillMaxSize(),
        icon = painterResource(VelinIcons.Mail),
        title = stringResource(R.string.signed_in_as, account.address.address),
        body = stringResource(R.string.mail_not_available_yet),
        actionLabel = stringResource(R.string.sign_out),
        onAction = { scope.launch { auth.signOut(account.id) } },
    )
}

/** Keeps one conversation on the stack: opening another replaces it instead of stacking up. */
private fun NavBackStack<NavKey>.showDetail(route: ConversationRoute) {
    removeAll { it is ConversationRoute }
    add(route)
}

private fun NavBackStack<NavKey>.popTo(route: NavKey) {
    while (size > 1 && last() != route) removeAt(lastIndex)
}

private fun NavBackStack<NavKey>.showComposer(route: ComposerRoute) {
    if (lastOrNull() !is ComposerRoute) add(route)
}
