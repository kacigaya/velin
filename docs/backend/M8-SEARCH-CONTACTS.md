# M8 search and contact suggestions

Protocol source: release `tutanota-release-366.261105.0`, commit
`332e57461cdc4fe4a4ad9bdc8555f56df02931c0`. No live Tuta request ran.
No production dependency was added. The offline store keeps its format: no SQLCipher and no migration.

Velin can now search saved mail offline and suggest recipients from the user's Tuta contacts.

## Contracts

```kotlin
fun search(account: AccountId, query: String): Flow<Outcome<List<MailSummary>>>
fun searchCoverage(account: AccountId): Flow<SearchCoverage>
suspend fun loadOlderMail(account: AccountId): Outcome<Unit>
fun suggestRecipients(account: AccountId, query: String): Flow<List<Recipient>>
data class SearchCoverage(val mails: Int, val completeSince: Instant?, val foldersNotLoaded: Int)
```

1. `search` emits again after each save of the read cache, so new or deleted mail changes open results.
   A blank query emits an empty list. The flow runs the match on `Dispatchers.Default`. Cancelling the collector stops it.
2. `searchCoverage` tells the user what search covers. `completeSince` is the date from which every loaded
   folder is saved. `foldersNotLoaded` counts folders without saved mail.
3. `loadOlderMail` saves one more page of each folder that is not complete. It needs the server.
4. `suggestRecipients` returns at most 10 recipients with type `Unknown`. The composer resolves the type as before.

## Search

Upstream indexes mail in a local database. The free range is 28 days
(`TutanotaConstants.ts:451 FREE_MAIL_INDEX_DEFAULT_RANGE_DAYS`), and the indexer downloads mail to fill it.
Velin has no database, so it searches the read cache instead:

1. Mail summaries of every loaded page, in every folder. This includes mail restored from the offline store.
2. Opened mails: sender, all recipients and the subject.
3. The body text of opened mails. Velin converts the saved HTML to text with `DraftHtml.toPlainText`. Script and style
   text is dropped.

Matching (`MailSearch.kt`):

1. The query splits on white space. Every term must occur in the subject, a name, an address or the body.
2. Text is compared after Unicode NFD without combining marks, in lower case. "cafe" finds "Café".
3. Results are sorted newest first. There is no relevance ranking.

The body text cache is a `WeakHashMap` keyed by the raw body string, in memory only. No clear text is written to disk.
The offline file stays encrypted with AES-256-GCM, as [M4-SYNC.md](M4-SYNC.md) describes.

### Coverage and older mail

A folder is complete when its saved page has no next page. The offline store cuts each page to 200 mails and drops its
cursor, so a page of exactly 200 mails without a next page counts as incomplete back to its oldest mail. A page with
more mails was loaded in this session and keeps its own cursor. `completeSince` is the latest of these dates over all
incomplete folders.

"Load older mail" (`BackendReadRepository.loadOlderMail`) loads, for each incomplete folder, pages until one adds a mail,
at most 10 pages. A folder without a saved page starts from its first page. A folder whose first load failed, for
example offline, has no saved page: it counts as not loaded and is not written to the offline store. A cut page also starts from its first page,
then follows the cursor down to the older mail.

Limits:

1. The offline store keeps at most 200 mails per folder and 100 opened mails with 4 Mi characters of body. Older mail
   loaded in a session is searchable in that session. After a restart, each folder keeps its newest 200 mails.
2. Opening a folder replaces its page with the first server page, as before. The older summaries stay searchable in the
   session, but the coverage line counts only the first page again.
3. Only opened mail has a body to search. Velin does not download bodies to index them.
4. Search reads labels as filters of folders. A mail that only a label page loaded is searchable, but labels do not
   count for coverage.
5. Each search scans all saved summaries. At the store limits this is a few thousand mails, so no index is kept.

## Contact suggestions

Upstream `ContactModel.ts:217-221` loads the root `ContactList` of the user group (`loadRoot(ContactListTypeRef,
userGroup)`), then the contacts in its `contacts` list. `RecipientsSearchModel.ts` suggests contacts by name and address.
Velin does the same in the Rust overlay:

1. `contacts_client.rs` adds `CryptoEntityClient.velin_contacts`. It reads the `RootInstance` at
   `[userGroup, ContactList.rootId]`, checks its ID, loads the `ContactList`, checks it decrypted, and loads all `Contact`
   entities of the list. The release SDK decrypts them with the contact group key.
2. `contacts.rs` exports `MailFacade.velin_contacts`. It returns only the first name, last name, nickname, company and the
   trimmed mail addresses. A contact or address that failed decryption is skipped, so a wrong name never shows beside an
   address. A contact without an address is skipped.
3. `contacts_source.py` applies both to the exported source. `build-sdk.sh` runs it after the attachment overlay.
4. Velin never writes contacts.

The data layer (`SdkMailReadSource.contacts`) turns each address into one `Address` with the display name of
`ContactUtils.ts:42 getContactDisplayName`: the nickname, else first and last name. Velin then falls back to the company,
as `getContactListName` does. At most 10,000 addresses
are kept. `OfflineState.contacts` saves them in the encrypted offline file. Files without the field load with no contacts.

### Refresh

1. The first suggestion of a session loads the contacts. A failed load uses the saved contacts and retries after one
   minute. A load cancelled by the next keystroke is not a failure: the next suggestion loads again.
2. A `Contact` entity event (tutanota type 64) marks the contacts changed. The batch then loads them again. A batch
   without a contact event never loads contacts. A failed load does not hold the batch cursor; the next suggestion or
   contact event retries after one minute.
3. Sign-out and account removal delete the offline file with the contacts.

### Matching

1. Every term must occur in the name or the address, compared as in search.
2. Contacts come first, then addresses from saved mail: list headings and the sender and recipients of opened mail.
3. Inside each source, a term at the start of a word ranks before a term inside a word. Then names sort alphabetically.
4. The user's own sender addresses are left out. One address shows once; a contact wins over saved mail.

## UI

The mailbox top bar has a search button. Search opens as a list pane (`SearchRoute`):

1. A search field with back and clear buttons. Typing waits 250 ms before it searches. The query is kept in the saved
   state, so it survives process death.
2. The coverage line, with a "Load older mail" button while coverage is not complete. The line is a polite live region.
3. Results use the mail row without selection or swipe actions. A result count is a polite live region.
4. Start, searching, no match and failure states use the kit status views.
5. A result opens in the reader. On a tablet the reader shows beside the results, and the open row stays marked.
6. Back and predictive back close the reader, then search. Choosing a folder closes search.

## Checks

- `SearchAndContactsTest`: term normalization, field and body matching, offline search after a restart, coverage, older
  mail paging, cancellation, suggestion ranking, contact save and refresh on entity events, a failed contact load
  that keeps the cursor, a cancelled contact load, batches without contact events, a folder past 200 mails, and a failed
  first folder load.
- `OfflineStoreTest`: contacts round trip, and old files load without contacts.
- `SearchViewModelTest`: debounce, blank queries, failure, open, coverage, older mail and the saved query.
- `SearchScreenshotTest`: results, start, no match with loading, and a narrow phone.
- Rust: `velin_contacts_keep_addresses_and_skip_failed_decryption`.

## Live checks pending

1. Contacts of a real account load and decrypt, including contacts made in the web client and imported vCards.
2. A contact created, changed and deleted in another client updates the suggestions through the event bus.
3. "Load older mail" pages a large real folder and a folder whose saved page was cut.
4. Offline cold start finds saved mail and shows saved contacts.

## Pinned source evidence

| Behavior | Release file and line |
| --- | --- |
| Contact list root of the user group | [src/applications/common/contactsFunctionality/ContactModel.ts:217](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/src/applications/common/contactsFunctionality/ContactModel.ts#L217) |
| Root lookup | [src/platform-kit/network/EntityClient.ts:163](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/src/platform-kit/network/EntityClient.ts#L163) |
| Contact indexer source list | [src/applications/mail-app/workerUtils/index/ContactIndexer.ts:51](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/src/applications/mail-app/workerUtils/index/ContactIndexer.ts#L51) |
| Recipient search | [src/applications/common/misc/RecipientsSearchModel.ts:58](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/src/applications/common/misc/RecipientsSearchModel.ts#L58) |
| Free mail index range | [src/platform-kit/app-env/TutanotaConstants.ts:451](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/src/platform-kit/app-env/TutanotaConstants.ts#L451) |
| Mail search | [src/applications/mail-app/workerUtils/index/OfflineStorageSearchFacade.ts:25](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/src/applications/mail-app/workerUtils/index/OfflineStorageSearchFacade.ts#L25) |
| Release Rust contact facade (not exported) | [tuta-sdk/rust/sdk/src/contacts/contact_facade.rs:33](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/tuta-sdk/rust/sdk/src/contacts/contact_facade.rs#L33) |
