package dev.luacraft.launcher.install;

public enum Side {
	CLIENT, SERVER;

	public String key() {
		return name().toLowerCase(java.util.Locale.ROOT);
	}
}
