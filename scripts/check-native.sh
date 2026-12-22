#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
javac -encoding UTF-8 -d "$out" android/app/src/main/java/app/riffli/{FormRequest,BoardProbe,BubbleVisibility,ChatSnapshot,ScreenContext,Shortcuts,TaskPlan,Commands,ReelCounter,VoiceRules,SignInRoute,DraftRequest,LiveRules}.java android/app/src/test/java/app/riffli/{Assistant,BubbleVisibility,ChatSnapshot,SignInRoute,DraftRequest,LiveRules}Test.java
for test in BubbleVisibilityTest ChatSnapshotTest AssistantTest SignInRouteTest DraftRequestTest LiveRulesTest; do java -cp "$out" "app.riffli.$test";done
if [[ -n "${RIFFLI_JSON_JAR:-}" ]]; then
  javac -encoding UTF-8 -cp "$out:$RIFFLI_JSON_JAR" -d "$out" \
    android/app/src/main/java/app/riffli/LiveStep.java android/app/src/test/java/app/riffli/LiveStepTest.java
  java -cp "$out:$RIFFLI_JSON_JAR" app.riffli.LiveStepTest
fi
