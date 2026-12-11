package dev.luacraft.core.assets;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Resource + data pack files produced for the loaded Lua mods, keyed by pack-relative path ({@code assets/...}, {@code data/...}). */
public final class GeneratedPack {
	public final Map<String, byte[]> files = new TreeMap<>();
	public final List<String> warnings = new ArrayList<>();
	public final List<String> generatedTextures = new ArrayList<>();

	public boolean has(String path) {
		return files.containsKey(path);
	}

	public String text(String path) {
		byte[] b = files.get(path);
		return b == null ? null : new String(b, java.nio.charset.StandardCharsets.UTF_8);
	}

	/** Writes the pack as a zip usable as a normal resource pack / data pack (for debugging and the web editor). */
	public void writeZip(Path zip) throws IOException {
		if (zip.getParent() != null) {
			Files.createDirectories(zip.getParent());
		}
		try (OutputStream os = Files.newOutputStream(zip); ZipOutputStream z = new ZipOutputStream(os)) {
			for (Map.Entry<String, byte[]> e : files.entrySet()) {
				ZipEntry ze = new ZipEntry(e.getKey());
				ze.setTime(0);
				z.putNextEntry(ze);
				z.write(e.getValue());
				z.closeEntry();
			}
		}
	}
}
