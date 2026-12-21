package app.velin.core.data

import app.velin.core.domain.*
import app.velin.core.network.EntityOperation
import app.velin.core.network.SyncEvent
import app.velin.core.network.ProtocolException
import app.velin.core.sdk.*
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*

/**
 * Upstream TutanotaNotificationsHandler.kt:294-339 and MailNotificationActionReceiver.kt log in once per mail.
 * Velin reuses the signed-in session, or opens one session from the saved credentials for each call.
 */
internal class BackendPushRepository(
    private val auth: BackendAuthRepository,
    /** Opens a session from saved credentials. Null when the account is not saved on this device. */
    private val open: suspend (AccountId) -> PushSession?,
) : PushRepository {
    private val removed = MutableSharedFlow<AccountId>(extraBufferCapacity = 16)
    private val changed = MutableSharedFlow<Pair<AccountId, MailId>>(extraBufferCapacity = 256)
    override val accounts: Flow<List<AccountId>> = auth.accounts.map { list -> list.map { it.id } }.distinctUntilChanged()
    override val removedAccounts: Flow<AccountId> = removed.asSharedFlow()
    override val changedMails: Flow<Pair<AccountId, MailId>> = changed.asSharedFlow()

    fun removed(account: AccountId) { removed.tryEmit(account) }

    /** Mail type 97 (TypeRefs.ts MailTypeRef). Creates are not needed: new mail arrives by push. */
    fun changed(account: AccountId, batch: SyncEvent.Batch) = batch.changes
        .filter { it.application == "tutanota" && it.type == 97L && it.list != null && it.operation != EntityOperation.Create }
        .forEach { changed.tryEmit(account to MailId(EntityId(ListId(it.list!!), ElementId(it.element)))) }

    override suspend fun register(account: AccountId, identifier: String): Outcome<Unit> = read(account) { sdk ->
        sdk.registerPush(identifier, "Velin Android", Locale.getDefault().language.ifEmpty { "en" })
        Unit
    }

    /** MailSetKind (entities/tutanota/Utils.ts): TRASH 3, ARCHIVE 4. */
    override suspend fun notices(account: AccountId, mails: List<MailId>): Outcome<List<MailNotice>> = read(account) { sdk ->
        val found = mails.distinct().mapNotNull { id ->
            val mail = try { sdk.summary(id.read()) }
            catch (e: SdkException) { if (e.failure == SdkFailure.NotFound) return@mapNotNull null else throw e }
            require(mail.id == id.read())
            id to mail
        }
        val away: Set<ReadId> = if (found.isEmpty()) emptySet() else try {
            sdk.folders().filter { it.kind == 3L || it.kind == 4L }.mapTo(HashSet()) { it.id }
        } catch (_: SdkException) { emptySet() }
        found.map { (id, mail) ->
            MailNotice(id, ConversationId(mail.conversationEntry.domain()), Address(mail.senderAddress, mail.senderName),
                mail.subject, mail.unread, mail.sets.any { it in away })
        }
    }

    // MailNotificationActionReceiver.kt:79-89. MailSetKind: TRASH 3, ARCHIVE 4.
    override suspend fun act(account: AccountId, mail: MailId, action: NoticeAction): Outcome<Unit> = read(account) { sdk ->
        when (action) {
            NoticeAction.MarkRead -> sdk.setUnread(listOf(mail.read()), false)
            NoticeAction.Archive, NoticeAction.Trash -> {
                val kind = if (action == NoticeAction.Archive) 4L else 3L
                sdk.move(listOf(mail.read()), sdk.folders().first { it.kind == kind })
            }
        }
    }

    private suspend fun <T> read(account: AccountId, operation: suspend (SdkMailReader) -> T): Outcome<T> {
        val guarded: suspend (SdkMailReader) -> Outcome<T> = { sdk -> guard { Outcome.Success(operation(sdk)) } }
        val active = auth.read(account, guarded)
        if (active !is Outcome.Failed || (active.failure != Failure.Unauthorized && active.failure != Failure.Offline)) return active
        val session = guard { Outcome.Success(open(account) ?: return@guard Outcome.Failed(Failure.Unauthorized)) }
        if (session !is Outcome.Success) return session as Outcome.Failed
        return session.value.use { guarded(it.mail) }
    }

    private inline fun <T> guard(block: () -> Outcome<T>): Outcome<T> = try { block() }
        catch (e: CancellationException) { throw e }
        catch (e: SdkException) { Outcome.Failed(when (e.failure) {
            SdkFailure.Network -> Failure.Offline
            SdkFailure.InvalidAccessToken -> Failure.Unauthorized
            SdkFailure.InvalidSoftwareVersion -> Failure.InvalidSoftwareVersion
            SdkFailure.InvalidKey, SdkFailure.InvalidPassphrase -> Failure.Decryption
            SdkFailure.NotFound -> Failure.Protocol(404)
            else -> Failure.Protocol(502)
        }) }
        catch (_: ProtocolException.Unauthorized) { Outcome.Failed(Failure.Unauthorized) }
        catch (_: TransportException) { Outcome.Failed(Failure.Offline) }
        catch (_: NoSuchElementException) { Outcome.Failed(Failure.Protocol(404)) }
        catch (_: IllegalArgumentException) { Outcome.Failed(Failure.Protocol(502)) }
        catch (_: IllegalStateException) { Outcome.Failed(Failure.Protocol(502)) }
}

/** A session opened only for push. Closing it ends the session. */
internal class PushSession(val mail: SdkMailReader, session: AutoCloseable) : AutoCloseable by session

private fun MailId.read() = ReadId(value.list.value, value.element.value)
