package dev.luacraft.core.runtime;

import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaFunction;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Typed access to the fields of an options table with errors such as
 * {@code items.register('ruby'): field 'max_stack_size' must be an integer between 1 and 99, got string}.
 */
public final class LuaOpts {
	private final String context;
	private final LuaTable table;
	private final Set<String> seen = new HashSet<>();

	public LuaOpts(String context, LuaValue value) {
		this.context = context;
		if (!value.istable()) {
			throw new LuaError(context + ": expected a table of options, got " + value.typename());
		}
		this.table = value.checktable();
	}

	public LuaError error(String field, String problem) {
		return new LuaError(context + ": field '" + field + "' " + problem);
	}

	public LuaValue raw(String key) {
		seen.add(key);
		return table.get(key);
	}

	public boolean has(String key) {
		return !raw(key).isnil();
	}

	public String str(String key, String def) {
		LuaValue v = raw(key);
		if (v.isnil()) {
			return def;
		}
		if (v.type() != LuaValue.TSTRING && v.type() != LuaValue.TNUMBER) {
			throw error(key, "must be a string, got " + v.typename());
		}
		return v.tojstring();
	}

	public String requireStr(String key) {
		String s = str(key, null);
		if (s == null) {
			throw error(key, "is required");
		}
		return s;
	}

	public String oneOf(String key, String def, String... allowed) {
		String s = str(key, def);
		if (s == null) {
			return null;
		}
		for (String a : allowed) {
			if (a.equals(s)) {
				return s;
			}
		}
		throw error(key, "must be one of " + String.join(", ", allowed) + "; got '" + s + "'");
	}

	public int integer(String key, int def, int min, int max) {
		LuaValue v = raw(key);
		if (v.isnil()) {
			return def;
		}
		if (v.type() != LuaValue.TNUMBER) {
			throw error(key, "must be an integer between " + min + " and " + max + ", got " + v.typename());
		}
		double d = v.todouble();
		if (d != Math.floor(d) || d < min || d > max) {
			throw error(key, "must be an integer between " + min + " and " + max + ", got " + v.tojstring());
		}
		return (int) d;
	}

	public double number(String key, double def, double min, double max) {
		LuaValue v = raw(key);
		if (v.isnil()) {
			return def;
		}
		if (v.type() != LuaValue.TNUMBER) {
			throw error(key, "must be a number between " + min + " and " + max + ", got " + v.typename());
		}
		double d = v.todouble();
		if (Double.isNaN(d) || d < min || d > max) {
			throw error(key, "must be a number between " + min + " and " + max + ", got " + v.tojstring());
		}
		return d;
	}

	public boolean bool(String key, boolean def) {
		LuaValue v = raw(key);
		if (v.isnil()) {
			return def;
		}
		if (!v.isboolean()) {
			throw error(key, "must be a boolean, got " + v.typename());
		}
		return v.toboolean();
	}

	/** Sub-table options, or {@code null} when absent. */
	public LuaOpts sub(String key) {
		LuaValue v = raw(key);
		if (v.isnil()) {
			return null;
		}
		if (!v.istable()) {
			throw error(key, "must be a table, got " + v.typename());
		}
		return new LuaOpts(context + "." + key, v);
	}

	public LuaTable table(String key) {
		LuaValue v = raw(key);
		if (v.isnil()) {
			return null;
		}
		if (!v.istable()) {
			throw error(key, "must be a table, got " + v.typename());
		}
		return v.checktable();
	}

	public LuaFunction function(String key) {
		LuaValue v = raw(key);
		if (v.isnil()) {
			return null;
		}
		if (!v.isfunction()) {
			throw error(key, "must be a function, got " + v.typename());
		}
		return (LuaFunction) v;
	}

	/** A string or an array of strings. */
	public List<String> strings(String key) {
		LuaValue v = raw(key);
		List<String> out = new ArrayList<>();
		if (v.isnil()) {
			return out;
		}
		if (v.isstring()) {
			out.add(v.tojstring());
			return out;
		}
		if (!v.istable()) {
			throw error(key, "must be a string or a list of strings, got " + v.typename());
		}
		LuaTable t = v.checktable();
		for (int i = 1; i <= t.length(); i++) {
			LuaValue e = t.get(i);
			if (!e.isstring()) {
				throw error(key, "entry " + i + " must be a string, got " + e.typename());
			}
			out.add(e.tojstring());
		}
		return out;
	}

	public Map<String, String> stringMap(String key) {
		LuaTable t = table(key);
		Map<String, String> out = new LinkedHashMap<>();
		if (t == null) {
			return out;
		}
		LuaValue k = LuaValue.NIL;
		while (true) {
			org.luaj.vm2.Varargs n = t.next(k);
			if ((k = n.arg1()).isnil()) {
				break;
			}
			LuaValue val = n.arg(2);
			if (!k.isstring() || !val.isstring()) {
				throw error(key, "must map strings to strings");
			}
			out.put(k.tojstring(), val.tojstring());
		}
		return out;
	}

	/** Warns about option keys that were never read - almost always typos. */
	public void warnUnknown(ModLogger logger, String modId) {
		LuaValue k = LuaValue.NIL;
		while (true) {
			org.luaj.vm2.Varargs n = table.next(k);
			if ((k = n.arg1()).isnil()) {
				break;
			}
			if (k.isstring() && !seen.contains(k.tojstring())) {
				logger.warn(modId, context + ": unknown field '" + k.tojstring() + "' (ignored); known fields: " + String.join(", ", new java.util.TreeSet<>(seen)));
			}
		}
	}
}
