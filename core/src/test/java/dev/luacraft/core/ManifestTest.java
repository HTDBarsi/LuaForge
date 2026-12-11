package dev.luacraft.core;

import dev.luacraft.core.manifest.LuaMod;
import dev.luacraft.core.manifest.ManifestException;
import dev.luacraft.core.manifest.ModDiscovery;
import dev.luacraft.core.manifest.ModManifest;
import dev.luacraft.core.manifest.VersionRange;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManifestTest {
	static final String MIN = "{\"id\":\"%s\",\"version\":\"1.0.0\",\"entrypoints\":{\"main\":\"scripts/main.lua\"}}";

	@Test
	void versionRanges() throws Exception {
		assertTrue(VersionRange.parse("*").matches("9.9"));
		assertTrue(VersionRange.parse(">=0.1").matches("0.1"));
		assertTrue(VersionRange.parse(">=0.1").matches("1.0.0"));
		assertFalse(VersionRange.parse(">=0.2").matches("0.1"));
		assertTrue(VersionRange.parse("1.21.11").matches("1.21.11"));
		assertFalse(VersionRange.parse("1.21.11").matches("1.21.10"));
		assertThrows(ManifestException.class, () -> VersionRange.parse(">=banana"));
	}

	@Test
	void manifestRequiresIdVersionAndMain() {
		assertThrows(ManifestException.class, () -> ModManifest.parse("{}", "x"));
		assertThrows(ManifestException.class, () -> ModManifest.parse("{\"id\":\"Bad-Id\",\"version\":\"1\",\"entrypoints\":{\"main\":\"a.lua\"}}", "x"));
		assertThrows(ManifestException.class, () -> ModManifest.parse("{\"id\":\"minecraft\",\"version\":\"1\",\"entrypoints\":{\"main\":\"a.lua\"}}", "x"));
		assertThrows(ManifestException.class, () -> ModManifest.parse("{\"id\":\"ok_id\",\"version\":\"1\"}", "x"));
		assertThrows(ManifestException.class, () -> ModManifest.parse("not json", "x"));
	}

	@Test
	void errorMessagesNameTheFile() {
		ManifestException e = assertThrows(ManifestException.class, () -> ModManifest.parse("{\"version\":\"1\"}", "mymod/mod.json"));
		assertTrue(e.getMessage().contains("mymod/mod.json"), e.getMessage());
	}

	@Test
	void incompatibleGameVersionIsRejected() throws Exception {
		ModManifest m = ModManifest.parse("{\"id\":\"old_mod\",\"version\":\"1\",\"minecraft\":\"1.20.1\",\"entrypoints\":{\"main\":\"a.lua\"}}", "x");
		ManifestException e = assertThrows(ManifestException.class, () -> m.checkCompatibility("0.1", "1.21.11", "x"));
		assertTrue(e.getMessage().contains("1.21.11"), e.getMessage());
	}

	@Test
	void entrypointsAcceptStringOrList() throws Exception {
		ModManifest m = ModManifest.parse("{\"id\":\"multi\",\"version\":\"1\",\"entrypoints\":{\"main\":[\"a.lua\",\"b.lua\"],\"client\":\"c.lua\"}}", "x");
		assertEquals(List.of("a.lua", "b.lua"), m.entrypoints.get("main"));
		assertEquals(List.of("c.lua"), m.entrypoints.get("client"));
	}

	@Test
	void discoversFoldersAndZipsAndRejectsDuplicates(@TempDir Path dir) throws Exception {
		Path luamods = dir.resolve("luamods");
		Path folder = luamods.resolve("alpha");
		Files.createDirectories(folder.resolve("scripts"));
		Files.writeString(folder.resolve("mod.json"), String.format(MIN, "alpha"));
		Files.writeString(folder.resolve("scripts/main.lua"), "-- alpha");

		Path zip = luamods.resolve("beta.zip");
		try (OutputStream os = Files.newOutputStream(zip); ZipOutputStream z = new ZipOutputStream(os)) {
			z.putNextEntry(new ZipEntry("mod.json"));
			z.write(String.format(MIN, "beta").getBytes(StandardCharsets.UTF_8));
			z.putNextEntry(new ZipEntry("scripts/main.lua"));
			z.write("-- beta".getBytes(StandardCharsets.UTF_8));
		}
		Path dup = luamods.resolve("gamma_copy");
		Files.createDirectories(dup.resolve("scripts"));
		Files.writeString(dup.resolve("mod.json"), String.format(MIN, "alpha"));
		Files.writeString(dup.resolve("scripts/main.lua"), "-- dup");
		Files.createDirectories(luamods.resolve("not_a_mod"));

		ModDiscovery.Result r = ModDiscovery.discover(List.of(luamods), List.of());
		try {
			checkDiscovered(r);
		} finally {
			r.close();
		}
	}

	private static void checkDiscovered(ModDiscovery.Result r) throws Exception {
		List<String> ids = r.mods.stream().map(LuaMod::id).toList();
		assertEquals(List.of("alpha", "beta"), ids);
		assertTrue(r.errors.stream().anyMatch(e -> e.contains("duplicate mod id 'alpha'")), r.errors.toString());
		assertTrue(r.warnings.stream().anyMatch(w -> w.contains("not_a_mod")), r.warnings.toString());
		assertEquals("-- beta", r.mods.get(1).source.readText("scripts/main.lua"));
	}

	@Test
	void missingEntrypointFileIsReported(@TempDir Path dir) throws Exception {
		Files.writeString(dir.resolve("mod.json"), String.format(MIN, "nofile"));
		ManifestException e = assertThrows(ManifestException.class, () -> ModDiscovery.open(dir));
		assertTrue(e.getMessage().contains("scripts/main.lua"), e.getMessage());
	}
}
