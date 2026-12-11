package dev.luacraft.loader.content;

import dev.luacraft.core.def.BlockDef;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.luaj.vm2.LuaTable;

/** A block declared from Lua. */
public class LuaBlock extends Block {
	private final BlockDef def;

	public LuaBlock(Properties properties, BlockDef def) {
		super(properties);
		this.def = def;
	}

	private LuaTable ctx(Level level, BlockPos pos, BlockState state, Entity who) {
		LuaTable t = new LuaTable();
		LuaContexts.world(t, level);
		LuaContexts.pos(t, pos);
		LuaContexts.block(t, state);
		LuaContexts.entity(t, "player", who);
		return t;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (def.onUse == null) {
			return super.useWithoutItem(state, level, pos, player, hit);
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		InteractionResult r = LuaContexts.result(def.onUse.call(ctx(level, pos, state, player)), InteractionResult.SUCCESS);
		return r == InteractionResult.PASS ? super.useWithoutItem(state, level, pos, player, hit) : r;
	}

	@Override
	public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
		super.stepOn(level, pos, state, entity);
		if (def.onStepOn != null && !level.isClientSide()) {
			LuaTable t = ctx(level, pos, state, null);
			LuaContexts.entity(t, "entity", entity);
			def.onStepOn.call(t);
		}
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (def.onPlaced != null && !level.isClientSide()) {
			def.onPlaced.call(ctx(level, pos, state, placer));
		}
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		if (def.onBroken != null && !level.isClientSide()) {
			def.onBroken.call(ctx(level, pos, state, player));
		}
		return super.playerWillDestroy(level, pos, state, player);
	}
}
