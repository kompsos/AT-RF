#!/bin/sh
# Two players on one server, in windows that are never shown. Gradle works in one folder at a time, so each of the three has a clone:
# tools/together.sh SERVER_CLONE FIRST_CLONE SECOND_CLONE
# Results: run-together/One and run-together/Two in the clones of the players.
s=$1/run-together/server
rm -rf "${s:?}/world"; mkdir -p "$s" "$1/build" || exit 1
echo "eula=true" > "$s/eula.txt"
printf 'online-mode=false\nserver-port=25599\nserver-ip=127.0.0.1\nlevel-type=minecraft\\:flat\ngenerate-structures=false\ngamemode=creative\ndifficulty=peaceful\nallow-flight=true\nspawn-protection=0\nlevel-seed=433\n' > "$s/server.properties"
rm -f "$1/build/together.log"
(cd "$1" && exec ./gradlew runTogetherServer --console=plain > build/together.log 2>&1) &
until grep -q 'Done (' "$1/build/together.log" 2>/dev/null; do sleep 2; grep -q 'BUILD FAILED' "$1/build/together.log" && exit 1; done
play() {
    cd "$1" || exit 1
    dir=run-together/$2; rm -rf "$dir/result.txt" "$dir/screenshots"; mkdir -p build "$dir/config"
    printf 'earlyWindowControl = false\n' > "$dir/config/fml.toml"
    [ -f "$dir/options.txt" ] || printf 'soundCategory_master:0.0\nonboardAccessibility:false\nskipMultiplayerWarning:true\n' > "$dir/options.txt"
    ATRF_PLAYER=$2 timeout 1200 ./gradlew runTogether "-Pplayer=$2" --console=plain > build/together.log 2>&1
}
(play "$2" One) & one=$!
play "$3" Two & two=$!
wait $one; wait $two
if command -v pkill > /dev/null; then pkill -f "$1/.*togetherServer" # It saves the world and ends.
else taskkill //F //PID "$(netstat -ano | awk '/127.0.0.1:25599 .*LISTENING/ { print $NF; exit }')"; fi # Windows
cat "$2/run-together/One/result.txt" "$3/run-together/Two/result.txt"
grep -nE "ERROR|Exception" "$1/build/together.log" | head
