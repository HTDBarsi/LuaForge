package dev.luacraft.loader.content;

import dev.luacraft.core.def.EntityDef;
import dev.luacraft.loader.host.Registrar;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FleeSunGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.LeapAtTargetGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import org.luaj.vm2.LuaTable;

import java.util.function.Predicate;

/** Shared behaviour of Lua-defined mobs (goal wiring and Lua callbacks). */
public final class MobSupport {
	private MobSupport() { }

	public static EntityDef def(Mob mob) {
		return Registrar.entityDef(mob.getType());
	}

	public static int experience(EntityType<?> type) {
		EntityDef def = Registrar.entityDef(type);
		return def == null ? 5 : def.experience;
	}

	public static void registerGoals(PathfinderMob mob, GoalSelector goals, GoalSelector targets) {
		EntityDef def = def(mob);
		if (def == null) {
			return;
		}
		for (EntityDef.Goal g : def.goals) {
			Goal goal = goal(mob, g);
			if (goal != null) {
				goals.addGoal(g.priority, goal);
			}
		}
		for (EntityDef.Goal g : def.targets) {
			Goal goal = target(mob, g);
			if (goal != null) {
				targets.addGoal(g.priority, goal);
			}
		}
	}

	private static Predicate<LivingEntity> matcher(String target) {
		if (target == null || target.equals("player")) {
			return e -> e instanceof Player;
		}
		Identifier id = Identifier.tryParse(target);
		EntityType<?> type = id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
		return e -> type != null && e.getType() == type;
	}

	private static Goal goal(PathfinderMob mob, EntityDef.Goal g) {
		switch (g.type) {
			case "float": return new FloatGoal(mob);
			case "melee_attack": return new MeleeAttackGoal(mob, g.num("speed", 1.0), true);
			case "wander": return new WaterAvoidingRandomStrollGoal(mob, g.num("speed", 1.0));
			case "look_at_player": return new LookAtPlayerGoal(mob, Player.class, (float) g.num("distance", 8));
			case "random_look": return new RandomLookAroundGoal(mob);
			case "panic": return new PanicGoal(mob, g.num("speed", 1.25));
			case "leap_at_target": return new LeapAtTargetGoal(mob, (float) g.num("strength", 0.4));
			case "flee_sun": return new FleeSunGoal(mob, g.num("speed", 1.0));
			case "avoid": {
				Predicate<LivingEntity> m = matcher(g.str("target", "player"));
				return new AvoidEntityGoal<LivingEntity>(mob, LivingEntity.class, m, (float) g.num("distance", 8), g.num("speed", 1.0),
						g.num("speed", 1.0) * 1.2, e -> true);
			}
			default: return null;
		}
	}

	private static Goal target(PathfinderMob mob, EntityDef.Goal g) {
		switch (g.type) {
			case "hurt_by": return new HurtByTargetGoal(mob);
			case "nearest": {
				Predicate<LivingEntity> m = matcher(g.str("target", "player"));
				TargetGoal tg = new NearestAttackableTargetGoal<LivingEntity>(mob, LivingEntity.class, 10, g.bool("must_see", true), false,
						(e, level) -> m.test(e));
				return tg;
			}
			default: return null;
		}
	}

	public static void tick(Mob mob) {
		EntityDef def = def(mob);
		if (def != null && def.onTick != null && !mob.level().isClientSide()) {
			LuaTable t = new LuaTable();
			LuaContexts.entity(t, "entity", mob);
			LuaContexts.world(t, mob.level());
			def.onTick.call(t);
		}
	}

	/** @return false if Lua cancelled the damage */
	public static boolean hurt(Mob mob, ServerLevel level, DamageSource source, float amount) {
		EntityDef def = def(mob);
		if (def == null || def.onHurt == null) {
			return true;
		}
		LuaTable t = new LuaTable();
		LuaContexts.entity(t, "entity", mob);
		LuaContexts.world(t, level);
		t.set("amount", amount);
		t.set("source", source.getMsgId());
		LuaContexts.entity(t, "attacker", source.getEntity());
		return def.onHurt.allows(t);
	}

	public static void died(Mob mob, DamageSource source) {
		EntityDef def = def(mob);
		if (def != null && def.onDeath != null && !mob.level().isClientSide()) {
			LuaTable t = new LuaTable();
			LuaContexts.entity(t, "entity", mob);
			LuaContexts.world(t, mob.level());
			t.set("source", source.getMsgId());
			LuaContexts.entity(t, "killer", source.getEntity());
			def.onDeath.call(t);
		}
	}

	public static InteractionResult interact(Mob mob, Player player, InteractionHand hand, InteractionResult fallback) {
		EntityDef def = def(mob);
		if (def == null || def.onInteract == null) {
			return fallback;
		}
		if (mob.level().isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		LuaTable t = LuaContexts.create(player, mob.level(), player.getItemInHand(hand), hand);
		LuaContexts.entity(t, "entity", mob);
		InteractionResult r = LuaContexts.result(def.onInteract.call(t), InteractionResult.SUCCESS);
		return r == InteractionResult.PASS ? fallback : r;
	}

}
