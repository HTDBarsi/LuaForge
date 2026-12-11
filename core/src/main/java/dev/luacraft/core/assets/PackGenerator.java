package dev.luacraft.core.assets;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luacraft.core.LuaCraft;
import dev.luacraft.core.def.BlockDef;
import dev.luacraft.core.def.Drop;
import dev.luacraft.core.def.EntityDef;
import dev.luacraft.core.def.ItemDef;
import dev.luacraft.core.manifest.LuaMod;
import dev.luacraft.core.runtime.ContentRegistry;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Turns Lua-declared content into resource pack and data pack files: language files, item/block models and blockstates,
 * loot tables, recipes, tool tags and placeholder textures. Files shipped in a mod's own {@code assets/} and
 * {@code data/} folders always win over generated ones.
 */
public final class PackGenerator {
	private final List<LuaMod> mods;
	private final ContentRegistry content;
	private final GeneratedPack pack = new GeneratedPack();

	public PackGenerator(List<LuaMod> mods, ContentRegistry content) {
		this.mods = mods;
		this.content = content;
	}

	public static GeneratedPack generate(List<LuaMod> mods, ContentRegistry content) {
		return new PackGenerator(mods, content).run();
	}

	private GeneratedPack run() {
		JsonObject meta = new JsonObject();
		JsonObject p = new JsonObject();
		p.addProperty("description", "LuaCraft generated content");
		p.addProperty("min_format", 75);
		p.addProperty("max_format", 75);
		p.addProperty("pack_format", 75);
		meta.add("pack", p);
		put("pack.mcmeta", meta);

		Map<String, byte[]> own = new TreeMap<>();
		for (LuaMod mod : mods) {
			try {
				for (String prefix : new String[] {"assets", "data"}) {
					for (String path : mod.source.list(prefix)) {
						own.put(path, mod.source.read(path));
					}
				}
			} catch (IOException e) {
				pack.warnings.add("[" + mod.id() + "] cannot read assets/data: " + e.getMessage());
			}
		}

		generateLang();
		for (ItemDef item : content.items.values()) {
			itemFiles(item);
		}
		for (BlockDef block : content.blocks.values()) {
			blockFiles(block);
		}
		for (EntityDef entity : content.entities.values()) {
			entityFiles(entity);
		}
		for (ContentRegistry.RecipeDef r : content.recipes) {
			put("data/" + r.modId + "/recipe/" + r.id + ".json", r.json);
		}
		generateTags();
		addMissingTextures(own);

		// Mod-provided files override anything generated; lang files are merged instead.
		for (Map.Entry<String, byte[]> e : own.entrySet()) {
			if (e.getKey().matches("assets/[^/]+/lang/[^/]+\\.json") && pack.files.containsKey(e.getKey())) {
				pack.files.put(e.getKey(), mergeLang(pack.files.get(e.getKey()), e.getValue()));
			} else {
				pack.files.put(e.getKey(), e.getValue());
			}
		}
		return pack;
	}

	private void put(String path, JsonObject json) {
		pack.files.put(path, new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(json).getBytes(StandardCharsets.UTF_8));
	}

	private static byte[] mergeLang(byte[] generated, byte[] provided) {
		JsonObject g = com.google.gson.JsonParser.parseString(new String(generated, StandardCharsets.UTF_8)).getAsJsonObject();
		try {
			JsonObject p = com.google.gson.JsonParser.parseString(new String(provided, StandardCharsets.UTF_8)).getAsJsonObject();
			p.entrySet().forEach(e -> g.add(e.getKey(), e.getValue()));
		} catch (RuntimeException e) {
			// invalid mod-provided lang: keep generated one
		}
		return g.toString().getBytes(StandardCharsets.UTF_8);
	}

	private void generateLang() {
		Map<String, JsonObject> langs = new LinkedHashMap<>();
		for (ItemDef i : content.items.values()) {
			if (i.blockItem) {
				continue;
			}
			addLang(langs, i.modId, "item." + i.modId + "." + i.id, i.name, i.names);
		}
		for (BlockDef b : content.blocks.values()) {
			addLang(langs, b.modId, "block." + b.modId + "." + b.id, b.name, b.names);
		}
		for (EntityDef e : content.entities.values()) {
			addLang(langs, e.modId, "entity." + e.modId + "." + e.id, e.name, e.names);
			if (e.eggPrimary != null) {
				Map<String, String> eggNames = new LinkedHashMap<>();
				e.names.forEach((lang, n) -> eggNames.put(lang, n + " Spawn Egg"));
				addLang(langs, e.modId, "item." + e.modId + "." + e.id + "_spawn_egg", e.name + " Spawn Egg", eggNames);
			}
		}
		for (Map.Entry<String, JsonObject> e : langs.entrySet()) {
			String[] parts = e.getKey().split("\\|");
			put("assets/" + parts[0] + "/lang/" + parts[1] + ".json", e.getValue());
		}
	}

	private static void addLang(Map<String, JsonObject> langs, String ns, String key, String name, Map<String, String> translations) {
		langs.computeIfAbsent(ns + "|en_us", k -> new JsonObject()).addProperty(key, name);
		for (Map.Entry<String, String> t : translations.entrySet()) {
			langs.computeIfAbsent(ns + "|" + t.getKey(), k -> new JsonObject()).addProperty(key, t.getValue());
		}
	}

	private void itemFiles(ItemDef item) {
		String ns = item.modId;
		JsonObject itemDef = new JsonObject();
		JsonObject model = new JsonObject();
		model.addProperty("type", "minecraft:model");
		if (item.blockItem) {
			model.addProperty("model", ns + ":block/" + item.id);
			itemDef.add("model", model);
			put("assets/" + ns + "/items/" + item.id + ".json", itemDef);
			return;
		}
		model.addProperty("model", ns + ":item/" + item.id);
		itemDef.add("model", model);
		put("assets/" + ns + "/items/" + item.id + ".json", itemDef);
		JsonObject m = new JsonObject();
		m.addProperty("parent", "minecraft:item/" + item.model);
		JsonObject tex = new JsonObject();
		tex.addProperty("layer0", item.texture);
		m.add("textures", tex);
		put("assets/" + ns + "/models/item/" + item.id + ".json", m);
	}

	private void blockFiles(BlockDef b) {
		String ns = b.modId;
		JsonObject state = new JsonObject();
		JsonObject variants = new JsonObject();
		JsonObject v = new JsonObject();
		v.addProperty("model", ns + ":block/" + b.id);
		variants.add("", v);
		state.add("variants", variants);
		put("assets/" + ns + "/blockstates/" + b.id + ".json", state);

		JsonObject m = new JsonObject();
		JsonObject tex = new JsonObject();
		Map<String, String> t = b.textures;
		String all = t.get("all");
		if (b.model.equals("cross")) {
			m.addProperty("parent", "minecraft:block/cross");
			tex.addProperty("cross", all != null ? all : first(t));
		} else if (t.keySet().equals(Set.of("all"))) {
			m.addProperty("parent", "minecraft:block/cube_all");
			tex.addProperty("all", all);
		} else {
			boolean perFace = t.containsKey("north") || t.containsKey("south") || t.containsKey("east") || t.containsKey("west");
			String fallback = all != null ? all : first(t);
			String side = pick(t, fallback, "side");
			String top = pick(t, t.containsKey("end") ? t.get("end") : side, "top");
			String bottom = pick(t, t.containsKey("end") ? t.get("end") : top, "bottom");
			if (!perFace) {
				if (top.equals(bottom)) {
					m.addProperty("parent", "minecraft:block/cube_column");
					tex.addProperty("end", top);
					tex.addProperty("side", side);
				} else {
					m.addProperty("parent", "minecraft:block/cube_bottom_top");
					tex.addProperty("top", top);
					tex.addProperty("bottom", bottom);
					tex.addProperty("side", side);
				}
			} else {
				m.addProperty("parent", "minecraft:block/cube");
				tex.addProperty("up", top);
				tex.addProperty("down", bottom);
				tex.addProperty("north", pick(t, side, "north"));
				tex.addProperty("south", pick(t, side, "south"));
				tex.addProperty("east", pick(t, side, "east"));
				tex.addProperty("west", pick(t, side, "west"));
				tex.addProperty("particle", side);
			}
		}
		m.add("textures", tex);
		put("assets/" + ns + "/models/block/" + b.id + ".json", m);

		if (!b.dropMode.equals("none")) {
			List<Drop> drops = new ArrayList<>();
			if (b.dropMode.equals("self")) {
				drops.add(new Drop(ns + ":" + b.id, 1, 1, 1.0));
			} else {
				drops.addAll(b.drops);
			}
			put("data/" + ns + "/loot_table/blocks/" + b.id + ".json", lootTable("minecraft:block", ns + ":blocks/" + b.id, drops, true));
		}
	}

	private static String first(Map<String, String> m) {
		return m.values().iterator().next();
	}

	private static String pick(Map<String, String> t, String fallback, String key) {
		String v = t.get(key);
		return v != null ? v : fallback;
	}

	private void entityFiles(EntityDef e) {
		if (!e.drops.isEmpty()) {
			put("data/" + e.modId + "/loot_table/entities/" + e.id + ".json", lootTable("minecraft:entity", null, e.drops, false));
		}
		if (e.eggPrimary != null) {
			String egg = e.id + "_spawn_egg";
			JsonObject itemDef = new JsonObject();
			JsonObject model = new JsonObject();
			model.addProperty("type", "minecraft:model");
			model.addProperty("model", e.modId + ":item/" + egg);
			itemDef.add("model", model);
			put("assets/" + e.modId + "/items/" + egg + ".json", itemDef);
			JsonObject m = new JsonObject();
			m.addProperty("parent", "minecraft:item/generated");
			JsonObject textures = new JsonObject();
			textures.addProperty("layer0", e.modId + ":item/" + egg);
			m.add("textures", textures);
			put("assets/" + e.modId + "/models/item/" + egg + ".json", m);
			String texturePath = "assets/" + e.modId + "/textures/item/" + egg + ".png";
			try {
				pack.files.put(texturePath, spawnEggTexture(e.eggPrimary, e.eggSecondary));
			} catch (IOException ex) {
				pack.warnings.add("could not create spawn egg texture for " + e.fullId() + ": " + ex.getMessage());
			}
		}
	}

	/** A 16x16 egg in the primary colour with spots in the secondary colour (vanilla bakes the colours into the texture). */
	static byte[] spawnEggTexture(int primary, int secondary) throws IOException {
		String[] shape = {
				"......XXXX......",
				".....XXXXXX.....",
				"....XXXXXXXX....",
				"...XXXXXXXXXX...",
				"...XXXXXXXXXX...",
				"..XXXXXXXXXXXX..",
				"..XXXXXXXXXXXX..",
				"..XXXXXXXXXXXX..",
				"..XXXXXXXXXXXX..",
				"..XXXXXXXXXXXX..",
				"..XXXXXXXXXXXX..",
				"...XXXXXXXXXX...",
				"...XXXXXXXXXX...",
				"....XXXXXXXX....",
				".....XXXXXX.....",
				"......XXXX......"};
		boolean[][] spot = new boolean[16][16];
		int[][] spots = {{5, 4}, {6, 4}, {9, 3}, {10, 3}, {10, 4}, {4, 7}, {5, 7}, {8, 7}, {9, 7}, {9, 8}, {6, 10}, {7, 10}, {7, 11}, {11, 10}, {11, 11}};
		for (int[] p : spots) {
			spot[p[1]][p[0]] = true;
		}
		BufferedImage img = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 16; y++) {
			for (int x = 0; x < 16; x++) {
				if (shape[y].charAt(x) == 'X') {
					int rgb = spot[y][x] ? secondary : primary;
					img.setRGB(x, y, 0xFF000000 | (rgb & 0xFFFFFF));
				}
			}
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(img, "png", out);
		return out.toByteArray();
	}

	private static JsonObject lootTable(String type, String randomSequence, List<Drop> drops, boolean survivesExplosion) {
		JsonObject root = new JsonObject();
		root.addProperty("type", type);
		JsonArray pools = new JsonArray();
		for (Drop d : drops) {
			JsonObject pool = new JsonObject();
			pool.addProperty("rolls", 1);
			JsonArray entries = new JsonArray();
			JsonObject entry = new JsonObject();
			entry.addProperty("type", "minecraft:item");
			entry.addProperty("name", d.item);
			if (d.min != 1 || d.max != 1) {
				JsonArray functions = new JsonArray();
				JsonObject f = new JsonObject();
				f.addProperty("function", "minecraft:set_count");
				if (d.min == d.max) {
					f.addProperty("count", d.min);
				} else {
					JsonObject range = new JsonObject();
					range.addProperty("type", "minecraft:uniform");
					range.addProperty("min", d.min);
					range.addProperty("max", d.max);
					f.add("count", range);
				}
				functions.add(f);
				entry.add("functions", functions);
			}
			entries.add(entry);
			pool.add("entries", entries);
			JsonArray conditions = new JsonArray();
			if (survivesExplosion) {
				JsonObject c = new JsonObject();
				c.addProperty("condition", "minecraft:survives_explosion");
				conditions.add(c);
			}
			if (d.chance < 1.0) {
				JsonObject c = new JsonObject();
				c.addProperty("condition", "minecraft:random_chance");
				c.addProperty("chance", d.chance);
				conditions.add(c);
			}
			if (conditions.size() > 0) {
				pool.add("conditions", conditions);
			}
			pools.add(pool);
		}
		root.add("pools", pools);
		if (randomSequence != null) {
			root.addProperty("random_sequence", randomSequence);
		}
		return root;
	}

	private void generateTags() {
		Map<String, List<String>> tags = new LinkedHashMap<>();
		for (BlockDef b : content.blocks.values()) {
			if (!b.tool.isEmpty()) {
				tags.computeIfAbsent("mineable/" + b.tool, k -> new ArrayList<>()).add(b.fullId());
			}
			if (b.requiresTool && !b.toolTier.isEmpty()) {
				tags.computeIfAbsent("needs_" + b.toolTier + "_tool", k -> new ArrayList<>()).add(b.fullId());
			}
		}
		for (Map.Entry<String, List<String>> e : tags.entrySet()) {
			JsonObject o = new JsonObject();
			o.addProperty("replace", false);
			JsonArray values = new JsonArray();
			e.getValue().forEach(values::add);
			o.add("values", values);
			put("data/minecraft/tags/block/" + e.getKey() + ".json", o);
		}
	}

	private void addMissingTextures(Map<String, byte[]> own) {
		Set<String> needed = new LinkedHashSet<>();
		Map<String, int[]> sizes = new LinkedHashMap<>();
		for (ItemDef i : content.items.values()) {
			if (!i.blockItem) {
				needed.add(i.texture);
				sizes.put(i.texture, new int[] {16, 16});
			}
		}
		for (BlockDef b : content.blocks.values()) {
			for (String t : b.textures.values()) {
				needed.add(t);
				sizes.put(t, new int[] {16, 16});
			}
		}
		for (EntityDef e : content.entities.values()) {
			needed.add(e.texture);
			sizes.put(e.texture, e.base.equals("humanoid") ? new int[] {64, 64} : new int[] {64, 32});
		}
		for (String ref : needed) {
			int colon = ref.indexOf(':');
			String ns = ref.substring(0, colon);
			if (ns.equals("minecraft")) {
				continue;
			}
			String path = "assets/" + ns + "/textures/" + ref.substring(colon + 1) + ".png";
			if (own.containsKey(path)) {
				continue;
			}
			int[] size = sizes.get(ref);
			try {
				pack.files.put(path, placeholder(ref, size[0], size[1]));
				pack.generatedTextures.add(path);
				pack.warnings.add("texture " + ref + " not found in any mod (expected " + path + "); generated a placeholder");
			} catch (IOException e) {
				pack.warnings.add("could not create placeholder for " + ref + ": " + e.getMessage());
			}
		}
	}

	/** A recognisable coloured tile whose colour is derived from the texture name. */
	static byte[] placeholder(String name, int w, int h) throws IOException {
		int hash = name.hashCode();
		int base = 0x404040 + ((hash & 0xFFFFFF) % 0xA0A0A0);
		int r = (base >> 16) & 0xFF, g = (base >> 8) & 0xFF, b = base & 0xFF;
		BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				boolean edge = w <= 16 && (x == 0 || y == 0 || x == w - 1 || y == h - 1);
				boolean checker = ((x / 2) + (y / 2)) % 2 == 0;
				int shade = edge ? -60 : checker ? 0 : 18;
				int rr = clamp(r + shade), gg = clamp(g + shade), bb = clamp(b + shade);
				img.setRGB(x, y, 0xFF000000 | (rr << 16) | (gg << 8) | bb);
			}
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		ImageIO.write(img, "png", out);
		return out.toByteArray();
	}

	private static int clamp(int v) {
		return Math.max(0, Math.min(255, v));
	}

	/** API and pack format info, exposed for docs/tests. */
	public static String formatInfo() {
		return "resource " + LuaCraft.RESOURCE_PACK_FORMAT + ", data " + LuaCraft.DATA_PACK_FORMAT;
	}
}
