package dev.luacraft.launcher.editor;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import dev.luacraft.launcher.util.Json;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runs {@code luacraft} CLI commands as child processes ({@code --json}) and keeps their NDJSON output so any number of
 * browser tabs can follow it, from the start or live.
 */
public final class RunManager {
	private static final int MAX_EVENTS = 20_000;

	public static final class Run {
		public final String id;
		public final String kind;
		public final String project;
		private final List<String> events = new ArrayList<>();
		private int dropped;
		private volatile String status = "running";
		private volatile Integer exitCode;
		private volatile Process process;
		private volatile boolean stopRequested;

		Run(String id, String kind, String project) {
			this.id = id;
			this.kind = kind;
			this.project = project;
		}

		public String status() {
			return status;
		}

		public Integer exitCode() {
			return exitCode;
		}

		synchronized void add(String jsonLine) {
			if (events.size() >= MAX_EVENTS) {
				events.remove(0);
				dropped++;
			}
			events.add(jsonLine);
			notifyAll();
		}

		synchronized void finish(String finalStatus, Integer code) {
			this.status = finalStatus;
			this.exitCode = code;
			JsonObject o = new JsonObject();
			o.addProperty("event", "run_exit");
			o.addProperty("status", finalStatus);
			if (code != null) {
				o.addProperty("exitCode", code);
			}
			events.add(Json.COMPACT.toJson(o));
			notifyAll();
		}

		/** Events with absolute index {@code >= from}; waits up to {@code timeoutMs} for new ones. */
		public synchronized List<String> await(int from, long timeoutMs) throws InterruptedException {
			long end = System.currentTimeMillis() + timeoutMs;
			while (from - dropped >= events.size() && status.equals("running")) {
				long left = end - System.currentTimeMillis();
				if (left <= 0) {
					break;
				}
				wait(left);
			}
			int start = Math.max(0, from - dropped);
			return new ArrayList<>(events.subList(Math.min(start, events.size()), events.size()));
		}

		public synchronized int firstIndex() {
			return dropped;
		}

		public boolean running() {
			return status.equals("running");
		}

		public JsonObject toJson() {
			JsonObject o = new JsonObject();
			o.addProperty("id", id);
			o.addProperty("kind", kind);
			o.addProperty("project", project);
			o.addProperty("status", status);
			if (exitCode != null) {
				o.addProperty("exitCode", exitCode);
			}
			return o;
		}
	}

	private final EditorConfig config;
	private final Map<String, Run> runs = new ConcurrentHashMap<>();
	private final AtomicInteger counter = new AtomicInteger();

	public RunManager(EditorConfig config) {
		this.config = config;
	}

	public Run get(String id) {
		return runs.get(id);
	}

	public Run activeOfKind(String kind) {
		for (Run r : runs.values()) {
			if (r.kind.equals(kind) && r.running()) {
				return r;
			}
		}
		return null;
	}

	public List<Run> all() {
		return new ArrayList<>(runs.values());
	}

	/** Starts the given CLI invocations one after another; stops at the first one that fails. */
	public Run start(String kind, String project, List<List<String>> steps) {
		Run run = new Run("r" + counter.incrementAndGet(), kind, project);
		runs.put(run.id, run);
		Thread t = new Thread(() -> execute(run, steps), "luacraft-run-" + run.id);
		t.setDaemon(true);
		t.start();
		return run;
	}

	private void execute(Run run, List<List<String>> steps) {
		int code = 0;
		try {
			for (List<String> step : steps) {
				JsonObject marker = new JsonObject();
				marker.addProperty("event", "step");
				marker.addProperty("command", String.join(" ", step));
				run.add(Json.COMPACT.toJson(marker));
				code = runStep(run, step);
				if (code != 0 || run.stopRequested) {
					break;
				}
			}
		} catch (IOException e) {
			JsonObject err = new JsonObject();
			err.addProperty("event", "error");
			err.addProperty("kind", "internal");
			err.addProperty("message", "could not start the CLI: " + e.getMessage());
			run.add(Json.COMPACT.toJson(err));
			code = -1;
		}
		run.finish(run.stopRequested ? "stopped" : code == 0 ? "succeeded" : "failed", code);
	}

	private int runStep(Run run, List<String> args) throws IOException {
		List<String> cmd = command(args);
		ProcessBuilder pb = new ProcessBuilder(cmd).redirectErrorStream(true);
		pb.environment().putAll(config.childEnv);
		if (config.libDir != null) {
			pb.environment().put("LUACRAFT_LIB_DIR", config.libDir.toString());
		}
		if (config.runtimeDir != null) {
			pb.environment().put("LUACRAFT_RUNTIME_DIR", config.runtimeDir.toString());
		}
		Process p = pb.start();
		run.process = p;
		try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
			String line;
			while ((line = r.readLine()) != null) {
				run.add(normalise(line));
			}
		}
		try {
			return p.waitFor();
		} catch (InterruptedException e) {
			p.destroyForcibly();
			Thread.currentThread().interrupt();
			return -1;
		}
	}

	private static String normalise(String line) {
		if (line.startsWith("{")) {
			try {
				JsonObject o = JsonParser.parseString(line).getAsJsonObject();
				if (o.has("event")) {
					return line;
				}
			} catch (JsonParseException | IllegalStateException ignored) {
				// fall through: plain text
			}
		}
		JsonObject o = new JsonObject();
		o.addProperty("event", "cli_output");
		o.addProperty("line", line);
		return Json.COMPACT.toJson(o);
	}

	List<String> command(List<String> cliArgs) {
		Path java = config.cliJava != null ? config.cliJava
				: Path.of(System.getProperty("java.home"), "bin", System.getProperty("os.name").toLowerCase().contains("win") ? "java.exe" : "java");
		String cp = config.libDir != null ? config.libDir.resolve("*").toString() : System.getProperty("java.class.path");
		List<String> cmd = new ArrayList<>();
		cmd.add(java.toString());
		cmd.add("-Dfile.encoding=UTF-8");
		cmd.add("-cp");
		cmd.add(cp);
		cmd.add("dev.luacraft.launcher.cli.Main");
		cmd.addAll(cliArgs);
		return cmd;
	}

	public boolean stop(String id) {
		Run r = runs.get(id);
		if (r == null || !r.running()) {
			return false;
		}
		r.stopRequested = true;
		Process p = r.process;
		if (p != null) {
			p.toHandle().descendants().forEach(ProcessHandle::destroy);
			p.destroy();
			new Thread(() -> {
				try {
					if (!p.waitFor(8, java.util.concurrent.TimeUnit.SECONDS)) {
						p.toHandle().descendants().forEach(ProcessHandle::destroyForcibly);
						p.destroyForcibly();
					}
				} catch (InterruptedException ignored) {
					Thread.currentThread().interrupt();
				}
			}, "luacraft-stop-" + id).start();
		}
		return true;
	}

	public void stopAll() {
		for (Run r : runs.values()) {
			stop(r.id);
		}
	}
}
