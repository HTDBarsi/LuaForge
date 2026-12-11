package dev.luacraft.core.source;

import dev.luacraft.core.manifest.ModPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

public final class DirectoryModSource implements ModSource {
	private final Path root;

	public DirectoryModSource(Path root) {
		this.root = root.toAbsolutePath().normalize();
	}

	public Path root() {
		return root;
	}

	@Override
	public String describe() {
		return root.toString();
	}

	private Path resolve(String path) throws IOException {
		if (!ModPaths.isSafe(path)) {
			throw new IOException("unsafe mod path '" + path + "'");
		}
		Path p = root;
		for (String seg : path.split("/")) {
			p = p.resolve(seg);
		}
		p = p.normalize();
		if (!p.startsWith(root)) {
			throw new IOException("path escapes the mod folder: " + path);
		}
		return p;
	}

	@Override
	public boolean exists(String path) {
		try {
			return Files.isRegularFile(resolve(path));
		} catch (IOException e) {
			return false;
		}
	}

	@Override
	public byte[] read(String path) throws IOException {
		return Files.readAllBytes(resolve(path));
	}

	@Override
	public List<String> list(String prefix) throws IOException {
		Path start = prefix.isEmpty() ? root : resolve(prefix);
		if (!Files.isDirectory(start)) {
			return Collections.emptyList();
		}
		List<String> out = new ArrayList<>();
		try (Stream<Path> walk = Files.walk(start)) {
			walk.filter(Files::isRegularFile).forEach(p -> {
				StringBuilder sb = new StringBuilder();
				for (Path seg : root.relativize(p)) {
					if (sb.length() > 0) {
						sb.append('/');
					}
					sb.append(seg);
				}
				out.add(sb.toString());
			});
		}
		Collections.sort(out);
		return out;
	}
}
