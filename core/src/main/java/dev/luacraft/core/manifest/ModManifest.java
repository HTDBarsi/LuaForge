package dev.luacraft.core.manifest;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.luacraft.core.LuaCraft;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Parsed and validated {@code mod.json}. Format (all fields except {@code id}, {@code version} and
 * {@code entrypoints.main} optional):
 *
 * <pre>
 * {
 *   "schema": 1,
 *   "id": "ruby_mod",                       // [a-z][a-z0-9_]{1,63}
 *   "version": "1.0.0",
 *   "name": "Ruby Mod",
 *   "description": "...", "authors": ["me"], "license": "MIT", "homepage": "...",
 *   "luacraft": ">=0.1",                    // LuaCraft API version range
 *   "minecraft": "1.21.11",                 // version range
 *   "entrypoints": { "main": "scripts/main.lua", "client": "scripts/client.lua", "server": "scripts/server.lua" },
 *   "dependencies": { "other_mod": ">=1.0" },
 *   "optional_dependencies": { "extra": "*" }
 * }
 * </pre>
 */
public final class ModManifest {
	public static final Pattern ID = Pattern.compile("[a-z][a-z0-9_]{1,63}");
	private static final List<String> RESERVED_IDS = List.of("minecraft", "luacraft", "java", "mojang", "lua");

	public final int schema;
	public final String id;
	public final String version;
	public final String name;
	public final String description;
	public final List<String> authors;
	public final String license;
	public final String homepage;
	public final VersionRange luacraft;
	public final VersionRange minecraft;
	/** entrypoint name ({@code main}, {@code client}, {@code server}) to relative script paths. */
	public final Map<String, List<String>> entrypoints;
	public final Map<String, VersionRange> dependencies;
	public final Map<String, VersionRange> optionalDependencies;
	public final JsonObject raw;

	private ModManifest(JsonObject raw, int schema, String id, String version, String name, String description,
						List<String> authors, String license, String homepage, VersionRange luacraft, VersionRange minecraft,
						Map<String, List<String>> entrypoints, Map<String, VersionRange> deps, Map<String, VersionRange> optDeps) {
		this.raw = raw;
		this.schema = schema;
		this.id = id;
		this.version = version;
		this.name = name;
		this.description = description;
		this.authors = authors;
		this.license = license;
		this.homepage = homepage;
		this.luacraft = luacraft;
		this.minecraft = minecraft;
		this.entrypoints = entrypoints;
		this.dependencies = deps;
		this.optionalDependencies = optDeps;
	}

	/** @param location human-readable origin of the manifest, used in error messages */
	public static ModManifest parse(String json, String location) throws ManifestException {
		JsonObject o;
		try {
			JsonElement el = JsonParser.parseString(json);
			if (!el.isJsonObject()) {
				throw new ManifestException(location + ": mod.json must be a JSON object");
			}
			o = el.getAsJsonObject();
		} catch (JsonParseException e) {
			throw new ManifestException(location + ": mod.json is not valid JSON: " + e.getMessage(), e);
		}
		String where = location + ": mod.json";
		int schema = o.has("schema") ? intField(o, "schema", where) : 1;
		if (schema != 1) {
			throw new ManifestException(where + ": unsupported schema " + schema + " (this LuaCraft understands schema 1)");
		}
		String id = requireString(o, "id", where);
		if (!ID.matcher(id).matches()) {
			throw new ManifestException(where + ": field 'id' must match [a-z][a-z0-9_]{1,63}, got '" + id + "'");
		}
		if (RESERVED_IDS.contains(id)) {
			throw new ManifestException(where + ": mod id '" + id + "' is reserved");
		}
		String version = requireString(o, "version", where);
		if (!version.matches("\\d+(\\.\\d+)*([-+][0-9A-Za-z.\\-]+)?")) {
			throw new ManifestException(where + ": field 'version' must look like 1.2.3, got '" + version + "'");
		}
		String name = optString(o, "name", id, where);
		String description = optString(o, "description", "", where);
		String license = optString(o, "license", "", where);
		String homepage = optString(o, "homepage", "", where);
		List<String> authors = new ArrayList<>();
		if (o.has("authors")) {
			if (!o.get("authors").isJsonArray()) {
				throw new ManifestException(where + ": field 'authors' must be an array of strings");
			}
			for (JsonElement a : o.getAsJsonArray("authors")) {
				authors.add(a.getAsString());
			}
		}
		VersionRange luacraft = VersionRange.parse(optString(o, "luacraft", "*", where));
		VersionRange minecraft = VersionRange.parse(optString(o, "minecraft", "*", where));

		Map<String, List<String>> entrypoints = new LinkedHashMap<>();
		if (!o.has("entrypoints") || !o.get("entrypoints").isJsonObject()) {
			throw new ManifestException(where + ": missing object field 'entrypoints' (needs at least \"main\")");
		}
		for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("entrypoints").entrySet()) {
			if (!List.of("main", "client", "server").contains(e.getKey())) {
				throw new ManifestException(where + ": unknown entrypoint '" + e.getKey() + "' (allowed: main, client, server)");
			}
			List<String> scripts = new ArrayList<>();
			JsonElement v = e.getValue();
			if (v.isJsonPrimitive()) {
				scripts.add(v.getAsString());
			} else if (v.isJsonArray()) {
				for (JsonElement s : v.getAsJsonArray()) {
					scripts.add(s.getAsString());
				}
			} else {
				throw new ManifestException(where + ": entrypoint '" + e.getKey() + "' must be a path or an array of paths");
			}
			for (String s : scripts) {
				if (!ModPaths.isSafe(s) || !s.endsWith(".lua")) {
					throw new ManifestException(where + ": entrypoint path '" + s + "' must be a relative .lua path inside the mod");
				}
			}
			entrypoints.put(e.getKey(), Collections.unmodifiableList(scripts));
		}
		if (!entrypoints.containsKey("main")) {
			throw new ManifestException(where + ": entrypoints.main is required");
		}
		Map<String, VersionRange> deps = ranges(o, "dependencies", where);
		Map<String, VersionRange> opt = ranges(o, "optional_dependencies", where);
		return new ModManifest(o, schema, id, version, name, description, Collections.unmodifiableList(authors), license, homepage,
				luacraft, minecraft, Collections.unmodifiableMap(entrypoints), deps, opt);
	}

	/** Checks the API / game version constraints against the running framework. */
	public void checkCompatibility(String apiVersion, String minecraftVersion, String location) throws ManifestException {
		if (!luacraft.matches(apiVersion)) {
			throw new ManifestException(location + ": mod '" + id + "' needs LuaCraft API " + luacraft + " but this is " + apiVersion);
		}
		if (!minecraft.matches(minecraftVersion)) {
			throw new ManifestException(location + ": mod '" + id + "' targets Minecraft " + minecraft + " but this is " + minecraftVersion);
		}
	}

	public void checkCompatibility(String location) throws ManifestException {
		checkCompatibility(LuaCraft.API_VERSION, LuaCraft.MINECRAFT_VERSION, location);
	}

	private static Map<String, VersionRange> ranges(JsonObject o, String field, String where) throws ManifestException {
		Map<String, VersionRange> out = new LinkedHashMap<>();
		if (o.has(field)) {
			if (!o.get(field).isJsonObject()) {
				throw new ManifestException(where + ": field '" + field + "' must be an object of modId -> version range");
			}
			for (Map.Entry<String, JsonElement> e : o.getAsJsonObject(field).entrySet()) {
				out.put(e.getKey(), VersionRange.parse(e.getValue().getAsString()));
			}
		}
		return Collections.unmodifiableMap(out);
	}

	private static String requireString(JsonObject o, String key, String where) throws ManifestException {
		if (!o.has(key) || !o.get(key).isJsonPrimitive() || !o.get(key).getAsJsonPrimitive().isString()) {
			throw new ManifestException(where + ": missing string field '" + key + "'");
		}
		return o.get(key).getAsString();
	}

	private static String optString(JsonObject o, String key, String def, String where) throws ManifestException {
		if (!o.has(key)) {
			return def;
		}
		if (!o.get(key).isJsonPrimitive() || !o.get(key).getAsJsonPrimitive().isString()) {
			throw new ManifestException(where + ": field '" + key + "' must be a string");
		}
		return o.get(key).getAsString();
	}

	private static int intField(JsonObject o, String key, String where) throws ManifestException {
		try {
			return o.get(key).getAsInt();
		} catch (RuntimeException e) {
			throw new ManifestException(where + ": field '" + key + "' must be an integer");
		}
	}

	public JsonObject toJson() {
		JsonObject out = new JsonObject();
		out.addProperty("id", id);
		out.addProperty("version", version);
		out.addProperty("name", name);
		out.addProperty("description", description);
		JsonArray a = new JsonArray();
		authors.forEach(a::add);
		out.add("authors", a);
		out.addProperty("license", license);
		return out;
	}
}
