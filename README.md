# LuaCraft

Write Minecraft mods in **Lua**. LuaCraft is its own mod loader for **Minecraft Java 1.21.11**: it downloads the
official game from Mojang, applies Mojang's official mappings, starts the game through its own class loader with
bytecode hooks, and runs your Lua scripts in a sandbox. It does **not** use Fabric, Forge, Quilt or NeoForge.

```lua
-- scripts/main.lua
luacraft.items.register("ruby", { name = "Ruby", rarity = "uncommon" })

luacraft.blocks.register("ruby_ore", {
  hardness = 3, requires_tool = true, tool = "pickaxe", tool_tier = "iron",
  drops = { item = "ruby_mod:ruby", min = 1, max = 2 },
})

luacraft.commands.register("hello", { run = function(ctx) ctx.reply("Hello from Lua!") end })

luacraft.events.on("player_join", function(e) e.player:send_message("Welcome!") end)
```

Status: **phase 1** (the loader, runtime and CLI). A web mod creator is a later phase; the mod format
(`mod.json` + Lua) and `luacraft ... --json` are designed for it. See [docs/testing.md](docs/testing.md) for exactly
what has and has not been verified, and [docs/windows.md](docs/windows.md) for Windows specifics.

## Quick start (Windows 10/11, PowerShell)

Needs a JDK 21 only to *build*. Running needs no installed Java: LuaCraft downloads a private Temurin 21.

```powershell
.\gradlew.bat build dist
cd build\dist\luacraft
.\luacraft.cmd new "$env:USERPROFILE\Desktop\my_mod"
.\luacraft.cmd validate "$env:USERPROFILE\Desktop\my_mod"     # fast, no Minecraft needed
.\luacraft.cmd run examples\ruby_mod                         # downloads Minecraft once, then starts it
```

Linux / macOS:

```sh
./gradlew build dist
build/dist/luacraft/luacraft run build/dist/luacraft/examples/ruby_mod
```

Dedicated server (what the smoke test does):

```sh
luacraft server examples/ruby_mod --eula --smoke --expect "hooks:"
```

## What is in here

| Path | |
|---|---|
| `core/` | Minecraft-independent: manifest, Lua sandbox, Lua API, pack generator (Java 17) |
| `launcher/` | CLI, downloads, Mojang mappings + remapper, bytecode patcher, class loader, Java discovery (Java 17) |
| `loader/` | The part running inside the game: hooks, registries, Lua-backed content, runtime pack, client renderers (Java 21) |
| `dist/` | `luacraft.cmd` (Windows), `luacraft` (sh), `luacraft-bootstrap.ps1` |
| `examples/` | `ruby_mod` (items, blocks, recipes, tools), `mob_demo` (three mobs), `commands_demo` (commands, events) |
| `tests/smoke/` | the Lua mod used by the server smoke test |
| `scripts/` | `smoke-server.sh` / `.ps1` |
| `docs/` | documentation |

## Documentation

* [Mod format](docs/mod-format.md): `mod.json`, folders/zips, `luamods/`, resources
* [Lua API](docs/lua-api.md): items, blocks, entities, recipes, commands, events, handles, sandbox
* [CLI](docs/cli.md): commands, options, JSON events, directories, Java discovery
* [Windows](docs/windows.md)
* [Architecture](docs/architecture.md): launch pipeline, hooks, registration
* [Testing and verification status](docs/testing.md)

## Build and test

JDK 21 and network access (the build downloads the Minecraft client once into `.luacraft-dev/` to compile the loader
against readable names; nothing from Minecraft is committed or redistributed).

```
./gradlew build          compile everything and run all unit tests
./gradlew dist           assemble build/dist/luacraft
scripts/smoke-server.sh  real dedicated-server smoke test (downloads the server, ~1 min)
```

## Known gaps (phase 1)

* No custom creative tabs (items go into vanilla tabs), no natural mob spawning, entity bases limited to
  humanoid / pig / spider, no GUIs, block entities, fluids, dimensions, networking or custom enchantments.
* Clients joining a LuaCraft server need the same mods installed (assets are generated locally).
* Hooks are tied to Minecraft 1.21.11 internals.
* Windows is supported by design and unit-tested through a simulated Windows file system, but was **not run on
  Windows** by the author; CI jobs for it are included. macOS is untested.
* Player-driven callbacks (`block_break`, `use_item`, item/block callbacks) are implemented and hooked but have not
  been exercised in a real play session; see the list in [docs/testing.md](docs/testing.md).

## Legal

Minecraft is a trademark of Mojang/Microsoft. LuaCraft never ships Minecraft code or assets: the launcher downloads
them from Mojang's servers on your machine. By running a dedicated server you accept the
[Minecraft EULA](https://aka.ms/MinecraftEULA) (`--eula`).

## Mod creator

`luacraft editor` starts a local web editor with forms, live Lua, validation and a Launch button. See [docs/editor.md](docs/editor.md).
