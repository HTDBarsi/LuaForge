package dev.luacraft.loader.content;

import dev.luacraft.core.def.ItemDef;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.luaj.vm2.LuaTable;

import java.util.function.Consumer;

/** An item declared from Lua. Behaviour hooks call back into the declaring mod's functions. */
public class LuaItem extends Item {
	private final ItemDef def;

	public LuaItem(Properties properties, ItemDef def) {
		super(properties);
		this.def = def;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		if (def.onUse == null) {
			return super.use(level, player, hand);
		}
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		LuaTable ctx = LuaContexts.create(player, level, player.getItemInHand(hand), hand);
		InteractionResult r = LuaContexts.result(def.onUse.call(ctx), InteractionResult.SUCCESS);
		return r == InteractionResult.PASS ? super.use(level, player, hand) : r;
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		if (def.onUseOnBlock == null) {
			return super.useOn(context);
		}
		Level level = context.getLevel();
		if (level.isClientSide()) {
			return InteractionResult.SUCCESS;
		}
		LuaTable ctx = LuaContexts.create(context.getPlayer(), level, context.getItemInHand(), context.getHand());
		LuaContexts.pos(ctx, context.getClickedPos());
		LuaContexts.block(ctx, level.getBlockState(context.getClickedPos()));
		ctx.set("face", context.getClickedFace().getName());
		InteractionResult r = LuaContexts.result(def.onUseOnBlock.call(ctx), InteractionResult.SUCCESS);
		return r == InteractionResult.PASS ? super.useOn(context) : r;
	}

	@Override
	public void hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity attacker) {
		super.hurtEnemy(stack, target, attacker);
		if (def.onHitEntity != null && !attacker.level().isClientSide()) {
			LuaTable ctx = LuaContexts.create(attacker, attacker.level(), stack, null);
			LuaContexts.entity(ctx, "target", target);
			LuaContexts.entity(ctx, "attacker", attacker);
			def.onHitEntity.call(ctx);
		}
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
		super.appendHoverText(stack, context, display, out, flag);
		for (String line : def.tooltip) {
			out.accept(Component.literal(line));
		}
	}
}
