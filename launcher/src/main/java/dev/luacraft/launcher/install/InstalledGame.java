package dev.luacraft.launcher.install;

import java.nio.file.Path;
import java.util.List;

/** Everything needed to start one side of the game, all downloaded and remapped. */
public final class InstalledGame {
	public final GameVersion version;
	public final Side side;
	/** The game jar remapped to Mojang's readable names. */
	public final Path mappedJar;
	public final List<Path> libraries;
	public final String mainClass;
	/** Client only; {@code null} for the server. */
	public final Path assetsRoot;
	public final Path loggingConfig;

	public InstalledGame(GameVersion version, Side side, Path mappedJar, List<Path> libraries, String mainClass,
						 Path assetsRoot, Path loggingConfig) {
		this.version = version;
		this.side = side;
		this.mappedJar = mappedJar;
		this.libraries = libraries;
		this.mainClass = mainClass;
		this.assetsRoot = assetsRoot;
		this.loggingConfig = loggingConfig;
	}
}
