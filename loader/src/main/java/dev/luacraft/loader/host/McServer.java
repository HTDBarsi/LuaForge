package dev.luacraft.loader.host;

import dev.luacraft.core.bridge.PlayerHandle;
import dev.luacraft.core.bridge.ServerHandle;
import dev.luacraft.core.bridge.WorldHandle;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

public final class McServer implements ServerHandle {
	final MinecraftServer server;

	public McServer(MinecraftServer server) {
		this.server = server;
	}

	@Override
	public void broadcast(String text) {
		server.getPlayerList().broadcastSystemMessage(Component.literal(text), false);
	}

	@Override
	public List<PlayerHandle> players() {
		List<PlayerHandle> out = new ArrayList<>();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			out.add(new McPlayer(p));
		}
		return out;
	}

	@Override
	public PlayerHandle player(String name) {
		ServerPlayer p = server.getPlayerList().getPlayerByName(name);
		return p == null ? null : new McPlayer(p);
	}

	@Override
	public int runCommand(String command) {
		String cmd = command.startsWith("/") ? command.substring(1) : command;
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd);
		return 1;
	}

	@Override
	public WorldHandle world(String dimensionId) {
		Identifier id = Identifier.tryParse(dimensionId);
		if (id == null) {
			return null;
		}
		ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
		return level == null ? null : new McWorld(level);
	}

	@Override
	public long tickCount() {
		return server.getTickCount();
	}
}
