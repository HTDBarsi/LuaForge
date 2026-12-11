package dev.luacraft.launcher.run;

import dev.luacraft.launcher.install.Side;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class LaunchOptions {
	public Side side = Side.CLIENT;
	public String minecraftVersion;
	public final List<Path> mods = new ArrayList<>();
	public Path gameDir;
	public String javaPath;
	public String username = "LuaCraftDev";
	public String memory;
	public final List<String> extraJvmArgs = new ArrayList<>();
	public final List<String> extraGameArgs = new ArrayList<>();
	public boolean strictHooks;
	public boolean acceptEula;
	/** Server only: commands to run once the server reports ready; the server is stopped afterwards. */
	public final List<String> serverCommands = new ArrayList<>();
	public final List<String> expectLines = new ArrayList<>();
	public boolean smoke;
	public int smokeTimeoutSeconds = 300;
	public boolean dryRun;
}
