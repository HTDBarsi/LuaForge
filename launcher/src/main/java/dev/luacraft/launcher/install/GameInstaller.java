package dev.luacraft.launcher.install;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luacraft.launcher.remap.JarRemapper;
import dev.luacraft.launcher.remap.MojangMappings;
import dev.luacraft.launcher.util.Json;
import dev.luacraft.launcher.util.Os;
import dev.luacraft.launcher.util.Reporter;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Downloads the official game files from Mojang (piston-meta / libraries.minecraft.net / resources.download.minecraft.net),
 * verifies them and remaps the game jar to Mojang's readable names.
 */
public final class GameInstaller {
	public static final String MANIFEST_URL = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
	private static final String ASSET_URL = "https://resources.download.minecraft.net/";

	private final Path cache;
	private final Os os;
	private final Downloader downloader;
	private final Reporter reporter;
	private final List<Path> alternateRoots;

	/**
	 * @param cache          LuaCraft's own cache directory
	 * @param alternateRoots directories laid out like {@code .minecraft} whose libraries/assets may be reused
	 */
	public GameInstaller(Path cache, Os os, Downloader downloader, Reporter reporter, List<Path> alternateRoots) {
		this.cache = cache;
		this.os = os;
		this.downloader = downloader;
		this.reporter = reporter;
		this.alternateRoots = alternateRoots;
	}

	public GameVersion fetchVersion(String id) throws IOException {
		Path local = cache.resolve("versions").resolve(id).resolve(id + ".json");
		if (Files.isRegularFile(local)) {
			return new GameVersion(Json.readObject(local));
		}
		reporter.info("Fetching version manifest");
		JsonObject manifest = Json.parseObject(downloader.getString(MANIFEST_URL));
		for (JsonElement el : manifest.getAsJsonArray("versions")) {
			JsonObject v = el.getAsJsonObject();
			if (v.get("id").getAsString().equals(id)) {
				String text = downloader.getString(v.get("url").getAsString());
				Files.createDirectories(local.getParent());
				Files.write(local, text.getBytes(StandardCharsets.UTF_8));
				return new GameVersion(Json.parseObject(text));
			}
		}
		throw new IOException("Minecraft version '" + id + "' not found in Mojang's version manifest");
	}

	public InstalledGame install(String versionId, Side side, boolean withAssets) throws IOException {
		GameVersion version = fetchVersion(versionId);
		Path vdir = cache.resolve("versions").resolve(versionId);
		Path mapped = cache.resolve("mapped").resolve(versionId).resolve(side.key() + "-mojmap.jar");

		GameVersion.Download jarDl = version.download(side.key());
		GameVersion.Download mapDl = version.download(side.key() + "_mappings");
		if (jarDl == null || mapDl == null) {
			throw new IOException("Version " + versionId + " has no " + side.key() + " jar or mappings; "
					+ "LuaCraft needs the official obfuscation maps.");
		}
		Path rawJar = vdir.resolve(side.key() + ".jar");
		Path mappingFile = vdir.resolve(side.key() + "_mappings.txt");
		report("Downloading " + side.key() + " jar", downloader.fetch(jarDl.url, rawJar, jarDl.sha1, jarDl.size));
		report("Downloading " + side.key() + " mappings", downloader.fetch(mapDl.url, mappingFile, mapDl.sha1, mapDl.size));

		List<Path> libs = new ArrayList<>();
		Path gameJar = rawJar;
		String mainClass = version.mainClass();
		if (side == Side.CLIENT) {
			libs.addAll(downloadLibraries(version.libraries(os)));
		} else {
			Bundle b = unpackServerBundle(rawJar, vdir.resolve("server-bundle"));
			gameJar = b.gameJar;
			libs.addAll(b.libraries);
			mainClass = b.mainClass;
		}

		if (!Files.isRegularFile(mapped) || Files.getLastModifiedTime(mapped).compareTo(Files.getLastModifiedTime(gameJar)) < 0) {
			reporter.info("Remapping " + side.key() + " jar to Mojang names (one-time, cached)");
			long t0 = System.currentTimeMillis();
			MojangMappings mappings = MojangMappings.parse(mappingFile);
			int n = new JarRemapper(mappings).remap(gameJar, mapped);
			reporter.info("Remapped " + n + " classes in " + (System.currentTimeMillis() - t0) / 1000 + "s");
		}

		Path assetsRoot = null;
		Path logging = null;
		if (side == Side.CLIENT) {
			GameVersion.Download log = version.logging();
			if (log != null) {
				logging = cache.resolve("assets").resolve("log_configs").resolve(Path.of(log.url).getFileName().toString());
				downloader.fetch(log.url, logging, log.sha1, log.size);
			}
			if (withAssets) {
				assetsRoot = downloadAssets(version);
			}
		}
		return new InstalledGame(version, side, mapped, libs, mainClass, assetsRoot, logging);
	}

	private void report(String what, boolean downloaded) {
		if (downloaded) {
			reporter.info(what);
		}
	}

	private List<Path> downloadLibraries(List<GameVersion.Library> libs) throws IOException {
		List<Path> out = new ArrayList<>();
		Path root = cache.resolve("libraries");
		ExecutorService pool = Executors.newFixedThreadPool(8);
		try {
			List<Future<Boolean>> futures = new ArrayList<>();
			for (GameVersion.Library l : libs) {
				Path dest = root.resolve(l.path);
				out.add(dest);
				List<Path> alt = new ArrayList<>();
				for (Path a : alternateRoots) {
					alt.add(a.resolve("libraries").resolve(l.path));
				}
				futures.add(pool.submit(() -> downloader.fetch(l.download.url, dest, l.download.sha1, l.download.size, alt)));
			}
			int downloaded = 0;
			for (Future<Boolean> f : futures) {
				downloaded += wait(f) ? 1 : 0;
			}
			if (downloaded > 0) {
				reporter.info("Downloaded " + downloaded + " libraries");
			}
		} finally {
			pool.shutdown();
		}
		return out;
	}

	private Path downloadAssets(GameVersion version) throws IOException {
		Path root = cache.resolve("assets");
		GameVersion.Download idx = version.assetIndex();
		Path indexFile = root.resolve("indexes").resolve(version.assetIndexId() + ".json");
		downloader.fetch(idx.url, indexFile, idx.sha1, idx.size);
		JsonObject objects = Json.readObject(indexFile).getAsJsonObject("objects");
		ExecutorService pool = Executors.newFixedThreadPool(16);
		AtomicLong done = new AtomicLong();
		AtomicLong fetched = new AtomicLong();
		long total = objects.size();
		try {
			List<Future<?>> futures = new ArrayList<>();
			for (Map.Entry<String, JsonElement> e : objects.entrySet()) {
				JsonObject o = e.getValue().getAsJsonObject();
				String hash = o.get("hash").getAsString();
				long size = o.get("size").getAsLong();
				String rel = hash.substring(0, 2) + "/" + hash;
				Path dest = root.resolve("objects").resolve(hash.substring(0, 2)).resolve(hash);
				List<Path> alt = new ArrayList<>();
				for (Path a : alternateRoots) {
					alt.add(a.resolve("assets").resolve("objects").resolve(hash.substring(0, 2)).resolve(hash));
				}
				futures.add(pool.submit(() -> {
					if (downloader.fetch(ASSET_URL + rel, dest, hash, size, alt)) {
						fetched.incrementAndGet();
					}
					long d = done.incrementAndGet();
					if (d % 250 == 0 || d == total) {
						reporter.progress("assets", d, total);
					}
					return null;
				}));
			}
			for (Future<?> f : futures) {
				wait(f);
			}
		} finally {
			pool.shutdown();
		}
		if (fetched.get() > 0) {
			reporter.info("Downloaded " + fetched.get() + " asset files");
		}
		return root;
	}

	private static <T> T wait(Future<T> f) throws IOException {
		try {
			return f.get();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("Interrupted", e);
		} catch (java.util.concurrent.ExecutionException e) {
			if (e.getCause() instanceof IOException) {
				throw (IOException) e.getCause();
			}
			throw new IOException(e.getCause());
		}
	}

	private static final class Bundle {
		Path gameJar;
		List<Path> libraries = new ArrayList<>();
		String mainClass;
	}

	/** Extracts the game jar and libraries embedded in Mojang's server "bundler" jar. */
	static Bundle unpackServerBundle(Path bundle, Path outDir) throws IOException {
		Bundle b = new Bundle();
		try (ZipFile zip = new ZipFile(bundle.toFile())) {
			b.mainClass = readText(zip, "META-INF/main-class").trim();
			String versions = readText(zip, "META-INF/versions.list").trim();
			String[] vparts = versions.split("\t");
			b.gameJar = extract(zip, "META-INF/versions/" + vparts[2], outDir.resolve("versions").resolve(vparts[2]));
			String libs = readText(zip, "META-INF/libraries.list");
			for (String line : libs.split("\\R")) {
				if (line.isBlank()) {
					continue;
				}
				String[] p = line.split("\t");
				b.libraries.add(extract(zip, "META-INF/libraries/" + p[2], outDir.resolve("libraries").resolve(p[2])));
			}
		}
		return b;
	}

	private static String readText(ZipFile zip, String name) throws IOException {
		ZipEntry e = zip.getEntry(name);
		if (e == null) {
			throw new IOException(zip.getName() + " is not a Mojang server bundle (missing " + name + ")");
		}
		try (InputStream in = zip.getInputStream(e)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private static Path extract(ZipFile zip, String entry, Path dest) throws IOException {
		ZipEntry e = zip.getEntry(entry);
		if (e == null) {
			throw new IOException("Missing " + entry + " in server bundle");
		}
		if (Files.isRegularFile(dest) && Files.size(dest) == e.getSize()) {
			return dest;
		}
		Files.createDirectories(dest.getParent());
		try (InputStream in = zip.getInputStream(e)) {
			Files.copy(in, dest, StandardCopyOption.REPLACE_EXISTING);
		}
		return dest;
	}
}
