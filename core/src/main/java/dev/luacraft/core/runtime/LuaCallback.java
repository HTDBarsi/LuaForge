package dev.luacraft.core.runtime;

import org.luaj.vm2.LuaFunction;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;

/** A Lua function registered by a mod (item use handler, event handler, ...). Calls are sandboxed and error-attributed. */
public final class LuaCallback {
	private static final int MAX_REPORTED_ERRORS = 10;

	public final ModContext mod;
	public final LuaFunction function;
	public final String label;
	private int errors;

	public LuaCallback(ModContext mod, LuaFunction function, String label) {
		this.mod = mod;
		this.function = function;
		this.label = label;
	}

	/** Calls the function; on a Lua error logs it (naming the mod, script and line) and returns {@code null}. */
	public Varargs call(LuaValue... args) {
		if (errors >= MAX_REPORTED_ERRORS) {
			return null;
		}
		try {
			return mod.runtime().invoke(mod, label, function, org.luaj.vm2.LuaValue.varargsOf(args));
		} catch (ScriptError e) {
			errors++;
			String suffix = errors == MAX_REPORTED_ERRORS ? " (further errors from this callback are muted)" : "";
			mod.runtime().logger().error(mod.id(), "error in " + label + ": " + e.getMessage() + suffix);
			return null;
		}
	}

	/** Like {@link #call} but returns {@code false} only when the callback explicitly returned {@code false}. */
	public boolean allows(LuaValue... args) {
		Varargs r = call(args);
		return r == null || !r.arg1().isboolean() || r.arg1().toboolean();
	}
}
