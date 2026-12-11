package dev.luacraft.loader.host;

import dev.luacraft.core.bridge.ContentSink;
import dev.luacraft.core.def.BlockDef;
import dev.luacraft.core.def.CommandDef;
import dev.luacraft.core.def.EntityDef;
import dev.luacraft.core.def.ItemDef;
import dev.luacraft.core.manifest.LuaMod;
import dev.luacraft.loader.LuaCraftLoader;
import dev.luacraft.loader.content.LuaBlock;
import dev.luacraft.loader.content.LuaBlockItem;
import dev.luacraft.loader.content.LuaCreature;
import dev.luacraft.loader.content.LuaItem;
import dev.luacraft.loader.content.LuaMonster;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Turns validated Lua definitions into registered game objects (items, blocks, entity types). */
public final class Registrar implements ContentSink {
	private static final Map<EntityType<?>, EntityDef> ENTITY_DEFS = new IdentityHashMap<>();
	private static final Map<EntityType<?>, AttributeSupplier> ATTRIBUTES = new IdentityHashMap<>();
	private static final Map<Item, String> CREATIVE_TABS = new LinkedHashMap<>();

	private final LuaCraftLoader loader;
	private final Map<String, Block> blocks = new LinkedHashMap<>();
	private final Map<String, Item> items = new LinkedHashMap<>();
	private final Map<String, EntityType<?>> entityTypes = new LinkedHashMap<>();
	private final List<CommandDef> commands = new ArrayList<>();

	public Registrar(LuaCraftLoader loader) {
		this.loader = loader;
	}

	public static EntityDef entityDef(EntityType<?> type) {
		return ENTITY_DEFS.get(type);
	}

	/** Attribute holders are only bound once the registries freeze, so suppliers are built on first use. */
	public static AttributeSupplier attributes(EntityType<?> type) {
		EntityDef def = ENTITY_DEFS.get(type);
		return def == null ? null : ATTRIBUTES.computeIfAbsent(type, t -> buildAttributes(def));
	}

	private static AttributeSupplier buildAttributes(EntityDef def) {
		boolean monster = def.category.equals("monster");
		AttributeSupplier.Builder ab = monster
				? net.minecraft.world.entity.monster.Monster.createMonsterAttributes()
				: net.minecraft.world.entity.Mob.createMobAttributes();
		def.attributes.forEach((k, v) -> {
			switch (k) {
				case "max_health": ab.add(Attributes.MAX_HEALTH, v); break;
				case "movement_speed": ab.add(Attributes.MOVEMENT_SPEED, v); break;
				case "attack_damage": ab.add(Attributes.ATTACK_DAMAGE, v); break;
				case "follow_range": ab.add(Attributes.FOLLOW_RANGE, v); break;
				case "armor": ab.add(Attributes.ARMOR, v); break;
				case "knockback_resistance": ab.add(Attributes.KNOCKBACK_RESISTANCE, v); break;
				default: break;
			}
		});
		if (!def.attributes.containsKey("attack_damage")) {
			ab.add(Attributes.ATTACK_DAMAGE, 2.0);
		}
		if (def.scale != 1.0) {
			ab.add(Attributes.SCALE, def.scale);
		}
		return ab.build();

	}

	/** Items that should be appended to vanilla creative tabs: tab path to items. */
	public static Map<Item, String> creativeTabs() {
		return CREATIVE_TABS;
	}

	public List<CommandDef> commands() {
		return commands;
	}

	private static Identifier id(String full) {
		return Identifier.parse(full);
	}

	@Override
	public void registerItem(ItemDef def) {
		Identifier id = id(def.fullId());
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
		Item.Properties p = new Item.Properties().setId(key);
		if (def.durability > 0) {
			p.durability(def.durability);
		} else {
			p.stacksTo(def.maxStackSize);
		}
		p.rarity(Rarity.valueOf(def.rarity.toUpperCase()));
		if (def.fireproof) {
			p.fireResistant();
		}
		if (def.glint) {
			p.component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		}
		if (def.food != null) {
			FoodProperties.Builder f = new FoodProperties.Builder().nutrition(def.food.nutrition).saturationModifier((float) def.food.saturation);
			if (def.food.alwaysEdible) {
				f.alwaysEdible();
			}
			p.food(f.build());
		}
		if (def.tool != null) {
			applyTool(p, def.tool);
		}
		Item item;
		if (def.blockItem) {
			Block block = blocks.get(def.fullId());
			p.useBlockDescriptionPrefix();
			LuaBlockItem bi = new LuaBlockItem(block, p, def);
			bi.registerBlocks(Item.BY_BLOCK, bi);
			item = bi;
		} else {
			item = new LuaItem(p, def);
		}
		Registry.register(BuiltInRegistries.ITEM, key, item);
		items.put(def.fullId(), item);
		String tab = def.creativeTab;
		if (tab.equals("auto")) {
			tab = def.blockItem ? "building_blocks"
					: def.tool != null ? (def.tool.kind.equals("sword") ? "combat" : "tools_and_utilities")
					: def.food != null ? "food_and_drinks" : "ingredients";
		}
		if (!tab.equals("none")) {
			CREATIVE_TABS.put(item, tab);
		}
	}

	private static ToolMaterial material(String tier) {
		switch (tier) {
			case "wood": return ToolMaterial.WOOD;
			case "stone": return ToolMaterial.STONE;
			case "gold": return ToolMaterial.GOLD;
			case "diamond": return ToolMaterial.DIAMOND;
			case "netherite": return ToolMaterial.NETHERITE;
			default: return ToolMaterial.IRON;
		}
	}

	private static void applyTool(Item.Properties p, ItemDef.Tool t) {
		ToolMaterial m = material(t.tier);
		switch (t.kind) {
			case "sword": p.sword(m, num(t.attackDamage, 3.0f), num(t.attackSpeed, -2.4f)); break;
			case "pickaxe": p.pickaxe(m, num(t.attackDamage, 1.0f), num(t.attackSpeed, -2.8f)); break;
			case "axe": p.axe(m, num(t.attackDamage, 6.0f), num(t.attackSpeed, -3.1f)); break;
			case "shovel": p.shovel(m, num(t.attackDamage, 1.5f), num(t.attackSpeed, -3.0f)); break;
			default: p.hoe(m, num(t.attackDamage, -1.0f), num(t.attackSpeed, -2.0f)); break;
		}
	}

	private static float num(Double v, float def) {
		return v == null ? def : v.floatValue();
	}

	static SoundType sound(String name) {
		switch (name) {
			case "wood": return SoundType.WOOD;
			case "grass": return SoundType.GRASS;
			case "gravel": return SoundType.GRAVEL;
			case "sand": return SoundType.SAND;
			case "glass": return SoundType.GLASS;
			case "metal": return SoundType.METAL;
			case "wool": return SoundType.WOOL;
			case "snow": return SoundType.SNOW;
			case "bone": return SoundType.BONE_BLOCK;
			case "amethyst": return SoundType.AMETHYST;
			case "slime": return SoundType.SLIME_BLOCK;
			case "honey": return SoundType.HONEY_BLOCK;
			default: return SoundType.STONE;
		}
	}

	@Override
	public void registerBlock(BlockDef def) {
		Identifier id = id(def.fullId());
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id);
		int light = def.lightLevel;
		BlockBehaviour.Properties p = BlockBehaviour.Properties.of().setId(key)
				.strength((float) def.hardness, (float) def.resistance)
				.sound(sound(def.sounds))
				.friction((float) def.friction)
				.lightLevel(s -> light);
		if (def.noCollision) {
			p.noCollision();
		}
		if (def.transparent || !def.render.equals("solid") || def.model.equals("cross")) {
			p.noOcclusion();
		}
		if (def.requiresTool) {
			p.requiresCorrectToolForDrops();
		}
		Block block = new LuaBlock(p, def);
		Registry.register(BuiltInRegistries.BLOCK, key, block);
		for (BlockState state : block.getStateDefinition().getPossibleStates()) {
			Block.BLOCK_STATE_REGISTRY.add(state);
			state.initCache();
		}
		blocks.put(def.fullId(), block);
	}

	@Override
	public void registerEntity(EntityDef def) {
		try {
			registerEntity0(def);
		} catch (RuntimeException e) {
			LuaCraftLoader.LOG.error("Registering entity " + def.fullId() + " failed", e);
			throw e;
		}
	}

	private void registerEntity0(EntityDef def) {
		Identifier id = id(def.fullId());
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, id);
		boolean monster = def.category.equals("monster");
		MobCategory cat = monster ? MobCategory.MONSTER : def.category.equals("ambient") ? MobCategory.AMBIENT : MobCategory.CREATURE;
		EntityType.Builder<?> b = monster
				? EntityType.Builder.<LuaMonster>of(LuaMonster::new, cat)
				: EntityType.Builder.<LuaCreature>of(LuaCreature::new, cat);
		b.sized((float) def.width, (float) def.height).clientTrackingRange(8);
		if (def.fireImmune) {
			b.fireImmune();
		}
		EntityType<?> type = b.build(key);
		Registry.register(BuiltInRegistries.ENTITY_TYPE, key, type);
		ENTITY_DEFS.put(type, def);
		entityTypes.put(def.fullId(), type);

		if (def.eggPrimary != null) {
			ResourceKey<Item> eggKey = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(id.getNamespace(), id.getPath() + "_spawn_egg"));
			Item egg = new SpawnEggItem(new Item.Properties().setId(eggKey).spawnEgg(type));
			Registry.register(BuiltInRegistries.ITEM, eggKey, egg);
			CREATIVE_TABS.put(egg, "spawn_eggs");
		}
	}

	@Override
	public void registerCommand(CommandDef def) {
		commands.add(def);
	}

	public void finishRegistration(List<LuaMod> mods) {
		LuaCraftLoader.LOG.debug("Registered {} blocks, {} items, {} entity types", blocks.size(), items.size(), entityTypes.size());
	}
}
