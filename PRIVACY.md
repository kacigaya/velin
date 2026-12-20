# Privacy policy

This policy describes the Velin Android app. Velin is a mail client for Tuta accounts. It has no account of its own, no ads, no analytics, and no crash reporting. Its Android permissions are `INTERNET`, and `REQUEST_INSTALL_PACKAGES` to install its own updates.

## Network requests

Velin talks to your Tuta account server, `https://app.tuta.com`. It sends no requests to other services, with two exceptions:

- Attachments load from the file servers that the Tuta server names. Velin uses only HTTPS file servers.
- If you allow remote images for a mail, the servers that host those images receive requests from your device.
- The update check asks the GitHub API (`api.github.com`) for the releases of Velin. The request carries the user agent `Velin/<version>` and no account data. If you update, Velin downloads the APK and its checksum file from GitHub.
  - The automatic check runs once each time Velin starts, and only after you sign in. After a successful check, the next one waits 24 hours. After a failed check, Velin tries again at the next start.
  - The Check button in Settings asks GitHub at once.
  - Turn off "Check automatically" in Settings to stop the automatic check.

All requests use HTTPS. Cleartext traffic is off, and Velin trusts only the system certificate authorities.

### Sign-in

1. Velin sends your mail address to the Tuta server to get the salt for your password.
2. Velin derives a key from your password on the device. It sends only a SHA-256 hash of that key. Your password does not leave the device.
3. Velin sends the device name "Velin Android" and a random access key to create a session.
4. If your account uses two-factor authentication, Velin sends the code that you enter.

The session token goes with each request to the Tuta server. The live update connection also sends it in its URL.

### Mail

Velin reads, sends, and changes mail through the Tuta SDK in the app. Mail, drafts, and attachments go only to Tuta.

Remote images and other external content in a mail stay blocked until you allow them for that mail. The mail view does not run JavaScript.

## Data on your device

Velin stores these items in app storage that Android backup does not copy:

- Your sign-in data: mail address, user ID, session token, and a wrapped access key.
- Saved mail for offline use: messages, mail bodies, and summaries.
- The pinned identity keys of other mail addresses. Velin uses them to check senders and recipients.

A key in the Android Keystore encrypts each of these items with AES-GCM. Saved mail uses a different key than the sign-in data.

When you open an attachment, Velin decrypts it into the app cache. Another app can then read that one file to show it. Velin deletes these files after one hour, and when you remove the account.

When you sign out, Velin ends the session on the Tuta server. It then deletes the sign-in data, the saved mail, and the opened attachments of that account.

Android backup and device transfer are off for all app data.

## Logs

The Kotlin code of Velin writes nothing to the Android log. The bundled Tuta SDK writes some status and error messages to the Android log, with the tag `TutaSDK`. For example, it logs an error when it cannot check the key of a mail sender.

## Website

The download website is a static page on GitHub Pages. It loads no third-party scripts or fonts and has no analytics. GitHub hosts the page and the APK downloads, so GitHub receives those requests.

## Questions

Ask questions about this policy in the [issue tracker](https://github.com/kacigaya/velin/issues). Report security problems as [SECURITY.md](SECURITY.md) describes.
