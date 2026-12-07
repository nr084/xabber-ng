# Monocles PQ OMEMO2 library

- Source: https://codeberg.org/monocles/pq-omemo-2
- Revision: `a06359b299fa9b94281fa1beebd3465664cc93d1`
- License: GNU AGPL version 3. See [LICENSE](LICENSE).

This directory contains the upstream library source, including its build and
license files. Git symlinks in the exported snapshot that point to another
source file are represented by copies of their targets for Windows checkout.

The protocol implementation is in [rust/protocol](rust/protocol), the Android
JNI bridge is in [rust/bridge/jni](rust/bridge/jni), and the Gradle Android
library is in [java/android](java/android). Upstream pins `nightly-2026-03-23`.
Xabber pins stable Rust 1.100.1 in [rust-toolchain](rust-toolchain) and copies
the Android JNI outputs from Cargo's target directory instead of using Cargo's
nightly-only `--artifact-dir`. The Android library uses the SDK and NDK
versions of the Xabber build. The complete upstream JNI wrapper also pulls
in Signal networking and backup modules. Xabber's integration instead uses
the upstream protocol crate through the small [Xabber JNI bridge](rust/bridge/xabber-jni).
The bridge derives the device's ML-KEM public key and uses the upstream
protocol crate to open and advance sessions. The Android app checks the
XMPP envelope and pinned fingerprints, and persists the resulting session
record in its encrypted store.

The Monocles Chat application is a separate
repository and is not included here.
