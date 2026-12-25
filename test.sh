#!/bin/bash
set -e
echo "Running unit tests..."
./gradlew test
echo "Unit tests completed."
