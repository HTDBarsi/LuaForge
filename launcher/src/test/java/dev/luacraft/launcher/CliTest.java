package dev.luacraft.launcher;

import com.google.gson.JsonObject;
import dev.luacraft.launcher.cli.Main;
import dev.luacraft.launcher.util.Json;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Drives the CLI in-process. The commands under test never touch the network or start the game. */
class CliTest {
	private record Result(int code, String out) {
		List<JsonObject> lines() {
			return out.lines().filter(l -> l.startsWith("{")).map(Json::parseObject).toList();
		}
	}

	private static Result cli(String... args) {
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		PrintStream ps = new PrintStream(buf, true, StandardCharsets.UTF_8);
		int code = Main.run(args, ps, Map.of());
		return new Result(code, buf.toString(StandardCharsets.UTF_8));
	}

	@Test
	void unknownCommandIsAUsageError() {
		Result r = cli("bogus");
		assertEquals(2, r.code());
		assertTrue(r.out().contains("unknown command"));
	}

	@Test
	void jsonErrorsAreOneLineObjects() {
		Result r = cli("--json", "validate", "/definitely/not/here");
		assertEquals(1, r.code());
		JsonObject e = r.lines().get(0);
		assertEquals("error", e.get("event").getAsString());
		assertEquals("mod", e.get("kind").getAsString());
	}

	@Test
	void scaffoldedModValidates(@TempDir Path dir) throws Exception {
		Path mod = dir.resolve("my_first_mod");
		assertEquals(0, cli("new", mod.toString()).code());
		assertTrue(Files.isRegularFile(mod.resolve("mod.json")));
		Result r = cli("validate", mod.toString(), "--json");
		assertEquals(0, r.code(), r.out());
		JsonObject res = r.lines().get(0);
		assertTrue(res.get("ok").getAsBoolean());
		assertEquals("my_first_mod", res.getAsJsonArray("mods").get(0).getAsJsonObject().get("id").getAsString());
	}

	@Test
	void validationErrorsNameTheModAndLine(@TempDir Path dir) throws Exception {
		Path mod = dir.resolve("broken");
		cli("new", mod.toString());
		Files.writeString(mod.resolve("scripts/main.lua"), "local x = 1\nluacraft.items.register { id = 'Bad Id!' }\n");
		Result r = cli("validate", mod.toString(), "--json");
		assertEquals(1, r.code());
		assertTrue(r.out().contains("broken"), r.out());
		assertTrue(r.out().contains("main.lua:2"), r.out());
	}

	@Test
	void packExportWritesAZip(@TempDir Path dir) throws Exception {
		Path out = dir.resolve("pack.zip");
		assertEquals(0, cli("pack", "../examples/ruby_mod", "-o", out.toString()).code());
		assertTrue(Files.size(out) > 1000);
	}
}
