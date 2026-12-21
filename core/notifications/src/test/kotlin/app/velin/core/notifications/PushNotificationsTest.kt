package app.velin.core.notifications

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import androidx.core.app.NotificationCompat
import org.robolectric.RuntimeEnvironment
import app.velin.core.domain.*
import java.io.File
import java.nio.file.Files
import java.security.ProviderException
import javax.crypto.KeyGenerator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PushNotificationsTest {
    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val file = File(Files.createTempDirectory("push").toFile(), "push.v1")
    private val account = AccountId(ElementId("user1"))
    private fun mail(element: String) = MailId(EntityId(ListId("list"), ElementId(element)))

    private class Repository : PushRepository {
        override val accounts = MutableStateFlow<List<AccountId>>(emptyList())
        override val removedAccounts = MutableSharedFlow<AccountId>(extraBufferCapacity = 4)
        override val changedMails = MutableSharedFlow<Pair<AccountId, MailId>>(extraBufferCapacity = 4)
        val registered = mutableListOf<String>()
        val registeredAccounts = mutableListOf<AccountId>()
        var beforeRegister: suspend () -> Unit = {}
        var notices: (List<MailId>) -> Outcome<List<MailNotice>> = { Outcome.Success(emptyList()) }
        val noticed = mutableListOf<List<MailId>>()
        val actions = mutableListOf<NoticeAction>()
        var actResult: Outcome<Unit> = Outcome.Success(Unit)
        override suspend fun register(account: AccountId, identifier: String): Outcome<Unit> {
            beforeRegister(); registered += identifier; registeredAccounts += account; return Outcome.Success(Unit)
        }
        override suspend fun notices(account: AccountId, mails: List<MailId>) = notices(mails).also { noticed.add(mails) }
        override suspend fun act(account: AccountId, mail: MailId, action: NoticeAction): Outcome<Unit> {
            actions += action; return actResult
        }
    }
    private class Server : PushServer {
        var missed: MissedResult = MissedResult.None
        val first = mutableListOf<MissedResult>()
        val lastProcessed = mutableListOf<String?>()
        override fun open(url: String, timeoutSeconds: Long) = SseOpen.Failed
        override fun missed(url: String, user: String, lastProcessed: String?): MissedResult {
            this.lastProcessed += lastProcessed; return first.removeFirstOrNull() ?: missed
        }
    }
    private class Jobs : PushNotifications.Jobs {
        var scheduled = false
        override fun schedule() { scheduled = true }
        override fun runNow() {}
        override fun cancel() { scheduled = false }
    }

    private val repository = Repository()
    private val server = Server()
    private val jobs = Jobs()
    private var keyFails = false
    private val store = PushStore(file) { if (keyFails) throw ProviderException() else key }

    @Before fun setUp() {
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(context.packageName)
        shadowOf(context.packageManager).addResolveInfoForIntent(launcher, ResolveInfo().apply {
            activityInfo = ActivityInfo().apply { packageName = context.packageName; name = "app.velin.MainActivity" }
        })
    }

    private fun TestScope.push() = PushNotifications(context, repository, store, server, MailNotifier(context),
        CoroutineScope(StandardTestDispatcher(testScheduler)), jobs, { false }, { 1_000 }, StandardTestDispatcher(testScheduler))

    private fun notice(id: MailId, unread: Boolean = true, trashed: Boolean = false) =
        MailNotice(id, ConversationId(EntityId(ListId("conv"), ElementId(id.value.element.value))), Address("ana@tuta.com", "Ana"), "Hello", unread, trashed)

    @Test
    fun aSignedInAccountRegistersOnceWithOneIdentifier() = runTest {
        val push = push()
        push.start()
        repository.accounts.value = listOf(account)
        advanceUntilIdle()
        push.start()
        advanceUntilIdle()
        assertEquals(1, repository.registered.size)
        assertEquals(44, repository.registered[0].length)
        assertEquals(listOf("user1"), store.read().users)
        assertEquals(repository.registered[0], push.identifier())
        assertTrue(jobs.scheduled)
        repository.removedAccounts.emit(account)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), store.read().users)
        assertFalse(jobs.scheduled)
    }

    @Test
    fun everySignedInAccountRegistersAndSignOutForgetsOnlyThatAccount() = runTest {
        val other = AccountId(ElementId("user2"))
        val push = push()
        push.start()
        repository.accounts.value = listOf(account, other)
        advanceUntilIdle()
        assertEquals(listOf(account, other), repository.registeredAccounts)
        assertEquals(1, repository.registered.distinct().size)
        assertEquals(listOf("user1", "user2"), store.read().users)
        repository.accounts.value = listOf(other, account)
        advanceUntilIdle()
        assertEquals(2, repository.registeredAccounts.size)
        repository.accounts.value = listOf(other)
        repository.removedAccounts.emit(account)
        advanceUntilIdle()
        assertEquals(listOf("user2"), store.read().users)
        assertEquals(repository.registered[0], push.identifier())
    }

    @Test
    fun aSignOutDuringRegistrationIsNotStored() = runTest {
        val push = push()
        var sentWithSignOut: String? = null
        repository.beforeRegister = {
            repository.beforeRegister = {}
            delay(1)
            sentWithSignOut = push.identifier()
            repository.accounts.value = emptyList()
            repository.removedAccounts.emit(account)
            delay(1)
        }
        push.start()
        repository.accounts.value = listOf(account)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), store.read().users)
        assertEquals(repository.registered[0], sentWithSignOut)
        assertFalse(jobs.scheduled)
    }

    @Test
    fun aForgetDuringRegistrationRegistersAgain() = runTest {
        repository.beforeRegister = {
            repository.beforeRegister = {}
            delay(1)
            repository.removedAccounts.emit(account)
            delay(1)
        }
        push().start()
        repository.accounts.value = listOf(account)
        advanceUntilIdle()
        assertEquals(2, repository.registered.size)
        assertEquals(listOf("user1"), store.read().users)
    }

    @Test
    fun aForgetOfAnotherUserKeepsTheRegistration() = runTest {
        repository.beforeRegister = {
            repository.beforeRegister = {}
            delay(1)
            repository.removedAccounts.emit(AccountId(ElementId("other")))
            delay(1)
        }
        push().start()
        repository.accounts.value = listOf(account)
        advanceUntilIdle()
        assertEquals(1, repository.registered.size)
        assertEquals(listOf("user1"), store.read().users)
    }

    @Test
    fun missedMailShowsUnreadMailOnlyAndConfirmsTheLastId() = runTest {
        store.update { it.copy(identifier = "id", users = listOf("user1"), lastProcessed = "old") }
        server.missed = MissedResult.Found("""{"1702":[
            {"1366":"me@tuta.com","1368":"user1","2319":[{"2317":"list","2318":"new"}]},
            {"1366":"me@tuta.com","1368":"user1","2319":[{"2317":"list","2318":"read"}]},
            {"1366":"me@tuta.com","1368":"other","2319":[{"2317":"list","2318":"x"}]}],"1722":"last"}""")
        repository.notices = { ids -> Outcome.Success(ids.map { notice(it, unread = it.value.element.value != "read") }) }
        var finished = false
        push().runJob { finished = true }
        advanceUntilIdle()
        assertTrue(finished)
        assertEquals(listOf("old"), server.lastProcessed)
        assertEquals("last", store.read().lastProcessed)
        val tags = manager.activeNotifications.map { it.tag }.toSet()
        assertEquals(setOf("mail:user1:list/new", "summary:user1"), tags)
        val shown = manager.activeNotifications.first { it.tag == "mail:user1:list/new" }.notification
        assertEquals("Ana", shown.extras.getString(NotificationCompat.EXTRA_TITLE))
        assertEquals("Hello", shown.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString())
        assertEquals("me@tuta.com", shown.extras.getCharSequence(NotificationCompat.EXTRA_SUB_TEXT).toString())
        assertEquals(3, shown.actions.size)
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, shown.visibility)
        val summary = manager.activeNotifications.first { it.tag == "summary:user1" }.notification
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, summary.visibility)
        for (public in listOf(shown.publicVersion, summary.publicVersion)) {
            assertEquals("New mail", public.extras.getString(NotificationCompat.EXTRA_TITLE))
            assertNull(public.extras.getCharSequence(NotificationCompat.EXTRA_SUB_TEXT))
        }
    }

    @Test
    fun aDownloadChecksOnlyTheNewMails() = runTest {
        store.update { it.copy(identifier = "id", users = listOf("user1"), lastCheckMillis = 1_000) }
        MailNotifier(context).show("user1", "me@tuta.com", mail("old"), notice(mail("old")))
        MailNotifier(context).show("user1", "me@tuta.com", mail("read"), notice(mail("read")))
        server.missed = MissedResult.Found("""{"1702":[
            {"1366":"me@tuta.com","1368":"user1","2319":[{"2317":"list","2318":"new"}]},
            {"1366":"me@tuta.com","1368":"user1","2319":[{"2317":"list","2318":"read"}]}],"1722":"last"}""")
        repository.notices = { ids -> Outcome.Success(ids.map { notice(it, unread = it.value.element.value != "read") }) }
        push().runJob {}
        advanceUntilIdle()
        assertEquals(listOf(listOf(mail("new"), mail("read"))), repository.noticed)
        assertEquals(setOf("mail:user1:list/old", "mail:user1:list/new", "summary:user1"),
            manager.activeNotifications.map { it.tag }.toSet())
    }

    @Test
    fun withoutMetadataTheNotificationSaysOnlyNewMail() = runTest {
        store.update { it.copy(identifier = "id", users = listOf("user1")) }
        server.missed = MissedResult.Found("""{"1702":[{"1366":"me@tuta.com","1368":"user1","2319":[{"2317":"list","2318":"m"}]}],"1722":"last"}""")
        repository.notices = { Outcome.Failed(Failure.Offline) }
        push().runJob {}
        advanceUntilIdle()
        val shown = manager.activeNotifications.first { it.tag == "mail:user1:list/m" }.notification
        assertEquals("New mail", shown.extras.getString(NotificationCompat.EXTRA_TITLE))
    }

    @Test
    fun aMailReadOrTrashedElsewhereLosesItsNotification() = runTest {
        val push = push()
        MailNotifier(context).show("user1", "me@tuta.com", mail("m"), notice(mail("m")))
        MailNotifier(context).show("user1", "me@tuta.com", mail("t"), notice(mail("t")))
        repository.notices = { ids -> Outcome.Success(ids.map { notice(it, unread = it == mail("t"), trashed = it == mail("t")) }) }
        push.start()
        advanceUntilIdle()
        repository.changedMails.emit(account to mail("m"))
        repository.changedMails.emit(account to mail("t"))
        advanceUntilIdle()
        assertEquals(emptyList<String>(), manager.activeNotifications.map { it.tag })
    }

    @Test
    fun aFailedStoreWriteSkipsOneDownloadOnly() = runTest {
        store.update { it.copy(identifier = "id", users = listOf("user1"), lastProcessed = "old", lastCheckMillis = 1_000) }
        server.missed = MissedResult.Found("""{"1702":[],"1722":"last"}""")
        val push = push()
        keyFails = true
        push.runJob {}
        advanceUntilIdle()
        keyFails = false
        var finished = false
        push.runJob { finished = true }
        advanceUntilIdle()
        assertTrue(finished)
        assertEquals(listOf("old", "old"), server.lastProcessed)
        assertEquals("last", store.read().lastProcessed)
    }

    @Test
    fun aSuspendedDownloadWaitsAndTriesAgain() = runTest {
        store.update { it.copy(identifier = "id", users = listOf("user1"), lastProcessed = "old", lastCheckMillis = 1_000) }
        server.first += MissedResult.Suspended(5)
        server.missed = MissedResult.Found("""{"1702":[],"1722":"last"}""")
        push().runJob {}
        advanceUntilIdle()
        assertEquals(listOf("old", "old"), server.lastProcessed)
        assertTrue(currentTime >= 6_000)
        assertEquals("last", store.read().lastProcessed)
    }

    @Test
    fun aRejectedOrStillSuspendedDownloadStopsAndKeepsTheUser() = runTest {
        store.update { it.copy(identifier = "id", users = listOf("user1"), lastProcessed = "old", lastCheckMillis = 1_000) }
        server.missed = MissedResult.Rejected
        val push = push()
        push.runJob {}
        advanceUntilIdle()
        assertEquals(1, server.lastProcessed.size)
        server.missed = MissedResult.Suspended(0)
        push.runJob {}
        advanceUntilIdle()
        assertEquals(1 + 4, server.lastProcessed.size)
        assertEquals("old", store.read().lastProcessed)
        assertEquals(1_000L, store.read().lastCheckMillis)
        assertEquals(listOf("user1"), store.read().users)
    }

    @Test
    fun anUnauthorizedDownloadForgetsTheUser() = runTest {
        store.update { it.copy(identifier = "id", users = listOf("user1")) }
        server.missed = MissedResult.Unauthorized
        push().runJob {}
        advanceUntilIdle()
        assertEquals(emptyList<String>(), store.read().users)
    }

    @Test
    fun aQuickActionRunsAndRemovesTheNotification() = runTest {
        val push = push()
        MailNotifier(context).show("user1", "me@tuta.com", mail("m"), notice(mail("m")))
        val action = shadowOf(manager.activeNotifications.first { it.tag == "mail:user1:list/m" }.notification.actions[1].actionIntent)
            .savedIntent
        val request = MailNotifier.request(action)!!
        var done = false
        push.act(request) { done = true }
        advanceUntilIdle()
        assertTrue(done)
        assertEquals(listOf(NoticeAction.Archive), repository.actions)
        assertEquals(emptyList<String>(), manager.activeNotifications.map { it.tag })
    }

    @Test
    fun aFailedQuickActionKeepsTheNotification() = runTest {
        val push = push()
        repository.actResult = Outcome.Failed(Failure.Offline)
        MailNotifier(context).show("user1", "me@tuta.com", mail("m"), notice(mail("m")))
        var done = false
        push.act(NoticeRequest("user1", mail("m"), NoticeAction.Trash)) { done = true }
        advanceUntilIdle()
        assertTrue(done)
        assertEquals(listOf(NoticeAction.Trash), repository.actions)
        assertEquals(setOf("mail:user1:list/m", "summary:user1"), manager.activeNotifications.map { it.tag }.toSet())
    }

    @Test
    fun aTapOpensTheConversationAndForgedIntentsAreIgnored() = runTest {
        val push = push()
        MailNotifier(context).show("user1", "me@tuta.com", mail("m"), notice(mail("m")))
        val tap = shadowOf(manager.activeNotifications.first { it.tag == "mail:user1:list/m" }.notification.contentIntent).savedIntent
        push.open(tap)
        assertEquals(OpenMail("user1", "conv/m"), push.openRequests.value)
        push.opened()
        push.open(Intent(tap).putExtra("app.velin.extra.CONVERSATION", "../x"))
        assertEquals(OpenMail("user1", null), push.openRequests.value)
        push.opened()
        push.open(Intent(tap).putExtra("app.velin.extra.ACCOUNT", "a b"))
        assertNull(push.openRequests.value)
        assertNull(MailNotifier.request(Intent("app.velin.action.MAIL_Delete")))
    }

    @Test
    fun turningPushOffCancelsTheJobs() = runTest {
        val push = push()
        push.start()
        advanceUntilIdle()
        assertFalse(jobs.scheduled)
        repository.accounts.value = listOf(account)
        advanceUntilIdle()
        assertTrue(jobs.scheduled)
        push.setEnabled(false)
        advanceUntilIdle()
        assertFalse(jobs.scheduled)
        push.setEnabled(true)
        advanceUntilIdle()
        assertTrue(jobs.scheduled)
    }
}
