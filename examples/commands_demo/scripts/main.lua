-- Commands Demo: /lc_hello, /lc_give <player> <item> [count], /lc_boom [power], /lc_where
-- plus events.

local protected_y = 0 -- bedrock level cannot be broken even by creative players in this demo

luacraft.commands.register("lc_hello", {
  description = "Says hello from Lua",
  run = function(ctx)
    ctx.reply("Hello from Lua, " .. ctx.source .. "!")
    return 1
  end,
})

luacraft.commands.register("lc_give", {
  description = "Gives items to a player",
  permission = 2,
  args = {
    { "target", "player" },
    { "item", "string" },
    { "count", "int", optional = true, min = 1, max = 64 },
  },
  run = function(ctx)
    if not luacraft.registry.has_item(ctx.args.item) then
      ctx.fail("Unknown item " .. ctx.args.item)
      return 0
    end
    ctx.args.target:give(ctx.args.item, ctx.args.count or 1)
    ctx.reply("Gave " .. (ctx.args.count or 1) .. " x " .. ctx.args.item .. " to " .. ctx.args.target:name())
    return 1
  end,
})

luacraft.commands.register("lc_boom", {
  description = "Small explosion at your feet",
  permission = 2,
  args = { { "power", "number", optional = true, min = 0.5, max = 6 } },
  run = function(ctx)
    if not ctx.player then ctx.fail("players only") return 0 end
    local p = ctx.player:pos()
    ctx.world:explode(p.x, p.y, p.z, ctx.args.power or 2, false)
    return 1
  end,
})

luacraft.commands.register("lc_where", {
  description = "Shows your position and the block below",
  run = function(ctx)
    if not ctx.player then ctx.fail("players only") return 0 end
    local p = ctx.player:pos()
    local below = ctx.world:get_block(math.floor(p.x), math.floor(p.y) - 1, math.floor(p.z))
    ctx.reply(string.format("%s: %.1f %.1f %.1f, standing on %s", ctx.world:dimension(), p.x, p.y, p.z, below))
    return 1
  end,
})

luacraft.events.on("block_break", function(ctx)
  if ctx.y <= protected_y then
    ctx.player:send_message("The bottom layer is protected by commands_demo.")
    return false
  end
end)

local ticks = 0
luacraft.events.on("server_tick", function(ctx)
  ticks = ticks + 1
  if ticks % 6000 == 0 then
    luacraft.server.broadcast("[commands_demo] " .. math.floor(ticks / 1200) .. " minutes of server time")
  end
end)

luacraft.events.on("server_started", function(ctx)
  log.info("commands_demo is ready; try /lc_hello")
end)
