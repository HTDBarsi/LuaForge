package dev.luacraft.launcher.patch;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * One declarative bytecode hook. Example:
 * <pre>
 * { "class": "net.minecraft.server.MinecraftServer", "method": "tickServer",
 *   "desc": "(Ljava/util/function/BooleanSupplier;)V", "at": "head", "mode": "call",
 *   "hook": "dev/luacraft/loader/Hooks.serverTick(Lnet/minecraft/server/MinecraftServer;)V",
 *   "args": ["this"] }
 * </pre>
 * <ul>
 * <li>{@code at}: {@code head} (method entry) or {@code return} (before each return)</li>
 * <li>{@code mode}: {@code call} (hook returns void), {@code cancel} (hook returns boolean, {@code false} makes the
 * method return its default value immediately) or {@code override} (hook returns an object; non-null is returned
 * from the method instead)</li>
 * <li>{@code args}: {@code this}, {@code arg0}.., {@code return} (value about to be returned)</li>
 * </ul>
 */
public final class HookSpec {
	public enum At { HEAD, RETURN }

	public enum Mode { CALL, CANCEL, OVERRIDE }

	public final String className;
	public final String method;
	/** Optional JVM descriptor; when {@code null} the method name must be unique in the class. */
	public final String desc;
	public final At at;
	public final Mode mode;
	public final String hookOwner;
	public final String hookName;
	public final String hookDesc;
	public final List<String> args;
	/** {@code client}, {@code server} or {@code both}; informational, used to avoid reporting missing client hooks on a server. */
	public final String side;
	public final String id;

	public HookSpec(String className, String method, String desc, At at, Mode mode, String hook, List<String> args, String side) {
		this.className = className;
		this.method = method;
		this.desc = desc;
		this.at = at;
		this.mode = mode;
		int dot = hook.indexOf('.');
		int paren = hook.indexOf('(');
		if (dot < 0 || paren < dot) {
			throw new IllegalArgumentException("hook must look like pkg/Owner.method(desc): " + hook);
		}
		this.hookOwner = hook.substring(0, dot).replace('.', '/');
		this.hookName = hook.substring(dot + 1, paren);
		this.hookDesc = hook.substring(paren);
		this.args = args;
		this.side = side;
		this.id = className + "." + method + (desc != null ? desc : "") + "@" + at.name().toLowerCase();
	}

	public static List<HookSpec> parse(JsonObject root) {
		List<HookSpec> out = new ArrayList<>();
		JsonArray arr = root.getAsJsonArray("hooks");
		for (JsonElement el : arr) {
			JsonObject o = el.getAsJsonObject();
			List<String> args = new ArrayList<>();
			if (o.has("args")) {
				o.getAsJsonArray("args").forEach(a -> args.add(a.getAsString()));
			}
			out.add(new HookSpec(
					o.get("class").getAsString(),
					o.get("method").getAsString(),
					o.has("desc") ? o.get("desc").getAsString() : null,
					At.valueOf(o.get("at").getAsString().toUpperCase()),
					o.has("mode") ? Mode.valueOf(o.get("mode").getAsString().toUpperCase()) : Mode.CALL,
					o.get("hook").getAsString(),
					args,
					o.has("side") ? o.get("side").getAsString() : "both"));
		}
		return out;
	}

	public String internalClassName() {
		return className.replace('.', '/');
	}
}
