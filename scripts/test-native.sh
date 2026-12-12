#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf -- "$out"' EXIT
main=android/app/src/main/java/app/riffli
tests=android/app/src/test/java/app/riffli
javac -encoding UTF-8 -d "$out" "$main"/{BubbleVisibility,ChatSnapshot,RiffIntent,PanelState,TextRules}.java "$tests"/{ChatSnapshotTest,BubbleVisibilityTest,RiffRulesTest}.java
for name in BubbleVisibilityTest ChatSnapshotTest RiffRulesTest; do java -cp "$out" "app.riffli.$name"; done
