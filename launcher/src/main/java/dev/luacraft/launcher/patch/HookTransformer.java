package dev.luacraft.launcher.patch;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Applies {@link HookSpec}s to classes as they are loaded. */
public final class HookTransformer {
	private final Map<String, List<HookSpec>> byClass = new HashMap<>();
	private final Set<String> applied = Collections.synchronizedSet(new HashSet<>());
	private final List<String> problems = Collections.synchronizedList(new ArrayList<>());
	private final Function<String, byte[]> classBytes;
	private final List<HookSpec> all = new ArrayList<>();

	/**
	 * @param classBytes resolves an internal class name to its bytes (without loading it); used for frame computation
	 */
	public HookTransformer(List<HookSpec> hooks, Function<String, byte[]> classBytes) {
		this.classBytes = classBytes;
		for (HookSpec h : hooks) {
			byClass.computeIfAbsent(h.className, k -> new ArrayList<>()).add(h);
			all.add(h);
		}
	}

	public boolean wants(String binaryName) {
		return byClass.containsKey(binaryName);
	}

	public Set<String> applied() {
		return applied;
	}

	public List<String> problems() {
		return problems;
	}

	/** Hooks that were never applied (their class was never loaded or the method was missing). */
	public List<HookSpec> unapplied() {
		List<HookSpec> out = new ArrayList<>();
		for (HookSpec h : all) {
			if (!applied.contains(h.id)) {
				out.add(h);
			}
		}
		return out;
	}

	public byte[] transform(String binaryName, byte[] bytes) {
		List<HookSpec> hooks = byClass.get(binaryName);
		if (hooks == null) {
			return bytes;
		}
		ClassReader cr = new ClassReader(bytes);
		ClassWriter cw = new ClassWriter(cr, ClassWriter.COMPUTE_FRAMES) {
			@Override
			protected String getCommonSuperClass(String a, String b) {
				return commonSuper(a, b);
			}
		};
		Set<HookSpec> matched = new HashSet<>();
		ClassVisitor cv = new ClassVisitor(Opcodes.ASM9, cw) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
				MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
				List<HookSpec> here = new ArrayList<>();
				for (HookSpec h : hooks) {
					if (h.method.equals(name) && (h.desc == null || h.desc.equals(descriptor))) {
						here.add(h);
						matched.add(h);
					}
				}
				return here.isEmpty() ? mv : new HookMethodVisitor(mv, access, name, descriptor, here);
			}
		};
		cr.accept(cv, 0);
		for (HookSpec h : hooks) {
			if (matched.contains(h)) {
				applied.add(h.id);
			} else {
				problems.add("hook target not found: " + h.id);
			}
		}
		return cw.toByteArray();
	}

	private String commonSuper(String a, String b) {
		if (a.equals(b)) {
			return a;
		}
		List<String> chainA = chain(a);
		Set<String> setA = new HashSet<>(chainA);
		for (String s : chain(b)) {
			if (setA.contains(s)) {
				return s;
			}
		}
		return "java/lang/Object";
	}

	private List<String> chain(String name) {
		List<String> out = new ArrayList<>();
		String cur = name;
		int guard = 0;
		while (cur != null && guard++ < 100) {
			out.add(cur);
			cur = superOf(cur);
		}
		return out;
	}

	private String superOf(String internalName) {
		if (internalName.equals("java/lang/Object")) {
			return null;
		}
		byte[] b = classBytes.apply(internalName);
		if (b != null) {
			return new ClassReader(b).getSuperName();
		}
		try {
			String n = internalName.replace('/', '.');
			try (InputStream in = ClassLoader.getSystemResourceAsStream(internalName + ".class")) {
				if (in != null) {
					return new ClassReader(in).getSuperName();
				}
			}
			Class<?> c = Class.forName(n, false, ClassLoader.getPlatformClassLoader());
			return c.getSuperclass() == null ? null : c.getSuperclass().getName().replace('.', '/');
		} catch (IOException | ClassNotFoundException | LinkageError e) {
			return "java/lang/Object";
		}
	}

	private static final class HookMethodVisitor extends MethodVisitor {
		private final List<HookSpec> hooks;
		private final boolean isStatic;
		private final Type[] params;
		private final Type returnType;
		private final boolean constructor;

		HookMethodVisitor(MethodVisitor mv, int access, String name, String desc, List<HookSpec> hooks) {
			super(Opcodes.ASM9, mv);
			this.hooks = hooks;
			this.isStatic = (access & Opcodes.ACC_STATIC) != 0;
			this.params = Type.getArgumentTypes(desc);
			this.returnType = Type.getReturnType(desc);
			this.constructor = name.equals("<init>");
		}

		@Override
		public void visitCode() {
			super.visitCode();
			for (HookSpec h : hooks) {
				if (h.at == HookSpec.At.HEAD) {
					if (constructor) {
						throw new IllegalStateException("head hooks on constructors are not supported: " + h.id);
					}
					emit(h, false);
				}
			}
		}

		@Override
		public void visitInsn(int opcode) {
			if (opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN) {
				for (HookSpec h : hooks) {
					if (h.at == HookSpec.At.RETURN) {
						emit(h, true);
					}
				}
			}
			super.visitInsn(opcode);
		}

		private void emit(HookSpec h, boolean atReturn) {
			boolean usesReturn = h.args.contains("return");
			if (usesReturn && returnType.getSort() != Type.VOID) {
				// duplicate return value so it stays on the stack for the real return instruction
				super.visitInsn(returnType.getSize() == 2 ? Opcodes.DUP2 : Opcodes.DUP);
			}
			Type[] hookArgs = Type.getArgumentTypes(h.hookDesc);
			int hi = 0;
			for (String arg : h.args) {
				if (arg.equals("this")) {
					if (isStatic) {
						throw new IllegalStateException("'this' used in static method hook " + h.id);
					}
					super.visitVarInsn(Opcodes.ALOAD, 0);
				} else if (arg.equals("return")) {
					// value is already on the stack from the DUP above; must be the first arg for simplicity
					if (hi != 0) {
						throw new IllegalStateException("'return' must be the first hook argument: " + h.id);
					}
				} else if (arg.startsWith("arg")) {
					int n = Integer.parseInt(arg.substring(3));
					int slot = isStatic ? 0 : 1;
					for (int i = 0; i < n; i++) {
						slot += params[i].getSize();
					}
					super.visitVarInsn(params[n].getOpcode(Opcodes.ILOAD), slot);
				} else {
					throw new IllegalStateException("unknown hook argument '" + arg + "' in " + h.id);
				}
				hi++;
			}
			if (hookArgs.length != h.args.size()) {
				throw new IllegalStateException("hook " + h.hookName + " takes " + hookArgs.length + " args but spec lists " + h.args.size());
			}
			super.visitMethodInsn(Opcodes.INVOKESTATIC, h.hookOwner, h.hookName, h.hookDesc, false);
			switch (h.mode) {
				case CALL:
					if (Type.getReturnType(h.hookDesc).getSort() != Type.VOID) {
						super.visitInsn(Opcodes.POP);
					}
					break;
				case CANCEL: {
					Label cont = new Label();
					super.visitJumpInsn(Opcodes.IFNE, cont);
					emitDefaultReturn();
					super.visitLabel(cont);
					break;
				}
				case OVERRIDE: {
					Label pop = new Label();
					super.visitInsn(Opcodes.DUP);
					super.visitJumpInsn(Opcodes.IFNULL, pop);
					if (returnType.getSort() == Type.OBJECT || returnType.getSort() == Type.ARRAY) {
						super.visitTypeInsn(Opcodes.CHECKCAST, returnType.getInternalName());
					}
					super.visitInsn(Opcodes.ARETURN);
					super.visitLabel(pop);
					super.visitInsn(Opcodes.POP);
					break;
				}
				default:
					break;
			}
			if (atReturn && h.mode != HookSpec.Mode.CALL) {
				// cancel/override at return would leave a dangling copy; not supported
				throw new IllegalStateException("only 'call' hooks are supported at return: " + h.id);
			}
			if (usesReturn && returnType.getSort() != Type.VOID && h.mode == HookSpec.Mode.CALL) {
				// the DUP'd value was consumed as hook argument; nothing else to do
			}
		}

		private void emitDefaultReturn() {
			switch (returnType.getSort()) {
				case Type.VOID:
					super.visitInsn(Opcodes.RETURN);
					break;
				case Type.BOOLEAN: case Type.BYTE: case Type.CHAR: case Type.SHORT: case Type.INT:
					super.visitInsn(Opcodes.ICONST_0);
					super.visitInsn(Opcodes.IRETURN);
					break;
				case Type.LONG:
					super.visitInsn(Opcodes.LCONST_0);
					super.visitInsn(Opcodes.LRETURN);
					break;
				case Type.FLOAT:
					super.visitInsn(Opcodes.FCONST_0);
					super.visitInsn(Opcodes.FRETURN);
					break;
				case Type.DOUBLE:
					super.visitInsn(Opcodes.DCONST_0);
					super.visitInsn(Opcodes.DRETURN);
					break;
				default:
					super.visitInsn(Opcodes.ACONST_NULL);
					super.visitInsn(Opcodes.ARETURN);
			}
		}
	}
}
