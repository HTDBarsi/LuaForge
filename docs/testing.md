# Testing and verification status

## Automated tests

`./gradlew test` (Windows: `.\gradlew.bat test`) runs everything below without network or Minecraft.

| Suite | What it checks |
|---|---|
| `core` `SandboxTest` | forbidden globals, errors/syntax errors naming mod and line, time budget on endless loops (pcall cannot swallow it), `string.rep` cap, `require` limited to the mod, per-mod globals |
| `core` `ApiTest` | every registration function against a recording sink: defaults, validation errors that name mod + line, duplicate ids, commands, recipes JSON, event cancel, callback error muting, JSON helpers |
| `core` `ManifestTest` | `mod.json` validation, version ranges, game-version compatibility, entrypoints as string/list, discovery of folders / zips, duplicate ids, missing entrypoint file |
| `core` `ExamplesTest` | every example mod loads without warnings or errors, the generated pack is consistent (models, textures, lang, blockstates, loot tables, spawn eggs) |
| `launcher` `WindowsTest` | Windows directories and environment lookup, argument-file quoting, a full launch plan on a drive-letter file system with 300 libraries, natives selection (x64, arm64), registry parsing, Java version parsing, Adoptium URLs |
| `launcher` `PatchingTest` | ProGuard mapping parser, the ASM remapper (hierarchy, inherited methods), the hook transformer on synthetic classes (call, cancel, override, return values, missing targets) |
| `launcher` `CliTest` | CLI in-process: usage errors, `--json` error objects, `new` + `validate`, error messages with script line, `pack` |

## Server smoke test (real Minecraft)

`scripts/smoke-server.sh` (or `.ps1`) builds the dist, then runs

```
luacraft server examples/ruby_mod examples/mob_demo examples/commands_demo tests/smoke/smoke_test --eula --smoke ...
```

It downloads the real 1.21.11 server, remaps it with Mojang's mappings, starts it through our class loader with all
bytecode hooks, and `tests/smoke/smoke_test` (a Lua mod) checks from inside the game: registries contain our items,
blocks and entities, blocks can be set and read, an entity can be spawned, `on_tick` runs, `on_hurt` can cancel damage,
and the `entity_spawn`/`entity_death` events fire. The harness then checks: the server printed `Done`, exit code 0, no
`ERROR` lines, no hook problems, all `--expect` strings present. Last local result (Linux, Java 21):

```
Smoke test PASSED: server started=true, exit code=0, hook problems=0, ERROR lines=0, missing expected output=[]
LuaCraft hooks: 15 applied, 0 not exercised in this session
```

## Client run (manual, Linux under a virtual display)

Run once by hand with `LIBGL_ALWAYS_SOFTWARE=1` on an X display, with a world copied from the server smoke run and
`--arg --quickPlaySingleplayer --arg world`: the game window opened with `luacraft_runtime` in the resource manager,
the world loaded, `/lc_hello` printed its Lua message, `/give` of Lua items put them in the hotbar with their
textures and names, the creative inventory opened, the spawn egg item worked, and `/summon` created the humanoid
and spider mobs with the generated placeholder textures rendered by our renderers. Screenshots and a recording are in
the pull request. This was **not scripted**.

## Verification status

Verified by running (Linux x86_64, Java 21, Minecraft 1.21.11):

* download from piston-meta, mapping, remapping, class loader boot, all 15 server hooks apply;
* dedicated server start with four Lua mods; items, blocks and four entity types registered; runtime data pack loaded
  (recipes appear in the recipe registry); commands registered and executed; `server_started`, `server_tick`,
  `entity_spawn`, `entity_death` events; entity callbacks `on_tick` / `on_hurt`;
* client start, resource reload with the runtime pack, world join, commands, item/block/spawn-egg appearance in the
  inventory, humanoid and spider renderers;
* `luacraft validate`, `new`, `pack` through the built distribution.

Verified only by unit tests (not in a running game): Windows path/argument-file/natives/registry logic, JSON output
shapes, manifest rules.

**Not verified**:

* anything on **Windows** (`luacraft.cmd`, `luacraft-bootstrap.ps1`, `reg query` parsing against real output, Windows
  file locking, the client window); CI is set up to run them (`.github/workflows/ci.yml`), but I could not run it;
* macOS;
* player-driven events and callbacks: `player_join`/`player_leave` events, `block_break`/`block_broken`, `use_item`,
  item `on_use`/`on_use_on_block`/`on_hit_entity`, block `on_use`/`on_step_on`/`on_placed`/`on_broken`, mob `on_interact`
  (the hooks are applied and reported as applied; their Lua dispatch has not been exercised by a real player);
* block placement and rendering in the world (cube and cross models, render layers), the `pig` renderer base, the
  placeholder texture layout for `spider` and `pig` (the humanoid and spider bodies rendered fine), tool tiers and
  mining speed, food, loot tables of blocks and entities in actual play;
* multiplayer clients joining a LuaCraft server without LuaCraft installed (the client needs the same mods for
  textures, names and block states);
* long-running stability, performance with hundreds of mods or entities;
* Minecraft versions other than 1.21.11.

## Reproducing the Windows checks yourself

```powershell
.\gradlew.bat build dist
.\build\dist\luacraft\luacraft.cmd java --json        # which Javas were found (registry etc.)
.\build\dist\luacraft\luacraft.cmd run .\examples\ruby_mod --dry-run   # builds the plan + argument file, no game start
.\scripts\smoke-server.ps1                             # real server test
.\build\dist\luacraft\luacraft.cmd run .\examples\ruby_mod            # the client
```

Please send the output of the first three if something fails; the argument file path is printed in the plan.
