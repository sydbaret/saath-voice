#!/bin/bash
set -euo pipefail

BACKEND_DIR="$(cd "$(dirname "$0")" && pwd)"
cd "$BACKEND_DIR"

# Check for adb and reverse port 4319 for local Android development
if command -v adb &> /dev/null; then
  echo "Reversing ADB port 4319 for local Android development..."
  adb reverse tcp:4319 tcp:4319 || true
else
  echo "adb not found; skipping ADB reverse."
fi

# Securely prompt for API key if not already set
if [ -z "${SARVAM_API_KEY:-}" ]; then
  echo "Enter Sarvam API key (will not be displayed):"
  read -s SARVAM_API_KEY
  echo
  if [ -z "$SARVAM_API_KEY" ]; then
    echo "Error: API key is required."
    exit 1
  fi
fi

# Export for current process
export SARVAM_API_KEY

# Start the backend server bound to loopback
echo "Starting SAATH Sarvam backend on 127.0.0.1:4319 ..."
node server.js
