# M7 notifications

Protocol source: release `tutanota-release-366.261105.0`, commit
`332e57461cdc4fe4a4ad9bdc8555f56df02931c0`. No live Tuta request ran.
No production dependency was added. Google Play services are not used.

Velin shows a notification for each new mail while it is in the background
and after a device restart. Each notification has the sender and subject,
opens its conversation on tap, and has three actions: mark as read, archive,
and move to trash. The actions work without opening the app.

## Modules

`:core:notifications` is new. Its dependency direction is
`notifications → domain ← data`. `:app` wires the two by hand.

| Part | Upstream source | Velin file |
|---|---|---|
| SSE wire format | `app-android/.../push/SseClient.kt` | `SseProtocol.kt` |
| Connection and reconnect | `SseClient.kt` | `SseClient.kt` |
| HTTP for SSE and missed notifications | `SseClient.kt`, `TutanotaNotificationsHandler.kt` | `PushServer.kt` |
| Stored state | `app-android/tutashared/.../push/SseStorage.kt` | `PushStore.kt` |
| Service, missed mail, registration | `PushNotificationService.kt`, `TutanotaNotificationsHandler.kt`, `NativePushServiceApp.ts` | `PushNotifications.kt` |
| Notifications | `LocalNotificationsFacade.kt` | `MailNotifier.kt` |
| Job, boot, actions | `MainActivity.setupPushNotifications`, `BootBroadcastReceiver.kt`, `MailNotificationActionReceiver.kt` | `PushJobService.kt` |
| Push identifier entity | `NativePushServiceApp.ts`, `EntityRestClient.ts` setup | `tools/backend/overlay/push_identifier.rs`, `push_client.rs` |

The domain contract is in `core/domain/.../Push.kt`:

```kotlin
interface PushRepository {
    val accounts: Flow<List<AccountId>>
    val removedAccounts: Flow<AccountId>
    val changedMails: Flow<Pair<AccountId, MailId>>
    suspend fun register(account: AccountId, identifier: String): Outcome<Unit>
    suspend fun notices(account: AccountId, mails: List<MailId>): Outcome<List<MailNotice>>
    suspend fun act(account: AccountId, mail: MailId, action: NoticeAction): Outcome<Unit>
}
```

`BackendPushRepository` in `:core:data` implements it. It uses the signed-in
session. For any other saved account, or when no session is loaded, it opens
one session from the saved credentials for the call. Upstream logs in once for
each mail. Velin logs in once for each batch.

## Protocol

1. **Identifier.** The device identifier is base64 of 32 random bytes, as
   `WorkerFacade.generateSsePushIdentifier`. One identifier serves all
   accounts on the device.
2. **Registration.** For each signed-in account, Velin calls the new
   SDK export `MailFacade.velin_register_push`. It loads the user's
   `pushIdentifierList` and compares only the unencrypted `identifier` value,
   so identifiers of other devices are never decrypted. If none matches, it
   creates a `PushIdentifier` with `pushServiceType` 3 (SSE), `app` 1 (Mail),
   the display name "Velin Android", and the device language. The encryption
   follows `EntityRestClient.getSubKeyInfoOnSetup`: with CBC, a new session key
   is wrapped with the user group key; with AEAD, the instance key comes from
   the user group key and a new KDF nonce. The rollout service selects the
   scheme, as for drafts. Velin keeps no identifier session key, because it
   schedules no calendar alarms.
3. **Connection.** `GET {origin}/sse?_body=` with `SseConnectData`: `1353`
   format, `1354` identifier, `1355` a list of `GeneratedIdWrapper`
   (`1350` random four-byte ID, `1351` user ID). Headers: `Accept:
   text/event-stream`, `v`, `cv`, `cp`. No access token is sent.
4. **Lines.** A line without `data: ` is a heartbeat.
   `data: heartbeatTimeout:N` sets the timeout. `data: notification` starts a
   download. Numeric and other data is ignored. Lines are at most 8 KiB.
5. **Heartbeat timeout and reconnect.** The read timeout is 1.2 times the
   heartbeat timeout (default 90 s), so a silent connection fails. The next try
   waits a random 0.75 to 1.25 times the timeout. Each received line resets the
   count. After three failures in a row, or without a network, the client
   stops. A returning network (`registerDefaultNetworkCallback`) or the next job
   starts it again. A 401 forgets the user, as `onNotAuthorized` does.
6. **Missed notifications.** `GET {origin}/rest/sys/missednotification/{id}`,
   where `id` is URL-safe base64 of the identifier's UTF-8 bytes. Headers:
   `userIds` (the first user) and `lastProcessedNotificationId`. 404 means
   nothing new. 401 and 403 forget the user. 429 and 503 wait for
   `Retry-After` or `Suspension-Time`, at most three times. Other failures try
   three times. The body is at most 1 MiB. Velin reads `1702`
   notificationInfos (`1366` address, `1368` user, `2319` mail ID) and `1722`
   lastProcessedNotificationId. Calendar alarms (`1703`) are ignored.
7. **Confirmation.** The next download sends the stored
   `lastProcessedNotificationId`, so the server drops what Velin has handled,
   as upstream does. Velin downloads after each connect, on each
   `notification` line, and in each job.
8. **Sign-out.** The session delete sends `?pushIdentifier=` (as
   `LoginFacade.deleteSession`), so the server deletes the device's
   identifier with the session. Velin sends the identifier whenever the device
   has one, also while the user's registration is still running, as upstream.
   Velin then forgets the user locally and
   removes its notifications. Removing a saved account does the same, as
   `LoginViewModel.deleteCredentials`, but the session delete is best effort:
   the account is removed locally also when the request fails.
9. **TTL.** After 30 days without a check, Velin drops the stored
   `lastProcessedNotificationId`. Upstream also resets its alarms; Velin has
   none.

## Storage

`PushStore` keeps the identifier, the registered user IDs in order, the last
processed ID, the last check time, and the heartbeat timeout in
`noBackupFilesDir/push.v1`. The file is JSON, encrypted with AES-256-GCM, with
the associated data `velin.push.v1`. The key is the non-exportable Keystore key
`app.velin.push.v1`, separate from the credential and offline keys. A file that
fails to decrypt is deleted; the next sign-in registers again.

The Settings switch and the "permission asked" flag are not secret. They are in
the `push` shared preferences. App data is excluded from backup.

## Several accounts

The store keeps a list of users, and `SseProtocol.body` takes a list. The
pinned release sends only the first user ID in `SseConnectData`, and Velin does
the same. The server notifies by identifier, so mail for every registered user
arrives over one connection.

1. `PushRepository.accounts` lists every signed-in account. The controller
   registers each one that is not in the store yet, also when it is not open.
   See [M8-MULTI-ACCOUNT.md](M8-MULTI-ACCOUNT.md).
2. `notices` and `act` accept any saved account.
3. Notifications are grouped per user, with one summary each.
4. Check live whether the server accepts all users in `1355`. If it does, pass
   `target.users` instead of `take(1)` in `SseClient.run`.

## Notifications

1. One channel, `mail`, "New mail", default importance.
2. One notification per mail. The tag is `mail:{user}:{list}/{element}`, so
   Velin can remove it when the mail changes. One summary per user groups
   them. Only the children alert, once.
3. Title: sender name, or address. Text: subject. Subtext: the receiving
   address. Without metadata (offline, decryption failure) the text is only
   "New mail", as upstream.
4. The lock screen shows a public version with only "New mail", for each
   notification and for the summary. The receiving address is not shown
   there.
5. Velin does not notify mail that is already read, deleted, or in Trash or
   Archive. Upstream does. The folder check costs one folder list request for
   each batch.
6. Tap opens the app with the account and conversation ID. `MainActivity`
   is exported, so the IDs are checked against the ID alphabet. The app opens
   the conversation only when that account is signed in.
7. Actions are explicit, immutable broadcasts to a receiver that is not
   exported. The notification goes away only after the action succeeds; the
   action has 9 s.
8. A mail read, deleted, or moved to Trash or Archive while the app is
   connected loses its notification: the event bus reports Mail updates and deletes, and Velin
   checks the mail again. A missed-notification download checks only the new
   mails, so it does not hold the session for every shown notification. While
   the app is closed, or for an account that is not open, a notification of
   mail read elsewhere stays until it is opened or dismissed.

## Background lifecycle

Upstream starts a `JobService` from the activity, on boot, and from a
periodic job. Velin does the same, without a foreground service:

1. A persisted periodic job (15 minutes, any network) wakes the process. The
   job connects if needed, downloads missed notifications once, then finishes,
   at most after 2 minutes. The job is scheduled after the first successful
   registration and cancelled when no user is registered.
2. `BOOT_COMPLETED` schedules a one-time job, so Velin connects soon after a
   restart. The periodic job also survives restarts.
3. While the process lives, the connection stays open and new mail notifies
   at once. Between jobs, Android can freeze or end the process. Then mail
   notifies at the next job.
4. Velin does not ask for an exemption from battery optimization. Upstream
   does. Doze defers jobs to maintenance windows.

Permissions:

| Permission | Why |
|---|---|
| `POST_NOTIFICATIONS` | Show notifications on Android 13 and later. Asked once, on the first mailbox after sign-in, and again from the Settings switch. |
| `RECEIVE_BOOT_COMPLETED` | The boot receiver, and `setPersisted` on the periodic job. |
| `ACCESS_NETWORK_STATE` | The network callback, the network check before a retry, and the job's network constraint. |

No foreground service type is needed.

## Security properties

1. The identifier is a bearer secret for notification metadata. It stays in
   the encrypted store, in request URLs to the pinned origin, and in the
   sign-out request. Redirects are refused. Nothing in this module logs.
2. Mail content (sender, subject) exists only in memory and in the system
   notification. It is never written to the push store.
3. Keys stay in Rust. Kotlin gives the SDK the identifier, the display name,
   and the language.
4. Intents from outside are validated. Action and tap intents are explicit
   and immutable.

## Battery

- No wake lock outside jobs. The job finishes after one check.
- A silent connection costs one TCP connection with a heartbeat every 90 s
  (server-set).
- Reconnects back off randomly and stop after three failures or without a
  network.
- The Settings switch cancels the jobs and closes the connection. Without a
  registered user, no job is scheduled.

## Checks

Offline unit tests cover the SSE body and line parser, URL encoding, missed
notification parsing and ID validation, the reconnect state machine, a
disconnect during the open, the encrypted store, a failed store write,
registration, a sign-out or forget during registration, missed-mail display,
the generic notification and the lock-screen version, a download that checks
only new mail, removal on read or trash elsewhere, unauthorized, suspended,
and rejected downloads, quick actions and a failed one, tap intents, the
Settings switch, the jobs without a registered user, and the
`?pushIdentifier=` session delete on sign-out and on removal. Rust tests cover the push identifier fields, input
validation, and that an existing identifier is not created again.
`m7-artifacts.sha256` records the libraries built with the push overlay.

## Pending live checks

1. Registration creates one `PushIdentifier` with CBC and with AEAD, and the
   official client lists it as "Velin Android" in its notification settings.
2. The SSE connection opens, receives `heartbeatTimeout`, and sends
   `notification` on new mail.
3. The missed-notification download returns the new mail, and the next
   download with `lastProcessedNotificationId` no longer does.
4. Sign-out and removal of a saved account delete the identifier on the
   server.
5. A user deleted from the push list in the official client gets 401 on SSE.
6. Notification delay with the app in the background, after the process is
   frozen, and after a restart, on Android 15 with and without battery
   optimization.
7. Mark as read, archive, and move to trash from the notification with the
   app closed.
8. A mail read in the official client removes the notification while Velin
   is open.
9. Several users in `SseConnectData.userIds`.
