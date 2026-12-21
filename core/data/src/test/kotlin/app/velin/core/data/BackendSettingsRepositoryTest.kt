package app.velin.core.data

import app.velin.core.domain.*
import app.velin.core.html.MailHtmlSanitizer
import app.velin.core.network.EntityChange
import app.velin.core.network.EntityOperation
import app.velin.core.sdk.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BackendSettingsRepositoryTest {
    private val account = AccountId(ElementId("user"))
    private fun id(list: String, element: String) = EntityId(ListId(list), ElementId(element))
    private val inbox = Folder(FolderId(id("sets", "inbox")), "Inbox", FolderKind.Inbox, 0)
    private val spam = Folder(FolderId(id("sets", "spam")), "Spam", FolderKind.Spam, 0)
    private val news = Folder(FolderId(id("sets", "news")), "News", FolderKind.Custom, 0)

    private class FakeSettings(var read: ReadMailSettings) : SdkMailSettings {
        val writes = mutableListOf<String>()
        val mails = mutableMapOf<ReadId, ReadRuleMail>()
        var fail: SdkException? = null
        override suspend fun settings(): ReadMailSettings { fail?.let { throw it }; return read }
        override suspend fun setSignature(type: Long, html: String) { writes += "signature:$type:$html"; read = read.copy(signatureType = type, customSignature = html) }
        override suspend fun setDefaultSender(address: String) { writes += "default:$address"; read = read.copy(defaultSender = address) }
        override suspend fun setSenderName(address: String, name: String) { writes += "name:$address:$name" }
        override suspend fun addInboxRule(type: String, value: String, target: ReadId, excludeFromSpam: Boolean): String {
            writes += "add:$type:$value:${target.element}:$excludeFromSpam"
            return "new"
        }
        override suspend fun removeInboxRule(id: String) { writes += "remove:$id" }
        override suspend fun ruleMail(id: ReadId): ReadRuleMail { writes += "read:${id.element}"; return mails.getValue(id) }
    }

    private class Reader(val fake: FakeSettings) : SdkMailReader {
        override val settings: SdkMailSettings get() = fake
        override suspend fun folders(): List<ReadFolder> = emptyList()
        override suspend fun unread(folder: ReadFolder): Long = 0
        override suspend fun entries(list: String, cursor: String?): List<ReadEntry> = emptyList()
        override suspend fun summary(id: ReadId): ReadSummary = throw SdkException(SdkFailure.Protocol)
    }

    private val rule = ReadInboxRule("r1", "0", "news@example.com", ReadId("sets", "news"), false)
    private fun settings(rules: List<ReadInboxRule> = listOf(rule), paid: Boolean = true) =
        ReadMailSettings(1, "<b>Hi</b> there", null, paid, rules, listOf("me@tuta.com", "alias@tuta.com"), "me@tuta.com")

    private class Harness(val fake: FakeSettings, val repository: BackendSettingsRepository, val moves: MutableList<Pair<MailId, FolderId>>,
        val senderReloads: MutableList<AccountId>)

    private fun harness(read: ReadMailSettings = settings(), folders: List<Folder> = listOf(inbox, spam, news)): Harness {
        val fake = FakeSettings(read)
        val moves = mutableListOf<Pair<MailId, FolderId>>()
        val reloads = mutableListOf<AccountId>()
        val repository = BackendSettingsRepository(object : SessionReadAccess {
            override suspend fun <T> read(account: AccountId, operation: suspend (SdkMailReader) -> Outcome<T>): Outcome<T> =
                operation(Reader(fake))
        }, { MutableStateFlow(folders) }, { _, ids, target -> ids.forEach { moves += it to target }; Outcome.Success(Unit) }) { reloads += it }
        return Harness(fake, repository, moves, reloads)
    }

    private fun ruleMail(id: String, sender: String = "news@example.com", sets: List<ReadId> = listOf(ReadId("sets", "inbox")),
        processNeeded: Boolean = true, state: Long = 1, phishing: Long = 0, decrypted: Boolean = true) =
        ReadRuleMail(ReadId("mails", id), sender, null, "Weekly", emptyList(), emptyList(), emptyList(), null, processNeeded, state,
            phishing, sets, decrypted)

    @Test
    fun refreshMapsSettingsAndSanitizesTheSignature() = runBlocking {
        val h = harness(settings().copy(customSignature = "<p onclick=\"x()\">Hi<script>alert(1)</script></p>", defaultSender = "gone@tuta.com"))
        val loaded = (h.repository.refresh(account) as Outcome.Success).value
        assertEquals(SignatureType.Custom, loaded.signatureType)
        assertEquals("Hi", loaded.customSignature.trim())
        // A default sender that is no longer enabled falls back to the primary address.
        assertEquals("me@tuta.com", loaded.defaultSender)
        assertEquals(listOf(InboxRule(InboxRuleId("r1"), InboxRuleField.From, "news@example.com", news.id, false)), loaded.inboxRules)
        assertEquals(loaded, h.repository.settings(account).first())
    }

    @Test
    fun signatureTextKeepsStoredHtmlUntilItChanges() = runBlocking {
        val h = harness()
        h.repository.refresh(account)
        h.repository.setSignature(account, SignatureType.None, "ignored")
        h.repository.setSignature(account, SignatureType.Custom, "Hi there")
        h.repository.setSignature(account, SignatureType.Custom, "Bye <you>\nsee you")
        assertEquals(listOf("signature:2:<b>Hi</b> there", "signature:1:<b>Hi</b> there", "signature:1:Bye &lt;you&gt;<br>see you"), h.fake.writes)
    }

    @Test
    fun senderChangesAreLimitedToOwnAddressesAndReloadSenders() = runBlocking {
        val h = harness()
        h.repository.refresh(account)
        assertTrue(h.repository.setDefaultSender(account, "shared@tuta.com") is Outcome.Failed)
        assertTrue(h.repository.setSenderName(account, "alias@tuta.com", "Alias") is Outcome.Success)
        assertTrue(h.repository.setDefaultSender(account, "alias@tuta.com") is Outcome.Success)
        assertEquals(listOf("name:alias@tuta.com:Alias", "default:alias@tuta.com"), h.fake.writes)
        assertEquals(2, h.senderReloads.size)
    }

    @Test
    fun rulesAreCleanedCheckedAndSpamRulesSkipTheFilter() = runBlocking {
        val h = harness()
        h.repository.refresh(account)
        assertTrue(h.repository.addInboxRule(account, InboxRuleField.From, " News@Example.com", news.id, false) is Outcome.Failed)
        assertTrue(h.repository.addInboxRule(account, InboxRuleField.From, "x@example.com", FolderId(id("sets", "missing")), false) is Outcome.Failed)
        h.repository.addInboxRule(account, InboxRuleField.From, " Spam@Example.com ", spam.id, false)
        h.repository.addInboxRule(account, InboxRuleField.SubjectContains, " Invoice ", news.id, true)
        h.repository.removeInboxRule(account, InboxRuleId("r1"))
        assertEquals(listOf("add:0:spam@example.com:spam:true", "add:4: Invoice :news:true", "remove:r1"), h.fake.writes)
        val free = harness(settings(paid = false))
        free.repository.refresh(account)
        assertTrue(free.repository.addInboxRule(account, InboxRuleField.From, "a@example.com", news.id, false) is Outcome.Failed)
        assertTrue(free.fake.writes.isEmpty())
    }

    @Test
    fun ruleTargetFollowsUpstreamGatesWithoutTheSpamClassifier() {
        val read = settings(listOf(rule, rule.copy(id = "r2", type = "4", value = "Skip", excludeFromSpam = true)))
        val loaded = MailSettings(SignatureType.None, "", null, emptyList(), listOf(
            InboxRule(InboxRuleId("r1"), InboxRuleField.From, "news@example.com", news.id, false),
            InboxRule(InboxRuleId("r2"), InboxRuleField.SubjectContains, "Skip", news.id, true)), true)
        val folders = listOf(inbox, spam, news)
        assertEquals(news.id, inboxRuleTarget(ruleMail("a"), loaded, folders))
        // State 4 is unprocessed too; processed, unflagged or undecryptable mail is left alone.
        assertEquals(news.id, inboxRuleTarget(ruleMail("a", state = 4), loaded, folders))
        assertNull(inboxRuleTarget(ruleMail("a", state = 0), loaded, folders))
        assertNull(inboxRuleTarget(ruleMail("a", processNeeded = false), loaded, folders))
        assertNull(inboxRuleTarget(ruleMail("a", decrypted = false), loaded, folders))
        assertNull(inboxRuleTarget(ruleMail("a"), loaded.copy(inboxRulesAvailable = false), folders))
        // Only Inbox and Spam; Spam and phishing mail only for a rule that skips the spam filter.
        assertNull(inboxRuleTarget(ruleMail("a", sets = listOf(ReadId("sets", "news"))), loaded, folders))
        assertNull(inboxRuleTarget(ruleMail("a", sets = listOf(ReadId("sets", "spam"))), loaded, folders))
        assertNull(inboxRuleTarget(ruleMail("a", phishing = 1), loaded, folders))
        val skip = ruleMail("a", sender = "x@example.com", sets = listOf(ReadId("sets", "spam"))).copy(subject = "Skip this")
        assertEquals(news.id, inboxRuleTarget(skip, loaded, folders))
        assertEquals(news.id, inboxRuleTarget(skip.copy(phishing = 1), loaded, folders))
        // A deleted target folder does nothing.
        assertNull(inboxRuleTarget(ruleMail("a"), loaded, listOf(inbox, spam)))
        assertEquals(2, read.rules.size)
    }

    @Test
    fun newMailRunsTheRulesOnce() = runBlocking {
        val h = harness()
        h.fake.mails[ReadId("mails", "a")] = ruleMail("a")
        h.fake.mails[ReadId("mails", "b")] = ruleMail("b", sender = "other@example.com")
        val created = listOf(EntityChange("tutanota", 97, "mails", "a", EntityOperation.Create),
            EntityChange("tutanota", 97, "mails", "b", EntityOperation.Create),
            EntityChange("tutanota", 97, "mails", "c", EntityOperation.Update))
        h.repository.onBatch(account, created)
        h.repository.onBatch(account, created)
        assertEquals(listOf(MailId(id("mails", "a")) to news.id), h.moves)
        assertEquals(listOf("read:a", "read:b"), h.fake.writes)
        h.repository.onBatch(account, listOf(EntityChange("tutanota", 1195, null, "props", EntityOperation.Update)))
        assertEquals(1, h.senderReloads.size)
    }

    @Test
    fun failuresAreTyped() = runBlocking {
        val h = harness()
        h.fake.fail = SdkException(SdkFailure.Network)
        assertEquals(Outcome.Failed(Failure.Offline), h.repository.refresh(account))
        assertEquals("", h.repository.signature(account))
    }

    @Test
    fun signaturesArePlacedAsUpstreamDoes() {
        val sanitizer = MailHtmlSanitizer()
        assertEquals("", signatureText(SignatureType.None, "<b>x</b>", sanitizer))
        assertEquals("abc", signatureText(SignatureType.Custom, "abc", sanitizer))
        val default = signatureText(SignatureType.Default, "abc", sanitizer)
        assertTrue(default, default.contains("--\nSecured with Tuta Mail:\nhttps://tuta.com/free-email"))
        assertEquals("", appendSignature("", ""))
        assertEquals("\nabc", appendSignature("", "abc"))
        assertEquals("123\nabc", appendSignature("123", "abc"))
        assertEquals("\n\nquote", prependSignature("\n\nquote", ""))
        assertEquals("\nabc\n\n\nquote", prependSignature("\n\nquote", "abc"))
    }

    @Test
    fun signedRepositoryAddsTheSignatureToNewMailAndResponses() = runBlocking {
        val previous = MailId(id("mails", "p"))
        val draft = Draft(null, SenderAlias(Address("me@tuta.com"), true), emptyList(), emptyList(), emptyList(), "Re: x",
            "\n\n1 by a:\n> hi", true, emptyList(), null)
        val base = object : MailRepository by BackendReadRepository(object : MailReadSource {
            override suspend fun mailbox(account: AccountId) = Outcome.Failed(Failure.Offline)
            override suspend fun page(account: AccountId, folder: FolderId, cursor: PageCursor?) = Outcome.Failed(Failure.Offline)
            override suspend fun conversation(account: AccountId, id: ConversationId) = Outcome.Failed(Failure.Offline)
            override suspend fun message(account: AccountId, id: MailId) = Outcome.Failed(Failure.Offline)
            override suspend fun body(account: AccountId, id: MailId) = Outcome.Failed(Failure.Offline)
            override suspend fun attachment(account: AccountId, id: AttachmentId, mail: MailId?) = Outcome.Failed(Failure.Offline)
        }, java.io.File("build/tmp/signed-test")) {
            override suspend fun prepareResponse(account: AccountId, previous: MailId, kind: ResponseKind): Outcome<Draft> = Outcome.Success(draft)
        }
        val signed = SignedMailRepository(base) { "-- \nMe" }
        assertEquals("\n-- \nMe", signed.newMailText(account))
        assertEquals("\n-- \nMe\n\n\n1 by a:\n> hi", (signed.prepareResponse(account, previous, ResponseKind.Reply) as Outcome.Success).value.plainText)
    }
}
