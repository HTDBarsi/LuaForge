package dev.luacraft.core.runtime;

import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.lib.VarArgFunction;

import java.util.function.Function;

/** Tiny helpers for building LuaJ functions from lambdas. */
public final class LuaFn {
	private LuaFn() { }

	public static LuaValue of(String name, Function<Varargs, Varargs> body) {
		return new VarArgFunction() {
			@Override
			public Varargs invoke(Varargs args) {
				return body.apply(args);
			}

			@Override
			public String tojstring() {
				return "function: builtin " + name;
			}
		};
	}

	/** Method style: first Lua argument is {@code self} (skipped). */
	public static LuaValue method(String name, Function<Varargs, Varargs> body) {
		return of(name, a -> body.apply(a.subargs(2)));
	}
}
