package dev.luacraft.launcher.cli;

import com.google.gson.JsonObject;
import dev.luacraft.launcher.util.Json;
import dev.luacraft.launcher.util.Reporter;

import java.io.PrintStream;

public final class Reporters {
	private Reporters() { }

	/** Human-readable output on stderr-free stdout. */
	public static Reporter console(PrintStream out) {
		return new Reporter() {
			private long lastProgress;

			public void info(String m) { out.println(m); }

			public void warn(String m) { out.println("warning: " + m); }

			public void event(String name, JsonObject data) { }

			public void progress(String task, long done, long total) {
				long now = System.currentTimeMillis();
				if (done == total || now - lastProgress > 1000) {
					lastProgress = now;
					out.println("  " + task + ": " + done + "/" + total);
				}
			}
		};
	}

	/** One JSON object per line (NDJSON); every line has an {@code event} field. */
	public static Reporter json(PrintStream out) {
		return new Reporter() {
			private void emit(String name, JsonObject o) {
				JsonObject line = new JsonObject();
				line.addProperty("event", name);
				for (var e : o.entrySet()) {
					line.add(e.getKey(), e.getValue());
				}
				synchronized (out) {
					out.println(Json.COMPACT.toJson(line));
					out.flush();
				}
			}

			public void info(String m) {
				JsonObject o = new JsonObject();
				o.addProperty("level", "info");
				o.addProperty("message", m);
				emit("log", o);
			}

			public void warn(String m) {
				JsonObject o = new JsonObject();
				o.addProperty("level", "warn");
				o.addProperty("message", m);
				emit("log", o);
			}

			public void event(String name, JsonObject data) { emit(name, data); }

			public void progress(String task, long done, long total) {
				JsonObject o = new JsonObject();
				o.addProperty("task", task);
				o.addProperty("done", done);
				o.addProperty("total", total);
				emit("progress", o);
			}
		};
	}
}
