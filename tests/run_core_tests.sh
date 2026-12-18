#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [ "$#" -ne 1 ]; then echo 'Usage: bash tests/run_core_tests.sh /path/to/original-2382-frame-camera-sample.h265'; exit 1; fi
FIXTURE="$1"
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
javac -d "$TMP" app/src/main/java/it/daniele/v380android/*.java tests/BatchPlanTest.java tests/PreviewPlanTest.java tests/CoreTest.java
java -cp "$TMP" it.daniele.v380android.CoreTest "$FIXTURE"

java -cp "$TMP" it.daniele.v380android.PreviewPlanTest

java -cp "$TMP" it.daniele.v380android.BatchPlanTest
