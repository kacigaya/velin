package app.velin.core.domain

import kotlinx.coroutines.flow.Flow

/**
 * What a new-mail notification shows. Plaintext: keep it out of logs and unencrypted storage. [trashedOrArchived] is
 * true when the mail is in Trash or Archive.
 */
data class MailNotice(val id: MailId, val conversation: ConversationId, val sender: Address, val subject: String,
    val unread: Boolean, val trashedOrArchived: Boolean = false)
enum class NoticeAction { MarkRead, Archive, Trash }

/** Backend side of push notifications. Works for every saved account, also when no account is signed in. */
interface PushRepository {
    /** Accounts signed in on this device. Push registers each of them. */
    val accounts: Flow<List<AccountId>>
    /** Accounts that signed out or were removed from this device. */
    val removedAccounts: Flow<AccountId>
    /** Mails that changed or were deleted while the signed-in account is connected. */
    val changedMails: Flow<Pair<AccountId, MailId>>
    /** Finds or creates the server push identifier [identifier] for [account]. */
    suspend fun register(account: AccountId, identifier: String): Outcome<Unit>
    /** One session serves the whole list. Mails the server no longer has are left out. */
    suspend fun notices(account: AccountId, mails: List<MailId>): Outcome<List<MailNotice>>
    suspend fun act(account: AccountId, mail: MailId, action: NoticeAction): Outcome<Unit>
}
