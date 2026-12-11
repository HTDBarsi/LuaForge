package dev.luacraft.launcher.editor;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.luacraft.core.LuaCraft;
import dev.luacraft.launcher.cli.Main;
import dev.luacraft.launcher.java.JavaLocator;
import dev.luacraft.launcher.run.Distribution;
import dev.luacraft.launcher.util.Dirs;
import dev.luacraft.launcher.util.Json;
import dev.luacraft.launcher.util.Os;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;

/**
 * The local web editor. Plain {@code com.sun.net.httpserver} (no extra dependencies, no cloud), bound to 127.0.0.1 only.
 * Every API call needs a per-run token that is embedded in the served page, and the {@code Host} header must be the
 * loopback address, so other web pages (CSRF / DNS rebinding) cannot drive the editor.
 */
public final class EditorServer {
	private static final int MAX_JSON = 8 * 1024 * 1024;

	private final EditorConfig config;
	private final ProjectStore store;
	private final RunManager runs;
	private final String token;
	private final Os os = Os.detect();
	private HttpServer http;
	private volatile JsonObject cachedStatus;
	private volatile long cachedStatusAt;

	public EditorServer(EditorConfig config) {
		this.config = config;
		this.store = new ProjectStore(config.projects);
		this.runs = new RunManager(config);
		byte[] b = new byte[16];
		new SecureRandom().nextBytes(b);
		this.token = HexFormat.of().formatHex(b);
	}

	public String token() {
		return token;
	}

	public ProjectStore store() {
		return store;
	}

	public RunManager runs() {
		return runs;
	}

	public int port() {
		return http.getAddress().getPort();
	}

	public String url() {
		return "http://127.0.0.1:" + port() + "/";
	}

	public void start() throws IOException {
		Files.createDirectories(store.root());
		http = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), config.port), 0);
		http.createContext("/", this::dispatch);
		http.setExecutor(Executors.newCachedThreadPool(r -> {
			Thread t = new Thread(r, "luacraft-editor-http");
			t.setDaemon(true);
			return t;
		}));
		http.start();
	}

	public void stop() {
		runs.stopAll();
		if (http != null) {
			http.stop(0);
		}
	}

	// ---- routing ------------------------------------------------------------------------------------------

	private static final class HttpError extends RuntimeException {
		final int code;

		HttpError(int code, String message) {
			super(message);
			this.code = code;
		}
	}

	private void dispatch(HttpExchange ex) throws IOException {
		try {
			String host = ex.getRequestHeaders().getFirst("Host");
			if (host == null || !(host.startsWith("127.0.0.1:") || host.startsWith("localhost:") || host.equals("127.0.0.1") || host.equals("localhost"))) {
				throw new HttpError(403, "bad Host header");
			}
			String path = ex.getRequestURI().getPath();
			Map<String, String> query = query(ex.getRequestURI().getRawQuery());
			if (!path.startsWith("/api/")) {
				serveStatic(ex, path);
				return;
			}
			String supplied = ex.getRequestHeaders().getFirst("X-LuaCraft-Token");
			if (supplied == null) {
				supplied = query.get("token");
			}
			if (!token.equals(supplied)) {
				throw new HttpError(401, "missing or wrong editor token; reload the page");
			}
			api(ex, ex.getRequestMethod(), path.substring("/api/".length()).split("/"), query);
		} catch (HttpError e) {
			sendJson(ex, e.code, error(e.getMessage()));
		} catch (ProjectStore.BadRequest e) {
			sendJson(ex, 400, error(e.getMessage()));
		} catch (ProjectStore.NotFound e) {
			sendJson(ex, 404, error(e.getMessage()));
		} catch (JsonParseException | IllegalStateException | ClassCastException e) {
			sendJson(ex, 400, error("invalid JSON: " + e.getMessage()));
		} catch (RuntimeException | IOException e) {
			sendJson(ex, 500, error(e.toString()));
		} finally {
			ex.close();
		}
	}

	private static JsonObject error(String msg) {
		JsonObject o = new JsonObject();
		o.addProperty("error", msg);
		return o;
	}

	private void api(HttpExchange ex, String method, String[] seg, Map<String, String> query) throws IOException {
		String head = seg[0];
		boolean get = method.equals("GET");
		boolean post = method.equals("POST");
		boolean put = method.equals("PUT");
		boolean del = method.equals("DELETE");
		if (get && head.equals("status") && seg.length == 1) {
			sendJson(ex, 200, status("1".equals(query.get("refresh"))));
			return;
		}
		if (get && head.equals("schema") && seg.length == 1) {
			sendJson(ex, 200, LuaGenerator.schema());
			return;
		}
		if (head.equals("projects")) {
			if (seg.length == 1 && get) {
				sendJson(ex, 200, store.list());
				return;
			}
			if (seg.length == 1 && post) {
				JsonObject body = body(ex);
				JsonObject model = store.create(string(body, "id"), string(body, "name"), string(body, "template"));
				sendJson(ex, 201, projectJson(string(body, "id"), model));
				return;
			}
			if (seg.length >= 2) {
				project(ex, method, seg, query);
				return;
			}
		}
		if (head.equals("setup") && post && seg.length == 1) {
			sendJson(ex, 202, startSetup(body(ex)));
			return;
		}
		if (head.equals("runs")) {
			if (seg.length == 1 && get) {
				JsonArray a = new JsonArray();
				runs.all().forEach(r -> a.add(r.toJson()));
				sendJson(ex, 200, a);
				return;
			}
			if (seg.length >= 2) {
				RunManager.Run run = runs.get(seg[1]);
				if (run == null) {
					throw new HttpError(404, "no such run");
				}
				if (seg.length == 2 && get) {
					sendJson(ex, 200, run.toJson());
					return;
				}
				if (seg.length == 3 && seg[2].equals("stop") && post) {
					sendJson(ex, 200, bool("stopping", runs.stop(run.id)));
					return;
				}
				if (seg.length == 3 && seg[2].equals("events") && get) {
					stream(ex, run, query);
					return;
				}
			}
		}
		if (del && head.equals("noop")) {
			sendJson(ex, 200, new JsonObject());
			return;
		}
		if (put || del || post || get) {
			throw new HttpError(404, "unknown API endpoint: " + method + " /api/" + String.join("/", seg));
		}
	}

	private void project(HttpExchange ex, String method, String[] seg, Map<String, String> query) throws IOException {
		String id = seg[1];
		boolean get = method.equals("GET");
		boolean put = method.equals("PUT");
		boolean post = method.equals("POST");
		boolean del = method.equals("DELETE");
		if (seg.length == 2) {
			if (get) {
				sendJson(ex, 200, projectJson(id, store.load(id)));
				return;
			}
			if (put) {
				JsonObject model = body(ex);
				LuaGenerator.Result gen = store.save(id, model);
				sendJson(ex, 200, generatedJson(gen));
				return;
			}
			if (del) {
				store.delete(id);
				sendJson(ex, 200, bool("deleted", true));
				return;
			}
		}
		String what = seg[2];
		if (seg.length == 3) {
			switch (what) {
				case "custom":
					if (get) {
						sendText(ex, 200, store.readText(id, ProjectStore.CUSTOM));
						return;
					}
					if (put) {
						store.writeCustom(id, new String(readBody(ex, MAX_JSON), StandardCharsets.UTF_8));
						sendJson(ex, 200, bool("saved", true));
						return;
					}
					break;
				case "generated":
					if (get) {
						sendText(ex, 200, store.readText(id, ProjectStore.GENERATED));
						return;
					}
					break;
				case "textures":
					if (get) {
						sendJson(ex, 200, store.textures(id));
						return;
					}
					break;
				case "validate":
					if (post) {
						sendJson(ex, 200, validate(id));
						return;
					}
					break;
				case "launch":
					if (post) {
						launch(ex, id);
						return;
					}
					break;
				case "reveal":
					if (post) {
						sendJson(ex, 200, bool("opened", reveal(store.dir(id))));
						return;
					}
					break;
				default:
					break;
			}
		}
		if (what.equals("textures") && seg.length == 5) {
			String name = seg[4].endsWith(".png") ? seg[4].substring(0, seg[4].length() - 4) : seg[4];
			if (get) {
				sendBytes(ex, 200, "image/png", store.readTexture(id, seg[3], name));
				return;
			}
			if (put) {
				store.writeTexture(id, seg[3], name, readBody(ex, (int) ProjectStore.MAX_TEXTURE_BYTES));
				sendJson(ex, 200, bool("saved", true));
				return;
			}
			if (del) {
				store.deleteTexture(id, seg[3], name);
				sendJson(ex, 200, bool("deleted", true));
				return;
			}
		}
		if (what.equals("export") && seg.length == 4 && get) {
			export(ex, id, seg[3]);
			return;
		}
		throw new HttpError(404, "unknown API endpoint: " + method + " /api/" + String.join("/", seg));
	}

	// ---- projects -----------------------------------------------------------------------------------------

	private JsonObject projectJson(String id, JsonObject model) throws IOException {
		JsonObject o = new JsonObject();
		o.addProperty("id", id);
		o.addProperty("path", store.dir(id).toString());
		o.add("model", model);
		LuaGenerator.Result gen = LuaGenerator.generate(model);
		o.add("generated", generatedJson(gen));
		o.addProperty("custom", store.readText(id, ProjectStore.CUSTOM));
		o.add("textures", store.textures(id));
		return o;
	}

	private static JsonObject generatedJson(LuaGenerator.Result gen) {
		JsonObject o = new JsonObject();
		o.addProperty("lua", gen.lua);
		o.add("lineMap", gen.lineMap);
		JsonArray w = new JsonArray();
		gen.warnings.forEach(w::add);
		o.add("warnings", w);
		return o;
	}

	private static boolean reveal(Path dir) {
		try {
			if (java.awt.GraphicsEnvironment.isHeadless() || !java.awt.Desktop.isDesktopSupported()) {
				return false;
			}
			java.awt.Desktop.getDesktop().open(dir.toFile());
			return true;
		} catch (IOException | RuntimeException | LinkageError e) {
			return false;
		}
	}

	/** Runs the same code as {@code luacraft validate <project> --json}. */
	JsonObject validate(String id) throws IOException {
		Path dir = store.dir(id);
		if (!Files.isDirectory(dir)) {
			throw new ProjectStore.NotFound("no such project: " + id);
		}
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		int code = Main.run(new String[] {"validate", dir.toString(), "--json"}, new PrintStream(buf, true, StandardCharsets.UTF_8), childEnv());
		JsonObject result = null;
		for (String line : buf.toString(StandardCharsets.UTF_8).split("\\R")) {
			if (line.startsWith("{")) {
				try {
					JsonObject o = JsonParser.parseString(line).getAsJsonObject();
					if (o.has("event") && (o.get("event").getAsString().equals("validate") || o.get("event").getAsString().equals("error"))) {
						result = o;
					}
				} catch (JsonParseException ignored) {
					// not a result line
				}
			}
		}
		if (result == null) {
			result = new JsonObject();
			result.addProperty("ok", false);
			JsonArray errs = new JsonArray();
			errs.add("validation produced no result (exit code " + code + ")");
			result.add("errors", errs);
		}
		if (result.get("event").getAsString().equals("error")) {
			JsonArray errs = new JsonArray();
			errs.add(result.get("message").getAsString());
			result.addProperty("ok", false);
			result.add("errors", errs);
		}
		result.addProperty("exitCode", code);
		result.add("lineMap", LuaGenerator.generate(store.load(id)).lineMap);
		return result;
	}

	private void export(HttpExchange ex, String id, String kind) throws IOException {
		if (kind.equals("mod.zip")) {
			ByteArrayOutputStream bos = new ByteArrayOutputStream();
			store.zipMod(id, bos);
			download(ex, id + ".zip", bos.toByteArray());
		} else if (kind.equals("pack.zip")) {
			Path tmp = Files.createTempFile("luacraft-pack-", ".zip");
			try {
				ByteArrayOutputStream buf = new ByteArrayOutputStream();
				int code = Main.run(new String[] {"pack", store.dir(id).toString(), "-o", tmp.toString(), "--json"}, new PrintStream(buf, true, StandardCharsets.UTF_8), childEnv());
				if (code != 0) {
					throw new HttpError(422, "could not generate the pack: " + buf.toString(StandardCharsets.UTF_8).trim());
				}
				download(ex, id + "-resourcepack.zip", Files.readAllBytes(tmp));
			} finally {
				Files.deleteIfExists(tmp);
			}
		} else {
			throw new HttpError(404, "unknown export type " + kind);
		}
	}

	private static void download(HttpExchange ex, String filename, byte[] data) throws IOException {
		ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + filename + "\"");
		sendBytes(ex, 200, "application/zip", data);
	}

	// ---- launch / setup -----------------------------------------------------------------------------------

	private void launch(HttpExchange ex, String id) throws IOException {
		JsonObject req = body(ex);
		String side = string(req, "side") == null ? "client" : string(req, "side");
		if (!side.equals("client") && !side.equals("server")) {
			throw new HttpError(400, "side must be client or server");
		}
		RunManager.Run active = runs.activeOfKind("launch");
		if (active != null) {
			JsonObject e = error("A game is already running (" + active.project + "). Stop it first.");
			e.addProperty("runId", active.id);
			sendJson(ex, 409, e);
			return;
		}
		JsonObject model = store.load(id);
		store.save(id, model);
		if (!bool(req, "skipValidation")) {
			JsonObject v = validate(id);
			if (!v.get("ok").getAsBoolean()) {
				JsonObject e = error("The mod has errors. Fix them first (see Problems).");
				e.add("validate", v);
				sendJson(ex, 422, e);
				return;
			}
		}
		List<String> a = new ArrayList<>();
		a.add(side.equals("server") ? "server" : "run");
		a.add(store.dir(id).toString());
		a.add("--json");
		if (config.home != null) {
			a.add("--home");
			a.add(config.home.toString());
		}
		String memory = string(req, "memory");
		if (memory != null && memory.matches("\\d+[MmGg]")) {
			a.add("--memory");
			a.add(memory);
		}
		String username = string(req, "username");
		if (username != null && username.matches("[A-Za-z0-9_]{1,16}") && side.equals("client")) {
			a.add("--username");
			a.add(username);
		}
		if (side.equals("server")) {
			if (!bool(req, "eula")) {
				throw new HttpError(400, "Running a server needs eula=true (you accept https://aka.ms/MinecraftEULA)");
			}
			a.add("--eula");
			if (bool(req, "smoke")) {
				a.add("--smoke");
				a.add("--smoke-timeout");
				a.add(String.valueOf(req.has("smokeTimeout") ? req.get("smokeTimeout").getAsInt() : 300));
				for (String c : strings(req, "commands")) {
					a.add("--command");
					a.add(c);
				}
				for (String c : strings(req, "expect")) {
					a.add("--expect");
					a.add(c);
				}
			}
		}
		if (bool(req, "strictHooks")) {
			a.add("--strict-hooks");
		}
		if (bool(req, "dryRun")) {
			a.add("--dry-run");
		}
		RunManager.Run run = runs.start("launch", id, List.of(a));
		JsonObject out = run.toJson();
		out.addProperty("side", side);
		sendJson(ex, 202, out);
	}

	private JsonObject startSetup(JsonObject req) {
		RunManager.Run active = runs.activeOfKind("setup");
		if (active != null) {
			return active.toJson();
		}
		boolean server = "server".equals(string(req, "side"));
		List<List<String>> steps = new ArrayList<>();
		JsonObject st = status(true);
		if (!st.getAsJsonObject("java").get("ok").getAsBoolean()) {
			List<String> j = new ArrayList<>(List.of("java", "--install", "--json"));
			addHome(j);
			steps.add(j);
		}
		List<String> s = new ArrayList<>(List.of("setup", "--json"));
		if (server) {
			s.add("--server");
		}
		addHome(s);
		steps.add(s);
		return runs.start("setup", null, steps).toJson();
	}

	private void addHome(List<String> args) {
		if (config.home != null) {
			args.add("--home");
			args.add(config.home.toString());
		}
	}

	// ---- status -------------------------------------------------------------------------------------------

	private Map<String, String> childEnv() {
		Map<String, String> env = new HashMap<>(System.getenv());
		env.putAll(config.childEnv);
		if (config.libDir != null) {
			env.put("LUACRAFT_LIB_DIR", config.libDir.toString());
		}
		if (config.runtimeDir != null) {
			env.put("LUACRAFT_RUNTIME_DIR", config.runtimeDir.toString());
		}
		if (config.home != null) {
			env.put("LUACRAFT_HOME", config.home.toString());
		}
		return env;
	}

	private synchronized JsonObject status(boolean refresh) {
		long now = System.currentTimeMillis();
		if (!refresh && cachedStatus != null && now - cachedStatusAt < 15_000) {
			return withRuns(cachedStatus.deepCopy());
		}
		Map<String, String> env = childEnv();
		Dirs dirs = new Dirs(os, env, java.nio.file.FileSystems.getDefault(), System.getProperty("user.home"));
		JsonObject o = new JsonObject();
		o.addProperty("version", LuaCraft.VERSION);
		o.addProperty("minecraft", LuaCraft.MINECRAFT_VERSION);
		o.addProperty("os", os.toString());
		o.addProperty("home", dirs.luacraftHome().toString());
		o.addProperty("projectsDir", store.root().toString());

		JsonObject java = new JsonObject();
		JsonArray rts = new JsonArray();
		boolean javaOk = false;
		try {
			for (JavaLocator.Candidate c : new JavaLocator(os, dirs, env).findAll(null)) {
				JsonObject j = new JsonObject();
				j.addProperty("path", c.executable.toString());
				j.addProperty("major", c.major);
				j.addProperty("source", c.source);
				rts.add(j);
				javaOk |= c.major >= 21;
			}
		} catch (RuntimeException e) {
			java.addProperty("error", e.toString());
		}
		java.addProperty("required", 21);
		java.addProperty("ok", javaOk);
		java.add("runtimes", rts);
		o.add("java", java);

		Path cache = dirs.luacraftHome().resolve("cache");
		JsonObject game = new JsonObject();
		boolean client = Files.isRegularFile(cache.resolve("mapped").resolve(LuaCraft.MINECRAFT_VERSION).resolve("client-mojmap.jar"))
				&& Files.isDirectory(cache.resolve("assets").resolve("indexes"));
		boolean server = Files.isRegularFile(cache.resolve("mapped").resolve(LuaCraft.MINECRAFT_VERSION).resolve("server-mojmap.jar"));
		game.addProperty("client", client);
		game.addProperty("server", server);
		o.add("game", game);

		JsonObject dist = new JsonObject();
		try {
			Distribution.locate(env);
			dist.addProperty("ok", true);
		} catch (IOException | RuntimeException e) {
			dist.addProperty("ok", false);
			dist.addProperty("error", e.getMessage());
		}
		o.add("distribution", dist);

		JsonObject ready = new JsonObject();
		ready.addProperty("client", javaOk && client);
		ready.addProperty("server", javaOk && server);
		o.add("ready", ready);
		cachedStatus = o;
		cachedStatusAt = now;
		return withRuns(o.deepCopy());
	}

	private JsonObject withRuns(JsonObject o) {
		RunManager.Run launch = runs.activeOfKind("launch");
		RunManager.Run setup = runs.activeOfKind("setup");
		if (launch != null) {
			o.add("activeLaunch", launch.toJson());
		}
		if (setup != null) {
			o.add("activeSetup", setup.toJson());
		}
		return o;
	}

	// ---- SSE ----------------------------------------------------------------------------------------------

	private void stream(HttpExchange ex, RunManager.Run run, Map<String, String> query) throws IOException {
		ex.getResponseHeaders().set("Content-Type", "text/event-stream; charset=utf-8");
		ex.getResponseHeaders().set("Cache-Control", "no-cache");
		ex.sendResponseHeaders(200, 0);
		OutputStream out = ex.getResponseBody();
		int index = query.containsKey("from") ? Math.max(Integer.parseInt(query.get("from")), run.firstIndex()) : run.firstIndex();
		try {
			while (true) {
				List<String> batch = run.await(index, 15_000);
				if (batch.isEmpty()) {
					if (!run.running()) {
						break;
					}
					out.write(": keep-alive\n\n".getBytes(StandardCharsets.UTF_8));
					out.flush();
					continue;
				}
				StringBuilder sb = new StringBuilder();
				for (String line : batch) {
					sb.append("id: ").append(index++).append("\ndata: ").append(line).append("\n\n");
				}
				out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
				out.flush();
				if (!run.running() && run.await(index, 0).isEmpty()) {
					break;
				}
			}
		} catch (IOException clientGone) {
			// the browser closed the stream
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	// ---- static files -------------------------------------------------------------------------------------

	private static final Set<String> STATIC = Set.of("app.js", "style.css", "favicon.svg", "lua-editor.js", "textures.js");

	private void serveStatic(HttpExchange ex, String path) throws IOException {
		if (!ex.getRequestMethod().equals("GET")) {
			throw new HttpError(405, "method not allowed");
		}
		String name = path.equals("/") ? "index.html" : path.substring(1);
		if (!name.equals("index.html") && !STATIC.contains(name)) {
			throw new HttpError(404, "not found");
		}
		try (InputStream in = EditorServer.class.getResourceAsStream("/editor/web/" + name)) {
			if (in == null) {
				throw new HttpError(404, "not found");
			}
			byte[] data = in.readAllBytes();
			String type = name.endsWith(".html") ? "text/html; charset=utf-8" : name.endsWith(".js") ? "text/javascript; charset=utf-8"
					: name.endsWith(".css") ? "text/css; charset=utf-8" : "image/svg+xml";
			if (name.equals("index.html")) {
				data = new String(data, StandardCharsets.UTF_8).replace("__EDITOR_TOKEN__", token).getBytes(StandardCharsets.UTF_8);
			}
			ex.getResponseHeaders().set("Cache-Control", "no-store");
			ex.getResponseHeaders().set("Content-Security-Policy", "default-src 'self'; img-src 'self' data: blob:; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'");
			sendBytes(ex, 200, type, data);
		}
	}

	// ---- helpers ------------------------------------------------------------------------------------------

	private static Map<String, String> query(String raw) {
		Map<String, String> q = new HashMap<>();
		if (raw != null) {
			for (String part : raw.split("&")) {
				int eq = part.indexOf('=');
				if (eq > 0) {
					q.put(URLDecoder.decode(part.substring(0, eq), StandardCharsets.UTF_8), URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8));
				}
			}
		}
		return q;
	}

	private static byte[] readBody(HttpExchange ex, int limit) throws IOException {
		byte[] b = ex.getRequestBody().readNBytes(limit + 1);
		if (b.length > limit) {
			throw new HttpError(413, "request body too large");
		}
		return b;
	}

	private static JsonObject body(HttpExchange ex) throws IOException {
		byte[] b = readBody(ex, MAX_JSON);
		if (b.length == 0) {
			return new JsonObject();
		}
		JsonElement e = JsonParser.parseString(new String(b, StandardCharsets.UTF_8));
		if (!e.isJsonObject()) {
			throw new HttpError(400, "expected a JSON object");
		}
		return e.getAsJsonObject();
	}

	private static String string(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e == null || e.isJsonNull() ? null : e.getAsString();
	}

	private static boolean bool(JsonObject o, String k) {
		JsonElement e = o.get(k);
		return e != null && !e.isJsonNull() && e.getAsBoolean();
	}

	private static List<String> strings(JsonObject o, String k) {
		List<String> out = new ArrayList<>();
		if (o.has(k) && o.get(k).isJsonArray()) {
			for (JsonElement e : o.getAsJsonArray(k)) {
				out.add(e.getAsString());
			}
		}
		return out;
	}

	private static JsonObject bool(String key, boolean v) {
		JsonObject o = new JsonObject();
		o.addProperty(key, v);
		return o;
	}

	private static void sendJson(HttpExchange ex, int code, JsonElement body) throws IOException {
		sendBytes(ex, code, "application/json; charset=utf-8", Json.COMPACT.toJson(body).getBytes(StandardCharsets.UTF_8));
	}

	private static void sendText(HttpExchange ex, int code, String text) throws IOException {
		sendBytes(ex, code, "text/plain; charset=utf-8", text.getBytes(StandardCharsets.UTF_8));
	}

	private static void sendBytes(HttpExchange ex, int code, String type, byte[] data) throws IOException {
		ex.getResponseHeaders().set("Content-Type", type);
		ex.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
		ex.sendResponseHeaders(code, data.length == 0 ? -1 : data.length);
		if (data.length > 0) {
			try (OutputStream os = ex.getResponseBody()) {
				os.write(data);
			}
		}
	}
}
