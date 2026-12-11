package dev.luacraft.launcher.run;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.nio.file.Path;
import java.util.List;

/** A fully resolved game start: what would be executed, where, with which files. */
public final class LaunchPlan {
	public final List<String> command;
	public final Path workingDir;
	public final Path argFile;
	public final Path descriptor;
	public final Path java;
	public final int javaMajor;

	public LaunchPlan(List<String> command, Path workingDir, Path argFile, Path descriptor, Path java, int javaMajor) {
		this.command = command;
		this.workingDir = workingDir;
		this.argFile = argFile;
		this.descriptor = descriptor;
		this.java = java;
		this.javaMajor = javaMajor;
	}

	public JsonObject toJson() {
		JsonObject o = new JsonObject();
		JsonArray c = new JsonArray();
		command.forEach(c::add);
		o.add("command", c);
		o.addProperty("workingDir", workingDir.toString());
		o.addProperty("argFile", argFile.toString());
		o.addProperty("descriptor", descriptor.toString());
		o.addProperty("java", java.toString());
		o.addProperty("javaMajor", javaMajor);
		return o;
	}
}
