package dev.luacraft.loader;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The subset of the launch descriptor the in-game loader needs. */
public final class LoaderConfig {
	public final String side;
	public final String minecraftVersion;
	public final Path gameDir;
	public final List<Path> modPaths = new ArrayList<>();
	public final List<Path> modDirs = new ArrayList<>();
	public final boolean strictHooks;

	private LoaderConfig(JsonObject o) {
		this.side = o.get("side").getAsString();
		this.minecraftVersion = o.get("minecraftVersion").getAsString();
		this.gameDir = Path.of(o.get("gameDir").getAsString());
		this.strictHooks = o.has("strictHooks") && o.get("strictHooks").getAsBoolean();
		for (JsonElement e : o.getAsJsonArray("modPaths")) {
			modPaths.add(Path.of(e.getAsString()));
		}
		for (JsonElement e : o.getAsJsonArray("modDirs")) {
			modDirs.add(Path.of(e.getAsString()));
		}
	}

	public static LoaderConfig read(String file) throws IOException {
		return new LoaderConfig(JsonParser.parseString(Files.readString(Path.of(file), StandardCharsets.UTF_8)).getAsJsonObject());
	}

	public boolean isClient() {
		return side.equals("client");
	}
}
