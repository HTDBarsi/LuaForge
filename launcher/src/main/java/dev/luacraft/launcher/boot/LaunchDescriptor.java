package dev.luacraft.launcher.boot;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luacraft.launcher.util.Json;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * The launcher writes this file and passes its path to the game JVM as {@code -Dluacraft.launch=...}. It carries the long
 * lists (class path, mod paths) so the JVM command line stays short on Windows.
 */
public final class LaunchDescriptor {
	public String side;
	public String mainClass;
	public String minecraftVersion;
	public String gameDir;
	/** Game jar (Mojang names) and libraries, in class path order. */
	public final List<String> gameClasspath = new ArrayList<>();
	/** LuaCraft runtime jars: core, loader, LuaJ. */
	public final List<String> runtimeClasspath = new ArrayList<>();
	/** Explicit mods (folders or zips) plus the standard luamods directories. */
	public final List<String> modPaths = new ArrayList<>();
	public final List<String> modDirs = new ArrayList<>();
	public boolean strictHooks;

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		o.addProperty("side", side);
		o.addProperty("mainClass", mainClass);
		o.addProperty("minecraftVersion", minecraftVersion);
		o.addProperty("gameDir", gameDir);
		o.addProperty("strictHooks", strictHooks);
		o.add("gameClasspath", array(gameClasspath));
		o.add("runtimeClasspath", array(runtimeClasspath));
		o.add("modPaths", array(modPaths));
		o.add("modDirs", array(modDirs));
		return o;
	}

	private static JsonArray array(List<String> l) {
		JsonArray a = new JsonArray();
		l.forEach(a::add);
		return a;
	}

	public void write(Path file) throws IOException {
		Json.write(file, toJson());
	}

	public static LaunchDescriptor read(Path file) throws IOException {
		JsonObject o = Json.readObject(file);
		LaunchDescriptor d = new LaunchDescriptor();
		d.side = o.get("side").getAsString();
		d.mainClass = o.get("mainClass").getAsString();
		d.minecraftVersion = o.get("minecraftVersion").getAsString();
		d.gameDir = o.get("gameDir").getAsString();
		d.strictHooks = o.has("strictHooks") && o.get("strictHooks").getAsBoolean();
		for (JsonElement e : o.getAsJsonArray("gameClasspath")) d.gameClasspath.add(e.getAsString());
		for (JsonElement e : o.getAsJsonArray("runtimeClasspath")) d.runtimeClasspath.add(e.getAsString());
		for (JsonElement e : o.getAsJsonArray("modPaths")) d.modPaths.add(e.getAsString());
		for (JsonElement e : o.getAsJsonArray("modDirs")) d.modDirs.add(e.getAsString());
		return d;
	}
}
