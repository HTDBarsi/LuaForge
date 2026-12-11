package dev.luacraft.launcher.util;

import java.nio.file.FileSystem;
import java.nio.file.Path;
import java.util.Map;

/**
 * Well-known directories, computed from an environment map and file system so the Windows rules can be
 * unit-tested on any host.
 */
public final class Dirs {
	private final Os os;
	private final Map<String, String> env;
	private final FileSystem fs;
	private final String userHome;

	public Dirs(Os os, Map<String, String> env, FileSystem fs, String userHome) {
		this.os = os;
		this.env = env;
		this.fs = fs;
		this.userHome = userHome;
	}

	public static Dirs system() {
		return new Dirs(Os.detect(), System.getenv(), java.nio.file.FileSystems.getDefault(), System.getProperty("user.home"));
	}

	private String env(String name) {
		String v = env.get(name);
		if (v == null) {
			// Windows environment variables are case-insensitive.
			for (Map.Entry<String, String> e : env.entrySet()) {
				if (e.getKey().equalsIgnoreCase(name)) {
					v = e.getValue();
					break;
				}
			}
		}
		return v == null || v.trim().isEmpty() ? null : v;
	}

	/** Where LuaCraft keeps downloaded game files, instances and runtimes. Override with {@code LUACRAFT_HOME}. */
	public Path luacraftHome() {
		String override = env("LUACRAFT_HOME");
		if (override != null) {
			return fs.getPath(override);
		}
		switch (os.family) {
			case WINDOWS: {
				String local = env("LOCALAPPDATA");
				Path base = local != null ? fs.getPath(local) : fs.getPath(userHome, "AppData", "Local");
				return base.resolve("LuaCraft");
			}
			case MACOS:
				return fs.getPath(userHome, "Library", "Application Support", "LuaCraft");
			default: {
				String xdg = env("XDG_DATA_HOME");
				Path base = xdg != null ? fs.getPath(xdg) : fs.getPath(userHome, ".local", "share");
				return base.resolve("luacraft");
			}
		}
	}

	/** The official launcher's game directory, if the OS convention points at one (not checked for existence). */
	public Path officialMinecraftDir() {
		switch (os.family) {
			case WINDOWS: {
				String appData = env("APPDATA");
				Path base = appData != null ? fs.getPath(appData) : fs.getPath(userHome, "AppData", "Roaming");
				return base.resolve(".minecraft");
			}
			case MACOS:
				return fs.getPath(userHome, "Library", "Application Support", "minecraft");
			default:
				return fs.getPath(userHome, ".minecraft");
		}
	}
}
