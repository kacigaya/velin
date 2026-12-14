package app.velin.navigation

import androidx.annotation.DrawableRes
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
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import app.velin.R
import app.velin.core.designsystem.component.SenderAvatar
import app.velin.core.designsystem.icon.VelinIcons
import app.velin.core.domain.Account
import app.velin.settings.Appearance
import app.velin.settings.ThemeMode
import android.os.Build
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role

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
                item {
                    // Wallpaper colors exist from Android 12.
                    val wallpaper = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    val count = if (wallpaper) 4 else 3
                    SettingsGroup(stringResource(R.string.settings_appearance)) {
                        ThemeChooser(appearance.theme, ListItemDefaults.segmentedShapes(0, count).shape) {
                            onAppearanceChange(appearance.copy(theme = it))
                        }
                        if (wallpaper) {
                            SettingsRow(
                                VelinIcons.Contrast, stringResource(R.string.settings_wallpaper_colors),
                                stringResource(R.string.settings_wallpaper_colors_summary), colors.primaryContainer, colors.onPrimaryContainer,
                                ListItemDefaults.segmentedShapes(1, count),
                                trailing = { Switch(checked = appearance.wallpaperColors, onCheckedChange = null) },
                                toggle = appearance.wallpaperColors to { onAppearanceChange(appearance.copy(wallpaperColors = it)) },
                            )
                        }
                        SettingsRow(
                            VelinIcons.Visibility, stringResource(R.string.settings_display),
                            stringResource(R.string.settings_in_android), colors.secondaryContainer, colors.onSecondaryContainer,
                            ListItemDefaults.segmentedShapes(count - 2, count), trailing = { ExternalIcon() }, onClick = onDisplaySettings,
                        )
                        SettingsRow(
                            VelinIcons.Accessibility, stringResource(R.string.settings_accessibility),
                            stringResource(R.string.settings_in_android), colors.tertiaryContainer, colors.onTertiaryContainer,
                            ListItemDefaults.segmentedShapes(count - 1, count), trailing = { ExternalIcon() }, onClick = onAccessibilitySettings,
                        )
                    }
                }
                item {
                    SettingsGroup(stringResource(R.string.settings_privacy)) {
                        SettingsRow(
                            VelinIcons.Image, stringResource(R.string.settings_remote_images),
                            stringResource(R.string.settings_remote_images_summary), colors.secondaryContainer, colors.onSecondaryContainer,
                        )
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        SettingsRow(
                            VelinIcons.Info, stringResource(R.string.about_title),
                            stringResource(R.string.settings_about_summary), colors.surfaceContainerHighest, colors.onSurfaceVariant,
                            ListItemDefaults.segmentedShapes(0, 2), trailing = { ForwardIcon() }, onClick = onAbout,
                        )
                        SettingsRow(
                            VelinIcons.Logout, stringResource(if (signingOut) R.string.settings_signing_out else R.string.sign_out),
                            account.address.address, colors.surfaceContainerHighest, colors.onSurfaceVariant,
                            ListItemDefaults.segmentedShapes(1, 2), enabled = !signingOut, onClick = { confirmSignOut = true },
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemeChooser(theme: ThemeMode, shape: Shape, onChange: (ThemeMode) -> Unit) {
    val labels = mapOf(
        ThemeMode.System to stringResource(R.string.settings_theme_system),
        ThemeMode.Light to stringResource(R.string.settings_theme_light),
        ThemeMode.Dark to stringResource(R.string.settings_theme_dark),
    )
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = shape, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)) {
            Text(stringResource(R.string.settings_theme), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            Row(
                Modifier.fillMaxWidth().selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            ) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                    ToggleButton(
                        checked = theme == mode,
                        onCheckedChange = { onChange(mode) },
                        colors = ToggleButtonDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                        shapes = when (index) {
                            0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                            ThemeMode.entries.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                        },
                        modifier = Modifier.weight(1f).semantics { role = Role.RadioButton },
                    ) {
                        Text(labels.getValue(mode), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExternalIcon() = Icon(painterResource(VelinIcons.OpenInNew), contentDescription = null, Modifier.size(20.dp))

@Composable
private fun ForwardIcon() = Icon(
    painterResource(VelinIcons.ExpandMore),
    contentDescription = null,
    modifier = Modifier.rotate(if (LocalLayoutDirection.current == LayoutDirection.Rtl) 90f else -90f),
)

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, Modifier.padding(start = 8.dp).semantics { heading() }, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) { content() }
    }
}

/** [toggle] makes the whole row a switch: its value and change handler. */
@Composable
private fun SettingsRow(
    @DrawableRes icon: Int,
    title: String,
    summary: String,
    tileColor: Color,
    iconColor: Color,
    shapes: ListItemShapes = ListItemDefaults.segmentedShapes(0, 1),
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
    toggle: Pair<Boolean, (Boolean) -> Unit>? = null,
    onClick: (() -> Unit)? = null,
) {
    val tile: @Composable () -> Unit = {
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = tileColor,
            contentColor = iconColor,
        ) {
            Icon(painterResource(icon), contentDescription = null, modifier = Modifier.padding(8.dp).size(24.dp))
        }
    }
    val supporting: @Composable () -> Unit = { Text(summary) }
    val headline: @Composable () -> Unit = { Text(title, style = MaterialTheme.typography.titleMedium) }
    val colors = ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        selectedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
    )
    when {
        toggle != null -> SegmentedListItem(
            checked = toggle.first,
            onCheckedChange = toggle.second,
            modifier = Modifier.semantics { role = Role.Switch },
            enabled = enabled,
            shapes = shapes,
            colors = colors,
            leadingContent = tile,
            supportingContent = supporting,
            trailingContent = trailing,
            content = headline,
        )
        onClick != null -> SegmentedListItem(
            onClick = onClick,
            enabled = enabled,
            shapes = shapes,
            colors = colors,
            leadingContent = tile,
            supportingContent = supporting,
            trailingContent = trailing,
            content = headline,
        )
        else -> SegmentedListItem(
            shapes = shapes,
            colors = colors,
            leadingContent = tile,
            supportingContent = supporting,
            trailingContent = trailing,
            content = headline,
        )
    }
}
