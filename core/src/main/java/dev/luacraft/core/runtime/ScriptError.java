package dev.luacraft.core.runtime;

/** An error in Lua code, attributed to a mod. The message already contains {@code file:line} when known. */
public class ScriptError extends RuntimeException {
	public final String modId;

	public ScriptError(String modId, String message, Throwable cause) {
		super(message, cause);
		this.modId = modId;
	}
}
