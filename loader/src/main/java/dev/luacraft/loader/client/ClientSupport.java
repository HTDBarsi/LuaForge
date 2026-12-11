package dev.luacraft.loader.client;

import dev.luacraft.core.def.BlockDef;
import dev.luacraft.core.def.EntityDef;
import dev.luacraft.loader.LuaCraftLoader;
import dev.luacraft.loader.host.Registrar;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

/** Client-only glue. Never referenced from server code paths. */
public final class ClientSupport {
	private ClientSupport() { }

	@SuppressWarnings({"unchecked", "rawtypes"})
	public static Map<EntityType<?>, EntityRenderer<?, ?>> entityRenderers(Map<EntityType<?>, EntityRenderer<?, ?>> vanilla, EntityRendererProvider.Context ctx) {
		LuaCraftLoader l = LuaCraftLoader.get();
		if (l == null) {
			return vanilla;
		}
		applyBlockLayers(l);
		Map<EntityType<?>, EntityRenderer<?, ?>> out = new HashMap<>(vanilla);
		for (EntityDef def : l.runtime.content.entities.values()) {
			EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(def.fullId())).orElse(null);
			if (type == null) {
				continue;
			}
			Identifier tex = textureOf(def.texture);
			EntityRenderer<?, ?> r;
			switch (def.base) {
				case "spider": r = new LuaSpiderRenderer(ctx, tex); break;
				case "pig": r = new LuaPigRenderer(ctx, tex); break;
				default: r = new LuaHumanoidRenderer(ctx, tex); break;
			}
			out.put(type, r);
		}
		return out;
	}

	static Identifier textureOf(String ref) {
		Identifier id = Identifier.parse(ref);
		return Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/" + id.getPath() + ".png");
	}

	@SuppressWarnings("unchecked")
	private static void applyBlockLayers(LuaCraftLoader l) {
		try {
			Field f = net.minecraft.client.renderer.ItemBlockRenderTypes.class.getDeclaredField("TYPE_BY_BLOCK");
			f.setAccessible(true);
			Map<Block, ChunkSectionLayer> map = (Map<Block, ChunkSectionLayer>) f.get(null);
			for (BlockDef def : l.runtime.content.blocks.values()) {
				ChunkSectionLayer layer = def.render.equals("translucent") ? ChunkSectionLayer.TRANSLUCENT
						: def.render.equals("cutout") || def.model.equals("cross") ? ChunkSectionLayer.CUTOUT : null;
				if (layer != null) {
					BuiltInRegistries.BLOCK.getOptional(Identifier.parse(def.fullId())).ifPresent(b -> map.put(b, layer));
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			LuaCraftLoader.LOG.warn("Could not set block render layers (transparent Lua blocks may render solid): {}", e.toString());
		}
	}
}
