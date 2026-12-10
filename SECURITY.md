# Security policy

## Supported versions

Security fixes go into the newest release and `main`. Velin is alpha software, so older 0.x versions get no separate fixes. Update to the newest release before you report a problem.

## Report a vulnerability

1. Open an [issue](https://github.com/kacigaya/velin/issues/new) that asks for a private channel to report a security problem.
2. Do not put details or an exploit in that public issue.
3. When the private channel is ready, send the app version or commit, the Android version, the affected feature, and the impact.
4. Give the smallest steps that reproduce the problem.
5. Remove mail content, mail addresses, passwords, session tokens, and signing keys from the report.

There is no fixed response time or fix deadline. Keep the details private while the maintainer prepares a fix.

Test only with your own Tuta account. Do not test against other users or put load on Tuta servers. If the problem is in the Tuta service or in the upstream Tuta SDK, report it to Tuta too.

## Scope

Report problems such as:

- Disclosure of mail, credentials, or session tokens.
- A way around the remote content block or the mail view sandbox.
- Wrong trust decisions about sender or recipient keys.
- Loss of mail or drafts.
- A dependency vulnerability that you can show affects Velin.

The [privacy policy](PRIVACY.md) describes the network requests and the local storage that Velin intends. Use the [issue tracker](https://github.com/kacigaya/velin/issues) for other bugs and feature requests.
