# M8 multi-account

Protocol source: release `tutanota-release-366.261105.0`, commit
`332e57461cdc4fe4a4ad9bdc8555f56df02931c0`. No live Tuta request ran. No
production dependency was added. The Rust overlay did not change.

Several accounts stay signed in on one device. The user switches between them
without the password, adds an account from the app, and signs out of each
account on its own.

## Design

Upstream keeps one logged-in user at a time. "Switch account" in the drawer
(`DrawerMenu.ts:162-167`, `NavShortcuts.ts:52-58`) goes to `LogoutUrl`, which
ends the open user (`LoginController.logout`, `resetAppState`) but keeps the
persistent session. The login view then lists the saved credentials
(`LoginViewModel.ts:308-324`) and offers "Add account". Velin does the same:

1. One account is open at a time. It has the only SDK session, event bus and
   read cache in memory. Each saved account has its own persistent session
   on the server and its own encrypted entry in `credentials.v1`.
2. `AuthRepository.accounts` lists the saved accounts while one is open. The
   most recently opened account is last, because each activation saves its
   credentials again.
3. **Switch.** `AuthRepository.resume(other)` closes the open session (SDK,
   event bus), then opens the other one from its saved credentials. No
   password is asked. A failed switch shows the sign-in screen with the saved
   accounts, as before.
4. **Add.** The account sheet opens the sign-in screen while the current
   account stays open. The sign-in screen is drawn over the open account,
   which keeps its screen and back stack and is hidden from accessibility
   services and keyboard focus. Back returns to the same screen. Submitting the password ends the
   open session, as upstream's logout does, and signs in the new account. If
   that fails, the sign-in screen shows the saved accounts, so the previous
   account opens with one tap. As `LoginViewModel.ts` `formLogin`, a sign-in
   replaces every saved entry with the same user ID or the same login. Velin
   deletes their older sessions on the server, best effort, after it saves
   the new credentials. An entry of another user also loses its saved mail.
5. **Sign out.** `signOut(account)` works for the open account and for any
   other saved account. For another account, the open session is not
   touched, and its reads go on while the server deletes the other session.
   Offline, sign-out fails and keeps the credentials, so it can be retried.
6. **Launch.** With several saved accounts, launch opens the most recently
   used one. With one account, the behavior is unchanged. An error keeps the
   sign-in screen. This happens once per process
   (`AuthRepository.claimLaunchResume`), so the sign-in screen after a
   sign-out never opens another account without a tap.

`AuthState` is unchanged. The credential file format is unchanged, so no
migration runs and no saved session can be lost.

## Per-account state

`VelinBackend` watches the open account. On every change it clears all
in-memory mail state and opens the new account:

| State | Owner | On switch | On sign-out or removal of that account |
|---|---|---|---|
| SDK session, event bus | `ActiveSdkSession` | Closed | Closed if open |
| Folders, pages, bodies, contacts, cursors | `BackendReadRepository` | Cleared in memory, file kept | File deleted |
| Search documents | `BackendReadRepository` | Cleared with the cache | Deleted with the file |
| Mail settings, signatures | `BackendSettingsRepository` | Cleared | Cleared |
| Offline file | `EncryptedOfflineStore`, one per user ID | Only the open account writes | Deleted |
| Push registration | `PushStore` | Kept | Server identifier deleted with the session; user forgotten locally |
| Notifications | `MailNotifier`, tagged per user | Kept | Removed for that user |
| Identity trust | `IdentityTrustStore`, one file per user | Kept | Kept (see limits) |

In the app, `MailApp` is keyed by the account ID, so its back stack and
screen state start fresh. ViewModel keys for the mailbox, search,
conversations, the composer and mail settings contain the account ID, so no
ViewModel serves two accounts. Each `MailApp` has its own
`ViewModelStoreOwner` (`rememberViewModelStoreOwner`). A switch or sign-out
clears it, so the ViewModels of a closed account stop and their mail leaves
memory. A configuration change keeps them.

## Notifications

`PushRepository.activeAccount` is replaced by `PushRepository.accounts`. The
controller registers every signed-in account that is not in the push store,
also when it is not open. `BackendPushRepository` opens a short session from
the saved credentials for a closed account, as it already did for `notices`
and `act`. A registration that finishes after the account was signed out is
not stored.

The pinned release sends only the first user ID in `SseConnectData.userIds`
(`app-android/.../push/SseClient.kt` `prepareSSEConnection`), and the
missed-notification request sends one `userIds` header. Velin keeps this limit.
The server notifies by identifier, and every account registers the same
identifier, so mail for all accounts arrives over one connection.

A notification tap carries the user ID. If that account is saved but not open,
the app switches to it, then opens the conversation. A tap for an account that
is no longer saved is dropped. One switch is tried per tap. After a failed
switch, the same notification can be tapped again to try again. While the
composer is open, the switch waits until the composer closes and saves the
draft, as the account sheet does (`TapSwitch`).

## Security properties

1. Credentials stay in the AES-256-GCM `credentials.v1` file under the
   non-exportable Keystore key. Nothing new is stored, and no secret is stored
   in the clear.
2. Each offline file is bound to its user ID by the file name and the GCM
   associated data. The open account writes only its own file. A late write
   from a closed account is refused (`openAccount` check).
3. Reads for a closed account fail with `Failure.Unauthorized`, because
   `SessionReadAccess.read` serves only the open account. Data of two
   accounts never mixes in one cache or one ViewModel.
4. Sign-out of one account revokes only its session and push identifier,
   deletes only its offline file, and removes only its notifications.
5. Failures stay typed: switch and sign-in failures use `AuthError`, sign-out
   failures use `Failure`.

## Limits

1. One account is open at a time. A closed account syncs no mail; it gets
   notifications only.
2. A switch costs one SDK login. Offline, a switch works only for an account
   with saved mail.
3. Adding an account closes the open session when the password is sent, not
   when the new account is ready.
4. SSE sends one user ID, as upstream. Whether the server accepts several is
   a pending live check (M7 check 9).
5. Identity trust files stay after sign-out, as before this slice. They hold
   no mail and are bound to their user ID.
6. Sign-out deletes the shared attachment download cache, also for the open
   account. Downloads are temporary.

## Checks

Offline unit tests cover:

- `BackendAuthRepositoryTest.switchingAccountsKeepsOtherSavedAccounts`: switch,
  the account list, sign-out of a closed account without touching the open
  session, and removal of the open account.
- `PushNotificationsTest.everySignedInAccountRegistersAndSignOutForgetsOnlyThatAccount`.
- `SignInViewModelTest`: launch opens the last used account, never over an
  error.
- `SignInFlowTest.addingAnAccountCanBeCancelled`.
- `AccountSwitchTest`: switch from the drawer, sign-out of another account,
  and back from add-account to the same screen.
- `TapSwitchTest`: a notification tap switches once, drops a removed account,
  tries again after a failed switch, and waits while the composer is open.

No build ran on the development host. CI compiles and runs these tests.

## Pending live checks

1. Sign in two accounts. Switch both ways from the drawer and from Settings
   without a password prompt. Each mailbox shows only its own mail, search
   results and contact suggestions.
2. Offline cold start with two accounts opens the last used one from saved
   mail.
3. Both accounts register one `PushIdentifier` each with the same identifier,
   and new mail for the closed account notifies.
4. A tap on a notification of the closed account switches to it and opens the
   conversation.
5. Sign-out of the closed account deletes its identifier on the server and
   leaves the open account signed in and notified.
6. Add account with two-step verification, and cancel during it.
