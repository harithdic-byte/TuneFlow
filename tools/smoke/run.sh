#!/usr/bin/env bash
# Offline render smoke test. Runs the real HUD / sky / settings-screen drawing code against *recording fake*
# Minecraft classes (tools/smoke/stubs). It checks logic (balanced matrix/scissor stacks, no NaN, on-screen
# placement, draw-call budget). It does NOT prove the real Minecraft API names - only a real build does.
# Usage: GSON=/path/gson.jar SLF4J=/path/slf4j-api.jar tools/smoke/run.sh
set -euo pipefail
cd "$(dirname "$0")/../.."
: "${GSON:?set GSON to a gson jar}" "${SLF4J:?set SLF4J to an slf4j-api jar}"
OUT=$(mktemp -d); CP="$GSON:$SLF4J"
javac -proc:none -d "$OUT/stubs" -cp "$CP" $(find tools/smoke/stubs -name '*.java')
javac -proc:none -d "$OUT/cls" -cp "$OUT/stubs:$CP" $(find src/main/java -name '*.java') tools/smoke/Smoke.java
java -cp "$OUT/cls:$OUT/stubs:$CP" Smoke
