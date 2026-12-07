#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
source_dir=src/tr/rx300/launcher
javac -encoding UTF-8 -d "$classes" \
    "$source_dir/SpeechQueue.java" "$source_dir/BtRouteAttempt.java" \
    test/tr/rx300/launcher/Check.java test/audio/AudioFlowTest.java
java -Dfile.encoding=UTF-8 -cp "$classes" tr.rx300.launcher.AudioFlowTest
