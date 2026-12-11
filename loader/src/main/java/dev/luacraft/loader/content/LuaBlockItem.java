package dev.luacraft.loader.content;

import dev.luacraft.core.def.ItemDef;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;

import java.util.function.Consumer;

public class LuaBlockItem extends BlockItem {
	private final ItemDef def;

	public LuaBlockItem(Block block, Properties properties, ItemDef def) {
		super(block, properties);
		this.def = def;
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
		super.appendHoverText(stack, context, display, out, flag);
		for (String line : def.tooltip) {
			out.accept(Component.literal(line));
		}
	}
}
