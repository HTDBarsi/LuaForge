package dev.luacraft.launcher.util;

import com.google.gson.JsonObject;

/** Sink for human or machine-readable progress. */
public interface Reporter {
	void info(String message);

	void warn(String message);

	/** A named structured event ({@code {"event":name,...}} in JSON mode). */
	void event(String name, JsonObject data);

	/** Progress of a long task. */
	void progress(String task, long done, long total);

	Reporter SILENT = new Reporter() {
		public void info(String m) { }
		public void warn(String m) { }
		public void event(String n, JsonObject d) { }
		public void progress(String t, long d, long total) { }
	};
}
