package dev.luacraft.core.def;

import com.google.gson.JsonObject;

/** One entry of a loot drop list. */
public final class Drop {
	public final String item;
	public final int min;
	public final int max;
	/** Probability 0..1. */
	public final double chance;

	public Drop(String item, int min, int max, double chance) {
		this.item = item;
		this.min = min;
		this.max = max;
		this.chance = chance;
	}

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("item", item);
		o.addProperty("min", min);
		o.addProperty("max", max);
		o.addProperty("chance", chance);
		return o;
	}
}
