package dev.luacraft.loader.host;

import dev.luacraft.core.bridge.ItemStackData;
import dev.luacraft.core.bridge.PlayerHandle;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class McPlayer extends McEntity implements PlayerHandle {
	private final ServerPlayer player;

	public McPlayer(ServerPlayer player) {
		super(player);
		this.player = player;
	}

	@Override
	public boolean isPlayer() {
		return true;
	}

	@Override
	public void sendMessage(String text) {
		player.sendSystemMessage(Component.literal(text));
	}

	@Override
	public void give(String itemId, int count) {
		Identifier id = Identifier.tryParse(itemId);
		if (id == null) {
			return;
		}
		BuiltInRegistries.ITEM.get(id).ifPresent(holder -> {
			Item item = holder.value();
			ItemStack stack = new ItemStack(item, Math.max(1, count));
			if (!player.getInventory().add(stack)) {
				player.drop(stack, false);
			}
		});
	}

	@Override
	public String gameMode() {
		return player.gameMode.getGameModeForPlayer().getName();
	}

	@Override
	public ItemStackData heldItem() {
		ItemStack s = player.getMainHandItem();
		return new ItemStackData(BuiltInRegistries.ITEM.getKey(s.getItem()).toString(), s.getCount());
	}

	@Override
	public int foodLevel() {
		return player.getFoodData().getFoodLevel();
	}

	@Override
	public void setFoodLevel(int level) {
		player.getFoodData().setFoodLevel(level);
	}
}
