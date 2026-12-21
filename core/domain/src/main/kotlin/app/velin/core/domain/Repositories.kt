package app.velin.core.domain

import kotlinx.coroutines.flow.Flow

interface AuthRepository {
    val state: Flow<AuthState>
    /** Accounts signed in on this device. Each opens without its password. The most recently opened is last. */
    val accounts: Flow<List<Account>>
    /** Takes ownership of password and clears it after use. Never log it. */
    suspend fun signIn(address: String, password: CharArray)
    suspend fun answerSecondFactor(answer: SecondFactorAnswer)
    suspend fun cancelSignIn()
    suspend fun resume(account: AccountId)
    suspend fun removeSavedAccount(account: AccountId): Outcome<Unit>
    suspend fun signOut(account: AccountId): Outcome<Unit>
    fun claimLaunchResume(): Boolean
}
interface MailboxRepository {
    fun folders(account: AccountId): Flow<List<Folder>>
    fun labels(account: AccountId): Flow<List<Label>>
    fun senders(account: AccountId): Flow<List<SenderAlias>>
    fun syncState(account: AccountId): Flow<SyncState>
    suspend fun sync(account: AccountId): Outcome<Unit>
}
interface MailRepository {
    fun messages(account: AccountId, folder: FolderId): Flow<MailPage>
    fun conversation(account: AccountId, id: ConversationId): Flow<Outcome<Conversation>>
    suspend fun loadMore(account: AccountId, folder: FolderId, cursor: PageCursor): Outcome<Unit>
    suspend fun load(account: AccountId, id: MailId): Outcome<MailMessage>
    /** Requires an active conversation collector. Consent ends with its last collector. */
    suspend fun allowExternalContent(account: AccountId, mailId: MailId): Outcome<Unit> = Outcome.Failed(Failure.Unsupported)
    suspend fun inlineImage(account: AccountId, id: AttachmentId): Outcome<InlineImage> = Outcome.Failed(Failure.Unsupported)
    suspend fun setUnread(account: AccountId, ids: List<MailId>, unread: Boolean): Outcome<Unit>
    suspend fun move(account: AccountId, ids: List<MailId>, target: FolderId): Outcome<Unit>
    /** Replaces labels on each selected mail. An empty list removes all labels. At most five labels per mail. */
    suspend fun setLabels(account: AccountId, ids: List<MailId>, labels: List<LabelId>): Outcome<Unit>
    /** Read before moving. Keep this map for undo, then move each group back to its folder. */
    suspend fun currentFolders(account: AccountId, ids: List<MailId>): Outcome<Map<MailId, FolderId>> = Outcome.Failed(Failure.Unsupported)
    /** Permanent deletion is restricted to mails currently in Trash or Spam. */
    suspend fun delete(account: AccountId, ids: List<MailId>): Outcome<Unit> = Outcome.Failed(Failure.Unsupported)
    suspend fun loadDraft(account: AccountId, id: MailId): Outcome<Draft> = Outcome.Failed(Failure.Unsupported)
    /** Builds an unsaved reply or forward of [previous]: recipients, subject, quoted text and, for a forward, its files. */
    suspend fun prepareResponse(account: AccountId, previous: MailId, kind: ResponseKind): Outcome<Draft> =
        Outcome.Failed(Failure.Unsupported)
    /** The starting plain text of a new mail: the user's signature, as upstream appendEmailSignature places it. */
    suspend fun newMailText(account: AccountId): String = ""
    suspend fun recipientFingerprint(account: AccountId, address: String): Outcome<String> = Outcome.Failed(Failure.Unsupported)
    suspend fun verifyRecipient(account: AccountId, address: String, fingerprint: String): Outcome<Unit> = Outcome.Failed(Failure.Unsupported)
    suspend fun untrustRecipient(account: AccountId, address: String): Outcome<Unit> = Outcome.Failed(Failure.Unsupported)
    suspend fun resolveRecipient(account: AccountId, address: String): Outcome<Recipient> = Outcome.Failed(Failure.Unsupported)
    suspend fun saveDraft(account: AccountId, draft: Draft): Outcome<SavedDraft>
    /** The draft last saved with [Draft.localKey] [key], kept on the device until the draft is sent or deleted. */
    suspend fun draftForKey(account: AccountId, key: String): MailId? = null
    suspend fun sendDraft(account: AccountId, id: DraftId, options: SendOptions = SendOptions()): Outcome<SendReceipt>
    /** Stops a send that the server holds for undo, or a scheduled mail when [sendJob] is null. The mail returns to Drafts. */
    suspend fun cancelSend(account: AccountId, mail: MailId, sendJob: EntityId? = null): Outcome<Unit> = Outcome.Failed(Failure.Unsupported)
    /**
     * Reports mails to Tuta. Each report sends that mail's session key, so the server can read the mail: ask the
     * user first. Tuta team mail and mail deleted meanwhile are skipped.
     */
    suspend fun report(account: AccountId, ids: List<MailId>, type: MailReportType): Outcome<Unit> = Outcome.Failed(Failure.Unsupported)
    /** Marks a mail as phishing, as upstream does before it moves and reports it. */
    suspend fun markPhishing(account: AccountId, id: MailId): Outcome<Unit> = Outcome.Failed(Failure.Unsupported)
    /** Marks the mail a sent reply or forward answers, as upstream does. Best effort; sending already happened. */
    suspend fun markResponded(account: AccountId, sent: MailId): Outcome<Unit> = Outcome.Failed(Failure.Unsupported)
    suspend fun downloadAttachment(account: AccountId, id: AttachmentId): Outcome<java.io.File>
    /** Searches saved mail only, newest first. All terms must match, without case or accents. */
    fun search(account: AccountId, query: String): Flow<Outcome<List<MailSummary>>>
    fun searchCoverage(account: AccountId): Flow<SearchCoverage> = kotlinx.coroutines.flow.flowOf(SearchCoverage(0, null, 0))
    /** Saves one more page of each folder that is not complete, so [search] reaches further back. Needs the server. */
    suspend fun loadOlderMail(account: AccountId): Outcome<Unit> = Outcome.Failed(Failure.Unsupported)
    fun suggestRecipients(account: AccountId, query: String): Flow<List<Recipient>>
}
