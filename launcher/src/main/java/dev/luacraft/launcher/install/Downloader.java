package dev.luacraft.launcher.install;

import dev.luacraft.launcher.util.Hashing;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;

/** Small HTTP downloader with checksum verification, retries and atomic replacement (safe on Windows). */
public class Downloader {
	private final HttpClient client = HttpClient.newBuilder()
			.followRedirects(HttpClient.Redirect.NORMAL)
			.connectTimeout(Duration.ofSeconds(20))
			.build();
	private final String userAgent = "LuaCraft/0.1 (+https://github.com/luacraft)";

	public String getString(String url) throws IOException {
		return new String(getBytes(url), StandardCharsets.UTF_8);
	}

	public byte[] getBytes(String url) throws IOException {
		IOException last = null;
		for (int attempt = 0; attempt < 3; attempt++) {
			try {
				HttpRequest req = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", userAgent)
						.timeout(Duration.ofSeconds(60)).GET().build();
				HttpResponse<byte[]> resp = client.send(req, HttpResponse.BodyHandlers.ofByteArray());
				if (resp.statusCode() / 100 != 2) {
					throw new IOException("HTTP " + resp.statusCode() + " for " + url);
				}
				return resp.body();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IOException("Interrupted while downloading " + url, e);
			} catch (IOException e) {
				last = e;
			}
		}
		throw last;
	}

	/** True when {@code dest} exists and matches the expected hash (and size, when known). */
	public static boolean isValid(Path dest, String sha1, long size) {
		try {
			if (!Files.isRegularFile(dest)) {
				return false;
			}
			if (size > 0 && Files.size(dest) != size) {
				return false;
			}
			return sha1 == null || sha1.equalsIgnoreCase(Hashing.sha1(dest));
		} catch (IOException e) {
			return false;
		}
	}

	/**
	 * Ensures {@code dest} holds the expected file. Looks at {@code alternates} (e.g. the official launcher's
	 * cache) before hitting the network.
	 *
	 * @return true when a download actually happened
	 */
	public boolean fetch(String url, Path dest, String sha1, long size, List<Path> alternates) throws IOException {
		if (isValid(dest, sha1, size)) {
			return false;
		}
		Files.createDirectories(dest.toAbsolutePath().getParent());
		for (Path alt : alternates) {
			if (sha1 != null && isValid(alt, sha1, size)) {
				Files.copy(alt, dest, StandardCopyOption.REPLACE_EXISTING);
				return false;
			}
		}
		IOException last = null;
		for (int attempt = 0; attempt < 3; attempt++) {
			Path tmp = dest.resolveSibling(dest.getFileName() + ".part");
			try {
				HttpRequest req = HttpRequest.newBuilder(URI.create(url)).header("User-Agent", userAgent)
						.timeout(Duration.ofMinutes(10)).GET().build();
				HttpResponse<InputStream> resp = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
				if (resp.statusCode() / 100 != 2) {
					resp.body().close();
					throw new IOException("HTTP " + resp.statusCode() + " for " + url);
				}
				try (InputStream in = resp.body()) {
					Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
				}
				if (!isValid(tmp, sha1, size)) {
					throw new IOException("Checksum mismatch for " + url);
				}
				Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
				return true;
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				throw new IOException("Interrupted while downloading " + url, e);
			} catch (IOException e) {
				last = e;
				try {
					Files.deleteIfExists(tmp);
				} catch (IOException ignored) {
					// best effort
				}
			}
		}
		throw last;
	}

	public boolean fetch(String url, Path dest, String sha1, long size) throws IOException {
		return fetch(url, dest, sha1, size, List.of());
	}
}
