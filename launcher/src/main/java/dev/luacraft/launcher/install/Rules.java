package dev.luacraft.launcher.install;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.luacraft.launcher.util.Os;

import java.util.Set;

/** Evaluates Mojang version-json {@code rules} arrays. */
public final class Rules {
	private Rules() { }

	public static boolean allowed(JsonArray rules, Os os, Set<String> features) {
		boolean allowed = false;
		for (JsonElement el : rules) {
			JsonObject rule = el.getAsJsonObject();
			if (matches(rule, os, features)) {
				allowed = rule.get("action").getAsString().equals("allow");
			}
		}
		return allowed;
	}

	private static boolean matches(JsonObject rule, Os os, Set<String> features) {
		if (rule.has("os")) {
			JsonObject o = rule.getAsJsonObject("os");
			if (o.has("name") && !o.get("name").getAsString().equals(os.mojangName())) {
				return false;
			}
			if (o.has("arch")) {
				String a = o.get("arch").getAsString();
				// Mojang's "x86" means 32-bit x86 only.
				if (!a.equals(os.arch)) {
					return false;
				}
			}
		}
		if (rule.has("features")) {
			for (var e : rule.getAsJsonObject("features").entrySet()) {
				if (e.getValue().getAsBoolean() != features.contains(e.getKey())) {
					return false;
				}
			}
		}
		return true;
	}
}
