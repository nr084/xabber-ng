<p align="center"><img src="artwork/xabber-ng-icon.svg" width="116" alt="Xabber NG"></p>

<h1 align="center">Xabber NG</h1>
<p align="center">Free and open-source XMPP for Android. Xabber is back.</p>
<p align="center">
  <a href="https://github.com/nr084/xabber-ng/releases/download/v0.8.1/xabber-ng-0.8.1-apk.apk"><strong>Download APK 0.8.1</strong></a> ·
  <a href="https://github.com/nr084/xabber-ng/releases/tag/v0.8.1">All APK variants</a> ·
  <a href="https://nr084.github.io/xabber-ng/#en">Website and screenshots</a> ·
  <a href="README.md">Русский</a>
</p>

## What changed since classic Xabber

Xabber NG continues Redsolution’s classic 2.6.6 Android client. It retains XMPP accounts, contacts, profile cards, direct chats, rooms and OTR compatibility. The table shows what Xabber NG 0.8.0 adds to that baseline. [Redsolution source baseline](https://github.com/redsolution/xabber-android/tree/e6a435084f1afa7eb2080f8bc0ce378bbf5e5660).

| Area | Classic Xabber | Xabber NG 0.8.0 |
| --- | --- | --- |
| 📞 Calls | XMPP direct chats and rooms | Direct Jingle audio and video calls with full-screen controls, speakerphone, audio device selection and camera controls. Long-press the call button to choose audio or video. Group invitations open the configured conferencing service. |
| 💬 Chats | Direct messages and MUC rooms | Compact chats with avatars, replies that jump to the original message, reactions in plaintext chats, last-message correction, plaintext retraction and moderation in compatible rooms. Delivery receipts and read markers require peer support. |
| 🔐 Encryption | OTR for compatible peers | OMEMO and OMEMO 2 protect direct messages across trusted devices. OMEMO 2 also protects supported attachments. In the account card, require OMEMO, OMEMO 2, or OTR for all direct chats of that account. |
| 📎 Attachments | File and image transfers | Photos from the camera or gallery, documents and voice recordings. HTTP Upload uses your XMPP provider’s service. Jingle is available for compatible peers and files. The current IBB transfer mode has no end-to-end encryption. |
| 🔄 Devices and rooms | Contacts, rooms and core XMPP presence | Read state and room bookmarks can sync through PEP, bookmarked rooms can auto-join, and compatible servers provide message history and stream resumption. |
| 👤 Accounts and contacts | Multiple accounts, contact groups and profile cards | See all contacts together or tap an account avatar to focus on one list. Replace or remove your avatar from the account card. Manual server settings offer STARTTLS and Direct TLS. |
| 🔔 Android | Notifications and classic Android UI | Reply from notifications, choose how sender names appear, set separate sending and receiving sounds, and use system emoji and the Auto theme. The app language can be set independently of the phone language. |
| 🛠️ Installation and diagnostics | Redsolution’s separately signed app | A separate Android app with GitHub updates that keep the installed APK variant, local crash reports, encrypted local databases and provider connection settings. Universal, ARM64, ARMv7, x86 and x86_64 APKs are available. |

OMEMO2-PQ was tested for direct text chats between Xabber NG 0.8.0 and Monocles Chat 2.3.1. Choose legacy OMEMO when that is the only mode your contact supports.

[Detailed comparison with classic Xabber](https://nr084.github.io/xabber-ng/#en-comparison)

## Interface

<p align="center">
<a href="docs/assets/chat-0.7.4-en.png"><img width="176" src="docs/assets/chat-0.7.4-en.png" alt="Direct chat"></a>
<a href="docs/assets/contacts-0.7.4-en.png"><img width="176" src="docs/assets/contacts-0.7.4-en.png" alt="Contacts"></a>
<a href="docs/assets/call-0.7.2-audio-en.png"><img width="176" src="docs/assets/call-0.7.2-audio-en.png" alt="Audio call"></a>
<a href="docs/assets/video-call-quality-0.8.0-en.png"><img width="176" src="docs/assets/video-call-quality-0.8.0-en.png" alt="Video call"></a>
<a href="docs/assets/account-encryption-0.8.1-en.png"><img width="176" src="docs/assets/account-encryption-0.8.1-en.png" alt="Account encryption"></a>
</p>

## New in 0.8.1

OMEMO settings explain each mode and preserve the selected tab during refresh. The app shows separate errors for legacy device lists and updates the Android connection notification. [0.8.1 release notes](docs/RELEASE_0.8.1.md).

## Introduced in 0.8.0

Version 0.8.0 adds a call connection indicator, outgoing video quality controls, separate ringtones for incoming audio and video calls, a combined contacts list without duplicate entries, and a per-chat OMEMO version setting. [0.8.0 release notes](docs/RELEASE_0.8.0.md).

Xabber NG 0.8.0 introduces OMEMO2-PQ, a post-quantum end-to-end encryption option for direct text chats. Enable it from the chat’s lock menu after comparing fingerprints. PQ stands for Post-Quantum. Two-way text messaging with Monocles Chat 2.3.1 passed on the signed 0.8.0 APK. [Test report](docs/QA_REPORT.md).

## Install and update

Requires Android 8.0 or later. For a first installation, download the universal APK and add an XMPP account. To update, open About → Check for updates and confirm the installation in Android.

[0.8.0 release notes](docs/RELEASE_0.8.0.md) · [0.7.0 release notes](docs/RELEASE_0.7.0.md) · [XMPP capability matrix](docs/PROTOCOL.md) · [Tested clients and limitations](docs/QA_REPORT.md) · [Roadmap](docs/ROADMAP.md)

[GPLv3](LICENSE) · [Licensing and asset provenance](docs/UPSTREAM.md) · © 2026 nr084
