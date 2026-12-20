package app.velin.core.sdk

import de.tutao.tutasdk.*

/** Velin records keep generated bindings and cryptographic material inside this module. */
data class ReadId(val list: String, val element: String)
data class ReadFolder(val id: ReadId, val name: String, val kind: Long, val parent: ReadId?,
    val entries: String, val ownerGroup: String, val color: String?)
data class ReadEntry(val cursor: String, val mail: ReadId)
data class ReadSummary(val id: ReadId, val conversationEntry: ReadId, val senderAddress: String,
    val senderName: String, val subject: String, val receivedMillis: Long, val unread: Boolean,
    val hasAttachments: Boolean, val confidential: Boolean, val replyType: Long, val sets: List<ReadId>)

data class ReadResponded(val previous: ReadId, val replyType: Long)
data class ReadAttachment(val id: ReadId, val name: String, val mimeType: String, val size: Long, val cid: String?)
data class ReadAttachmentContent(val metadata: ReadAttachment, val bytes: ByteArray)

data class ReadAddress(val address: String, val name: String)
/** Read-only mail addresses of one Tuta contact. */
data class ReadContact(val firstName: String, val lastName: String, val nickname: String, val company: String, val addresses: List<String>)
data class ReadMessage(val id: ReadId, val sender: ReadAddress, val to: List<ReadAddress>,
    val cc: List<ReadAddress>, val bcc: List<ReadAddress>, val replyTo: List<ReadAddress>,
    val subject: String, val sentMillis: Long, val confidential: Boolean, val unread: Boolean,
    val draft: Boolean, val phishing: Long, val encryptionAuth: Long?, val body: String,
    val scheduledMillis: Long?, val mailAuthStatus: Long = -1, val attachments: List<ReadAttachment> = emptyList(),
    /** MailState: 0 draft, 1 sent, 2 received, 3 sending. */
    val state: Long = -1)

/** [previous], [conversationType] (0 new, 1 reply, 2 forward) and [forwarded] apply only when the draft is created. */
data class WriteDraft(val id: ReadId?, val sender: ReadAddress, val to: List<ReadAddress>, val cc: List<ReadAddress>,
    val bcc: List<ReadAddress>, val subject: String, val html: String, val confidential: Boolean, val attachments: List<ReadId>,
    val previous: ReadId? = null, val conversationType: Long = 0, val forwarded: List<ReadId> = emptyList(),
    val newFiles: List<WriteFile> = emptyList())
class WriteFile(val name: String, val mimeType: String, val bytes: ByteArray)
/** [passwords] maps an address without Tuta keys to its password. In memory only; JVM strings cannot be cleared. */
class WriteSend(val passwords: Map<String, String> = emptyMap(), val sendAtMillis: Long? = null, val allowUndo: Boolean = false)
data class SavedDraftRead(val id: ReadId, val added: List<ReadAttachment>)

class TrustedIdentity(val key: ByteArray, val version: Long, val manual: Boolean)
interface SdkIdentityTrustStore {
    suspend fun load(address: String): TrustedIdentity?
    suspend fun verify(address: String, expected: TrustedIdentity): Unit = throw SdkException(SdkFailure.DraftUnsupported)
    suspend fun untrust(address: String): Unit = throw SdkException(SdkFailure.DraftUnsupported)
    suspend fun trustOnFirstUse(address: String, identity: TrustedIdentity): TrustedIdentity
}
enum class ReadRecipientKeyState { NoEntry, TrustStoreUnsupported, Mismatch, VerifiedTofu, VerifiedManual }
data class ReadRecipient(val internal: Boolean, val keyState: ReadRecipientKeyState)

interface SdkMailReader {
    suspend fun recipientFingerprint(address: String): String = throw SdkException(SdkFailure.DraftUnsupported)
    suspend fun verifyRecipient(address: String, fingerprint: String): Unit = throw SdkException(SdkFailure.DraftUnsupported)
    suspend fun untrustRecipient(address: String): Unit = throw SdkException(SdkFailure.DraftUnsupported)
    /** Returns the send job while the server holds the mail for undo. */
    suspend fun sendDraft(id: ReadId, options: WriteSend = WriteSend()): ReadId? = throw SdkException(SdkFailure.DraftUnsupported)
    /** Stops an undoable send ([sendJob] set) or a scheduled mail. */
    suspend fun cancelSend(mail: ReadId, sendJob: ReadId?): Unit = throw SdkException(SdkFailure.DraftUnsupported)
    suspend fun resolveRecipient(address: String): ReadRecipient = throw SdkException(SdkFailure.DraftUnsupported)
    suspend fun saveDraft(draft: WriteDraft): SavedDraftRead = throw SdkException(SdkFailure.DraftUnsupported)
    suspend fun loadDraft(id: ReadId): ReadMessage = throw SdkException(SdkFailure.DraftUnsupported)
    suspend fun setUnread(ids: List<ReadId>, unread: Boolean): Unit = throw SdkException(SdkFailure.Protocol)
    suspend fun move(ids: List<ReadId>, target: ReadFolder): Unit = throw SdkException(SdkFailure.Protocol)
    suspend fun applyLabels(ids: List<ReadId>, added: List<ReadId>, removed: List<ReadId>): Unit = throw SdkException(SdkFailure.Protocol)
    suspend fun delete(ids: List<ReadId>, folder: ReadId): Unit = throw SdkException(SdkFailure.Protocol)
    /** Marks the mail that a sent reply or forward answers. Null when there is none. */
    suspend fun markResponded(sent: ReadId): ReadResponded? = throw SdkException(SdkFailure.Protocol)
    /** Reports one mail as phishing (0) or spam (1), with its session key. False when it is not reportable or gone. */
    suspend fun reportMail(id: ReadId, type: Long): Boolean = throw SdkException(SdkFailure.Protocol)
    /** Marks one mail as phishing before it is reported. False when its status was already set. */
    suspend fun markPhishing(id: ReadId): Boolean = throw SdkException(SdkFailure.Protocol)
    suspend fun senders(): List<ReadAddress> = throw SdkException(SdkFailure.Protocol)
    suspend fun contacts(): List<ReadContact> = throw SdkException(SdkFailure.Protocol)
    /** Finds or creates this device's SSE push identifier for the signed-in user. True when this call created it. */
    suspend fun registerPush(identifier: String, displayName: String, language: String): Boolean = throw SdkException(SdkFailure.Protocol)
    val settings: SdkMailSettings get() = throw SdkException(SdkFailure.Protocol)
    suspend fun folders(): List<ReadFolder>
    suspend fun unread(folder: ReadFolder): Long
    suspend fun entries(list: String, cursor: String?): List<ReadEntry>
    suspend fun summary(id: ReadId): ReadSummary
    suspend fun message(id: ReadId): ReadMessage = throw SdkException(SdkFailure.InvalidKey)
    /** [mail] names the parent when this session did not load it. The SDK checks that it lists [id]. */
    suspend fun attachment(id: ReadId, mail: ReadId? = null): ReadAttachmentContent = throw SdkException(SdkFailure.AttachmentsUnsupported)
    suspend fun conversation(id: ReadId): List<ReadId> = throw SdkException(SdkFailure.Protocol)
}

internal class NativeMailReader(private val facade: MailFacade, private val trust: SdkIdentityTrustStore? = null) : SdkMailReader, AutoCloseable {
    /** One store for recipient lookup and for the sender check of received mail. */
    val nativeTrust: VelinIdentityTrustStore? = trust?.let { store ->
        object : VelinIdentityTrustStore {
            private fun TrustedIdentity.native() = VelinTrustedIdentity(key, version, manual)
            override suspend fun load(address: String): VelinTrustedIdentity? = try { store.load(address)?.native() }
            catch (_: SdkException) { throw ApiCallException.InternalSdkException("Identity trust storage failed") }
            override suspend fun trustOnFirstUse(address: String, identity: VelinTrustedIdentity): VelinTrustedIdentity = try {
                store.trustOnFirstUse(address, TrustedIdentity(identity.key, identity.version, identity.manual)).native()
            } catch (_: SdkException) { throw ApiCallException.InternalSdkException("Identity trust storage failed") }
        }
    }
    init { nativeTrust?.let(facade::velinSetIdentityTrustStore) }
    private fun TrustedIdentity.fingerprint(): String {
        require(key.size == 32 && version in 0..255)
        return java.security.MessageDigest.getInstance("SHA-256").digest(byteArrayOf(version.toByte(), 0) + key)
            .joinToString("") { "%02x".format(it) }
    }
    override suspend fun recipientFingerprint(address: String): String {
        resolveRecipient(address)
        return (trust?.load(address) ?: throw SdkException(SdkFailure.DraftUnsupported)).fingerprint()
    }
    override suspend fun verifyRecipient(address: String, fingerprint: String) {
        require(fingerprint.matches(Regex("[0-9a-fA-F]{64}")))
        val store = trust ?: throw SdkException(SdkFailure.DraftUnsupported)
        val identity = store.load(address) ?: throw SdkException(SdkFailure.RecipientInvalidKey)
        if (!java.security.MessageDigest.isEqual(identity.fingerprint().toByteArray(Charsets.US_ASCII),
                fingerprint.lowercase(java.util.Locale.ROOT).toByteArray(Charsets.US_ASCII))) {
            throw SdkException(SdkFailure.SendBlocked, reason = 1)
        }
        store.verify(address, identity)
    }
    override suspend fun untrustRecipient(address: String) {
        (trust ?: throw SdkException(SdkFailure.DraftUnsupported)).untrust(address)
    }
    override suspend fun sendDraft(id: ReadId, options: WriteSend): ReadId? = api {
        require(options.sendAtMillis == null || options.sendAtMillis >= 0)
        facade.velinSendDraft(id.native(), VelinSendOptions(options.passwords.map { (address, password) -> VelinExternalPassword(address, password) },
            options.sendAtMillis?.toULong(), options.allowUndo)).sendJob?.readId()
    }
    override suspend fun cancelSend(mail: ReadId, sendJob: ReadId?): Unit = api { facade.velinCancelSend(mail.native(), sendJob?.native()) }
    override suspend fun resolveRecipient(address: String): ReadRecipient = api {
        val result = facade.velinResolveRecipient(address)
        ReadRecipient(result.internal, when (result.keyState) {
            0L -> ReadRecipientKeyState.NoEntry
            1L -> ReadRecipientKeyState.TrustStoreUnsupported
            2L -> ReadRecipientKeyState.Mismatch
            3L -> ReadRecipientKeyState.VerifiedTofu
            4L -> ReadRecipientKeyState.VerifiedManual
            else -> throw SdkException(SdkFailure.Protocol)
        })
    }
    override suspend fun saveDraft(draft: WriteDraft): SavedDraftRead = api {
        fun ReadAddress.sender() = VelinSender(address, name)
        val saved = facade.velinSaveDraft(VelinDraftInput(draft.id?.native(), draft.sender.sender(), draft.to.map { it.sender() },
            draft.cc.map { it.sender() }, draft.bcc.map { it.sender() }, draft.subject, draft.html, draft.confidential,
            draft.attachments.map { it.native() }, draft.previous?.native(), draft.conversationType,
            draft.forwarded.map { it.native() }, draft.newFiles.map { VelinNewFile(it.name, it.mimeType, it.bytes) }))
        SavedDraftRead(saved.id.readId(), saved.added.map { it.metadata() })
    }
    override suspend fun loadDraft(id: ReadId): ReadMessage = api {
        val content = facade.velinLoadDraft(id.native())
        val mail = content.mail
        val details = content.details
        require(mail.id?.readId() == id && mail.mailDetailsDraft != null)
        fun MailAddress.address() = ReadAddress(address, name)
        ReadMessage(id, mail.sender.address(), details.recipients.toRecipients.map { it.address() },
            details.recipients.ccRecipients.map { it.address() }, details.recipients.bccRecipients.map { it.address() },
            details.replyTos.map { ReadAddress(it.address, it.name) }, mail.subject, 0, mail.confidential, mail.unread,
            true, mail.phishingStatus, mail.encryptionAuthStatus, details.body.compressedText ?: details.body.text.orEmpty(),
            mail.sendAt?.millis(), attachments = content.attachments.map { it.metadata() })
    }
    override suspend fun setUnread(ids: List<ReadId>, unread: Boolean): Unit = api {
        facade.setUnreadStatusForMails(ids.distinct().map { it.native() }, unread)
    }
    override suspend fun move(ids: List<ReadId>, target: ReadFolder): Unit = api {
        // Exact folder IDs are required for undo, including Trash and Archive.
        facade.velinMove(ids.map { it.native() }, target.id.native())
    }
    override suspend fun applyLabels(ids: List<ReadId>, added: List<ReadId>, removed: List<ReadId>): Unit = api {
        facade.velinLabels(ids.map { it.native() }, added.map { it.native() }, removed.map { it.native() })
    }
    override suspend fun delete(ids: List<ReadId>, folder: ReadId): Unit = api {
        facade.velinDelete(ids.map { it.native() }, folder.native())
    }
    override suspend fun reportMail(id: ReadId, type: Long): Boolean = api { facade.velinReportMail(id.native(), type) }
    override suspend fun markPhishing(id: ReadId): Boolean = api { facade.velinMarkPhishing(id.native()) }
    override suspend fun markResponded(sent: ReadId): ReadResponded? = api {
        facade.velinMarkResponded(sent.native())?.let { ReadResponded(it.previous.readId(), it.replyType) }
    }
    private val attachmentParents = LinkedHashMap<ReadId, ReadId>()
    override fun close() { synchronized(attachmentParents) { attachmentParents.clear() }; facade.close() }
    private fun TutanotaFile.metadata(): ReadAttachment {
        if (errors.isNotEmpty() || size < 0) throw SdkException(SdkFailure.InvalidKey)
        return ReadAttachment(requireNotNull(id).readId(), name, mimeType ?: "application/octet-stream", size, cid)
    }
    override suspend fun attachment(id: ReadId, mail: ReadId?): ReadAttachmentContent = api {
        // Mail restored from the offline store was never loaded in this session.
        val parent = mail ?: synchronized(attachmentParents) { attachmentParents[id] }
            ?: throw SdkException(SdkFailure.Protocol)
        val file = facade.velinAttachment(IdTupleGenerated(parent.list, parent.element), IdTupleGenerated(id.list, id.element))
        val metadata = file.metadata()
        require(metadata.id == id && metadata.size <= 20 * 1024 * 1024)
        val bytes = facade.velinAttachmentContent(IdTupleGenerated(parent.list, parent.element), IdTupleGenerated(id.list, id.element))
        // metadata.size can be the encrypted size, so it only bounds the plaintext.
        require(bytes.size.toLong() <= metadata.size)
        ReadAttachmentContent(metadata, bytes)
    }
    override suspend fun registerPush(identifier: String, displayName: String, language: String): Boolean = api {
        facade.velinRegisterPush(identifier, displayName, language)
    }
    override val settings: SdkMailSettings = NativeMailSettings(facade)
    override suspend fun senders(): List<ReadAddress> = api {
        facade.velinSenders().map { ReadAddress(it.address, it.name) }
    }
    override suspend fun contacts(): List<ReadContact> = api {
        facade.velinContacts().map { ReadContact(it.firstName, it.lastName, it.nickname, it.company, it.addresses) }
    }
    override suspend fun folders(): List<ReadFolder> = api {
        facade.velinFolders().map { folder ->
            if (folder.errors.isNotEmpty()) throw SdkException(SdkFailure.InvalidKey)
            ReadFolder(requireNotNull(folder.id).readId(), folder.name, folder.folderType,
                folder.parentFolder?.readId(), folder.entries, requireNotNull(folder.ownerGroup), folder.color)
        }
    }
    // EventBusClient.ts:374-381 delivers counts. CounterService GET is not a mailbox snapshot.
    override suspend fun unread(folder: ReadFolder): Long = 0
    override suspend fun entries(list: String, cursor: String?): List<ReadEntry> = api {
        facade.velinEntries(list, cursor).map { ReadEntry(requireNotNull(it.id).elementId, it.mail.readId()) }
    }
    override suspend fun summary(id: ReadId): ReadSummary = api {
        val mail = facade.velinMail(IdTupleGenerated(id.list, id.element))
        if (mail.errors.isNotEmpty() || mail.sender.errors.isNotEmpty()) throw SdkException(SdkFailure.InvalidKey)
        require(mail.id?.readId() == id)
        ReadSummary(requireNotNull(mail.id).readId(), mail.conversationEntry.readId(),
            mail.sender.address, mail.sender.name, mail.subject, mail.receivedDate.also { require(it <= Long.MAX_VALUE.toULong()) }.toLong(),
            mail.unread, mail.attachments.isNotEmpty(), mail.confidential, mail.replyType, mail.sets.map { it.readId() })
    }
    override suspend fun conversation(id: ReadId): List<ReadId> = api {
        val entries = facade.velinConversation(id.list)
        require(entries.any { it.id?.readId() == id })
        entries.mapNotNull { it.mail?.readId() }.distinct()
    }
    override suspend fun message(id: ReadId): ReadMessage = api {
        val mail = facade.velinMail(IdTupleGenerated(id.list, id.element))
        val details = facade.velinDetails(IdTupleGenerated(id.list, id.element))
        if (mail.errors.isNotEmpty() || mail.sender.errors.isNotEmpty() || details.body.errors.isNotEmpty() ||
            details.replyTos.any { it.errors.isNotEmpty() } ||
            (details.recipients.toRecipients + details.recipients.ccRecipients + details.recipients.bccRecipients).any { it.errors.isNotEmpty() }) {
            throw SdkException(SdkFailure.InvalidKey)
        }
        require(mail.id?.readId() == id)
        require(mail.attachments.size <= 100)
        val attachments = mail.attachments.map { fileId ->
            facade.velinAttachment(IdTupleGenerated(id.list, id.element), fileId).metadata().also {
                require(it.id == fileId.readId())
            }
        }
        synchronized(attachmentParents) {
            attachments.forEach { attachmentParents[it.id] = id }
        }
        ReadMessage(id, ReadAddress(mail.sender.address, mail.sender.name),
            details.recipients.toRecipients.map { ReadAddress(it.address, it.name) },
            details.recipients.ccRecipients.map { ReadAddress(it.address, it.name) },
            details.recipients.bccRecipients.map { ReadAddress(it.address, it.name) },
            details.replyTos.map { ReadAddress(it.address, it.name) }, mail.subject,
            details.sentDate.millis(), mail.confidential, mail.unread, mail.mailDetailsDraft != null,
            mail.phishingStatus, mail.encryptionAuthStatus,
            details.body.compressedText ?: details.body.text ?: "", mail.sendAt?.millis(), details.authStatus, attachments, mail.state)
    }
    private suspend fun <T> api(block: suspend () -> T): T = try { block() }
    catch (e: ApiCallException) { throw apiException(e) }
    catch (_: IllegalArgumentException) { throw SdkException(SdkFailure.Protocol) }
    catch (_: IllegalStateException) { throw SdkException(SdkFailure.Protocol) }
}
private fun IdTupleGenerated.readId() = ReadId(listId, elementId)

private fun ULong.millis(): Long { require(this <= Long.MAX_VALUE.toULong()); return toLong() }

private fun ReadId.native() = IdTupleGenerated(list, element)
