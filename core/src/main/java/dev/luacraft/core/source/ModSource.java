package dev.luacraft.core.source;

import java.io.Closeable;
import java.io.IOException;
import java.util.List;

/** Read-only view of a mod's files (a folder or a zip). Paths are {@code /}-separated and relative to the mod root. */
public interface ModSource extends Closeable {
	/** Human-readable location for diagnostics, e.g. {@code C:\Users\me\luamods\ruby.zip}. */
	String describe();

	boolean exists(String path);

	byte[] read(String path) throws IOException;

	/** All files (not directories) below {@code prefix}, as paths relative to the mod root, sorted. */
	List<String> list(String prefix) throws IOException;

	default String readText(String path) throws IOException {
		return new String(read(path), java.nio.charset.StandardCharsets.UTF_8);
	}

	@Override
	default void close() throws IOException { }
}
