package dev.luacraft.core.manifest;

import java.util.ArrayList;
import java.util.List;

/**
 * Minimal version predicate: {@code *}, {@code 1.2.3} (exact), {@code >=1.2}, {@code >1}, {@code <=2}, {@code <2},
 * {@code =1.0}, {@code ^1.2} (same major, at least 1.2) and space-separated conjunctions such as {@code >=1.0 <2.0}.
 */
public final class VersionRange {
	private final String source;
	private final List<String[]> clauses = new ArrayList<>();

	private VersionRange(String source) {
		this.source = source;
	}

	public static VersionRange parse(String text) throws ManifestException {
		VersionRange r = new VersionRange(text);
		String trimmed = text.trim();
		if (trimmed.isEmpty() || trimmed.equals("*")) {
			return r;
		}
		for (String part : trimmed.split("[\\s,]+")) {
			String op = "=";
			String v = part;
			for (String candidate : new String[] {">=", "<=", ">", "<", "=", "^", "~"}) {
				if (part.startsWith(candidate)) {
					op = candidate;
					v = part.substring(candidate.length());
					break;
				}
			}
			if (!v.matches("\\d+(\\.\\d+)*([-+][0-9A-Za-z.\\-]+)?")) {
				throw new ManifestException("invalid version constraint '" + text + "'");
			}
			r.clauses.add(new String[] {op, v});
		}
		return r;
	}

	public boolean matches(String version) {
		for (String[] c : clauses) {
			int cmp = compare(version, c[1]);
			switch (c[0]) {
				case ">=": if (cmp < 0) return false; break;
				case "<=": if (cmp > 0) return false; break;
				case ">": if (cmp <= 0) return false; break;
				case "<": if (cmp >= 0) return false; break;
				case "^": if (cmp < 0 || major(version) != major(c[1])) return false; break;
				case "~": if (cmp < 0 || major(version) != major(c[1]) || minor(version) != minor(c[1])) return false; break;
				default: if (cmp != 0) return false;
			}
		}
		return true;
	}

	private static int major(String v) {
		return numbers(v)[0];
	}

	private static int minor(String v) {
		int[] n = numbers(v);
		return n.length > 1 ? n[1] : 0;
	}

	private static int[] numbers(String v) {
		String core = v.split("[-+]")[0];
		String[] parts = core.split("\\.");
		int[] out = new int[parts.length];
		for (int i = 0; i < parts.length; i++) {
			try {
				out[i] = Integer.parseInt(parts[i]);
			} catch (NumberFormatException e) {
				out[i] = 0;
			}
		}
		return out;
	}

	/** Numeric dotted comparison; missing components count as 0, pre-release suffixes are ignored. */
	public static int compare(String a, String b) {
		int[] x = numbers(a);
		int[] y = numbers(b);
		for (int i = 0; i < Math.max(x.length, y.length); i++) {
			int xi = i < x.length ? x[i] : 0;
			int yi = i < y.length ? y[i] : 0;
			if (xi != yi) {
				return Integer.compare(xi, yi);
			}
		}
		return 0;
	}

	@Override
	public String toString() {
		return source;
	}
}
