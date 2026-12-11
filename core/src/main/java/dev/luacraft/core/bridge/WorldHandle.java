package dev.luacraft.core.bridge;

import java.util.List;

public interface WorldHandle {
	/** Dimension id such as {@code minecraft:overworld}. */
	String dimension();

	String blockAt(int x, int y, int z);

	boolean setBlock(int x, int y, int z, String blockId);

	/** Spawns an entity of the given type; returns {@code null} when the type is unknown or spawning failed. */
	EntityHandle spawn(String entityTypeId, double x, double y, double z);

	void explode(double x, double y, double z, float power, boolean fire);

	void dropItem(String itemId, int count, double x, double y, double z);

	long dayTime();

	boolean isRaining();

	List<PlayerHandle> players();

	void playSound(String soundId, double x, double y, double z, float volume, float pitch);
}
