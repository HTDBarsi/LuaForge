package dev.luacraft.launcher.java;

import dev.luacraft.launcher.util.Dirs;
import dev.luacraft.launcher.util.Os;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds a Java runtime that can run Minecraft. Sources, in order: explicit option, {@code LUACRAFT_JAVA}, {@code JAVA_HOME},
 * {@code PATH}, the Windows registry, well-known install directories, the official launcher's bundled runtimes and
 * LuaCraft's own downloaded runtimes.
 */
public final class JavaLocator {
	public static final class Candidate {
		public final Path executable;
		public final int major;
		public final String source;

		public Candidate(Path executable, int major, String source) {
			this.executable = executable;
			this.major = major;
			this.source = source;
		}
	}

	private static final Pattern VERSION = Pattern.compile("(?:version|JAVA_VERSION=)\\s*\"(\\d+)(?:\\.(\\d+))?[^\"]*\"");
	private static final Pattern REG_JAVAHOME = Pattern.compile("JavaHome\\s+REG_SZ\\s+(.+)");

	private final Os os;
	private final Dirs dirs;
	private final Map<String, String> env;

	public JavaLocator(Os os, Dirs dirs, Map<String, String> env) {
		this.os = os;
		this.dirs = dirs;
		this.env = env;
	}

	/** Parses {@code java -version} output or a {@code release} file; returns the feature version (8, 17, 21...) or -1. */
	public static int parseMajor(String text) {
		Matcher m = VERSION.matcher(text);
		if (!m.find()) {
			return -1;
		}
		int first = Integer.parseInt(m.group(1));
		if (first == 1 && m.group(2) != null) {
			return Integer.parseInt(m.group(2));
		}
		return first;
	}

	/** Extracts the {@code JavaHome} values from {@code reg query ... /s /v JavaHome} output. */
	public static List<String> parseRegistryJavaHomes(String regOutput) {
		List<String> out = new ArrayList<>();
		for (String line : regOutput.split("\\R")) {
			Matcher m = REG_JAVAHOME.matcher(line.trim());
			if (m.matches()) {
				out.add(m.group(1).trim());
			}
		}
		return out;
	}

	/** Candidate JDK/JRE home directories, without checking that they exist. */
	public Map<Path, String> candidateHomes(String explicit) {
		Map<Path, String> homes = new LinkedHashMap<>();
		if (explicit != null) {
			homes.put(homeOf(Path.of(explicit)), "--java");
		}
		add(homes, env.get("LUACRAFT_JAVA"), "LUACRAFT_JAVA");
		add(homes, env.get("JAVA_HOME"), "JAVA_HOME");
		String path = env.getOrDefault("PATH", env.getOrDefault("Path", ""));
		for (String p : path.split(java.util.regex.Pattern.quote(os.isWindows() ? ";" : ":"))) {
			if (!p.isBlank()) {
				Path exe = Path.of(p.replace("\"", "")).resolve(os.exe("java"));
				if (Files.isRegularFile(exe)) {
					homes.putIfAbsent(homeOf(exe), "PATH");
				}
			}
		}
		if (os.isWindows()) {
			for (String key : new String[] {
					"HKLM\\SOFTWARE\\JavaSoft\\JDK", "HKLM\\SOFTWARE\\JavaSoft\\JRE", "HKLM\\SOFTWARE\\Eclipse Adoptium\\JDK",
					"HKLM\\SOFTWARE\\Eclipse Adoptium\\JRE", "HKLM\\SOFTWARE\\Microsoft\\JDK", "HKLM\\SOFTWARE\\Azul Systems\\Zulu",
					"HKLM\\SOFTWARE\\BellSoft\\Liberica", "HKLM\\SOFTWARE\\Amazon Corretto\\JDK"}) {
				for (String home : registryJavaHomes(key)) {
					add(homes, home, "registry");
				}
			}
			for (String var : new String[] {"ProgramFiles", "ProgramFiles(x86)", "LOCALAPPDATA"}) {
				String base = env.get(var);
				if (base == null) {
					continue;
				}
				for (String vendor : new String[] {"Java", "Eclipse Adoptium", "Microsoft", "Zulu", "Amazon Corretto", "BellSoft", "Semeru", "AdoptOpenJDK", "Programs\\Eclipse Adoptium"}) {
					scanChildren(homes, Path.of(base, vendor), "install dir");
				}
			}
			String appData = env.get("APPDATA");
			if (appData != null) {
				scanRuntimeTree(homes, Path.of(appData, ".minecraft", "runtime"));
			}
			String local = env.get("LOCALAPPDATA");
			if (local != null) {
				scanRuntimeTree(homes, Path.of(local, "Packages", "Microsoft.4297127D64EC6_8wekyb3d8bbwe", "LocalCache", "Local", "runtime"));
			}
		} else {
			for (String base : new String[] {"/usr/lib/jvm", "/Library/Java/JavaVirtualMachines", "/opt/java", System.getProperty("user.home") + "/.sdkman/candidates/java"}) {
				scanChildren(homes, Path.of(base), "install dir");
			}
			scanRuntimeTree(homes, dirs.officialMinecraftDir().resolve("runtime"));
		}
		scanChildren(homes, dirs.luacraftHome().resolve("runtimes"), "LuaCraft runtime");
		return homes;
	}

	private void add(Map<Path, String> homes, String home, String source) {
		if (home != null && !home.isBlank()) {
			homes.putIfAbsent(Path.of(home.replace("\"", "")), source);
		}
	}

	private static Path homeOf(Path p) {
		if (Files.isDirectory(p)) {
			return p;
		}
		Path bin = p.getParent();
		return bin != null && bin.getParent() != null ? bin.getParent() : p;
	}

	private void scanChildren(Map<Path, String> homes, Path dir, String source) {
		if (!Files.isDirectory(dir)) {
			return;
		}
		try (var s = Files.list(dir)) {
			s.forEach(c -> {
				Path mac = c.resolve("Contents").resolve("Home");
				homes.putIfAbsent(Files.isDirectory(mac) ? mac : c, source);
			});
		} catch (IOException ignored) {
			// unreadable directories are simply not candidates
		}
	}

	private void scanRuntimeTree(Map<Path, String> homes, Path runtimeRoot) {
		if (!Files.isDirectory(runtimeRoot)) {
			return;
		}
		try (var s = Files.walk(runtimeRoot, 4)) {
			s.filter(p -> p.getFileName().toString().equals(os.exe("java")) && p.getParent().getFileName().toString().equals("bin"))
					.forEach(p -> homes.putIfAbsent(p.getParent().getParent(), "Minecraft launcher runtime"));
		} catch (IOException ignored) {
			// ignore
		}
	}

	private List<String> registryJavaHomes(String key) {
		try {
			Process p = new ProcessBuilder("reg", "query", key, "/s", "/v", "JavaHome").redirectErrorStream(true).start();
			String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
			p.waitFor(10, TimeUnit.SECONDS);
			return parseRegistryJavaHomes(out);
		} catch (IOException | InterruptedException e) {
			return List.of();
		}
	}

	/** Detects the Java feature version of a home directory by its {@code release} file, falling back to running it. */
	public int detectMajor(Path home) {
		Path release = home.resolve("release");
		try {
			if (Files.isRegularFile(release)) {
				int v = parseMajor(Files.readString(release));
				if (v > 0) {
					return v;
				}
			}
		} catch (IOException ignored) {
			// fall through to running java
		}
		Path exe = home.resolve("bin").resolve(os.exe("java"));
		if (!Files.isRegularFile(exe)) {
			return -1;
		}
		try {
			Process p = new ProcessBuilder(exe.toString(), "-version").redirectErrorStream(true).start();
			String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
			p.waitFor(15, TimeUnit.SECONDS);
			return parseMajor(out);
		} catch (IOException | InterruptedException e) {
			return -1;
		}
	}

	public List<Candidate> findAll(String explicit) {
		List<Candidate> out = new ArrayList<>();
		for (Map.Entry<Path, String> e : candidateHomes(explicit).entrySet()) {
			Path exe = e.getKey().resolve("bin").resolve(os.exe("java"));
			if (Files.isRegularFile(exe)) {
				out.add(new Candidate(exe, detectMajor(e.getKey()), e.getValue()));
			}
		}
		return out;
	}

	/** The first candidate that is at least {@code minMajor}, or {@code null}. */
	public Candidate find(String explicit, int minMajor) {
		for (Candidate c : findAll(explicit)) {
			if (c.major >= minMajor) {
				return c;
			}
		}
		return null;
	}
}
