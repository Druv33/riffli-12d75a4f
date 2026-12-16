#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac -encoding UTF-8 -d "$out" android/app/src/main/java/app/riffli/{BoardProbe,BubbleVisibility,ChatSnapshot,ScreenContext,Shortcuts,TaskPlan,Commands,ReelCounter,VoiceRules}.java android/app/src/test/java/app/riffli/{Assistant,BubbleVisibility,ChatSnapshot}Test.java
for test in BubbleVisibilityTest ChatSnapshotTest AssistantTest; do java -cp "$out" "app.riffli.$test";done
