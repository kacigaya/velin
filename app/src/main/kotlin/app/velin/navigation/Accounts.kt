package app.velin.navigation

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.velin.R
import app.velin.core.domain.Account
import app.velin.feature.mail.model.AccountUi

internal fun Account.toUi() = AccountUi(id.value.value, address.name, address.address)

/** Sign-out of an account that is not open. The open account stays as it is. */
@Composable
internal fun SignOutAccountDialog(address: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_sign_out_title)) },
        text = { Text(stringResource(R.string.accounts_sign_out_body, address)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.sign_out)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_cancel)) } },
    )
}
