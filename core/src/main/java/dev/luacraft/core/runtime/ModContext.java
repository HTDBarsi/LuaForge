package dev.luacraft.core.runtime;

import dev.luacraft.core.manifest.LuaMod;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LuaValue;

import java.util.HashMap;
import java.util.Map;

/** Runtime state of one loaded mod: its sandbox environment and bookkeeping. */
public final class ModContext {
	private final LuaRuntime runtime;
	public final LuaMod mod;
	public final Globals env;
	final Map<String, LuaValue> requireCache = new HashMap<>();
	private boolean failed;
	/** Name of the entrypoint currently running ({@code main}, {@code client}, {@code server}) or {@code null}. */
	String phase;

	ModContext(LuaRuntime runtime, LuaMod mod, Globals env) {
		this.env = env;
		this.runtime = runtime;
		this.mod = mod;
	}

	public LuaRuntime runtime() {
		return runtime;
	}

	public String id() {
		return mod.id();
	}

	public boolean failed() {
		return failed;
	}

	void markFailed() {
		failed = true;
	}

	public String phase() {
		return phase;
	}
}
