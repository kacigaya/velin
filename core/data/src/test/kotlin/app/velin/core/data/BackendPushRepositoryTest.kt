package app.velin.core.data

import app.velin.core.domain.*
import app.velin.core.network.EntityChange
import app.velin.core.network.EntityOperation
import app.velin.core.network.SyncEvent
import app.velin.core.sdk.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [36])
class BackendPushRepositoryTest {
    private val token = "ZB-VPZfACMABhx-jUBZ91wyBWLlaJ6AIzg"
    private val account = AccountId(ElementId("user"))
    private val mail = MailId(EntityId(ListId("list"), ElementId("mail")))
    private val gone = MailId(EntityId(ListId("list"), ElementId("gone")))
    private val trashed = MailId(EntityId(ListId("list"), ElementId("trashed")))

    private class Store(var saved: List<SavedCredentials>) : CredentialStore {
        override fun all() = saved
        override fun save(credentials: SavedCredentials) { saved = saved + credentials }
        override fun remove(user: String) { saved = saved.filter { it.user != user } }
    }
    private class Reader : SdkMailReader {
        val marked = mutableListOf<Pair<List<ReadId>, Boolean>>()
        val moved = mutableListOf<Pair<List<ReadId>, ReadFolder>>()
        val registered = mutableListOf<Triple<String, String, String>>()
        override suspend fun registerPush(identifier: String, displayName: String, language: String): Boolean {
            registered += Triple(identifier, displayName, language); return true
        }
        override suspend fun setUnread(ids: List<ReadId>, unread: Boolean) { marked += ids to unread }
        override suspend fun move(ids: List<ReadId>, target: ReadFolder) { moved += ids to target }
        override suspend fun folders() = listOf(4L, 3L).map { ReadFolder(ReadId("sets", "k$it"), "", it, null, "e$it", "g", null) }
        override suspend fun unread(folder: ReadFolder) = 0L
        override suspend fun entries(list: String, cursor: String?) = emptyList<ReadEntry>()
        override suspend fun summary(id: ReadId): ReadSummary {
            if (id.element == "gone") throw SdkException(SdkFailure.NotFound)
            val sets = if (id.element == "trashed") listOf(ReadId("sets", "k3")) else listOf(ReadId("sets", "inbox"))
            return ReadSummary(id, ReadId("conv", "entry"), "ana@tuta.com", "Ana", "Hello", 0, true, false, true, 0, sets)
        }
    }

    private class Fixture(saved: Boolean = true) {
        val requests = mutableListOf<BinaryRequest>()
        val reader = Reader()
        var opened = 0
        var closed = 0
        val store = Store(if (saved) listOf(SavedCredentials("a@tuta.com", "user", "ZB-VPZfACMABhx-jUBZ91wyBWLlaJ6AIzg", ByteArray(8))) else emptyList())
        val auth = BackendAuthRepository(AuthService("https://example.invalid", BinaryTransport { requests += it; BinaryResponse(200, emptyMap(), null) }),
            store, SessionLoader { AutoCloseable {} }, CoroutineScope(Dispatchers.Unconfined),
            pushIdentifier = { if (it == "user") "id+/=" else null })
        val push = BackendPushRepository(auth) { account ->
            store.all().firstOrNull { it.user == account.value.value }?.let { opened++; PushSession(reader) { closed++ } }
        }
    }

    @Test fun withoutASignedInSessionOneSessionServesTheCall() = runBlocking {
        val f = Fixture()
        f.auth.initialize()
        val notices = f.push.notices(account, listOf(mail, gone, mail, trashed))
        val conversation = ConversationId(EntityId(ListId("conv"), ElementId("entry")))
        assertEquals(Outcome.Success(listOf(MailNotice(mail, conversation, Address("ana@tuta.com", "Ana"), "Hello", true),
            MailNotice(trashed, conversation, Address("ana@tuta.com", "Ana"), "Hello", true, trashedOrArchived = true))), notices)
        assertEquals(1 to 1, f.opened to f.closed)
        assertEquals(Outcome.Success(Unit), f.push.register(account, "identifier"))
        assertEquals("Velin Android", f.reader.registered.single().second)
    }

    @Test fun actionsMarkReadArchiveAndTrash() = runBlocking {
        val f = Fixture()
        assertEquals(Outcome.Success(Unit), f.push.act(account, mail, NoticeAction.MarkRead))
        assertEquals(Outcome.Success(Unit), f.push.act(account, mail, NoticeAction.Archive))
        assertEquals(Outcome.Success(Unit), f.push.act(account, mail, NoticeAction.Trash))
        assertEquals(listOf(listOf(ReadId("list", "mail")) to false), f.reader.marked)
        assertEquals(listOf(4L, 3L), f.reader.moved.map { it.second.kind })
    }

    @Test fun anAccountWithoutCredentialsIsUnauthorized() = runBlocking {
        assertEquals(Outcome.Failed(Failure.Unauthorized), Fixture(saved = false).push.notices(account, listOf(mail)))
    }

    @Test fun onlyMailUpdatesAndDeletesAreReported() = runBlocking {
        val f = Fixture()
        val changes = async(start = CoroutineStart.UNDISPATCHED) { f.push.changedMails.take(2).toList() }
        f.push.changed(account, SyncEvent.Batch("group", "batch", listOf(
            EntityChange("tutanota", 97, "list", "a", EntityOperation.Create),
            EntityChange("tutanota", 97, "list", "b", EntityOperation.Update),
            EntityChange("tutanota", 1, "list", "c", EntityOperation.Update),
            EntityChange("tutanota", 97, "list", "d", EntityOperation.Delete))))
        assertEquals(listOf("b", "d"), changes.await().map { it.second.value.element.value })
    }

    @Test fun signOutDeletesThePushIdentifierWithTheSession() = runBlocking {
        val f = Fixture()
        val removed = async(start = CoroutineStart.UNDISPATCHED) { f.push.removedAccounts.first() }
        f.push.removed(account)
        assertEquals(account, removed.await())
        assertEquals(Outcome.Success(Unit), f.auth.signOut(account))
        assertTrue(f.requests.last().url.endsWith("?pushIdentifier=id%2B%2F%3D"))
        assertEquals(RequestMethod.DELETE, f.requests.last().method)
    }

    @Test fun removingASavedAccountDeletesThePushIdentifierWithTheSession() = runBlocking {
        val f = Fixture()
        assertEquals(Outcome.Success(Unit), f.auth.removeSavedAccount(account))
        assertTrue(f.store.all().isEmpty())
        assertTrue(f.requests.last().url.endsWith("?pushIdentifier=id%2B%2F%3D"))
        assertEquals(RequestMethod.DELETE, f.requests.last().method)
    }
}
