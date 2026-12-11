package dev.luacraft.core.api;

import org.luaj.vm2.LuaError;

import java.util.Locale;
import java.util.regex.Pattern;

/** Resource id and texture reference helpers. */
public final class Ids {
	public static final Pattern LOCAL = Pattern.compile("[a-z][a-z0-9_]{0,63}");
	private static final Pattern FULL = Pattern.compile("[a-z0-9_.\\-]+:[a-z0-9_./\\-]+");

	private Ids() { }

	public static String checkLocal(String context, String id) {
		if (!LOCAL.matcher(id).matches()) {
			throw new LuaError(context + ": id '" + id + "' must match [a-z][a-z0-9_]* (lowercase letters, digits, underscore)");
		}
		return id;
	}

	/** Item/block/entity reference in recipes, drops, ... {@code namespace:path}; bare ids get the minecraft namespace. */
	public static String reference(String context, String field, String ref) {
		String r = ref.startsWith("#") ? ref.substring(1) : ref;
		String full = r.contains(":") ? r : "minecraft:" + r;
		if (!FULL.matcher(full).matches()) {
			throw new LuaError(context + ": '" + field + "' value '" + ref + "' is not a valid id (expected namespace:path)");
		}
		return ref.startsWith("#") ? "#" + full : full;
	}

	/**
	 * Resolves a texture reference. {@code null} means {@code <mod>:<folder>/<id>}; {@code name} means
	 * {@code <mod>:<folder>/name}; {@code a/b} means {@code <mod>:a/b}; {@code ns:a/b} is taken verbatim.
	 */
	public static String texture(String context, String modId, String folder, String defaultName, String value) {
		String v = value == null ? defaultName : value;
		if (v.endsWith(".png")) {
			v = v.substring(0, v.length() - 4);
		}
		String full;
		if (v.contains(":")) {
			full = v;
		} else if (v.contains("/")) {
			full = modId + ":" + v;
		} else {
			full = modId + ":" + folder + "/" + v;
		}
		if (!FULL.matcher(full).matches()) {
			throw new LuaError(context + ": invalid texture reference '" + value + "'");
		}
		return full;
	}

	public static String titleCase(String id) {
		StringBuilder sb = new StringBuilder();
		for (String part : id.split("_")) {
			if (part.isEmpty()) {
				continue;
			}
			if (sb.length() > 0) {
				sb.append(' ');
			}
			sb.append(part.substring(0, 1).toUpperCase(Locale.ROOT)).append(part.substring(1));
		}
		return sb.toString();
	}
}
