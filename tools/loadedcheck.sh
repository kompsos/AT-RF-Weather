#!/bin/sh
# Starts a server without players twice, and checks that computers and transmitters that are on keep running far away from everything.
# Needs a version of AT/RF in libs that keeps chunks loaded, so newer than 0.18.0.
cd "$(dirname "$0")/.." || exit 1
rm -rf run-loadedcheck/world run-loadedcheck/switched-on
mkdir -p build
for start in first second; do
    timeout 600 ./gradlew runLoadedCheck --console=plain > "build/loadedcheck-$start.log" 2>&1
    grep "^CHECK" "build/loadedcheck-$start.log"
    grep -q "^CHECK DONE $start start" "build/loadedcheck-$start.log" || { echo "FAILED, see build/loadedcheck-$start.log"; exit 1; }
done
echo "ALL PASSED"
