package dev.luacraft.launcher.boot;

import dev.luacraft.launcher.patch.HookTransformer;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.security.CodeSource;
import java.security.ProtectionDomain;
import java.util.List;

/**
 * Class loader for the game, the LuaCraft runtime and their libraries. It does not delegate to the application class
 * path (the launcher and ASM live there), only to the JDK, and patches classes with the {@link HookTransformer}
 * while defining them.
 */
public final class LuaCraftClassLoader extends URLClassLoader {
	static {
		ClassLoader.registerAsParallelCapable();
	}

	private volatile HookTransformer transformer;

	public LuaCraftClassLoader(List<URL> urls) {
		super(urls.toArray(new URL[0]), ClassLoader.getPlatformClassLoader());
	}

	public void setTransformer(HookTransformer transformer) {
		this.transformer = transformer;
	}

	/** Raw bytes of a class on this loader's class path, without loading it; {@code null} if absent. */
	public byte[] classBytes(String internalName) {
		try (InputStream in = getResourceAsStream(internalName + ".class")) {
			return in == null ? null : in.readAllBytes();
		} catch (IOException e) {
			return null;
		}
	}

	@Override
	protected Class<?> findClass(String name) throws ClassNotFoundException {
		HookTransformer t = transformer;
		if (t == null || !t.wants(name)) {
			return super.findClass(name);
		}
		String path = name.replace('.', '/') + ".class";
		URL url = findResource(path);
		if (url == null) {
			throw new ClassNotFoundException(name);
		}
		try (InputStream in = url.openStream()) {
			byte[] patched = t.transform(name, in.readAllBytes());
			CodeSource cs = new CodeSource(url, (java.security.cert.Certificate[]) null);
			return defineClass(name, patched, 0, patched.length, new ProtectionDomain(cs, null));
		} catch (IOException e) {
			throw new ClassNotFoundException(name, e);
		}
	}
}
