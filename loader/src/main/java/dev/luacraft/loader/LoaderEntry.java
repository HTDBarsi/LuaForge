package dev.luacraft.loader;

import java.util.List;
import java.util.function.Supplier;

/** Called by the launcher's BootMain, inside the game class loader, before Minecraft's main method. */
public final class LoaderEntry {
	private LoaderEntry() { }

	public static void init(String descriptorPath, Supplier<List<String>> hookReport) throws Exception {
		LuaCraftLoader.init(LoaderConfig.read(descriptorPath), hookReport);
	}
}
