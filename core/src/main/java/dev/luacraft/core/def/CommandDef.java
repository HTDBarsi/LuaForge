package dev.luacraft.core.def;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luacraft.core.runtime.LuaCallback;

import java.util.ArrayList;
import java.util.List;

public final class CommandDef {
	public static final class Arg {
		public final String name;
		/** int, number, string (one word), text (greedy), bool, player */
		public final String type;
		public final boolean optional;
		public final Double min;
		public final Double max;

		public Arg(String name, String type, boolean optional, Double min, Double max) {
			this.name = name;
			this.type = type;
			this.optional = optional;
			this.min = min;
			this.max = max;
		}
	}

	public String modId;
	public String name;
	public String description = "";
	/** Vanilla permission level 0 (everyone) .. 4 (owner). */
	public int permissionLevel = 0;
	public final List<Arg> args = new ArrayList<>();
	public LuaCallback run;

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("type", "command");
		o.addProperty("name", name);
		o.addProperty("mod", modId);
		o.addProperty("description", description);
		o.addProperty("permission_level", permissionLevel);
		JsonArray a = new JsonArray();
		for (Arg arg : args) {
			JsonObject j = new JsonObject();
			j.addProperty("name", arg.name);
			j.addProperty("type", arg.type);
			j.addProperty("optional", arg.optional);
			a.add(j);
		}
		o.add("args", a);
		return o;
	}
}
