package dev.luacraft.core.source;

import dev.luacraft.core.manifest.ModPaths;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * A mod packaged as a zip. The mod root is either the zip root or - when the zip contains exactly one top-level
 * folder holding mod.json (how Explorer's "Send to compressed folder" packs a mod) - that folder.
 */
public final class ZipModSource implements ModSource {
	private final Path file;
	private final ZipFile zip;
	private final String base;

	public ZipModSource(Path file) throws IOException {
		this.file = file;
		this.zip = new ZipFile(file.toFile());
		String detected;
		try {
			detected = detectBase();
		} catch (RuntimeException e) {
			zip.close();
			throw e;
		}
		this.base = detected;
	}

	private String detectBase() {
		if (zip.getEntry("mod.json") != null) {
			return "";
		}
		String found = null;
		Enumeration<? extends ZipEntry> en = zip.entries();
		while (en.hasMoreElements()) {
			String name = en.nextElement().getName().replace('\\', '/');
			int slash = name.indexOf('/');
			if (slash > 0 && name.equals(name.substring(0, slash) + "/mod.json")) {
				if (found != null) {
					return "";
				}
				found = name.substring(0, slash + 1);
			}
		}
		return found == null ? "" : found;
	}

	@Override
	public String describe() {
		return file.toString();
	}

	private ZipEntry entry(String path) {
		if (!ModPaths.isSafe(path)) {
			return null;
		}
		return zip.getEntry(base + path);
	}

	@Override
	public boolean exists(String path) {
		ZipEntry e = entry(path);
		return e != null && !e.isDirectory();
	}

	@Override
	public byte[] read(String path) throws IOException {
		ZipEntry e = entry(path);
		if (e == null || e.isDirectory()) {
			throw new IOException("no such file in " + file.getFileName() + ": " + path);
		}
		try (InputStream in = zip.getInputStream(e)) {
			return in.readAllBytes();
		}
	}

	@Override
	public List<String> list(String prefix) {
		String full = base + (prefix.isEmpty() || prefix.endsWith("/") ? prefix : prefix + "/");
		List<String> out = new ArrayList<>();
		Enumeration<? extends ZipEntry> en = zip.entries();
		while (en.hasMoreElements()) {
			ZipEntry e = en.nextElement();
			String name = e.getName().replace('\\', '/');
			if (!e.isDirectory() && name.startsWith(full)) {
				String rel = name.substring(base.length());
				if (ModPaths.isSafe(rel)) {
					out.add(rel);
				}
			}
		}
		Collections.sort(out);
		return out;
	}

	@Override
	public void close() throws IOException {
		zip.close();
	}
}
