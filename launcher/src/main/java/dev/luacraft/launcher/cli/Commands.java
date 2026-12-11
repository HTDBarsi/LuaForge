package dev.luacraft.launcher.cli;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luacraft.core.LuaCraft;
import dev.luacraft.core.assets.GeneratedPack;
import dev.luacraft.core.assets.PackGenerator;
import dev.luacraft.core.manifest.LuaMod;
import dev.luacraft.core.manifest.ManifestException;
import dev.luacraft.core.manifest.ModDiscovery;
import dev.luacraft.core.runtime.LuaRuntime;
import dev.luacraft.core.runtime.ModContext;
import dev.luacraft.core.runtime.ModLogger;
import dev.luacraft.launcher.install.Downloader;
import dev.luacraft.launcher.install.GameInstaller;
import dev.luacraft.launcher.install.InstalledGame;
import dev.luacraft.launcher.install.Side;
import dev.luacraft.launcher.java.JavaDownloader;
import dev.luacraft.launcher.java.JavaLocator;
import dev.luacraft.launcher.run.Distribution;
import dev.luacraft.launcher.run.GameProcess;
import dev.luacraft.launcher.run.LaunchBuilder;
import dev.luacraft.launcher.run.LaunchOptions;
import dev.luacraft.launcher.run.LaunchPlan;
import dev.luacraft.launcher.util.Dirs;
import dev.luacraft.launcher.util.Json;
import dev.luacraft.launcher.util.Os;
import dev.luacraft.launcher.util.Reporter;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Implementations of the CLI commands. */
final class Commands {
	private static final int MIN_JAVA = 21;

	private final PrintStream out;
	private final Reporter reporter;
	private final boolean json;
	private final Map<String, String> env;
	private final Os os = Os.detect();
	private Dirs dirs = Dirs.system();

	Commands(PrintStream out, Reporter reporter, boolean json, Map<String, String> env) {
		this.out = out;
		this.reporter = reporter;
		this.json = json;
		this.env = env;
	}

	private void applyHome(Args a) {
		String home = a.value("home");
		if (home != null) {
			dirs = new Dirs(os, Map.of("LUACRAFT_HOME", home), java.nio.file.FileSystems.getDefault(), System.getProperty("user.home"));
		}
	}

	private static final java.util.Set<String> FLAGS = Main.set("strict-hooks", "dry-run", "eula", "smoke", "no-java-download", "install", "server", "client", "no-assets", "no-open");
	private static final java.util.Set<String> VALUED = Main.set("java", "version", "game-dir", "username", "memory", "jvm-arg", "arg", "command", "expect", "smoke-timeout", "home", "out", "name", "port", "projects");

	private void print(JsonObject o) {
		out.println(Json.COMPACT.toJson(o));
	}

	private void result(String event, JsonObject data, String humanLine) {
		if (json) {
			data.addProperty("event", event);
			print(data);
		} else if (humanLine != null) {
			out.println(humanLine);
		}
	}

	private List<Path> modArgs(Args a, int min) {
		if (a.positional.size() < min) {
			throw new Args.UsageException("expected " + (min == 1 ? "at least one mod folder or zip" : "arguments"));
		}
		List<Path> mods = new ArrayList<>();
		for (String p : a.positional) {
			Path path = Path.of(p).toAbsolutePath().normalize();
			if (!Files.exists(path)) {
				throw new Main.CommandFailure("mod", "mod not found: " + path);
			}
			mods.add(path);
		}
		return mods;
	}

	/** Every mod opened by this command; zip handles are released in {@link #closeMods()} (Windows cannot delete open files). */
	private final List<LuaMod> opened = new ArrayList<>();

	void closeMods() {
		for (LuaMod m : opened) {
			try {
				m.source.close();
			} catch (IOException ignored) {
				// already closed or gone
			}
		}
		opened.clear();
	}

	private List<LuaMod> openMods(List<Path> paths) {
		List<LuaMod> mods = new ArrayList<>();
		for (Path p : paths) {
			try {
				LuaMod m = ModDiscovery.open(p);
				opened.add(m);
				mods.add(m);
			} catch (ManifestException | IOException e) {
				throw new Main.CommandFailure("mod", e.getMessage());
			}
		}
		return mods;
	}

	int run(List<String> argv, boolean server) throws Exception {
		Args a = Args.parse(argv, FLAGS, VALUED);
		applyHome(a);
		List<Path> modPaths = modArgs(a, 1);
		List<LuaMod> mods = openMods(modPaths);

		LaunchOptions o = new LaunchOptions();
		o.side = server ? Side.SERVER : Side.CLIENT;
		o.minecraftVersion = a.value("version") != null ? a.value("version") : LuaCraft.MINECRAFT_VERSION;
		o.mods.addAll(modPaths);
		o.javaPath = a.value("java");
		o.memory = a.value("memory");
		if (a.value("username") != null) {
			o.username = a.value("username");
		}
		o.extraJvmArgs.addAll(a.values("jvm-arg"));
		o.extraGameArgs.addAll(a.values("arg"));
		o.strictHooks = a.flag("strict-hooks");
		o.acceptEula = a.flag("eula");
		o.smoke = a.flag("smoke");
		o.dryRun = a.flag("dry-run");
		o.serverCommands.addAll(a.values("command"));
		o.expectLines.addAll(a.values("expect"));
		if (a.value("smoke-timeout") != null) {
			o.smokeTimeoutSeconds = Integer.parseInt(a.value("smoke-timeout"));
		}
		Path instance = a.value("game-dir") != null ? Path.of(a.value("game-dir")).toAbsolutePath()
				: dirs.luacraftHome().resolve("instances").resolve(mods.get(0).id() + (server ? "-server" : ""));
		o.gameDir = instance;
		if (o.smoke && !server) {
			throw new Args.UsageException("--smoke is only available for `luacraft server`");
		}

		Distribution dist = Distribution.locate(env);
		int javaMajor = 0;
		Path javaExe = resolveJava(o.javaPath, !a.flag("no-java-download"));
		javaMajor = new JavaLocator(os, dirs, env).detectMajor(javaExe.getParent().getParent());

		InstalledGame game = installer().install(o.minecraftVersion, o.side, o.side == Side.CLIENT);
		if (javaMajor > 0 && javaMajor < game.version.javaMajor()) {
			throw new Main.CommandFailure("java", "Minecraft " + o.minecraftVersion + " needs Java " + game.version.javaMajor() + " but " + javaExe + " is Java " + javaMajor);
		}

		LaunchPlan plan = new LaunchBuilder(os).build(game, o, dist, javaExe, javaMajor, instance, dirs.luacraftHome());
		JsonObject info = plan.toJson();
		info.addProperty("side", o.side.key());
		info.addProperty("instance", instance.toString());
		info.addProperty("minecraftVersion", o.minecraftVersion);
		JsonArray ms = new JsonArray();
		mods.forEach(m -> ms.add(m.id() + "@" + m.manifest.version));
		info.add("mods", ms);
		if (o.dryRun) {
			result("plan", info, "Launch plan (dry run):\n  java: " + plan.java + " (Java " + plan.javaMajor + ")\n  command: "
					+ String.join(" ", plan.command) + "\n  instance: " + instance + "\n  descriptor: " + plan.descriptor);
			return 0;
		}
		mods.forEach(m -> {
			try {
				m.source.close();
			} catch (IOException ignored) {
				// handles are reopened by the game
			}
		});
		if (server) {
			prepareServer(instance, o);
		}
		result("launch", info, "Starting " + o.side.key() + " with " + mods.size() + " Lua mod(s)...");
		return new GameProcess(out, json).run(plan, o);
	}

	private void prepareServer(Path instance, LaunchOptions o) throws IOException {
		Files.createDirectories(instance);
		Path eula = instance.resolve("eula.txt");
		if (o.acceptEula) {
			Files.writeString(eula, "eula=true\n");
		} else if (!Files.isRegularFile(eula) || !Files.readString(eula).contains("eula=true")) {
			throw new Main.CommandFailure("eula", "The Minecraft EULA (https://aka.ms/MinecraftEULA) has not been accepted. Re-run with --eula to accept it for " + instance);
		}
		Path props = instance.resolve("server.properties");
		if (!Files.isRegularFile(props)) {
			Files.writeString(props, String.join("\n",
					"online-mode=false", "spawn-protection=0", "view-distance=4",
					"simulation-distance=4", "motd=LuaCraft dev server", "enable-command-block=true", "max-tick-time=-1",
					"sync-chunk-writes=false", "").replace("\n", System.lineSeparator()));
		}
	}

	private Path resolveJava(String explicit, boolean allowDownload) throws IOException, InterruptedException {
		JavaLocator locator = new JavaLocator(os, dirs, env);
		JavaLocator.Candidate c = locator.find(explicit, MIN_JAVA);
		if (c != null) {
			reporter.info("Using Java " + c.major + " from " + c.source + ": " + c.executable);
			return c.executable;
		}
		if (explicit != null) {
			throw new Main.CommandFailure("java", "--java " + explicit + " is not a Java " + MIN_JAVA + "+ runtime");
		}
		if (!allowDownload) {
			throw new Main.CommandFailure("java", "No Java " + MIN_JAVA + "+ found. Install it (https://adoptium.net/) or pass --java <path>.");
		}
		Path home = new JavaDownloader(os, dirs, reporter).install(MIN_JAVA);
		return home.resolve("bin").resolve(os.exe("java"));
	}

	private GameInstaller installer() {
		List<Path> alt = new ArrayList<>();
		Path official = dirs.officialMinecraftDir();
		if (Files.isDirectory(official)) {
			alt.add(official);
		}
		return new GameInstaller(dirs.luacraftHome().resolve("cache"), os, new Downloader(), reporter, alt);
	}

	int editor(List<String> argv) throws Exception {
		Args a = Args.parse(argv, FLAGS, VALUED);
		applyHome(a);
		dev.luacraft.launcher.editor.EditorConfig cfg = new dev.luacraft.launcher.editor.EditorConfig();
		cfg.projects = a.value("projects") != null ? Path.of(a.value("projects")).toAbsolutePath() : dirs.luacraftHome().resolve("projects");
		if (a.value("home") != null) {
			cfg.home = Path.of(a.value("home")).toAbsolutePath();
		}
		boolean explicitPort = a.value("port") != null;
		cfg.port = explicitPort ? Integer.parseInt(a.value("port")) : 4317;
		dev.luacraft.launcher.editor.EditorServer server = new dev.luacraft.launcher.editor.EditorServer(cfg);
		try {
			server.start();
		} catch (java.net.BindException busy) {
			if (explicitPort) {
				throw new Main.CommandFailure("editor", "port " + cfg.port + " is already in use");
			}
			cfg.port = 0;
			server = new dev.luacraft.launcher.editor.EditorServer(cfg);
			server.start();
		}
		JsonObject o = new JsonObject();
		o.addProperty("url", server.url());
		o.addProperty("projects", cfg.projects.toString());
		result("editor", o, "LuaCraft editor is running at " + server.url() + "\nProjects are stored in " + cfg.projects + "\nPress Ctrl+C to stop.");
		out.flush();
		if (!a.flag("no-open") && !java.awt.GraphicsEnvironment.isHeadless() && java.awt.Desktop.isDesktopSupported()
				&& java.awt.Desktop.getDesktop().isSupported(java.awt.Desktop.Action.BROWSE)) {
			try {
				java.awt.Desktop.getDesktop().browse(java.net.URI.create(server.url()));
			} catch (IOException | RuntimeException e) {
				reporter.warn("Could not open a browser; open " + server.url() + " yourself.");
			}
		}
		dev.luacraft.launcher.editor.EditorServer running = server;
		Runtime.getRuntime().addShutdownHook(new Thread(running::stop));
		new java.util.concurrent.CountDownLatch(1).await();
		return 0;
	}

	int setup(List<String> argv) throws Exception {
		Args a = Args.parse(argv, FLAGS, VALUED);
		applyHome(a);
		String version = a.value("version") != null ? a.value("version") : LuaCraft.MINECRAFT_VERSION;
		boolean server = a.flag("server");
		InstalledGame g = installer().install(version, server ? Side.SERVER : Side.CLIENT, !server && !a.flag("no-assets"));
		JsonObject o = new JsonObject();
		o.addProperty("side", g.side.key());
		o.addProperty("minecraftVersion", version);
		o.addProperty("mappedJar", g.mappedJar.toString());
		o.addProperty("libraries", g.libraries.size());
		result("setup", o, "Minecraft " + version + " (" + g.side.key() + ") is ready: " + g.mappedJar);
		return 0;
	}

	int java(List<String> argv) throws Exception {
		Args a = Args.parse(argv, FLAGS, VALUED);
		applyHome(a);
		JavaLocator locator = new JavaLocator(os, dirs, env);
		if (a.flag("install")) {
			Path home = new JavaDownloader(os, dirs, reporter).install(MIN_JAVA);
			reporter.info("Installed Java " + MIN_JAVA + " at " + home);
		}
		List<JavaLocator.Candidate> found = locator.findAll(a.value("java"));
		JsonArray arr = new JsonArray();
		StringBuilder human = new StringBuilder("Java runtimes found:");
		for (JavaLocator.Candidate c : found) {
			JsonObject j = new JsonObject();
			j.addProperty("path", c.executable.toString());
			j.addProperty("major", c.major);
			j.addProperty("source", c.source);
			j.addProperty("usable", c.major >= MIN_JAVA);
			arr.add(j);
			human.append("\n  Java ").append(c.major).append(c.major >= MIN_JAVA ? "  " : " (too old)  ").append(c.executable).append("  [").append(c.source).append("]");
		}
		if (found.isEmpty()) {
			human.append("\n  (none) - run `luacraft java --install` or install Java 21 from https://adoptium.net/");
		}
		JsonObject o = new JsonObject();
		o.add("runtimes", arr);
		o.addProperty("required", MIN_JAVA);
		result("java", o, human.toString());
		return found.stream().anyMatch(c -> c.major >= MIN_JAVA) ? 0 : 1;
	}

	int paths(List<String> argv) {
		Args a = Args.parse(argv, FLAGS, VALUED);
		applyHome(a);
		JsonObject o = new JsonObject();
		o.addProperty("os", os.toString());
		o.addProperty("home", dirs.luacraftHome().toString());
		o.addProperty("instances", dirs.luacraftHome().resolve("instances").toString());
		o.addProperty("cache", dirs.luacraftHome().resolve("cache").toString());
		o.addProperty("runtimes", dirs.luacraftHome().resolve("runtimes").toString());
		o.addProperty("officialMinecraft", dirs.officialMinecraftDir().toString());
		result("paths", o, "home:       " + o.get("home").getAsString() + "\ninstances:  " + o.get("instances").getAsString()
				+ "\ncache:      " + o.get("cache").getAsString() + "\nruntimes:   " + o.get("runtimes").getAsString()
				+ "\n.minecraft: " + o.get("officialMinecraft").getAsString());
		return 0;
	}

	int validate(List<String> argv) {
		Args a = Args.parse(argv, FLAGS, VALUED);
		List<Path> paths = modArgs(a, 1);
		List<String> logs = new ArrayList<>();
		JsonArray errors = new JsonArray();
		JsonArray warnings = new JsonArray();
		JsonArray modsJson = new JsonArray();
		ModLogger logger = (level, source, message) -> {
			String line = "[" + level + "] [" + source + "] " + message;
			logs.add(line);
			if (level == ModLogger.Level.ERROR) {
				errors.add(line);
			} else if (level == ModLogger.Level.WARN) {
				warnings.add(line);
			}
		};
		LuaRuntime runtime = new LuaRuntime(logger, dev.luacraft.core.bridge.GameHost.NONE, dev.luacraft.core.bridge.ContentSink.NOOP);
		List<LuaMod> mods = new ArrayList<>();
		for (Path p : paths) {
			try {
				LuaMod m = ModDiscovery.open(p);
				opened.add(m);
				mods.add(m);
				modsJson.add(m.manifest.toJson());
			} catch (ManifestException | IOException e) {
				errors.add(e.getMessage());
			}
		}
		for (LuaMod m : mods) {
			ModContext ctx = runtime.create(m);
			boolean ok = runtime.runEntrypoint(ctx, "main");
			if (ok) {
				runtime.runEntrypoint(ctx, "server");
			}
		}
		GeneratedPack pack = PackGenerator.generate(mods, runtime.content);
		pack.warnings.forEach(w -> warnings.add(w));
		boolean ok = errors.isEmpty();
		JsonObject o = new JsonObject();
		o.addProperty("ok", ok);
		o.add("mods", modsJson);
		o.add("content", runtime.content.toJson());
		o.addProperty("generatedFiles", pack.files.size());
		o.add("errors", errors);
		o.add("warnings", warnings);
		StringBuilder human = new StringBuilder();
		for (String l : logs) {
			human.append(l).append('\n');
		}
		for (JsonElementString s : JsonElementString.of(errors)) {
			if (!logs.contains(s.value)) {
				human.append("[ERROR] ").append(s.value).append('\n');
			}
		}
		human.append(ok ? "OK" : "FAILED").append(": ").append(mods.size()).append(" mod(s), ")
				.append(runtime.content.items.size()).append(" item(s), ").append(runtime.content.blocks.size()).append(" block(s), ")
				.append(runtime.content.entities.size()).append(" entity type(s), ").append(runtime.content.commands.size())
				.append(" command(s), ").append(pack.files.size()).append(" generated pack file(s)");
		result("validate", o, human.toString());
		return ok ? 0 : 1;
	}

	/** Tiny helper to iterate JSON string arrays. */
	private static final class JsonElementString {
		final String value;

		JsonElementString(String value) {
			this.value = value;
		}

		static List<JsonElementString> of(JsonArray a) {
			List<JsonElementString> l = new ArrayList<>();
			a.forEach(e -> l.add(new JsonElementString(e.getAsString())));
			return l;
		}
	}

	int pack(List<String> argv) throws Exception {
		Args a = Args.parse(argv, FLAGS, VALUED);
		List<Path> paths = modArgs(a, 1);
		String outFile = a.value("out");
		if (outFile == null) {
			throw new Args.UsageException("pack needs -o <file.zip>");
		}
		List<LuaMod> mods = openMods(paths);
		LuaRuntime runtime = new LuaRuntime(ModLogger.stdout(), dev.luacraft.core.bridge.GameHost.NONE, dev.luacraft.core.bridge.ContentSink.NOOP);
		for (LuaMod m : mods) {
			ModContext ctx = runtime.create(m);
			if (runtime.runEntrypoint(ctx, "main")) {
				runtime.runEntrypoint(ctx, "server");
			}
		}
		GeneratedPack pack = PackGenerator.generate(mods, runtime.content);
		pack.writeZip(Path.of(outFile));
		JsonObject o = new JsonObject();
		o.addProperty("file", Path.of(outFile).toAbsolutePath().toString());
		o.addProperty("files", pack.files.size());
		result("pack", o, "Wrote " + pack.files.size() + " files to " + outFile + " (usable as both resource pack and data pack)");
		return 0;
	}

	int scaffold(List<String> argv) throws IOException {
		Args a = Args.parse(argv, FLAGS, VALUED);
		if (a.positional.size() != 1) {
			throw new Args.UsageException("new needs exactly one target directory");
		}
		Path dir = Path.of(a.positional.get(0)).toAbsolutePath().normalize();
		String id = a.value("name") != null ? a.value("name") : dir.getFileName().toString().toLowerCase().replaceAll("[^a-z0-9_]", "_");
		if (!id.matches("[a-z][a-z0-9_]{1,63}")) {
			throw new Main.CommandFailure("mod", "'" + id + "' is not a valid mod id (lowercase letters, digits, underscore; start with a letter). Use --name.");
		}
		if (Files.exists(dir.resolve("mod.json"))) {
			throw new Main.CommandFailure("mod", dir + " already contains a mod.json");
		}
		Files.createDirectories(dir.resolve("scripts"));
		Files.writeString(dir.resolve("mod.json"), "{\n  \"schema\": 1,\n  \"id\": \"" + id + "\",\n  \"version\": \"0.1.0\",\n  \"name\": \"" + id
				+ "\",\n  \"description\": \"A LuaCraft mod.\",\n  \"luacraft\": \">=0.1\",\n  \"minecraft\": \"1.21.11\",\n"
				+ "  \"entrypoints\": {\n    \"main\": \"scripts/main.lua\"\n  }\n}\n", StandardCharsets.UTF_8);
		Files.writeString(dir.resolve("scripts").resolve("main.lua"), "log.info(\"Hello from \" .. mod.id .. \" \" .. mod.version)\n\n"
				+ "luacraft.items.register(\"ruby\", {\n  name = \"Ruby\",\n  food = { nutrition = 4, saturation = 0.3 },\n})\n", StandardCharsets.UTF_8);
		JsonObject o = new JsonObject();
		o.addProperty("dir", dir.toString());
		o.addProperty("id", id);
		result("new", o, "Created mod '" + id + "' in " + dir + "\nTry:  luacraft validate \"" + dir + "\"   and   luacraft run \"" + dir + "\"");
		return 0;
	}
}
