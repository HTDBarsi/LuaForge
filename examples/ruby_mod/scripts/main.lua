-- Ruby Mod: the smallest useful content mod. Everything is declared once at load time;
-- LuaCraft generates models, blockstates, lang files, loot tables and tags from it.

local ruby = luacraft.items.register("ruby", {
  name = "Ruby",
  names = { hu_hu = "Rubin" },
  rarity = "uncommon",
  tooltip = { "A deep red gem.", "Shines in the dark." },
})

luacraft.blocks.register("ruby_ore", {
  name = "Ruby Ore",
  hardness = 3.0,
  resistance = 3.0,
  requires_tool = true,
  tool = "pickaxe",
  tool_tier = "iron",
  sounds = "stone",
  texture = "block/ruby_ore",
  drops = { { item = ruby, min = 1, max = 3 } },
})

luacraft.blocks.register("ruby_block", {
  name = "Block of Ruby",
  hardness = 5.0,
  resistance = 6.0,
  requires_tool = true,
  tool = "pickaxe",
  tool_tier = "iron",
  sounds = "metal",
  light_level = 4,
  texture = "block/ruby_block",
})

luacraft.items.register("ruby_sword", {
  name = "Ruby Sword",
  durability = 1200,
  tool = { kind = "sword", tier = "diamond", attack_damage = 4, attack_speed = -2.4 },
  texture = "item/ruby_sword",
  on_hit_entity = function(ctx)
    ctx.target:add_effect("minecraft:glowing", 100, 0)
  end,
})

luacraft.recipes.shaped("ruby_block", {
  pattern = { "RRR", "RRR", "RRR" },
  key = { R = ruby },
  result = "ruby_mod:ruby_block",
})

luacraft.recipes.shapeless("ruby_from_block", {
  ingredients = { "ruby_mod:ruby_block" },
  result = ruby, count = 9,
})

luacraft.recipes.smelting("ruby_from_ore", {
  input = "ruby_mod:ruby_ore",
  result = ruby,
  experience = 1.0,
})

luacraft.recipes.shaped("ruby_sword", {
  pattern = { " R ", " R ", " S " },
  key = { R = ruby, S = "minecraft:stick" },
  result = "ruby_mod:ruby_sword",
})

luacraft.events.on("player_join", function(ctx)
  ctx.player:send_message("Welcome, " .. ctx.player:name() .. "! Ruby Mod " .. mod.version .. " is active.")
end)

log.info("Ruby Mod declared its content")
