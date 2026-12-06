<p align="center">
  <img src="artwork/xabber-ng-icon.svg" width="128" height="128" alt="Xabber-NG globe lightbulb">
</p>

<h1 align="center">Xabber-NG</h1>

<p align="center">A free and open-source XMPP client for Android. An independent continuation of Xabber.</p>

<p align="center">
  <a href="README.md">Русский</a> · <strong>English</strong><br>
  <a href="https://nr084.github.io/xabber-ng/">Xabber-NG website</a> ·
  <a href="https://github.com/nr084/xabber-ng/releases/download/v0.7.1/xabber-ng-0.7.1-apk.apk"><strong>Download APK</strong></a> ·
  <a href="https://github.com/nr084/xabber-ng/releases">Releases</a> ·
  <a href="docs/ROADMAP.md">Roadmap</a>
</p>

## 0.7.1

Refreshed the icons, added a long-press menu for audio and video calls, fixed a crash when swiping a contact, and fixed opening conference links. [Release notes](docs/RELEASE_0.7.1.md).

## 0.7.0

💬 Version 0.7.0 brings full-screen audio and video calls, message edits and retraction, read state and bookmark sync, and UnifiedPush wake-up with a compatible server and gateway. [Release notes and tested configurations](docs/RELEASE_0.7.0.md).


On Android 8, use the download button above to upgrade from 0.5.0. Install the APK over your existing app to keep your accounts. Starting with 0.5.1, you can download future updates from About. Android asks you to allow installs from this source the first time and to confirm the installation.

## Features

- Multiple XMPP accounts, contacts, direct chats, MUC rooms and message archives.
- Required STARTTLS with server certificate chain and hostname verification.
- Legacy OMEMO in one-to-one text chats with per-device trust. When a chat requires encryption, the client blocks plaintext sending.
- Encrypted local Realm databases with keys protected by Android Keystore.

## Connecting in 0.5.3

Version 0.5.3 lets you set the host and port when adding an account and connects immediately. If Android cannot verify the XMPP certificate, compare the fingerprint with your administrator and choose whether to trust it once or remember it. Fixed message dispatch after the local queue commits and contact creation. If the roster update fails, the form stays open. The release APK preserves the Signal provider used to generate an OMEMO identity key.

Settings are grouped by task. Open Message encryption for OMEMO 2, OMEMO and OTR mode, or to clear remembered certificate decisions.

<a href="docs/assets/settings-0.5.3-en.png"><img src="docs/assets/settings-0.5.3-en.png" width="220" alt="Message encryption"></a>

## Account crash fixed in 0.5.2

Fixed a crash after adding an account and on subsequent launches. Install the APK over 0.5.1 to keep your accounts and conversations. If the app crashes again, open it from the home screen to view and copy the local crash report. The Auto theme follows Android’s appearance.

<a href="docs/assets/welcome-0.5.2-en.png"><img src="docs/assets/welcome-0.5.2-en.png" width="200" alt="Welcome"></a> <a href="docs/assets/recovery-0.5.2-en.png"><img src="docs/assets/recovery-0.5.2-en.png" width="200" alt="Local crash diagnostics"></a>

## In development · 0.6

<a href="docs/assets/welcome-0.6-en.png"><img src="docs/assets/welcome-0.6-en.png" width="200" alt="Welcome"></a> <a href="docs/assets/about-0.6-en.png"><img src="docs/assets/about-0.6-en.png" width="200" alt="About"></a>

[Light notification](docs/assets/notification-0.6-light.png) · [Dark notification](docs/assets/notification-0.6-dark.png)

## 💡 New in 0.5.1

The globe bulb sits directly on the Welcome and About screens. Notifications use a separate teal background. This release fixes update installation on Android 8.

<p><a href="docs/assets/welcome-en-US.png"><img src="docs/assets/welcome-en-US.png" width="180" alt="Welcome"></a> <a href="docs/assets/about-0.5.1-en.png"><img src="docs/assets/about-0.5.1-en.png" width="180" alt="About · 0.5.1"></a> <a href="docs/assets/notification-0.5.1.png"><img src="docs/assets/notification-0.5.1.png" width="180" alt="Message notification"></a></p>

## ✨ What's new in 0.5.0

- Direct text chats support OMEMO2 alongside legacy OMEMO.
- Reply directly from a notification or toggle your connection with the Quick Settings tile.
- Use emoji from your system keyboard. Resizing a chat in split screen preserves your draft.
- For attachments, use your XMPP provider's HTTP Upload service, ask each time, or disable uploads.

Installation requires Android 8.0 or later. Open About to check GitHub Releases for updates, download the APK and confirm installation in Android.

## Getting started

1. [Download the Android APK](https://github.com/nr084/xabber-ng/releases/download/v0.7.1/xabber-ng-0.7.1-apk.apk), open the file, confirm installation and add an existing XMPP account. Xabber-NG installs alongside the original Xabber.
2. Allow notifications for background connectivity. On Android 17, connecting to a local XMPP server can also require local network permission.
3. To encrypt a chat, open **OMEMO devices**, verify the fingerprints through a separate channel, and turn on **Require OMEMO**. This release blocks attachments while encryption is required.

<p align="center"><a href="docs/assets/chat-0.7.1-en.png"><img src="docs/assets/chat-0.7.1-en.png" width="230" alt="Direct messages"></a> <a href="docs/assets/contacts-0.7.1-en.png"><img src="docs/assets/contacts-0.7.1-en.png" width="230" alt="Contacts by group"></a></p>

## 🗺️ Roadmap

Plans for 0.6 include voice messages, audio and video calls, reactions and encrypted attachments. File transfers should take account of server and recipient capabilities. For 0.6 we plan to update all pinned third-party components to their latest stable versions. [Full roadmap (Russian)](docs/ROADMAP.md)

## Documentation

| Topic | Document |
| --- | --- |
| Modules and data migrations | [Architecture (Russian)](docs/ARCHITECTURE.md) |
| XMPP and encryption | [Protocol coverage (Russian)](docs/PROTOCOL.md) · [Secure storage (Russian)](docs/SECURE_STORAGE.md) |
| Interface and app icon | [Interface changes (English)](docs/UX_CHANGES.md) · [Icon variants](docs/assets/icon-preview.svg) |
| Releases | [Release downloads](https://github.com/nr084/xabber-ng/releases) |
| History and credits | [Upstream and licensing (Russian)](docs/UPSTREAM.md) |

## Contributing and license

Report bugs and suggestions in [Issues](https://github.com/nr084/xabber-ng/issues). Include the APK version, Android version, and steps to reproduce. Remove passwords, tokens, and personal information from logs before posting.

Xabber-NG is based on [redsolution/xabber-android](https://github.com/redsolution/xabber-android). The code is GPLv3. Some inherited artwork, translations, and trademarks have separate terms. [License](LICENSE) · [Upstream and licensing notes (Russian)](docs/UPSTREAM.md)
