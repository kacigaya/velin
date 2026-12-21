package app.velin.feature.mail.settings

import app.velin.core.domain.AccountId
import app.velin.core.domain.Address
import app.velin.core.domain.Failure
import app.velin.core.domain.FolderId
import app.velin.core.domain.FolderKind
import app.velin.core.domain.InboxRule
import app.velin.core.domain.InboxRuleField
import app.velin.core.domain.InboxRuleId
import app.velin.core.domain.InboxRuleProblem
import app.velin.core.domain.MailSettings
import app.velin.core.domain.Outcome
import app.velin.core.domain.SenderAlias
import app.velin.core.domain.SettingsRepository
import app.velin.core.domain.SignatureType
import app.velin.feature.mail.FakeMailbox
import app.velin.feature.mail.folder
import app.velin.feature.mail.testAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MailSettingsViewModelTest {
    private val news = folder("news", FolderKind.Custom)
    private val mailbox = FakeMailbox(listOf(folder("inbox", FolderKind.Inbox), news)).also {
        it.senderList.value = listOf(SenderAlias(Address("alex@tuta.com", "Alex"), true), SenderAlias(Address("team@tuta.com", "Team"), true))
    }

    private class FakeSettings : SettingsRepository {
        val value = MutableStateFlow<MailSettings?>(null)
        var result: Outcome<MailSettings> = Outcome.Failed(Failure.Offline)
        val calls = mutableListOf<String>()
        override fun settings(account: AccountId): Flow<MailSettings?> = value
        override suspend fun refresh(account: AccountId): Outcome<MailSettings> {
            calls += "refresh"
            (result as? Outcome.Success)?.let { value.value = it.value }
            return result
        }
        override suspend fun setSignature(account: AccountId, type: SignatureType, customText: String): Outcome<Unit> {
            calls += "signature:$type:$customText"; return Outcome.Success(Unit)
        }
        override suspend fun setDefaultSender(account: AccountId, address: String): Outcome<Unit> { calls += "default:$address"; return Outcome.Success(Unit) }
        override suspend fun setSenderName(account: AccountId, address: String, name: String): Outcome<Unit> {
            calls += "name:$address:$name"; return Outcome.Failed(Failure.Offline)
        }
        override suspend fun addInboxRule(account: AccountId, field: InboxRuleField, value: String, target: FolderId,
            excludeFromSpamFilter: Boolean): Outcome<Unit> { calls += "add:$field:$value:${target.value.element.value}:$excludeFromSpamFilter"; return Outcome.Success(Unit) }
        override suspend fun removeInboxRule(account: AccountId, id: InboxRuleId): Outcome<Unit> { calls += "remove:${id.value}"; return Outcome.Success(Unit) }
    }

    @After fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(settings: SettingsRepository) = run {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        MailSettingsViewModel(testAccount, settings, mailbox).also { vm ->
            backgroundScope.launch { vm.state.collect {} }
            runCurrent()
        }
    }

    private val loaded = MailSettings(SignatureType.Custom, "Alex", "alex@tuta.com", listOf("alex@tuta.com"),
        listOf(InboxRule(InboxRuleId("r1"), InboxRuleField.From, "news@example.com", news.id, false)), true)

    @Test
    fun loadFailureCanBeRetried() = runTest {
        val settings = FakeSettings()
        val vm = viewModel(settings)
        assertTrue(vm.state.value.failed)
        assertEquals(MailSettingsEffect.Failed(Failure.Offline), vm.effects.first())
        settings.result = Outcome.Success(loaded)
        vm.onEvent(MailSettingsEvent.Retry)
        runCurrent()
        val state = vm.state.value
        assertFalse(state.failed || state.loading)
        assertEquals(listOf(SenderNameUi("alex@tuta.com", "Alex", true), SenderNameUi("team@tuta.com", "Team", false)), state.senders)
        assertEquals("news", state.rules.single().folder?.name)
        assertEquals(2, state.folders.size)
    }

    @Test
    fun changesSaveAndReportTheirResult() = runTest {
        val settings = FakeSettings().apply { result = Outcome.Success(loaded) }
        val vm = viewModel(settings)
        vm.onEvent(MailSettingsEvent.SaveSignature(SignatureType.Custom, "Alex\nVelin"))
        runCurrent()
        assertEquals(MailSettingsEffect.Saved, vm.effects.first())
        vm.onEvent(MailSettingsEvent.SetSenderName("alex@tuta.com", "  Alex M "))
        runCurrent()
        assertEquals(MailSettingsEffect.Failed(Failure.Offline), vm.effects.first())
        vm.onEvent(MailSettingsEvent.AddRule(InboxRuleField.SubjectContains, "Invoice", "folders/news", true))
        runCurrent()
        vm.onEvent(MailSettingsEvent.RemoveRule("r1"))
        runCurrent()
        assertEquals(listOf("refresh", "signature:Custom:Alex\nVelin", "name:alex@tuta.com:Alex M", "add:SubjectContains:Invoice:news:true",
            "remove:r1"), settings.calls)
    }

    @Test
    fun ruleProblemsUseTheLoadedRules() = runTest {
        val vm = viewModel(FakeSettings().apply { result = Outcome.Success(loaded) })
        assertEquals(InboxRuleProblem.AlreadyExists, vm.ruleProblem(InboxRuleField.From, "News@Example.com"))
        assertNull(vm.ruleProblem(InboxRuleField.To, "news@example.com"))
    }
}
