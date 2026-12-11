package dev.luacraft.core.runtime;

import dev.luacraft.core.bridge.EntityHandle;
import dev.luacraft.core.bridge.ItemStackData;
import dev.luacraft.core.bridge.PlayerHandle;
import dev.luacraft.core.bridge.ServerHandle;
import dev.luacraft.core.bridge.WorldHandle;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaUserdata;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;

import java.util.List;

/** Lua wrappers (userdata with methods) for game objects handed to scripts. */
public final class LuaHandles {
	private static final LuaTable ENTITY_META = new LuaTable();
	private static final LuaTable PLAYER_META = new LuaTable();
	private static final LuaTable WORLD_META = new LuaTable();
	private static final LuaTable SERVER_META = new LuaTable();

	private LuaHandles() { }

	public static LuaValue entity(EntityHandle h) {
		if (h == null) {
			return LuaValue.NIL;
		}
		return new LuaUserdata(h, h instanceof PlayerHandle ? PLAYER_META : ENTITY_META);
	}

	public static LuaValue world(WorldHandle h) {
		return h == null ? LuaValue.NIL : new LuaUserdata(h, WORLD_META);
	}

	public static LuaValue server(ServerHandle h) {
		return h == null ? LuaValue.NIL : new LuaUserdata(h, SERVER_META);
	}

	public static LuaTable pos(double x, double y, double z) {
		LuaTable t = new LuaTable();
		t.set("x", x);
		t.set("y", y);
		t.set("z", z);
		return t;
	}

	public static LuaTable stack(ItemStackData s) {
		LuaTable t = new LuaTable();
		t.set("id", s.id);
		t.set("count", s.count);
		return t;
	}

	public static LuaTable players(List<PlayerHandle> list) {
		LuaTable t = new LuaTable();
		int i = 1;
		for (PlayerHandle p : list) {
			t.set(i++, entity(p));
		}
		return t;
	}

	public static EntityHandle toEntity(LuaValue v, String what) {
		if (v instanceof LuaUserdata && ((LuaUserdata) v).userdata() instanceof EntityHandle) {
			return (EntityHandle) ((LuaUserdata) v).userdata();
		}
		throw new LuaError("bad argument: " + what + " expected an entity or player, got " + v.typename());
	}

	public static PlayerHandle toPlayer(LuaValue v, String what) {
		EntityHandle e = toEntity(v, what);
		if (!(e instanceof PlayerHandle)) {
			throw new LuaError("bad argument: " + what + " expected a player, got an entity");
		}
		return (PlayerHandle) e;
	}

	private static <T> T self(Varargs a, Class<T> type, String what) {
		LuaValue v = a.arg1();
		if (v instanceof LuaUserdata && type.isInstance(((LuaUserdata) v).userdata())) {
			return type.cast(((LuaUserdata) v).userdata());
		}
		throw new LuaError("method called without " + what + " (use ':' instead of '.')");
	}

	private static String id(Varargs a, int i) {
		String s = a.checkjstring(i);
		if (!s.matches("[a-z0-9_.\\-]+(:[a-z0-9_./\\-]+)?")) {
			throw new LuaError("bad argument #" + i + ": '" + s + "' is not a valid resource id");
		}
		return s.contains(":") ? s : "minecraft:" + s;
	}

	static {
		LuaTable em = new LuaTable();
		fillEntity(em);
		ENTITY_META.set(LuaValue.INDEX, em);
		ENTITY_META.set("__tostring", LuaFn.of("tostring", a -> LuaValue.valueOf("entity<" + self(a, EntityHandle.class, "entity").typeId() + ">")));
		ENTITY_META.set(LuaValue.EQ, LuaFn.of("eq", a -> LuaValue.valueOf(sameObject(a))));
		ENTITY_META.set("__metatable", LuaValue.valueOf("protected"));

		LuaTable pm = new LuaTable();
		fillEntity(pm);
		pm.set("send_message", LuaFn.of("send_message", a -> {
			self(a, PlayerHandle.class, "player").sendMessage(a.checkjstring(2));
			return LuaValue.NONE;
		}));
		pm.set("give", LuaFn.of("give", a -> {
			self(a, PlayerHandle.class, "player").give(id(a, 2), a.optint(3, 1));
			return LuaValue.NONE;
		}));
		pm.set("game_mode", LuaFn.of("game_mode", a -> LuaValue.valueOf(self(a, PlayerHandle.class, "player").gameMode())));
		pm.set("held_item", LuaFn.of("held_item", a -> stack(self(a, PlayerHandle.class, "player").heldItem())));
		pm.set("food", LuaFn.of("food", a -> LuaValue.valueOf(self(a, PlayerHandle.class, "player").foodLevel())));
		pm.set("set_food", LuaFn.of("set_food", a -> {
			self(a, PlayerHandle.class, "player").setFoodLevel(Math.max(0, Math.min(20, a.checkint(2))));
			return LuaValue.NONE;
		}));
		PLAYER_META.set(LuaValue.INDEX, pm);
		PLAYER_META.set("__tostring", LuaFn.of("tostring", a -> LuaValue.valueOf("player<" + self(a, EntityHandle.class, "player").name() + ">")));
		PLAYER_META.set(LuaValue.EQ, LuaFn.of("eq", a -> LuaValue.valueOf(sameObject(a))));
		PLAYER_META.set("__metatable", LuaValue.valueOf("protected"));

		LuaTable wm = new LuaTable();
		wm.set("dimension", LuaFn.of("dimension", a -> LuaValue.valueOf(self(a, WorldHandle.class, "world").dimension())));
		wm.set("get_block", LuaFn.of("get_block", a -> LuaValue.valueOf(self(a, WorldHandle.class, "world").blockAt(a.checkint(2), a.checkint(3), a.checkint(4)))));
		wm.set("set_block", LuaFn.of("set_block", a -> LuaValue.valueOf(self(a, WorldHandle.class, "world").setBlock(a.checkint(2), a.checkint(3), a.checkint(4), id(a, 5)))));
		wm.set("spawn", LuaFn.of("spawn", a -> entity(self(a, WorldHandle.class, "world").spawn(id(a, 2), a.checkdouble(3), a.checkdouble(4), a.checkdouble(5)))));
		wm.set("explode", LuaFn.of("explode", a -> {
			self(a, WorldHandle.class, "world").explode(a.checkdouble(2), a.checkdouble(3), a.checkdouble(4), (float) Math.min(32, a.optdouble(5, 3)), a.optboolean(6, false));
			return LuaValue.NONE;
		}));
		wm.set("drop_item", LuaFn.of("drop_item", a -> {
			self(a, WorldHandle.class, "world").dropItem(id(a, 2), Math.max(1, Math.min(64, a.checkint(3))), a.checkdouble(4), a.checkdouble(5), a.checkdouble(6));
			return LuaValue.NONE;
		}));
		wm.set("time", LuaFn.of("time", a -> LuaValue.valueOf(self(a, WorldHandle.class, "world").dayTime())));
		wm.set("is_raining", LuaFn.of("is_raining", a -> LuaValue.valueOf(self(a, WorldHandle.class, "world").isRaining())));
		wm.set("players", LuaFn.of("players", a -> players(self(a, WorldHandle.class, "world").players())));
		wm.set("play_sound", LuaFn.of("play_sound", a -> {
			self(a, WorldHandle.class, "world").playSound(id(a, 2), a.checkdouble(3), a.checkdouble(4), a.checkdouble(5), (float) a.optdouble(6, 1), (float) a.optdouble(7, 1));
			return LuaValue.NONE;
		}));
		WORLD_META.set(LuaValue.INDEX, wm);
		WORLD_META.set("__tostring", LuaFn.of("tostring", a -> LuaValue.valueOf("world<" + self(a, WorldHandle.class, "world").dimension() + ">")));
		WORLD_META.set("__metatable", LuaValue.valueOf("protected"));

		LuaTable sm = new LuaTable();
		sm.set("broadcast", LuaFn.of("broadcast", a -> {
			self(a, ServerHandle.class, "server").broadcast(a.checkjstring(2));
			return LuaValue.NONE;
		}));
		sm.set("players", LuaFn.of("players", a -> players(self(a, ServerHandle.class, "server").players())));
		sm.set("player", LuaFn.of("player", a -> entity(self(a, ServerHandle.class, "server").player(a.checkjstring(2)))));
		sm.set("run_command", LuaFn.of("run_command", a -> LuaValue.valueOf(self(a, ServerHandle.class, "server").runCommand(a.checkjstring(2)))));
		sm.set("world", LuaFn.of("world", a -> world(self(a, ServerHandle.class, "server").world(a.optjstring(2, "minecraft:overworld")))));
		sm.set("tick", LuaFn.of("tick", a -> LuaValue.valueOf(self(a, ServerHandle.class, "server").tickCount())));
		SERVER_META.set(LuaValue.INDEX, sm);
		SERVER_META.set("__tostring", LuaFn.of("tostring", a -> LuaValue.valueOf("server")));
		SERVER_META.set("__metatable", LuaValue.valueOf("protected"));
	}

	private static boolean sameObject(Varargs a) {
		LuaValue x = a.arg(1);
		LuaValue y = a.arg(2);
		return x instanceof LuaUserdata && y instanceof LuaUserdata
				&& ((EntityHandle) ((LuaUserdata) x).userdata()).unwrap() == ((EntityHandle) ((LuaUserdata) y).userdata()).unwrap();
	}

	private static void fillEntity(LuaTable m) {
		m.set("type", LuaFn.of("type", a -> LuaValue.valueOf(self(a, EntityHandle.class, "entity").typeId())));
		m.set("uuid", LuaFn.of("uuid", a -> LuaValue.valueOf(self(a, EntityHandle.class, "entity").uuid())));
		m.set("name", LuaFn.of("name", a -> LuaValue.valueOf(self(a, EntityHandle.class, "entity").name())));
		m.set("is_player", LuaFn.of("is_player", a -> LuaValue.valueOf(self(a, EntityHandle.class, "entity").isPlayer())));
		m.set("is_alive", LuaFn.of("is_alive", a -> LuaValue.valueOf(self(a, EntityHandle.class, "entity").isAlive())));
		m.set("pos", LuaFn.of("pos", a -> {
			EntityHandle e = self(a, EntityHandle.class, "entity");
			return pos(e.x(), e.y(), e.z());
		}));
		m.set("world", LuaFn.of("world", a -> world(self(a, EntityHandle.class, "entity").world())));
		m.set("teleport", LuaFn.of("teleport", a -> {
			self(a, EntityHandle.class, "entity").teleport(a.checkdouble(2), a.checkdouble(3), a.checkdouble(4));
			return LuaValue.NONE;
		}));
		m.set("health", LuaFn.of("health", a -> LuaValue.valueOf(self(a, EntityHandle.class, "entity").health())));
		m.set("max_health", LuaFn.of("max_health", a -> LuaValue.valueOf(self(a, EntityHandle.class, "entity").maxHealth())));
		m.set("set_health", LuaFn.of("set_health", a -> {
			self(a, EntityHandle.class, "entity").setHealth((float) a.checkdouble(2));
			return LuaValue.NONE;
		}));
		m.set("hurt", LuaFn.of("hurt", a -> {
			self(a, EntityHandle.class, "entity").hurt((float) a.checkdouble(2));
			return LuaValue.NONE;
		}));
		m.set("kill", LuaFn.of("kill", a -> {
			self(a, EntityHandle.class, "entity").kill();
			return LuaValue.NONE;
		}));
		m.set("remove", LuaFn.of("remove", a -> {
			self(a, EntityHandle.class, "entity").remove();
			return LuaValue.NONE;
		}));
		m.set("velocity", LuaFn.of("velocity", a -> {
			double[] v = self(a, EntityHandle.class, "entity").velocity();
			return pos(v[0], v[1], v[2]);
		}));
		m.set("set_velocity", LuaFn.of("set_velocity", a -> {
			self(a, EntityHandle.class, "entity").setVelocity(a.checkdouble(2), a.checkdouble(3), a.checkdouble(4));
			return LuaValue.NONE;
		}));
		m.set("add_effect", LuaFn.of("add_effect", a -> {
			self(a, EntityHandle.class, "entity").addEffect(id(a, 2), a.optint(3, 200), a.optint(4, 0));
			return LuaValue.NONE;
		}));
	}
}
