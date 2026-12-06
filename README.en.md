<p align="center"><img src="artwork/xabber-ng-icon.svg" width="116" alt="Xabber NG"></p>

<h1 align="center">Xabber NG</h1>
<p align="center">Free and open-source XMPP for Android. Xabber is back.</p>
<p align="center">
  <a href="https://github.com/nr084/xabber-ng/releases/download/v0.7.6/xabber-ng-0.7.6-apk.apk"><strong>Download APK 0.7.6</strong></a> ·
  <a href="https://github.com/nr084/xabber-ng/releases/tag/v0.7.6">All APK variants</a> ·
  <a href="https://nr084.github.io/xabber-ng/#en">Website and screenshots</a> ·
  <a href="README.md">Русский</a>
</p>

## What changed since classic Xabber

Xabber NG continues Redsolution’s classic 2.6.6 Android client. It retains XMPP accounts, contacts, vCards and vCard avatars, direct chats, rooms and OTR compatibility. This comparison covers the published 0.7.1 APK against that source baseline. [Redsolution source baseline](https://github.com/redsolution/xabber-android/tree/e6a435084f1afa7eb2080f8bc0ce378bbf5e5660).

| Area | Classic Xabber | Xabber NG 0.7.6 |
| --- | --- | --- |
| 📞 Calls | XMPP direct chats and rooms | Direct Jingle audio and video calls with full-screen controls, speakerphone, audio device selection and camera controls. Long-press the call button to choose audio or video. Group invitations open the configured conferencing service. |
| 💬 Chats | Direct messages and MUC rooms | Compact chats with avatars, replies that jump to the original message, reactions in plaintext chats, last-message correction, plaintext retraction and moderation in compatible rooms. Delivery receipts and read markers require peer support. |
| 🔐 Encryption | OTR for compatible peers | OMEMO 2 and legacy OMEMO for direct text, per-device trust, a visible encryption mode and retained OTR compatibility. OMEMO 2 also protects supported attachments. Room OMEMO is outside the supported scope. |
| 📎 Attachments | File and image transfers | Photos from the camera or gallery, documents and voice recordings. HTTP Upload uses your XMPP provider’s service. Jingle is available for compatible peers and files. The current IBB transfer mode has no end-to-end encryption. |
| 🔄 Devices and rooms | Contacts, rooms and core XMPP presence | Read state and room bookmarks can sync through PEP, bookmarked rooms can auto-join, and compatible servers provide message history and stream resumption. |
| 🔔 Android | Notifications and classic Android UI | Reply from a notification, choose the sender name or XMPP address, use the connection tile, system emoji, the Auto theme and split screen. The icons were refreshed. UnifiedPush requires a compatible server, gateway and Android distributor. |
| 🛠️ Installation and diagnostics | Redsolution’s separately signed app | A separate Android app with GitHub updates that keep the installed APK variant, local crash reports, encrypted local databases and provider connection settings. Universal, ARM64, ARMv7, x86 and x86_64 APKs are available. |

[Detailed comparison with classic Xabber](https://nr084.github.io/xabber-ng/#en-comparison)

## Interface

<p align="center">
<a href="docs/assets/chat-0.7.4-en.png"><img width="176" src="docs/assets/chat-0.7.4-en.png" alt="Direct chat"></a>
<a href="docs/assets/contacts-0.7.4-en.png"><img width="176" src="docs/assets/contacts-0.7.4-en.png" alt="Contacts"></a>
<a href="docs/assets/call-0.7.2-audio-en.png"><img width="176" src="docs/assets/call-0.7.2-audio-en.png" alt="Audio call"></a>
<a href="docs/assets/call-0.7.2-video-en.png"><img width="176" src="docs/assets/call-0.7.2-video-en.png" alt="Video call"></a>
</p>

## Install and update

Requires Android 8.0 or later. For a first installation, download the universal APK and add an XMPP account. To update, open About → Check for updates and confirm the installation in Android.

[0.7.6 release notes](docs/RELEASE_0.7.6.md) · [0.7.0 release notes](docs/RELEASE_0.7.0.md) · [XMPP capability matrix](docs/PROTOCOL.md) · [Tested clients and limitations](docs/QA_REPORT.md) · [Roadmap](docs/ROADMAP.md)

[GPLv3](LICENSE) · [Licensing and asset provenance](docs/UPSTREAM.md) · © 2026 nr084
