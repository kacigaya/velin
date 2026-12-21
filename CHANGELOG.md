# Changelog

All 0.x versions are pre-releases. Entries follow the Git tags. See the
[roadmap](ROADMAP.md) for planned work.

## 0.10.0-alpha.1

### Sending

- Send mail to addresses outside Tuta, with or without a password. A weak password asks you to confirm.
- Schedule mail with "Send later", and cancel a scheduled mail.
- Undo a send for 10 seconds.
- An open draft comes back after Android closes the app.

### Notifications

- New mail shows a notification while Velin is in the background and after a restart, without Google Play services.
- Notifications show sender and subject, open the mail on tap, and offer Mark as read, Archive and Move to trash.
- Settings → Notifications → New mail turns them on or off.

### Search and contacts

- Search is back: search saved mail by subject, names, addresses and the text of opened mail, also offline. "Load older mail" reaches further back.
- The composer suggests recipients from your Tuta contacts and from saved mail.

### Mail settings

- Choose a default, custom or no signature. Velin adds it to new mail, replies and forwards.
- Edit the sender name of each address and choose the default sender.
- Create and delete inbox rules. Velin moves matching new mail while it is open.

### Accounts

- Several Tuta accounts can stay signed in. Switch between them from the folder pane or Settings without a password.
- Add an account from the app, and sign out of each account on its own.

## 0.9.0-alpha.3

### Inbox

- The subject gets its own line. Status icons sit beside the time, and labels show on a line below, with their color.
- Filter the list to unread mail or mail with attachments. The search bar is gone until search works.
- Times follow the 12- or 24-hour setting of Android, also when you change it while Velin runs.

### Conversation

- Archive and Delete sit in the reply toolbar, within thumb reach.
- Attachments show their file type. Save a file with its download button.

### Composer

- One card controls encryption, with a named switch and the password for each address outside Tuta.
- Cc and Bcc open on request. Recipient rows stay one line until you edit them.

### Settings

- Choose the theme and turn wallpaper colors on or off in the app.
- Rows that open Android settings say so. About Velin shows the version, the licenses, and the source code.
- About Velin opens the release notes of the installed version, the issue tracker, and the privacy policy.
- After you sign in, Velin checks GitHub for a new release once per start, and at most once a day after a successful check. It verifies the APK and opens the Android installer. Check by hand or turn the automatic check off in Settings.

### Look

- Text uses the Allo typeface. Velin shares its theme with the other kit apps.

## 0.9.0-alpha.2

### Predictive back

- Swipe back from the screen edge and the screen follows your finger.
- The composer shrinks and fades while you drag, and closes when the gesture completes.
- An expanded folder pane narrows toward the rail while you drag.
- Abandon the gesture and the screen returns to its place.

### Mail fixes

- Refreshing keeps the current rows visible instead of blanking the list.
- A second pull while a refresh runs is ignored.
- The reply toolbar keeps its spacing when the conversation sits beside the draft.

## 0.9.0-alpha.1

### Material 3 Expressive

- Tap an avatar to select mail. Selection actions sit at the bottom of the inbox.
- Open system folders from the rail on wider screens. On tablets, write a reply beside its conversation.
- See clearer attachment rows, send progress, and grouped settings.

## 0.8.2-alpha

- Sign in with your Tuta email address first. Velin shows the account above the password field so you can check it before signing in.
- Choose from your saved accounts or add another account. Velin still opens a single saved account automatically.
- The verification screen shows the account and the available verification methods.

Compare the APK checksum with `SHA256SUMS` to verify your download.

## 0.8.1-alpha

- The mailbox groups messages under Today, Yesterday, and Earlier.
- Compact rows place the label and status icons beside the subject. A badge beside the sender shows the conversation count.
- The message reader has a labeled Reply button. Reply all and Forward remain in the same toolbar.

Compare the APK checksum with `SHA256SUMS` to verify your download.

## 0.8.0-alpha

Preview release of Velin, a native Android mail client for Tuta. This version sends files. Do not use it as your main mail app yet.

### New

- Attach files to a mail. Tap the paperclip in the composer and pick one or more files. All files of one mail can be up to 25 MB together.
- A forward keeps the files of the original mail.
- Files are end-to-end encrypted before upload, like the mail itself. Velin sends confidential mail with files to Tuta addresses.
- Drafts keep their files. You can remove a file from a draft, except while it uploads.

### Known limits

- Sending files has not been checked against a live Tuta account yet. If a file does not open for the recipient, please open an issue.
- Images inside the quoted text of a forward are attached as ordinary files.
- Velin can still send only to Tuta addresses. Scheduled send is not available yet.
- The other known limits of [v0.7.0-alpha](https://github.com/kacigaya/velin/releases/tag/v0.7.0-alpha) still apply.

### Update from v0.7.0-alpha

Install the new APK over the old one. Both use the same signing key, so your saved account and saved mail stay.

### Verify the download

Compare the SHA-256 checksum of the APK with `SHA256SUMS`.

## 0.7.0-alpha

Preview release of Velin, a native Android mail client for Tuta. This version gives the app a new typeface. Do not use it as your main mail app yet.

### New

- All text in the app uses Google Sans Flex, a rounded variable typeface. The app includes the font, so it looks the same on all devices.
- Velin has a download website at https://kacigaya.github.io/velin/. It always links to the newest APK.

### Known limits

- The APK is about 4 MB larger, because it includes the font.
- The known limits of [v0.6.0-alpha](https://github.com/kacigaya/velin/releases/tag/v0.6.0-alpha) still apply.

### Update from v0.6.1-alpha

Install the new APK over the old one. Both use the same signing key, so your saved account and saved mail stay.

### Verify the download

Compare the SHA-256 checksum of the APK with `SHA256SUMS`.

### Licenses

Google Sans Flex is licensed under the [SIL Open Font License 1.1](https://github.com/kacigaya/velin/blob/main/licenses/GoogleSansFlex-OFL.txt).

## 0.6.1-alpha

Patch release of Velin, a native Android mail client for Tuta. It fixes layout, contrast and icon problems in v0.6.0-alpha. Do not use it as your main mail app yet.

### Fixed

- Read mail now shows in grouped cards, like unread mail. A selected read mail no longer has a broken half-rounded shape.
- Unread mail cards are darker and read mail cards are lighter, so unread mail stands out more.
- Your avatar in settings is visible again. It could have the same color as the account card.
- Settings no longer shows "Your account" twice. Remote images is now under Privacy.
- Contrast and Accessibility in settings use matching icons.
- On tablets, no gray strip shows between the mail list and the mail pane.
- Back, reply, forward, send and other arrow icons now point the correct way in right-to-left languages.

### Known limits

The known limits of [v0.6.0-alpha](https://github.com/kacigaya/velin/releases/tag/v0.6.0-alpha) still apply.

### Update from v0.6.0-alpha

Install the new APK over the old one. Both use the same signing key, so your saved account and saved mail stay.

### Verify the download

Compare the SHA-256 checksum of the APK with `SHA256SUMS`.

## 0.6.0-alpha

Preview release of Velin, a native Android mail client for Tuta. This version makes mail easier to scan and adds a working settings screen. Do not use it as your main mail app yet.

### New

- Unread mail uses tonal groups. Subjects can use two lines. Labels use neutral colors in the mail list.
- The folder name is easier to read. The compose button is smaller and uses the theme accent.
- Account details stay in the folder drawer. The search bar has no profile button, and the drawer has no app-name header.
- Settings shows a compact account card and grouped rows. Appearance, contrast, and accessibility open Android system settings.
- Sign out from settings after confirmation. Remote images remain blocked by default, with consent for each message.

### Fixed

- The theme updates when you change system contrast without restarting the screen.

### Known limits

- Settings uses Android controls. It does not add separate app theme or contrast preferences.
- The filter button from the design mock is not included. Search and filtering are not available yet.
- Other feature and security limits from [v0.5.0-alpha](https://github.com/kacigaya/velin/releases/tag/v0.5.0-alpha) still apply.
- The APK supports 64-bit ARM and x86 devices only.

### Update from v0.5.0-alpha

Install the new APK over the old one. The signing key stays the same, so your saved account and mail stay.

### Verify the download

Compare the SHA-256 checksum of the APK with `SHA256SUMS`.

## 0.5.0-alpha

Fifth preview of Velin, a native Android mail client for Tuta. Velin now checks sender keys, lets you check a recipient's key by hand, and reports spam and phishing to Tuta. Do not use it as your main mail app yet.

### New

- Velin checks the key of each sender who uses TutaCrypt. It compares the key with the key that Velin trusts for that address. If the keys do not match, the mail shows a warning. Velin trusts the first key that it sees for an address.
- Check a recipient's key by hand. In a new mail, tap a Tuta recipient to see the key fingerprint. Compare it with the fingerprint in the recipient's own app. Then mark the key as checked, or reject it. Velin does not send to a rejected recipient, also after a restart.
- Report spam. When you move mail to Spam, Velin asks if it should also report the mail to Tuta. Select **Report** or **Move only**. In the mail list, Velin sends the report only after the undo time ends.
- Report phishing from the menu of an open conversation. Velin marks the mail as phishing, moves it to Spam and reports it to Tuta. You cannot undo this.
- After you send a reply or a forward, Velin marks the original mail as replied or forwarded.

### Fixed

- A new mail did not show in the mail list until you refreshed the list.
- On some accounts, Velin could not open a mail that another Tuta app had marked as replied or forwarded.
- Move to trash from an open conversation sometimes did nothing.

### Not yet available

- Sending to addresses outside Tuta, with or without a password.
- Attachments in new mail, reply and forward, and scheduled sending.
- Search, notifications and contact suggestions.
- Sign-in with a security key.

### Known limits

- Velin shows no "verified" mark for a sender. Only mail sent with TutaCrypt gets the sender key check.
- Velin does not check mail for phishing on the device, as the official Tuta app does.
- Velin asks about a spam report each time. It does not keep your answer.
- A forward does not include the attachments of the original mail. Velin tells you how many files it left out.
- The quote in a reply or forward keeps the text and links of the original mail, not its formatting or images. The quote header is in English.
- Velin deletes opened attachments from its cache after one hour, at the next app start or when you sign out.
- Velin keeps 200 mails per folder and the last 100 mails you opened. A mail you never opened cannot open offline.
- Velin keeps its own list of trusted keys. Keys you checked in the official Tuta app do not carry over.
- The pinned Tuta SDK includes the Rust `rsa` crate 0.9.8, which has a timing side-channel advisory without a fixed version ([RUSTSEC-2023-0071](https://rustsec.org/advisories/RUSTSEC-2023-0071.html)). The official Tuta app uses the same version.
- The APK supports 64-bit ARM and x86 devices only.

### Update from v0.4.0-alpha

Install the new APK over the old one. Both use the same signing key, so your saved account and saved mail stay.

### Verify the download

Compare the SHA-256 checksum of the APK with `SHA256SUMS`.

## 0.4.0-alpha

Fourth preview of Velin, a native Android mail client for Tuta. You can now reply to and forward mail, and open the files that you receive. Do not use it as your main mail app yet.

### New

- Reply, reply all and forward. Velin fills in the recipients, the sender address and the subject, and quotes the original mail. The sent reply goes into the same conversation.
- If you close a reply or forward without a change, Velin does not keep a draft.
- Open received attachments. Velin decrypts the file and opens it in another app on your device. If no app can open the file, Velin tells you.

### Fixed

- Received attachments did not show when the sender gave each file a content ID, which Gmail often does. Velin now hides only images that show in the mail text.
- Attachments could not be downloaded. Several errors caused this, including for mail that Velin restored from its offline copy.
- Nested quotes were lost when you edited a saved draft.
- In Trash and Spam, screen readers announced the delete button as "Move to trash". It deletes permanently, and now says so.

### Not yet available

- Sending to addresses outside Tuta, with or without a password.
- Attachments in new mail, reply and forward, and scheduled sending.
- Search, notifications and contact suggestions.
- Checking a recipient's key fingerprint by hand. If a key changed, the only fix now is to remove that recipient.
- Sign-in with a security key.

### Known limits

- A forward does not include the attachments of the original mail. Velin tells you how many files it left out.
- Velin does not mark the original mail as replied or forwarded.
- The quote in a reply or forward keeps the text and links of the original mail, not its formatting or images. The quote header is in English.
- Velin deletes opened attachments from its cache after one hour, at the next app start or when you sign out.
- Velin keeps 200 mails per folder and the last 100 mails you opened. A mail you never opened cannot open offline.
- Velin keeps its own list of trusted recipient keys. Keys you verified in the official Tuta app do not carry over.
- Velin cannot yet verify sender signatures on received mail. Velin never shows a mail as verified.
- The pinned Tuta SDK includes the Rust `rsa` crate 0.9.8, which has a timing side-channel advisory without a fixed version ([RUSTSEC-2023-0071](https://rustsec.org/advisories/RUSTSEC-2023-0071.html)). The official Tuta app uses the same version.
- The APK supports 64-bit ARM and x86 devices only.

### Update from v0.3.1-alpha

Install the new APK over the old one. Both use the same signing key, so your saved account and saved mail stay.

### Verify the download

Compare the SHA-256 checksum of the APK with `SHA256SUMS`.

## 0.3.1-alpha

Patch release of Velin, a native Android mail client for Tuta. It fixes one bug in v0.3.0-alpha. Do not use it as your main mail app yet.

### Fixed

- The folder menu and mail taps stopped working when you picked a folder before the folder menu was fully open. Velin now stays usable after fast taps.

### Not yet available

- Reply and forward.
- Sending to addresses outside Tuta, with or without a password.
- Attachments in new mail and scheduled sending.
- Search, notifications and contact suggestions.
- Checking a recipient's key fingerprint by hand. If a key changed, the only fix now is to remove that recipient.
- Sign-in with a security key.

### Known limits

The known limits of [v0.3.0-alpha](https://github.com/kacigaya/velin/releases/tag/v0.3.0-alpha) still apply.

### Update from v0.3.0-alpha

Install the new APK over the old one. Both use the same signing key, so your saved account and saved mail stay.

### Verify the download

Compare the SHA-256 checksum of the APK with `SHA256SUMS`.

## 0.3.0-alpha

Third preview of Velin, a native Android mail client for Tuta. Velin now keeps your mail on the device, so you can read it without a network. Do not use it as your main mail app yet.

### New

- Velin opens without a network. It shows your folders, the mail lists you loaded and the mails you opened before. A banner tells you that Velin is offline.
- Changes made in another Tuta app reach Velin. If Velin was offline or closed, it gets the missed changes when it connects again. Moved, read and deleted mail updates without a manual refresh.
- New mail shows in the open folder. A new reply shows in the open conversation.
- Saved mail is encrypted with a key that stays in the Android Keystore. Signing out deletes it.

### Fixed

- A mail that was deleted on the server now shows "not found" instead of a general error.

### Not yet available

- Sending to addresses outside Tuta, with or without a password.
- Attachments in new mail, reply, forward and scheduled sending.
- Search, notifications and contact suggestions.
- Checking a recipient's key fingerprint by hand. If a key changed, the only fix now is to remove that recipient.
- Sign-in with a security key.

### Known limits

- Velin keeps 200 mails per folder and the last 100 mails you opened. A mail you never opened cannot open offline.
- Before the first change arrives from the server, Velin reloads the open folders each time it connects.
- Velin keeps its own list of trusted recipient keys. Keys you verified in the official Tuta app do not carry over.
- Velin cannot yet verify sender signatures on received mail. Velin never shows a mail as verified.
- The pinned Tuta SDK includes the Rust `rsa` crate 0.9.8, which has a timing side-channel advisory without a fixed version ([RUSTSEC-2023-0071](https://rustsec.org/advisories/RUSTSEC-2023-0071.html)). The official Tuta app uses the same version.
- The APK supports 64-bit ARM and x86 devices only.

### Update from v0.2.0-alpha

Install the new APK over the old one. Both use the same signing key, so your saved account stays.

### Verify the download

Compare the SHA-256 checksum of the APK with `SHA256SUMS`.

## 0.2.0-alpha

Second preview of Velin, a native Android mail client for Tuta. You can now act on mail, keep drafts and send encrypted mail to Tuta addresses. Do not use it as your main mail app yet.

### New

- Mark mail as read or unread. Opening a mail marks it as read.
- Archive, move to Trash or Spam, and move to any folder. A move shows a message with an undo action. Moving to Spam does not send a spam report to Tuta yet.
- Delete mail permanently from Trash and Spam, after a confirmation. This is not yet tested against the server.
- Add and remove labels, on one mail or on many.
- Select several mails with a long press.
- Write mail. Drafts save automatically. Open a draft again with **Edit draft**. Discarding a draft moves it to Trash.
- Send end-to-end encrypted mail to Tuta addresses. Velin checks the address of each recipient and their encryption key. If a key changed, Velin blocks the send and marks the recipient.
- Velin opens your saved account at start when you have only one.

### Fixed

- Error messages now show over the composer and over a mail on phones.
- On tablets, the mail text is no longer cut off.
- Screen readers now name the Compose and Account buttons.

### Not yet available

- Sending to addresses outside Tuta, with or without a password.
- Attachments in new mail, reply, forward and scheduled sending.
- Search, notifications, offline mode and contact suggestions.
- Checking a recipient's key fingerprint by hand. If a key changed, the only fix now is to remove that recipient.
- Sign-in with a security key.

### Known limits

- Velin keeps its own list of trusted recipient keys. Keys you verified in the official Tuta app do not carry over.
- Velin cannot yet verify sender signatures on received mail. Velin never shows a mail as verified.
- The pinned Tuta SDK includes the Rust `rsa` crate 0.9.8, which has a timing side-channel advisory without a fixed version ([RUSTSEC-2023-0071](https://rustsec.org/advisories/RUSTSEC-2023-0071.html)). The official Tuta app uses the same version.
- The APK supports 64-bit ARM and x86 devices only.

### Update from v0.1.0-alpha

Install the new APK over the old one. Both use the same signing key, so your saved account stays.

### Verify the download

Compare the SHA-256 checksum of the APK with `SHA256SUMS`.

## 0.1.0-alpha

First preview of Velin, a native Android mail client for Tuta. **Read only.** Do not use it as your main mail app.

### What works

- Sign in with your Tuta account, including two-step verification with an authenticator code.
- Folders and labels.
- The mail list, with paging.
- Opening mail and conversations. Mail bodies are decrypted on the device. Remote images stay blocked until you allow them.
- Attachments. Downloads stop at 20 MiB. Not yet tested with real mail.
- Light and dark themes, dynamic color, and phone and tablet layouts.

### Not yet available

- Writing, replying and sending mail.
- Moving, archiving and deleting mail.
- Search, notifications and offline mode.
- Sign-in with a security key.

### Known limits

- Velin cannot yet verify sender signatures. Velin never shows a mail as verified.
- The pinned Tuta SDK includes the Rust `rsa` crate 0.9.8, which has a timing side-channel advisory without a fixed version ([RUSTSEC-2023-0071](https://rustsec.org/advisories/RUSTSEC-2023-0071.html)). The official Tuta app uses the same version.
- The APK supports 64-bit ARM and x86 devices only.

### Verify the download

Compare the SHA-256 checksum of the APK with `SHA256SUMS`.
