package dev.luacraft.launcher.run;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Describes where LuaCraft's own jars live. A distribution has {@code lib/} (the CLI and the boot loader, on the JVM's
 * normal class path) and {@code runtime/} (core, loader, LuaJ: loaded only by the game class loader).
 */
public final class Distribution {
	public final Path root;
	public final List<Path> bootClasspath;
	public final List<Path> runtimeJars;

	public Distribution(Path root, List<Path> bootClasspath, List<Path> runtimeJars) {
		this.root = root;
		this.bootClasspath = bootClasspath;
		this.runtimeJars = runtimeJars;
	}

	/** Locates the distribution this CLI was started from; {@code LUACRAFT_RUNTIME_DIR} / {@code LUACRAFT_LIB_DIR} override. */
	public static Distribution locate(java.util.Map<String, String> env) throws IOException {
		Path lib = env.get("LUACRAFT_LIB_DIR") != null ? Path.of(env.get("LUACRAFT_LIB_DIR")) : null;
		Path runtime = env.get("LUACRAFT_RUNTIME_DIR") != null ? Path.of(env.get("LUACRAFT_RUNTIME_DIR")) : null;
		Path root = null;
		if (lib == null || runtime == null) {
			try {
				Path self = Path.of(Distribution.class.getProtectionDomain().getCodeSource().getLocation().toURI());
				Path libDir = Files.isDirectory(self) ? null : self.getParent();
				if (libDir != null) {
					root = libDir.getParent();
					if (lib == null) {
						lib = libDir;
					}
					if (runtime == null && root != null) {
						runtime = root.resolve("runtime");
					}
				}
			} catch (URISyntaxException e) {
				throw new IOException(e);
			}
		}
		if (lib == null || runtime == null || !Files.isDirectory(lib) || !Files.isDirectory(runtime)) {
			throw new IOException("Cannot find the LuaCraft distribution (expected lib/ and runtime/ next to the launcher jar). "
					+ "Set LUACRAFT_LIB_DIR and LUACRAFT_RUNTIME_DIR, or run from the built distribution (gradlew dist).");
		}
		return new Distribution(root != null ? root : lib.getParent(), jars(lib), jars(runtime));
	}

	private static List<Path> jars(Path dir) throws IOException {
		List<Path> out = new ArrayList<>();
		try (Stream<Path> s = Files.list(dir)) {
			s.filter(p -> p.getFileName().toString().endsWith(".jar")).sorted().forEach(out::add);
		}
		return out;
	}
}
