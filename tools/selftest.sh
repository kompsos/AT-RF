#!/bin/sh
# Checks a version in the real game. Needs a screen. Results: run-selftest/result.txt and screenshots.
cd "$(dirname "$0")/.." || exit 1
rm -rf "run-selftest/saves" "run-selftest/screenshots" "run-selftest/result.txt"
mkdir -p build
timeout 300 ./gradlew runSelfTest --console=plain > build/selftest.log 2>&1
cat run-selftest/result.txt
grep -nE "ERROR|Exception|Caused by|WARN.*atrf" build/selftest.log | head -20
grep -q "^ALL PASSED" run-selftest/result.txt
