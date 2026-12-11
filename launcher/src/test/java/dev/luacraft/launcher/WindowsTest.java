package dev.luacraft.launcher;

import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;
import com.google.gson.JsonObject;
import dev.luacraft.launcher.install.GameVersion;
import dev.luacraft.launcher.install.InstalledGame;
import dev.luacraft.launcher.install.Side;
import dev.luacraft.launcher.java.JavaDownloader;
import dev.luacraft.launcher.java.JavaLocator;
import dev.luacraft.launcher.run.Distribution;
import dev.luacraft.launcher.run.LaunchBuilder;
import dev.luacraft.launcher.run.LaunchOptions;
import dev.luacraft.launcher.run.LaunchPlan;
import dev.luacraft.launcher.util.Dirs;
import dev.luacraft.launcher.util.Json;
import dev.luacraft.launcher.util.Os;
import org.junit.jupiter.api.Test;

import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Windows behaviour tested on any OS: a Windows-flavoured in-memory file system (drive letters, backslashes) stands in
 * for the real thing. This verifies our path logic, not Windows itself (see docs/windows.md for what that leaves open).
 */
class WindowsTest {
	private static final Os WIN = Os.of("Windows 11", "amd64");

	private static FileSystem windowsFs() {
		return Jimfs.newFileSystem(Configuration.windows().toBuilder().setWorkingDirectory("C:\\work").build());
	}

	@Test
	void osDetectionAndConstants() {
		assertEquals(Os.Family.WINDOWS, WIN.family);
		assertEquals("windows", WIN.mojangName());
		assertEquals("x86_64", WIN.arch);
		assertEquals(";", WIN.classpathSeparator());
		assertEquals("java.exe", WIN.exe("java"));
		assertEquals("windows", WIN.adoptiumOs());
		assertEquals("x64", WIN.adoptiumArch());
		assertEquals("aarch64", Os.of("Windows 10", "aarch64").adoptiumArch());
		assertEquals(":", Os.of("Linux", "amd64").classpathSeparator());
		assertEquals("osx", Os.of("Mac OS X", "aarch64").mojangName());
	}

	@Test
	void directoriesFollowWindowsConventions() throws Exception {
		try (FileSystem fs = windowsFs()) {
			Dirs d = new Dirs(WIN, Map.of("LOCALAPPDATA", "C:\\Users\\me\\AppData\\Local", "APPDATA", "C:\\Users\\me\\AppData\\Roaming"), fs, "C:\\Users\\me");
			assertEquals("C:\\Users\\me\\AppData\\Local\\LuaCraft", d.luacraftHome().toString());
			assertEquals("C:\\Users\\me\\AppData\\Roaming\\.minecraft", d.officialMinecraftDir().toString());
		}
	}

	@Test
	void environmentVariablesAreCaseInsensitiveAndFallBackToUserProfile() throws Exception {
		try (FileSystem fs = windowsFs()) {
			Dirs mixed = new Dirs(WIN, Map.of("LocalAppData", "D:\\Data\\Local", "AppData", "D:\\Data\\Roaming"), fs, "C:\\Users\\me");
			assertEquals("D:\\Data\\Local\\LuaCraft", mixed.luacraftHome().toString());
			assertEquals("D:\\Data\\Roaming\\.minecraft", mixed.officialMinecraftDir().toString());
			Dirs none = new Dirs(WIN, Map.of(), fs, "C:\\Users\\me");
			assertEquals("C:\\Users\\me\\AppData\\Local\\LuaCraft", none.luacraftHome().toString());
			assertEquals("C:\\Users\\me\\AppData\\Roaming\\.minecraft", none.officialMinecraftDir().toString());
			Dirs override = new Dirs(WIN, Map.of("LUACRAFT_HOME", "E:\\lc"), fs, "C:\\Users\\me");
			assertEquals("E:\\lc", override.luacraftHome().toString());
		}
	}

	@Test
	void directoriesOnOtherSystems() throws Exception {
		try (FileSystem fs = Jimfs.newFileSystem(Configuration.unix())) {
			Dirs linux = new Dirs(Os.of("Linux", "amd64"), Map.of(), fs, "/home/me");
			assertEquals("/home/me/.local/share/luacraft", linux.luacraftHome().toString());
			assertEquals("/home/me/.minecraft", linux.officialMinecraftDir().toString());
			Dirs mac = new Dirs(Os.of("Mac OS X", "aarch64"), Map.of(), fs, "/Users/me");
			assertEquals("/Users/me/Library/Application Support/LuaCraft", mac.luacraftHome().toString());
		}
	}

	@Test
	void argFileQuotingPreservesBackslashes() {
		assertEquals("\"C:\\\\Users\\\\me\\\\My Mods\\\\a.jar\"", LaunchBuilder.quoteArgFileArg("C:\\Users\\me\\My Mods\\a.jar"));
		assertEquals("\"say \\\"hi\\\"\"", LaunchBuilder.quoteArgFileArg("say \"hi\""));
	}

	@Test
	void offlineUuidMatchesMinecraftsAlgorithm() {
		// Same algorithm as the game: UUID.nameUUIDFromBytes("OfflinePlayer:<name>")
		assertEquals("b50ad385829d3141a2167e7d7539ba7f", LaunchBuilder.offlineUuid("Notch"));
		assertEquals(32, LaunchBuilder.offlineUuid("LuaCraftDev").length());
		assertFalse(LaunchBuilder.offlineUuid("a").equals(LaunchBuilder.offlineUuid("b")));
	}

	@Test
	void launchPlanOnWindowsUsesArgFileSemicolonsAndShortCommandLine() throws Exception {
		try (FileSystem fs = windowsFs()) {
			Path cache = fs.getPath("C:\\Users\\me\\AppData\\Local\\LuaCraft\\cache");
			Path libs = cache.resolve("libraries");
			List<Path> libList = new java.util.ArrayList<>();
			for (int i = 0; i < 300; i++) {
				libList.add(libs.resolve("org\\example\\lib" + i + "\\1.0\\lib" + i + "-1.0.jar"));
			}
			JsonObject v = Json.parseObject("{\"id\":\"1.21.11\",\"type\":\"release\",\"mainClass\":\"net.minecraft.client.main.Main\","
					+ "\"assetIndex\":{\"id\":\"29\",\"url\":\"u\",\"sha1\":\"s\",\"size\":1},"
					+ "\"arguments\":{\"game\":[\"--username\",\"${auth_player_name}\",\"--version\",\"${version_name}\",\"--assetsDir\",\"${assets_root}\","
					+ "{\"rules\":[{\"action\":\"allow\",\"features\":{\"is_demo_user\":true}}],\"value\":\"--demo\"}],"
					+ "\"jvm\":[{\"rules\":[{\"action\":\"allow\",\"os\":{\"name\":\"osx\"}}],\"value\":\"-XstartOnFirstThread\"},\"-Djava.library.path=${natives_directory}\",\"-cp\",\"${classpath}\"]}}");
			InstalledGame game = new InstalledGame(new GameVersion(v), Side.CLIENT, cache.resolve("mapped\\1.21.11\\client-mojmap.jar"), libList,
					"net.minecraft.client.main.Main", cache.resolve("assets"), null);
			Distribution dist = new Distribution(fs.getPath("C:\\Program Files\\LuaCraft"),
					List.of(fs.getPath("C:\\Program Files\\LuaCraft\\lib\\luacraft-launcher.jar"), fs.getPath("C:\\Program Files\\LuaCraft\\lib\\gson.jar")),
					List.of(fs.getPath("C:\\Program Files\\LuaCraft\\runtime\\luacraft-loader.jar")));
			LaunchOptions o = new LaunchOptions();
			o.mods.add(fs.getPath("C:\\Users\\me\\My Mods\\ruby_mod"));
			o.memory = "3G";
			Path instance = fs.getPath("C:\\Users\\me\\AppData\\Local\\LuaCraft\\instances\\ruby_mod");
			LaunchPlan plan = new LaunchBuilder(WIN).build(game, o, dist, fs.getPath("C:\\Program Files\\Java\\jdk-21\\bin\\java.exe"), 21, instance, cache);

			assertEquals(2, plan.command.size(), "the command line stays short because everything is in the @argfile");
			assertTrue(plan.command.get(1).startsWith("@C:\\"));
			String args = Files.readString(plan.argFile);
			assertTrue(args.contains("\"-Xmx3G\""), args);
			assertTrue(args.contains("C:\\\\Program Files\\\\LuaCraft\\\\lib\\\\luacraft-launcher.jar;C:\\\\Program Files\\\\LuaCraft\\\\lib\\\\gson.jar"), args);
			assertTrue(args.contains("dev.luacraft.launcher.boot.BootMain"), args);
			assertTrue(args.contains("\"--username\"") && args.contains("\"LuaCraftDev\""), args);
			assertFalse(args.contains("--demo"), "feature-gated args are skipped");
			assertFalse(args.contains("XstartOnFirstThread"), "macOS-only args are skipped on Windows");
			assertFalse(args.contains("${"), "all variables resolved: " + args);

			String desc = Files.readString(plan.descriptor);
			JsonObject d = Json.parseObject(desc);
			assertEquals(301, d.getAsJsonArray("gameClasspath").size());
			assertEquals("C:\\Users\\me\\My Mods\\ruby_mod", d.getAsJsonArray("modPaths").get(0).getAsString());
			assertTrue(Files.isDirectory(instance.resolve("luamods")));
		}
	}

	@Test
	void javaVersionParsing() {
		assertEquals(21, JavaLocator.parseMajor("openjdk version \"21.0.5\" 2024-10-15 LTS"));
		assertEquals(17, JavaLocator.parseMajor("java version \"17.0.9\" 2023-10-17"));
		assertEquals(8, JavaLocator.parseMajor("java version \"1.8.0_392\""));
		assertEquals(21, JavaLocator.parseMajor("IMPLEMENTOR=\"Eclipse Adoptium\"\nJAVA_VERSION=\"21.0.2\"\n"));
		assertEquals(25, JavaLocator.parseMajor("openjdk version \"25\" 2025-09-16"));
		assertEquals(-1, JavaLocator.parseMajor("command not found"));
	}

	@Test
	void windowsRegistryOutputIsParsed() {
		String out = "\r\nHKEY_LOCAL_MACHINE\\SOFTWARE\\JavaSoft\\JDK\\21.0.5\r\n    JavaHome    REG_SZ    C:\\Program Files\\Java\\jdk-21.0.5\r\n\r\n"
				+ "HKEY_LOCAL_MACHINE\\SOFTWARE\\Eclipse Adoptium\\JRE\\17.0.9.9\\hotspot\\MSI\r\n    JavaHome    REG_SZ    C:\\Program Files\\Eclipse Adoptium\\jre-17.0.9.9-hotspot\\\r\n";
		assertEquals(List.of("C:\\Program Files\\Java\\jdk-21.0.5", "C:\\Program Files\\Eclipse Adoptium\\jre-17.0.9.9-hotspot\\"), JavaLocator.parseRegistryJavaHomes(out));
	}

	@Test
	void javaDownloadUrlTargetsTheRightPlatform() {
		assertEquals("https://api.adoptium.net/v3/binary/latest/21/ga/windows/x64/jre/hotspot/normal/eclipse", JavaDownloader.downloadUrl(WIN, 21));
		assertEquals("https://api.adoptium.net/v3/binary/latest/21/ga/mac/aarch64/jre/hotspot/normal/eclipse", JavaDownloader.downloadUrl(Os.of("Mac OS X", "aarch64"), 21));
		assertEquals("https://api.adoptium.net/v3/binary/latest/21/ga/linux/x64/jre/hotspot/normal/eclipse", JavaDownloader.downloadUrl(Os.of("Linux", "amd64"), 21));
	}

	@Test
	void nativesAreSelectedByClassifierAndArchitecture() {
		String libs = "[" + lib("org.lwjgl:lwjgl:3.3.3", "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3.jar") + ","
				+ lib("org.lwjgl:lwjgl:3.3.3:natives-windows", "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-windows.jar", "windows") + ","
				+ lib("org.lwjgl:lwjgl:3.3.3:natives-windows-arm64", "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-windows-arm64.jar", "windows") + ","
				+ lib("org.lwjgl:lwjgl:3.3.3:natives-windows-x86", "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-windows-x86.jar", "windows") + ","
				+ lib("org.lwjgl:lwjgl:3.3.3:natives-linux", "org/lwjgl/lwjgl/3.3.3/lwjgl-3.3.3-natives-linux.jar", "linux") + "]";
		GameVersion v = new GameVersion(Json.parseObject("{\"id\":\"x\",\"libraries\":" + libs + "}"));
		assertEquals(List.of("lwjgl-3.3.3.jar", "lwjgl-3.3.3-natives-windows.jar"), names(v.libraries(Os.of("Windows 11", "amd64"))));
		assertEquals(List.of("lwjgl-3.3.3.jar", "lwjgl-3.3.3-natives-windows-arm64.jar"), names(v.libraries(Os.of("Windows 11", "aarch64"))));
		assertEquals(List.of("lwjgl-3.3.3.jar", "lwjgl-3.3.3-natives-linux.jar"), names(v.libraries(Os.of("Linux", "amd64"))));
	}

	private static List<String> names(List<GameVersion.Library> l) {
		return l.stream().map(x -> Path.of(x.path).getFileName().toString()).toList();
	}

	private static String lib(String name, String path, String... os) {
		String rules = os.length == 0 ? "" : ",\"rules\":[{\"action\":\"allow\",\"os\":{\"name\":\"" + os[0] + "\"}}]";
		return "{\"name\":\"" + name + "\",\"downloads\":{\"artifact\":{\"path\":\"" + path + "\",\"url\":\"u\",\"sha1\":\"s\",\"size\":1}}" + rules + "}";
	}
}
