package app.velin.core.data

import app.velin.core.domain.*
import app.velin.core.html.DraftHtml
import app.velin.core.html.MailHtmlSanitizer
import app.velin.core.network.EntityChange
import app.velin.core.network.EntityOperation
import app.velin.core.sdk.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Signatures, sender names, the default sender and inbox rules of the signed-in user. Every change is one PATCH of
 * TutanotaProperties or MailboxProperties, then a fresh read. Creating or deleting addresses is not supported.
 */
class BackendSettingsRepository internal constructor(
    private val sessions: SessionReadAccess,
    private val folders: (AccountId) -> Flow<List<Folder>>,
    private val move: suspend (AccountId, List<MailId>, FolderId) -> Outcome<Unit>,
    /** Sender names or the default sender changed, so the mailbox senders must reload. */
    private val sendersChanged: suspend (AccountId) -> Unit,
) : SettingsRepository {
    private class Loaded(val settings: MailSettings, val customHtml: String)
    private val loaded = MutableStateFlow<Map<AccountId, Loaded>>(emptyMap())
    private val sanitizer = MailHtmlSanitizer()
    private val ruleLock = Mutex()
    /** Mails the rules already looked at in this process, so each new mail is checked once. */
    private val handled = LinkedHashSet<MailId>()

    override fun settings(account: AccountId): Flow<MailSettings?> = loaded.map { it[account]?.settings }.distinctUntilChanged()

    override suspend fun refresh(account: AccountId): Outcome<MailSettings> = when (val read = call(account) { it.settings() }) {
        is Outcome.Failed -> read
        is Outcome.Success -> {
            val value = read.value.domain(sanitizer)
            loaded.update { it + (account to value) }
            Outcome.Success(value.settings)
        }
    }

    override suspend fun setSignature(account: AccountId, type: SignatureType, customText: String): Outcome<Unit> {
        val current = current(account) ?: return refresh(account).unit()
        // Upstream keeps the custom signature when another type is chosen. Unchanged text keeps its HTML.
        val html = when {
            type != SignatureType.Custom || customText == current.settings.customSignature -> current.customHtml
            customText.isBlank() -> ""
            else -> DraftHtml.fromPlainText(customText)
        }
        return change(account) { it.setSignature(type.wire(), html) }
    }

    override suspend fun setDefaultSender(account: AccountId, address: String): Outcome<Unit> {
        val current = current(account) ?: return refresh(account).unit()
        if (address !in current.settings.ownAddresses) return Outcome.Failed(Failure.Unsupported)
        return change(account, senders = true) { it.setDefaultSender(address) }
    }

    override suspend fun setSenderName(account: AccountId, address: String, name: String): Outcome<Unit> {
        val current = current(account) ?: return refresh(account).unit()
        if (address !in current.settings.ownAddresses || name.length > MAX_SENDER_NAME) return Outcome.Failed(Failure.Unsupported)
        return change(account, senders = true) { it.setSenderName(address, name) }
    }

    override suspend fun addInboxRule(account: AccountId, field: InboxRuleField, value: String, target: FolderId,
        excludeFromSpamFilter: Boolean): Outcome<Unit> {
        val current = current(account) ?: return refresh(account).unit()
        val folder = folders(account).first().firstOrNull { it.id == target }
        if (!current.settings.inboxRulesAvailable || folder == null ||
            inboxRuleProblem(field, value, current.settings.inboxRules) != null) return Outcome.Failed(Failure.Unsupported)
        // AddInboxRuleDialog.ts:106: a rule to Spam always skips the spam filter.
        val exclude = excludeFromSpamFilter || folder.kind == FolderKind.Spam
        return change(account) {
            it.addInboxRule(field.ordinal.toString(), cleanInboxRuleValue(field, value), ReadId(target.value.list.value, target.value.element.value), exclude)
        }
    }

    override suspend fun removeInboxRule(account: AccountId, id: InboxRuleId): Outcome<Unit> =
        change(account) { it.removeInboxRule(id.value) }

    /** The plain-text signature for new mail and responses. Empty when it cannot load. */
    internal suspend fun signature(account: AccountId): String {
        val current = loaded.value[account] ?: run { refresh(account); loaded.value[account] } ?: return ""
        return signatureText(current.settings.signatureType, current.customHtml, sanitizer)
    }

    /**
     * Event batch hook: settings changes reload, and new mail runs the inbox rules once. Call it outside the event
     * order, because rules read each new mail from the server.
     */
    internal suspend fun onBatch(account: AccountId, changes: List<EntityChange>) {
        val tutanota = changes.filter { it.application == "tutanota" }
        if (tutanota.any { it.type == TUTANOTA_PROPERTIES_TYPE }) refresh(account)
        if (tutanota.any { it.type == MAILBOX_PROPERTIES_TYPE }) sendersChanged(account)
        val created = tutanota.filter { it.type == MAIL_TYPE && it.operation == EntityOperation.Create }
            .mapNotNull { change -> change.list?.let { MailId(EntityId(ListId(it), ElementId(change.element))) } }
        if (created.isNotEmpty()) applyInboxRules(account, created)
    }

    internal suspend fun applyInboxRules(account: AccountId, created: List<MailId>) = ruleLock.withLock {
        val settings = (loaded.value[account] ?: run { refresh(account); loaded.value[account] })?.settings ?: return@withLock
        if (!settings.inboxRulesAvailable || settings.inboxRules.isEmpty()) return@withLock
        val known = folders(account).first()
        if (known.isEmpty()) return@withLock
        for (id in created) {
            val fresh = synchronized(handled) {
                handled.add(id).also { if (handled.size > MAX_HANDLED) handled.remove(handled.first()) }
            }
            if (!fresh) continue
            val mail = (call(account) { it.ruleMail(ReadId(id.value.list.value, id.value.element.value)) } as? Outcome.Success)?.value ?: continue
            val target = inboxRuleTarget(mail, settings, known) ?: continue
            // A failed move is not retried: the mail stays where the server put it.
            move(account, listOf(id), target)
        }
    }

    fun clear() {
        loaded.value = emptyMap()
        synchronized(handled) { handled.clear() }
    }

    private fun current(account: AccountId): Loaded? = loaded.value[account]

    private suspend fun change(account: AccountId, senders: Boolean = false, write: suspend (SdkMailSettings) -> Unit): Outcome<Unit> {
        val written = call(account) { write(it) }
        if (written is Outcome.Failed) return written
        if (senders) sendersChanged(account)
        return refresh(account).unit()
    }

    private suspend fun <T> call(account: AccountId, operation: suspend (SdkMailSettings) -> T): Outcome<T> =
        sessions.read(account) { sdk ->
            try { Outcome.Success(operation(sdk.settings)) }
            catch (e: CancellationException) { throw e }
            catch (e: SdkException) { Outcome.Failed(when (e.failure) {
                SdkFailure.Network -> Failure.Offline
                SdkFailure.InvalidAccessToken -> Failure.Unauthorized
                SdkFailure.InvalidSoftwareVersion -> Failure.InvalidSoftwareVersion
                SdkFailure.InvalidKey -> Failure.Decryption
                SdkFailure.NotFound -> Failure.Protocol(404)
                else -> Failure.Protocol(502, e.diagnostic)
            }) }
            catch (_: IllegalArgumentException) { Outcome.Failed(Failure.Protocol(502)) }
            catch (_: IllegalStateException) { Outcome.Failed(Failure.Protocol(502)) }
        }

    private fun ReadMailSettings.domain(sanitizer: MailHtmlSanitizer): Loaded {
        val type = when (signatureType) { 1L -> SignatureType.Custom; 2L -> SignatureType.None; else -> SignatureType.Default }
        return Loaded(MailSettings(type, signatureText(SignatureType.Custom, customSignature, sanitizer), effectiveDefaultSender(),
            ownAddresses, rules.mapNotNull { rule ->
                val field = rule.type.toIntOrNull()?.let { InboxRuleField.entries.getOrNull(it) } ?: return@mapNotNull null
                if (rule.id.isEmpty()) return@mapNotNull null
                InboxRule(InboxRuleId(rule.id), field, rule.value, FolderId(EntityId(ListId(rule.target.list), ElementId(rule.target.element))),
                    rule.excludeFromSpam)
            }, paid), customSignature)
    }

    private companion object {
        const val MAIL_TYPE = 97L
        const val TUTANOTA_PROPERTIES_TYPE = 216L
        const val MAILBOX_PROPERTIES_TYPE = 1195L
        const val MAX_HANDLED = 1_000
        const val MAX_SENDER_NAME = 256
    }
}

private fun SignatureType.wire(): Long = when (this) { SignatureType.Default -> 0; SignatureType.Custom -> 1; SignatureType.None -> 2 }
private fun Outcome<*>.unit(): Outcome<Unit> = when (this) { is Outcome.Failed -> this; is Outcome.Success -> Outcome.Success(Unit) }

/**
 * InboxRuleHandler.ts findMatchingInboxRule and ProcessInboxHandler.ts handleIncomingMail without the client spam
 * classifier. A rule applies to new, unprocessed mail in Inbox, or in Spam when it skips the spam filter. Without the
 * classifier the server's verdict stands: a rule that does not skip the filter leaves Spam and phishing mail alone.
 */
internal fun inboxRuleTarget(mail: ReadRuleMail, settings: MailSettings, folders: List<Folder>): FolderId? {
    // ProcessingState INBOX_RULE_NOT_PROCESSED (1) and INBOX_RULE_NOT_PROCESSED_AND_DO_NOT_RUN_SPAM_PREDICTION (4).
    if (!settings.inboxRulesAvailable || !mail.decrypted || !mail.processNeeded || mail.processingState !in setOf(1L, 4L)) return null
    val sets = mail.sets.map { EntityId(ListId(it.list), ElementId(it.element)) }.toSet()
    val source = folders.firstOrNull { it.id.value in sets } ?: return null
    if (source.kind != FolderKind.Inbox && source.kind != FolderKind.Spam) return null
    val rule = matchingInboxRule(settings.inboxRules,
        RuleMail(mail.sender, mail.envelopeSender, mail.subject, mail.to, mail.cc, mail.bcc, mail.headers)) ?: return null
    // A rule whose folder was deleted does nothing.
    val target = folders.firstOrNull { it.id == rule.target } ?: return null
    return when {
        target.id == source.id -> null
        rule.excludeFromSpamFilter -> target.id
        source.kind == FolderKind.Spam -> null
        mail.phishing == PHISHING_SUSPICIOUS -> null
        else -> target.id
    }
}

/** MailUtils.ts getDefaultSender for the user's own mailbox: the saved default while it is enabled, else the primary address. */
internal fun ReadMailSettings.effectiveDefaultSender(): String? = defaultSender?.takeIf { it in ownAddresses } ?: primaryAddress

/** The default sender first, so the composer and responses start with it. The order stays when settings cannot load. */
internal suspend fun List<ReadAddress>.defaultFirst(sdk: SdkMailReader): List<ReadAddress> {
    val default = (try { sdk.settings.settings().effectiveDefaultSender() }
    catch (e: CancellationException) { throw e }
    catch (_: SdkException) { null }
    catch (_: IllegalArgumentException) { null }
    catch (_: IllegalStateException) { null }) ?: return this
    return sortedBy { it.address != default }
}

/** MailPhishingStatus.SUSPICIOUS: upstream moves such mail to Spam instead of applying a rule. */
private const val PHISHING_SUSPICIOUS = 1L
