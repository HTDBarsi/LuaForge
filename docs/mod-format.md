# Mod format

A LuaCraft mod is a **folder** (or a `.zip` / `.luamod` archive with the same layout) that contains a `mod.json`
manifest, Lua scripts and optional resource files. The format is plain JSON + files on purpose: a web editor can
generate it, and `luacraft validate --json` can check it.

```
my_mod/
  mod.json
  scripts/
    main.lua
    util.lua
  assets/my_mod/textures/item/gem.png     optional, overrides generated placeholders
  assets/my_mod/lang/de_de.json           optional extra translations
  data/my_mod/...                         optional extra data pack files
```

Mods are loaded from

* the paths given to `luacraft run` / `luacraft server` / `luacraft validate`, and
* the `luamods/` folder of the game instance (`<instance>/luamods/`). Every sub-folder, `.zip` and `.luamod` file in
  it is a mod. This is the "install a mod" mechanism for normal play.

## `mod.json`

```json
{
  "schema": 1,
  "id": "ruby_mod",
  "version": "1.0.0",
  "name": "Ruby Mod",
  "description": "Shown in logs and tools.",
  "authors": ["Alice"],
  "license": "MIT",
  "homepage": "https://example.com",
  "luacraft": ">=0.1",
  "minecraft": "1.21.11",
  "entrypoints": {
    "main": "scripts/main.lua",
    "client": ["scripts/client.lua"],
    "server": "scripts/server.lua"
  },
  "dependencies": { "other_mod": ">=1.0" },
  "optional_dependencies": { "nice_to_have": "*" }
}
```

| Field | Required | Meaning |
|---|---|---|
| `schema` | no (1) | Manifest schema version. Only `1` exists. |
| `id` | yes | `[a-z][a-z0-9_]{1,63}`. Used as the resource namespace (`ruby_mod:ruby`). `minecraft`, `luacraft`, `java`, `mojang`, `lua` are reserved. |
| `version` | yes | `1.2.3` style (digits and dots, optional `-suffix`). |
| `name`, `description`, `authors`, `license`, `homepage` | no | Informational. |
| `luacraft` | no (`*`) | Version range of the LuaCraft API the mod needs. |
| `minecraft` | no (`*`) | Version range of Minecraft the mod supports. |
| `entrypoints` | yes | At least `main`. Each value is a path or a list of paths (relative, `/` separated, ending in `.lua`). |
| `dependencies` | no | `modId -> range`. Missing or too-old dependencies fail the load, mods are loaded in dependency order. |
| `optional_dependencies` | no | Same, but only used for ordering. |

Version ranges: `*`, `1.2.3` (exact), `>=1.2`, `>1`, `<=2`, `<2`, `=1.0`, `^1.2` (same major, at least 1.2) and
space-separated combinations such as `>=1.0 <2.0`.

### Entrypoints

* `main` runs on every side (client, dedicated server). Register content here.
* `server` runs afterwards on the server side only, `client` on the client side only.
* All registration (`items`, `blocks`, `entities`, `commands`, `recipes`) must happen while an entrypoint runs; the
  registries are frozen afterwards.
* Entrypoint paths are validated: backslashes, drive letters, `..` and absolute paths are rejected, so a mod unpacked
  on Windows behaves the same as on Linux.

### `require`

`require("util")` loads, from the same mod, the first existing of `util.lua`, `util/init.lua`, `scripts/util.lua`,
`scripts/util/init.lua`. Dots map to folders (`require("lib.math")`). `require("luacraft")` returns the API table.
Modules are cached per mod. Mods cannot load each other's files.

## Resources

LuaCraft generates a runtime resource pack **and** data pack named `luacraft_runtime` from the registered content:

* item models and item definitions, block models + blockstates, loot tables (block and entity drops), recipes,
  language files (`en_us`, plus any `names = { de_de = "..." }` you give), mineable/tool tags and spawn eggs;
* **placeholder textures** (a coloured checkerboard) for every referenced texture that no mod ships, together with a
  warning in `luacraft validate` so you notice.

Files in a mod's own `assets/` and `data/` folders always win over generated ones with the same path. Texture
references are resolved as:

| Written | Resolves to |
|---|---|
| (omitted) | `<mod>:<kind>/<id>` e.g. `ruby_mod:item/ruby` → `assets/ruby_mod/textures/item/ruby.png` |
| `"gem"` | `<mod>:<kind>/gem` |
| `"special/gem"` | `<mod>:special/gem` |
| `"other_mod:item/gem"` | verbatim |

`luacraft pack <mod> -o pack.zip` exports the generated pack for inspection.

## Machine-readable use

`luacraft validate <mod> --json` prints one object:

```json
{"event":"validate","ok":true,"mods":[{"id":"ruby_mod","version":"1.0.0", "...": "..."}],
 "content":{"items":[...],"blocks":[...],"entities":[...],"commands":[...],"recipes":[...]},
 "generatedFiles":42,"errors":[],"warnings":["texture ... generated a placeholder"]}
```

`content` lists every registered item/block/entity/command with all of its (defaulted) properties, so a web editor can
round-trip it. Errors always name the mod and the script line, e.g.
`[ruby_mod] scripts/main.lua:12: items.register('Bad Id'): id 'Bad Id' must match [a-z][a-z0-9_]*`.
