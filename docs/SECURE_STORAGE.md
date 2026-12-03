# Local storage protection

## Implemented behavior

Both Realm databases are encrypted:

| Database | Contents | Schema |
| --- | --- | --- |
| `realm_database.realm` | Accounts, saved passwords, proxy credentials, tokens, OTR private keys, notification and account metadata | 29 |
| `xabber.realm` | Conversation history and message state | 25 |

Each Realm has an independent 64-byte key from `SecureRandom`. Only a wrapped
record is saved under the app's `noBackupFilesDir/ng-storage`. A non-exportable
AndroidKeyStore AES-256 key wraps it with AES-GCM, a fresh provider-generated
12-byte nonce, a 128-bit tag, and associated data bound to the database name.
The wrapped record also authenticates the initial migration state.

This is AndroidKeyStore-backed storage; hardware isolation depends on the
device and is not claimed unconditionally. The wrapping key does not require
a fresh biometric/pincode prompt because background XMPP sessions must work
after the first device unlock. Key generation and Realm migration run on the
initialization worker, never deliberately on the UI thread.

Consumers such as room-password storage and OMEMO storage can use
`KeystoreCipher.seal/open`. The public API never recreates a missing key.
Authenticated records use a strict versioned envelope, capped at 1 MiB
ciphertext. Callers must bind a record-specific purpose as associated data.

## Existing local databases

This fork has a different application ID from original Xabber. It cannot read
the original app's private files automatically. No cross-app import or backup
compatibility is implied by the migration below.

For an existing **local xabber-ng** plaintext Realm, initialization:

1. Commits and verifies the wrapped key record before changing a database.
2. Requires the source to open as a valid Realm.
3. Writes an encrypted copy to a separate file in the same directory.
4. Reopens it with the key and compares per-table row counts with the source.
5. Flushes the encrypted copy and requires an atomic same-filesystem move.
6. Flushes the containing directory, reopens the encrypted result, and commits
   an authenticated READY state.

There is no delete-and-rename fallback. Failure retains the existing database
and any staging data for recovery. A process death after the atomic move and
before the READY record is handled by reopening the encrypted result with the
already persisted key. Once READY, opening as plaintext is never attempted.
A corrupt wrapped record, missing/invalidated Keystore entry, invalid database,
or unsupported atomic move produces `StorageSecurityException`; it does not
reset data or create an unencrypted database.

A migration temporarily needs space for both source and encrypted copy. A
partial/corrupt staging copy can require manual recovery; it is not silently
discarded. Native encryption and file migration require device validation.

## SQLite secrets and import safety

The remaining SQLite database is **not fully encrypted**. It still stores
legacy non-secret metadata such as room identifiers/nicknames, roster/vCard
cache, OTR peer fingerprints and settings. Do not describe the whole app's
filesystem as encrypted.

SQLite schema 71 adds an explicit `password_encrypted` field to the rooms
table. New MUC passwords are AES-GCM protected, with associated data binding
the account and room. Legacy password rows are wrapped, decrypted for
verification, and replaced in a single SQLite transaction before the MUC
manager loads. An explicit format flag avoids confusing a legitimate old
password that happens to begin with the ciphertext marker for an encrypted
record. Existing protected rows are authenticated before application use.

Legacy account and message imports now use stable per-source-row IDs, so a
crash between the encrypted Realm commit and SQLite commit can be retried
without duplicates. SQLite retains its source rows until the Realm write
commits and the expected credentials/message contents have been verified
through a reopened Realm. A malformed message aborts the import and retains
the source instead of being skipped and then deleted. Database downgrades
now fail without deleting the database. A normal Clear cache keeps account
credentials, room configuration, peer trust and roster objects. Full data wipe
has a separate explicit listener; it is not a guarantee of flash erasure.

`PRAGMA secure_delete=ON` reduces plaintext remnants from legacy SQLite rows.
This does not guarantee physical erasure from flash storage, filesystem
snapshots or previously copied backups. Shared attachments, notification
previews, logs and other caches are not covered by database encryption.

## Verification

- **Executed:** `SealedDataTest`, JUnit 4.13.2 on JDK 21: **9 passed**. The tests
  use real AES-GCM operations to check round trips, ciphertext/nonce/AAD
  authentication failures, strict version/length framing, overflow/truncation
  rejection and defensive array ownership.
- **Provided; emulator run did not reach test execution:**
  `KeystoreCipherInstrumentedTest`: random nonces, non-exportable key,
  tampering/context failures, and fail-closed behavior after deleting only a
  disposable instrumentation key alias.
- **Provided; emulator run did not reach test execution:**
  `EncryptedRealmInstrumentedTest`: plaintext-to-encrypted migration,
  preserved account credential, encrypted-only reopening, stable recovered
  key, and database preservation when a disposable wrapped key file is
  corrupted. It never corrupts the application's real database or key alias.
- **Binary inspection:** Realm Android 10.19.0 `librealm-jni.so` has
  `PT_LOAD p_align = 0x4000` for arm64-v8a, armeabi-v7a, x86 and x86_64, with
  congruent offsets. Final APK ZIP alignment also passed `zipalign -c -P 16`.
  These binary checks do not establish a complete 16 KiB runtime test.

Both APKs installed on the API 37.2 / 16 KiB emulator, but instrumentation
processes terminated before the first test method (LOW_MEMORY at 2 GiB and
BIND APPLICATION ANR at 3 GiB, with software CPU emulation). Neither Android
integration test is claimed as passed. See `QA_REPORT.md` and the raw evidence
in `docs/validation/`.

## Limits

Database encryption protects copied files at rest. The running process must
hold plaintext message data and a Realm key; a compromised device or process
can potentially use the app's Keystore key. Java strings cannot be reliably
zeroized. Byte-array key/secret copies owned by the new helpers are erased
when practical, but the Realm configuration and native engine necessarily
retain the active key. This protection is separate from network TLS and
end-to-end message encryption. Authenticated encryption does not by itself
detect rollback of an entire previously valid database/key snapshot; no
hardware monotonic-counter guarantee is claimed.

Official references:

- Android Keystore: <https://developer.android.com/privacy-and-security/keystore>
- Key authorizations: <https://developer.android.com/reference/android/security/keystore/KeyGenParameterSpec.Builder>
- Realm 10.19 key API: <https://github.com/realm/realm-java/blob/v10.19.0/realm/realm-library/src/main/java/io/realm/RealmConfiguration.java>
- Realm encrypted-copy API: <https://github.com/realm/realm-java/blob/v10.19.0/realm/realm-library/src/main/java/io/realm/BaseRealm.java>
