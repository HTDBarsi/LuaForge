package dev.luacraft.launcher.remap;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.MethodRemapper;
import org.objectweb.asm.commons.Remapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** Applies {@link MojangMappings} to a game jar using ASM, resolving inherited members through the class hierarchy. */
public final class JarRemapper {
	private static final class Hierarchy {
		final String superName;
		final String[] interfaces;

		Hierarchy(String superName, String[] interfaces) {
			this.superName = superName;
			this.interfaces = interfaces;
		}
	}

	private final MojangMappings mappings;
	private final Map<String, Hierarchy> hierarchy = new HashMap<>();
	private final Map<String, String> methodCache = new ConcurrentHashMap<>();
	private final Map<String, String> fieldCache = new ConcurrentHashMap<>();
	private final Remapper remapper = new GameRemapper();

	public JarRemapper(MojangMappings mappings) {
		this.mappings = mappings;
	}

	/** Remaps {@code input} into {@code output}. Returns the number of classes processed. */
	public int remap(Path input, Path output) throws IOException {
		Path tmp = output.resolveSibling(output.getFileName() + ".part");
		if (output.getParent() != null) {
			Files.createDirectories(output.getParent());
		}
		int count = 0;
		try (ZipFile zip = new ZipFile(input.toFile())) {
			List<? extends ZipEntry> entries = Collections.list((Enumeration<? extends ZipEntry>) zip.entries());
			for (ZipEntry e : entries) {
				if (e.getName().endsWith(".class")) {
					try (InputStream in = zip.getInputStream(e)) {
						ClassReader cr = new ClassReader(in);
						hierarchy.put(cr.getClassName(), new Hierarchy(cr.getSuperName(), cr.getInterfaces()));
					}
				}
			}
			try (OutputStream os = Files.newOutputStream(tmp);
				 ZipOutputStream zos = new ZipOutputStream(os)) {
				List<String> seen = new ArrayList<>();
				for (ZipEntry e : entries) {
					String name = e.getName();
					if (e.isDirectory() || isSignature(name)) {
						continue;
					}
					byte[] data;
					try (InputStream in = zip.getInputStream(e)) {
						data = in.readAllBytes();
					}
					String outName = name;
					if (name.endsWith(".class")) {
						ClassReader cr = new ClassReader(data);
						ClassWriter cw = new ClassWriter(0);
						cr.accept(new GameClassRemapper(cw), 0);
						data = cw.toByteArray();
						outName = remapper.map(cr.getClassName()) + ".class";
						count++;
					}
					ZipEntry ne = new ZipEntry(outName);
					ne.setTime(0);
					zos.putNextEntry(ne);
					zos.write(data);
					zos.closeEntry();
					seen.add(outName);
				}
			}
		}
		Files.move(tmp, output, StandardCopyOption.REPLACE_EXISTING);
		return count;
	}

	private static boolean isSignature(String name) {
		String n = name.toUpperCase(java.util.Locale.ROOT);
		return n.startsWith("META-INF/") && (n.endsWith(".SF") || n.endsWith(".RSA") || n.endsWith(".DSA"));
	}

	/** Readable name for a method looked up through the class hierarchy, or {@code null}. */
	private String lookup(Map<String, Map<String, String>> table, String owner, String key, int depth) {
		Map<String, String> own = table.get(owner);
		if (own != null) {
			String v = own.get(key);
			if (v != null) {
				return v;
			}
		}
		Hierarchy h = hierarchy.get(owner);
		if (h == null || depth > 64) {
			return null;
		}
		if (h.superName != null) {
			String v = lookup(table, h.superName, key, depth + 1);
			if (v != null) {
				return v;
			}
		}
		for (String i : h.interfaces) {
			String v = lookup(table, i, key, depth + 1);
			if (v != null) {
				return v;
			}
		}
		return null;
	}

	private final class GameRemapper extends Remapper {
		GameRemapper() {
			super(Opcodes.ASM9);
		}

		@Override
		public String map(String internalName) {
			String m = mappings.classes.get(internalName);
			return m != null ? m : internalName;
		}

		@Override
		public String mapMethodName(String owner, String name, String descriptor) {
			if (name.charAt(0) == '<') {
				return name;
			}
			String key = owner + '.' + name + descriptor;
			String cached = methodCache.get(key);
			if (cached == null) {
				String v = lookup(mappings.methods, owner, name + " " + descriptor, 0);
				cached = v != null ? v : name;
				methodCache.put(key, cached);
			}
			return cached;
		}

		@Override
		public String mapFieldName(String owner, String name, String descriptor) {
			String key = owner + '.' + name + ':' + descriptor;
			String cached = fieldCache.get(key);
			if (cached == null) {
				String v = lookup(mappings.fields, owner, name + " " + descriptor, 0);
				cached = v != null ? v : name;
				fieldCache.put(key, cached);
			}
			return cached;
		}

		@Override
		public String mapRecordComponentName(String owner, String name, String descriptor) {
			return mapFieldName(owner, name, descriptor);
		}
	}

	private final class GameClassRemapper extends ClassRemapper {
		GameClassRemapper(ClassVisitor cv) {
			super(cv, JarRemapper.this.remapper);
		}

		@Override
		protected MethodVisitor createMethodRemapper(MethodVisitor mv) {
			return new MethodRemapper(api, mv, remapper) {
				@Override
				public void visitInvokeDynamicInsn(String name, String descriptor, Handle bsm, Object... args) {
					String newName = name;
					if (args.length > 0 && args[0] instanceof Type && ((Type) args[0]).getSort() == Type.METHOD) {
						// LambdaMetafactory-style call sites: the indy name is the interface's single abstract method.
						Type iface = Type.getReturnType(descriptor);
						if (iface.getSort() == Type.OBJECT) {
							newName = remapper.mapMethodName(iface.getInternalName(), name, ((Type) args[0]).getDescriptor());
						}
					}
					Object[] mapped = new Object[args.length];
					for (int i = 0; i < args.length; i++) {
						mapped[i] = remapper.mapValue(args[i]);
					}
					mv.visitInvokeDynamicInsn(newName, remapper.mapMethodDesc(descriptor), (Handle) remapper.mapValue(bsm), mapped);
				}
			};
		}
	}
}
