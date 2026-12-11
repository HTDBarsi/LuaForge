package dev.luacraft.launcher.editor;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luacraft.launcher.util.Json;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** HTTP-level tests of the editor server (no browser, no Minecraft). */
class EditorApiTest {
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

	private JsonObject create(String id, String template) throws Exception {
		JsonObject body = new JsonObject();
		body.addProperty("id", id);
		body.addProperty("template", template);
		EditorTestClient.Response r = http.post("/api/projects", body);
		assertEquals(201, r.status(), r.text());
		return r.json();
	}

	@Test
	void apiRequiresTheEditorToken() throws Exception {
		assertEquals(401, http.getWithoutToken("/api/projects").status());
		assertEquals(200, http.get("/api/projects").status());
	}

	@Test
	void foreignHostHeadersAreRejected() throws Exception {
		try (Socket s = new Socket("127.0.0.1", server.port())) {
			OutputStream out = s.getOutputStream();
			out.write(("GET /api/projects HTTP/1.1\r\nHost: evil.example\r\nX-LuaCraft-Token: " + server.token() + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
			out.flush();
			String reply = new String(s.getInputStream().readAllBytes(), StandardCharsets.US_ASCII);
			assertTrue(reply.startsWith("HTTP/1.1 403"), reply);
		}
	}

	@Test
	void pageIsServedWithTheTokenEmbedded() throws Exception {
		EditorTestClient.Response r = http.getWithoutToken("/");
		assertEquals(200, r.status());
		assertTrue(r.text().contains(server.token()));
		assertFalse(r.text().contains("__EDITOR_TOKEN__"));
		assertEquals(200, http.getWithoutToken("/app.js").status());
		assertEquals(404, http.getWithoutToken("/../secret").status());
	}

	@Test
	void createRejectsBadAndDuplicateIds() throws Exception {
		JsonObject bad = new JsonObject();
		bad.addProperty("id", "Bad Id");
		assertEquals(400, http.post("/api/projects", bad).status());
		bad.addProperty("id", "minecraft");
		assertEquals(400, http.post("/api/projects", bad).status());
		create("my_mod", "empty");
		JsonObject dup = new JsonObject();
		dup.addProperty("id", "my_mod");
		assertEquals(400, http.post("/api/projects", dup).status());
	}

	@Test
	void projectsArePersistedAsAnOrdinaryModFolder() throws Exception {
		JsonObject created = create("starter_mod", "starter");
		assertEquals(1, created.getAsJsonObject("model").getAsJsonArray("blocks").size());
		Path dir = server.store().dir("starter_mod");
		assertTrue(Files.isRegularFile(dir.resolve("mod.json")));
		assertTrue(Files.isRegularFile(dir.resolve("scripts/generated.lua")));
		assertTrue(Files.isRegularFile(dir.resolve("scripts/custom.lua")));
		JsonObject modJson = Json.readObject(dir.resolve("mod.json"));
		assertEquals("starter_mod", modJson.get("id").getAsString());
		assertEquals(2, modJson.getAsJsonObject("entrypoints").getAsJsonArray("main").size());

		JsonArray list = http.get("/api/projects").array();
		assertEquals(1, list.size());
		assertEquals(1, list.get(0).getAsJsonObject().get("items").getAsInt());
	}

	@Test
	void savingRegeneratesLuaAndReturnsLineMap() throws Exception {
		create("edit_mod", "empty");
		JsonObject project = http.get("/api/projects/edit_mod").json();
		JsonObject model = project.getAsJsonObject("model");
		model.getAsJsonArray("items").add(Json.parseObject("{\"id\":\"ruby\",\"name\":\"Ruby\",\"rarity\":\"epic\",\"on_use\":\"ctx.player:send_message('hi')\"}"));
		EditorTestClient.Response r = http.put("/api/projects/edit_mod", model);
		assertEquals(200, r.status(), r.text());
		String lua = r.json().get("lua").getAsString();
		assertTrue(lua.contains("luacraft.items.register(\"ruby\", {"), lua);
		assertTrue(lua.contains("rarity = \"epic\""), lua);
		assertTrue(lua.contains("on_use = function(ctx)"), lua);
		JsonObject entry = r.json().getAsJsonArray("lineMap").get(0).getAsJsonObject();
		assertEquals("item", entry.get("kind").getAsString());
		assertEquals("ruby", entry.get("id").getAsString());
		assertEquals(lua, http.get("/api/projects/edit_mod/generated").text());
	}

	@Test
	void generatedProjectValidatesWithTheCli() throws Exception {
		create("good_mod", "starter");
		EditorTestClient.Response r = http.post("/api/projects/good_mod/validate", null);
		JsonObject v = r.json();
		assertTrue(v.get("ok").getAsBoolean(), v.toString());
		assertEquals(0, v.get("exitCode").getAsInt());
		assertTrue(v.toString().contains("good_mod:ruby"));
		assertTrue(v.toString().contains("good_mod:ruby_ore"));
		assertTrue(v.toString().contains("good_mod:stone_golem"));
	}

	@Test
	void errorsInHandWrittenLuaAreReportedWithFileAndLine() throws Exception {
		create("bad_mod", "empty");
		assertEquals(200, http.putText("/api/projects/bad_mod/custom", "local x = 1\nluacraft.items.register('Bad Id!', {})\n").status());
		JsonObject v = http.post("/api/projects/bad_mod/validate", null).json();
		assertFalse(v.get("ok").getAsBoolean());
		assertTrue(v.getAsJsonArray("errors").toString().contains("scripts/custom.lua:2"), v.toString());
		assertEquals("local x = 1\nluacraft.items.register('Bad Id!', {})\n", http.get("/api/projects/bad_mod/custom").text());
	}

	@Test
	void texturesAreValidatedAndStored() throws Exception {
		create("tex_mod", "empty");
		assertEquals(400, http.putBytes("/api/projects/tex_mod/textures/item/ruby", "not a png".getBytes()).status());
		int traversal = http.putBytes("/api/projects/tex_mod/textures/item/..%2Fescape", pngBytes()).status();
		assertTrue(traversal == 400 || traversal == 404, "path traversal must be rejected, got " + traversal);
		assertEquals(400, http.putBytes("/api/projects/tex_mod/textures/item/..", pngBytes()).status());
		assertEquals(400, http.putBytes("/api/projects/tex_mod/textures/mod/ruby", pngBytes()).status());
		assertEquals(200, http.putBytes("/api/projects/tex_mod/textures/item/ruby", pngBytes()).status());
		assertTrue(Files.isRegularFile(server.store().dir("tex_mod").resolve("assets/tex_mod/textures/item/ruby.png")));
		assertEquals(1, http.get("/api/projects/tex_mod/textures").array().size());
		assertEquals(200, http.get("/api/projects/tex_mod/textures/item/ruby.png").status());
		assertEquals(200, http.delete("/api/projects/tex_mod/textures/item/ruby").status());
		assertEquals(404, http.get("/api/projects/tex_mod/textures/item/ruby.png").status());
	}

	@Test
	void uploadedTextureIsUsedWithoutAPlaceholderWarning() throws Exception {
		create("art_mod", "empty");
		JsonObject model = http.get("/api/projects/art_mod").json().getAsJsonObject("model");
		model.getAsJsonArray("items").add(Json.parseObject("{\"id\":\"gem\"}"));
		http.put("/api/projects/art_mod", model);
		assertTrue(http.post("/api/projects/art_mod/validate", null).json().toString().contains("generated a placeholder"));
		http.putBytes("/api/projects/art_mod/textures/item/gem", pngBytes());
		assertFalse(http.post("/api/projects/art_mod/validate", null).json().toString().contains("generated a placeholder"));
	}

	@Test
	void exportsModZipAndResourcePack() throws Exception {
		create("zip_mod", "starter");
		EditorTestClient.Response mod = http.get("/api/projects/zip_mod/export/mod.zip");
		assertEquals(200, mod.status());
		Set<String> names = zipNames(mod.body());
		assertTrue(names.contains("mod.json") && names.contains("scripts/generated.lua") && names.contains("scripts/custom.lua"), names.toString());
		EditorTestClient.Response pack = http.get("/api/projects/zip_mod/export/pack.zip");
		assertEquals(200, pack.status(), pack.text());
		Set<String> packNames = zipNames(pack.body());
		assertTrue(packNames.contains("pack.mcmeta"), packNames.toString());
		assertTrue(packNames.stream().anyMatch(n -> n.startsWith("assets/zip_mod/")), packNames.toString());
	}

	@Test
	void statusReportsSetupState() throws Exception {
		JsonObject st = http.get("/api/status?refresh=1").json();
		assertEquals("1.21.11", st.get("minecraft").getAsString());
		assertEquals(21, st.getAsJsonObject("java").get("required").getAsInt());
		assertFalse(st.getAsJsonObject("game").get("client").getAsBoolean(), "a fresh home has no game files");
		assertFalse(st.getAsJsonObject("ready").get("client").getAsBoolean());
		assertTrue(st.get("home").getAsString().startsWith(tmp.toString()));
	}

	@Test
	void launchRefusesInvalidModsAndServerWithoutEula() throws Exception {
		create("launch_mod", "empty");
		http.putText("/api/projects/launch_mod/custom", "error('broken')");
		EditorTestClient.Response r = http.post("/api/projects/launch_mod/launch", new JsonObject());
		assertEquals(422, r.status());
		assertTrue(r.json().has("validate"));
		JsonObject server = new JsonObject();
		server.addProperty("side", "server");
		server.addProperty("skipValidation", true);
		assertEquals(400, http.post("/api/projects/launch_mod/launch", server).status());
	}

	@Test
	void launchStreamsCliEventsAndReportsFailure() throws Exception {
		// --dry-run on a fresh home needs the network; instead point the CLI at a Java that cannot work to check that
		// failures surface as events and a failed run instead of hanging.
		create("run_mod", "empty");
		server.stop();
		EditorConfig cfg = new EditorConfig();
		cfg.projects = tmp.resolve("projects");
		cfg.home = tmp.resolve("home2");
		cfg.port = 0;
		cfg.cliJava = tmp.resolve("no-such-java");
		server = new EditorServer(cfg);
		server.start();
		http = new EditorTestClient(server);
		JsonObject run = http.post("/api/projects/run_mod/launch", new JsonObject()).json();
		String id = run.get("id").getAsString();
		EditorTestClient.Response events = http.get("/api/runs/" + id + "/events");
		assertEquals(200, events.status());
		assertTrue(events.text().contains("\"event\":\"run_exit\""), events.text());
		assertTrue(events.text().contains("could not start the CLI"), events.text());
		assertEquals("failed", http.get("/api/runs/" + id).json().get("status").getAsString());
	}

	private static Set<String> zipNames(byte[] zip) throws IOException {
		Set<String> names = new HashSet<>();
		try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
			ZipEntry e;
			while ((e = z.getNextEntry()) != null) {
				names.add(e.getName());
			}
		}
		assertNotNull(names);
		return names;
	}

	static byte[] pngBytes() throws IOException {
		java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
		for (int i = 0; i < 16; i++) {
			img.setRGB(i, i, 0xFFFF0000);
		}
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		javax.imageio.ImageIO.write(img, "png", out);
		return out.toByteArray();
	}
}
