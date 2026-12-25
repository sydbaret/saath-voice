#!/bin/bash
set -e
echo "Building debug APK..."
./gradlew assembleDebug
echo "Debug APK built successfully."
