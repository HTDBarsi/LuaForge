package dev.luacraft.core.manifest;

/**
 * Validation of mod-relative paths. Mod authors (and the web editor) write {@code /}-separated paths, but a mod
 * can be unpacked on Windows, so backslashes, drive letters and UNC prefixes are rejected up front.
 */
public final class ModPaths {
	private ModPaths() { }

	public static boolean isSafe(String path) {
		if (path == null || path.isEmpty() || path.length() > 260) {
			return false;
		}
		if (path.indexOf('\\') >= 0 || path.indexOf('\0') >= 0 || path.startsWith("/") || path.indexOf(':') >= 0) {
			return false;
		}
		for (String segment : path.split("/", -1)) {
			if (segment.isEmpty() || segment.equals(".") || segment.equals("..") || segment.endsWith(".") || segment.endsWith(" ")) {
				return false;
			}
		}
		return true;
	}

	/** Normalises a Lua-facing path ({@code ./a//b.lua}) or returns {@code null} when unsafe. */
	public static String normalize(String path) {
		if (path == null) {
			return null;
		}
		String p = path;
		while (p.startsWith("./")) {
			p = p.substring(2);
		}
		p = p.replaceAll("/{2,}", "/");
		return isSafe(p) ? p : null;
	}
}
