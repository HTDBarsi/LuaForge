package dev.luacraft.launcher.java;

import dev.luacraft.launcher.util.Dirs;
import dev.luacraft.launcher.util.Os;
import dev.luacraft.launcher.util.Reporter;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Downloads an Eclipse Temurin JRE from Adoptium into LuaCraft's runtimes directory. */
public final class JavaDownloader {
	private final Os os;
	private final Dirs dirs;
	private final Reporter reporter;

	public JavaDownloader(Os os, Dirs dirs, Reporter reporter) {
		this.os = os;
		this.dirs = dirs;
		this.reporter = reporter;
	}

	public static String downloadUrl(Os os, int major) {
		return "https://api.adoptium.net/v3/binary/latest/" + major + "/ga/" + os.adoptiumOs() + "/" + os.adoptiumArch()
				+ "/jre/hotspot/normal/eclipse";
	}

	/** @return the JAVA home of the installed runtime */
	public Path install(int major) throws IOException, InterruptedException {
		Path target = dirs.luacraftHome().resolve("runtimes").resolve("temurin-" + major + "-" + os.adoptiumArch());
		Path exe = target.resolve("bin").resolve(os.exe("java"));
		if (Files.isRegularFile(exe)) {
			return target;
		}
		String url = downloadUrl(os, major);
		reporter.info("Downloading Java " + major + " (Eclipse Temurin) from " + url);
		Files.createDirectories(target.getParent());
		Path archive = target.getParent().resolve("temurin-" + major + (os.isWindows() ? ".zip" : ".tar.gz"));
		HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.ALWAYS).build();
		HttpResponse<InputStream> r = client.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofInputStream());
		if (r.statusCode() != 200) {
			throw new IOException("Adoptium returned HTTP " + r.statusCode() + " for " + url);
		}
		try (InputStream in = r.body()) {
			Files.copy(in, archive, StandardCopyOption.REPLACE_EXISTING);
		}
		Path tmp = target.getParent().resolve("temurin-" + major + ".tmp");
		deleteTree(tmp);
		Files.createDirectories(tmp);
		if (os.isWindows()) {
			unzip(archive, tmp);
		} else {
			Process p = new ProcessBuilder("tar", "-xzf", archive.toString(), "-C", tmp.toString()).inheritIO().start();
			if (!p.waitFor(300, TimeUnit.SECONDS) || p.exitValue() != 0) {
				throw new IOException("tar failed extracting " + archive);
			}
		}
		Path inner;
		try (var s = Files.list(tmp)) {
			inner = s.filter(Files::isDirectory).findFirst().orElseThrow(() -> new IOException("Unexpected Java archive layout"));
		}
		Path home = Files.isDirectory(inner.resolve("Contents").resolve("Home")) ? inner.resolve("Contents").resolve("Home") : inner;
		deleteTree(target);
		Files.move(home, target);
		deleteTree(tmp);
		Files.deleteIfExists(archive);
		if (!os.isWindows()) {
			target.resolve("bin").resolve("java").toFile().setExecutable(true);
		}
		return target;
	}

	private static void unzip(Path zip, Path dest) throws IOException {
		try (ZipFile zf = new ZipFile(zip.toFile())) {
			Enumeration<? extends ZipEntry> en = zf.entries();
			while (en.hasMoreElements()) {
				ZipEntry e = en.nextElement();
				Path out = dest.resolve(e.getName()).normalize();
				if (!out.startsWith(dest)) {
					throw new IOException("Blocked zip entry outside target: " + e.getName());
				}
				if (e.isDirectory()) {
					Files.createDirectories(out);
				} else {
					Files.createDirectories(out.getParent());
					try (InputStream in = zf.getInputStream(e)) {
						Files.copy(in, out, StandardCopyOption.REPLACE_EXISTING);
					}
				}
			}
		}
	}

	private static void deleteTree(Path p) throws IOException {
		if (!Files.exists(p)) {
			return;
		}
		try (var s = Files.walk(p)) {
			for (Path x : (Iterable<Path>) s.sorted(java.util.Comparator.reverseOrder())::iterator) {
				Files.delete(x);
			}
		}
	}
}
