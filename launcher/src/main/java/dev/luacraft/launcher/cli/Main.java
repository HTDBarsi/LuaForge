package dev.luacraft.launcher.cli;

import com.google.gson.JsonObject;
import dev.luacraft.launcher.util.Json;

import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** The {@code luacraft} command line. */
public final class Main {
	static final String USAGE = String.join("\n",
			"LuaCraft " + dev.luacraft.core.LuaCraft.VERSION + " - Lua modding for Minecraft " + dev.luacraft.core.LuaCraft.MINECRAFT_VERSION,
			"",
			"Usage: luacraft <command> [options]",
			"",
			"Commands:",
			"  run <mod>...        Launch the game (client) with the given mod folders/zips",
			"  server <mod>...     Launch a dedicated server; --smoke starts it, runs --command lines and stops it",
			"  validate <mod>...   Load mods without the game and print what they declare (use --json)",
			"  pack <mod> -o <zip> Export the generated resource/data pack of a mod",
			"  new <dir>           Create a starter mod",
			"  editor              Start the local web mod editor (--port, --projects <dir>, --no-open)",
			"  setup               Download and prepare Minecraft (--server for the server side)",
			"  java                Show the Java runtimes LuaCraft can find (add --install to download Java 21)",
			"  paths               Show the directories LuaCraft uses",
			"",
			"Common options:",
			"  --json              Machine-readable output: one JSON object per line on stdout",
			"  --home <dir>        LuaCraft home (default %LOCALAPPDATA%\\LuaCraft on Windows)",
			"",
			"Options of run/server/setup:",
			"  --java <path>       java executable or JDK/JRE home to use (Java 21+ required)",
			"  --no-java-download  Never download a Java runtime",
			"  --version <id>      Minecraft version (default " + dev.luacraft.core.LuaCraft.MINECRAFT_VERSION + ")",
			"  --game-dir <dir>    Instance/game directory (default <home>/instances/<mod id>)",
			"  --username <name>   Offline player name (client)",
			"  --memory <size>     Max heap, e.g. 3G",
			"  --jvm-arg <arg>     Extra JVM argument (repeatable)",
			"  --arg <arg>         Extra game argument (repeatable)",
			"  --strict-hooks      Fail the launch if a bytecode hook cannot be applied",
			"  --dry-run           Prepare everything, print the launch command, do not start the game",
			"  --eula              Server: accept the Minecraft EULA (https://aka.ms/MinecraftEULA)",
			"  --smoke             Server: wait for startup, run --command lines, stop, and verify",
			"  --command <cmd>     Server smoke: console command to run after startup (repeatable)",
			"  --expect <text>     Server smoke: output must contain this text (repeatable)",
			"  --smoke-timeout <s> Server smoke: seconds to wait for startup (default 300)",
			"",
			"Exit codes: 0 ok, 1 failure, 2 usage error.");

	private Main() { }

	public static void main(String[] argv) {
		PrintStream out = new PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, StandardCharsets.UTF_8);
		int code = run(argv, out, System.getenv());
		out.flush();
		System.exit(code);
	}

	public static int run(String[] argv, PrintStream out, java.util.Map<String, String> env) {
		List<String> args = new ArrayList<>(List.of(argv));
		boolean json = args.remove("--json");
		if (args.isEmpty() || args.get(0).equals("help") || args.get(0).equals("--help") || args.get(0).equals("-h")) {
			out.println(USAGE);
			return args.isEmpty() ? 2 : 0;
		}
		if (args.get(0).equals("--version") || args.get(0).equals("version")) {
			out.println(dev.luacraft.core.LuaCraft.VERSION);
			return 0;
		}
		String command = args.remove(0);
		dev.luacraft.launcher.util.Reporter reporter = json ? Reporters.json(out) : Reporters.console(out);
		Commands c = null;
		try {
			c = new Commands(out, reporter, json, env);
			switch (command) {
				case "run": return c.run(args, false);
				case "server": return c.run(args, true);
				case "validate": return c.validate(args);
				case "pack": return c.pack(args);
				case "new": return c.scaffold(args);
				case "setup": return c.setup(args);
				case "editor": return c.editor(args);
				case "java": return c.java(args);
				case "paths": return c.paths(args);
				default:
					throw new Args.UsageException("unknown command '" + command + "'");
			}
		} catch (Args.UsageException e) {
			error(out, json, "usage", e.getMessage());
			if (!json) {
				out.println();
				out.println("Run `luacraft help` for usage.");
			}
			return 2;
		} catch (CommandFailure e) {
			error(out, json, e.kind, e.getMessage());
			return 1;
		} catch (Exception e) {
			error(out, json, "internal", e.toString());
			if (!json) {
				e.printStackTrace(out);
			}
			return 1;
		} finally {
			if (c != null) {
				c.closeMods();
			}
		}
	}

	static void error(PrintStream out, boolean json, String kind, String message) {
		if (json) {
			JsonObject o = new JsonObject();
			o.addProperty("event", "error");
			o.addProperty("kind", kind);
			o.addProperty("message", message);
			out.println(Json.COMPACT.toJson(o));
		} else {
			out.println("error: " + message);
		}
	}

	/** A failure that is the user's to fix (bad mod, no Java...) rather than a bug. */
	static final class CommandFailure extends RuntimeException {
		final String kind;

		CommandFailure(String kind, String message) {
			super(message);
			this.kind = kind;
		}
	}

	static Set<String> set(String... s) {
		return Set.of(s);
	}
}
