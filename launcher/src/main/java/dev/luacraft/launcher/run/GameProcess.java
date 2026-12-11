package dev.luacraft.launcher.run;

import com.google.gson.JsonObject;
import dev.luacraft.launcher.install.Side;
import dev.luacraft.launcher.util.Json;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Starts the prepared game process and supervises it (log forwarding, smoke-test mode). */
public final class GameProcess {
	private final PrintStream out;
	private final boolean json;

	public GameProcess(PrintStream out, boolean json) {
		this.out = out;
		this.json = json;
	}

	private void emit(String event, JsonObject o) {
		o.addProperty("event", event);
		synchronized (out) {
			out.println(Json.COMPACT.toJson(o));
			out.flush();
		}
	}

	public int run(LaunchPlan plan, LaunchOptions opts) throws IOException, InterruptedException {
		ProcessBuilder pb = new ProcessBuilder(plan.command).directory(plan.workingDir.toFile()).redirectErrorStream(true);
		boolean supervise = json || opts.smoke;
		if (!supervise) {
			pb.inheritIO();
		}
		Process p = pb.start();
		if (json) {
			JsonObject o = new JsonObject();
			o.addProperty("pid", p.pid());
			emit("started", o);
		}
		Path logFile = plan.workingDir.resolve(".luacraft").resolve("last-run-" + opts.side.key() + ".log");
		if (!supervise) {
			return p.waitFor();
		}
		Files.createDirectories(logFile.getParent());
		List<String> lines = new ArrayList<>();
		AtomicBoolean ready = new AtomicBoolean();
		CountDownLatch readyLatch = new CountDownLatch(1);
		Thread pump = new Thread(() -> {
			try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
				String line;
				while ((line = r.readLine()) != null) {
					synchronized (lines) {
						lines.add(line);
					}
					if (json) {
						JsonObject o = new JsonObject();
						o.addProperty("line", line);
						emit("game_output", o);
					} else {
						out.println(line);
					}
					if (opts.side == Side.SERVER && line.contains("Done (") && line.contains("For help, type")) {
						ready.set(true);
						readyLatch.countDown();
					}
				}
			} catch (IOException ignored) {
				// process ended
			}
		}, "luacraft-game-output");
		pump.setDaemon(true);
		pump.start();

		int exit;
		if (opts.smoke) {
			exit = smoke(p, opts, ready, readyLatch, lines);
		} else {
			exit = p.waitFor();
		}
		pump.join(5000);
		synchronized (lines) {
			Files.write(logFile, lines, StandardCharsets.UTF_8);
		}
		if (json) {
			JsonObject o = new JsonObject();
			o.addProperty("exitCode", exit);
			o.addProperty("log", logFile.toString());
			emit("exited", o);
		}
		if (opts.smoke) {
			return smokeVerdict(lines, ready.get(), exit, logFile, opts.expectLines);
		}
		return exit;
	}

	private int smoke(Process p, LaunchOptions opts, AtomicBoolean ready, CountDownLatch readyLatch, List<String> lines) throws IOException, InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(opts.smokeTimeoutSeconds);
		boolean started = false;
		while (!started && p.isAlive() && System.nanoTime() < deadline) {
			started = readyLatch.await(500, TimeUnit.MILLISECONDS);
		}
		if (!started || !p.isAlive()) {
			if (p.isAlive()) {
				p.destroyForcibly();
			}
			return p.waitFor();
		}
		OutputStream in = p.getOutputStream();
		for (String cmd : opts.serverCommands) {
			send(in, cmd);
			Thread.sleep(1500);
		}
		Thread.sleep(2000);
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
		while (p.isAlive() && System.nanoTime() < until && !allSeen(lines, opts.expectLines)) {
			Thread.sleep(250);
		}
		send(in, "stop");
		if (!p.waitFor(120, TimeUnit.SECONDS)) {
			p.destroyForcibly();
			p.waitFor();
			return 124;
		}
		return p.exitValue();
	}

	private static boolean allSeen(List<String> lines, List<String> expect) {
		synchronized (lines) {
			for (String e : expect) {
				if (e.equals("hooks:")) {
					continue;
				}
				if (lines.stream().noneMatch(l -> l.contains(e))) {
					return false;
				}
			}
		}
		return true;
	}

	private static void send(OutputStream in, String cmd) throws IOException {
		in.write((cmd + "\n").getBytes(StandardCharsets.UTF_8));
		in.flush();
	}

	private int smokeVerdict(List<String> lines, boolean ready, int exit, Path logFile, List<String> expect) {
		int problems = 0;
		int errors = 0;
		for (String l : lines) {
			if (l.contains("Hook problem") || l.contains("Hook was never applied")) {
				problems++;
			}
			if (l.contains("/ERROR]")) {
				errors++;
			}
		}
		List<String> missing = new ArrayList<>();
		for (String e : expect) {
			if (lines.stream().noneMatch(l -> l.contains(e))) {
				missing.add(e);
			}
		}
		boolean ok = ready && exit == 0 && problems == 0 && missing.isEmpty();
		if (json) {
			JsonObject o = new JsonObject();
			o.addProperty("ok", ok);
			o.addProperty("serverStarted", ready);
			o.addProperty("exitCode", exit);
			o.addProperty("hookProblems", problems);
			o.addProperty("errorLines", errors);
			o.addProperty("log", logFile.toString());
			com.google.gson.JsonArray miss = new com.google.gson.JsonArray();
			missing.forEach(miss::add);
			o.add("missingExpected", miss);
			emit("smoke", o);
		} else {
			out.println("Smoke test " + (ok ? "PASSED" : "FAILED") + ": server started=" + ready + ", exit code=" + exit
					+ ", hook problems=" + problems + ", ERROR lines=" + errors + ", missing expected output=" + missing + " (log: " + logFile + ")");
		}
		return ok ? 0 : 1;
	}
}
