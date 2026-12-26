<p align="center"><img src="artwork/xabber-ng-icon.svg" width="116" alt="Xabber NG"></p>

<h1 align="center">Xabber NG</h1>
<p align="center">
  <a href="https://github.com/nr084/xabber-ng/releases/download/v0.8.24/xabber-ng-0.8.24-apk.apk"><strong>Download APK 0.8.24</strong></a> ·
  <a href="https://github.com/nr084/xabber-ng/releases/tag/v0.8.24">All APK variants</a> ·
  <a href="https://nr084.github.io/xabber-ng/#en">Comparison with screenshots</a> ·
  <a href="README.md">Русский</a>
</p>

## What changed since classic Xabber

If sign-in stalls for a minute and a network is available, Xabber retries automatically. You can leave the account enabled.

Xabber NG continues Redsolution’s classic 2.6.6 Android client. It retains XMPP accounts, contacts, profile cards, direct chats, rooms and OTR compatibility. The table shows what Xabber NG adds to that baseline. [Redsolution source baseline](https://github.com/redsolution/xabber-android/tree/e6a435084f1afa7eb2080f8bc0ce378bbf5e5660).

| Area | Classic Xabber | Xabber NG |
| --- | --- | --- |
| 📞 Calls | XMPP direct chats and rooms | Direct Jingle audio and video calls with full-screen controls, microphone mute, speakerphone, audio device selection and camera controls. Check connection quality and choose an outgoing video mode up to 720p. Long-press the call button to choose audio or video. Group invitations open the configured conferencing service. [Video call](docs/assets/video-call-quality-0.8.0-en.png) |
| 💬 Chats | Direct messages and MUC rooms | Compact chats with avatars, replies that jump to the original message, reactions in plaintext chats, last-message correction, plaintext retraction and moderation in compatible rooms. Select text to format it. Hold Send to choose a spoiler or a disappearing-message timer. The contact list masks hidden spoiler text in the latest message. Both modes are available for text in direct chats without end-to-end encryption. Delivery receipts and read markers require peer support. Hold the emoji button for 200 illustrated stickers in ten categories. Recent ranks the stickers you send most often. [Sticker picker](docs/assets/sticker-picker-0.8.6-en.png) |
| 🔐 Encryption | OTR for compatible clients | OMEMO, OMEMO 2 and OMEMO 2-PQ for direct chats. OMEMO 2 can also protect files uploaded through a provider. Check keys from the lock menu. Lock colors in history identify the message protocol. OTR offers fingerprint, question and shared-secret verification. Public OMEMO 2-PQ keys are published automatically after sign-in. Refresh the device list in your account to republish OMEMO or OMEMO 2 keys. Respond to OTR verification from the notice above the composer. Tap Check fingerprints to verify keys and update their status. |
| 📎 Attachments | File and image transfers | Photos from the camera or gallery, documents and voice recordings. HTTP Upload uses your XMPP provider’s service. Jingle is available for compatible peers and files. The current IBB transfer mode has no end-to-end encryption. [Transfer options](docs/assets/transfer-0.7.6-en.png) |
| 🔄 Devices and rooms | Contacts, rooms and core XMPP presence | Read state and room bookmarks can sync through PEP, bookmarked rooms can auto-join, and compatible servers provide message history and stream resumption. Room history loads silently when you join. |
| 👤 Accounts and contacts | Multiple accounts, contact groups and profile cards | See all contacts together or tap an account avatar to focus on one list. The list shows the latest messages even with one account. Answer subscription requests in the chat, contact menu or pop-up. Once answered, the request closes everywhere. Replace or remove your avatar from the account card. Clear local history and settings for an address outside your contacts from its chat menu. Rename contacts from the list and add contacts or conferences from the bottom bar. The app preselects the current account and remembers the last message for each status mode. Manual server settings offer STARTTLS and Direct TLS. [Contacts and bottom navigation](docs/assets/contact-navigation-0.8.3-en.png) |
| 🔔 Android | Notifications and classic Android UI | Reply from notifications, choose how sender names appear, set separate sending and receiving sounds, and use system emoji and the Auto theme. The app language can be set independently of the phone language. The APK version checks for updates on GitHub. |

Xabber can receive OMEMO 2-PQ from a trusted device while sending with OMEMO 2 or legacy OMEMO. Choosing PQ again reuses verified keys while they match.

[Protocols and compatibility](docs/PROTOCOL.md) · [GPLv3](LICENSE)
Xabber NG shows the available APK version and offers to install an existing download. Later keeps the APK, and Cancel removes it.
