package app.velin.core.data

import app.velin.core.domain.*
import app.velin.core.network.EntityChange
import app.velin.core.network.EntityOperation
import app.velin.core.network.SyncEvent
import java.nio.file.Files
import java.time.Instant
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class SearchAndContactsTest {
    private fun entity(value: String) = EntityId(ListId("list"), ElementId(value))
    private val account = AccountId(ElementId("account"))
    private val inbox = Folder(FolderId(entity("inbox")), "Inbox", FolderKind.Inbox, 0)
    private val archive = Folder(FolderId(entity("archive")), "Archive", FolderKind.Archive, 0)
    private fun summary(id: String, subject: String, time: Long, from: Address = Address("ann@example.invalid", "Ann")) =
        MailSummary(MailId(entity(id)), ConversationId(entity("c-$id")), listOf(from), subject, Instant.ofEpochSecond(time),
            false, false, true, ReplyType.None, emptyList(), 1)
    private fun message(summary: MailSummary, to: List<Address> = emptyList()) = MailMessage(summary.id, summary.heading.first(),
        to, emptyList(), emptyList(), emptyList(), summary.subject, summary.receivedAt, true, false, false, BodyState.Loading,
        emptyList(), MailAuthentication.Unknown, null, null)

    private class Source(val pages: Map<FolderId, List<MailPage>>) : MailReadSource {
        var offline = false
        var contactCalls = 0
        var contactsBlock: (suspend () -> Unit)? = null
        var contacts = listOf(Address("ada@example.invalid", "Ada Lovelace"))
        val bodies = mutableMapOf<MailId, String>()
        val messages = mutableMapOf<MailId, MailMessage>()
        val requested = mutableListOf<Pair<FolderId, PageCursor?>>()
        override suspend fun contacts(account: AccountId): Outcome<List<Address>> {
            contactCalls++
            contactsBlock?.invoke()
            return if (offline) Outcome.Failed(Failure.Offline) else Outcome.Success(contacts)
        }
        override suspend fun mailbox(account: AccountId): Outcome<MailboxSnapshot> = if (offline) Outcome.Failed(Failure.Offline)
            else Outcome.Success(MailboxSnapshot(pages.keys.map { Folder(it, it.value.element.value, FolderKind.Custom, 0) }, emptyList(),
                listOf(SenderAlias(Address("me@example.invalid", "Me"), true))))
        override suspend fun page(account: AccountId, folder: FolderId, cursor: PageCursor?): Outcome<MailPage> {
            if (offline) return Outcome.Failed(Failure.Offline)
            requested += folder to cursor
            val list = pages.getValue(folder)
            return Outcome.Success(if (cursor == null) list[0] else list[cursor.value.value.toInt()])
        }
        override suspend fun conversation(account: AccountId, id: ConversationId): Outcome<List<MailSummary>> =
            Outcome.Failed(Failure.Offline)
        override suspend fun message(account: AccountId, id: MailId): Outcome<MailMessage> = Outcome.Success(messages.getValue(id))
        override suspend fun body(account: AccountId, id: MailId): Outcome<String> = Outcome.Success(bodies.getValue(id))
        override suspend fun attachment(account: AccountId, id: AttachmentId, mail: MailId?): Outcome<AttachmentContent> =
            Outcome.Failed(Failure.Unsupported)
    }

    private class MemoryStore : OfflineStore {
        var saved: OfflineState? = null
        override fun exists(account: AccountId) = saved != null
        override fun read(account: AccountId) = saved
        override fun write(account: AccountId, state: OfflineState) { saved = state }
        override fun delete(account: AccountId) { saved = null }
    }

    private fun <T> withRepository(source: Source, store: OfflineStore = MemoryStore(), block: suspend (BackendReadRepository) -> T): T {
        val cache = Files.createTempDirectory("search").toFile()
        return try {
            runBlocking {
                val repo = BackendReadRepository(source, cache, store) { Instant.ofEpochSecond(1_000_000) }
                repo.open(account)
                block(repo)
            }
        } finally { cache.deleteRecursively() }
    }

    @Test fun termsIgnoreCaseAndAccentsAndAllMustMatch() {
        assertEquals(listOf("elan", "cafe"), searchTerms("  Élan   CAFÉ élan "))
        val bill = summary("bill", "Rechnung März", 2)
        val other = summary("other", "Lunch", 3, Address("bob@example.invalid", "Bob Été"))
        val docs = listOf(SearchDocument(bill, null, null), SearchDocument(other, null, null))
        runBlocking {
            assertEquals(listOf(bill), searchMails(docs, searchTerms("marz rechnung"), ::searchKey))
            assertEquals(listOf(other), searchMails(docs, searchTerms("ete lunch"), ::searchKey))
            assertTrue(searchMails(docs, searchTerms("marz lunch"), ::searchKey).isEmpty())
        }
    }

    @Test fun searchCoversFoldersBodiesAndRecipientsNewestFirst() {
        val older = summary("older", "Invoice", 1)
        val newer = summary("newer", "Invoice", 5)
        val opened = summary("opened", "Hello", 3)
        val source = Source(mapOf(inbox.id to listOf(MailPage(listOf(newer, opened), null)),
            archive.id to listOf(MailPage(listOf(older), null))))
        source.messages[opened.id] = message(opened, listOf(Address("carol@example.invalid", "Carol")))
        source.bodies[opened.id] = "<p>The <b>secret</b> plan &amp; more</p><script>hidden()</script>"
        withRepository(source) { repo ->
            repo.sync(account)
            repo.loadOlderMail(account)
            assertEquals(listOf(newer.id, older.id), (repo.search(account, "invoice").first() as Outcome.Success).value.map { it.id })
            assertTrue((repo.search(account, "secret").first() as Outcome.Success).value.isEmpty())
            repo.load(account, opened.id)
            assertEquals(listOf(opened.id), (repo.search(account, "Secret PLAN carol").first() as Outcome.Success).value.map { it.id })
            assertTrue((repo.search(account, "hidden").first() as Outcome.Success).value.isEmpty())
            assertEquals(emptyList<MailSummary>(), (repo.search(account, "   ").first() as Outcome.Success).value)
        }
    }

    @Test fun searchFindsSavedMailOfflineAfterRestart() {
        val mail = summary("mail", "Boarding pass", 4)
        val source = Source(mapOf(inbox.id to listOf(MailPage(listOf(mail), null))))
        val store = MemoryStore()
        withRepository(source, store) { repo -> repo.sync(account); repo.loadOlderMail(account) }
        source.offline = true
        withRepository(source, store) { repo ->
            assertEquals(listOf(mail.id), (repo.search(account, "boarding").first() as Outcome.Success).value.map { it.id })
        }
    }

    @Test fun coverageReportsMissingFoldersAndCompleteDateAndLoadOlderExtendsIt() {
        val pages = listOf(MailPage(listOf(summary("a", "A", 50), summary("b", "B", 40)), PageCursor(ElementId("1"))),
            MailPage(listOf(summary("c", "C", 30)), PageCursor(ElementId("2"))),
            MailPage(listOf(summary("d", "D", 20)), null))
        val source = Source(mapOf(inbox.id to pages, archive.id to listOf(MailPage(emptyList(), null))))
        withRepository(source) { repo ->
            repo.sync(account)
            assertEquals(SearchCoverage(0, null, 2), repo.searchCoverage(account).first())
            assertTrue(repo.loadOlderMail(account) is Outcome.Success)
            assertEquals(SearchCoverage(2, Instant.ofEpochSecond(40), 0), repo.searchCoverage(account).first())
            repo.loadOlderMail(account)
            assertEquals(SearchCoverage(3, Instant.ofEpochSecond(30), 0), repo.searchCoverage(account).first())
            repo.loadOlderMail(account)
            val complete = repo.searchCoverage(account).first()
            assertTrue(complete.complete)
            assertEquals(4, complete.mails)
            val calls = source.requested.size
            repo.loadOlderMail(account)
            assertEquals(calls, source.requested.size)
            source.offline = true
        }
    }

    @Test fun cutPagesCountAsIncomplete() {
        val many = (1..200L).map { summary("m$it", "S", it) }
        val coverage = searchCoverage(listOf(inbox, archive), mapOf(inbox.id to MailPage(many, null),
            archive.id to MailPage(listOf(summary("x", "X", 500)), null)), 201, 200)
        assertEquals(SearchCoverage(201, Instant.ofEpochSecond(1), 0), coverage)
    }

    @Test fun fullyLoadedFolderPastSavedLimitIsComplete() {
        val pages = listOf(MailPage((1..150L).map { summary("a$it", "S", 1000 + it) }, PageCursor(ElementId("1"))),
            MailPage((1..100L).map { summary("b$it", "S", it) }, null))
        val source = Source(mapOf(inbox.id to pages))
        withRepository(source) { repo ->
            repo.sync(account)
            repo.loadOlderMail(account)
            repo.loadOlderMail(account)
            val coverage = repo.searchCoverage(account).first()
            assertTrue(coverage.toString(), coverage.complete)
            assertEquals(250, coverage.mails)
            val calls = source.requested.size
            assertTrue(repo.loadOlderMail(account) is Outcome.Success)
            assertEquals(calls, source.requested.size)
        }
    }

    @Test fun failedFirstLoadCountsAsNotLoaded() {
        val mail = summary("mail", "Hi", 1)
        val source = Source(mapOf(inbox.id to listOf(MailPage(listOf(mail), null))))
        val store = MemoryStore()
        withRepository(source, store) { repo ->
            repo.sync(account)
            source.offline = true
            assertTrue(repo.messages(account, inbox.id).first().mails.isEmpty())
            assertEquals(SearchCoverage(0, null, 1), repo.searchCoverage(account).first())
            assertFalse(inbox.id in store.saved!!.pages)
            source.offline = false
            assertTrue(repo.loadOlderMail(account) is Outcome.Success)
            assertEquals(listOf(inbox.id to null), source.requested)
            assertTrue(repo.searchCoverage(account).first().complete)
        }
    }

    @Test fun loadOlderMailReportsOffline() {
        val source = Source(mapOf(inbox.id to listOf(MailPage(emptyList(), null))))
        withRepository(source) { repo ->
            repo.sync(account)
            source.offline = true
            assertEquals(Outcome.Failed(Failure.Offline), repo.loadOlderMail(account))
        }
    }

    @Test fun searchCancelsWithItsCollector() {
        val docs = List(10_000) { SearchDocument(summary("m$it", "Subject", it.toLong()), null, null) }
        runBlocking {
            val job = launch(Dispatchers.Default) { searchMails(docs, searchTerms("subject"), ::searchKey) }
            job.cancelAndJoin()
            assertTrue(job.isCancelled)
        }
    }

    @Test fun suggestionsRankContactsThenSavedMailAndSkipOwnAddresses() {
        val contacts = listOf(Address("ada@example.invalid", "Ada Lovelace"), Address("grace@example.invalid", "Grace Hopper"))
        val seen = listOf(Address("ADA@example.invalid", "Other Ada"), Address("adam@example.invalid", "Adam"),
            Address("me@example.invalid", "Ada Me"), Address("hadassah@example.invalid"))
        val names = recipientSuggestions(contacts, seen, setOf("me@example.invalid"), "ada").map { it.address }
        assertEquals(listOf(Address("ada@example.invalid", "Ada Lovelace"), Address("adam@example.invalid", "Adam"),
            Address("hadassah@example.invalid")), names)
        assertEquals(listOf("grace@example.invalid"), recipientSuggestions(contacts, seen, emptySet(), "HOP grá").map { it.address.address })
        assertTrue(recipientSuggestions(contacts, seen, emptySet(), " ").isEmpty())
        assertEquals("Ada Lovelace", contactName("Ada", "Lovelace", "", ""))
        assertEquals("Countess", contactName("Ada", "Lovelace", "Countess", "Analytical"))
        assertEquals("Analytical", contactName("", "", "", "Analytical"))
    }

    @Test fun contactsLoadOnceAreSavedAndRefreshOnContactEvents() {
        val mail = summary("mail", "Hi", 1, Address("adrian@example.invalid", "Adrian"))
        val source = Source(mapOf(inbox.id to listOf(MailPage(listOf(mail), null))))
        val store = MemoryStore()
        withRepository(source, store) { repo ->
            repo.sync(account)
            repo.loadOlderMail(account)
            assertEquals(listOf("ada@example.invalid", "adrian@example.invalid"),
                repo.suggestRecipients(account, "ad").first().map { it.address.address })
            repo.suggestRecipients(account, "ada").first()
            assertEquals(1, source.contactCalls)
            assertEquals(source.contacts, store.saved!!.contacts)
            source.contacts = listOf(Address("adele@example.invalid", "Adele"))
            val change = EntityChange("tutanota", 64, "contacts", "contact", EntityOperation.Update)
            assertTrue(repo.apply(account, SyncEvent.Batch("group", "batch1", listOf(change))) is Outcome.Success)
            assertEquals(2, source.contactCalls)
            assertEquals(listOf("adele@example.invalid"), repo.suggestRecipients(account, "adele").first().map { it.address.address })
            assertEquals(source.contacts, store.saved!!.contacts)
        }
        source.offline = true
        withRepository(source, store) { repo ->
            assertEquals(listOf("adele@example.invalid"), repo.suggestRecipients(account, "adele").first().map { it.address.address })
        }
    }

    @Test fun cancelledSuggestionDoesNotDelayContacts() {
        val source = Source(mapOf(inbox.id to listOf(MailPage(emptyList(), null))))
        val entered = CompletableDeferred<Unit>()
        source.contactsBlock = { entered.complete(Unit); awaitCancellation() }
        withRepository(source) { repo ->
            coroutineScope {
                val first = launch { repo.suggestRecipients(account, "ad").first() }
                entered.await()
                first.cancelAndJoin()
            }
            source.contactsBlock = null
            assertEquals(listOf("ada@example.invalid"), repo.suggestRecipients(account, "ada").first().map { it.address.address })
            assertEquals(2, source.contactCalls)
        }
    }

    @Test fun contactRefreshFailureDoesNotHoldTheCursor() {
        val source = Source(mapOf(inbox.id to listOf(MailPage(emptyList(), null))))
        withRepository(source) { repo ->
            source.offline = true
            val change = EntityChange("tutanota", 64, "contacts", "contact", EntityOperation.Create)
            assertTrue(repo.apply(account, SyncEvent.Batch("group", "batch1", listOf(change))) is Outcome.Success)
            assertEquals(mapOf("group" to "batch1"), repo.cursors(account))
        }
    }

    @Test fun onlyContactEventsLoadContactsInBatches() {
        val source = Source(mapOf(inbox.id to listOf(MailPage(emptyList(), null))))
        withRepository(source) { repo ->
            assertTrue(repo.apply(account, SyncEvent.Batch("group", "batch1", emptyList())) is Outcome.Success)
            assertEquals(0, source.contactCalls)
            source.offline = true
            val change = EntityChange("tutanota", 64, "contacts", "contact", EntityOperation.Create)
            repo.apply(account, SyncEvent.Batch("group", "batch2", listOf(change)))
            assertEquals(1, source.contactCalls)
            repo.apply(account, SyncEvent.Batch("group", "batch3", emptyList()))
            repo.apply(account, SyncEvent.Batch("group", "batch4", listOf(change)))
            assertEquals(1, source.contactCalls)
        }
    }
}
