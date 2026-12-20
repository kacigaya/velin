package app.velin.core.data

import app.velin.core.domain.*
import app.velin.core.sdk.*
import app.velin.core.html.DraftHtml
import java.time.Instant
import kotlinx.coroutines.CancellationException

internal interface SessionReadAccess {
    suspend fun <T> read(account: AccountId, operation: suspend (SdkMailReader) -> Outcome<T>): Outcome<T>
}

/** Session adapter. Sender authentication remains unverified. */
internal class SdkMailReadSource(private val sessions: SessionReadAccess) : MailReadSource {
    override suspend fun recipientFingerprint(account: AccountId, address: String): Outcome<String> = read(account) {
        it.recipientFingerprint(address.trim().lowercase(java.util.Locale.ROOT))
    }
    override suspend fun verifyRecipient(account: AccountId, address: String, fingerprint: String): Outcome<Unit> = read(account) {
        it.verifyRecipient(address.trim().lowercase(java.util.Locale.ROOT), fingerprint)
    }
    override suspend fun untrustRecipient(account: AccountId, address: String): Outcome<Unit> = read(account) {
        it.untrustRecipient(address.trim().lowercase(java.util.Locale.ROOT))
    }
    override suspend fun sendDraft(account: AccountId, id: DraftId, options: SendOptions): Outcome<SendReceipt> = read(account) { sdk ->
        val job = sdk.sendDraft(id.value.value.readId(), WriteSend(options.externalPasswords, options.sendAt?.toEpochMilli(), options.allowUndo))
        SendReceipt(id.value, job?.domain())
    }
    override suspend fun cancelSend(account: AccountId, mail: MailId, sendJob: EntityId?): Outcome<Unit> = read(account) { sdk ->
        sdk.cancelSend(mail.value.readId(), sendJob?.readId())
    }
    override suspend fun resolveRecipient(account: AccountId, address: String): Outcome<Recipient> {
        // RecipientsModel cleans addresses before resolving their type.
        val cleaned = address.trim().lowercase(java.util.Locale.ROOT)
        if (cleaned.length !in 3..254 || cleaned.count { it == '@' } != 1 ||
            cleaned.startsWith('@') || cleaned.endsWith('@') || cleaned.any { it.isWhitespace() || it.isISOControl() }) {
            return Outcome.Failed(Failure.RecipientResolution(RecipientResolutionReason.InvalidAddress))
        }
        return read(account) { sdk ->
            val resolved = sdk.resolveRecipient(cleaned)
            Recipient(Address(cleaned), if (resolved.internal) RecipientType.Internal else RecipientType.External,
                keyState = when (resolved.keyState) {
                    ReadRecipientKeyState.NoEntry -> RecipientKeyState.NoEntry
                    ReadRecipientKeyState.TrustStoreUnsupported -> RecipientKeyState.TrustStoreUnsupported
                    ReadRecipientKeyState.Mismatch -> RecipientKeyState.Mismatch
                    ReadRecipientKeyState.VerifiedTofu -> RecipientKeyState.VerifiedTofu
                    ReadRecipientKeyState.VerifiedManual -> RecipientKeyState.VerifiedManual
                })
        }
    }
    override suspend fun saveDraft(account: AccountId, draft: Draft): Outcome<SavedDraft> = read(account) { sdk ->
        if (draft.scheduledSendAt != null) throw SdkException(SdkFailure.DraftUnsupported)
        require(draft.sender.enabled && (draft.to + draft.cc + draft.bcc).none { it.invalid })
        val html = draft.htmlBody?.takeIf { DraftHtml.toPlainText(it) == draft.plainText }
            ?: DraftHtml.fromPlainText(draft.plainText)
        val existingId = draft.id?.value?.value?.readId()
        val forwarding = existingId == null && draft.response?.kind == ResponseKind.Forward
        val files = draft.attachments.map { it.id.value.readId() }
        val input = WriteDraft(existingId, ReadAddress(draft.sender.address.address, draft.sender.address.name),
            draft.to.map { ReadAddress(it.address.address, it.address.name) }, draft.cc.map { ReadAddress(it.address.address, it.address.name) },
            draft.bcc.map { ReadAddress(it.address.address, it.address.name) }, draft.subject, html, draft.confidential,
            if (forwarding) emptyList() else files, draft.response?.previous?.value?.readId(),
            when (draft.response?.kind) { null -> 0L; ResponseKind.Reply, ResponseKind.ReplyAll -> 1L; ResponseKind.Forward -> 2L },
            if (forwarding) files else emptyList(), draft.newAttachments.map { WriteFile(it.name, it.mimeType, it.bytes) })
        val saved = sdk.saveDraft(input)
        require(existingId == null || saved.id == existingId)
        SavedDraft(DraftId(MailId(saved.id.domain())), (if (forwarding) emptyList() else draft.attachments) + saved.added.map { it.domainAttachment() })
    }
    override suspend fun loadDraft(account: AccountId, id: MailId): Outcome<Draft> = read(account) { sdk ->
        val mail = sdk.loadDraft(id.value.readId())
        require(mail.id.domain() == id.value && mail.draft)
        val sender = sdk.senders().singleOrNull { it.address == mail.sender.address }
        Draft(DraftId(id), SenderAlias(mail.sender.address(), enabled = sender != null),
            mail.to.map { Recipient(it.address(), RecipientType.Unknown) }, mail.cc.map { Recipient(it.address(), RecipientType.Unknown) },
            mail.bcc.map { Recipient(it.address(), RecipientType.Unknown) }, mail.subject, DraftHtml.toPlainText(mail.body),
            mail.confidential, mail.attachments.map { it.domainAttachment() }, mail.scheduledMillis?.let(Instant::ofEpochMilli), htmlBody = mail.body)
    }
    override suspend fun setUnread(account: AccountId, ids: List<MailId>, unread: Boolean): Outcome<Unit> = read(account) { sdk ->
        ids.distinct().chunked(50).forEach { batch -> sdk.setUnread(batch.map { it.value.readId() }, unread) }
    }
    override suspend fun currentFolders(account: AccountId, ids: List<MailId>): Outcome<Map<MailId, FolderId>> = read(account) { sdk ->
        val folders = sdk.folders().filter { it.kind != 7L && it.kind != 8L }
        ids.distinct().associateWith { id ->
            val mail = sdk.summary(id.value.readId())
            require(mail.id == id.value.readId())
            FolderId(requireNotNull(folders.singleOrNull { it.id in mail.sets }).id.domain())
        }
    }
    override suspend fun move(account: AccountId, ids: List<MailId>, target: FolderId): Outcome<Unit> = read(account) { sdk ->
        val folder = sdk.folders().singleOrNull { it.id.domain() == target.value && it.kind != 7L && it.kind != 8L }
            ?: return@read null
        batches(ids).forEach { sdk.move(it, folder) }
    }
    override suspend fun setLabels(account: AccountId, ids: List<MailId>, labels: List<LabelId>): Outcome<Unit> = read(account) { sdk ->
        val sets = sdk.folders()
        val available = sets.filter { it.kind == 8L }.map { it.id }.toSet()
        val desired = labels.distinct().map { it.value.readId() }.toSet()
        require(desired.size <= 5 && available.containsAll(desired))
        // Preflight every mail before writing. Label replacement is per mail, never per conversation.
        val changes = ids.distinct().map { id ->
            val mail = sdk.summary(id.value.readId())
            require(mail.id == id.value.readId())
            val existing = mail.sets.filter { it in available }.toSet()
            Triple(id.value.readId(), (desired - existing).toList(), (existing - desired).toList())
        }
        changes.groupBy { Triple(it.first.list, it.second, it.third) }.forEach { (_, group) ->
            val added = group.first().second
            val removed = group.first().third
            if (added.isNotEmpty() || removed.isNotEmpty()) group.chunked(50).forEach { batch ->
                sdk.applyLabels(batch.map { it.first }, added, removed)
            }
        }
    }
    // MailReportType: PHISHING 0, SPAM 1.
    override suspend fun report(account: AccountId, ids: List<MailId>, type: MailReportType): Outcome<Unit> = read(account) { sdk ->
        ids.distinct().forEach { sdk.reportMail(it.value.readId(), if (type == MailReportType.Phishing) 0L else 1L) }
    }
    override suspend fun markPhishing(account: AccountId, id: MailId): Outcome<Unit> = read(account) { sdk ->
        sdk.markPhishing(id.value.readId())
        Unit
    }
    override suspend fun markResponded(account: AccountId, sent: MailId): Outcome<RespondedMail?> = read(account) { sdk ->
        sdk.markResponded(sent.value.readId())?.let { RespondedMail(MailId(it.previous.domain()), replyType(it.replyType)) }
    }
    override suspend fun delete(account: AccountId, ids: List<MailId>): Outcome<Unit> = read(account) { sdk ->
        val folders = sdk.folders().filter { it.kind != 7L && it.kind != 8L }
        val locations = ids.distinct().map { id ->
            val mail = sdk.summary(id.value.readId())
            require(mail.id == id.value.readId())
            val folder = requireNotNull(folders.singleOrNull { it.id in mail.sets })
            require(folder.kind == 3L || folder.kind == 5L)
            id.value.readId() to folder.id
        }
        locations.groupBy { it.second }.forEach { (folder, mails) ->
            mails.map { it.first }.groupBy { it.list }.values.forEach { bag ->
                bag.chunked(50).forEach { sdk.delete(it, folder) }
            }
        }
    }
    private fun batches(ids: List<MailId>): List<List<ReadId>> = ids.distinct().map { it.value.readId() }
        .groupBy { it.list }.values.flatMap { it.chunked(50) }

    override suspend fun contacts(account: AccountId): Outcome<List<Address>> = read(account) { sdk ->
        sdk.contacts().flatMap { contact ->
            val name = contactName(contact.firstName, contact.lastName, contact.nickname, contact.company)
            contact.addresses.map { Address(it, name) }
        }.take(MAX_CONTACT_ADDRESSES)
    }
    override suspend fun mailbox(account: AccountId): Outcome<MailboxSnapshot> = read(account) { sdk ->
        val sets = sdk.folders()
        val labels = sets.filter { it.kind == 8L }.map { Label(LabelId(it.id.domain()), it.name, it.color) }
        val folders = sets.filter { it.kind != 8L && it.kind != 7L }.map {
            Folder(FolderId(it.id.domain()), it.name, folderKind(it.kind), unreadOrZero(sdk, it),
                it.parent?.let { p -> FolderId(p.domain()) })
        }
        MailboxSnapshot(folders, labels, sdk.senders().defaultFirst(sdk).map { SenderAlias(it.address(), enabled = true) },
            sets.filter { it.kind != 7L }.associate { it.entries to it.id.domain() })
    }
    override suspend fun locate(account: AccountId, ids: List<MailId>): Outcome<Map<MailId, LocatedMail?>> = read(account) { sdk ->
        val sets = sdk.folders()
        val folders = sets.filter { it.kind != 7L && it.kind != 8L }
        ids.distinct().associateWith { id ->
            val mail = try { sdk.summary(id.value.readId()) }
            catch (e: SdkException) { if (e.failure == SdkFailure.NotFound) return@associateWith null else throw e }
            require(mail.id == id.value.readId())
            LocatedMail(summary(mail, sets), folders.singleOrNull { it.id in mail.sets }?.let { FolderId(it.id.domain()) })
        }
    }
    /**
     * Unread counts come over the event bus (MailModel.ts:455-478); CounterService GET returns 400
     * for mail folders. Counts stay best effort while the connection starts or reconnects.
     */
    private suspend fun unreadOrZero(sdk: SdkMailReader, folder: ReadFolder): Int = try {
        sdk.unread(folder).takeIf { it in 0..Int.MAX_VALUE.toLong() }?.toInt() ?: 0
    } catch (e: CancellationException) { throw e
    } catch (_: SdkException) { 0 }

    override suspend fun page(account: AccountId, folder: FolderId, cursor: PageCursor?): Outcome<MailPage> = read(account) { sdk ->
        val sets = sdk.folders()
        val target = sets.singleOrNull { it.id.domain() == folder.value } ?: return@read null
        val entries = sdk.entries(target.entries, cursor?.value?.value)
        require(entries.size <= 50 && entries.map { it.cursor }.distinct().size == entries.size)
        val summaries = entries.map { entry -> summary(sdk.summary(entry.mail), sets) }
        MailPage(summaries, if (entries.size == 50) PageCursor(ElementId(entries.last().cursor)) else null)
    }
    override suspend fun conversation(account: AccountId, id: ConversationId): Outcome<List<MailSummary>> = read(account) { sdk ->
        val sets = sdk.folders()
        // ConversationViewModel.ts:276 uses loadMultiple, which leaves out mail deleted since. One
        // permanently deleted reply must not make the whole conversation fail.
        sdk.conversation(id.value.readId()).mapNotNull { mail ->
            val read = try { sdk.summary(mail) }
            catch (e: SdkException) { if (e.failure == SdkFailure.NotFound) return@mapNotNull null else throw e }
            summary(read, sets).copy(conversationId = id)
        }.distinctBy { it.id }.sortedBy { it.receivedAt }.ifEmpty { throw SdkException(SdkFailure.NotFound) }
    }
    override suspend fun message(account: AccountId, id: MailId): Outcome<MailMessage> = read(account) { sdk ->
        val mail = sdk.message(id.value.readId())
        require(mail.id.domain() == id.value)
        MailMessage(id, mail.sender.address(), mail.to.map { it.address() }, mail.cc.map { it.address() },
            mail.bcc.map { it.address() }, mail.replyTo.map { it.address() }, mail.subject,
            Instant.ofEpochMilli(mail.sentMillis), mail.confidential, mail.unread, mail.draft,
            BodyState.Loading, mail.attachments.map { it.domainAttachment() }, MailAuthentication.Unknown,
            when {
                mail.phishing == 1L -> MailFinding.Phishing
                // EncryptionAuthStatus TUTACRYPT_AUTHENTICATION_FAILED. Upstream shows no banner for it.
                // Velin warns, because the SDK checks the sender key against the pinned identity.
                mail.confidential && mail.encryptionAuth == 2L -> MailFinding.SenderKeyMismatch
                mail.mailAuthStatus in listOf(1L, 3L, 4L) -> MailFinding.AuthenticationFailed
                mail.encryptionAuth == 5L -> MailFinding.DeprecatedSenderKey
                // MailViewerViewModel.ts:427-442: only SOFT_FAIL (2) is "uncertain".
                mail.mailAuthStatus == 2L -> MailFinding.AuthenticationUncertain
                else -> null
            }, mail.scheduledMillis?.let(Instant::ofEpochMilli), received = mail.state == MAIL_STATE_RECEIVED,
            // MailViewerViewModel.ts:728-732. MailPhishingStatus UNKNOWN is 0.
            phishingReportable = mail.phishing == 0L && !mail.draft && !isTutaTeamMail(mail))
    }
    override suspend fun body(account: AccountId, id: MailId): Outcome<String> = read(account) { sdk ->
        sdk.message(id.value.readId()).also { require(it.id.domain() == id.value) }.body
    }
    override suspend fun attachment(account: AccountId, id: AttachmentId, mail: MailId?): Outcome<AttachmentContent> = read(account) { sdk ->
        val content = sdk.attachment(id.value.readId(), mail?.value?.readId())
        require(content.metadata.id.domain() == id.value && content.bytes.size.toLong() <= content.metadata.size)
        AttachmentContent(content.metadata.domainAttachment(), content.bytes)
    }

    private suspend fun <T : Any> read(account: AccountId, operation: suspend (SdkMailReader) -> T?): Outcome<T> =
        sessions.read(account) { sdk ->
            try { operation(sdk)?.let { Outcome.Success(it) } ?: Outcome.Failed(Failure.Protocol(404)) }
            catch (e: CancellationException) { throw e }
            catch (e: SdkException) { Outcome.Failed(when (e.failure) {
                SdkFailure.SecureExternalUnsupported, SdkFailure.AttachmentsUnsupported, SdkFailure.DraftUnsupported -> Failure.Unsupported
                SdkFailure.IdentityTrustStorage -> Failure.RecipientResolution(RecipientResolutionReason.TrustStorageUnavailable)
                SdkFailure.SendUnsupported -> Failure.Unsupported.Operation(when (e.reason) {
                    1 -> UnsupportedReason.ScheduledSend
                    3 -> UnsupportedReason.Attachments
                    4 -> UnsupportedReason.ReplyOrForward
                    5 -> UnsupportedReason.IdentityTrustStore
                    7 -> UnsupportedReason.CalendarMail
                    8 -> UnsupportedReason.CustomReplyTo
                    else -> UnsupportedReason.Unspecified
                })
                SdkFailure.SendBlocked -> when (e.reason) {
                    0 -> Failure.SendBlocked(SendBlockReason.RecipientNotFound, e.recipientIndices)
                    1 -> Failure.SendBlocked(SendBlockReason.KeyMismatch, e.recipientIndices)
                    2 -> Failure.SendBlocked(SendBlockReason.PasswordMissing, e.recipientIndices)
                    3 -> Failure.SendBlocked(SendBlockReason.SharedMailbox, e.recipientIndices)
                    else -> Failure.Protocol(502)
                }
                SdkFailure.RecipientRateLimited -> Failure.RecipientResolution(RecipientResolutionReason.RateLimited)
                SdkFailure.RecipientInvalidKey -> Failure.RecipientResolution(RecipientResolutionReason.InvalidKeyData)
                SdkFailure.Network -> Failure.Offline
                SdkFailure.NotFound -> Failure.Protocol(404)
                SdkFailure.InvalidAccessToken -> Failure.Unauthorized
                SdkFailure.InvalidSoftwareVersion -> Failure.InvalidSoftwareVersion
                SdkFailure.InvalidKey -> Failure.Decryption
                else -> Failure.Protocol(502, e.diagnostic)
            }) }
            catch (_: IllegalArgumentException) { Outcome.Failed(Failure.Protocol(502)) }
            catch (_: IllegalStateException) { Outcome.Failed(Failure.Protocol(502)) }
        }
}

// folder_system.rs:14-23; entities/tutanota/Utils.ts:16-28 adds labels and scheduled.
internal fun folderKind(kind: Long): FolderKind = when (kind) {
    0L, 9L -> FolderKind.Custom
    1L -> FolderKind.Inbox
    2L -> FolderKind.Sent
    3L -> FolderKind.Trash
    4L -> FolderKind.Archive
    5L -> FolderKind.Spam
    6L -> FolderKind.Drafts
    10L -> FolderKind.Scheduled
    else -> throw IllegalArgumentException("Unknown folder kind")
}
internal fun ReadId.domain() = EntityId(ListId(list), ElementId(element))
internal fun summary(mail: ReadSummary, sets: List<ReadFolder>): MailSummary = MailSummary(
    MailId(mail.id.domain()), ConversationId(mail.conversationEntry.domain()),
    listOf(Address(mail.senderAddress, mail.senderName)), mail.subject, Instant.ofEpochMilli(mail.receivedMillis),
    mail.unread, mail.hasAttachments, mail.confidential, replyType(mail.replyType), sets.filter { it.kind == 8L && it.id in mail.sets }.map { Label(LabelId(it.id.domain()), it.name, it.color) }, 1)

// SharedMailUtils.ts:225-261. EncryptionAuthStatus null, RSA_NO_AUTHENTICATION, SUCCEEDED and TUTACRYPT_SENDER count.
private fun isTutaTeamMail(mail: ReadMessage): Boolean {
    val address = mail.sender.address
    return mail.confidential && mail.state == MAIL_STATE_RECEIVED && mail.encryptionAuth in setOf(null, 0L, 1L, 4L) &&
        (address == "system@tutanota.de" || address.endsWith("@tutao.de") || address == "no-reply@tutanota.de")
}

internal fun replyType(value: Long): ReplyType = when (value) {
    0L -> ReplyType.None
    1L -> ReplyType.Replied
    2L -> ReplyType.Forwarded
    3L -> ReplyType.RepliedAndForwarded
    else -> throw IllegalArgumentException("Unknown reply type")
}

private fun EntityId.readId() = ReadId(list.value, element.value)
private fun ReadAddress.address() = Address(address, name)

private fun ReadAttachment.domainAttachment() = Attachment(AttachmentId(id.domain()), name, mimeType, size, cid)

// TutanotaConstants.ts MailState.RECEIVED.
private const val MAIL_STATE_RECEIVED = 2L
// Bounds the offline file. Upstream loads every contact; this keeps the file far below its size limit.
private const val MAX_CONTACT_ADDRESSES = 10_000
