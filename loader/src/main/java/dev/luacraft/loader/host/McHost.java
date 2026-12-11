package dev.luacraft.loader.host;

import dev.luacraft.core.bridge.GameHost;
import dev.luacraft.core.bridge.ServerHandle;
import dev.luacraft.loader.LuaCraftLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

public final class McHost implements GameHost {
	private final LuaCraftLoader loader;

	public McHost(LuaCraftLoader loader) {
		this.loader = loader;
	}

	@Override
	public ServerHandle server() {
		return loader.server == null ? null : new McServer(loader.server);
	}

	@Override
	public boolean isClient() {
		return loader.config.isClient();
	}

	@Override
	public boolean hasItem(String id) {
		Identifier i = Identifier.tryParse(id);
		return i != null && BuiltInRegistries.ITEM.containsKey(i);
	}

	@Override
	public boolean hasBlock(String id) {
		Identifier i = Identifier.tryParse(id);
		return i != null && BuiltInRegistries.BLOCK.containsKey(i);
	}

	@Override
	public boolean hasEntityType(String id) {
		Identifier i = Identifier.tryParse(id);
		return i != null && BuiltInRegistries.ENTITY_TYPE.containsKey(i);
	}
}
