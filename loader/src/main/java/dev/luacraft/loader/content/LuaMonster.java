package dev.luacraft.loader.content;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** A Lua-defined mob (monster flavour); behaviour is configured from its {@code EntityDef}. */
public class LuaMonster extends Monster implements LuaMob {
	public LuaMonster(EntityType<? extends Monster> type, Level level) {
		super(type, level);
		this.xpReward = MobSupport.experience(type);
	}

	@Override
	protected void registerGoals() {
		MobSupport.registerGoals(this, this.goalSelector, this.targetSelector);
	}

	@Override
	public void tick() {
		super.tick();
		MobSupport.tick(this);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return MobSupport.hurt(this, level, source, amount) && super.hurtServer(level, source, amount);
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		MobSupport.died(this, source);
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		return MobSupport.interact(this, player, hand, super.mobInteract(player, hand));
	}
}
