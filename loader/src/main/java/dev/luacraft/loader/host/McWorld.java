package dev.luacraft.loader.host;

import dev.luacraft.core.bridge.EntityHandle;
import dev.luacraft.core.bridge.PlayerHandle;
import dev.luacraft.core.bridge.WorldHandle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class McWorld implements WorldHandle {
	public final ServerLevel level;

	public McWorld(ServerLevel level) {
		this.level = level;
	}

	@Override
	public String dimension() {
		return level.dimension().identifier().toString();
	}

	@Override
	public String blockAt(int x, int y, int z) {
		return BuiltInRegistries.BLOCK.getKey(level.getBlockState(new BlockPos(x, y, z)).getBlock()).toString();
	}

	@Override
	public boolean setBlock(int x, int y, int z, String blockId) {
		Identifier id = Identifier.tryParse(blockId);
		if (id == null) {
			return false;
		}
		Optional<Block> block = BuiltInRegistries.BLOCK.getOptional(id);
		return block.isPresent() && level.setBlock(new BlockPos(x, y, z), block.get().defaultBlockState(), 3);
	}

	@Override
	public EntityHandle spawn(String entityTypeId, double x, double y, double z) {
		Identifier id = Identifier.tryParse(entityTypeId);
		if (id == null) {
			return null;
		}
		Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(id);
		if (type.isEmpty()) {
			return null;
		}
		Entity e = type.get().create(level, EntitySpawnReason.COMMAND);
		if (e == null) {
			return null;
		}
		e.snapTo(x, y, z);
		return level.addFreshEntity(e) ? McEntity.of(e) : null;
	}

	@Override
	public void explode(double x, double y, double z, float power, boolean fire) {
		level.explode(null, x, y, z, power, fire, Level.ExplosionInteraction.MOB);
	}

	@Override
	public void dropItem(String itemId, int count, double x, double y, double z) {
		Identifier id = Identifier.tryParse(itemId);
		if (id == null) {
			return;
		}
		BuiltInRegistries.ITEM.get(id).ifPresent(h -> level.addFreshEntity(new ItemEntity(level, x, y, z, new ItemStack(h.value(), count))));
	}

	@Override
	public long dayTime() {
		return level.getDayTime();
	}

	@Override
	public boolean isRaining() {
		return level.isRaining();
	}

	@Override
	public List<PlayerHandle> players() {
		List<PlayerHandle> out = new ArrayList<>();
		for (ServerPlayer p : level.players()) {
			out.add(new McPlayer(p));
		}
		return out;
	}

	@Override
	public void playSound(String soundId, double x, double y, double z, float volume, float pitch) {
		Identifier id = Identifier.tryParse(soundId);
		if (id == null) {
			return;
		}
		SoundEvent ev = BuiltInRegistries.SOUND_EVENT.getValue(id);
		if (ev != null) {
			level.playSound(null, x, y, z, ev, SoundSource.NEUTRAL, volume, pitch);
		}
	}
}
