package dev.luacraft.launcher.editor;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Settings of one editor server instance. */
public final class EditorConfig {
	/** Folder that holds the projects (one mod folder per project). */
	public Path projects;
	/** LuaCraft home passed to the CLI as {@code --home}; {@code null} uses the platform default. */
	public Path home;
	/** TCP port on 127.0.0.1; 0 picks a free one. */
	public int port = 4317;
	/** Directory with the CLI jars ({@code lib/} of the distribution). {@code null}: use this JVM's class path. */
	public Path libDir;
	/** Directory with the game runtime jars ({@code runtime/}). */
	public Path runtimeDir;
	/** Extra environment for CLI child processes. */
	public final Map<String, String> childEnv = new HashMap<>();
	/** Java used to run the CLI children; {@code null} uses the Java running the editor. */
	public Path cliJava;
}
