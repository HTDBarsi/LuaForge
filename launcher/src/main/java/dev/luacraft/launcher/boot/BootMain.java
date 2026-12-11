package dev.luacraft.launcher.boot;

import com.google.gson.JsonObject;
import dev.luacraft.launcher.patch.HookSpec;
import dev.luacraft.launcher.patch.HookTransformer;
import dev.luacraft.launcher.util.Json;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Entry point inside the game JVM ({@code java -cp launcher-libs dev.luacraft.launcher.boot.BootMain <game args>}).
 * Builds the patching class loader, initialises the LuaCraft runtime inside it and then calls the real Minecraft main.
 */
public final class BootMain {
	private BootMain() { }

	public static void main(String[] args) throws Throwable {
		String descPath = System.getProperty("luacraft.launch");
		if (descPath == null) {
			System.err.println("[LuaCraft] -Dluacraft.launch=<descriptor> is required; start the game with `luacraft run`.");
			System.exit(2);
		}
		LaunchDescriptor d = LaunchDescriptor.read(Path.of(descPath));

		List<URL> urls = new ArrayList<>();
		for (String s : d.runtimeClasspath) {
			urls.add(Path.of(s).toUri().toURL());
		}
		for (String s : d.gameClasspath) {
			urls.add(Path.of(s).toUri().toURL());
		}
		LuaCraftClassLoader loader = new LuaCraftClassLoader(urls);
		Thread.currentThread().setContextClassLoader(loader);

		List<HookSpec> hooks;
		try (InputStream in = loader.getResourceAsStream("luacraft-hooks.json")) {
			if (in == null) {
				throw new IllegalStateException("luacraft-hooks.json not found in the LuaCraft runtime jars");
			}
			JsonObject root = Json.COMPACT.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
			hooks = HookSpec.parse(root);
		}
		HookTransformer transformer = new HookTransformer(hooks, loader::classBytes);
		loader.setTransformer(transformer);

		Class<?> entry = loader.loadClass("dev.luacraft.loader.LoaderEntry");
		Supplier<List<String>> hookReport = () -> {
			List<String> lines = new ArrayList<>();
			for (String p : transformer.problems()) {
				lines.add("problem|" + p);
			}
			for (String a : transformer.applied()) {
				lines.add("applied|" + a);
			}
			for (HookSpec h : transformer.unapplied()) {
				lines.add("unapplied|" + h.side + "|" + h.id);
			}
			return lines;
		};
		entry.getMethod("init", String.class, Supplier.class).invoke(null, descPath, hookReport);

		Class<?> main = loader.loadClass(d.mainClass);
		Method m = main.getMethod("main", String[].class);
		try {
			m.invoke(null, (Object) args);
		} catch (InvocationTargetException e) {
			throw e.getCause();
		}
	}
}
