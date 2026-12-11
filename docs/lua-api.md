# Lua API reference

API version `0.1`, Minecraft 1.21.11. The Lua dialect is **Lua 5.2** as implemented by [LuaJ](https://github.com/luaj/luaj)
3.0.1 (so: no `//` integer division, no integer subtype; `goto` and `bit32` exist).

Everything lives in the global table `luacraft`; `log` and `mod` are also available as globals.
Errors are reported with the mod id, script and line; an unknown option name is logged as a warning (typos do not
fail silently), a wrong type or out-of-range value is an error that names the field.

* [Sandbox](#sandbox)
* [Items](#luacraftitems) / [Blocks](#luacraftblocks) / [Entities](#luacraftentities) / [Recipes](#luacraftrecipes)
* [Commands](#luacraftcommands)
* [Events](#luacraftevents)
* [Handles: server, world, entity, player](#handles)
* [Utilities: log, json, registry, mod](#utilities)

## Sandbox

Each mod gets its own global environment containing only:

* base: `assert error ipairs next pairs pcall xpcall rawequal rawget rawset select setmetatable getmetatable tonumber tostring type print load require unpack _G _VERSION`
* `string` (`byte char find format gmatch gsub len lower match rep reverse sub upper`), `table`
  (`concat insert pack remove sort unpack`), `math`, `bit32`
* `os.time`, `os.clock`, `os.difftime`, `os.date` only
* `luacraft`, `log`, `mod`

No `io`, no `os.execute`/`os.exit`/`os.getenv`, no `debug`, no `package`, no `dofile`/`loadfile`, no Java access
(`luajava` is not loaded). `getmetatable` only works on tables. `load` only accepts text chunks (no bytecode) and runs
them in the mod's environment. `string.rep` is size limited.

Every Lua call (entrypoint, callback, event handler) has a time budget (10 s for loading, 1 s per callback). An endless
loop is aborted with an error naming the mod instead of freezing the game. A callback that raises errors is reported
each time, and silenced after 10 errors (the game keeps running).

All Lua code runs under one lock, so mods never run concurrently.

## `luacraft.items`

### `luacraft.items.register(id, options) -> "mod:id"`

`id` is the local id (`[a-z][a-z0-9_]*`); the registered id is `<modid>:<id>`.

| Option | Type | Default | Notes |
|---|---|---|---|
| `name` | string | Title Case of id | English display name. |
| `names` | table | | `{ de_de = "Rubin" }` per-language names. |
| `texture` | string | `<mod>:item/<id>` | See texture references in [mod-format](mod-format.md#resources). |
| `model` | `"generated"` \| `"handheld"` | `generated` (`handheld` for tools) | |
| `max_stack_size` | int 1-99 | 64 | Forced to 1 when `durability > 0`. |
| `durability` | int 0-100000 | 0 | |
| `rarity` | `common`\|`uncommon`\|`rare`\|`epic` | `common` | |
| `fireproof` | bool | false | |
| `glint` | bool | false | Enchantment shimmer. |
| `tooltip` | list of strings | | Extra tooltip lines. |
| `creative_tab` | string | `auto` | `auto`, `none`, or a vanilla tab: `building_blocks colored_blocks natural_blocks functional_blocks redstone_blocks tools_and_utilities combat food_and_drinks ingredients spawn_eggs`. |
| `food` | table | | `{ nutrition = 4, saturation = 0.3, always_edible = false }` makes it edible. |
| `tool` | table | | `{ kind = "sword"\|"pickaxe"\|"axe"\|"shovel"\|"hoe", tier = "wood"\|"stone"\|"iron"\|"gold"\|"diamond"\|"netherite", attack_damage = n, attack_speed = n }` |
| `on_use` | function(ctx) | | Right click in the air. |
| `on_use_on_block` | function(ctx) | | Right click on a block. |
| `on_hit_entity` | function(ctx) | | Item hits a living entity. |

Callback contexts (tables):

* `on_use`: `player`, `world`, `item = {id, count}`, `hand = "main"|"off"`
* `on_use_on_block`: the above plus `x`, `y`, `z`, `block` (id), `face` (`"up"`, `"north"`, ...)
* `on_hit_entity`: `attacker`, `target`, `player` (same as `attacker`), `world`, `item`

Return values for `on_use` / `on_use_on_block`: nothing or `true`/`"success"` (swing, handled), `"consume"`, `false`/`"fail"`,
`"pass"` (let vanilla behaviour continue).

Creative tabs: custom creative tabs are not supported; the item is appended to a vanilla tab (`auto` picks one from the
item's properties; use `none` to hide it). Items are always obtainable with `/give`.

## `luacraft.blocks`

### `luacraft.blocks.register(id, options) -> "mod:id"`

| Option | Type | Default | Notes |
|---|---|---|---|
| `name`, `names` | | | As for items. |
| `hardness` | number | 1.5 | Time to break. |
| `unbreakable` | bool | false | Like bedrock. |
| `resistance` | number | `hardness` | Blast resistance. |
| `light_level` | int 0-15 | 0 | |
| `sounds` | `stone wood grass gravel sand glass metal wool snow bone amethyst slime honey` | `stone` | |
| `requires_tool` | bool | false | Drops nothing without the right tool. |
| `tool` | `pickaxe`\|`axe`\|`shovel`\|`hoe` | | Which tool mines it fastest (mineable tag). |
| `tool_tier` | `stone`\|`iron`\|`diamond` | | Minimum tool tier. |
| `friction` | number 0-1 | 0.6 | |
| `no_collision` | bool | false | |
| `transparent` | bool | false | |
| `render` | `solid`\|`cutout`\|`translucent` | `solid` (`cutout` if transparent) | Client render layer. |
| `model` | `cube`\|`cross` | `cube` | `cross` = plant-like. |
| `texture` | string | `<mod>:block/<id>` | Same texture on all faces. |
| `textures` | table | | Per face: `all top bottom side end north south east west`. Use either `texture` or `textures`. |
| `drops` | `"self"` \| `"none"` \| list | `self` | List of `{item = "mod:thing", count = 1, min = , max = , chance = 1.0}`. A single entry table is allowed. |
| `item` | `false` \| table | block item with same id | `false` registers no item; a table takes the item options `name`, `max_stack_size`, `rarity`, `tooltip`, `creative_tab`, ... |
| `on_use` | function(ctx) | | Right click on the block. |
| `on_step_on` | function(ctx) | | An entity steps on it. |
| `on_placed` | function(ctx) | | Placed by a living entity. |
| `on_broken` | function(ctx) | | A player breaks it. |

Callback contexts: `world`, `x`, `y`, `z`, `block`, `player` (when a player is involved), plus `entity` for `on_step_on`.
`on_use` may return the same results as item callbacks.

## `luacraft.entities`

### `luacraft.entities.register(id, options) -> "mod:id"`

Entities are *mobs* built on a vanilla base behaviour and model:

| Option | Type | Default | Notes |
|---|---|---|---|
| `name`, `names` | | | |
| `base` | `humanoid`\|`pig`\|`spider` | `humanoid` | Model/renderer used on the client. |
| `category` | `monster`\|`creature`\|`ambient` | `monster` | Monsters are hostile-category mobs. |
| `texture` | string | `<mod>:entity/<id>` | → `assets/<mod>/textures/entity/<id>.png`; the texture layout must match the base model. |
| `width`, `height`, `scale` | number | 0.6, 1.8, 1.0 | Hitbox and render scale. |
| `fire_immune` | bool | false | |
| `experience` | int | 5 (monster) / 1 | XP dropped. |
| `attributes` | table | `max_health = 20`, `movement_speed = 0.25` | Also `attack_damage follow_range armor knockback_resistance`. |
| `goals` | list | | AI goals, see below. List order is the priority (lower = more important) unless a goal has `priority = n`. |
| `targets` | list | | Target selectors. |
| `drops` | list | | Loot, same entries as block drops. |
| `spawn_egg` | table | | `{ primary = 0xRRGGBB, secondary = 0xRRGGBB }` creates item `<id>_spawn_egg`. |
| `on_spawn` | function(ctx) | | Just before the mob is added to the world: `entity`, `world`. |
| `on_tick` | function(ctx) | | Every tick on the server: `entity`, `world`. |
| `on_hurt` | function(ctx) | | `entity`, `world`, `amount`, `source`, `attacker`. Return `false` to cancel the damage. |
| `on_death` | function(ctx) | | `entity`, `world`, `source`, `killer`. |
| `on_interact` | function(ctx) | | Player right-clicks the mob: `player`, `entity`, `world`, `item`, `hand`. |

Goals are given as a name or `{ "name", param = value }`:

| Goal | Parameters |
|---|---|
| `float` | (swim) |
| `melee_attack` | `speed` (1.0) |
| `wander` | `speed` (1.0) |
| `look_at_player` | `distance` (8) |
| `random_look` | |
| `panic` | `speed` (1.25) |
| `avoid` | `target` (entity type to avoid), `distance`, `speed` |
| `leap_at_target` | `strength` (0.4) |
| `flee_sun` | `speed` (1.0) |

Targets: `hurt_by`, `{ "nearest", target = "player", must_see = true }`.

```lua
luacraft.entities.register("stone_golem", {
  base = "humanoid", attributes = { max_health = 40, attack_damage = 6, movement_speed = 0.22 },
  goals = { "float", { "melee_attack", speed = 1.1 }, "wander", "look_at_player", "random_look" },
  targets = { "hurt_by", { "nearest", target = "player" } },
  spawn_egg = { primary = 0x777777, secondary = 0x333333 },
})
```

Limits of this version: mobs do not spawn naturally (use spawn eggs, `world:spawn`, `/summon`); only the three base
renderers exist.

## `luacraft.recipes`

All three functions take a local recipe id and an options table, and generate data-pack recipes.

```lua
luacraft.recipes.shaped("ruby_block", {
  pattern = { "RRR", "RRR", "RRR" }, key = { R = "ruby_mod:ruby" },
  result = "ruby_mod:ruby_block", count = 1 })

luacraft.recipes.shapeless("ruby_back", { ingredients = { "ruby_mod:ruby_block" }, result = "ruby_mod:ruby", count = 9 })

luacraft.recipes.smelting("ruby_from_ore", {
  input = "ruby_mod:ruby_ore", result = "ruby_mod:ruby", experience = 1.0, time = 200,
  kind = "smelting" })       -- or "blasting", "smoking", "campfire_cooking"
```

* `pattern`: 1-3 rows, up to 3 characters each (space = empty). `key` maps single characters to item ids or `#tag`s.
* `result` is an item id **string** and `count` (1-64) a separate field. Ids without a namespace mean `minecraft:`.
* `shapeless.ingredients`: 1-9 ids.

## `luacraft.commands`

### `luacraft.commands.register(name, options)`

```lua
luacraft.commands.register("lc_give", {
  description = "Give an item",
  permission = 2,                         -- 0 (everyone) .. 4 (owner)
  args = {
    { "target", "player" },
    { "item", "string" },
    { "count", "int", optional = true, min = 1, max = 64 },
  },
  run = function(ctx)
    ctx.args.target:give(ctx.args.item, ctx.args.count or 1)
    ctx.reply("Gave it")                  -- feedback message
  end,
})
```

Argument types: `int`, `number`, `string` (one word), `text` (rest of the line), `bool`, `player`. Optional arguments must
come last. Names are `[a-z][a-z0-9_]*`.

`ctx`: `args` (table by name; `player` arguments are player handles; omitted optional arguments are `nil`), `source`
(name of the executor as text, e.g. `"Steve"` or `"Server"`), `player` (the executing player, or nil for the console),
`world`, `reply(text)` (success feedback), `fail(text)` (red error message; it does not stop your function, `return`
after calling it). The function may return an integer to set the command result (default 0 when it returns nothing).

## `luacraft.events`

### `luacraft.events.on(name, handler)`

`luacraft.events.names` lists them. Unknown names are an error. Handlers receive one table.

| Event | Fields | Cancel |
|---|---|---|
| `server_started` | `server` | |
| `server_stopping` | `server` | |
| `server_tick` | `server`, `tick` | |
| `player_join` | `player`, `server` | |
| `player_leave` | `player` | |
| `block_break` | `player`, `world`, `x`, `y`, `z`, `block` | return `false` |
| `block_broken` | `player`, `world`, `x`, `y`, `z`, `block` (id before breaking; only fired when something was broken) | |
| `use_item` | `player`, `world`, `item`, `hand` | return `false` |
| `entity_spawn` | `entity`, `world` | return `false` |
| `entity_death` | `entity`, `world`, `source` | |
| `client_tick` | (empty) | client entrypoint only |

If several handlers cancel, the event is cancelled. A handler that errors counts as "no objection".

## Handles

Handles are userdata objects; call methods with `:`. They compare with `==`.

### `luacraft.server`

`get()` → server handle or nil, `broadcast(text)`, `players()`, `player(name)`, `run_command(cmd)` (runs with server permissions, returns the
result), `world([dimension])` (default `minecraft:overworld`). Server functions raise an error when no server runs yet.

Server handle methods: `broadcast(text)`, `players()`, `player(name)`, `run_command(cmd)`, `world([dim])`, `tick()`.

### World handle

`dimension()`, `get_block(x,y,z) -> id`, `set_block(x,y,z,id) -> bool`, `spawn(type,x,y,z) -> entity|nil`,
`explode(x,y,z,power[,fire])` (power capped at 32), `drop_item(id,count,x,y,z)`, `time()`, `is_raining()`, `players()`,
`play_sound(id,x,y,z[,volume,pitch])`.

### Entity handle

`type()`, `uuid()`, `name()`, `is_player()`, `is_alive()`, `pos() -> {x,y,z}`, `world()`, `teleport(x,y,z)`, `health()`,
`max_health()`, `set_health(h)`, `hurt(amount)`, `kill()`, `remove()`, `velocity()`, `set_velocity(x,y,z)`,
`add_effect(effect_id, ticks=200, amplifier=0)`.

### Player handle

All entity methods plus `send_message(text)`, `give(item_id[, count])`, `game_mode()`, `held_item() -> {id, count}`,
`food()`, `set_food(0..20)`.

Ids passed to handle methods accept a bare name (`"diamond"` = `minecraft:diamond`).

## Utilities

* `log.debug|info|warn|error(...)` – arguments are stringified and joined with spaces; output is tagged with the mod id.
  `print` is `log.info`.
* `luacraft.json.encode(value)` / `decode(text)` – tables with array parts become arrays, others objects.
* `luacraft.registry.has_item(id)`, `has_block(id)`, `has_entity(id)` – whether something is registered.
* `luacraft.mod` / `mod` – `{id, name, version}` of the running mod. `luacraft.version`, `luacraft.minecraft_version`,
  `luacraft.is_client`.
