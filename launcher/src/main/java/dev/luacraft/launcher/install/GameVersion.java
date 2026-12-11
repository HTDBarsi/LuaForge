package dev.luacraft.launcher.install;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luacraft.launcher.util.Os;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Typed view over a Mojang version JSON. */
public final class GameVersion {
	public static final class Download {
		public final String url;
		public final String sha1;
		public final long size;

		Download(JsonObject o) {
			this.url = o.get("url").getAsString();
			this.sha1 = o.get("sha1").getAsString();
			this.size = o.has("size") ? o.get("size").getAsLong() : -1;
		}
	}

	public static final class Library {
		public final String name;
		/** Maven-style relative path, always {@code /}-separated. */
		public final String path;
		public final Download download;

		Library(String name, String path, Download download) {
			this.name = name;
			this.path = path;
			this.download = download;
		}

		/** Classifier part of the coordinates ({@code natives-windows}), or {@code null}. */
		public String classifier() {
			String[] p = name.split(":");
			return p.length >= 4 ? p[3] : null;
		}
	}

	public final JsonObject json;

	public GameVersion(JsonObject json) {
		this.json = json;
	}

	public String id() {
		return json.get("id").getAsString();
	}

	public String mainClass() {
		return json.get("mainClass").getAsString();
	}

	public int javaMajor() {
		return json.has("javaVersion") ? json.getAsJsonObject("javaVersion").get("majorVersion").getAsInt() : 8;
	}

	public String type() {
		return json.get("type").getAsString();
	}

	public String assetIndexId() {
		return json.getAsJsonObject("assetIndex").get("id").getAsString();
	}

	public Download assetIndex() {
		return new Download(json.getAsJsonObject("assetIndex"));
	}

	public Download download(String key) {
		JsonObject d = json.getAsJsonObject("downloads");
		return d.has(key) ? new Download(d.getAsJsonObject(key)) : null;
	}

	public Download logging() {
		if (!json.has("logging")) {
			return null;
		}
		JsonObject client = json.getAsJsonObject("logging").getAsJsonObject("client");
		return client == null ? null : new Download(client.getAsJsonObject("file"));
	}

	public String loggingArgument() {
		return json.getAsJsonObject("logging").getAsJsonObject("client").get("argument").getAsString();
	}

	/** Libraries applicable to {@code os}; natives for other CPU architectures are dropped. */
	public List<Library> libraries(Os os) {
		List<Library> out = new ArrayList<>();
		for (JsonElement el : json.getAsJsonArray("libraries")) {
			JsonObject lib = el.getAsJsonObject();
			if (lib.has("rules") && !Rules.allowed(lib.getAsJsonArray("rules"), os, Set.of())) {
				continue;
			}
			JsonObject dl = lib.has("downloads") ? lib.getAsJsonObject("downloads") : null;
			if (dl == null || !dl.has("artifact")) {
				continue;
			}
			JsonObject art = dl.getAsJsonObject("artifact");
			Library l = new Library(lib.get("name").getAsString(), art.get("path").getAsString(), new Download(art));
			if (!nativeMatchesArch(l.classifier(), os)) {
				continue;
			}
			out.add(l);
		}
		return out;
	}

	/** Natives classifiers look like {@code natives-windows}, {@code natives-windows-arm64}, {@code natives-windows-x86}. */
	static boolean nativeMatchesArch(String classifier, Os os) {
		if (classifier == null || !classifier.startsWith("natives-")) {
			return true;
		}
		boolean arm = classifier.endsWith("-arm64");
		boolean x86 = classifier.endsWith("-x86");
		switch (os.arch) {
			case "arm64": return arm;
			case "x86": return x86;
			default: return !arm && !x86;
		}
	}

	public JsonArray gameArguments() {
		return json.getAsJsonObject("arguments").getAsJsonArray("game");
	}

	public JsonArray jvmArguments() {
		return json.getAsJsonObject("arguments").getAsJsonArray("jvm");
	}
}
