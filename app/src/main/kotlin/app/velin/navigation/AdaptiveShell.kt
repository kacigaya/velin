package app.velin.navigation

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.DrawerState
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.velin.core.designsystem.icon.VelinIcons
import app.velin.feature.mail.R as MailR

@Composable
fun AdaptiveShell(
    drawerState: DrawerState,
    showRail: Boolean,
    useModalFolders: Boolean,
    expanded: Boolean,
    collapseProgress: Float,
    navigationEnabled: Boolean,
    onMenu: () -> Unit,
    onCompose: () -> Unit,
    railItems: @Composable () -> Unit,
    folderPane: @Composable (showAccount: Boolean) -> Unit,
    content: @Composable () -> Unit,
) = ModalNavigationDrawer(
    drawerState = drawerState,
    gesturesEnabled = useModalFolders && drawerState.isOpen,
    drawerContent = {
        ModalDrawerSheet(
            drawerState = drawerState,
            modifier = Modifier.width(320.dp),
            windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        ) { if (useModalFolders) folderPane(true) }
    },
) {
    Row {
        if (showRail) {
            Box(Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec())) {
                if (expanded) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.width(ExpandedFoldersWidth + (FolderRailWidth - ExpandedFoldersWidth) * collapseProgress)
                            .fillMaxHeight()
                            .clipToBounds(),
                    ) {
                        Column(
                            Modifier
                                .graphicsLayer { alpha = 1f - collapseProgress }
                                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)),
                        ) {
                            Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))) {
                                RailHeader(expanded = true, navigationEnabled, onMenu, onCompose)
                            }
                            folderPane(false)
                        }
                    }
                } else {
                    WideNavigationRail(
                        header = { RailHeader(expanded = false, navigationEnabled, onMenu, onCompose) },
                        content = railItems,
                    )
                }
            }
        }
        Box(
            Modifier.weight(1f)
                .consumeWindowInsets(
                    if (showRail) WindowInsets.safeDrawing.only(WindowInsetsSides.Start) else WindowInsets(0),
                ),
        ) { content() }
    }
}

@Composable
private fun RailHeader(expanded: Boolean, enabled: Boolean, onMenu: () -> Unit, onCompose: () -> Unit) {
    val composeLabel = stringResource(MailR.string.mailbox_compose)
    Column(
        (if (expanded) Modifier.padding(start = 16.dp) else Modifier.width(FolderRailWidth)).padding(bottom = 8.dp),
        horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally,
    ) {
        IconButton(onClick = onMenu, enabled = enabled) {
            Icon(
                painterResource(if (expanded) VelinIcons.Close else VelinIcons.Menu),
                stringResource(if (expanded) MailR.string.folders_close else MailR.string.mailbox_open_folders),
            )
        }
        if (enabled) {
            ExtendedFloatingActionButton(
                text = { Text(composeLabel) },
                icon = { Icon(painterResource(VelinIcons.Edit), contentDescription = null) },
                onClick = onCompose,
                expanded = expanded,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.semantics { contentDescription = composeLabel },
            )
        } else {
            FilledIconButton(onClick = onCompose, enabled = false, modifier = Modifier.size(56.dp)) {
                Icon(painterResource(VelinIcons.Edit), contentDescription = composeLabel)
            }
        }
    }
}

internal val FolderRailWidth = 96.dp

/** Width of the folder pane when it is expanded over the rail. */
private val ExpandedFoldersWidth = 280.dp
