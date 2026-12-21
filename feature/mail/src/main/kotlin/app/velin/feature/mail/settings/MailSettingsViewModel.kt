package app.velin.feature.mail.settings

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.velin.core.domain.Account
import app.velin.core.domain.Failure
import app.velin.core.domain.FolderId
import app.velin.core.domain.InboxRuleField
import app.velin.core.domain.InboxRuleId
import app.velin.core.domain.InboxRuleProblem
import app.velin.core.domain.MailboxRepository
import app.velin.core.domain.Outcome
import app.velin.core.domain.SettingsRepository
import app.velin.core.domain.SignatureType
import app.velin.core.domain.inboxRuleProblem
import app.velin.feature.mail.model.FolderUi
import app.velin.feature.mail.model.entityIdOf
import app.velin.feature.mail.model.toUi
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class SenderNameUi(val address: String, val name: String, val editable: Boolean)

@Immutable
data class InboxRuleUi(val id: String, val field: InboxRuleField, val value: String, val folder: FolderUi?,
    val excludeFromSpamFilter: Boolean)

@Immutable
data class MailSettingsUiState(
    val loading: Boolean = true,
    val failed: Boolean = false,
    val saving: Boolean = false,
    val signatureType: SignatureType = SignatureType.Default,
    /** The saved custom signature as plain text. */
    val customSignature: String = "",
    val defaultSender: String? = null,
    val senders: ImmutableList<SenderNameUi> = persistentListOf(),
    val rules: ImmutableList<InboxRuleUi> = persistentListOf(),
    val rulesAvailable: Boolean = false,
    /** Folders an inbox rule can move mail to. */
    val folders: ImmutableList<FolderUi> = persistentListOf(),
)

sealed interface MailSettingsEvent {
    data object Retry : MailSettingsEvent
    data class SaveSignature(val type: SignatureType, val customText: String) : MailSettingsEvent
    data class SetDefaultSender(val address: String) : MailSettingsEvent
    data class SetSenderName(val address: String, val name: String) : MailSettingsEvent
    data class AddRule(val field: InboxRuleField, val value: String, val folderId: String, val excludeFromSpamFilter: Boolean) : MailSettingsEvent
    data class RemoveRule(val id: String) : MailSettingsEvent
}

sealed interface MailSettingsEffect {
    data object Saved : MailSettingsEffect
    data class Failed(val failure: Failure) : MailSettingsEffect
}

/** Signature, sender names, default sender and inbox rules of [account]. Each change saves at once. */
class MailSettingsViewModel(
    private val account: Account,
    private val settings: SettingsRepository,
    mailbox: MailboxRepository,
) : ViewModel() {
    private val loading = MutableStateFlow(true)
    private val failed = MutableStateFlow(false)
    private val saving = MutableStateFlow(false)
    private val effectChannel = Channel<MailSettingsEffect>(Channel.BUFFERED)
    val effects: Flow<MailSettingsEffect> = effectChannel.receiveAsFlow()

    val state: StateFlow<MailSettingsUiState> = combine(
        settings.settings(account.id),
        mailbox.senders(account.id),
        mailbox.folders(account.id),
        combine(loading, failed, saving, ::Triple),
    ) { loaded, senders, folders, (isLoading, hasFailed, isSaving) ->
        // AddInboxRuleDialog.ts offers every folder of the mailbox.
        val targets = folders
        if (loaded == null) return@combine MailSettingsUiState(loading = isLoading, failed = hasFailed, folders = targets.map { it.toUi() }.toImmutableList())
        MailSettingsUiState(
            loading = false,
            failed = false,
            saving = isSaving,
            signatureType = loaded.signatureType,
            customSignature = loaded.customSignature,
            defaultSender = loaded.defaultSender,
            senders = senders.filter { it.enabled }.map { alias ->
                SenderNameUi(alias.address.address, alias.address.name, alias.address.address in loaded.ownAddresses)
            }.toImmutableList(),
            rules = loaded.inboxRules.map { rule ->
                InboxRuleUi(rule.id.value, rule.field, rule.value, folders.firstOrNull { it.id == rule.target }?.toUi(), rule.excludeFromSpamFilter)
            }.toImmutableList(),
            rulesAvailable = loaded.inboxRulesAvailable,
            folders = targets.map { it.toUi() }.toImmutableList(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MailSettingsUiState())

    init { load() }

    /** Null when a rule with these values can be saved. */
    fun ruleProblem(field: InboxRuleField, value: String): InboxRuleProblem? {
        val current = state.value.rules.map {
            app.velin.core.domain.InboxRule(InboxRuleId(it.id), it.field, it.value, PLACEHOLDER_FOLDER, it.excludeFromSpamFilter)
        }
        return inboxRuleProblem(field, value, current)
    }

    fun onEvent(event: MailSettingsEvent) {
        when (event) {
            MailSettingsEvent.Retry -> load()
            is MailSettingsEvent.SaveSignature -> save { settings.setSignature(account.id, event.type, event.customText) }
            is MailSettingsEvent.SetDefaultSender -> save { settings.setDefaultSender(account.id, event.address) }
            is MailSettingsEvent.SetSenderName -> save { settings.setSenderName(account.id, event.address, event.name.trim()) }
            is MailSettingsEvent.AddRule -> save {
                settings.addInboxRule(account.id, event.field, event.value, FolderId(entityIdOf(event.folderId)), event.excludeFromSpamFilter)
            }
            is MailSettingsEvent.RemoveRule -> save { settings.removeInboxRule(account.id, InboxRuleId(event.id)) }
        }
    }

    private fun load() = viewModelScope.launch {
        loading.value = true
        failed.value = false
        val result = settings.refresh(account.id)
        failed.value = result is Outcome.Failed
        loading.value = false
        if (result is Outcome.Failed) effectChannel.send(MailSettingsEffect.Failed(result.failure))
    }

    private fun save(write: suspend () -> Outcome<Unit>) {
        if (saving.value) return
        saving.value = true
        viewModelScope.launch {
            try {
                effectChannel.send(when (val result = write()) {
                    is Outcome.Success -> MailSettingsEffect.Saved
                    is Outcome.Failed -> MailSettingsEffect.Failed(result.failure)
                })
            } finally { saving.value = false }
        }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
        val PLACEHOLDER_FOLDER = FolderId(entityIdOf("rule/target"))
    }
}
