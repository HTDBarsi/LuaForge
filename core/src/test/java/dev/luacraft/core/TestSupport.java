package dev.luacraft.core;

import dev.luacraft.core.bridge.ContentSink;
import dev.luacraft.core.bridge.GameHost;
import dev.luacraft.core.manifest.LuaMod;
import dev.luacraft.core.manifest.ModManifest;
import dev.luacraft.core.runtime.LuaRuntime;
import dev.luacraft.core.runtime.ModContext;
import dev.luacraft.core.runtime.ModLogger;
import dev.luacraft.core.source.MemoryModSource;

import java.util.ArrayList;
import java.util.List;

final class TestSupport {
	final List<String> logs = new ArrayList<>();
	final ModLogger logger = (level, source, message) -> logs.add(level + " [" + source + "] " + message);
	final LuaRuntime runtime;

	TestSupport() {
		this(ContentSink.NOOP);
	}

	TestSupport(ContentSink sink) {
		this.runtime = new LuaRuntime(logger, GameHost.NONE, sink);
	}

	static LuaMod mod(String id, String mainLua) throws Exception {
		return mod(id, new MemoryModSource(id).put("scripts/main.lua", mainLua));
	}

	static LuaMod mod(String id, MemoryModSource src) throws Exception {
		String json = "{\"id\":\"" + id + "\",\"version\":\"1.0.0\",\"entrypoints\":{\"main\":\"scripts/main.lua\"}}";
		src.put("mod.json", json);
		return new LuaMod(ModManifest.parse(json, id), src);
	}

	/** Loads and runs the main entrypoint of a single mod. */
	ModContext run(String id, String lua) throws Exception {
		LuaMod m = mod(id, lua);
		ModContext ctx = runtime.create(m);
		runtime.runEntrypoint(ctx, "main");
		return ctx;
	}

	boolean logged(String fragment) {
		return logs.stream().anyMatch(l -> l.contains(fragment));
	}
}
