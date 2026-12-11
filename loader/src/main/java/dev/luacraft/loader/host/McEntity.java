package dev.luacraft.loader.host;

import dev.luacraft.core.bridge.EntityHandle;
import dev.luacraft.core.bridge.WorldHandle;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

public class McEntity implements EntityHandle {
	protected final Entity entity;

	public McEntity(Entity entity) {
		this.entity = entity;
	}

	public static EntityHandle of(Entity e) {
		return e instanceof net.minecraft.server.level.ServerPlayer p ? new McPlayer(p) : new McEntity(e);
	}

	private ServerLevel serverLevel() {
		return entity.level() instanceof ServerLevel l ? l : null;
	}

	@Override
	public String typeId() {
		return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
	}

	@Override
	public String uuid() {
		return entity.getUUID().toString();
	}

	@Override
	public String name() {
		return entity.getName().getString();
	}

	@Override
	public double x() {
		return entity.getX();
	}

	@Override
	public double y() {
		return entity.getY();
	}

	@Override
	public double z() {
		return entity.getZ();
	}

	@Override
	public WorldHandle world() {
		ServerLevel l = serverLevel();
		return l == null ? null : new McWorld(l);
	}

	@Override
	public void teleport(double x, double y, double z) {
		ServerLevel l = serverLevel();
		if (l != null) {
			entity.teleportTo(l, x, y, z, Set.<Relative>of(), entity.getYRot(), entity.getXRot(), true);
		}
	}

	@Override
	public boolean isPlayer() {
		return false;
	}

	@Override
	public boolean isAlive() {
		return entity.isAlive();
	}

	@Override
	public boolean isLiving() {
		return entity instanceof LivingEntity;
	}

	@Override
	public float health() {
		return entity instanceof LivingEntity le ? le.getHealth() : 0;
	}

	@Override
	public float maxHealth() {
		return entity instanceof LivingEntity le ? le.getMaxHealth() : 0;
	}

	@Override
	public void setHealth(float health) {
		if (entity instanceof LivingEntity le) {
			le.setHealth(health);
		}
	}

	@Override
	public void hurt(float amount) {
		ServerLevel l = serverLevel();
		if (l != null) {
			entity.hurtServer(l, l.damageSources().generic(), amount);
		}
	}

	@Override
	public void kill() {
		ServerLevel l = serverLevel();
		if (l != null) {
			entity.kill(l);
		}
	}

	@Override
	public void remove() {
		entity.discard();
	}

	@Override
	public double[] velocity() {
		Vec3 v = entity.getDeltaMovement();
		return new double[] {v.x, v.y, v.z};
	}

	@Override
	public void setVelocity(double x, double y, double z) {
		entity.setDeltaMovement(x, y, z);
		entity.hurtMarked = true;
	}

	@Override
	public void addEffect(String effectId, int durationTicks, int amplifier) {
		Identifier id = Identifier.tryParse(effectId);
		if (id != null && entity instanceof LivingEntity le) {
			BuiltInRegistries.MOB_EFFECT.get(id).ifPresent((Holder.Reference<MobEffect> h) -> le.addEffect(new MobEffectInstance(h, durationTicks, amplifier)));
		}
	}

	@Override
	public Object unwrap() {
		return entity;
	}
}
