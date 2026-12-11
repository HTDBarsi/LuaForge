package dev.luacraft.core.runtime;

import org.luaj.vm2.LuaValue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/** Lua event subscriptions. */
public final class EventBus {
	/** Known events and their context fields (documented in docs/api/events.md). */
	public static final Map<String, String> EVENTS = new LinkedHashMap<>();

	static {
		EVENTS.put("server_started", "server");
		EVENTS.put("server_stopping", "server");
		EVENTS.put("server_tick", "server, tick");
		EVENTS.put("player_join", "player, server");
		EVENTS.put("player_leave", "player");
		EVENTS.put("block_break", "player, world, x, y, z, block   (cancel: return false)");
		EVENTS.put("block_broken", "player, world, x, y, z, block");
		EVENTS.put("use_item", "player, world, item, hand   (cancel: return false)");
		EVENTS.put("entity_spawn", "entity, world   (cancel: return false)");
		EVENTS.put("entity_death", "entity, world");
		EVENTS.put("client_tick", "(client entrypoint only)");
	}

	private final Map<String, List<LuaCallback>> handlers = new LinkedHashMap<>();

	public void on(String event, LuaCallback cb) {
		handlers.computeIfAbsent(event, k -> new CopyOnWriteArrayList<>()).add(cb);
	}

	public boolean hasHandlers(String event) {
		List<LuaCallback> l = handlers.get(event);
		return l != null && !l.isEmpty();
	}

	/** @return false if some handler cancelled the event by returning {@code false} */
	public boolean fire(String event, LuaValue ctx) {
		List<LuaCallback> l = handlers.get(event);
		if (l == null) {
			return true;
		}
		boolean ok = true;
		for (LuaCallback cb : new ArrayList<>(l)) {
			if (!cb.allows(ctx)) {
				ok = false;
			}
		}
		return ok;
	}
}
