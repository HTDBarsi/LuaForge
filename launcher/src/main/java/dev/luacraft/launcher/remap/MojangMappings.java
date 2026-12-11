package dev.luacraft.launcher.remap;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Mojang's official ProGuard mapping file ({@code client_mappings} / {@code server_mappings}).
 * Maps obfuscated names to readable names. All internal names use {@code /} separators; descriptors in
 * the lookup tables are in <em>obfuscated</em> terms because that is what the game jar contains.
 */
public final class MojangMappings {
	/** obfuscated internal name -> readable internal name */
	public final Map<String, String> classes = new HashMap<>();
	/** readable internal name -> obfuscated internal name */
	public final Map<String, String> reverseClasses = new HashMap<>();
	/** obf owner -> ("obfName obfDesc" -> readable name) */
	public final Map<String, Map<String, String>> methods = new HashMap<>();
	/** obf owner -> ("obfName obfDesc" -> readable name) */
	public final Map<String, Map<String, String>> fields = new HashMap<>();

	private static final class PendingMember {
		final String owner;
		final String readableName;
		final String obfName;
		final String readableDesc; // descriptor in readable class names
		final boolean method;

		PendingMember(String owner, String readableName, String obfName, String readableDesc, boolean method) {
			this.owner = owner;
			this.readableName = readableName;
			this.obfName = obfName;
			this.readableDesc = readableDesc;
			this.method = method;
		}
	}

	public static MojangMappings parse(Path file) throws IOException {
		try (BufferedReader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			return parse(r);
		}
	}

	public static MojangMappings parse(Reader reader) throws IOException {
		MojangMappings m = new MojangMappings();
		BufferedReader br = reader instanceof BufferedReader ? (BufferedReader) reader : new BufferedReader(reader);
		List<PendingMember> pending = new ArrayList<>();
		String currentObf = null;
		String line;
		while ((line = br.readLine()) != null) {
			if (line.isEmpty() || line.charAt(0) == '#') {
				continue;
			}
			if (line.charAt(0) != ' ' && line.charAt(0) != '\t') {
				int arrow = line.indexOf(" -> ");
				if (arrow < 0 || !line.endsWith(":")) {
					throw new IOException("Bad class line in mappings: " + line);
				}
				String readable = line.substring(0, arrow).replace('.', '/');
				String obf = line.substring(arrow + 4, line.length() - 1).replace('.', '/');
				m.classes.put(obf, readable);
				m.reverseClasses.put(readable, obf);
				currentObf = obf;
				continue;
			}
			if (currentObf == null) {
				throw new IOException("Member before class in mappings: " + line);
			}
			String s = line.trim();
			int arrow = s.indexOf(" -> ");
			String obfName = s.substring(arrow + 4);
			String left = s.substring(0, arrow);
			int paren = left.indexOf('(');
			if (paren < 0) {
				int sp = left.lastIndexOf(' ');
				pending.add(new PendingMember(currentObf, left.substring(sp + 1), obfName, toDescriptor(left.substring(0, sp)), false));
			} else {
				// optional "start:end:" line-number prefix
				int colon = left.lastIndexOf(':', paren);
				String sig = colon >= 0 ? left.substring(colon + 1) : left;
				paren = sig.indexOf('(');
				String head = sig.substring(0, paren);
				int sp = head.lastIndexOf(' ');
				String ret = head.substring(0, sp);
				String name = head.substring(sp + 1);
				String args = sig.substring(paren + 1, sig.lastIndexOf(')'));
				StringBuilder desc = new StringBuilder("(");
				if (!args.isEmpty()) {
					for (String a : args.split(",")) {
						desc.append(toDescriptor(a));
					}
				}
				desc.append(')').append(toDescriptor(ret));
				if (!name.startsWith("<")) {
					pending.add(new PendingMember(currentObf, name, obfName, desc.toString(), true));
				}
			}
		}
		for (PendingMember p : pending) {
			String obfDesc = m.toObfuscatedDescriptor(p.readableDesc);
			Map<String, Map<String, String>> target = p.method ? m.methods : m.fields;
			target.computeIfAbsent(p.owner, k -> new HashMap<>()).put(p.obfName + " " + obfDesc, p.readableName);
		}
		return m;
	}

	private static String toDescriptor(String javaType) {
		int dims = 0;
		while (javaType.endsWith("[]")) {
			dims++;
			javaType = javaType.substring(0, javaType.length() - 2);
		}
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < dims; i++) {
			sb.append('[');
		}
		switch (javaType) {
			case "int": sb.append('I'); break;
			case "void": sb.append('V'); break;
			case "boolean": sb.append('Z'); break;
			case "byte": sb.append('B'); break;
			case "char": sb.append('C'); break;
			case "short": sb.append('S'); break;
			case "long": sb.append('J'); break;
			case "float": sb.append('F'); break;
			case "double": sb.append('D'); break;
			default: sb.append('L').append(javaType.replace('.', '/')).append(';');
		}
		return sb.toString();
	}

	/** Rewrites class names inside a descriptor (readable -> obfuscated). */
	private String toObfuscatedDescriptor(String desc) {
		StringBuilder out = new StringBuilder(desc.length());
		int i = 0;
		while (i < desc.length()) {
			char c = desc.charAt(i);
			if (c == 'L') {
				int end = desc.indexOf(';', i);
				String name = desc.substring(i + 1, end);
				out.append('L').append(reverseClasses.getOrDefault(name, name)).append(';');
				i = end + 1;
			} else {
				out.append(c);
				i++;
			}
		}
		return out.toString();
	}
}
