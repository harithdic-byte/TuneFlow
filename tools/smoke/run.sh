#!/usr/bin/env bash
# Offline render smoke test. Runs the real HUD / sky / kill-fx / cosmetics / settings-screen drawing code against
# *recording fake* Minecraft classes (tools/smoke/stubs). It checks logic (balanced matrix/scissor stacks, no NaN,
# draw-call budget). It does NOT prove the real Minecraft API names - only a real build does.
# Files that need live Minecraft/network APIs are swapped for stand-ins in tools/smoke/override.
# Usage: GSON=/path/gson.jar SLF4J=/path/slf4j-api.jar tools/smoke/run.sh
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${GSON:?set GSON to a gson jar}" "${SLF4J:?set SLF4J to an slf4j-api jar}"
OUT=$(mktemp -d); CP="$GSON:$SLF4J"
javac -proc:none -d "$OUT/stubs" -cp "$CP" $(find tools/smoke/stubs -name '*.java')
SRC=$(find src/main/java -name '*.java' ! -name TuneFlowClient.java ! -name SpotifyService.java ! -name WorldBridge.java ! -name KillTracker.java ! -name World3D.java ! -name QuadBatch.java ! -name Sky3D.java ! -name LyricsWorld3D.java ! -name LyricsGlyphs.java ! -name LyricsPreview3D.java)
javac -proc:none -d "$OUT/cls" -cp "$OUT/stubs:$CP" $SRC $(find tools/smoke/override -name '*.java') tools/smoke/Smoke.java
java -cp "$OUT/cls:$OUT/stubs:$CP" Smoke
