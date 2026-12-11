package dev.luacraft.launcher.util;

import java.util.Locale;

/** Describes an operating system / CPU architecture. Constructible from strings so it can be tested for any OS. */
public final class Os {
	public enum Family { WINDOWS, MACOS, LINUX, OTHER }

	public final Family family;
	/** Normalised architecture: {@code x86_64}, {@code x86}, {@code arm64} or the raw value. */
	public final String arch;

	private Os(Family family, String arch) {
		this.family = family;
		this.arch = arch;
	}

	public static Os detect() {
		return of(System.getProperty("os.name", ""), System.getProperty("os.arch", ""));
	}

	public static Os of(String osName, String osArch) {
		String n = osName.toLowerCase(Locale.ROOT);
		Family f = n.contains("win") ? Family.WINDOWS
				: (n.contains("mac") || n.contains("darwin")) ? Family.MACOS
				: (n.contains("nux") || n.contains("nix") || n.contains("linux")) ? Family.LINUX
				: Family.OTHER;
		String a = osArch.toLowerCase(Locale.ROOT);
		String arch;
		if (a.equals("amd64") || a.equals("x86_64") || a.equals("x64")) {
			arch = "x86_64";
		} else if (a.equals("aarch64") || a.equals("arm64")) {
			arch = "arm64";
		} else if (a.equals("x86") || a.equals("i386") || a.equals("i686")) {
			arch = "x86";
		} else {
			arch = a;
		}
		return new Os(f, arch);
	}

	public boolean isWindows() {
		return family == Family.WINDOWS;
	}

	/** The name Mojang uses in version-json rules. */
	public String mojangName() {
		switch (family) {
			case WINDOWS: return "windows";
			case MACOS: return "osx";
			default: return "linux";
		}
	}

	/** Path-list separator used by {@code -cp} on the target OS ({@code ;} on Windows). */
	public String classpathSeparator() {
		return isWindows() ? ";" : ":";
	}

	public String exe(String base) {
		return isWindows() ? base + ".exe" : base;
	}

	/** Adoptium API operating-system name. */
	public String adoptiumOs() {
		switch (family) {
			case WINDOWS: return "windows";
			case MACOS: return "mac";
			default: return "linux";
		}
	}

	/** Adoptium API architecture name. */
	public String adoptiumArch() {
		switch (arch) {
			case "arm64": return "aarch64";
			case "x86": return "x32";
			default: return "x64";
		}
	}

	@Override
	public String toString() {
		return mojangName() + "/" + arch;
	}
}
