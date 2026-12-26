#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
./gradlew :app:assembleRelease
apk=app/build/outputs/apk/release/app-release-unsigned.apk
# Keep the optimized universal APK within the existing 5 MiB budget.
limit=$((5 * 1024 * 1024))
bytes=$(wc -c < "$apk" | tr -d ' ')
printf 'Unsigned release APK %s bytes (budget %s)\n' "$bytes" "$limit"
if (( bytes > limit )); then
  echo 'Review the DEX and resources before changing the release budget.' >&2
  exit 1
fi
unzip -tq "$apk" 'classes*.dex' >/dev/null
if unzip -p "$apk" 'classes*.dex' | LC_ALL=C grep -aF 'DevelopmentDiagnostics' >/dev/null; then
  echo 'Development speech logging remains in the optimized APK.' >&2
  exit 1
fi
