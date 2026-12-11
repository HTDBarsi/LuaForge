package dev.luacraft.core.api;

import dev.luacraft.core.def.ItemDef;
import dev.luacraft.core.runtime.LuaCallback;
import dev.luacraft.core.runtime.LuaFn;
import dev.luacraft.core.runtime.LuaOpts;
import dev.luacraft.core.runtime.ModContext;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaFunction;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;

final class ItemsApi {
	static final String[] RARITIES = {"common", "uncommon", "rare", "epic"};
	static final String[] TOOL_KINDS = {"sword", "pickaxe", "axe", "shovel", "hoe"};
	static final String[] CREATIVE_TABS = {"auto", "none", "building_blocks", "colored_blocks", "natural_blocks", "functional_blocks",
			"redstone_blocks", "tools_and_utilities", "combat", "food_and_drinks", "ingredients", "spawn_eggs"};
	static final String[] TIERS = {"wood", "stone", "iron", "gold", "diamond", "netherite"};

	private ItemsApi() { }

	static LuaTable create(ModContext ctx) {
		LuaTable t = new LuaTable();
		t.set("register", LuaFn.of("items.register", a -> {
			String id = a.checkjstring(1);
			String context = "items.register('" + id + "')";
			Ids.checkLocal(context, id);
			LuaOpts o = new LuaOpts(context, a.arg(2));
			ItemDef def = new ItemDef();
			def.modId = ctx.id();
			def.id = id;
			parseCommon(ctx, o, def, false);
			def.model = o.oneOf("model", "generated", "generated", "handheld");
			def.texture = Ids.texture(context, ctx.id(), "item", id, o.str("texture", null));
			def.onUse = callback(ctx, o, "on_use", id);
			def.onUseOnBlock = callback(ctx, o, "on_use_on_block", id);
			def.onHitEntity = callback(ctx, o, "on_hit_entity", id);
			parseTool(o, def);
			if (def.tool != null && a.arg(2).get("model").isnil()) {
				def.model = "handheld";
			}
			o.warnUnknown(ctx.runtime().logger(), ctx.id());
			register(ctx, context, def);
			return LuaValue.valueOf(def.fullId());
		}));
		return t;
	}

	static void register(ModContext ctx, String context, ItemDef def) {
		if (ctx.runtime().content.items.containsKey(def.fullId())) {
			throw new LuaError(context + ": item '" + def.fullId() + "' is already registered");
		}
		ctx.runtime().content.items.put(def.fullId(), def);
		ctx.runtime().sink().registerItem(def);
	}

	static LuaCallback callback(ModContext ctx, LuaOpts o, String field, String owner) {
		LuaFunction fn = o.function(field);
		return fn == null ? null : new LuaCallback(ctx, fn, field + " of '" + owner + "'");
	}

	/** Fields shared by items and block items. */
	static void parseCommon(ModContext ctx, LuaOpts o, ItemDef def, boolean blockItem) {
		def.blockItem = blockItem;
		def.name = o.str("name", Ids.titleCase(def.id));
		def.names.putAll(o.stringMap("names"));
		def.maxStackSize = o.integer("max_stack_size", 64, 1, 99);
		def.durability = o.integer("durability", 0, 0, 100_000);
		if (def.durability > 0) {
			def.maxStackSize = 1;
		}
		def.rarity = o.oneOf("rarity", "common", RARITIES);
		def.fireproof = o.bool("fireproof", false);
		def.glint = o.bool("glint", false);
		def.tooltip.addAll(o.strings("tooltip"));
		def.creativeTab = o.oneOf("creative_tab", "auto", CREATIVE_TABS);
		LuaOpts food = o.sub("food");
		if (food != null) {
			ItemDef.Food f = new ItemDef.Food();
			f.nutrition = food.integer("nutrition", 4, 0, 20);
			f.saturation = food.number("saturation", 0.3, 0, 20);
			f.alwaysEdible = food.bool("always_edible", false);
			food.warnUnknown(ctx.runtime().logger(), ctx.id());
			def.food = f;
		}
	}

	private static void parseTool(LuaOpts o, ItemDef def) {
		LuaOpts tool = o.sub("tool");
		if (tool == null) {
			return;
		}
		ItemDef.Tool t = new ItemDef.Tool();
		t.kind = tool.oneOf("kind", null, TOOL_KINDS);
		if (t.kind == null) {
			throw tool.error("kind", "is required (one of " + String.join(", ", TOOL_KINDS) + ")");
		}
		t.tier = tool.oneOf("tier", "iron", TIERS);
		if (tool.has("attack_damage")) {
			t.attackDamage = tool.number("attack_damage", 0, 0, 1000);
		}
		if (tool.has("attack_speed")) {
			t.attackSpeed = tool.number("attack_speed", 0, -3.9, 100);
		}
		def.tool = t;
	}
}
