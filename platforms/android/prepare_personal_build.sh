#!/usr/bin/env bash
set -euo pipefail

cd "$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"

# Prepare the verified dependency seed. CI separately bundles the Wanxiang scheme.
./gradlew prepareRimeSdk
