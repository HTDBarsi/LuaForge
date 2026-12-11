package dev.luacraft.loader;

import com.google.common.collect.ImmutableMap;
import dev.luacraft.core.runtime.LuaHandles;
import dev.luacraft.loader.content.LuaContexts;
import dev.luacraft.loader.host.CommandRegistrar;
import dev.luacraft.loader.host.McEntity;
import dev.luacraft.loader.host.McPlayer;
import dev.luacraft.loader.host.McServer;
import dev.luacraft.loader.host.McWorld;
import dev.luacraft.loader.host.Registrar;
import dev.luacraft.loader.pack.RuntimePack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.luaj.vm2.LuaTable;

import java.util.HashMap;
import java.util.Map;

/**
 * Static entry points called from the bytecode injected by the launcher according to {@code luacraft-hooks.json}.
 * Every hook is defensive: a failure in a mod must never take the game down.
 */
public final class Hooks {
	private Hooks() { }

	private static LuaCraftLoader L() {
		return LuaCraftLoader.get();
	}

	public static void registriesFreeze() {
		LuaCraftLoader l = L();
		if (l != null) {
			l.reportHookProblems();
			try {
				l.loadContent();
			} catch (RuntimeException e) {
				LuaCraftLoader.LOG.error("Loading Lua content failed", e);
			}
		}
	}

	public static void commandsCreated(Commands commands) {
		LuaCraftLoader l = L();
		if (l != null && !l.registrar.commands().isEmpty()) {
			CommandRegistrar.register(commands.getDispatcher(), l.registrar.commands());
		}
	}

	public static void serverTick(MinecraftServer server) {
		LuaCraftLoader l = L();
		if (l == null) {
			return;
		}
		l.server = server;
		McServer handle = new McServer(server);
		if (!l.serverStartedFired()) {
			l.markServerStarted();
			LuaCraftLoader.LOG.info("LuaCraft: server started with {} Lua mod(s)", l.mods.size());
			LuaTable t = new LuaTable();
			t.set("server", LuaHandles.server(handle));
			l.runtime.events.fire("server_started", t);
		}
		if (l.runtime.events.hasHandlers("server_tick")) {
			LuaTable t = new LuaTable();
			t.set("server", LuaHandles.server(handle));
			t.set("tick", l.nextServerTick());
			l.runtime.events.fire("server_tick", t);
		}
	}

	public static void serverStopping(MinecraftServer server) {
		LuaCraftLoader l = L();
		if (l != null && l.serverStartedFired()) {
			LuaTable t = new LuaTable();
			t.set("server", LuaHandles.server(new McServer(server)));
			l.runtime.events.fire("server_stopping", t);
			l.reportHookSummary();
		}
	}

	public static void playerJoin(ServerPlayer player) {
		LuaCraftLoader l = L();
		if (l != null) {
			LuaTable t = new LuaTable();
			t.set("player", LuaHandles.entity(new McPlayer(player)));
			t.set("server", LuaHandles.server(new McServer(player.level().getServer())));
			l.runtime.events.fire("player_join", t);
		}
	}

	public static void playerLeave(ServerPlayer player) {
		LuaCraftLoader l = L();
		if (l != null) {
			LuaTable t = new LuaTable();
			t.set("player", LuaHandles.entity(new McPlayer(player)));
			l.runtime.events.fire("player_leave", t);
		}
	}

	/** @return false to cancel breaking the block */
	public static boolean blockBreak(ServerPlayerGameMode mode, BlockPos pos) {
		LuaCraftLoader l = L();
		if (l == null || !l.runtime.events.hasHandlers("block_break")) {
			return true;
		}
		ServerPlayer player = player(mode);
		ServerLevel level = player.level();
		LuaTable t = new LuaTable();
		LuaContexts.entity(t, "player", player);
		LuaContexts.world(t, level);
		LuaContexts.pos(t, pos);
		LuaContexts.block(t, level.getBlockState(pos));
		boolean ok = l.runtime.events.fire("block_break", t);
		if (!ok) {
			player.connection.send(new ClientboundBlockUpdatePacket(pos, level.getBlockState(pos)));
		}
		return ok;
	}

	public static void blockBroken(boolean broken, ServerPlayerGameMode mode, BlockPos pos) {
		LuaCraftLoader l = L();
		if (l == null || !broken || !l.runtime.events.hasHandlers("block_broken")) {
			return;
		}
		ServerPlayer player = player(mode);
		LuaTable t = new LuaTable();
		LuaContexts.entity(t, "player", player);
		LuaContexts.world(t, player.level());
		LuaContexts.pos(t, pos);
		t.set("block", "(removed)");
		l.runtime.events.fire("block_broken", t);
	}

	private static java.lang.reflect.Field playerField;

	private static ServerPlayer player(ServerPlayerGameMode mode) {
		try {
			if (playerField == null) {
				playerField = ServerPlayerGameMode.class.getDeclaredField("player");
				playerField.setAccessible(true);
			}
			return (ServerPlayer) playerField.get(mode);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException("ServerPlayerGameMode.player is not accessible", e);
		}
	}

	/** @return a non-null result to cancel the item use */
	public static InteractionResult useItem(ServerPlayerGameMode mode, ServerPlayer player, Level level, ItemStack stack, InteractionHand hand) {
		LuaCraftLoader l = L();
		if (l == null || !l.runtime.events.hasHandlers("use_item")) {
			return null;
		}
		LuaTable t = LuaContexts.create(player, level, stack, hand);
		return l.runtime.events.fire("use_item", t) ? null : InteractionResult.FAIL;
	}

	/** @return false to cancel adding the entity to the world */
	public static boolean entitySpawn(ServerLevel level, Entity entity) {
		LuaCraftLoader l = L();
		if (l == null) {
			return true;
		}
		var def = entity instanceof dev.luacraft.loader.content.LuaMob ? Registrar.entityDef(entity.getType()) : null;
		if (def != null && def.onSpawn != null) {
			LuaTable t = new LuaTable();
			LuaContexts.entity(t, "entity", entity);
			LuaContexts.world(t, level);
			def.onSpawn.call(t);
		}
		if (!l.runtime.events.hasHandlers("entity_spawn")) {
			return true;
		}
		LuaTable t = new LuaTable();
		LuaContexts.entity(t, "entity", entity);
		LuaContexts.world(t, level);
		return l.runtime.events.fire("entity_spawn", t);
	}

	public static void entityDeath(LivingEntity entity, DamageSource source) {
		LuaCraftLoader l = L();
		if (l != null && l.runtime.events.hasHandlers("entity_death") && !entity.level().isClientSide()) {
			LuaTable t = new LuaTable();
			LuaContexts.entity(t, "entity", entity);
			LuaContexts.world(t, entity.level());
			t.set("source", source.getMsgId());
			LuaContexts.entity(t, "killer", source.getEntity());
			l.runtime.events.fire("entity_death", t);
		}
	}

	public static AttributeSupplier defaultAttributes(EntityType<?> type) {
		return Registrar.attributes(type);
	}

	/** Vanilla's check that every living entity type has attributes would reject Lua mobs registered late; ours are checked at registration. */
	public static boolean validateAttributes() {
		return false;
	}

	public static Map<String, Pack> availablePacks(Map<String, Pack> vanilla, PackRepository repository) {
		LuaCraftLoader l = L();
		if (l == null || l.pack == null || l.pack.files.isEmpty()) {
			return null;
		}
		Pack pack = Pack.readMetaAndCreate(RuntimePack.INFO, new Pack.ResourcesSupplier() {
			@Override
			public net.minecraft.server.packs.PackResources openPrimary(net.minecraft.server.packs.PackLocationInfo info) {
				return new RuntimePack(l.pack);
			}

			@Override
			public net.minecraft.server.packs.PackResources openFull(net.minecraft.server.packs.PackLocationInfo info, Pack.Metadata metadata) {
				return new RuntimePack(l.pack);
			}
		}, PackType.CLIENT_RESOURCES, new PackSelectionConfig(true, Pack.Position.TOP, false));
		if (pack == null) {
			LuaCraftLoader.LOG.error("Could not create the LuaCraft runtime pack");
			return null;
		}
		Map<String, Pack> copy = new HashMap<>(vanilla);
		copy.put(RuntimePack.ID, pack);
		return ImmutableMap.copyOf(copy);
	}

	public static void creativeTabBuilt(CreativeModeTab tab) {
		String key = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab) == null ? null : BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab).getPath();
		if (key == null) {
			return;
		}
		for (Map.Entry<Item, String> e : Registrar.creativeTabs().entrySet()) {
			if (e.getValue().equals(key)) {
				tab.getDisplayItems().add(new ItemStack(e.getKey()));
				tab.getSearchTabDisplayItems().add(new ItemStack(e.getKey()));
			}
		}
	}

	public static void clientTick() {
		LuaCraftLoader l = L();
		if (l != null && l.runtime.events.hasHandlers("client_tick")) {
			l.runtime.events.fire("client_tick", new LuaTable());
		}
	}
}
