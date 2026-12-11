package dev.luacraft.launcher.editor;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end: project created through the editor API, generated from forms, validated, then launched on a real
 * headless dedicated server through {@code POST /api/projects/{id}/launch}. Opt-in because it starts Minecraft
 * (and downloads it on first use): {@code ./gradlew e2eTest}.
 */
@EnabledIfSystemProperty(named = "luacraft.e2e", matches = "true")
class EditorLaunchE2ETest {
	@TempDir
	Path tmp;

	@Test
	void generatedModStartsOnTheHeadlessServerAndRegistersItsContent() throws Exception {
		Path dist = Path.of(System.getProperty("luacraft.dist", "build/dist/luacraft")).toAbsolutePath();
		Path home = Path.of(System.getProperty("luacraft.e2e.home", "build/e2e-home")).toAbsolutePath();
		assertTrue(Files.isDirectory(dist.resolve("lib")), "run ./gradlew dist first: " + dist);

		EditorConfig cfg = new EditorConfig();
		cfg.projects = tmp.resolve("projects");
		cfg.home = home;
		cfg.port = 0;
		cfg.libDir = dist.resolve("lib");
		cfg.runtimeDir = dist.resolve("runtime");
		EditorServer server = new EditorServer(cfg);
		server.start();
		try {
			EditorTestClient http = new EditorTestClient(server);
			JsonObject create = new JsonObject();
			create.addProperty("id", "e2e_mod");
			create.addProperty("template", "starter");
			assertEquals(201, http.post("/api/projects", create).status());
			http.putText("/api/projects/e2e_mod/custom",
					"luacraft.events.on(\"server_started\", function(ctx)\n"
							+ "  local r = luacraft.registry\n"
							+ "  log.info(\"EDITOR_E2E item=\" .. tostring(r.has_item(\"e2e_mod:ruby\")) .. \" block=\" .. tostring(r.has_block(\"e2e_mod:ruby_ore\")) .. \" entity=\" .. tostring(r.has_entity(\"e2e_mod:stone_golem\")))\n"
							+ "end)\n");
			JsonObject validate = http.post("/api/projects/e2e_mod/validate", null).json();
			assertTrue(validate.get("ok").getAsBoolean(), validate.toString());

			JsonObject launch = new JsonObject();
			launch.addProperty("side", "server");
			launch.addProperty("eula", true);
			launch.addProperty("smoke", true);
			launch.addProperty("smokeTimeout", 420);
			JsonArray expect = new JsonArray();
			expect.add("EDITOR_E2E item=true block=true entity=true");
			launch.add("expect", expect);
			EditorTestClient.Response started = http.post("/api/projects/e2e_mod/launch", launch);
			assertEquals(202, started.status(), started.text());
			String runId = started.json().get("id").getAsString();

			long deadline = System.currentTimeMillis() + 12 * 60_000L;
			String status = "running";
			while (status.equals("running") && System.currentTimeMillis() < deadline) {
				Thread.sleep(1000);
				status = http.get("/api/runs/" + runId).json().get("status").getAsString();
			}
			String events = http.get("/api/runs/" + runId + "/events").text();
			assertEquals("succeeded", status, events);
			assertTrue(events.contains("\"event\":\"started\""), events);
			assertTrue(events.contains("EDITOR_E2E item=true block=true entity=true"), events);
			assertTrue(events.contains("\"event\":\"smoke\"") && events.contains("\"ok\":true"), events);
		} finally {
			server.stop();
		}
	}
}
