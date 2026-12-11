package dev.luacraft.core.def;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luacraft.core.runtime.LuaCallback;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ItemDef {
	public static final class Food {
		public int nutrition = 4;
		public double saturation = 0.3;
		public boolean alwaysEdible;
	}

	public static final class Tool {
		/** sword, pickaxe, axe, shovel, hoe */
		public String kind;
		/** wood, stone, iron, gold, diamond, netherite */
		public String tier = "iron";
		public Double attackDamage;
		public Double attackSpeed;
	}

	public String modId;
	/** Path part of the id (without namespace). */
	public String id;
	public String name;
	/** Language code (e.g. {@code hu_hu}) to translated name. */
	public final Map<String, String> names = new LinkedHashMap<>();
	public int maxStackSize = 64;
	public int durability;
	public String rarity = "common";
	public boolean fireproof;
	public boolean glint;
	public Food food;
	public Tool tool;
	/** Texture reference, resolved to {@code namespace:path} (without .png). */
	public String texture;
	/** {@code generated} or {@code handheld} item model parent. */
	public String model = "generated";
	public final List<String> tooltip = new ArrayList<>();
	/** True for the implicit item of a block; its model/lang are produced by the block. */
	public boolean blockItem;
	/** Vanilla creative tab id (path), {@code auto} (chosen from the item kind) or {@code none}. */
	public String creativeTab = "auto";

	public LuaCallback onUse;
	public LuaCallback onUseOnBlock;
	public LuaCallback onHitEntity;

	public String fullId() {
		return modId + ":" + id;
	}

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("type", "item");
		o.addProperty("id", fullId());
		o.addProperty("name", name);
		o.addProperty("max_stack_size", maxStackSize);
		o.addProperty("durability", durability);
		o.addProperty("rarity", rarity);
		o.addProperty("fireproof", fireproof);
		o.addProperty("glint", glint);
		o.addProperty("texture", texture);
		o.addProperty("model", model);
		o.addProperty("creative_tab", creativeTab);
		if (food != null) {
			JsonObject f = new JsonObject();
			f.addProperty("nutrition", food.nutrition);
			f.addProperty("saturation", food.saturation);
			f.addProperty("always_edible", food.alwaysEdible);
			o.add("food", f);
		}
		if (tool != null) {
			JsonObject t = new JsonObject();
			t.addProperty("kind", tool.kind);
			t.addProperty("tier", tool.tier);
			if (tool.attackDamage != null) {
				t.addProperty("attack_damage", tool.attackDamage);
			}
			if (tool.attackSpeed != null) {
				t.addProperty("attack_speed", tool.attackSpeed);
			}
			o.add("tool", t);
		}
		JsonArray tt = new JsonArray();
		tooltip.forEach(tt::add);
		o.add("tooltip", tt);
		JsonArray cb = new JsonArray();
		if (onUse != null) cb.add("on_use");
		if (onUseOnBlock != null) cb.add("on_use_on_block");
		if (onHitEntity != null) cb.add("on_hit_entity");
		o.add("callbacks", cb);
		return o;
	}
}
