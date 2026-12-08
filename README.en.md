<p align="center"><img src="artwork/xabber-ng-icon.svg" width="116" alt="Xabber NG"></p>

<h1 align="center">Xabber NG</h1>
<p align="center">
  <a href="https://github.com/nr084/xabber-ng/releases/download/v0.8.10/xabber-ng-0.8.10-apk.apk"><strong>Download APK 0.8.10</strong></a> ·
  <a href="https://github.com/nr084/xabber-ng/releases/tag/v0.8.10">All APK variants</a> ·
  <a href="https://nr084.github.io/xabber-ng/#en">Comparison with screenshots</a> ·
  <a href="README.md">Русский</a>
</p>

In 0.8.10, swipe left on a photo without a caption to reply. To mark every message in one account as read, open its ⋯ menu in the contact list and choose Mark all messages as read. The text formatting setting now applies to Android notifications. Stickers load without a broken-image placeholder.

## How to use the new features in 0.8.8

- **Format text.** Press and hold a word in the composer, select the text, then choose Formatting and a style. Open the three-dot menu if Formatting is out of view. Styles appear as you type and in the latest-message preview. To turn off styles and hide the formatting menu, open Settings → Chat → Text formatting.
- **Send a disappearing message.** Hold Send and choose a timer, then tap Send. A small timer appears next to the message time. Each chat remembers its setting. Choose Immediately to go back to regular sending.
- **Hide text behind a spoiler.** Hold Send, choose Spoiler, then tap Send. The recipient can tap to reveal the text in a compatible client. Timers and spoilers are available for text in direct chats without end-to-end encryption.
- **Find a public room.** Tap the room icon at the bottom of the contact list, then Find public rooms. Enter a name or topic, choose a room, and join. Results depend on the directory you use.
- **Resume reading or switch accounts.** Reopen a chat to pick up where you left off. Hold the avatar at the bottom of the contact list to choose another account.

## What changed since classic Xabber

Xabber NG continues Redsolution’s classic 2.6.6 Android client. It retains XMPP accounts, contacts, profile cards, direct chats, rooms and OTR compatibility. The table shows what Xabber NG adds to that baseline. [Redsolution source baseline](https://github.com/redsolution/xabber-android/tree/e6a435084f1afa7eb2080f8bc0ce378bbf5e5660).

| Area | Classic Xabber | Xabber NG |
| --- | --- | --- |
| 📞 Calls | XMPP direct chats and rooms | Direct Jingle audio and video calls with full-screen controls, microphone mute, speakerphone, audio device selection and camera controls. Check connection quality and choose an outgoing video mode up to 720p. Long-press the call button to choose audio or video. Group invitations open the configured conferencing service. [Video call](docs/assets/video-call-quality-0.8.0-en.png) |
| 💬 Chats | Direct messages and MUC rooms | Compact chats with avatars, replies that jump to the original message, reactions in plaintext chats, last-message correction, plaintext retraction and moderation in compatible rooms. Delivery receipts and read markers require peer support. Hold the emoji button for 200 illustrated stickers in ten categories. Recent ranks the stickers you send most often. [Sticker picker](docs/assets/sticker-picker-0.8.6-en.png) |
| 🔐 Encryption | OTR for compatible peers | OMEMO and OMEMO 2 protect direct messages across trusted devices. Standard OMEMO 2 also encrypts attachments. OMEMO 2-PQ adds post-quantum protection for direct text. The account card lets you require a mode for all direct chats of that account. [Encryption modes](docs/assets/message-encryption-0.8.3-en.png) |
| 📎 Attachments | File and image transfers | Photos from the camera or gallery, documents and voice recordings. HTTP Upload uses your XMPP provider’s service. Jingle is available for compatible peers and files. The current IBB transfer mode has no end-to-end encryption. [Transfer options](docs/assets/transfer-0.7.6-en.png) |
| 🔄 Devices and rooms | Contacts, rooms and core XMPP presence | Read state and room bookmarks can sync through PEP, bookmarked rooms can auto-join, and compatible servers provide message history and stream resumption. |
| 👤 Accounts and contacts | Multiple accounts, contact groups and profile cards | See all contacts together or tap an account avatar to focus on one list. Replace or remove your avatar from the account card. Rename contacts from the list and add contacts or conferences from the bottom bar. The app preselects the current account and remembers the last message for each status mode. Manual server settings offer STARTTLS and Direct TLS. [Contacts and bottom navigation](docs/assets/contact-navigation-0.8.3-en.png) |
| 🔔 Android | Notifications and classic Android UI | Reply from notifications, choose how sender names appear, set separate sending and receiving sounds, and use system emoji and the Auto theme. The app language can be set independently of the phone language. The APK version checks for updates on GitHub. |

[Protocols and compatibility](docs/PROTOCOL.md) · [GPLv3](LICENSE)
