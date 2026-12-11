package dev.luacraft.launcher.editor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luacraft.core.LuaCraft;
import dev.luacraft.launcher.util.Json;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Projects live as ordinary mod folders under the projects directory ({@code mod.json}, {@code scripts/}, {@code assets/}),
 * plus {@code luacraft-project.json}, the form model the editor edits. The mod folder can be given to
 * {@code luacraft run} as it is.
 */
public final class ProjectStore {
	public static final Pattern MOD_ID = Pattern.compile("[a-z][a-z0-9_]{1,63}");
	private static final Pattern TEXTURE_NAME = Pattern.compile("[a-z0-9_]{1,64}");
	private static final List<String> RESERVED = List.of("minecraft", "luacraft", "java", "mojang", "lua");
	public static final String MODEL_FILE = "luacraft-project.json";
	public static final String GENERATED = "scripts/generated.lua";
	public static final String CUSTOM = "scripts/custom.lua";
	static final long MAX_TEXTURE_BYTES = 2L * 1024 * 1024;

	public static final class BadRequest extends RuntimeException {
		public BadRequest(String message) {
			super(message);
		}
	}

	public static final class NotFound extends RuntimeException {
		public NotFound(String message) {
			super(message);
		}
	}

	private final Path root;

	public ProjectStore(Path root) {
		this.root = root.toAbsolutePath().normalize();
	}

	public Path root() {
		return root;
	}

	public Path dir(String id) {
		if (id == null || !MOD_ID.matcher(id).matches()) {
			throw new BadRequest("invalid project id '" + id + "'");
		}
		return root.resolve(id);
	}

	private Path existing(String id) {
		Path d = dir(id);
		if (!Files.isRegularFile(d.resolve(MODEL_FILE))) {
			throw new NotFound("no such project: " + id);
		}
		return d;
	}

	public JsonArray list() throws IOException {
		JsonArray out = new JsonArray();
		if (!Files.isDirectory(root)) {
			return out;
		}
		List<Path> dirs = new ArrayList<>();
		try (Stream<Path> s = Files.list(root)) {
			s.filter(p -> Files.isRegularFile(p.resolve(MODEL_FILE))).sorted().forEach(dirs::add);
		}
		for (Path d : dirs) {
			try {
				JsonObject m = Json.parseObject(Files.readString(d.resolve(MODEL_FILE), StandardCharsets.UTF_8));
				JsonObject mod = m.has("mod") ? m.getAsJsonObject("mod") : new JsonObject();
				JsonObject o = new JsonObject();
				o.addProperty("id", d.getFileName().toString());
				o.addProperty("name", mod.has("name") ? mod.get("name").getAsString() : d.getFileName().toString());
				o.addProperty("version", mod.has("version") ? mod.get("version").getAsString() : "0.1.0");
				o.addProperty("path", d.toString());
				o.addProperty("items", size(m, "items"));
				o.addProperty("blocks", size(m, "blocks"));
				o.addProperty("mobs", size(m, "mobs"));
				out.add(o);
			} catch (RuntimeException e) {
				JsonObject o = new JsonObject();
				o.addProperty("id", d.getFileName().toString());
				o.addProperty("name", d.getFileName().toString());
				o.addProperty("error", "unreadable project file: " + e.getMessage());
				out.add(o);
			}
		}
		return out;
	}

	private static int size(JsonObject m, String key) {
		return m.has(key) && m.get(key).isJsonArray() ? m.getAsJsonArray(key).size() : 0;
	}

	public JsonObject create(String id, String name, String template) throws IOException {
		if (id == null || !MOD_ID.matcher(id).matches()) {
			throw new BadRequest("The mod id must be 2-64 characters: lowercase letters, digits and underscores, starting with a letter.");
		}
		if (RESERVED.contains(id)) {
			throw new BadRequest("'" + id + "' is a reserved id");
		}
		Path d = dir(id);
		if (Files.exists(d)) {
			throw new BadRequest("A project or folder named '" + id + "' already exists");
		}
		JsonObject model = new JsonObject();
		model.addProperty("schema", 1);
		JsonObject mod = new JsonObject();
		mod.addProperty("id", id);
		mod.addProperty("name", name == null || name.isBlank() ? titleCase(id) : name.trim());
		mod.addProperty("version", "0.1.0");
		mod.addProperty("description", "");
		mod.add("authors", new JsonArray());
		mod.addProperty("license", "");
		model.add("mod", mod);
		model.add("items", new JsonArray());
		model.add("blocks", new JsonArray());
		model.add("mobs", new JsonArray());
		model.add("recipes", new JsonArray());
		if ("starter".equals(template)) {
			starter(model);
		}
		Files.createDirectories(d.resolve("scripts"));
		saveModel(id, model);
		return model;
	}

	private static void starter(JsonObject model) {
		model.getAsJsonArray("items").add(Json.parseObject("{\"id\":\"ruby\",\"name\":\"Ruby\",\"rarity\":\"uncommon\",\"tooltip\":[\"A deep red gem.\"]}"));
		model.getAsJsonArray("blocks").add(Json.parseObject("{\"id\":\"ruby_ore\",\"name\":\"Ruby Ore\",\"hardness\":3,\"requires_tool\":true,\"tool\":\"pickaxe\","
				+ "\"tool_tier\":\"iron\",\"drops\":{\"mode\":\"custom\",\"entries\":[{\"item\":\"" + model.getAsJsonObject("mod").get("id").getAsString() + ":ruby\",\"min\":1,\"max\":2}]}}"));
		model.getAsJsonArray("mobs").add(Json.parseObject("{\"id\":\"stone_golem\",\"name\":\"Stone Golem\",\"base\":\"humanoid\",\"attributes\":{\"max_health\":40,\"attack_damage\":6},"
				+ "\"goals\":[{\"type\":\"float\"},{\"type\":\"melee_attack\",\"speed\":1.0},{\"type\":\"wander\",\"speed\":0.8},{\"type\":\"look_at_player\"},{\"type\":\"random_look\"}],"
				+ "\"targets\":[{\"type\":\"hurt_by\"},{\"type\":\"nearest\",\"target\":\"player\"}],\"spawn_egg\":{\"primary\":\"#7a7a7a\",\"secondary\":\"#3d6b3d\"}}"));
		model.getAsJsonArray("recipes").add(Json.parseObject("{\"id\":\"ruby_from_ore\",\"type\":\"smelting\",\"input\":\"" + model.getAsJsonObject("mod").get("id").getAsString()
				+ ":ruby_ore\",\"result\":\"" + model.getAsJsonObject("mod").get("id").getAsString() + ":ruby\",\"experience\":1}"));
	}

	public JsonObject load(String id) throws IOException {
		Path d = existing(id);
		JsonObject model = Json.parseObject(Files.readString(d.resolve(MODEL_FILE), StandardCharsets.UTF_8));
		for (String k : new String[] {"items", "blocks", "mobs", "recipes"}) {
			if (!model.has(k) || !model.get(k).isJsonArray()) {
				model.add(k, new JsonArray());
			}
		}
		return model;
	}

	/** Saves the model and regenerates {@code mod.json} and {@code scripts/generated.lua}. */
	public LuaGenerator.Result save(String id, JsonObject model) throws IOException {
		Path d = dir(id);
		JsonObject mod = model.has("mod") && model.get("mod").isJsonObject() ? model.getAsJsonObject("mod") : new JsonObject();
		mod.addProperty("id", id);
		model.add("mod", mod);
		String version = mod.has("version") ? mod.get("version").getAsString() : "0.1.0";
		if (!version.matches("\\d+(\\.\\d+)*([-+][0-9A-Za-z.\\-]+)?")) {
			throw new BadRequest("The version must look like 1.2.3");
		}
		Files.createDirectories(d.resolve("scripts"));
		write(d.resolve(MODEL_FILE), Json.PRETTY.toJson(model));
		LuaGenerator.Result gen = LuaGenerator.generate(model);
		write(d.resolve(GENERATED), gen.lua);
		if (!Files.exists(d.resolve(CUSTOM))) {
			write(d.resolve(CUSTOM), "-- Your own Lua code. It runs after the generated code (scripts/generated.lua).\n"
					+ "-- Example:\n"
					+ "--   luacraft.events.on(\"player_join\", function(e) e.player:send_message(\"Hello!\") end)\n");
		}
		write(d.resolve("mod.json"), modJson(mod));
		return gen;
	}

	private void saveModel(String id, JsonObject model) throws IOException {
		save(id, model);
	}

	static String modJson(JsonObject mod) {
		JsonObject j = new JsonObject();
		j.addProperty("schema", 1);
		j.addProperty("id", mod.get("id").getAsString());
		j.addProperty("version", mod.has("version") ? mod.get("version").getAsString() : "0.1.0");
		j.addProperty("name", mod.has("name") && !mod.get("name").getAsString().isBlank() ? mod.get("name").getAsString() : mod.get("id").getAsString());
		copyString(mod, j, "description");
		if (mod.has("authors") && mod.get("authors").isJsonArray() && mod.getAsJsonArray("authors").size() > 0) {
			j.add("authors", mod.get("authors"));
		}
		copyString(mod, j, "license");
		copyString(mod, j, "homepage");
		j.addProperty("luacraft", ">=" + LuaCraft.API_VERSION);
		j.addProperty("minecraft", LuaCraft.MINECRAFT_VERSION);
		JsonObject entry = new JsonObject();
		JsonArray main = new JsonArray();
		main.add(GENERATED);
		main.add(CUSTOM);
		entry.add("main", main);
		j.add("entrypoints", entry);
		return Json.PRETTY.toJson(j);
	}

	private static void copyString(JsonObject from, JsonObject to, String key) {
		JsonElement e = from.get(key);
		if (e != null && e.isJsonPrimitive() && !e.getAsString().isBlank()) {
			to.addProperty(key, e.getAsString());
		}
	}

	public String readText(String id, String rel) throws IOException {
		Path f = existing(id).resolve(rel);
		return Files.isRegularFile(f) ? Files.readString(f, StandardCharsets.UTF_8) : "";
	}

	public void writeCustom(String id, String text) throws IOException {
		write(existing(id).resolve(CUSTOM), text);
	}

	public void delete(String id) throws IOException {
		Path d = existing(id);
		try (Stream<Path> s = Files.walk(d)) {
			for (Path p : (Iterable<Path>) s.sorted(Comparator.reverseOrder())::iterator) {
				Files.delete(p);
			}
		}
	}

	// ---- textures -----------------------------------------------------------------------------------------

	private Path texturePath(String id, String kind, String name) {
		if (!List.of("item", "block", "entity").contains(kind)) {
			throw new BadRequest("texture kind must be item, block or entity");
		}
		if (name == null || !TEXTURE_NAME.matcher(name).matches()) {
			throw new BadRequest("texture names use lowercase letters, digits and underscores");
		}
		return existing(id).resolve("assets").resolve(id).resolve("textures").resolve(kind).resolve(name + ".png");
	}

	public JsonArray textures(String id) throws IOException {
		Path base = existing(id).resolve("assets").resolve(id).resolve("textures");
		JsonArray out = new JsonArray();
		for (String kind : new String[] {"item", "block", "entity"}) {
			Path k = base.resolve(kind);
			if (Files.isDirectory(k)) {
				try (Stream<Path> s = Files.list(k)) {
					s.filter(p -> p.getFileName().toString().endsWith(".png")).sorted().forEach(p -> {
						JsonObject o = new JsonObject();
						o.addProperty("kind", kind);
						String fn = p.getFileName().toString();
						o.addProperty("name", fn.substring(0, fn.length() - 4));
						out.add(o);
					});
				}
			}
		}
		return out;
	}

	public byte[] readTexture(String id, String kind, String name) throws IOException {
		Path p = texturePath(id, kind, name);
		if (!Files.isRegularFile(p)) {
			throw new NotFound("no such texture");
		}
		return Files.readAllBytes(p);
	}

	public void writeTexture(String id, String kind, String name, byte[] png) throws IOException {
		Path p = texturePath(id, kind, name);
		if (png.length > MAX_TEXTURE_BYTES) {
			throw new BadRequest("texture is larger than 2 MB");
		}
		if (png.length < 8 || (png[0] & 0xFF) != 0x89 || png[1] != 'P' || png[2] != 'N' || png[3] != 'G') {
			throw new BadRequest("the file is not a PNG image");
		}
		Files.createDirectories(p.getParent());
		Path tmp = p.resolveSibling(p.getFileName() + ".tmp");
		Files.write(tmp, png);
		Files.move(tmp, p, StandardCopyOption.REPLACE_EXISTING);
	}

	public void deleteTexture(String id, String kind, String name) throws IOException {
		Files.deleteIfExists(texturePath(id, kind, name));
	}

	// ---- export -------------------------------------------------------------------------------------------

	/** Writes the mod folder as a zip that can be dropped into an instance's {@code luamods/} folder. */
	public void zipMod(String id, OutputStream out) throws IOException {
		Path d = existing(id);
		try (ZipOutputStream z = new ZipOutputStream(out, StandardCharsets.UTF_8); Stream<Path> s = Files.walk(d)) {
			for (Path p : (Iterable<Path>) s.filter(Files::isRegularFile).sorted()::iterator) {
				String rel = d.relativize(p).toString().replace('\\', '/');
				if (rel.equals(MODEL_FILE) || rel.endsWith(".tmp")) {
					continue;
				}
				z.putNextEntry(new ZipEntry(rel));
				Files.copy(p, z);
				z.closeEntry();
			}
		}
	}

	private static void write(Path file, String text) throws IOException {
		Files.createDirectories(file.getParent());
		Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(tmp, text, StandardCharsets.UTF_8);
		Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
	}

	static String titleCase(String id) {
		StringBuilder sb = new StringBuilder();
		for (String part : id.split("_")) {
			if (!part.isEmpty()) {
				sb.append(sb.length() > 0 ? " " : "").append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
			}
		}
		return sb.toString();
	}
}
