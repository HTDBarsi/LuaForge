-- Mob Demo. Mobs reuse a vanilla model (base = "humanoid" | "pig" | "spider") with their own texture.
-- Spawn them with the spawn egg or: /summon mob_demo:stone_golem

luacraft.items.register("golem_core", { name = "Golem Core", rarity = "rare" })

luacraft.entities.register("stone_golem", {
  name = "Stone Golem",
  base = "humanoid",
  category = "monster",
  texture = "entity/stone_golem",   -- assets/mob_demo/textures/entity/stone_golem.png (64x64, zombie layout)
  width = 0.8, height = 2.4, scale = 1.2,
  experience = 12,
  attributes = { max_health = 40, movement_speed = 0.22, attack_damage = 6, follow_range = 24, knockback_resistance = 0.6 },
  goals = {
    "float",
    { "melee_attack", speed = 1.0 },
    { "wander", speed = 0.8 },
    { "look_at_player", distance = 8 },
    "random_look",
  },
  targets = { "hurt_by", { "nearest", target = "player" } },
  drops = {
    { item = "mob_demo:golem_core", min = 0, max = 2 },
    { item = "minecraft:cobblestone", min = 2, max = 5 },
  },
  spawn_egg = { primary = 0x7A7A7A, secondary = 0x3D6B3D },
  on_hurt = function(ctx)
    if ctx.source == "lava" or ctx.source == "inFire" then
      return false -- stone golems shrug off fire damage
    end
  end,
  on_death = function(ctx)
    log.info("A stone golem died at", ctx.entity:pos().x, ctx.entity:pos().y, ctx.entity:pos().z)
  end,
})

luacraft.entities.register("cave_crawler", {
  name = "Cave Crawler",
  base = "spider",
  category = "monster",
  texture = "entity/cave_crawler",
  width = 1.2, height = 0.7,
  attributes = { max_health = 14, movement_speed = 0.32, attack_damage = 3 },
  goals = { "float", { "leap_at_target", strength = 0.4 }, { "melee_attack", speed = 1.2 }, { "wander", speed = 0.8 }, "random_look" },
  targets = { "hurt_by", { "nearest", target = "player" } },
  spawn_egg = { primary = 0x222222, secondary = 0xAA2222 },
})

luacraft.entities.register("friendly_piglet", {
  name = "Friendly Piglet",
  base = "pig",
  category = "creature",
  texture = "entity/friendly_piglet",
  width = 0.7, height = 0.8,
  attributes = { max_health = 8 },
  goals = { "float", { "panic", speed = 1.5 }, { "avoid", target = "minecraft:zombie", distance = 8 }, { "wander", speed = 0.8 }, { "look_at_player", distance = 6 } },
  drops = { { item = "minecraft:porkchop", min = 1, max = 2 } },
  on_interact = function(ctx)
    ctx.player:send_message("Oink! (" .. ctx.entity:health() .. " HP)")
    return "success"
  end,
})
