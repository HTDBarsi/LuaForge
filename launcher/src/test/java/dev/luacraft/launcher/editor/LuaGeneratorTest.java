package dev.luacraft.launcher.editor;

import com.google.gson.JsonObject;
import dev.luacraft.launcher.util.Json;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LuaGeneratorTest {
	private static LuaGenerator.Result gen(String json) {
		return LuaGenerator.generate(Json.parseObject(json));
	}

	@Test
	void defaultsAreNotWritten() {
		String lua = gen("{\"items\":[{\"id\":\"gem\",\"rarity\":\"common\",\"max_stack_size\":64,\"fireproof\":false,\"glint\":false,\"texture\":\"gem\"}]}").lua;
		assertTrue(lua.contains("luacraft.items.register(\"gem\", {}"), lua);
	}

	@Test
	void luaKeywordsBecomeBracketKeys() {
		String lua = gen("{\"blocks\":[{\"id\":\"log\",\"textures\":{\"end\":\"log_top\",\"side\":\"log_side\"}}]}").lua;
		assertTrue(lua.contains("[\"end\"] = \"block/log_top\""), lua);
		assertTrue(lua.contains("side = \"block/log_side\""), lua);
	}

	@Test
	void goalsTargetsAndSpawnEggUseTheDocumentedSyntax() {
		String lua = gen("{\"mobs\":[{\"id\":\"boar\",\"goals\":[{\"type\":\"float\"},{\"type\":\"melee_attack\",\"speed\":1.2}],"
				+ "\"targets\":[{\"type\":\"nearest\",\"target\":\"player\",\"must_see\":false}],\"spawn_egg\":{\"primary\":\"#ff0000\",\"secondary\":\"#00ff00\"}}]}").lua;
		assertTrue(lua.contains("\"float\","), lua);
		assertTrue(lua.contains("{ \"melee_attack\", speed = 1.2 }"), lua);
		assertTrue(lua.contains("{ \"nearest\", target = \"player\", must_see = false }"), lua);
		assertTrue(lua.contains("spawn_egg = { primary = 0xFF0000, secondary = 0x00FF00 }"), lua);
	}

	@Test
	void recipesAreEmittedPerType() {
		String lua = gen("{\"recipes\":[{\"id\":\"pick\",\"type\":\"shaped\",\"pattern\":[\"XXX\",\" S \",\" S \"],"
				+ "\"key\":[{\"char\":\"X\",\"item\":\"minecraft:diamond\"},{\"char\":\"S\",\"item\":\"minecraft:stick\"}],\"result\":\"m:pick\"},"
				+ "{\"id\":\"mix\",\"type\":\"shapeless\",\"ingredients\":[\"minecraft:coal\"],\"result\":\"m:x\",\"count\":2}]}").lua;
		assertTrue(lua.contains("luacraft.recipes.shaped(\"pick\""), lua);
		assertTrue(lua.contains("pattern = { \"XXX\", \" S \", \" S \" }"), lua);
		assertTrue(lua.contains("key = { [\"X\"] = \"minecraft:diamond\", [\"S\"] = \"minecraft:stick\" }"), lua);
		assertTrue(lua.contains("luacraft.recipes.shapeless(\"mix\""), lua);
		assertTrue(lua.contains("count = 2"), lua);
	}

	@Test
	void codeFieldsBecomeIndentedFunctions() {
		String lua = gen("{\"items\":[{\"id\":\"wand\",\"on_use\":\"local p = ctx.player\\nif p then\\n  p:send_message('hi')\\nend\"}]}").lua;
		assertTrue(lua.contains("on_use = function(ctx)\n    local p = ctx.player\n    if p then\n      p:send_message('hi')\n    end\n  end,"), lua);
	}

	@Test
	void lineMapPointsAtTheGeneratedEntries() {
		LuaGenerator.Result r = gen("{\"items\":[{\"id\":\"a\"},{\"id\":\"b\",\"name\":\"B\"}],\"mobs\":[{\"id\":\"m\"}]}");
		String[] lines = r.lua.split("\n", -1);
		assertEquals(3, r.lineMap.size());
		for (var e : r.lineMap) {
			JsonObject o = e.getAsJsonObject();
			String firstLine = lines[o.get("start").getAsInt() - 1];
			assertTrue(firstLine.contains("\"" + o.get("id").getAsString() + "\""), firstLine);
		}
		assertEquals("item", r.lineMap.get(1).getAsJsonObject().get("kind").getAsString());
	}

	@Test
	void entriesWithoutAnIdAreSkippedWithAWarning() {
		LuaGenerator.Result r = gen("{\"items\":[{\"name\":\"nameless\"}]}");
		assertFalse(r.lua.contains("register"), r.lua);
		assertEquals(1, r.warnings.size());
	}

	@Test
	void stringsAreEscaped() {
		String lua = gen("{\"items\":[{\"id\":\"q\",\"name\":\"He said \\\"hi\\\"\\\\ \\u00e9\",\"tooltip\":[\"line\\nbreak\"]}]}").lua;
		assertTrue(lua.contains("name = \"He said \\\"hi\\\"\\\\ \u00e9\""), lua);
		assertTrue(lua.contains("\"line\\nbreak\""), lua);
	}
}
