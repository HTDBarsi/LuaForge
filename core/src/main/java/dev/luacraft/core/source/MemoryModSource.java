package dev.luacraft.core.source;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.io.IOException;

/** In-memory mod, e.g. posted by a web editor for validation without touching the disk, and used in tests. */
public final class MemoryModSource implements ModSource {
	private final String name;
	private final Map<String, byte[]> files = new TreeMap<>();

	public MemoryModSource(String name) {
		this.name = name;
	}

	public MemoryModSource put(String path, String text) {
		files.put(path, text.getBytes(StandardCharsets.UTF_8));
		return this;
	}

	public MemoryModSource put(String path, byte[] data) {
		files.put(path, data);
		return this;
	}

	@Override
	public String describe() {
		return name;
	}

	@Override
	public boolean exists(String path) {
		return files.containsKey(path);
	}

	@Override
	public byte[] read(String path) throws IOException {
		byte[] b = files.get(path);
		if (b == null) {
			throw new IOException("no such file: " + path);
		}
		return b;
	}

	@Override
	public List<String> list(String prefix) {
		List<String> out = new ArrayList<>();
		String p = prefix.isEmpty() || prefix.endsWith("/") ? prefix : prefix + "/";
		for (String k : files.keySet()) {
			if (k.startsWith(p)) {
				out.add(k);
			}
		}
		return Collections.unmodifiableList(out);
	}
}
