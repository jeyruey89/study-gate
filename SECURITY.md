# Security

## Reporting a problem · 报告安全问题

Please **do not open a public issue** for a security problem. Use GitHub's private reporting instead:
**Security tab > Report a vulnerability** on this repository. Include what you saw and how to reproduce it.
请不要公开发 issue，请用本仓库 **Security > Report a vulnerability** 私下报告。

## What the app does and does not protect

- It is a **family tool, not a security product**. It stops a child from skipping a quiz with the remote; it cannot stop
  someone who can reach the TV's system settings (Force stop, Clear data, uninstall) or has ADB access.
  Tip: on Android TV, give children a restricted profile or keep system Settings behind the TV's own PIN.
- The parent PIN is stored only as a salted, iterated SHA-256 hash. Five wrong tries in a row lock all PIN entry for
  5, 10, 20, 40, then 60 minutes (the lockout is saved, so closing the screen does not reset it).
- Admin commands (reset PIN, test quiz, set keys) are broadcasts protected by the `DUMP` permission, which the ADB
  shell has and ordinary apps do not. Switch network ADB off on the TV when you are not using it.
- API keys and the optional GitHub token are kept in the app's private storage (no backup, no export). Use keys with
  a spending limit and a GitHub token with **Contents: read-only** on one repository only.
- Question updates (manual, from GitHub) go only to `api.github.com` over HTTPS, are validated one by one, and cannot
  replace the whole bank. Whoever can push to the repository you update from decides what children see.

## Releases

APKs are signed on the maintainer's computer. Check the SHA-256 shown on the release page against the file you
downloaded. Install only from this repository's Releases page.
