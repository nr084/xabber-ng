<p align="center">
  <img src="artwork/xabber-ng-icon.svg" width="128" height="128" alt="Xabber-NG globe lightbulb">
</p>

<h1 align="center">Xabber-NG</h1>

<p align="center">An open-source XMPP client for Android. An independent continuation of Xabber.</p>

<p align="center">
  <a href="README.md">Русский</a> · <strong>English</strong><br>
  <a href="https://nr084.github.io/xabber-ng/">Xabber-NG website</a> ·
  <a href="https://github.com/nr084/xabber-ng/releases/download/v0.1.0-alpha01/xabber-ng-0.1.0-alpha01-apk.apk"><strong>Download APK</strong></a> ·
  <a href="https://github.com/nr084/xabber-ng/releases">Releases</a> ·
  <a href="#roadmap">Roadmap</a>
</p>

## Features

- Multiple XMPP accounts, contacts, direct chats, MUC rooms, message archives, and file transfer.
- Required STARTTLS with server certificate chain and hostname verification.
- Legacy OMEMO in one-to-one text chats with per-device trust. When a chat requires encryption, the client blocks plaintext sending.
- Encrypted local Realm databases with keys protected by Android Keystore.

## First alpha

| | |
| --- | --- |
| Version | `0.1.0-alpha01` |
| Installation | Android 8.0 and later · `org.xabber.ng` |
| Android SDK | `minSdk 26` · `targetSdk 37` · `compileSdk 37.2` |
| Verification | 67 unit tests · 3 instrumented tests · signed APK launch on Android 8.0 and 17 |

This release uses legacy OMEMO. XMPP connections require STARTTLS and can stay active in the background through a foreground service notification. Live interoperability with an independent XMPP client was outside this verification run. [Release report and SHA-256 (Russian)](docs/RELEASE_0.1.0-alpha01.md) · [Protocol coverage (Russian)](docs/PROTOCOL.md)

## Getting started

1. Install the APK and add an existing XMPP account. The server needs a valid certificate for the account domain. Xabber-NG installs alongside the original Xabber.
2. Allow notifications for background connectivity. On Android 17, connecting to a local XMPP server can also require local network permission.
3. To encrypt a chat, open **OMEMO devices**, verify the fingerprints through a separate channel, and turn on **Require OMEMO**. This release blocks attachments while encryption is required.

## Building

Install JDK 27, Android SDK Platform 37.2, and Build Tools 37.0.0. Set `ANDROID_HOME` or set `sdk.dir` in a local `local.properties` file.

```sh
./gradlew --no-daemon :xabber:assembleOpenProdDebug
./gradlew --no-daemon :xabber:testOpenProdDebugUnitTest :xabber:lintOpenProdDebug
./gradlew --no-daemon :xabber:connectedOpenProdDebugAndroidTest
```

Use `gradlew.bat` on Windows. The instrumented tests require an emulator or test device with a clean installation. The wrapper sets `REALM_DISABLE_ANALYTICS=true`. Set it in your environment when using Gradle through an IDE. [Release build, signing, and verification (Russian)](docs/RELEASING.md)

## Roadmap

OMEMO2 (`urn:xmpp:omemo:2`) for one-to-one text chats is a release criterion for `0.5.0-beta`. The roadmap covers coexistence with legacy OMEMO, preserving existing conversations and keys, and interoperability tests with independent clients. [Full roadmap (Russian)](docs/ROADMAP.md)

## Documentation

| Topic | Document |
| --- | --- |
| Modules and data migrations | [Architecture (Russian)](docs/ARCHITECTURE.md) |
| XMPP and encryption | [Protocol coverage (Russian)](docs/PROTOCOL.md) · [Secure storage (Russian)](docs/SECURE_STORAGE.md) |
| Interface and app icon | [Interface changes (English)](docs/UX_CHANGES.md) · [Icon variants](docs/assets/icon-preview.svg) |
| Releases | [First alpha report (Russian)](docs/RELEASE_0.1.0-alpha01.md) · [Release guide (Russian)](docs/RELEASING.md) |
| History and credits | [Upstream and licensing (Russian)](docs/UPSTREAM.md) |

## Contributing and license

Report bugs and suggestions in [Issues](https://github.com/nr084/xabber-ng/issues). Include the APK version, Android version, and steps to reproduce. Remove passwords, tokens, and personal information from logs before posting.

Xabber-NG is based on [redsolution/xabber-android](https://github.com/redsolution/xabber-android). The code is GPLv3. Some inherited artwork, translations, and trademarks have separate terms. [License](LICENSE) · [Upstream and licensing notes (Russian)](docs/UPSTREAM.md)
