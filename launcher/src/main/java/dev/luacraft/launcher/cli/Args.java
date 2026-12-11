package dev.luacraft.launcher.cli;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Minimal option parser: {@code --flag}, {@code --opt value}, {@code --opt=value}, positionals. */
public final class Args {
	public final List<String> positional = new ArrayList<>();
	private final Map<String, List<String>> options = new LinkedHashMap<>();

	public static Args parse(List<String> args, Set<String> flags, Set<String> valued) {
		Args a = new Args();
		for (int i = 0; i < args.size(); i++) {
			String s = args.get(i);
			if (s.startsWith("--") && s.length() > 2) {
				String name = s.substring(2);
				String value = null;
				int eq = name.indexOf('=');
				if (eq >= 0) {
					value = name.substring(eq + 1);
					name = name.substring(0, eq);
				}
				if (flags.contains(name)) {
					a.options.computeIfAbsent(name, k -> new ArrayList<>()).add("true");
				} else if (valued.contains(name)) {
					if (value == null) {
						if (i + 1 >= args.size()) {
							throw new UsageException("option --" + name + " needs a value");
						}
						value = args.get(++i);
					}
					a.options.computeIfAbsent(name, k -> new ArrayList<>()).add(value);
				} else {
					throw new UsageException("unknown option --" + name);
				}
			} else if (s.equals("-o") && valued.contains("out")) {
				if (i + 1 >= args.size()) {
					throw new UsageException("option -o needs a value");
				}
				a.options.computeIfAbsent("out", k -> new ArrayList<>()).add(args.get(++i));
			} else {
				a.positional.add(s);
			}
		}
		return a;
	}

	public boolean flag(String name) {
		return options.containsKey(name);
	}

	public String value(String name) {
		List<String> l = options.get(name);
		return l == null ? null : l.get(l.size() - 1);
	}

	public List<String> values(String name) {
		return options.getOrDefault(name, List.of());
	}

	public static final class UsageException extends RuntimeException {
		public UsageException(String m) {
			super(m);
		}
	}
}
