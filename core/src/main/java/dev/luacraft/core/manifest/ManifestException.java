package dev.luacraft.core.manifest;

/** A mod.json that cannot be used. The message names the mod location and the offending field. */
public class ManifestException extends Exception {
	public ManifestException(String message) {
		super(message);
	}

	public ManifestException(String message, Throwable cause) {
		super(message, cause);
	}
}
