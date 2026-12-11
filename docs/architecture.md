# Architecture

LuaCraft is its own mod loader. It does not use Fabric, Forge, Quilt, NeoForge or any of their APIs; it only uses
files Mojang publishes.

```
 luacraft.cmd / luacraft            (dist/)
        |
        v
 launcher  (Java 17, "lib/")        CLI, downloads, remapping, launch plan, Java discovery
        |   java @jvm-client.args
        v
 BootMain  (launcher/boot)          builds LuaCraftClassLoader, calls LoaderEntry.init, then Minecraft's real main
        |
        v
 loader    (Java 21, "runtime/")    ASM hooks -> Hooks -> LuaCraftLoader; host adapters; runtime pack; client renderers
        |
        v
 core      (Java 17, "runtime/")    no Minecraft dependency: manifests, LuaJ sandbox, Lua API, content definitions, pack generator
```

## Modules

| Module | Java | Depends on Minecraft? | Contents |
|---|---|---|---|
| `core` | 17 | no | `mod.json` parsing/discovery (folder, zip), LuaJ runtime + sandbox, Lua API (`items`, `blocks`, `entities`, `commands`, `recipes`, `events`, ...), definition objects (`ItemDef`...), pack generation (`PackGenerator`), the `GameHost`/`ContentSink`/handle interfaces through which Lua reaches the game. Fully unit-testable and used by `luacraft validate`. |
| `launcher` | 17 | no | CLI, Mojang download (`piston-meta`), library/asset handling with OS rules, ProGuard mapping parser + ASM remapper, hook declaration + ASM transformer, class loader, launch plan/argument file, Java locator/downloader, process supervision and smoke test. |
| `loader` | 21 | compile-time only | Implementations of the core interfaces on top of Minecraft classes (compiled against the remapped client jar with readable Mojang names): hook targets, registrars for items/blocks/entities/commands, runtime resource pack, Lua-backed `Item`/`Block`/`Mob` subclasses, client renderers. |

## Launch pipeline

1. **Download** (`GameInstaller`): `version_manifest_v2.json` from `piston-meta.mojang.com` → version JSON → client or
   server jar, libraries, assets, and the `client_mappings` / `server_mappings` ProGuard files from the version JSON.
   SHA-1 and size are verified; downloads are atomic. The server download is a *bundler* jar; it is unpacked to find the
   real game jar and its libraries.
2. **Remap** (`MojangMappings`, `JarRemapper`): ASM `ClassRemapper` with the official mappings, including inherited method
   resolution and lambda/indy targets, so all game classes have the readable names the mappings define (for example
   `net.minecraft.server.MinecraftServer`). Signature files are dropped. The result is cached.
3. **Plan** (`LaunchBuilder`): evaluates the version JSON's argument rules (OS, architecture, features), extracts natives,
   writes the descriptor (`launch-<side>.json`: mods, jars, hook file, versions) and the JVM argument file.
4. **Boot** (`BootMain`, in the launcher JVM): creates `LuaCraftClassLoader` whose parent is the platform class loader.
   It defines game and library classes itself, and loads our `runtime/` jars (core, loader, LuaJ, Gson), so mods
   and game share one world while the launcher's own classes stay separate. Each class loaded from the game jar passes
   through `HookTransformer`.
5. `LoaderEntry.init` loads `luacraft-hooks.json`, discovers mods and runs entrypoints when the registries are about to
   freeze; then the real `net.minecraft...Main` runs.

## Hooks

Hooks are declared in `loader/src/main/resources/luacraft-hooks.json`: target class + method (+ descriptor), position
(`head` or `return`), mode and the static method to call with selected arguments.

* `call`: invoke the hook, continue.
* `cancel`: the hook returns `boolean`; `false` returns early with the default value.
* `override`: the hook returns an object; non-null replaces the result (at `head`: skip the original method; at
  `return`: replace the value being returned).
* Arguments: `this`, `argN`, and `return` (value about to be returned, must be first).

Class files are rewritten with `COMPUTE_FRAMES`. A hook whose target class/method does not exist is reported
(`Hook problem ...`; with `--strict-hooks` the launch fails), and a hook that was never reached shows up in the
"hooks: N applied, M not exercised" line at shutdown. Current hooks:

| Purpose | Target (Mojang name) |
|---|---|
| init / registries | `BuiltInRegistries.freeze` (head): Lua entrypoints run, content is registered |
| commands | `Commands.<init>` (return) |
| ticks | `MinecraftServer.tickServer` (head), `Minecraft.tick` (client, return) |
| server stop | `MinecraftServer.stopServer` (head) |
| player join/leave | `PlayerList.placeNewPlayer` (return), `PlayerList.remove` (head) |
| block break | `ServerPlayerGameMode.destroyBlock` (head, cancel; return: `block_broken`) |
| item use | `ServerPlayerGameMode.useItem` (head, override) |
| entity spawn / death | `ServerLevel.addFreshEntity` (head, cancel), `LivingEntity.die` (head) |
| mob attributes | `DefaultAttributes.getSupplier` (head, override), `DefaultAttributes.validate` (head, cancel) |
| resource loading | `PackRepository.discoverAvailable` (return, override): adds the `luacraft_runtime` pack as a required, top-priority pack |
| creative tabs | `CreativeModeTab.buildContents` (return) |
| client rendering | `EntityRenderers.createEntityRenderers` (return, override) |

## Registering content

At the registry-freeze hook the loader runs every mod's `main` and `server`/`client` entrypoints. The Lua API calls the
`ContentSink` implementation (`Registrar`), which creates real game objects:

* Items: `Item.Properties` (tool/food/rarity/...), `LuaItem` (callbacks) or `LuaBlockItem`.
* Blocks: `LuaBlock` with registered block states (the vanilla block-state registry is frozen separately; states are
  added manually and their caches initialised). Render layers are set on the client.
* Entities: `EntityType.Builder` with `LuaMonster` / `LuaCreature` (goals and targets mapped from the Lua declaration),
  attribute suppliers built lazily, spawn eggs, loot tables through the data pack.
* Commands: a Brigadier tree built from the declaration.

## Runtime resource pack

`PackGenerator` (core) turns the registered content into files: item definitions and models, block models and
states, loot tables, recipes, tags, language files and placeholder textures. The loader exposes them as an in-memory
`PackResources` (`RuntimePack`) injected through the pack-repository hook, so no files are written to disk and the
game's normal resource and data reload sees them (the same pack serves assets on the client and data on the server).

## Lua sandbox

See [lua-api.md](lua-api.md#sandbox). One LuaJ `Globals` holds the real libraries (never exposed). Every mod gets an
environment table with a vetted subset, a per-call instruction hook enforcing a time budget, a global lock, and error
attribution (`[mod] script:line: message`).

## Design decisions and limits

* **Declarative content, imperative callbacks**: static properties are parsed into plain definition objects (also
  exported as JSON by `validate`), only behaviour is Lua code. This is what makes the web editor possible.
* **Version coupling**: hooks refer to Mojang names of 1.21.11. A new Minecraft version means re-checking
  `luacraft-hooks.json` and the loader sources; `--strict-hooks` and the hook report make breakage visible.
* **No custom creative tabs** (vanilla tabs only), **no natural mob spawning**, three entity render bases, no custom
  dimensions/biomes/enchantments/GUI. Block entities, custom fluids and networking are not supported.
* **Client code is the least tested** (see [testing.md](testing.md)).
