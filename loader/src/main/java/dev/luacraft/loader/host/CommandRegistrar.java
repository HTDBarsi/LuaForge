package dev.luacraft.loader.host;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import dev.luacraft.core.def.CommandDef;
import dev.luacraft.core.runtime.LuaFn;
import dev.luacraft.core.runtime.LuaHandles;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;

import java.util.List;

/** Registers Lua-defined commands on the game's Brigadier dispatcher. */
public final class CommandRegistrar {
	private CommandRegistrar() { }

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher, List<CommandDef> defs) {
		for (CommandDef def : defs) {
			dispatcher.register(build(def));
		}
	}

	private static LiteralArgumentBuilder<CommandSourceStack> build(CommandDef def) {
		LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(def.name);
		switch (def.permissionLevel) {
			case 1: root.requires(Commands.hasPermission(Commands.LEVEL_MODERATORS)); break;
			case 2: root.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)); break;
			case 3: root.requires(Commands.hasPermission(Commands.LEVEL_ADMINS)); break;
			case 4: root.requires(Commands.hasPermission(Commands.LEVEL_OWNERS)); break;
			default: break;
		}
		int n = def.args.size();
		int lastRequired = -1;
		for (int i = 0; i < n; i++) {
			if (!def.args.get(i).optional) {
				lastRequired = i;
			}
		}
		ArgumentBuilder<CommandSourceStack, ?>[] nodes = newArray(n);
		for (int i = 0; i < n; i++) {
			CommandDef.Arg a = def.args.get(i);
			nodes[i] = RequiredArgumentBuilder.<CommandSourceStack, Object>argument(a.name, (ArgumentType<Object>) type(a));
		}
		for (int i = n - 1; i >= 0; i--) {
			if (i >= lastRequired) {
				nodes[i].executes(c -> run(def, c));
			}
			if (i + 1 < n) {
				nodes[i].then(nodes[i + 1]);
			}
		}
		if (lastRequired == -1) {
			root.executes(c -> run(def, c));
		}
		if (n > 0) {
			root.then(nodes[0]);
		}
		return root;
	}

	@SuppressWarnings("unchecked")
	private static ArgumentBuilder<CommandSourceStack, ?>[] newArray(int n) {
		return new ArgumentBuilder[n];
	}

	private static ArgumentType<?> type(CommandDef.Arg a) {
		switch (a.type) {
			case "int": return IntegerArgumentType.integer(a.min == null ? Integer.MIN_VALUE : a.min.intValue(), a.max == null ? Integer.MAX_VALUE : a.max.intValue());
			case "number": return DoubleArgumentType.doubleArg(a.min == null ? -Double.MAX_VALUE : a.min, a.max == null ? Double.MAX_VALUE : a.max);
			case "text": return StringArgumentType.greedyString();
			case "bool": return BoolArgumentType.bool();
			case "player": return EntityArgument.player();
			default: return StringArgumentType.word();
		}
	}

	private static int run(CommandDef def, CommandContext<CommandSourceStack> c) {
		CommandSourceStack src = c.getSource();
		LuaTable ctx = new LuaTable();
		LuaTable args = new LuaTable();
		for (CommandDef.Arg a : def.args) {
			try {
				switch (a.type) {
					case "int": args.set(a.name, IntegerArgumentType.getInteger(c, a.name)); break;
					case "number": args.set(a.name, DoubleArgumentType.getDouble(c, a.name)); break;
					case "bool": args.set(a.name, LuaValue.valueOf(BoolArgumentType.getBool(c, a.name))); break;
					case "player": args.set(a.name, LuaHandles.entity(new McPlayer(EntityArgument.getPlayer(c, a.name)))); break;
					default: args.set(a.name, StringArgumentType.getString(c, a.name)); break;
				}
			} catch (IllegalArgumentException | com.mojang.brigadier.exceptions.CommandSyntaxException absent) {
				// optional argument not supplied
			}
		}
		ctx.set("args", args);
		ctx.set("source", src.getTextName());
		ServerPlayer p = src.getPlayer();
		if (p != null) {
			ctx.set("player", LuaHandles.entity(new McPlayer(p)));
		}
		if (src.getLevel() != null) {
			ctx.set("world", LuaHandles.world(new McWorld(src.getLevel())));
		}
		ctx.set("reply", LuaFn.of("reply", a -> {
			String msg = a.checkjstring(1);
			src.sendSuccess(() -> Component.literal(msg), false);
			return LuaValue.NONE;
		}));
		ctx.set("fail", LuaFn.of("fail", a -> {
			src.sendFailure(Component.literal(a.checkjstring(1)));
			return LuaValue.NONE;
		}));
		Varargs r = def.run.call(ctx);
		if (r == null) {
			return 0;
		}
		return r.arg1().isint() ? r.arg1().toint() : 1;
	}
}
