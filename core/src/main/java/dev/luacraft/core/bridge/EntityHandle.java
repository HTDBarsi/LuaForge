package dev.luacraft.core.bridge;

/** Game-side entity as seen by Lua. Implemented by the loader; faked in tests. */
public interface EntityHandle {
	String typeId();

	String uuid();

	String name();

	double x();

	double y();

	double z();

	WorldHandle world();

	void teleport(double x, double y, double z);

	boolean isPlayer();

	boolean isAlive();

	/** Whether the entity has health (mobs, players...). */
	boolean isLiving();

	float health();

	float maxHealth();

	void setHealth(float health);

	/** Deals generic damage. */
	void hurt(float amount);

	void kill();

	void remove();

	double[] velocity();

	void setVelocity(double x, double y, double z);

	void addEffect(String effectId, int durationTicks, int amplifier);

	/** The wrapped game object. */
	Object unwrap();
}
