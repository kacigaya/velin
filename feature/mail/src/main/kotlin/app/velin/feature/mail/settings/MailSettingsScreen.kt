package app.velin.feature.mail.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.kit.ui.SettingsGroup
import app.kit.ui.SettingsRow
import app.velin.core.designsystem.icon.VelinIcons
import app.velin.core.domain.InboxRuleField
import app.velin.core.domain.InboxRuleProblem
import app.velin.core.domain.SignatureType
import app.velin.feature.mail.R
import app.velin.feature.mail.mailbox.folderName
import app.velin.feature.mail.model.FolderKind
import app.velin.feature.mail.model.FolderUi

/** The three mail settings pages, each reached from its own row in Settings. */
enum class MailSettingsPage { Signature, Senders, InboxRules }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MailSettingsScreen(
    page: MailSettingsPage,
    state: MailSettingsUiState,
    onEvent: (MailSettingsEvent) -> Unit,
    ruleProblem: (InboxRuleField, String) -> InboxRuleProblem?,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val title = stringResource(when (page) {
        MailSettingsPage.Signature -> R.string.signature_title
        MailSettingsPage.Senders -> R.string.senders_title
        MailSettingsPage.InboxRules -> R.string.rules_title
    })
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(title, Modifier.semantics { heading() }) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(VelinIcons.ArrowBack), stringResource(R.string.mail_settings_back))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
            when {
                state.loading -> LoadingIndicator(Modifier.padding(top = 48.dp))
                state.failed -> Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(R.string.mail_settings_load_failed), style = MaterialTheme.typography.bodyLarge)
                    Button(onClick = { onEvent(MailSettingsEvent.Retry) }) { Text(stringResource(R.string.mail_settings_retry)) }
                }
                else -> LazyColumn(
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    when (page) {
                        MailSettingsPage.Signature -> signaturePage(state, onEvent)
                        MailSettingsPage.Senders -> sendersPage(state, onEvent)
                        MailSettingsPage.InboxRules -> rulesPage(state, onEvent, ruleProblem)
                    }
                }
            }
        }
    }
}

@Composable
private fun Note(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))

private fun LazyListScope.signaturePage(state: MailSettingsUiState, onEvent: (MailSettingsEvent) -> Unit) {
    item {
        var type by rememberSaveable(state.signatureType) { mutableStateOf(state.signatureType) }
        var text by rememberSaveable(state.customSignature) { mutableStateOf(state.customSignature) }
        val options = listOf(
            Triple(SignatureType.Default, R.string.signature_default, R.string.signature_default_summary),
            Triple(SignatureType.Custom, R.string.signature_custom, R.string.signature_custom_summary),
            Triple(SignatureType.None, R.string.signature_none, R.string.signature_none_summary),
        )
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsGroup(Modifier.selectableGroup(), title = stringResource(R.string.signature_type)) {
                options.forEachIndexed { index, (option, label, summary) ->
                    RadioRow(stringResource(label), type == option, index, options.size, summary = stringResource(summary)) {
                        type = option
                    }
                }
            }
            if (type == SignatureType.Custom) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(stringResource(R.string.signature_text)) },
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Note(stringResource(R.string.signature_plain_note))
            }
            Button(
                onClick = { onEvent(MailSettingsEvent.SaveSignature(type, text)) },
                enabled = !state.saving && (type != state.signatureType || (type == SignatureType.Custom && text != state.customSignature)),
                modifier = Modifier.align(Alignment.End),
            ) { Text(stringResource(R.string.mail_settings_save)) }
        }
    }
}

private fun LazyListScope.sendersPage(state: MailSettingsUiState, onEvent: (MailSettingsEvent) -> Unit) {
    val own = state.senders.filter { it.editable }
    if (own.isNotEmpty()) item {
        SettingsGroup(Modifier.selectableGroup(), title = stringResource(R.string.senders_default)) {
            own.forEachIndexed { index, sender ->
                RadioRow(sender.address, sender.address == state.defaultSender, index, own.size, enabled = !state.saving) {
                    if (sender.address != state.defaultSender) onEvent(MailSettingsEvent.SetDefaultSender(sender.address))
                }
            }
        }
    }
    item {
        var editing by rememberSaveable { mutableStateOf<String?>(null) }
        SettingsGroup(title = stringResource(R.string.senders_names)) {
            state.senders.forEachIndexed { index, sender ->
                SettingsRow(
                    title = sender.name.ifBlank { stringResource(R.string.senders_no_name) },
                    summary = if (sender.editable) sender.address else sender.address + "\n" + stringResource(R.string.senders_shared),
                    icon = painterResource(VelinIcons.Edit),
                    index = index,
                    count = state.senders.size,
                    enabled = sender.editable && !state.saving,
                    onClick = if (sender.editable) ({ editing = sender.address }) else null,
                )
            }
        }
        val address = editing
        val sender = state.senders.firstOrNull { it.address == address }
        if (sender != null) NameDialog(sender, onDismiss = { editing = null }) { name ->
            editing = null
            onEvent(MailSettingsEvent.SetSenderName(sender.address, name))
        }
    }
    item { Note(stringResource(R.string.senders_aliases_note)) }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun RadioRow(title: String, selected: Boolean, index: Int, count: Int, enabled: Boolean = true, summary: String? = null,
    onSelect: () -> Unit) {
    SettingsRow(
        title = title,
        modifier = Modifier.clip(ListItemDefaults.segmentedShapes(index, count).shape)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect),
        summary = summary,
        index = index,
        count = count,
        enabled = enabled,
        trailing = { RadioButton(selected = selected, onClick = null) },
    )
}

@Composable
private fun NameDialog(sender: SenderNameUi, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable(sender.address) { mutableStateOf(sender.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.senders_edit_name)) },
        text = {
            OutlinedTextField(value = name, onValueChange = { name = it.take(MAX_NAME) }, singleLine = true,
                label = { Text(stringResource(R.string.senders_edit_for, sender.address)) })
        },
        confirmButton = { TextButton(onClick = { onSave(name) }) { Text(stringResource(R.string.mail_settings_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.mail_settings_cancel)) } },
    )
}

private fun LazyListScope.rulesPage(state: MailSettingsUiState, onEvent: (MailSettingsEvent) -> Unit,
    ruleProblem: (InboxRuleField, String) -> InboxRuleProblem?) {
    if (!state.rulesAvailable) item { Note(stringResource(R.string.rules_paid_only)) }
    item {
        var deleting by rememberSaveable { mutableStateOf<String?>(null) }
        SettingsGroup {
            if (state.rules.isEmpty()) SettingsRow(title = stringResource(R.string.rules_empty), icon = painterResource(VelinIcons.Inbox))
            state.rules.forEachIndexed { index, rule ->
                val folder = rule.folder?.let { folderName(it) } ?: stringResource(R.string.rules_deleted_folder)
                SettingsRow(
                    title = rule.value,
                    summary = stringResource(R.string.rules_rule_summary, stringResource(rule.field.label()), folder),
                    icon = painterResource(VelinIcons.Folder),
                    index = index,
                    count = state.rules.size,
                    trailing = {
                        IconButton(onClick = { deleting = rule.id }, enabled = !state.saving) {
                            Icon(painterResource(VelinIcons.Delete), stringResource(R.string.rules_delete))
                        }
                    },
                )
            }
        }
        if (deleting != null) AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.rules_delete_title)) },
            text = { Text(stringResource(R.string.rules_delete_body)) },
            confirmButton = {
                TextButton(onClick = { deleting?.let { onEvent(MailSettingsEvent.RemoveRule(it)) }; deleting = null }) {
                    Text(stringResource(R.string.rules_delete))
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.mail_settings_cancel)) } },
        )
    }
    if (state.rulesAvailable) item {
        var adding by rememberSaveable { mutableStateOf(false) }
        OutlinedButton(onClick = { adding = true }, enabled = !state.saving && state.folders.isNotEmpty()) {
            Icon(painterResource(VelinIcons.Add), contentDescription = null)
            Text(stringResource(R.string.rules_add), Modifier.padding(start = 8.dp))
        }
        if (adding && state.folders.isNotEmpty()) AddRuleDialog(state.folders, ruleProblem, onDismiss = { adding = false }) {
            adding = false
            onEvent(it)
        }
    }
    item { Note(stringResource(R.string.rules_note)) }
}

private fun InboxRuleField.label(): Int = when (this) {
    InboxRuleField.From -> R.string.rules_field_from
    InboxRuleField.To -> R.string.rules_field_to
    InboxRuleField.Cc -> R.string.rules_field_cc
    InboxRuleField.Bcc -> R.string.rules_field_bcc
    InboxRuleField.SubjectContains -> R.string.rules_field_subject
    InboxRuleField.HeaderContains -> R.string.rules_field_header
}

private fun InboxRuleProblem.label(): Int = when (this) {
    InboxRuleProblem.EmptyValue -> R.string.rules_problem_empty
    InboxRuleProblem.InvalidRegularExpression -> R.string.rules_problem_regex
    InboxRuleProblem.InvalidAddress -> R.string.rules_problem_address
    InboxRuleProblem.AlreadyExists -> R.string.rules_problem_exists
}

@Composable
private fun AddRuleDialog(folders: List<FolderUi>, ruleProblem: (InboxRuleField, String) -> InboxRuleProblem?,
    onDismiss: () -> Unit, onAdd: (MailSettingsEvent.AddRule) -> Unit) {
    var field by rememberSaveable { mutableStateOf(InboxRuleField.From) }
    var value by rememberSaveable { mutableStateOf("") }
    // AddInboxRuleDialog.ts starts with Archive.
    var folderId by rememberSaveable { mutableStateOf((folders.firstOrNull { it.kind == FolderKind.Archive } ?: folders.first()).id) }
    var neverSpam by rememberSaveable { mutableStateOf(false) }
    var tried by rememberSaveable { mutableStateOf(false) }
    val problem = ruleProblem(field, value)
    val folder = folders.firstOrNull { it.id == folderId } ?: folders.first()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rules_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Picker(stringResource(R.string.rules_field), stringResource(field.label()), InboxRuleField.entries) { option, close ->
                    DropdownMenuItem(text = { Text(stringResource(option.label())) }, onClick = { field = option; close() })
                }
                val text = field == InboxRuleField.SubjectContains || field == InboxRuleField.HeaderContains
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    label = { Text(stringResource(R.string.rules_value)) },
                    singleLine = true,
                    isError = tried && problem != null,
                    supportingText = {
                        Text(stringResource(if (tried && problem != null) problem.label()
                            else if (text) R.string.rules_value_text_help else R.string.rules_value_address_help))
                    },
                )
                Picker(stringResource(R.string.rules_target), folderName(folder), folders) { option, close ->
                    DropdownMenuItem(text = { Text(folderName(option)) }, onClick = { folderId = option.id; close() })
                }
                // AddInboxRuleDialog.ts hides the choice for Spam: such a rule always skips the filter.
                if (folder.kind != FolderKind.Spam) Row(
                    Modifier.fillMaxWidth().toggleable(value = neverSpam, role = Role.Checkbox, onValueChange = { neverSpam = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = neverSpam, onCheckedChange = null)
                    Text(stringResource(R.string.rules_never_spam), Modifier.padding(start = 12.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                tried = true
                if (problem == null) onAdd(MailSettingsEvent.AddRule(field, value, folder.id, neverSpam || folder.kind == FolderKind.Spam))
            }) { Text(stringResource(R.string.mail_settings_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.mail_settings_cancel)) } },
    )
}

@Composable
private fun <T> Picker(label: String, selected: String, options: List<T>,
    item: @Composable (option: T, close: () -> Unit) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelMedium)
                Text(selected, style = MaterialTheme.typography.bodyLarge)
            }
            Icon(painterResource(VelinIcons.ExpandMore), contentDescription = null)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option -> item(option) { open = false } }
        }
    }
}

private const val MAX_NAME = 256
