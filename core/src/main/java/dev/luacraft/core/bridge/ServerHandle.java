package dev.luacraft.core.bridge;

import java.util.List;

public interface ServerHandle {
	void broadcast(String text);

	List<PlayerHandle> players();

	PlayerHandle player(String name);

	/** Runs a command with server permissions; returns its result value. */
	int runCommand(String command);

	WorldHandle world(String dimensionId);

	long tickCount();
}
