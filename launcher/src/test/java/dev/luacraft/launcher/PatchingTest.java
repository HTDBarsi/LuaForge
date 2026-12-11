package dev.luacraft.launcher;

import dev.luacraft.launcher.patch.HookSpec;
import dev.luacraft.launcher.patch.HookTransformer;
import dev.luacraft.launcher.remap.JarRemapper;
import dev.luacraft.launcher.remap.MojangMappings;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.OutputStream;
import java.io.StringReader;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PatchingTest {
	private static final String MAPPINGS = String.join("\n",
			"# a comment",
			"com.example.Foo -> a:",
			"    int count -> a",
			"    1:1:void doIt(int) -> b",
			"    java.lang.String name() -> c",
			"com.example.Bar -> b:",
			"    com.example.Foo foo -> a",
			"    5:6:void run() -> a",
			"");

	/** An obfuscated pair: {@code b extends a}; {@code b.a()} calls the inherited {@code a.b(I)V} through {@code b}. */
	private static Path obfuscatedJar(Path dir) throws Exception {
		ClassWriter a = new ClassWriter(0);
		a.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "a", null, "java/lang/Object", null);
		a.visitField(Opcodes.ACC_PUBLIC, "a", "I", null, null).visitEnd();
		MethodVisitor init = a.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
		init.visitCode();
		init.visitVarInsn(Opcodes.ALOAD, 0);
		init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
		init.visitInsn(Opcodes.RETURN);
		init.visitMaxs(1, 1);
		init.visitEnd();
		MethodVisitor b = a.visitMethod(Opcodes.ACC_PUBLIC, "b", "(I)V", null, null);
		b.visitCode();
		b.visitVarInsn(Opcodes.ALOAD, 0);
		b.visitVarInsn(Opcodes.ILOAD, 1);
		b.visitFieldInsn(Opcodes.PUTFIELD, "a", "a", "I");
		b.visitInsn(Opcodes.RETURN);
		b.visitMaxs(2, 2);
		b.visitEnd();
		MethodVisitor c = a.visitMethod(Opcodes.ACC_PUBLIC, "c", "()Ljava/lang/String;", null, null);
		c.visitCode();
		c.visitLdcInsn("foo");
		c.visitInsn(Opcodes.ARETURN);
		c.visitMaxs(1, 1);
		c.visitEnd();
		a.visitEnd();

		ClassWriter bb = new ClassWriter(0);
		bb.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "b", null, "a", null);
		MethodVisitor binit = bb.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
		binit.visitCode();
		binit.visitVarInsn(Opcodes.ALOAD, 0);
		binit.visitMethodInsn(Opcodes.INVOKESPECIAL, "a", "<init>", "()V", false);
		binit.visitInsn(Opcodes.RETURN);
		binit.visitMaxs(1, 1);
		binit.visitEnd();
		MethodVisitor run = bb.visitMethod(Opcodes.ACC_PUBLIC, "a", "()V", null, null);
		run.visitCode();
		run.visitVarInsn(Opcodes.ALOAD, 0);
		run.visitInsn(Opcodes.ICONST_5);
		// owner is the subclass: the remapper must resolve b.b(I)V to the inherited Foo.doIt(int)
		run.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "b", "b", "(I)V", false);
		run.visitInsn(Opcodes.RETURN);
		run.visitMaxs(2, 1);
		run.visitEnd();
		bb.visitEnd();

		Path jar = dir.resolve("obf.jar");
		try (OutputStream os = Files.newOutputStream(jar); ZipOutputStream z = new ZipOutputStream(os)) {
			z.putNextEntry(new ZipEntry("a.class"));
			z.write(a.toByteArray());
			z.putNextEntry(new ZipEntry("b.class"));
			z.write(bb.toByteArray());
			z.putNextEntry(new ZipEntry("META-INF/MANIFEST.MF"));
			z.write("Manifest-Version: 1.0\n".getBytes());
			z.putNextEntry(new ZipEntry("META-INF/SIG.SF"));
			z.write("signature".getBytes());
		}
		return jar;
	}

	@Test
	void parsesProguardMappings() throws Exception {
		MojangMappings m = MojangMappings.parse(new StringReader(MAPPINGS));
		assertEquals("com/example/Foo", m.classes.get("a"));
		assertEquals("com/example/Bar", m.classes.get("b"));
		assertEquals("count", m.fields.get("a").get("a I"));
		assertEquals("doIt", m.methods.get("a").get("b (I)V"));
		assertEquals("run", m.methods.get("b").get("a ()V"));
	}

	@Test
	void remapsNamesHierarchyAndDropsSignatures(@TempDir Path dir) throws Exception {
		MojangMappings m = MojangMappings.parse(new StringReader(MAPPINGS));
		Path out = dir.resolve("mapped.jar");
		int classes = new JarRemapper(m).remap(obfuscatedJar(dir), out);
		assertEquals(2, classes);
		try (URLClassLoader cl = new URLClassLoader(new URL[] {out.toUri().toURL()}, null)) {
			Class<?> foo = cl.loadClass("com.example.Foo");
			Class<?> bar = cl.loadClass("com.example.Bar");
			assertEquals(foo, bar.getSuperclass());
			assertNotNull(foo.getField("count"));
			Object o = bar.getConstructor().newInstance();
			Method run = bar.getMethod("run");
			run.invoke(o);
			assertEquals(5, foo.getField("count").getInt(o));
			assertEquals("foo", foo.getMethod("name").invoke(o));
		}
		try (var zf = new java.util.zip.ZipFile(out.toFile())) {
			assertNotNull(zf.getEntry("com/example/Foo.class"));
			assertFalse(zf.stream().anyMatch(e -> e.getName().endsWith(".SF")), "signature files must be dropped");
		}
	}

	public static final class Probe {
		public static final List<String> calls = new ArrayList<>();

		public static void entered(Object self, int a) {
			calls.add("entered " + a);
		}

		public static boolean allow(int a) {
			calls.add("allow " + a);
			return a != 13;
		}

		public static void returned(int result, int a) {
			calls.add("returned " + result + " for " + a);
		}

		public static Object override(int a) {
			return a == 7 ? "seven" : null;
		}

		public static Object tweak(Object original) {
			return original + "!";
		}
	}

	private static byte[] targetClass() {
		ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
		cw.visit(Opcodes.V17, Opcodes.ACC_PUBLIC, "test/Target", null, "java/lang/Object", null);
		MethodVisitor init = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
		init.visitCode();
		init.visitVarInsn(Opcodes.ALOAD, 0);
		init.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
		init.visitInsn(Opcodes.RETURN);
		init.visitMaxs(0, 0);
		init.visitEnd();
		// int twice(int a) { return a * 2; }
		MethodVisitor twice = cw.visitMethod(Opcodes.ACC_PUBLIC, "twice", "(I)I", null, null);
		twice.visitCode();
		twice.visitVarInsn(Opcodes.ILOAD, 1);
		twice.visitInsn(Opcodes.ICONST_2);
		twice.visitInsn(Opcodes.IMUL);
		twice.visitInsn(Opcodes.IRETURN);
		twice.visitMaxs(0, 0);
		twice.visitEnd();
		// String name(int a) { return "original"; }
		MethodVisitor name = cw.visitMethod(Opcodes.ACC_PUBLIC, "name", "(I)Ljava/lang/String;", null, null);
		name.visitCode();
		name.visitLdcInsn("original");
		name.visitInsn(Opcodes.ARETURN);
		name.visitMaxs(0, 0);
		name.visitEnd();
		cw.visitEnd();
		return cw.toByteArray();
	}

	private static Object instance(HookTransformer t) throws Exception {
		byte[] patched = t.transform("test.Target", targetClass());
		ClassLoader cl = new ClassLoader(PatchingTest.class.getClassLoader()) {
			@Override
			protected Class<?> findClass(String n) throws ClassNotFoundException {
				if (n.equals("test.Target")) {
					return defineClass(n, patched, 0, patched.length);
				}
				throw new ClassNotFoundException(n);
			}

			@Override
			protected Class<?> loadClass(String n, boolean resolve) throws ClassNotFoundException {
				return n.equals("test.Target") ? findClass(n) : super.loadClass(n, resolve);
			}
		};
		return cl.loadClass("test.Target").getConstructor().newInstance();
	}

	private static HookSpec hook(String method, String desc, String at, String mode, String hook, String... args) {
		return new HookSpec("test.Target", method, desc, HookSpec.At.valueOf(at), HookSpec.Mode.valueOf(mode), hook, List.of(args), "both");
	}

	private static final String P = "dev/luacraft/launcher/PatchingTest$Probe.";

	@Test
	void callHooksAtHeadAndReturnReceiveArguments() throws Exception {
		Probe.calls.clear();
		HookTransformer t = new HookTransformer(List.of(
				hook("twice", "(I)I", "HEAD", "CALL", P + "entered(Ljava/lang/Object;I)V", "this", "arg0"),
				hook("twice", "(I)I", "RETURN", "CALL", P + "returned(II)V", "return", "arg0")), n -> null);
		Object o = instance(t);
		assertEquals(42, o.getClass().getMethod("twice", int.class).invoke(o, 21));
		assertEquals(List.of("entered 21", "returned 42 for 21"), Probe.calls);
		assertTrue(t.problems().isEmpty());
		assertTrue(t.unapplied().isEmpty());
	}

	@Test
	void cancelHookReturnsDefaultValue() throws Exception {
		Probe.calls.clear();
		HookTransformer t = new HookTransformer(List.of(hook("twice", "(I)I", "HEAD", "CANCEL", P + "allow(I)Z", "arg0")), n -> null);
		Object o = instance(t);
		Method m = o.getClass().getMethod("twice", int.class);
		assertEquals(8, m.invoke(o, 4));
		assertEquals(0, m.invoke(o, 13), "cancelled calls return the default value");
	}

	@Test
	void overrideHooksReplaceTheResultAtHeadAndAtReturn() throws Exception {
		HookTransformer head = new HookTransformer(List.of(hook("name", "(I)Ljava/lang/String;", "HEAD", "OVERRIDE", P + "override(I)Ljava/lang/Object;", "arg0")), n -> null);
		Object o = instance(head);
		Method m = o.getClass().getMethod("name", int.class);
		assertEquals("seven", m.invoke(o, 7));
		assertEquals("original", m.invoke(o, 1));

		HookTransformer ret = new HookTransformer(List.of(hook("name", "(I)Ljava/lang/String;", "RETURN", "OVERRIDE", P + "tweak(Ljava/lang/Object;)Ljava/lang/Object;", "return")), n -> null);
		Object o2 = instance(ret);
		assertEquals("original!", o2.getClass().getMethod("name", int.class).invoke(o2, 1));
	}

	@Test
	void missingTargetsAreReportedNotSilentlyIgnored() throws Exception {
		HookTransformer t = new HookTransformer(List.of(hook("doesNotExist", null, "HEAD", "CALL", P + "entered(Ljava/lang/Object;I)V", "this", "arg0")), n -> null);
		instance(t);
		assertEquals(1, t.problems().size());
		assertTrue(t.problems().get(0).contains("doesNotExist"));
		assertEquals(1, t.unapplied().size());
	}
}
