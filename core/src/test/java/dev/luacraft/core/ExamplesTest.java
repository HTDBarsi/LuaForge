package dev.luacraft.core;

import dev.luacraft.core.assets.GeneratedPack;
import dev.luacraft.core.assets.PackGenerator;
import dev.luacraft.core.manifest.LuaMod;
import dev.luacraft.core.manifest.ModDiscovery;
import dev.luacraft.core.runtime.LuaRuntime;
import dev.luacraft.core.runtime.ModContext;
import dev.luacraft.core.bridge.ContentSink;
import dev.luacraft.core.bridge.GameHost;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Loads the shipped example mods and checks that the pack generated for them is internally consistent. */
class ExamplesTest {
	private static Path examples() {
		Path p = Path.of("..", "examples").toAbsolutePath().normalize();
		assertTrue(Files.isDirectory(p), "examples dir not found at " + p);
		return p;
	}

	@ParameterizedTest
	@ValueSource(strings = {"ruby_mod", "mob_demo", "commands_demo"})
	void exampleLoadsCleanlyAndGeneratesConsistentPack(String name) throws Exception {
		List<String> logs = new ArrayList<>();
		LuaRuntime rt = new LuaRuntime((l, s, m) -> logs.add(l + " [" + s + "] " + m), GameHost.NONE, ContentSink.NOOP);
		LuaMod mod = ModDiscovery.open(examples().resolve(name));
		ModContext ctx = rt.create(mod);
		assertTrue(rt.runEntrypoint(ctx, "main"), logs.toString());
		assertFalse(ctx.failed(), logs.toString());
		assertTrue(logs.stream().noneMatch(l -> l.startsWith("ERROR") || l.startsWith("WARN")), logs.toString());

		GeneratedPack pack = PackGenerator.generate(List.of(mod), rt.content);
		JsonObject meta = JsonParser.parseString(pack.text("pack.mcmeta")).getAsJsonObject();
		assertTrue(meta.has("pack"));

		Pattern ref = Pattern.compile("\"(" + name + "):([a-z0-9_/]+)\"");
		for (var e : pack.files.entrySet()) {
			String path = e.getKey();
			if (!path.endsWith(".json")) {
				continue;
			}
			JsonParser.parseString(pack.text(path));
			Matcher m = ref.matcher(pack.text(path));
			while (m.find()) {
				String ns = m.group(1);
				String res = m.group(2);
				if (path.startsWith("assets/") && (res.startsWith("block/") || res.startsWith("item/") || res.startsWith("entity/"))) {
					boolean model = pack.has("assets/" + ns + "/models/" + res + ".json");
					boolean texture = pack.has("assets/" + ns + "/textures/" + res + ".png");
					boolean existsInMod = mod.source.exists("assets/" + ns + "/textures/" + res + ".png");
					assertTrue(model || texture || existsInMod, path + " references " + ns + ":" + res + " which does not exist");
				}
			}
		}
		for (var item : rt.content.items.values()) {
			assertTrue(pack.has("assets/" + item.modId + "/items/" + item.id + ".json"), "item definition for " + item.fullId());
			assertTrue(pack.text("assets/" + item.modId + "/lang/en_us.json").contains(item.blockItem ? "block." + item.modId + "." + item.id : "item." + item.modId + "." + item.id),
					"lang entry for " + item.fullId());
		}
		for (var block : rt.content.blocks.values()) {
			assertTrue(pack.has("assets/" + block.modId + "/blockstates/" + block.id + ".json"), "blockstate for " + block.fullId());
			assertTrue(pack.has("data/" + block.modId + "/loot_table/blocks/" + block.id + ".json"), "loot table for " + block.fullId());
		}
		for (var entity : rt.content.entities.values()) {
			assertTrue(pack.has("assets/" + entity.modId + "/textures/entity/" + entity.id + ".png"), "texture (placeholder) for " + entity.fullId());
			if (entity.eggPrimary != null) {
				String egg = entity.id + "_spawn_egg";
				assertTrue(pack.has("assets/" + entity.modId + "/items/" + egg + ".json"), "item definition of " + egg);
				assertTrue(pack.has("assets/" + entity.modId + "/models/item/" + egg + ".json"), "item model of " + egg);
				assertTrue(pack.has("assets/" + entity.modId + "/textures/item/" + egg + ".png"), "generated texture of " + egg);
				assertFalse(pack.text("assets/" + entity.modId + "/items/" + egg + ".json").contains("template_spawn_egg"), "1.21.11 has no template_spawn_egg model");
			}
		}
	}
}
