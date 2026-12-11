package dev.luacraft.launcher.cli;

import dev.luacraft.launcher.install.Downloader;
import dev.luacraft.launcher.install.GameInstaller;
import dev.luacraft.launcher.install.Side;
import dev.luacraft.launcher.util.Os;

import java.nio.file.Path;
import java.util.List;

/** Gradle helper: downloads and remaps the client jar plus libraries so the loader can compile against Mojang names. */
public final class DevSetup {
	private DevSetup() { }

	public static void main(String[] args) throws Exception {
		Path cache = Path.of(args[0]);
		String version = args[1];
		new GameInstaller(cache, Os.detect(), new Downloader(), Reporters.console(System.out), List.of())
				.install(version, Side.CLIENT, false);
	}
}
