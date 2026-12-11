package dev.luacraft.launcher.cli;

import dev.luacraft.launcher.install.Downloader;
import dev.luacraft.launcher.install.GameInstaller;
import dev.luacraft.launcher.install.InstalledGame;
import dev.luacraft.launcher.install.Side;
import dev.luacraft.launcher.util.Dirs;
import dev.luacraft.launcher.util.Os;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class Main {
	public static void main(String[] args) throws Exception {
		Dirs dirs = Dirs.system();
		Path cache = args.length > 1 ? Path.of(args[1]) : dirs.luacraftHome().resolve("cache");
		List<Path> alt = new ArrayList<>();
		if (Files.isDirectory(dirs.officialMinecraftDir())) {
			alt.add(dirs.officialMinecraftDir());
		}
		GameInstaller inst = new GameInstaller(cache, Os.detect(), new Downloader(), Reporters.console(System.out), alt);
		InstalledGame g = inst.install("1.21.11", args[0].equals("server") ? Side.SERVER : Side.CLIENT, args.length > 2);
		System.out.println(g.mappedJar + " libs=" + g.libraries.size() + " main=" + g.mainClass);
	}
}
