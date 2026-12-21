# M6d external, scheduled and undoable send

Protocol source: release `tutanota-release-366.261105.0`, commit
`332e57461cdc4fe4a4ad9bdc8555f56df02931c0`. No live Tuta request ran.
No mail was sent. No production dependency was added.

Velin can now send to addresses outside Tuta, with or without a password,
schedule a mail, cancel a scheduled mail, and undo a send for 10 seconds.
The composer reopens its draft after process death.

## Contracts

```kotlin
suspend fun sendDraft(account: AccountId, id: DraftId, options: SendOptions = SendOptions()): Outcome<SendReceipt>
suspend fun cancelSend(account: AccountId, mail: MailId, sendJob: EntityId? = null): Outcome<Unit>
class SendOptions(val externalPasswords: Map<String, String> = emptyMap(), val sendAt: Instant? = null, val allowUndo: Boolean = false)
data class SendReceipt(val mail: MailId, val sendJob: EntityId? = null)
```

1. `externalPasswords` maps an address without Tuta keys to its password.
   The composer keeps passwords in memory only. They are never saved with the
   draft, in the saved state, or in the offline store.
2. `SendReceipt.sendJob` is set while the server holds the mail for undo.
   `cancelSend` with the job undoes the send. Without a job it cancels a
   scheduled mail. In both cases the server returns the mail to Drafts.
3. `SendBlockReason` adds `PasswordMissing` and `SharedMailbox`.
   `UnsupportedReason.NonConfidentialSend` and `ExternalRecipient` are removed:
   these sends no longer fail.

The native boundary is `velin_send_draft(id, VelinSendOptions)` returning
`VelinSendReceipt`, and `velin_cancel_send(mail, send_job)`.

## Protocol

`send.rs` follows `MailFacade.ts:747` (`sendDraft`) in the same order, so the
random stream matches the release byte for byte.

1. One 256-bit bucket key. Each file key is wrapped with it.
2. Confidential mail: the mail session key is wrapped with the bucket key.
   Each recipient in To, Cc, Bcc order then gets key data:
   1. A Tuta address gets the bucket key encrypted with its public key, as before.
   2. An address without keys gets `SecureExternalRecipientKeyData`
      (`MailFacade.ts:970`): a fresh 128-bit salt, Argon2id key from the
      password (32 MiB, 4 passes, parallelism 1, `KdfType` 1), verifier
      SHA-256 of that key, salt hash SHA-256 of the salt, the bucket key wrapped
      with the external mail group key, and the external user group key wrapped
      with the password key.
   3. The external group keys come from `getExternalGroupKeys`
      (`MailFacade.ts:1054`). Velin reads the user's `GroupRoot`, then the
      `ExternalUserReference` with the base64url ID of the cleaned address.
      When it exists, Velin opens the external user group key with its own user
      group key and the external mail group key with that key, each in the admin
      key version the group records (`KeyLoaderFacade.ts:247`). When it does not,
      Velin creates the external user with `ExternalUserService`
      (`createExternalUser`, `MailFacade.ts:1132`): two new group keys, four
      new session keys, encrypted entropy, and two GroupInfo instance keys
      derived from the internal mail group key and new 32-byte KDF nonces.
   4. `senderNameUnencrypted` carries the sender name when there is an external
      recipient, for the notification mail.
   5. The TutaCrypt sender status is set only when every recipient is a Tuta
      address with TutaCrypt keys (`isTutaCryptMail`, `MailFacade.ts:1031`).
      The old code set it for an empty internal list. It is fixed.
3. Non-confidential mail sends the plain mail session key and plain file keys,
   as upstream does. The server then encrypts the mail for delivery. No
   recipient key is looked up. The composer sends confidential mail whenever
   there is no external recipient (`SendMailModel.isConfidential`).
4. `sendAt` and `allowUndo` go into `SendDraftData`. The composer always asks
   for undo, as upstream with the default `isUndoSendEnabled`. A settings switch
   is not part of this change.
5. `velin_cancel_send` sends `SendDraftService` DELETE with the mail and the
   send job (`MailFacade.ts:820` and `:831`).

### Checks before any request

All blocks are found before the first write, so a refused send creates no
external user. Velin reports them in this order, with recipient positions:

1. 0 not found: a missing Tuta address or the system address.
2. 1 key mismatch.
3. 2 password missing: an address without keys and no non-blank password.
4. 3 shared mailbox: a shared mailbox cannot send confidential external mail,
   as upstream.

Upstream builds key data recipient by recipient and can create an external
user before it finds a missing Tuta address. Velin checks first. The request
bytes are the same.

## Composer

1. Send later opens a date picker (today to 31 days) and a time picker. The
   default is tomorrow at 08:00. The view model refuses a time less than
   2 minutes or more than 31 days ahead (`SendMailModel.ts:944`) and the
   dialog says why. A scheduled send shows "Mail scheduled".
2. After an undoable send the app shows "Mail sent" with Undo until 10
   seconds after the send (`UNDO_SEND_TIMEOUT_SECONDS`, `UndoSends`). A snackbar that
   waits in the queue past that time shows no Undo. Undo cancels the job and
   reopens the draft. The previous mail of a reply or forward is marked when the
   10 seconds end without undo, as upstream, or at once when the cancel fails,
   because the mail was sent. The timer runs in the application scope, so
   rotation or a closed screen does not drop the mark. Process death does.
   Other snackbars do not dismiss one with an action.
3. The reader's "Cancel send" on a scheduled mail cancels it, syncs and closes.
4. Process death: the composer stores a random composer key in its
   `SavedStateHandle` when it opens, and the draft ID after the first save.
   Each save also stores the key and the draft ID in the encrypted offline
   store (`draftKeys`, at most 32, removed when the draft is sent or deleted).
   Android saves the state right after `onStop`, before the background save
   returns. A restored composer then finds the draft by its key. It loads that
   draft instead of starting empty or preparing the reply again. When the app
   goes to the background, the composer saves an edit at once instead of
   after the 2 second autosave delay. If the process dies before the first
   save returns, the draft can still exist twice.
5. Passwords are not restored. The user types them again.
6. A weak password asks for confirmation before a confidential external send,
   as `SendMailModel.send` (`hasInsecurePasswords`,
   `presharedPasswordNotStrongEnough_msg`). `passwordStrength` ports
   `PasswordUtils.getPasswordStrength`. A strength below 64
   (`PASSWORD_MIN_SECURE_VALUE`) is weak. The bad strings are the enabled sender
   addresses, the account address, and the recipient's address and name.

## Attachments

External mail with files uses the existing upload path from M6c. A
confidential external mail wraps each file key with the bucket key, which the
password opens. A non-confidential mail sends the plain file keys. The vector
cases each carry one file.

## Security properties

1. The password key, verifier and salt are new for each send. The server gets
   only the verifier, the salt, its hash and wrapped keys, as upstream.
2. Passwords stay in memory. In Rust they are held in `Zeroizing` strings and
   dropped after key derivation. JVM strings cannot be cleared.
3. Keys never leave Rust. Kotlin passes addresses, passwords, a time and a flag.
4. A shared mailbox, a missing password, a missing Tuta address or a changed key
   stops the send before any write.
5. Existing external group keys open only with authenticated CBC+HMAC
   unwrapping for 256-bit keys. A wrong admin key fails closed.
6. Non-confidential mail gives the server the mail and file keys by design.
   The user turns encryption off for that; mail with only Tuta recipients is
   always confidential.
7. A lost response after a successful send is not retried. A lost
   `ExternalUserService` response can leave an external user without a mail;
   the next send reuses it.

## Offline verification

1. `tools/backend/vectors/externals.json`: three upstream vectors from the real
   release `MailFacade.sendDraft`. Rust replays them through
   `velin_send_draft` and matches every ExternalUserService and
   SendDraftService wire byte.
2. Rust tests: missing passwords and shared senders block before any post; an
   existing external user gets a password key that opens the user group key
   and a bucket key that opens the mail key; group key unwrapping fails with
   the wrong key; cancel sends the right DELETE.
3. Kotlin tests: password, schedule and undo options reach the native layer;
   new block reasons map; composer schedule range, undo receipt, confidential
   rule, draft restore after process death and background save, weak password
   confirmation; password strength against the upstream cases; undo window
   timer and failed cancel; reader cancel.
4. Screenshot: `send_later_light.png` and `send_later_dark.png`.

## Pending live checks: UNVERIFIED

Run only after merge and separate owner authorization. Use the owner's own
addresses only.

1. Send a non-confidential mail to an external address the owner controls.
   Check delivery, subject, body and one file.
2. Send a confidential mail with a password to that address. Open the link,
   enter the password, read the body and file. Try a wrong password.
3. Send a second confidential mail to the same address with another password.
   Check that both mails open with their own passwords (existing external user).
4. Mix one Tuta and one external recipient. Check both copies.
5. Schedule a mail 5 minutes ahead. Check the Scheduled folder and delivery
   time. Schedule another and cancel it; check that it returns to Drafts and is
   never delivered.
6. Send and press Undo. Check that nothing is delivered and the draft reopens.
   Send again and let the snackbar end; check delivery and the replied marker.
7. From a shared mailbox, check that confidential external mail is refused
   and non-confidential mail sends.
8. Type a new mail, background the app, kill the process with
   `adb shell am kill`, reopen. Check that the composer shows the draft and
   that Drafts holds one copy.
9. Check server acceptance of the scheduled time limits (2 minutes, 31 days)
   and of `allowUndo` on a scheduled mail.

## Commands and results

1. `TUTA_REFERENCE=/home/ubuntu/src/tutanota tools/backend/build-sdk.sh`: passed
   for arm64-v8a, x86_64 and the host. Hashes in `m6d-artifacts.sha256`.
2. `CARGO_PROFILE_DEV_DEBUG=0 CARGO_INCREMENTAL=0 tools/backend/test-read-overlay.sh`:
   73 selected Rust tests passed.
3. `TUTA_RELEASE=<clean pinned checkout> node tools/backend/vectors/run.mjs`:
   the earlier draft, send and patch fixtures regenerate unchanged;
   `externals.json` is new. The runner now bundles with `codeSplitting: false`,
   because `MailFacade` has dynamic imports.
4. `./gradlew testDebugUnitTest :core:domain:test :core:html:test lintDebug --max-workers=2`:
   passed, 271 JVM tests, no failures. `./gradlew :app:assembleDebug`: passed.
