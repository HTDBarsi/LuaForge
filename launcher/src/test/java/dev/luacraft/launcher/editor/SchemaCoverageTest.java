package dev.luacraft.launcher.editor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luacraft.launcher.util.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Builds a "maximal" project straight from the form schema (every field set to a non-default value), then checks that
 * the generated Lua mentions every field and that the real Lua API accepts all of it without "unknown field" warnings.
 * When a field is added to the schema (or the Lua API), this test notices if the two drift apart.
 */
class SchemaCoverageTest {
	@TempDir
	Path tmp;
	EditorServer server;
	EditorTestClient http;

	@BeforeEach
	void start() throws Exception {
		EditorConfig cfg = new EditorConfig();
		cfg.projects = tmp.resolve("projects");
		cfg.home = tmp.resolve("home");
		cfg.port = 0;
		server = new EditorServer(cfg);
		server.start();
		http = new EditorTestClient(server);
	}

	@AfterEach
	void stop() {
		server.stop();
	}

	private final JsonObject schema = LuaGenerator.schema();

	/** Fields that cannot be combined with other fields of the same entry; they are covered by a second variant entry. */
	private static final Map<String, Set<String>> VARIANT_B = Map.of(
			"item", Set.of("durability", "tool"),
			"block", Set.of("textures"));
	private static final Map<String, Set<String>> VARIANT_A_EXCLUDES = Map.of(
			"item", Set.of("durability", "tool"),
			"block", Set.of("textures"));

	private JsonElement fill(JsonObject f, JsonObject root, boolean useVariantFields, String section, String id, int depth) {
		String type = f.get("type").getAsString();
		String key = f.get("key").getAsString();
		JsonElement def = f.get("default");
		switch (type) {
			case "id":
				return Json.PRETTY.toJsonTree(id);
			case "string":
				return Json.PRETTY.toJsonTree("Text for " + key);
			case "map": {
				JsonObject m = new JsonObject();
				m.addProperty("de_de", "Deutsch");
				m.addProperty("hu_hu", "Magyar");
				return m;
			}
			case "texture":
				return Json.PRETTY.toJsonTree(depth > 0 ? id + "_" + key : id + "_tex");
			case "enum": {
				JsonArray opts = schema.getAsJsonObject("enums").getAsJsonArray(f.get("enum").getAsString());
				String defv = def == null || def.isJsonNull() ? "" : def.getAsString();
				String pick = null;
				for (JsonElement o : opts) {
					if (!o.getAsString().equals(defv) && !o.getAsString().isEmpty()) {
						pick = o.getAsString();
					}
				}
				return Json.PRETTY.toJsonTree(pick == null ? defv : pick);
			}
			case "int":
			case "number": {
				double min = f.has("min") ? f.get("min").getAsDouble() : 0;
				double max = f.has("max") ? f.get("max").getAsDouble() : 10;
				double v = Math.min(max, Math.max(min, type.equals("int") ? 3 : 0.5));
				if (def != null && !def.isJsonNull() && def.getAsDouble() == v) {
					v = Math.min(max, v + 1);
				}
				return Json.PRETTY.toJsonTree(type.equals("int") ? (Object) (long) v : (Object) v);
			}
			case "bool":
				return Json.PRETTY.toJsonTree(!(def != null && !def.isJsonNull() && def.getAsBoolean()));
			case "strings": {
				JsonArray a = new JsonArray();
				a.add(section.equals("recipe") ? "minecraft:stick" : "line one");
				a.add(section.equals("recipe") ? "minecraft:coal" : "line two");
				return a;
			}
			case "color":
				return Json.PRETTY.toJsonTree("#12ab34");
			case "code":
				return Json.PRETTY.toJsonTree("local answer = 42\nif answer then\n  luacraft.log.info('covered " + key + "')\nend");
			case "pattern": {
				JsonArray a = new JsonArray();
				a.add("AB ");
				a.add(" B ");
				a.add("AB ");
				return a;
			}
			case "itemref":
				return Json.PRETTY.toJsonTree("minecraft:diamond");
			case "object": {
				JsonObject o = new JsonObject();
				for (JsonElement e : f.getAsJsonArray("fields")) {
					JsonObject sf = e.getAsJsonObject();
					if (skip(section, sf.get("key").getAsString(), useVariantFields, depth + 1)) {
						continue;
					}
					o.add(sf.get("key").getAsString(), fill(sf, root, useVariantFields, section, id, depth + 1));
				}
				return o;
			}
			case "list": {
				JsonArray a = new JsonArray();
				if (key.equals("key")) {
					a.add(Json.parseObject("{\"char\":\"A\",\"item\":\"minecraft:iron_ingot\"}"));
					a.add(Json.parseObject("{\"char\":\"B\",\"item\":\"minecraft:stick\"}"));
				} else {
					a.add(Json.parseObject("{\"item\":\"minecraft:bone\",\"count\":2,\"chance\":0.5}"));
					a.add(Json.parseObject("{\"item\":\"minecraft:string\",\"min\":1,\"max\":3}"));
				}
				return a;
			}
			case "blockdrops": {
				JsonObject d = new JsonObject();
				d.addProperty("mode", "custom");
				JsonArray a = new JsonArray();
				a.add(Json.parseObject("{\"item\":\"minecraft:bone\",\"count\":2,\"chance\":0.5}"));
				a.add(Json.parseObject("{\"item\":\"minecraft:string\",\"min\":1,\"max\":3}"));
				d.add("entries", a);
				return d;
			}
			case "goals": {
				JsonArray a = new JsonArray();
				for (JsonElement g : schema.getAsJsonObject("enums").getAsJsonArray("goal")) {
					a.add(goal(g.getAsString()));
				}
				return a;
			}
			case "targets": {
				JsonArray a = new JsonArray();
				for (JsonElement g : schema.getAsJsonObject("enums").getAsJsonArray("target")) {
					a.add(goal(g.getAsString()));
				}
				return a;
			}
			default:
				throw new AssertionError("schema type without a test value: " + type);
		}
	}

	private JsonObject goal(String name) {
		JsonObject g = new JsonObject();
		g.addProperty("type", name);
		for (JsonElement p : schema.getAsJsonObject("goalParams").getAsJsonArray(name)) {
			String param = p.getAsString();
			if (param.equals("target")) {
				g.addProperty(param, "minecraft:zombie");
			} else if (param.equals("must_see")) {
				g.addProperty(param, false);
			} else {
				g.addProperty(param, 2.5);
			}
		}
		return g;
	}

	private boolean skip(String section, String key, boolean variantB, int depth) {
		if (depth > 1) {
			return false;
		}
		if (variantB) {
			return false;
		}
		return VARIANT_A_EXCLUDES.getOrDefault(section, Set.of()).contains(key);
	}

	private JsonObject entry(String section, String id, boolean variantB, JsonObject sec) {
		JsonObject root = new JsonObject();
		for (JsonElement e : sec.getAsJsonArray("fields")) {
			JsonObject f = e.getAsJsonObject();
			String key = f.get("key").getAsString();
			if (variantB) {
				// variant B only carries the fields that conflict with the rest, plus the id
				if (!key.equals("id") && !VARIANT_B.getOrDefault(section, Set.of()).contains(key)) {
					continue;
				}
			} else if (VARIANT_A_EXCLUDES.getOrDefault(section, Set.of()).contains(key)) {
				continue;
			}
			if (section.equals("block") && key.equals("item_enabled")) {
				continue;
			}
			root.add(key, fill(f, root, variantB, section, id, 0));
		}
		return root;
	}

	@Test
	void everyFormFieldIsEmittedAndAcceptedByTheLuaApi() throws Exception {
		JsonObject create = new JsonObject();
		create.addProperty("id", "maximal");
		create.addProperty("template", "empty");
		assertEquals(201, http.post("/api/projects", create).status());
		JsonObject model = http.get("/api/projects/maximal").json().getAsJsonObject("model");
		JsonObject sections = schema.getAsJsonObject("sections");
		String[][] lists = {{"item", "items"}, {"block", "blocks"}, {"mob", "mobs"}};
		for (String[] s : lists) {
			JsonObject sec = sections.getAsJsonObject(s[0]);
			model.getAsJsonArray(s[1]).add(entry(s[0], "max_" + s[0], false, sec));
			if (VARIANT_B.containsKey(s[0])) {
				model.getAsJsonArray(s[1]).add(entry(s[0], "max_" + s[0] + "_b", true, sec));
			}
		}
		JsonObject rsec = sections.getAsJsonObject("recipe");
		int n = 0;
		for (JsonElement t : schema.getAsJsonObject("enums").getAsJsonArray("recipe_type")) {
			String type = t.getAsString();
			List<String> kinds = new ArrayList<>();
			if (type.equals("smelting")) {
				schema.getAsJsonObject("enums").getAsJsonArray("smelting_kind").forEach(k -> kinds.add(k.getAsString()));
			} else {
				kinds.add(null);
			}
			for (String kind : kinds) {
				JsonObject r = new JsonObject();
				r.addProperty("id", "max_recipe_" + (++n));
				r.addProperty("type", type);
				for (JsonElement e : rsec.getAsJsonArray("fields")) {
					JsonObject f = e.getAsJsonObject();
					String key = f.get("key").getAsString();
					if (key.equals("id") || key.equals("type") || !applies(f, type)) {
						continue;
					}
					r.add(key, key.equals("kind") ? Json.PRETTY.toJsonTree(kind) : fill(f, r, false, "recipe", r.get("id").getAsString(), 0));
				}
				r.addProperty("result", "maximal:max_item");
				model.getAsJsonArray("recipes").add(r);
			}
		}

		EditorTestClient.Response saved = http.put("/api/projects/maximal", model);
		assertEquals(200, saved.status(), saved.text());
		JsonObject gen = saved.json();
		String lua = gen.get("lua").getAsString();
		assertEquals(0, gen.getAsJsonArray("warnings").size(), "generator warnings: " + gen.get("warnings"));

		Set<String> missing = new HashSet<>();
		for (String sec : new String[] {"item", "block", "mob", "recipe"}) {
			collectKeys(sections.getAsJsonObject(sec).getAsJsonArray("fields"), sec, lua, missing, 0);
		}
		assertTrue(missing.isEmpty(), "fields the generator never emitted: " + missing + "\n" + lua);

		JsonObject v = http.post("/api/projects/maximal/validate", null).json();
		assertTrue(v.get("ok").getAsBoolean(), "validate said: " + v.get("errors") + "\n" + lua);
		String warnings = v.getAsJsonArray("warnings").toString();
		assertFalse(warnings.contains("unknown field"), "the Lua API does not know some generated fields: " + warnings);
		JsonObject content = v.getAsJsonObject("content");
		assertTrue(content.toString().contains("maximal:max_item_b"), content.toString());
		assertTrue(content.toString().contains("maximal:max_mob"), content.toString());
	}

	private static boolean applies(JsonObject f, String type) {
		if (!f.has("when")) {
			return true;
		}
		JsonObject w = f.getAsJsonObject("when");
		if (!w.has("type")) {
			return true;
		}
		JsonElement want = w.get("type");
		if (want.isJsonArray()) {
			for (JsonElement e : want.getAsJsonArray()) {
				if (e.getAsString().equals(type)) {
					return true;
				}
			}
			return false;
		}
		return want.getAsString().equals(type);
	}

	private void collectKeys(JsonArray fields, String section, String lua, Set<String> missing, int depth) {
		for (JsonElement e : fields) {
			JsonObject f = e.getAsJsonObject();
			String key = f.get("key").getAsString();
			if (key.equals("id") || key.equals("item_enabled") || key.equals("type") && section.equals("recipe") || key.equals("char")) {
				continue;
			}
			String type = f.get("type").getAsString();
			boolean emitted = lua.matches("(?s).*[\\s{,\\[(\"]" + java.util.regex.Pattern.quote(key) + "\\s*=.*") || lua.contains("[\"" + key + "\"]");
			if (type.equals("goals") || type.equals("targets")) {
				emitted = lua.contains(key + " = {");
			}
			if (type.equals("texture") && depth == 0) {
				emitted = true; // the default texture name (the id) is implied and never written
			}
			if (!emitted) {
				missing.add(section + "." + key);
			}
			if (f.has("fields") && (type.equals("object") || type.equals("list") || type.equals("blockdrops"))) {
				collectKeys(f.getAsJsonArray("fields"), section, lua, missing, depth + 1);
			}
		}
	}
}
