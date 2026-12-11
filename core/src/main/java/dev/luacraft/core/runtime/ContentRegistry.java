package dev.luacraft.core.runtime;

import com.google.gson.JsonObject;
import dev.luacraft.core.def.BlockDef;
import dev.luacraft.core.def.CommandDef;
import dev.luacraft.core.def.EntityDef;
import dev.luacraft.core.def.ItemDef;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Everything Lua mods have declared; also the input of the resource/data pack generator. */
public final class ContentRegistry {
	public static final class RecipeDef {
		public final String modId;
		public final String id;
		public final JsonObject json;

		public RecipeDef(String modId, String id, JsonObject json) {
			this.modId = modId;
			this.id = id;
			this.json = json;
		}
	}

	public final Map<String, ItemDef> items = new LinkedHashMap<>();
	public final Map<String, BlockDef> blocks = new LinkedHashMap<>();
	public final Map<String, EntityDef> entities = new LinkedHashMap<>();
	public final Map<String, CommandDef> commands = new LinkedHashMap<>();
	public final List<RecipeDef> recipes = new ArrayList<>();

	public boolean hasItem(String fullId) {
		return items.containsKey(fullId);
	}

	public boolean hasBlock(String fullId) {
		return blocks.containsKey(fullId);
	}

	public boolean hasEntity(String fullId) {
		return entities.containsKey(fullId);
	}

	/** Machine-readable dump of everything declared (used by {@code luacraft validate --json}). */
	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		com.google.gson.JsonArray items = new com.google.gson.JsonArray();
		this.items.values().forEach(i -> items.add(i.toJson()));
		com.google.gson.JsonArray blocks = new com.google.gson.JsonArray();
		this.blocks.values().forEach(b -> blocks.add(b.toJson()));
		com.google.gson.JsonArray entities = new com.google.gson.JsonArray();
		this.entities.values().forEach(e -> entities.add(e.toJson()));
		com.google.gson.JsonArray commands = new com.google.gson.JsonArray();
		this.commands.values().forEach(c -> commands.add(c.toJson()));
		com.google.gson.JsonArray recipes = new com.google.gson.JsonArray();
		for (RecipeDef r : this.recipes) {
			JsonObject j = new JsonObject();
			j.addProperty("id", r.modId + ":" + r.id);
			j.add("recipe", r.json);
			recipes.add(j);
		}
		o.add("items", items);
		o.add("blocks", blocks);
		o.add("entities", entities);
		o.add("commands", commands);
		o.add("recipes", recipes);
		return o;
	}
}
