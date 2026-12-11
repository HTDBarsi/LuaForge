package dev.luacraft.loader.content;

import dev.luacraft.core.runtime.LuaHandles;
import dev.luacraft.loader.host.McEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;

/** Builds the context tables handed to Lua callbacks and maps their results back. */
public final class LuaContexts {
	private LuaContexts() { }

	public static LuaTable create(Entity player, Level level, ItemStack stack, InteractionHand hand) {
		LuaTable t = new LuaTable();
		if (player != null) {
			t.set("player", LuaHandles.entity(McEntity.of(player)));
		}
		world(t, level);
		if (stack != null) {
			t.set("item", stack(stack));
		}
		if (hand != null) {
			t.set("hand", hand == InteractionHand.MAIN_HAND ? "main" : "off");
		}
		return t;
	}

	public static void world(LuaTable t, Level level) {
		if (level instanceof ServerLevel sl) {
			t.set("world", LuaHandles.world(new dev.luacraft.loader.host.McWorld(sl)));
		}
	}

	public static LuaTable stack(ItemStack s) {
		LuaTable t = new LuaTable();
		t.set("id", BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
		t.set("count", s.getCount());
		return t;
	}

	public static void pos(LuaTable t, BlockPos pos) {
		t.set("x", pos.getX());
		t.set("y", pos.getY());
		t.set("z", pos.getZ());
	}

	public static void block(LuaTable t, BlockState state) {
		t.set("block", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
	}

	public static void entity(LuaTable t, String key, Entity e) {
		if (e != null) {
			t.set(key, LuaHandles.entity(McEntity.of(e)));
		}
	}

	/** Maps a Lua callback result ({@code "success"}, {@code "pass"}, {@code "fail"}, {@code "consume"}) to a game result. */
	public static InteractionResult result(Varargs r, InteractionResult whenNothing) {
		if (r == null) {
			return InteractionResult.PASS;
		}
		LuaValue v = r.arg1();
		if (v.isnil()) {
			return whenNothing;
		}
		if (v.isboolean()) {
			return v.toboolean() ? InteractionResult.SUCCESS : InteractionResult.FAIL;
		}
		switch (v.tojstring()) {
			case "success": return InteractionResult.SUCCESS;
			case "consume": return InteractionResult.CONSUME;
			case "fail": return InteractionResult.FAIL;
			default: return InteractionResult.PASS;
		}
	}
}
