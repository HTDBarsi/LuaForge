#!/usr/bin/env bash
# Headless dedicated-server smoke test: starts a patched Minecraft 1.21.11 server with the example mods and the
# tests/smoke mod, lets the Lua smoke checks run, stops the server and verifies the output.
# Usage: scripts/smoke-server.sh [luacraft options...]     (needs `./gradlew dist` and network access on first run)
set -euo pipefail
cd "$(dirname "$0")/.."
./gradlew dist -q
HOME_DIR="${LUACRAFT_SMOKE_HOME:-build/smoke-home}"
rm -rf "$HOME_DIR/instances"
build/dist/luacraft/luacraft server examples/ruby_mod examples/mob_demo examples/commands_demo tests/smoke/smoke_test \
  --eula --smoke --home "$HOME_DIR" \
  --expect "SMOKE_RESULT ok" --expect "SMOKE_PASS entity_death event" --expect "hooks:" \
  --smoke-timeout 300 "$@"
