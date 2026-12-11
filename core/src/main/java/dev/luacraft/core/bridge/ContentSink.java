package dev.luacraft.core.bridge;

import dev.luacraft.core.def.BlockDef;
import dev.luacraft.core.def.CommandDef;
import dev.luacraft.core.def.EntityDef;
import dev.luacraft.core.def.ItemDef;

/**
 * Receives validated definitions at the moment Lua registers them. The loader's implementation creates the real
 * game objects; the default no-op sink is used by {@code luacraft validate} and tests.
 */
public interface ContentSink {
	void registerItem(ItemDef def);

	void registerBlock(BlockDef def);

	void registerEntity(EntityDef def);

	void registerCommand(CommandDef def);

	ContentSink NOOP = new ContentSink() {
		public void registerItem(ItemDef def) { }
		public void registerBlock(BlockDef def) { }
		public void registerEntity(EntityDef def) { }
		public void registerCommand(CommandDef def) { }
	};
}
