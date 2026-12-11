package dev.luacraft.core.api;

import dev.luacraft.core.def.CommandDef;
import dev.luacraft.core.runtime.LuaCallback;
import dev.luacraft.core.runtime.LuaFn;
import dev.luacraft.core.runtime.LuaOpts;
import dev.luacraft.core.runtime.ModContext;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;

import java.util.HashSet;
import java.util.Set;

final class CommandsApi {
	static final String[] ARG_TYPES = {"int", "number", "string", "text", "bool", "player"};

	private CommandsApi() { }

	static LuaTable create(ModContext ctx) {
		LuaTable t = new LuaTable();
		t.set("register", LuaFn.of("commands.register", a -> {
			String name = a.checkjstring(1);
			String context = "commands.register('" + name + "')";
			if (!name.matches("[a-z][a-z0-9_]{0,31}")) {
				throw new LuaError(context + ": command name must match [a-z][a-z0-9_]*");
			}
			LuaOpts o = new LuaOpts(context, a.arg(2));
			CommandDef def = new CommandDef();
			def.modId = ctx.id();
			def.name = name;
			def.description = o.str("description", "");
			def.permissionLevel = o.integer("permission", 0, 0, 4);
			org.luaj.vm2.LuaFunction fn = o.function("run");
			if (fn == null) {
				throw o.error("run", "is required (a function receiving the command context)");
			}
			def.run = new LuaCallback(ctx, fn, "command /" + name);
			LuaTable args = o.table("args");
			Set<String> names = new HashSet<>();
			boolean sawOptional = false;
			if (args != null) {
				for (int i = 1; i <= args.length(); i++) {
					if (!args.get(i).istable()) {
						throw new LuaError(context + ": args[" + i + "] must be a table like {\"count\", \"int\"}");
					}
					LuaTable at = args.get(i).checktable();
					String an = at.get(1).isnil() ? at.get("name").optjstring(null) : at.get(1).tojstring();
					String ty = at.get(2).isnil() ? at.get("type").optjstring("string") : at.get(2).tojstring();
					if (an == null || !an.matches("[a-z][a-z0-9_]*")) {
						throw new LuaError(context + ": args[" + i + "] needs a lowercase name");
					}
					boolean known = false;
					for (String k : ARG_TYPES) {
						known |= k.equals(ty);
					}
					if (!known) {
						throw new LuaError(context + ": args[" + i + "] has unknown type '" + ty + "' (known: " + String.join(", ", ARG_TYPES) + ")");
					}
					if (!names.add(an)) {
						throw new LuaError(context + ": duplicate argument name '" + an + "'");
					}
					boolean optional = at.get("optional").toboolean();
					if (sawOptional && !optional) {
						throw new LuaError(context + ": required argument '" + an + "' cannot follow an optional one");
					}
					sawOptional |= optional;
					Double min = at.get("min").isnil() ? null : at.get("min").todouble();
					Double max = at.get("max").isnil() ? null : at.get("max").todouble();
					def.args.add(new CommandDef.Arg(an, ty, optional, min, max));
				}
			}
			o.warnUnknown(ctx.runtime().logger(), ctx.id());
			if (ctx.runtime().content.commands.containsKey(name)) {
				throw new LuaError(context + ": command '/" + name + "' is already registered by mod '" + ctx.runtime().content.commands.get(name).modId + "'");
			}
			ctx.runtime().content.commands.put(name, def);
			ctx.runtime().sink().registerCommand(def);
			return LuaValue.NONE;
		}));
		return t;
	}
}
