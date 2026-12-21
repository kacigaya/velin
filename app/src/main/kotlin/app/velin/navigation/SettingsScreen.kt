package app.velin.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import java.time.Instant
import app.kit.ui.DynamicColorRow
import app.kit.ui.SettingsGroup
import app.kit.ui.SettingsRow
import app.kit.ui.ThemePicker
import app.kit.ui.dynamicColorAvailable
import app.kit.ui.formatListDate
import app.kit.ui.rememberTimeFormatter
import app.kit.update.LastCheck
import app.kit.update.UpdateCheckRow
import app.velin.BuildConfig
import app.velin.R
import app.velin.core.designsystem.component.SenderAvatar
import app.velin.core.designsystem.icon.VelinIcons
import app.velin.core.domain.Account
import app.velin.feature.mail.R as MailR
import app.velin.feature.mail.settings.MailSettingsPage
import app.velin.settings.Appearance
import app.velin.settings.UpdateStore
import app.kit.theme.ThemeMode

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsScreen(
    account: Account,
    signingOut: Boolean,
    snackbar: SnackbarHostState,
    appearance: Appearance,
    onAppearanceChange: (Appearance) -> Unit,
    onBack: () -> Unit,
    onAbout: () -> Unit,
    onDisplaySettings: () -> Unit,
    onAccessibilitySettings: () -> Unit,
    onSignOut: () -> Unit,
    updates: UpdateStore? = null,
    notifications: Boolean? = null,
    notificationsBlocked: Boolean = false,
    onNotificationsChange: (Boolean) -> Unit = {},
    onMailSettings: ((MailSettingsPage) -> Unit)? = null,
    onAccounts: (() -> Unit)? = null,
) {
    var confirmSignOut by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val colors = MaterialTheme.colorScheme
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(stringResource(R.string.settings_title), Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(VelinIcons.ArrowBack), stringResource(R.string.settings_back))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        shape = MaterialTheme.shapes.extraLarge,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(Modifier.padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            SenderAvatar(
                                name = account.address.name,
                                address = account.address.address,
                                size = 56.dp,
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = colors.onPrimary,
                                shape = MaterialShapes.Cookie9Sided.toShape(),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(account.address.name.ifBlank { account.address.address }, style = MaterialTheme.typography.titleLarge)
                                if (account.address.name.isNotBlank()) Text(account.address.address, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                if (onAccounts != null) item {
                    SettingsGroup {
                        SettingsRow(
                            title = stringResource(R.string.settings_accounts),
                            summary = stringResource(R.string.settings_accounts_summary),
                            icon = painterResource(VelinIcons.Contacts),
                            trailing = { ForwardIcon() },
                            onClick = onAccounts,
                        )
                    }
                }
                item {
                    val count = if (dynamicColorAvailable) 4 else 3
                    SettingsGroup(title = stringResource(R.string.settings_appearance)) {
                        ThemePicker(
                            themeMode = appearance.theme,
                            onThemeModeChange = { onAppearanceChange(appearance.copy(theme = it)) },
                            title = stringResource(R.string.settings_theme),
                            label = { stringResource(ThemeLabels.getValue(it)) },
                            index = 0,
                            count = count,
                        )
                        DynamicColorRow(
                            checked = appearance.wallpaperColors,
                            onCheckedChange = { onAppearanceChange(appearance.copy(wallpaperColors = it)) },
                            title = stringResource(R.string.settings_wallpaper_colors),
                            summary = stringResource(R.string.settings_wallpaper_colors_summary),
                            icon = painterResource(VelinIcons.Contrast),
                            index = 1,
                            count = count,
                        )
                        SettingsRow(
                            title = stringResource(R.string.settings_display),
                            summary = stringResource(R.string.settings_in_android),
                            icon = painterResource(VelinIcons.Visibility),
                            index = count - 2,
                            count = count,
                            trailing = { ExternalIcon() },
                            onClick = onDisplaySettings,
                        )
                        SettingsRow(
                            title = stringResource(R.string.settings_accessibility),
                            summary = stringResource(R.string.settings_in_android),
                            icon = painterResource(VelinIcons.Accessibility),
                            index = count - 1,
                            count = count,
                            tileColor = colors.tertiaryContainer,
                            iconColor = colors.onTertiaryContainer,
                            trailing = { ExternalIcon() },
                            onClick = onAccessibilitySettings,
                        )
                    }
                }
                if (onMailSettings != null) item { MailGroup(onMailSettings) }
                item {
                    SettingsGroup(title = stringResource(R.string.settings_privacy)) {
                        SettingsRow(
                            title = stringResource(R.string.settings_remote_images),
                            summary = stringResource(R.string.settings_remote_images_summary),
                            icon = painterResource(VelinIcons.Image),
                        )
                    }
                }
                if (notifications != null) item {
                    SettingsGroup(title = stringResource(R.string.settings_notifications)) {
                        SettingsRow(
                            title = stringResource(R.string.settings_notifications_new_mail),
                            summary = stringResource(
                                if (notificationsBlocked) R.string.settings_notifications_blocked else R.string.settings_notifications_summary,
                            ),
                            icon = painterResource(VelinIcons.Notifications),
                            checked = notifications,
                            onCheckedChange = onNotificationsChange,
                        )
                    }
                }
                if (updates != null) item { UpdatesGroup(updates) }
                item {
                    SettingsGroup {
                        SettingsRow(
                            title = stringResource(R.string.about_title),
                            summary = stringResource(R.string.settings_about_summary),
                            icon = painterResource(VelinIcons.Info),
                            index = 0,
                            count = 2,
                            tileColor = colors.surfaceContainerHighest,
                            iconColor = colors.onSurfaceVariant,
                            trailing = { ForwardIcon() },
                            onClick = onAbout,
                        )
                        SettingsRow(
                            title = stringResource(if (signingOut) R.string.settings_signing_out else R.string.sign_out),
                            summary = account.address.address,
                            icon = painterResource(VelinIcons.Logout),
                            index = 1,
                            count = 2,
                            enabled = !signingOut,
                            tileColor = colors.surfaceContainerHighest,
                            iconColor = colors.onSurfaceVariant,
                            onClick = { confirmSignOut = true },
                        )
                    }
                }
            }
        }
    }
    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(stringResource(R.string.settings_sign_out_title)) },
            text = { Text(stringResource(R.string.settings_sign_out_body)) },
            confirmButton = {
                TextButton(onClick = { confirmSignOut = false; onSignOut() }) { Text(stringResource(R.string.sign_out)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text(stringResource(R.string.settings_cancel)) }
            },
        )
    }
}

@Composable
private fun MailGroup(onOpen: (MailSettingsPage) -> Unit) {
    val rows = listOf(
        Triple(MailSettingsPage.Signature, MailR.string.signature_title, R.string.settings_mail_signature_summary),
        Triple(MailSettingsPage.Senders, MailR.string.senders_title, R.string.settings_mail_senders_summary),
        Triple(MailSettingsPage.InboxRules, MailR.string.rules_title, MailR.string.rules_summary),
    )
    val icons = listOf(VelinIcons.Edit, VelinIcons.Mail, VelinIcons.Inbox)
    SettingsGroup(title = stringResource(R.string.settings_mail)) {
        rows.forEachIndexed { index, (page, title, summary) ->
            SettingsRow(
                title = stringResource(title),
                summary = stringResource(summary),
                icon = painterResource(icons[index]),
                index = index,
                count = rows.size,
                trailing = { ForwardIcon() },
                onClick = { onOpen(page) },
            )
        }
    }
}

@Composable
private fun UpdatesGroup(updates: UpdateStore) {
    val lastCheck by updates.controller.lastCheck.collectAsStateWithLifecycle()
    val autoCheck by updates.autoCheck.collectAsStateWithLifecycle()
    val timeFormatter = rememberTimeFormatter()
    val status = when (val check = lastCheck) {
        LastCheck.Never -> stringResource(R.string.settings_update_never)
        LastCheck.Checking -> stringResource(R.string.settings_update_checking)
        is LastCheck.Done -> stringResource(R.string.settings_update_checked, formatListDate(Instant.ofEpochMilli(check.time), timeFormatter))
        LastCheck.Failed -> stringResource(R.string.settings_update_failed)
    }
    SettingsGroup(title = stringResource(R.string.settings_updates)) {
        UpdateCheckRow(
            title = stringResource(R.string.settings_update_title, BuildConfig.VERSION_NAME),
            status = status,
            checking = lastCheck == LastCheck.Checking,
            checkLabel = stringResource(R.string.settings_update_check),
            checkDescription = stringResource(R.string.settings_update_check_description),
            checkIcon = painterResource(VelinIcons.Sync),
            onCheck = { updates.controller.check(force = true) },
            icon = painterResource(VelinIcons.Download),
            index = 0,
            count = 2,
        )
        SettingsRow(
            title = stringResource(R.string.settings_update_auto),
            summary = stringResource(R.string.settings_update_auto_summary),
            icon = painterResource(VelinIcons.Notifications),
            index = 1,
            count = 2,
            checked = autoCheck,
            onCheckedChange = updates::setAutoCheck,
        )
    }
}

private val ThemeLabels = mapOf(
    ThemeMode.System to R.string.settings_theme_system,
    ThemeMode.Light to R.string.settings_theme_light,
    ThemeMode.Dark to R.string.settings_theme_dark,
)

@Composable
private fun ExternalIcon() = Icon(painterResource(VelinIcons.OpenInNew), contentDescription = null, Modifier.size(20.dp))

@Composable
private fun ForwardIcon() = Icon(
    painterResource(VelinIcons.ExpandMore),
    contentDescription = null,
    modifier = Modifier.rotate(if (LocalLayoutDirection.current == LayoutDirection.Rtl) 90f else -90f),
)
