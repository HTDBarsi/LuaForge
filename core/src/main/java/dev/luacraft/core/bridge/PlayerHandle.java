package dev.luacraft.core.bridge;

public interface PlayerHandle extends EntityHandle {
	void sendMessage(String text);

	void give(String itemId, int count);

	String gameMode();

	/** Item in the main hand (id {@code minecraft:air}, count 0 when empty). */
	ItemStackData heldItem();

	int foodLevel();

	void setFoodLevel(int level);
}
