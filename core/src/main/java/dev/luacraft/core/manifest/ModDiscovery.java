package dev.luacraft.core.manifest;

import dev.luacraft.core.source.DirectoryModSource;
import dev.luacraft.core.source.ModSource;
import dev.luacraft.core.source.ZipModSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/** Finds mods in {@code luamods/} directories (or explicit paths), validates and dependency-sorts them. */
public final class ModDiscovery {
	public static final class Result {
		/** Mods in load order (dependencies first). */
		public final List<LuaMod> mods = new ArrayList<>();
		/** Problems; a bad mod never prevents the others from loading. */
		public final List<String> errors = new ArrayList<>();
		public final List<String> warnings = new ArrayList<>();

		/** Closes the sources (zip handles) of every loaded mod. */
		public void close() {
			for (LuaMod m : mods) {
				try {
					m.source.close();
				} catch (IOException ignored) {
					// nothing useful to do
				}
			}
		}
	}

	private ModDiscovery() { }

	/** Opens one mod from a directory or a .zip/.luamod/.jar file. */
	public static LuaMod open(Path path) throws ManifestException, IOException {
		ModSource src;
		String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
		if (Files.isDirectory(path)) {
			src = new DirectoryModSource(path);
		} else if (Files.isRegularFile(path) && (name.endsWith(".zip") || name.endsWith(".luamod"))) {
			src = new ZipModSource(path);
		} else {
			throw new ManifestException(path + ": not a mod folder or .zip/.luamod file");
		}
		try {
			if (!src.exists("mod.json")) {
				throw new ManifestException(src.describe() + ": no mod.json found at the mod root");
			}
			ModManifest m = ModManifest.parse(src.readText("mod.json"), src.describe());
			m.checkCompatibility(src.describe());
			for (List<String> scripts : m.entrypoints.values()) {
				for (String s : scripts) {
					if (!src.exists(s)) {
						throw new ManifestException(src.describe() + ": mod.json entrypoint '" + s + "' does not exist");
					}
				}
			}
			return new LuaMod(m, src);
		} catch (ManifestException | IOException | RuntimeException e) {
			try {
				src.close();
			} catch (IOException ignored) {
				// nothing useful to do
			}
			throw e;
		}
	}

	/**
	 * Discovers every mod: each entry of {@code luamodsDirs} is scanned for subfolders/zips, each entry of
	 * {@code explicit} is opened directly as a mod.
	 */
	public static Result discover(List<Path> luamodsDirs, List<Path> explicit) {
		Result result = new Result();
		List<Path> candidates = new ArrayList<>();
		for (Path dir : luamodsDirs) {
			if (!Files.isDirectory(dir)) {
				continue;
			}
			try (Stream<Path> s = Files.list(dir)) {
				s.sorted().forEach(p -> {
					String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
					if (n.startsWith(".")) {
						return;
					}
					if (Files.isDirectory(p) && Files.isRegularFile(p.resolve("mod.json"))
							|| Files.isRegularFile(p) && (n.endsWith(".zip") || n.endsWith(".luamod"))) {
						candidates.add(p);
					} else if (Files.isDirectory(p)) {
						result.warnings.add(p + ": skipped, folder has no mod.json");
					}
				});
			} catch (IOException e) {
				result.errors.add(dir + ": cannot list mods folder: " + e.getMessage());
			}
		}
		candidates.addAll(explicit);

		Map<String, LuaMod> byId = new LinkedHashMap<>();
		for (Path p : candidates) {
			try {
				LuaMod mod = open(p);
				LuaMod previous = byId.get(mod.id());
				if (previous != null) {
					result.errors.add(mod.source.describe() + ": duplicate mod id '" + mod.id() + "' (already loaded from " + previous.source.describe() + ")");
					mod.source.close();
					continue;
				}
				byId.put(mod.id(), mod);
			} catch (ManifestException | IOException | RuntimeException e) {
				result.errors.add(e.getMessage());
			}
		}
		sort(byId, result);
		return result;
	}

	private static void sort(Map<String, LuaMod> byId, Result result) {
		Map<String, LuaMod> remaining = new LinkedHashMap<>(byId);
		// drop mods with missing / incompatible hard dependencies, repeatedly (their dependents fail too)
		boolean changed = true;
		while (changed) {
			changed = false;
			for (LuaMod m : new ArrayList<>(remaining.values())) {
				for (Map.Entry<String, VersionRange> d : m.manifest.dependencies.entrySet()) {
					LuaMod dep = remaining.get(d.getKey());
					if (dep == null) {
						result.errors.add("mod '" + m.id() + "' (" + m.source.describe() + ") requires mod '" + d.getKey() + "' " + d.getValue() + ", which is not installed");
					} else if (!d.getValue().matches(dep.manifest.version)) {
						result.errors.add("mod '" + m.id() + "' requires '" + d.getKey() + "' " + d.getValue() + " but found " + dep.manifest.version);
					} else {
						continue;
					}
					remaining.remove(m.id());
					closeQuietly(m);
					changed = true;
					break;
				}
			}
		}
		Map<String, Integer> state = new HashMap<>();
		List<LuaMod> ordered = new ArrayList<>();
		for (LuaMod m : remaining.values()) {
			visit(m, remaining, state, ordered, result);
		}
		result.mods.addAll(ordered);
		Collections.unmodifiableList(result.mods);
	}

	private static void closeQuietly(LuaMod m) {
		try {
			m.source.close();
		} catch (IOException ignored) {
			// nothing useful to do
		}
	}

	private static void visit(LuaMod m, Map<String, LuaMod> all, Map<String, Integer> state, List<LuaMod> out, Result result) {
		Integer s = state.get(m.id());
		if (s != null) {
			if (s == 1) {
				result.errors.add("dependency cycle involving mod '" + m.id() + "'");
			}
			return;
		}
		state.put(m.id(), 1);
		List<String> deps = new ArrayList<>(m.manifest.dependencies.keySet());
		deps.addAll(m.manifest.optionalDependencies.keySet());
		for (String d : deps) {
			LuaMod dep = all.get(d);
			if (dep != null) {
				visit(dep, all, state, out, result);
			}
		}
		state.put(m.id(), 2);
		out.add(m);
	}
}
