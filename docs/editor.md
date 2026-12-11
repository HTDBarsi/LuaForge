# LuaCraft editor (web mod creator)

A local web app for building mods with forms instead of hand-written Lua. It runs on your machine only: no cloud, no account.

## Start it

Windows (PowerShell or cmd), from the unpacked distribution folder:

```
.\luacraft.cmd editor
```

Linux/macOS: `./luacraft editor`. The browser opens at http://127.0.0.1:4317/ (a free port is used if 4317 is taken).
Options: `--port N`, `--projects <folder>`, `--home <folder>`, `--no-open`, `--json`.

Projects are ordinary mod folders under `%LOCALAPPDATA%\LuaCraft\projects` (Windows) or `~/.luacraft/projects`:
`mod.json`, `scripts/generated.lua` (rebuilt from the forms), `scripts/custom.lua` (your own Lua, runs after it),
`assets/<id>/textures/...`, plus `luacraft-project.json` (the form model).

## What you can do

* Items, blocks, mobs and recipes via forms generated from `/api/schema` (every option the Lua API accepts, see `SchemaCoverageTest`).
* Textures: upload a PNG, draw in the built-in pixel editor, or generate a placeholder.
* Live Lua view, a hand-editable `custom.lua`, per-field code boxes for `on_use`, `on_death`, etc.
* Problems tab runs `luacraft validate` and links errors to the form or the `custom.lua` line.
* Export: mod `.zip` for `luamods/`, or the generated resource/data pack.
* **Launch mod**: validates, then runs `luacraft run` (client) or `luacraft server` (headless, optional smoke test), streaming output
  into the Game log tab. If Java 21 or the game files are missing, a dialog offers a one-click `luacraft setup` (and `java --install`), then continues the launch.

The server binds to 127.0.0.1 only, checks the Host header and needs a per-run token embedded in the served page.

## Tests

* `./gradlew :launcher:test` runs the API, generator and schema-coverage tests.
* `LUACRAFT_E2E_HOME=<home with game> ./gradlew e2eTest` launches a form-built mod on a real headless server.
* `cd e2e && npm install && npx playwright install chromium && E2E_HOME=<home> node run.js` drives the UI in a browser.
