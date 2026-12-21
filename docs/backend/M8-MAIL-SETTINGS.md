# M8 mail settings

M8 mail settings add signatures, sender names, the default sender and inbox
rules. Multi-account is not part of this slice. No live Tuta request was sent.
No production dependency was added.

## Contracts

`SettingsRepository` is a new domain interface in `core/domain/Settings.kt`:

```kotlin
fun settings(account: AccountId): Flow<MailSettings?>
suspend fun refresh(account: AccountId): Outcome<MailSettings>
suspend fun setSignature(account: AccountId, type: SignatureType, customText: String): Outcome<Unit>
suspend fun setDefaultSender(account: AccountId, address: String): Outcome<Unit>
suspend fun setSenderName(account: AccountId, address: String, name: String): Outcome<Unit>
suspend fun addInboxRule(account: AccountId, field: InboxRuleField, value: String, target: FolderId,
    excludeFromSpamFilter: Boolean): Outcome<Unit>
suspend fun removeInboxRule(account: AccountId, id: InboxRuleId): Outcome<Unit>
```

`MailRepository` adds one method with a default:

```kotlin
suspend fun newMailText(account: AccountId): String = ""
```

`AppGraph` adds `val settings: SettingsRepository? get() = null`.
`VelinBackend` implements it with `BackendSettingsRepository` and wraps the
mail repository in `SignedMailRepository`.

1. Every change reads TutanotaProperties or MailboxProperties fresh, sends one
   PATCH with only the changed values, then reads again. A failed write leaves
   the cached settings as they were. There is no automatic retry.
2. The domain validation `inboxRuleProblem` runs in the UI and again in the
   repository. Invalid input returns `Failure.Unsupported` without a write.
3. Only the user's own mailbox can change: its enabled addresses are
   `MailSettings.ownAddresses`. Shared mailboxes are read-only. Creating,
   enabling, disabling or deleting addresses is out of scope; the UI points to
   the official app.

## Signatures

[Signature.ts](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/src/applications/mail-app/mail/signature/Signature.ts)
defines the placement.

1. `emailSignatureType` (472, plain number) is 0 default, 1 custom, 2 none.
   `customEmailSignature` (471) is encrypted HTML.
2. The default signature is `<br>` plus the sanitized English
   `defaultEmailSignature_msg` with `InfoLink.HomePageFreeSignup`. Velin uses
   the English text, like the English header words of a forward.
3. Every stored signature goes through `MailHtmlSanitizer`, then
   `DraftHtml.toPlainText`, because the composer edits plain text.
4. New mail starts with `appendEmailSignature("")`: a line break, then the
   signature. The cursor is at the start. An untouched new mail closes without
   a draft. Text typed while the signature loads is kept.
5. Replies and forwards use `prependEmailSignature`: a line break, the
   signature, three line breaks, then the header and quote. Without a
   signature Velin keeps its two empty lines above the quote.
6. The settings screen edits plain text. Unchanged text keeps the stored HTML.
   Changed text is saved as `DraftHtml.fromPlainText`, so formatting set in
   another client is lost. Choosing Default or None keeps the stored custom
   signature, as upstream does.
7. If the settings cannot load, new mail and responses get no signature.

## Sender names and default sender

[OwnMailAddressNameChanger.ts](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/src/applications/common/settings/mailaddress/OwnMailAddressNameChanger.ts#L19)
and [MailboxModel.ts](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/src/applications/common/mailFunctionality/MailboxModel.ts#L163).

1. An existing `MailAddressProperties` entry changes its `senderName`
   (1267/aggregate/1266) with a nested REPLACE.
2. An address without an entry gets one with ADD_ITEM. An empty list first
   gets every enabled address with the legacy GroupInfo name, as
   `migrateFromOldSenderName` does; Velin sends that as one ADD_ITEM.
3. Velin does not create a missing MailboxProperties instance. Upstream
   creates it with a POST. The write fails with a protocol failure instead.
4. `defaultSender` (469) is a plain string. It must be an enabled address of
   the user's own mailbox. While none is saved, or the saved one is disabled,
   the default is the primary address, as `getDefaultSender` does.
5. The mailbox snapshot lists the default sender first. The composer and the
   reply fallback pick the first enabled sender, so both start with it. The
   snapshot reads TutanotaProperties on each mailbox load (two GETs). If that
   read fails, the old order stays.
6. The composer sender picker shows `Name <address>`. Drafts and sent mail
   already carry the sender name from the mailbox senders.

## Inbox rules

[InboxRuleHandler.ts](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/src/applications/mail-app/mail/model/InboxRuleHandler.ts),
[ProcessInboxHandler.ts](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/src/applications/mail-app/mail/model/ProcessInboxHandler.ts)
and [AddInboxRuleDialog.ts](https://github.com/tutao/tutanota/blob/332e57461cdc4fe4a4ad9bdc8555f56df02931c0/src/applications/mail-app/settings/AddInboxRuleDialog.ts#L92).

Editing:

1. A rule is `InboxRule` in `TutanotaProperties.inboxRules` (578): `type`
   (575, encrypted), `value` (576, encrypted), `targetFolder` (577) and
   `excludeFromSpamFilter` (1783, plain). A new rule is one ADD_ITEM with a
   random four-byte ID. A deletion is one REMOVE_ITEM with the ID.
2. Values are cleaned as `getCleanedValue`: addresses are trimmed and
   lowercase, subject and header text stays as typed. Validation follows
   `validateInboxRuleInput`: empty value, invalid regular expression, invalid
   address or domain, and duplicate type and value.
3. A rule to Spam always skips the spam filter. Any folder of the mailbox can
   be the target, as upstream offers. Editing an existing rule in place is not
   offered; delete and add it again.
4. Free accounts see the rules read-only, as `isPaidAccount` gates them.

Matching is a direct port of `checkInboxRule`, in rule list order:

1. From matches the sender and a different envelope sender. To, Cc and Bcc
   match the recipients from the mail details. Each address is trimmed and
   lowercase. A `/regex/flags` value is a regular expression, a domain value
   matches the part after `@`, and anything else must be equal.
2. Subject and header rules match a regular expression or contain the value,
   case-sensitive. Headers are `compressedHeaders`, else `headers`. A mail
   without headers never matches a header rule.
3. JavaScript flags map to Java: `i` adds case folding with Unicode case, `m`
   and `s` map directly, `g` changes nothing for one test, `y` anchors at the
   start. A pattern Java cannot compile matches nothing. Differences between
   the JavaScript and Java regular expression syntax remain.
4. A regular expression reads only the first 64 Ki characters of the subject,
   headers or address, because the sender controls them. Plain text rules read
   the whole value.

Applying:

At the pin, upstream applies rules only in the leader client, through
`ProcessInboxService` with the client spam classifier: each request carries
encrypted spam vectors of the mail. Velin has neither the classifier nor its
vector code, and does not send fake vectors. Velin therefore applies the rule
match itself and moves the mail with MoveMailService, the M5 move path.

1. Only a Mail CREATE in an event batch triggers the rules, as
   `MailModel.onEntityUpdatesReceived` does. A user move never creates a mail,
   so the rules never fight it. Each mail ID is checked once per process.
2. The gates of `findMatchingInboxRule` apply: paid account, no decryption
   errors, `processNeeded` set and `processingState` 1 or 4, and the mail in
   Inbox or Spam. A rule whose folder was deleted does nothing.
3. Without the classifier the server's verdict stands. A rule that skips the
   spam filter moves mail from Inbox or Spam. Any other rule moves only Inbox
   mail, and leaves mail with phishing status SUSPICIOUS, which upstream sends
   to Spam instead.
4. A failed move is not retried. The mail stays where the server put it.
5. Velin does not clear `processNeeded`. The leader client, for example the
   official web app, later sends `ProcessInboxService` for the mail in its new
   folder. If its classifier calls the mail spam, it can still move it to Spam.
6. Mail that arrived while Velin was closed and outside the event replay is
   not checked. Upstream also checks unprocessed mail when it loads a list.

## Encrypted settings PATCH

The overlay files `settings.rs`, `settings_client.rs`, `settings_rest.rs`,
`settings_facade.rs` and `settings_source.py` add this to the release SDK.

1. `velin_patch_path` sends the PATCH to `/rest/tutanota/<type>/<element>`.
   It sends `dv` only for a type that depends on the sys model, as
   `dependsOnVersion` does: MailboxProperties has it, TutanotaProperties not.
2. The update key follows `getSubKeyInfoOnUpdate`. A CBC account encrypts
   with the instance's session key. An AEAD account encrypts with the owner
   group's current key and the instance's KDF nonce. A missing nonce is first
   requested from `UpdateKdfNonceService` with no list ID and the type ID
   (216 or 1195). The server keeps the first nonce.
3. A value's authenticated path is its value ID at the top level and
   `association/aggregate/value` inside an aggregate. A new aggregate encrypts
   each value at its own path, then goes into the ADD_ITEM value as server JSON.
4. Values patched with the instance key mix with session-key values in one
   instance. `patch_source.py` already read top-level ones. Velin now also
   reads them inside aggregates: it decrypts and blanks them before the
   release's session-key pass and puts the plaintext back after it. A value
   that fails its check stays in place, so the instance still fails closed.
5. `tools/backend/vectors/settings.json` holds ten vectors from the pinned
   release's `EntityRestClient.update`: signature, add rule, remove rule,
   rename sender and add sender, each for CBC and AEAD. Rust matches every
   encrypted value byte, the patch wire JSON, and reads back the instance the
   server would store after each patch.

## Owner live checks: UNVERIFIED

Use a test account. Compare each result in the official client.

1. Open Settings, Signature. Check the type and text match the official
   client. Save a custom plain-text signature. Check it in the official
   client. Switch to None and back to Default. Check the custom text stays.
2. Start a new mail, a reply and a forward. Check the signature position
   against the official client. Close an untouched new mail and check that no
   draft exists.
3. Rename an alias and the primary address. Check the names in the official
   client and in the composer picker. Send a self-mail from the alias and
   check the sender name.
4. Change the default sender. Check that a new mail starts with it, here and
   in the official client.
5. On a paid account, add a From rule, a domain rule, a subject regular
   expression rule and a rule to Spam. Check them in the official client.
   Delete one. Check that a free account cannot add rules.
6. With the official web app closed, send a matching mail to the account
   while Velin runs. Check that it moves once, and that moving it back to the
   Inbox does not move it again. Repeat with the web app open as leader.
7. Repeat 1, 3 and 5 on an AEAD account, including an account whose
   TutanotaProperties or MailboxProperties have no KDF nonce yet. Check that
   the official client still reads the settings after each Velin write.
8. Turn the network off before each change. Check the typed failure and that
   the screen keeps the old values.

## Offline verification

1. `tools/backend/vectors/run.mjs` regenerated all vectors from a clean
   checkout of the pinned release with `npm ci --ignore-scripts`. The draft,
   send and patch vectors did not change.
2. The native rebuild passed for arm64-v8a, x86_64 and the host.
   `m8-settings-artifacts.sha256` records the three libraries.
3. `tools/backend/test-read-overlay.sh` passed all 75 tests. Seven are new:
   the ten upstream vectors byte for byte, read-back of every patched
   instance, nested values that fail closed, input checks, the element KDF
   nonce request, rule input refusal, and the sender name migration.
4. `./gradlew testDebugUnitTest :core:domain:test :core:html:test lintDebug`
   and `./gradlew :app:assembleDebug` passed. The JVM reports contain 290
   tests with no failures. Lint found no new issue.
5. Settings writes have no Rust test against a live server, and the facade
   tests use mocks. Server acceptance of every PATCH remains UNVERIFIED.
