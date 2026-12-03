#!/bin/sh
# SPDX-License-Identifier: GPL-3.0-only
# Run the verification tasks used for xabber-ng. Requires the SDK/JDK in README.
set -eu
project_dir=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
exec "$project_dir/gradlew" --no-daemon \
    :xabber:assembleOpenProdDebug \
    :xabber:testOpenProdDebugUnitTest \
    :xabber:assembleOpenProdDebugAndroidTest \
    :xabber:lintOpenProdDebug "$@"
