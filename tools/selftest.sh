#!/bin/sh
# Plays the animated explanations in the real game, without sound and in a window that is never shown.
# Results: run-selftest/result.txt and run-selftest/screenshots
cd "$(dirname "$0")/.." || exit 1
dir=run-selftest
rm -rf "$dir/saves" "$dir/screenshots" "$dir/result.txt"
mkdir -p build "$dir/config"
printf 'earlyWindowControl = false\n' > "$dir/config/fml.toml"
[ -f "$dir/options.txt" ] || printf 'soundCategory_master:0.0\nonboardAccessibility:false\n' > "$dir/options.txt"
timeout 900 ./gradlew runSelfTest --console=plain > build/selfTest.log 2>&1 &
game=$!
while kill -0 $game 2>/dev/null; do
    sleep 2
    if grep -q "broken mod state\|Preparing crash report" build/selfTest.log; then # It would wait on an error screen forever.
        echo "The game could not start."
        kill $game
        break
    fi
done
cat "$dir/result.txt"
[ -f "$dir/ponder-texts.json" ] && cp "$dir/ponder-texts.json" tools/ # make_assets.py puts them in the language file. After a change of words, run both and then this again.
grep -nE "ERROR|Exception|Caused by|What went wrong|WARN.*\[atrf" build/selfTest.log | head -20
grep -q "^ALL PASSED" "$dir/result.txt"
