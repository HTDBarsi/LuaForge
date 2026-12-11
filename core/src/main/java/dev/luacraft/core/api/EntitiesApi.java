package dev.luacraft.core.api;

import dev.luacraft.core.def.EntityDef;
import dev.luacraft.core.runtime.LuaFn;
import dev.luacraft.core.runtime.LuaOpts;
import dev.luacraft.core.runtime.ModContext;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class EntitiesApi {
	static final String[] BASES = {"humanoid", "pig", "cow", "chicken", "spider"};
	static final String[] CATEGORIES = {"monster", "creature", "ambient"};
	static final List<String> ATTRIBUTES = List.of("max_health", "movement_speed", "attack_damage", "follow_range", "armor", "knockback_resistance");
	static final List<String> GOALS = List.of("float", "melee_attack", "wander", "look_at_player", "random_look", "panic", "avoid", "leap_at_target", "flee_sun");
	static final List<String> TARGETS = List.of("hurt_by", "nearest");

	private EntitiesApi() { }

	static LuaTable create(ModContext ctx) {
		LuaTable t = new LuaTable();
		t.set("register", LuaFn.of("entities.register", a -> {
			String id = a.checkjstring(1);
			String context = "entities.register('" + id + "')";
			Ids.checkLocal(context, id);
			LuaOpts o = new LuaOpts(context, a.arg(2));
			EntityDef def = new EntityDef();
			def.modId = ctx.id();
			def.id = id;
			def.name = o.str("name", Ids.titleCase(id));
			def.names.putAll(o.stringMap("names"));
			def.base = o.oneOf("base", "humanoid", BASES);
			def.category = o.oneOf("category", "monster", CATEGORIES);
			def.texture = Ids.texture(context, ctx.id(), "entity", id, o.str("texture", null));
			def.width = o.number("width", 0.6, 0.1, 8);
			def.height = o.number("height", 1.8, 0.1, 8);
			def.scale = o.number("scale", 1.0, 0.1, 8);
			def.fireImmune = o.bool("fire_immune", false);
			def.experience = o.integer("experience", def.category.equals("monster") ? 5 : 1, 0, 1000);
			parseAttributes(context, o, def);
			parseGoals(context, o.table("goals"), def.goals, GOALS, "goals");
			parseGoals(context, o.table("targets"), def.targets, TARGETS, "targets");
			LuaValue drops = o.raw("drops");
			if (!drops.isnil()) {
				if (!drops.istable()) {
					throw o.error("drops", "must be a list of drop entries");
				}
				def.drops.addAll(BlocksApi.parseDropList(context + ".drops", drops.checktable()));
			}
			LuaOpts egg = o.sub("spawn_egg");
			if (egg != null) {
				def.eggPrimary = egg.integer("primary", 0x44AA44, 0, 0xFFFFFF);
				def.eggSecondary = egg.integer("secondary", 0x225522, 0, 0xFFFFFF);
				egg.warnUnknown(ctx.runtime().logger(), ctx.id());
			}
			def.onSpawn = ItemsApi.callback(ctx, o, "on_spawn", id);
			def.onTick = ItemsApi.callback(ctx, o, "on_tick", id);
			def.onDeath = ItemsApi.callback(ctx, o, "on_death", id);
			def.onHurt = ItemsApi.callback(ctx, o, "on_hurt", id);
			def.onInteract = ItemsApi.callback(ctx, o, "on_interact", id);
			o.warnUnknown(ctx.runtime().logger(), ctx.id());
			if (ctx.runtime().content.entities.containsKey(def.fullId())) {
				throw new LuaError(context + ": entity '" + def.fullId() + "' is already registered");
			}
			ctx.runtime().content.entities.put(def.fullId(), def);
			ctx.runtime().sink().registerEntity(def);
			return LuaValue.valueOf(def.fullId());
		}));
		return t;
	}

	private static void parseAttributes(String context, LuaOpts o, EntityDef def) {
		LuaOpts at = o.sub("attributes");
		def.attributes.put("max_health", 20.0);
		def.attributes.put("movement_speed", 0.25);
		if (at == null) {
			return;
		}
		for (String name : ATTRIBUTES) {
			if (at.has(name)) {
				def.attributes.put(name, at.number(name, 0, 0, 1024));
			}
		}
		LuaTable raw = o.table("attributes");
		LuaValue k = LuaValue.NIL;
		while (true) {
			org.luaj.vm2.Varargs n = raw.next(k);
			if ((k = n.arg1()).isnil()) {
				break;
			}
			if (!ATTRIBUTES.contains(k.tojstring())) {
				throw new LuaError(context + ": unknown attribute '" + k.tojstring() + "' (known: " + String.join(", ", ATTRIBUTES) + ")");
			}
		}
	}

	private static void parseGoals(String context, LuaTable list, List<EntityDef.Goal> out, List<String> known, String field) {
		if (list == null) {
			return;
		}
		for (int i = 1; i <= list.length(); i++) {
			LuaValue entry = list.get(i);
			String where = context + "." + field + "[" + i + "]";
			String type;
			Map<String, Object> params;
			int priority = i - 1;
			if (entry.type() == LuaValue.TSTRING) {
				type = entry.tojstring();
				params = new LinkedHashMap<>();
			} else if (entry.istable()) {
				LuaTable e = entry.checktable();
				LuaValue tv = e.get(1).isnil() ? e.get("type") : e.get(1);
				if (tv.type() != LuaValue.TSTRING) {
					throw new LuaError(where + ": first element (or 'type') must be a goal name string");
				}
				type = tv.tojstring();
				params = LuaApi.toMap(e);
				params.remove("type");
				Object p = params.remove("priority");
				if (p instanceof Number) {
					priority = ((Number) p).intValue();
				}
			} else {
				throw new LuaError(where + ": must be a goal name or a table like {\"melee_attack\", speed = 1.2}");
			}
			if (!known.contains(type)) {
				throw new LuaError(where + ": unknown " + field.substring(0, field.length() - 1) + " '" + type + "' (known: " + String.join(", ", known) + ")");
			}
			out.add(new EntityDef.Goal(type, priority, params));
		}
	}
}
