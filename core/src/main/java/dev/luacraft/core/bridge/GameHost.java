package dev.luacraft.core.bridge;

/** What the runtime needs to know about the running game. */
public interface GameHost {
	/** Current server, or {@code null} before one is running (e.g. in the main menu or {@code luacraft validate}). */
	ServerHandle server();

	boolean isClient();

	boolean hasItem(String id);

	boolean hasBlock(String id);

	boolean hasEntityType(String id);

	/** A host for tools without a game. */
	GameHost NONE = new GameHost() {
		public ServerHandle server() { return null; }
		public boolean isClient() { return false; }
		public boolean hasItem(String id) { return id.startsWith("minecraft:"); }
		public boolean hasBlock(String id) { return id.startsWith("minecraft:"); }
		public boolean hasEntityType(String id) { return id.startsWith("minecraft:"); }
	};
}
