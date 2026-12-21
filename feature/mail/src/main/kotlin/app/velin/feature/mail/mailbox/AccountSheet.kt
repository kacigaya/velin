package app.velin.feature.mail.mailbox

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.velin.core.designsystem.component.SenderAvatar
import app.velin.core.designsystem.icon.VelinIcons
import app.velin.feature.mail.R
import app.velin.feature.mail.model.AccountUi

/**
 * The accounts signed in on this device. A tap on another account opens it without its password. Sign-out of
 * another account leaves the open one as it is.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AccountSheet(
    current: AccountUi,
    others: List<AccountUi>,
    onSwitch: (AccountUi) -> Unit,
    onAdd: () -> Unit,
    onSignOut: (AccountUi) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = expandedSheetState()) {
        SheetTitle(stringResource(R.string.accounts_title))
        LazyColumn(Modifier.navigationBarsPadding()) {
            item(key = current.id) {
                ListItem(
                    leadingContent = { SenderAvatar(name = current.displayName, address = current.address) },
                    supportingContent = { Text(stringResource(R.string.accounts_current)) },
                    trailingContent = { Icon(painterResource(VelinIcons.Check), contentDescription = null) },
                    colors = colors,
                ) { Text(current.address, maxLines = 1) }
            }
            items(others, key = { it.id }) { account ->
                ListItem(
                    onClick = { onSwitch(account) },
                    leadingContent = { SenderAvatar(name = account.displayName, address = account.address) },
                    trailingContent = {
                        IconButton(onClick = { onSignOut(account) }) {
                            Icon(painterResource(VelinIcons.Logout), stringResource(R.string.accounts_sign_out, account.address))
                        }
                    },
                    colors = colors,
                ) { Text(account.address, maxLines = 1) }
            }
            item(key = "add") {
                ListItem(
                    onClick = onAdd,
                    leadingContent = { Icon(painterResource(VelinIcons.Add), contentDescription = null) },
                    colors = colors,
                ) { Text(stringResource(R.string.accounts_add)) }
            }
        }
    }
}
