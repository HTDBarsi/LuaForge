package dev.luacraft.core.def;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luacraft.core.runtime.LuaCallback;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class BlockDef {
	public String modId;
	public String id;
	public String name;
	public final Map<String, String> names = new LinkedHashMap<>();
	public double hardness = 1.5;
	public double resistance = 1.5;
	public int lightLevel;
	/** Sound group: stone, wood, grass, gravel, sand, glass, metal, wool, snow, bone, amethyst, ... */
	public String sounds = "stone";
	public boolean requiresTool;
	/** Tool kind that mines this fastest: pickaxe, axe, shovel, hoe or empty. */
	public String tool = "";
	/** Minimum tier when {@code requiresTool}: stone, iron, diamond or empty. */
	public String toolTier = "";
	public double friction = 0.6;
	public boolean noCollision;
	/** True for see-through blocks (glass, leaves): do not cull neighbouring faces. */
	public boolean transparent;
	/** solid, cutout, translucent */
	public String render = "solid";
	/** cube or cross */
	public String model = "cube";
	/** face key (all, top, bottom, side, end, north, south, east, west) to texture reference. */
	public final Map<String, String> textures = new LinkedHashMap<>();
	/** self, none or custom */
	public String dropMode = "self";
	public final List<Drop> drops = new ArrayList<>();
	/** Whether the block gets an item. */
	public ItemDef item;

	public LuaCallback onUse;
	public LuaCallback onStepOn;
	public LuaCallback onPlaced;
	public LuaCallback onBroken;

	public String fullId() {
		return modId + ":" + id;
	}

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("type", "block");
		o.addProperty("id", fullId());
		o.addProperty("name", name);
		o.addProperty("hardness", hardness);
		o.addProperty("resistance", resistance);
		o.addProperty("light_level", lightLevel);
		o.addProperty("sounds", sounds);
		o.addProperty("requires_tool", requiresTool);
		o.addProperty("tool", tool);
		o.addProperty("tool_tier", toolTier);
		o.addProperty("friction", friction);
		o.addProperty("no_collision", noCollision);
		o.addProperty("transparent", transparent);
		o.addProperty("render", render);
		o.addProperty("model", model);
		JsonObject tx = new JsonObject();
		textures.forEach(tx::addProperty);
		o.add("textures", tx);
		o.addProperty("drops", dropMode);
		JsonArray d = new JsonArray();
		drops.forEach(x -> d.add(x.toJson()));
		o.add("drop_list", d);
		o.addProperty("has_item", item != null);
		JsonArray cb = new JsonArray();
		if (onUse != null) cb.add("on_use");
		if (onStepOn != null) cb.add("on_step_on");
		if (onPlaced != null) cb.add("on_placed");
		if (onBroken != null) cb.add("on_broken");
		o.add("callbacks", cb);
		return o;
	}
}
