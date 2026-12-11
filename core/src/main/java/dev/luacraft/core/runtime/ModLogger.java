package dev.luacraft.core.runtime;

/** Where log output of the runtime and of Lua mods goes. The loader routes it to the game's log4j. */
public interface ModLogger {
	enum Level { DEBUG, INFO, WARN, ERROR }

	void log(Level level, String source, String message);

	default void info(String source, String message) {
		log(Level.INFO, source, message);
	}

	default void warn(String source, String message) {
		log(Level.WARN, source, message);
	}

	default void error(String source, String message) {
		log(Level.ERROR, source, message);
	}

	static ModLogger stdout() {
		return (level, source, message) -> {
			String line = "[" + level + "] [" + source + "] " + message;
			if (level == Level.ERROR || level == Level.WARN) {
				System.err.println(line);
			} else {
				System.out.println(line);
			}
		};
	}
}
