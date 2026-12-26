#!/bin/bash
# Double-click in Finder to start a local session. USB setup is an explicit terminal command.
set -euo pipefail
# Finder may not load the interactive shell's Homebrew and SDK paths.
export PATH="/opt/homebrew/bin:/usr/local/bin:$PATH:${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools:/opt/homebrew/share/android-commandlinetools/platform-tools"
cd "$(dirname "$0")"
exec ./start.sh --local
