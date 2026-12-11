package dev.luacraft.core.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.luacraft.core.LuaCraft;
import dev.luacraft.core.bridge.ServerHandle;
import dev.luacraft.core.runtime.EventBus;
import dev.luacraft.core.runtime.LuaCallback;
import dev.luacraft.core.runtime.LuaFn;
import dev.luacraft.core.runtime.LuaHandles;
import dev.luacraft.core.runtime.ModContext;
import dev.luacraft.core.runtime.ModLogger;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaFunction;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Builds the {@code luacraft} table that every mod sees. */
public final class LuaApi {
	private LuaApi() { }

	public static LuaTable create(ModContext ctx) {
		LuaTable api = new LuaTable();
		api.set("version", LuaCraft.API_VERSION);
		api.set("minecraft_version", LuaCraft.MINECRAFT_VERSION);
		api.set("is_client", LuaValue.valueOf(ctx.runtime().host().isClient()));

		LuaTable mod = new LuaTable();
		mod.set("id", ctx.id());
		mod.set("name", ctx.mod.manifest.name);
		mod.set("version", ctx.mod.manifest.version);
		api.set("mod", mod);

		api.set("log", log(ctx));
		api.set("items", ItemsApi.create(ctx));
		api.set("blocks", BlocksApi.create(ctx));
		api.set("entities", EntitiesApi.create(ctx));
		api.set("commands", CommandsApi.create(ctx));
		api.set("recipes", RecipesApi.create(ctx));
		api.set("events", events(ctx));
		api.set("server", server(ctx));
		api.set("json", json());
		api.set("registry", registry(ctx));
		return api;
	}

	private static LuaTable log(ModContext ctx) {
		LuaTable log = new LuaTable();
		for (ModLogger.Level level : ModLogger.Level.values()) {
			String name = level.name().toLowerCase();
			log.set(name, LuaFn.of("log." + name, a -> {
				StringBuilder sb = new StringBuilder();
				for (int i = 1; i <= a.narg(); i++) {
					if (i > 1) {
						sb.append(' ');
					}
					sb.append(a.arg(i).tojstring());
				}
				ctx.runtime().logger().log(level, ctx.id(), sb.toString());
				return LuaValue.NONE;
			}));
		}
		return log;
	}

	private static LuaTable events(ModContext ctx) {
		LuaTable t = new LuaTable();
		t.set("on", LuaFn.of("events.on", a -> {
			String name = a.checkjstring(1);
			LuaFunction fn = a.checkfunction(2);
			if (!EventBus.EVENTS.containsKey(name)) {
				throw new LuaError("events.on: unknown event '" + name + "'. Known events: " + String.join(", ", EventBus.EVENTS.keySet()));
			}
			if (name.equals("client_tick") && !ctx.runtime().host().isClient()) {
				return LuaValue.NONE;
			}
			ctx.runtime().events.on(name, new LuaCallback(ctx, fn, "event handler '" + name + "'"));
			return LuaValue.NONE;
		}));
		LuaTable names = new LuaTable();
		int i = 1;
		for (String n : EventBus.EVENTS.keySet()) {
			names.set(i++, n);
		}
		t.set("names", names);
		return t;
	}

	private static LuaTable server(ModContext ctx) {
		LuaTable t = new LuaTable();
		t.set("get", LuaFn.of("server.get", a -> LuaHandles.server(ctx.runtime().host().server())));
		t.set("broadcast", LuaFn.of("server.broadcast", a -> {
			ServerHandle s = need(ctx, "server.broadcast");
			s.broadcast(a.checkjstring(1));
			return LuaValue.NONE;
		}));
		t.set("players", LuaFn.of("server.players", a -> LuaHandles.players(need(ctx, "server.players").players())));
		t.set("player", LuaFn.of("server.player", a -> LuaHandles.entity(need(ctx, "server.player").player(a.checkjstring(1)))));
		t.set("run_command", LuaFn.of("server.run_command", a -> LuaValue.valueOf(need(ctx, "server.run_command").runCommand(a.checkjstring(1)))));
		t.set("world", LuaFn.of("server.world", a -> LuaHandles.world(need(ctx, "server.world").world(a.optjstring(1, "minecraft:overworld")))));
		return t;
	}

	private static ServerHandle need(ModContext ctx, String fn) {
		ServerHandle s = ctx.runtime().host().server();
		if (s == null) {
			throw new LuaError(fn + ": no server is running yet (call it from an event handler such as server_started or from a command)");
		}
		return s;
	}

	private static LuaTable registry(ModContext ctx) {
		LuaTable t = new LuaTable();
		t.set("has_item", LuaFn.of("registry.has_item", a -> LuaValue.valueOf(ctx.runtime().host().hasItem(Ids.reference("registry.has_item", "id", a.checkjstring(1))))));
		t.set("has_block", LuaFn.of("registry.has_block", a -> LuaValue.valueOf(ctx.runtime().host().hasBlock(Ids.reference("registry.has_block", "id", a.checkjstring(1))))));
		t.set("has_entity", LuaFn.of("registry.has_entity", a -> LuaValue.valueOf(ctx.runtime().host().hasEntityType(Ids.reference("registry.has_entity", "id", a.checkjstring(1))))));
		return t;
	}

	private static LuaTable json() {
		LuaTable t = new LuaTable();
		t.set("encode", LuaFn.of("json.encode", a -> LuaValue.valueOf(toJson(a.arg1(), 0).toString())));
		t.set("decode", LuaFn.of("json.decode", a -> {
			try {
				return fromJson(JsonParser.parseString(a.checkjstring(1)));
			} catch (RuntimeException e) {
				throw new LuaError("json.decode: " + e.getMessage());
			}
		}));
		return t;
	}

	static JsonElement toJson(LuaValue v, int depth) {
		if (depth > 32) {
			throw new LuaError("json.encode: structure too deep");
		}
		switch (v.type()) {
			case LuaValue.TNIL: return com.google.gson.JsonNull.INSTANCE;
			case LuaValue.TBOOLEAN: return new com.google.gson.JsonPrimitive(v.toboolean());
			case LuaValue.TNUMBER: return v.isint() ? new com.google.gson.JsonPrimitive(v.toint()) : new com.google.gson.JsonPrimitive(v.todouble());
			case LuaValue.TSTRING: return new com.google.gson.JsonPrimitive(v.tojstring());
			case LuaValue.TTABLE: {
				LuaTable t = v.checktable();
				if (t.length() > 0 || t.next(LuaValue.NIL).arg1().isnil()) {
					JsonArray a = new JsonArray();
					for (int i = 1; i <= t.length(); i++) {
						a.add(toJson(t.get(i), depth + 1));
					}
					return a;
				}
				JsonObject o = new JsonObject();
				LuaValue k = LuaValue.NIL;
				while (true) {
					Varargs n = t.next(k);
					if ((k = n.arg1()).isnil()) {
						break;
					}
					o.add(k.tojstring(), toJson(n.arg(2), depth + 1));
				}
				return o;
			}
			default: throw new LuaError("json.encode: cannot encode a " + v.typename());
		}
	}

	static LuaValue fromJson(JsonElement e) {
		if (e.isJsonNull()) return LuaValue.NIL;
		if (e.isJsonPrimitive()) {
			if (e.getAsJsonPrimitive().isBoolean()) return LuaValue.valueOf(e.getAsBoolean());
			if (e.getAsJsonPrimitive().isNumber()) return LuaValue.valueOf(e.getAsDouble());
			return LuaValue.valueOf(e.getAsString());
		}
		LuaTable t = new LuaTable();
		if (e.isJsonArray()) {
			int i = 1;
			for (JsonElement x : e.getAsJsonArray()) {
				t.set(i++, fromJson(x));
			}
		} else {
			for (Map.Entry<String, JsonElement> en : e.getAsJsonObject().entrySet()) {
				t.set(en.getKey(), fromJson(en.getValue()));
			}
		}
		return t;
	}

	/** Converts a Lua table with scalar/array/table values to plain Java (for goal params). */
	static Map<String, Object> toMap(LuaTable t) {
		Map<String, Object> out = new java.util.LinkedHashMap<>();
		LuaValue k = LuaValue.NIL;
		while (true) {
			Varargs n = t.next(k);
			if ((k = n.arg1()).isnil()) {
				break;
			}
			if (k.type() != LuaValue.TSTRING) {
				continue;
			}
			LuaValue v = n.arg(2);
			Object o;
			switch (v.type()) {
				case LuaValue.TBOOLEAN: o = v.toboolean(); break;
				case LuaValue.TNUMBER: o = v.todouble(); break;
				case LuaValue.TSTRING: o = v.tojstring(); break;
				case LuaValue.TTABLE: {
					List<String> l = new ArrayList<>();
					LuaTable lt = v.checktable();
					for (int i = 1; i <= lt.length(); i++) {
						l.add(lt.get(i).tojstring());
					}
					o = l;
					break;
				}
				default: continue;
			}
			out.put(k.tojstring(), o);
		}
		return out;
	}
}
