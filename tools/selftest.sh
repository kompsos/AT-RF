#!/bin/sh
# Checks a version in the real game, without sound and in a window that is never shown.
# tools/selftest.sh [selfTest | jarTest]    jarTest uses the finished jar instead of the source code.
# Results: run-<name>/result.txt and run-<name>/screenshots
cd "$(dirname "$0")/.." || exit 1
name=${1:-selfTest}
dir=run-$(echo "$name" | tr '[:upper:]' '[:lower:]')
task=run$(echo "$name" | cut -c1 | tr '[:lower:]' '[:upper:]')$(echo "$name" | cut -c2-)
rm -rf "${dir:?}/saves" "${dir:?}/screenshots" "${dir:?}/result.txt"
mkdir -p build "$dir/config"
printf 'earlyWindowControl = false\n' > "$dir/config/fml.toml"
[ -f "$dir/options.txt" ] || printf 'soundCategory_master:0.0\nonboardAccessibility:false\n' > "$dir/options.txt"
timeout 1200 ./gradlew "$task" --console=plain > "build/$name.log" 2>&1 &
game=$!
while kill -0 $game 2>/dev/null; do
    sleep 2
    if grep -q "broken mod state\|Preparing crash report" "build/$name.log"; then # It would wait on an error screen forever.
        echo "The game could not start."
        kill $game
        break
    fi
done
cat "$dir/result.txt"
grep -nE "ERROR|Exception|Caused by|What went wrong|WARN.*\[atrf" "build/$name.log" | head -20
grep -q "^ALL PASSED" "$dir/result.txt"
