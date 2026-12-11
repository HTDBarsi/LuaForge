package dev.luacraft.launcher.run;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luacraft.launcher.boot.LaunchDescriptor;
import dev.luacraft.launcher.install.GameVersion;
import dev.luacraft.launcher.install.InstalledGame;
import dev.luacraft.launcher.install.Rules;
import dev.luacraft.launcher.install.Side;
import dev.luacraft.launcher.util.Os;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Builds the JVM command line for an installed game. All long lists go into files so the line stays short on Windows. */
public final class LaunchBuilder {
	private final Os os;

	public LaunchBuilder(Os os) {
		this.os = os;
	}

	/**
	 * Quotes one argument for a JVM {@code @argfile}: double-quoted, with backslashes and quotes escaped. Without this
	 * Windows paths such as {@code C:\Users\me} would lose their separators.
	 */
	public static String quoteArgFileArg(String arg) {
		StringBuilder sb = new StringBuilder("\"");
		for (int i = 0; i < arg.length(); i++) {
			char c = arg.charAt(i);
			if (c == '\\' || c == '"') {
				sb.append('\\');
			}
			sb.append(c);
		}
		return sb.append('"').toString();
	}

	public static String offlineUuid(String username) {
		return UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(StandardCharsets.UTF_8)).toString().replace("-", "");
	}

	public LaunchPlan build(InstalledGame game, LaunchOptions opts, Distribution dist, Path javaExe, int javaMajor, Path instanceDir,
							Path cacheDir) throws IOException {
		Files.createDirectories(instanceDir);
		Path gameDir = opts.gameDir != null ? opts.gameDir : instanceDir;
		Files.createDirectories(gameDir);
		Path luamods = gameDir.resolve("luamods");
		Files.createDirectories(luamods);
		Path work = instanceDir.resolve(".luacraft");
		Files.createDirectories(work);

		LaunchDescriptor d = new LaunchDescriptor();
		d.side = game.side.key();
		d.mainClass = game.mainClass;
		d.minecraftVersion = game.version.id();
		d.gameDir = gameDir.toAbsolutePath().toString();
		d.strictHooks = opts.strictHooks;
		d.gameClasspath.add(game.mappedJar.toAbsolutePath().toString());
		for (Path p : game.libraries) {
			d.gameClasspath.add(p.toAbsolutePath().toString());
		}
		for (Path p : dist.runtimeJars) {
			d.runtimeClasspath.add(p.toAbsolutePath().toString());
		}
		for (Path m : opts.mods) {
			d.modPaths.add(m.toAbsolutePath().toString());
		}
		d.modDirs.add(luamods.toAbsolutePath().toString());
		Path descriptor = work.resolve("launch-" + game.side.key() + ".json");
		d.write(descriptor);

		Path natives = work.resolve("natives");
		Files.createDirectories(natives);

		Map<String, String> vars = new HashMap<>();
		vars.put("natives_directory", natives.toAbsolutePath().toString());
		vars.put("launcher_name", "LuaCraft");
		vars.put("launcher_version", "0.1.0");
		vars.put("auth_player_name", opts.username);
		vars.put("version_name", game.version.id());
		vars.put("game_directory", gameDir.toAbsolutePath().toString());
		vars.put("assets_root", game.assetsRoot == null ? "" : game.assetsRoot.toAbsolutePath().toString());
		vars.put("assets_index_name", game.version.assetIndexId() == null ? "" : game.version.assetIndexId());
		vars.put("auth_uuid", offlineUuid(opts.username));
		vars.put("auth_access_token", "0");
		vars.put("auth_session", "0");
		vars.put("clientid", "0");
		vars.put("auth_xuid", "0");
		vars.put("user_type", "legacy");
		vars.put("version_type", "LuaCraft");

		List<String> jvm = new ArrayList<>();
		if (opts.memory != null) {
			jvm.add("-Xmx" + opts.memory);
		}
		if (game.side == Side.CLIENT) {
			addVersionArgs(jvm, game.version.jvmArguments().asList(), vars);
			if (game.loggingConfig != null && game.version.loggingArgument() != null) {
				jvm.add(game.version.loggingArgument().replace("${path}", game.loggingConfig.toAbsolutePath().toString()));
			}
		}
		jvm.add("-Dluacraft.launch=" + descriptor.toAbsolutePath());
		jvm.addAll(opts.extraJvmArgs);

		List<String> bootCp = new ArrayList<>();
		for (Path p : dist.bootClasspath) {
			bootCp.add(p.toAbsolutePath().toString());
		}
		List<String> gameArgs = new ArrayList<>();
		if (game.side == Side.CLIENT) {
			addVersionArgs(gameArgs, game.version.gameArguments().asList(), vars);
		} else {
			gameArgs.add("--nogui");
		}
		gameArgs.addAll(opts.extraGameArgs);

		List<String> lines = new ArrayList<>(jvm);
		lines.add("-cp");
		lines.add(String.join(os.classpathSeparator(), bootCp));
		lines.add("dev.luacraft.launcher.boot.BootMain");
		lines.addAll(gameArgs);

		Path argFile = work.resolve("jvm-" + game.side.key() + ".args");
		List<String> quoted = new ArrayList<>();
		for (String l : lines) {
			quoted.add(quoteArgFileArg(l));
		}
		Files.write(argFile, quoted, StandardCharsets.UTF_8);

		List<String> command = List.of(javaExe.toAbsolutePath().toString(), "@" + argFile.toAbsolutePath());
		return new LaunchPlan(command, game.side == Side.SERVER ? gameDir : gameDir, argFile, descriptor, javaExe, javaMajor);
	}

	private void addVersionArgs(List<String> out, List<JsonElement> args, Map<String, String> vars) {
		Set<String> features = Set.of();
		for (JsonElement el : args) {
			if (el.isJsonPrimitive()) {
				addArg(out, el.getAsString(), vars);
			} else if (el.isJsonObject()) {
				JsonObject o = el.getAsJsonObject();
				if (o.has("rules") && !Rules.allowed(o.getAsJsonArray("rules"), os, features)) {
					continue;
				}
				JsonElement v = o.get("value");
				if (v.isJsonArray()) {
					v.getAsJsonArray().forEach(x -> addArg(out, x.getAsString(), vars));
				} else {
					addArg(out, v.getAsString(), vars);
				}
			}
		}
	}

	private void addArg(List<String> out, String raw, Map<String, String> vars) {
		if (raw.equals("-cp") || raw.contains("${classpath}")) {
			return;
		}
		String s = raw;
		for (Map.Entry<String, String> e : vars.entrySet()) {
			s = s.replace("${" + e.getKey() + "}", e.getValue());
		}
		if (s.contains("${")) {
			return;
		}
		out.add(s);
	}
}
