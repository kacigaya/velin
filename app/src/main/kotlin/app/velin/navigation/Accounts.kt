package app.velin.navigation

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.velin.R
import app.velin.core.domain.Account
import app.velin.core.domain.AccountId
import app.velin.core.domain.ElementId
import app.velin.core.notifications.OpenMail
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

internal class TapSwitch {
    sealed interface Step {
        data object Wait : Step
        data object Drop : Step
        data class Open(val account: AccountId) : Step
    }

    private var switchedFor: OpenMail? = null

    fun next(request: OpenMail, open: AccountId, saved: List<Account>, composing: Boolean): Step = when {
        request.account == open.value.value -> Step.Wait.also { switchedFor = null }
        switchedFor == request || saved.none { it.id.value.value == request.account } -> Step.Drop.also { switchedFor = null }
        composing -> Step.Wait
        else -> Step.Open(AccountId(ElementId(request.account))).also { switchedFor = request }
    }
}
