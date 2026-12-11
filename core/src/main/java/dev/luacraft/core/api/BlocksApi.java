package dev.luacraft.core.api;

import dev.luacraft.core.def.BlockDef;
import dev.luacraft.core.def.Drop;
import dev.luacraft.core.def.ItemDef;
import dev.luacraft.core.runtime.LuaFn;
import dev.luacraft.core.runtime.LuaOpts;
import dev.luacraft.core.runtime.ModContext;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;

import java.util.List;

final class BlocksApi {
	static final String[] SOUNDS = {"stone", "wood", "grass", "gravel", "sand", "glass", "metal", "wool", "snow", "bone",
			"amethyst", "slime", "honey"};
	static final String[] FACES = {"all", "top", "bottom", "side", "end", "north", "south", "east", "west"};

	private BlocksApi() { }

	static LuaTable create(ModContext ctx) {
		LuaTable t = new LuaTable();
		t.set("register", LuaFn.of("blocks.register", a -> {
			String id = a.checkjstring(1);
			String context = "blocks.register('" + id + "')";
			Ids.checkLocal(context, id);
			LuaOpts o = new LuaOpts(context, a.arg(2));
			BlockDef def = new BlockDef();
			def.modId = ctx.id();
			def.id = id;
			def.name = o.str("name", Ids.titleCase(id));
			def.names.putAll(o.stringMap("names"));
			def.hardness = o.number("hardness", 1.5, 0, 1_000_000);
			boolean unbreakable = o.bool("unbreakable", false);
			if (unbreakable) {
				def.hardness = -1;
			}
			def.resistance = o.number("resistance", Math.max(def.hardness, 0), 0, 3_600_000);
			def.lightLevel = o.integer("light_level", 0, 0, 15);
			def.sounds = o.oneOf("sounds", "stone", SOUNDS);
			def.requiresTool = o.bool("requires_tool", false);
			def.tool = o.oneOf("tool", "", "", "pickaxe", "axe", "shovel", "hoe");
			def.toolTier = o.oneOf("tool_tier", "", "", "stone", "iron", "diamond");
			def.friction = o.number("friction", 0.6, 0.0, 1.0);
			def.noCollision = o.bool("no_collision", false);
			def.transparent = o.bool("transparent", false);
			def.render = o.oneOf("render", def.transparent ? "cutout" : "solid", "solid", "cutout", "translucent");
			def.model = o.oneOf("model", "cube", "cube", "cross");
			parseTextures(ctx, context, o, def);
			parseDrops(context, o, def);
			def.onUse = ItemsApi.callback(ctx, o, "on_use", id);
			def.onStepOn = ItemsApi.callback(ctx, o, "on_step_on", id);
			def.onPlaced = ItemsApi.callback(ctx, o, "on_placed", id);
			def.onBroken = ItemsApi.callback(ctx, o, "on_broken", id);

			LuaValue itemOpt = a.arg(2).get("item");
			if (!itemOpt.isnil() && !itemOpt.isboolean() && !itemOpt.istable()) {
				throw new LuaError(context + ": field 'item' must be a boolean or a table, got " + itemOpt.typename());
			}
			if (!(itemOpt.isboolean() && !itemOpt.toboolean())) {
				ItemDef item = new ItemDef();
				item.modId = ctx.id();
				item.id = id;
				LuaOpts io = itemOpt.istable() ? new LuaOpts(context + ".item", itemOpt) : new LuaOpts(context + ".item", new LuaTable());
				ItemsApi.parseCommon(ctx, io, item, true);
				if (!io.has("name")) {
					item.name = def.name;
				}
				if (item.names.isEmpty()) {
					item.names.putAll(def.names);
				}
				def.item = item;
				io.warnUnknown(ctx.runtime().logger(), ctx.id());
			}
			o.raw("item");
			o.warnUnknown(ctx.runtime().logger(), ctx.id());
			if (ctx.runtime().content.blocks.containsKey(def.fullId())) {
				throw new LuaError(context + ": block '" + def.fullId() + "' is already registered");
			}
			if (def.item != null && ctx.runtime().content.items.containsKey(def.fullId())) {
				throw new LuaError(context + ": an item with id '" + def.fullId() + "' already exists; use item = false or another id");
			}
			ctx.runtime().content.blocks.put(def.fullId(), def);
			ctx.runtime().sink().registerBlock(def);
			if (def.item != null) {
				ctx.runtime().content.items.put(def.fullId(), def.item);
				ctx.runtime().sink().registerItem(def.item);
			}
			return LuaValue.valueOf(def.fullId());
		}));
		return t;
	}

	private static void parseTextures(ModContext ctx, String context, LuaOpts o, BlockDef def) {
		String single = o.str("texture", null);
		LuaOpts tex = o.sub("textures");
		if (single != null && tex != null) {
			throw new LuaError(context + ": use either 'texture' or 'textures', not both");
		}
		if (tex == null) {
			def.textures.put("all", Ids.texture(context, ctx.id(), "block", def.id, single));
			return;
		}
		for (String face : FACES) {
			String v = tex.str(face, null);
			if (v != null) {
				def.textures.put(face, Ids.texture(context + ".textures", ctx.id(), "block", def.id, v));
			}
		}
		tex.warnUnknown(ctx.runtime().logger(), ctx.id());
		if (def.textures.isEmpty()) {
			def.textures.put("all", Ids.texture(context, ctx.id(), "block", def.id, null));
		}
	}

	private static void parseDrops(String context, LuaOpts o, BlockDef def) {
		LuaValue v = o.raw("drops");
		if (v.isnil()) {
			return;
		}
		if (v.type() == LuaValue.TSTRING) {
			String s = v.tojstring();
			if (!s.equals("self") && !s.equals("none")) {
				throw o.error("drops", "must be \"self\", \"none\" or a list of drop entries, got '" + s + "'");
			}
			def.dropMode = s;
			return;
		}
		if (!v.istable()) {
			throw o.error("drops", "must be \"self\", \"none\" or a list of drop entries");
		}
		def.dropMode = "custom";
		def.drops.addAll(parseDropList(context + ".drops", v.checktable()));
	}

	static List<Drop> parseDropList(String context, LuaTable t) {
		java.util.ArrayList<Drop> out = new java.util.ArrayList<>();
		if (!t.get("item").isnil()) {
			out.add(parseDrop(context, t));
			return out;
		}
		for (int i = 1; i <= t.length(); i++) {
			if (!t.get(i).istable()) {
				throw new LuaError(context + ": entry " + i + " must be a table like {item = \"minecraft:diamond\", count = 1}");
			}
			out.add(parseDrop(context + "[" + i + "]", t.get(i).checktable()));
		}
		return out;
	}

	private static Drop parseDrop(String context, LuaTable t) {
		LuaOpts d = new LuaOpts(context, t);
		String item = Ids.reference(context, "item", d.requireStr("item"));
		int count = d.integer("count", 1, 0, 64);
		int min = d.integer("min", count, 0, 64);
		int max = d.integer("max", Math.max(count, min), min, 64);
		double chance = d.number("chance", 1.0, 0, 1);
		return new Drop(item, min, max, chance);
	}
}
