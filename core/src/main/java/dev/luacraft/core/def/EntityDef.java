package dev.luacraft.core.def;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luacraft.core.runtime.LuaCallback;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class EntityDef {
	/** An AI goal or target selector, e.g. {@code {"melee_attack", speed = 1.2}}. */
	public static final class Goal {
		public final String type;
		public final int priority;
		public final Map<String, Object> params;

		public Goal(String type, int priority, Map<String, Object> params) {
			this.type = type;
			this.priority = priority;
			this.params = params;
		}

		public double num(String key, double def) {
			Object v = params.get(key);
			return v instanceof Number ? ((Number) v).doubleValue() : def;
		}

		public String str(String key, String def) {
			Object v = params.get(key);
			return v instanceof String ? (String) v : def;
		}

		public boolean bool(String key, boolean def) {
			Object v = params.get(key);
			return v instanceof Boolean ? (Boolean) v : def;
		}
	}

	public String modId;
	public String id;
	public String name;
	public final Map<String, String> names = new LinkedHashMap<>();
	/** Vanilla mob model/renderer to reuse: humanoid, pig, cow, chicken, spider. */
	public String base = "humanoid";
	/** monster, creature, ambient */
	public String category = "monster";
	public String texture;
	public double width = 0.6;
	public double height = 1.8;
	public double scale = 1.0;
	public boolean fireImmune;
	public int experience = 5;
	/** Attribute name (max_health, movement_speed, attack_damage, follow_range, armor, knockback_resistance) to value. */
	public final Map<String, Double> attributes = new LinkedHashMap<>();
	public final List<Goal> goals = new ArrayList<>();
	public final List<Goal> targets = new ArrayList<>();
	public final List<Drop> drops = new ArrayList<>();
	/** Spawn egg colours (RGB ints) or {@code null} for no egg. */
	public Integer eggPrimary;
	public Integer eggSecondary;

	public LuaCallback onSpawn;
	public LuaCallback onTick;
	public LuaCallback onDeath;
	public LuaCallback onHurt;
	public LuaCallback onInteract;

	public String fullId() {
		return modId + ":" + id;
	}

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("type", "entity");
		o.addProperty("id", fullId());
		o.addProperty("name", name);
		o.addProperty("base", base);
		o.addProperty("category", category);
		o.addProperty("texture", texture);
		o.addProperty("width", width);
		o.addProperty("height", height);
		o.addProperty("scale", scale);
		o.addProperty("fire_immune", fireImmune);
		o.addProperty("experience", experience);
		JsonObject at = new JsonObject();
		attributes.forEach(at::addProperty);
		o.add("attributes", at);
		o.add("goals", goalsJson(goals));
		o.add("targets", goalsJson(targets));
		JsonArray d = new JsonArray();
		drops.forEach(x -> d.add(x.toJson()));
		o.add("drops", d);
		if (eggPrimary != null) {
			JsonObject egg = new JsonObject();
			egg.addProperty("primary", eggPrimary);
			egg.addProperty("secondary", eggSecondary);
			o.add("spawn_egg", egg);
		}
		JsonArray cb = new JsonArray();
		if (onSpawn != null) cb.add("on_spawn");
		if (onTick != null) cb.add("on_tick");
		if (onDeath != null) cb.add("on_death");
		if (onHurt != null) cb.add("on_hurt");
		if (onInteract != null) cb.add("on_interact");
		o.add("callbacks", cb);
		return o;
	}

	private static JsonArray goalsJson(List<Goal> list) {
		JsonArray a = new JsonArray();
		for (Goal g : list) {
			JsonObject j = new JsonObject();
			j.addProperty("type", g.type);
			j.addProperty("priority", g.priority);
			g.params.forEach((k, v) -> {
				if (v instanceof Number) j.addProperty(k, (Number) v);
				else if (v instanceof Boolean) j.addProperty(k, (Boolean) v);
				else j.addProperty(k, String.valueOf(v));
			});
			a.add(j);
		}
		return a;
	}
}
