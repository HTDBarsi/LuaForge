-- Runs inside the dedicated server started by `luacraft server --smoke`.
-- Prints "SMOKE_PASS <check>" / "SMOKE_FAIL <check>" lines and a final "SMOKE_RESULT ok|failed".
local failures = 0
local function check(name, cond)
  if cond then
    log.info("SMOKE_PASS " .. name)
  else
    failures = failures + 1
    log.error("SMOKE_FAIL " .. name)
  end
end

local probe_ticks, probe_hurts = 0, 0
luacraft.entities.register("probe", {
  name = "Smoke Probe",
  base = "humanoid",
  attributes = { max_health = 30 },
  goals = { "float", { "wander", speed = 1.0 }, "random_look" },
  on_tick = function(ctx) probe_ticks = probe_ticks + 1 end,
  on_hurt = function(ctx)
    probe_hurts = probe_hurts + 1
    return false
  end,
})

local spawned = {}
local start_pos = {}
local ticks = 0
local server

luacraft.events.on("server_started", function(ctx)
  server = ctx.server
  local r = luacraft.registry
  check("item ruby_mod:ruby", r.has_item("ruby_mod:ruby"))
  check("item ruby_mod:ruby_sword", r.has_item("ruby_mod:ruby_sword"))
  check("block item ruby_mod:ruby_ore", r.has_item("ruby_mod:ruby_ore"))
  check("block ruby_mod:ruby_block", r.has_block("ruby_mod:ruby_block"))
  check("entity mob_demo:stone_golem", r.has_entity("mob_demo:stone_golem"))
  check("entity mob_demo:cave_crawler", r.has_entity("mob_demo:cave_crawler"))
  check("entity mob_demo:friendly_piglet", r.has_entity("mob_demo:friendly_piglet"))
  check("item spawn egg", r.has_item("mob_demo:stone_golem_spawn_egg"))
  check("unknown block is reported missing", not r.has_block("ruby_mod:nope"))
  check("vanilla block lookup", r.has_block("minecraft:stone"))
  check("run_command", ctx.server:run_command("lc_hello") >= 0)
  ctx.server:run_command("forceload add 0 0")
end)

luacraft.events.on("entity_spawn", function(ctx)
  if ctx.entity:type():find("^mob_demo:") then
    log.info("SMOKE_PASS entity_spawn event " .. ctx.entity:type())
  end
end)

luacraft.events.on("server_tick", function(ctx)
  ticks = ticks + 1
  local world = ctx.server:world("minecraft:overworld")
  if ticks == 60 then
    check("overworld available", world ~= nil)
    for x = -3, 6 do
      for z = -3, 6 do
        world:set_block(x, 99, z, "minecraft:stone")
      end
    end
    check("set_block", world:set_block(0, 100, 0, "ruby_mod:ruby_block"))
    check("get_block", world:get_block(0, 100, 0) == "ruby_mod:ruby_block")
    for _, id in ipairs({ "mob_demo:stone_golem", "mob_demo:cave_crawler", "mob_demo:friendly_piglet", "smoke_test:probe" }) do
      local e = world:spawn(id, 2.5, 100, 2.5)
      check("spawn " .. id, e ~= nil)
      if e then
        spawned[#spawned + 1] = e
        start_pos[#spawned] = e:pos()
      end
    end
  elseif ticks == 260 then
    for i, e in ipairs(spawned) do
      check("alive after 200 ticks " .. e:type(), e:is_alive())
      check("health " .. e:type(), e:health() > 0 and e:max_health() > 0)
      local p, s = e:pos(), start_pos[i]
      log.info("SMOKE_INFO moved " .. e:type() .. " " .. tostring(math.abs(p.x - s.x) > 0.05 or math.abs(p.z - s.z) > 0.05))
    end
    check("Lua on_tick called every tick (" .. probe_ticks .. ")", probe_ticks >= 150)
    local probe = spawned[4]
    local before = probe:health()
    probe:hurt(5)
    check("on_hurt callback ran and cancelled damage", probe_hurts >= 1 and probe:health() == before)
    local golem = spawned[1]
    check("golem max health from attributes", golem:max_health() == 40)
    golem:kill()
  elseif ticks == 270 then
    log.info("SMOKE_RESULT " .. (failures == 0 and "ok" or "failed"))
  end
end)

luacraft.events.on("entity_death", function(ctx)
  if ctx.entity:type() == "mob_demo:stone_golem" then
    log.info("SMOKE_PASS entity_death event")
  end
end)
