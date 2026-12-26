#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"
if ! command -v node >/dev/null || ! command -v openssl >/dev/null; then
  echo 'Install Node.js 22+ and OpenSSL 3+ first.' >&2
  exit 1
fi
if [[ ! -d node_modules/express ]]; then
  echo 'Run npm ci --ignore-scripts in backend first.' >&2
  exit 1
fi
node server.js --check
if [[ "${1:-}" == "--check" ]]; then exit 0; fi
if [[ "${1:-}" == "--local" ]]; then exec node server.js; fi
if ! command -v adb >/dev/null || ! adb get-state >/dev/null; then
  echo 'Connect one authorized USB device or set ANDROID_SERIAL. Use --local for desktop only.' >&2
  exit 1
fi
exec node server.js --device
