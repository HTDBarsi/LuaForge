package dev.luacraft.loader;

import dev.luacraft.core.LuaCraft;
import dev.luacraft.core.assets.GeneratedPack;
import dev.luacraft.core.assets.PackGenerator;
import dev.luacraft.core.manifest.LuaMod;
import dev.luacraft.core.manifest.ModDiscovery;
import dev.luacraft.core.runtime.LuaRuntime;
import dev.luacraft.core.runtime.ModContext;
import dev.luacraft.core.runtime.ModLogger;
import dev.luacraft.loader.host.McHost;
import dev.luacraft.loader.host.Registrar;
import net.minecraft.server.MinecraftServer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Singleton holding the Lua runtime and discovered mods for this game process. */
public final class LuaCraftLoader {
	public static final Logger LOG = LogManager.getLogger("LuaCraft");
	private static LuaCraftLoader instance;

	public final LoaderConfig config;
	public final LuaRuntime runtime;
	public final McHost host;
	public final Registrar registrar;
	public final List<LuaMod> mods = new ArrayList<>();
	public GeneratedPack pack;
	public volatile MinecraftServer server;
	private final Supplier<List<String>> hookReport;
	private boolean contentLoaded;
	private long serverTicks;
	private boolean serverStartedFired;

	private LuaCraftLoader(LoaderConfig config, Supplier<List<String>> hookReport) {
		this.config = config;
		this.hookReport = hookReport;
		ModLogger logger = (level, source, message) -> {
			String line = "[" + source + "] " + message;
			switch (level) {
				case DEBUG: LOG.debug(line); break;
				case WARN: LOG.warn(line); break;
				case ERROR: LOG.error(line); break;
				default: LOG.info(line);
			}
		};
		this.host = new McHost(this);
		this.registrar = new Registrar(this);
		this.runtime = new LuaRuntime(logger, host, registrar);
	}

	public static LuaCraftLoader get() {
		return instance;
	}

	static void init(LoaderConfig config, Supplier<List<String>> hookReport) {
		instance = new LuaCraftLoader(config, hookReport);
		instance.discover();
	}

	private void discover() {
		LOG.info("LuaCraft {} (API {}) starting on {} for Minecraft {}", LuaCraft.VERSION, LuaCraft.API_VERSION, config.side, config.minecraftVersion);
		ModDiscovery.Result r = ModDiscovery.discover(config.modDirs, config.modPaths);
		r.warnings.forEach(LOG::warn);
		r.errors.forEach(e -> LOG.error("Cannot load mod: {}", e));
		mods.addAll(r.mods);
		LOG.info("Found {} Lua mod(s): {}", mods.size(), mods.stream().map(m -> m.id() + "@" + m.manifest.version).toList());
	}

	/** Runs all mods' entrypoints; called right before Minecraft's registries freeze. */
	public void loadContent() {
		if (contentLoaded) {
			return;
		}
		contentLoaded = true;
		net.minecraft.SharedConstants.CHECK_DATA_FIXER_SCHEMA = false;
		String entry = config.isClient() ? "client" : "server";
		for (LuaMod mod : mods) {
			ModContext ctx = runtime.create(mod);
			LOG.info("Loading Lua mod {} {} [{}]", mod.manifest.name, mod.manifest.version, mod.id());
			boolean ok = runtime.runEntrypoint(ctx, "main");
			if (ok) {
				runtime.runEntrypoint(ctx, entry);
			}
		}
		registrar.finishRegistration(mods);
		pack = PackGenerator.generate(mods, runtime.content);
		pack.warnings.forEach(LOG::warn);
		LOG.info("Registered {} item(s), {} block(s), {} entity type(s), {} command(s), {} recipe(s); generated {} pack files",
				runtime.content.items.size(), runtime.content.blocks.size(), runtime.content.entities.size(),
				runtime.content.commands.size(), runtime.content.recipes.size(), pack.files.size());
	}

	/** At startup only hard problems matter; hooks on classes that are not loaded yet are applied when they load. */
	public void reportHookProblems() {
		for (String l : hookReport.get()) {
			String[] p = l.split("\\|", 2);
			if (p[0].equals("problem")) {
				LOG.error("Hook problem: {}", p[1]);
			}
		}
	}

	/** Logged at shutdown: which hooks were exercised during this session. */
	public void reportHookSummary() {
		List<String> applied = new ArrayList<>();
		List<String> pending = new ArrayList<>();
		for (String l : hookReport.get()) {
			String[] p = l.split("\\|");
			if (p[0].equals("problem")) {
				LOG.error("Hook problem: {}", p[1]);
			} else if (p[0].equals("applied")) {
				applied.add(p[1]);
			} else if (p[0].equals("unapplied") && (p[1].equals("both") || p[1].equals(config.side))) {
				pending.add(p[2]);
			}
		}
		LOG.info("LuaCraft hooks: {} applied, {} not exercised in this session", applied.size(), pending.size());
		pending.forEach(h -> LOG.debug("Hook not exercised: {}", h));
		if (config.strictHooks && !pending.isEmpty()) {
			LOG.warn("--strict-hooks: {} hook(s) were never applied: {}", pending.size(), pending);
		}
	}

	public boolean serverStartedFired() {
		return serverStartedFired;
	}

	public void markServerStarted() {
		serverStartedFired = true;
	}

	public long nextServerTick() {
		return ++serverTicks;
	}
}
