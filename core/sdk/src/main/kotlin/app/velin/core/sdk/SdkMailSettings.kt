package app.velin.core.sdk

import de.tutao.tutasdk.ApiCallException
import de.tutao.tutasdk.IdTupleGenerated
import de.tutao.tutasdk.MailFacade

/** TutanotaProperties.inboxRules: [type] is InboxRuleType 0 to 5. */
data class ReadInboxRule(val id: String, val type: String, val value: String, val target: ReadId, val excludeFromSpam: Boolean)
/** [signatureType] is EmailSignatureType: 0 default, 1 custom, 2 none. [customSignature] is HTML. */
data class ReadMailSettings(val signatureType: Long, val customSignature: String, val defaultSender: String?, val paid: Boolean,
    val rules: List<ReadInboxRule>, val ownAddresses: List<String>, val primaryAddress: String? = null)
/**
 * The fields of a mail that InboxRuleHandler.ts reads. [decrypted] is false when the mail has decryption errors.
 * [processingState] is ProcessingState in tutanota/Utils.ts.
 */
data class ReadRuleMail(val id: ReadId, val sender: String, val envelopeSender: String?, val subject: String,
    val to: List<String>, val cc: List<String>, val bcc: List<String>, val headers: String?, val processNeeded: Boolean,
    val processingState: Long, val phishing: Long, val sets: List<ReadId>, val decrypted: Boolean)

interface SdkMailSettings {
    suspend fun settings(): ReadMailSettings
    suspend fun setSignature(type: Long, html: String)
    suspend fun setDefaultSender(address: String)
    suspend fun setSenderName(address: String, name: String)
    suspend fun addInboxRule(type: String, value: String, target: ReadId, excludeFromSpam: Boolean): String
    suspend fun removeInboxRule(id: String)
    suspend fun ruleMail(id: ReadId): ReadRuleMail
}

internal class NativeMailSettings(private val facade: MailFacade) : SdkMailSettings {
    override suspend fun settings(): ReadMailSettings = api {
        val settings = facade.velinMailSettings()
        ReadMailSettings(settings.signatureType, settings.customSignature, settings.defaultSender, settings.paid,
            settings.inboxRules.map { ReadInboxRule(it.id, it.ruleType, it.value, ReadId(it.targetFolder.listId, it.targetFolder.elementId),
                it.excludeFromSpamFilter) }, settings.ownAddresses, settings.primaryAddress)
    }
    override suspend fun setSignature(type: Long, html: String) = api { facade.velinSetSignature(type, html) }
    override suspend fun setDefaultSender(address: String) = api { facade.velinSetDefaultSender(address) }
    override suspend fun setSenderName(address: String, name: String) = api { facade.velinSetSenderName(address, name) }
    override suspend fun addInboxRule(type: String, value: String, target: ReadId, excludeFromSpam: Boolean): String = api {
        facade.velinAddInboxRule(type, value, IdTupleGenerated(target.list, target.element), excludeFromSpam)
    }
    override suspend fun removeInboxRule(id: String) = api { facade.velinRemoveInboxRule(id) }
    override suspend fun ruleMail(id: ReadId): ReadRuleMail = api {
        val native = IdTupleGenerated(id.list, id.element)
        val mail = facade.velinMail(native)
        require(mail.id == native)
        val decrypted = mail.errors.isEmpty() && mail.sender.errors.isEmpty()
        val details = if (decrypted) facade.velinDetails(native) else null
        val recipients = details?.recipients
        ReadRuleMail(id, mail.sender.address, mail.differentEnvelopeSender, mail.subject,
            recipients?.toRecipients.orEmpty().map { it.address }, recipients?.ccRecipients.orEmpty().map { it.address },
            recipients?.bccRecipients.orEmpty().map { it.address }, details?.headers?.let { it.compressedHeaders ?: it.headers ?: "" },
            mail.processNeeded, mail.processingState, mail.phishingStatus, mail.sets.map { ReadId(it.listId, it.elementId) },
            decrypted && details != null && details.recipients.let { r -> (r.toRecipients + r.ccRecipients + r.bccRecipients).all { it.errors.isEmpty() } })
    }
    private suspend fun <T> api(block: suspend () -> T): T = try { block() }
    catch (e: ApiCallException) { throw apiException(e) }
    catch (_: IllegalArgumentException) { throw SdkException(SdkFailure.Protocol) }
    catch (_: IllegalStateException) { throw SdkException(SdkFailure.Protocol) }
}
