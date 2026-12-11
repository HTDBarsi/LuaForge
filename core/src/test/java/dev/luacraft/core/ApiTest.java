package dev.luacraft.core;

import dev.luacraft.core.bridge.ContentSink;
import dev.luacraft.core.def.BlockDef;
import dev.luacraft.core.def.CommandDef;
import dev.luacraft.core.def.EntityDef;
import dev.luacraft.core.def.ItemDef;
import dev.luacraft.core.runtime.ModContext;
import org.junit.jupiter.api.Test;
import org.luaj.vm2.LuaTable;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiTest {
	static final class Recorder implements ContentSink {
		final List<ItemDef> items = new ArrayList<>();
		final List<BlockDef> blocks = new ArrayList<>();
		final List<EntityDef> entities = new ArrayList<>();
		final List<CommandDef> commands = new ArrayList<>();

		public void registerItem(ItemDef def) { items.add(def); }
		public void registerBlock(BlockDef def) { blocks.add(def); }
		public void registerEntity(EntityDef def) { entities.add(def); }
		public void registerCommand(CommandDef def) { commands.add(def); }
	}

	private final Recorder rec = new Recorder();
	private final TestSupport t = new TestSupport(rec);

	@Test
	void itemRegistrationAppliesDefaultsAndValidates() throws Exception {
		ModContext c = t.run("mm", "local id = luacraft.items.register('gem', { name = 'Gem', rarity = 'rare', food = { nutrition = 3 } })\n"
				+ "luacraft.log.info('id=' .. id)");
		assertFalse(c.failed(), t.logs.toString());
		assertTrue(t.logged("id=mm:gem"));
		ItemDef d = rec.items.get(0);
		assertEquals("mm:gem", d.fullId());
		assertEquals("rare", d.rarity);
		assertEquals(3, d.food.nutrition);
		assertEquals("mm:item/gem", d.texture);
		assertEquals(64, d.maxStackSize);
	}

	@Test
	void durabilityForcesStackSizeOne() throws Exception {
		t.run("mm", "luacraft.items.register('pick', { durability = 100, tool = { kind = 'pickaxe', tier = 'iron' } })");
		ItemDef d = rec.items.get(0);
		assertEquals(1, d.maxStackSize);
		assertEquals("handheld", d.model);
	}

	@Test
	void badItemFieldGivesActionableError() throws Exception {
		ModContext c = t.run("mm", "luacraft.items.register('gem', { rarity = 'shiny' })");
		assertTrue(c.failed());
		assertTrue(t.logged("items.register('gem')"), t.logs.toString());
		assertTrue(t.logged("rarity"), t.logs.toString());
		assertTrue(t.logged("scripts/main.lua:1"), t.logs.toString());
		assertTrue(rec.items.isEmpty());
	}

	@Test
	void invalidIdsAreRejected() throws Exception {
		ModContext c = t.run("mm", "luacraft.items.register('Bad Id', {})");
		assertTrue(c.failed());
		assertTrue(t.logged("Bad Id"), t.logs.toString());
	}

	@Test
	void duplicateRegistrationFails() throws Exception {
		ModContext c = t.run("mm", "luacraft.items.register('a', {})\nluacraft.items.register('a', {})");
		assertTrue(c.failed());
		assertTrue(t.logged("already registered"), t.logs.toString());
		assertEquals(1, rec.items.size());
	}

	@Test
	void unknownFieldsWarnButDoNotFail() throws Exception {
		ModContext c = t.run("mm", "luacraft.items.register('a', { nmae = 'typo' })");
		assertFalse(c.failed(), t.logs.toString());
		assertTrue(t.logs.stream().anyMatch(l -> l.startsWith("WARN") && l.contains("nmae")), t.logs.toString());
	}

	@Test
	void blockRegistrationCreatesItemUnlessDisabled() throws Exception {
		t.run("mm", "luacraft.blocks.register('ore', { hardness = 3, requires_tool = true, tool = 'pickaxe', drops = { { item = 'minecraft:diamond', min = 1, max = 2 } } })\n"
				+ "luacraft.blocks.register('air_like', { item = false, no_collision = true, model = 'cross' })");
		assertEquals(2, rec.blocks.size());
		assertEquals(1, rec.items.size());
		assertTrue(rec.items.get(0).blockItem);
		BlockDef ore = rec.blocks.get(0);
		assertEquals(3.0, ore.hardness);
		assertEquals(1, ore.drops.size());
		assertEquals("custom", ore.dropMode);
		assertNull(rec.blocks.get(1).item);
	}

	@Test
	void entityRegistrationParsesGoalsAndTargets() throws Exception {
		ModContext c = t.run("mm", "luacraft.entities.register('thing', {\n"
				+ " base = 'humanoid', attributes = { max_health = 30, attack_damage = 5 },\n"
				+ " goals = { 'float', { 'melee_attack', speed = 1.5 }, { 'wander', priority = 7 } },\n"
				+ " targets = { 'hurt_by', { 'nearest', target = 'player' } },\n"
				+ " spawn_egg = { primary = 0xFF0000, secondary = 0x00FF00 } })");
		assertFalse(c.failed(), t.logs.toString());
		EntityDef e = rec.entities.get(0);
		assertEquals(30.0, e.attributes.get("max_health"));
		assertEquals(3, e.goals.size());
		assertEquals("melee_attack", e.goals.get(1).type);
		assertEquals(1.5, e.goals.get(1).num("speed", 0));
		assertEquals(7, e.goals.get(2).priority);
		assertEquals("player", e.targets.get(1).str("target", null));
		assertEquals(0xFF0000, e.eggPrimary);
	}

	@Test
	void unknownGoalIsRejectedWithKnownList() throws Exception {
		ModContext c = t.run("mm", "luacraft.entities.register('x', { goals = { 'teleport_everywhere' } })");
		assertTrue(c.failed());
		assertTrue(t.logged("teleport_everywhere"), t.logs.toString());
		assertTrue(t.logged("melee_attack"), t.logs.toString());
	}

	@Test
	void commandArgumentsAreValidated() throws Exception {
		ModContext c = t.run("mm", "luacraft.commands.register('give_it', { permission = 2, args = { {'who', 'player'}, {'n', 'int', optional = true, min = 1, max = 5} }, run = function(ctx) end })");
		assertFalse(c.failed(), t.logs.toString());
		CommandDef d = rec.commands.get(0);
		assertEquals(2, d.permissionLevel);
		assertTrue(d.args.get(1).optional);
		assertEquals(5.0, d.args.get(1).max);

		TestSupport t2 = new TestSupport();
		ModContext bad = t2.run("mm2", "luacraft.commands.register('x', { args = { {'a', 'int', optional = true}, {'b', 'int'} }, run = function() end })");
		assertTrue(bad.failed());
		assertTrue(t2.logged("cannot follow an optional"), t2.logs.toString());

		TestSupport t3 = new TestSupport();
		ModContext noRun = t3.run("mm3", "luacraft.commands.register('x', {})");
		assertTrue(noRun.failed());
		assertTrue(t3.logged("run"), t3.logs.toString());
	}

	@Test
	void eventsCanCancelAndUnknownEventsAreReported() throws Exception {
		ModContext c = t.run("mm", "luacraft.events.on('block_break', function(ctx) return false end)\n"
				+ "luacraft.events.on('block_break', function(ctx) luacraft.log.info('second ran') end)");
		assertFalse(c.failed(), t.logs.toString());
		assertFalse(t.runtime.events.fire("block_break", new LuaTable()));
		assertTrue(t.logged("second ran"), "all handlers run even after one cancels");

		TestSupport t2 = new TestSupport();
		ModContext bad = t2.run("mm2", "luacraft.events.on('block_brak', function() end)");
		assertTrue(bad.failed());
		assertTrue(t2.logged("block_brak"), t2.logs.toString());
		assertTrue(t2.logged("block_break"), "lists known events");
	}

	@Test
	void callbackErrorsAreAttributedAndMuted() throws Exception {
		ModContext c = t.run("mm", "luacraft.events.on('server_tick', function(ctx)\n  error('handler broke')\nend)");
		assertFalse(c.failed());
		for (int i = 0; i < 25; i++) {
			t.runtime.events.fire("server_tick", new LuaTable());
		}
		long errors = t.logs.stream().filter(l -> l.startsWith("ERROR") && l.contains("handler broke") && l.contains("[mm]")).count();
		assertEquals(10, errors, "error output is capped per callback");
		assertTrue(t.logs.stream().anyMatch(l -> l.contains("muted")));
	}

	@Test
	void recipesProduceDataPackJson() throws Exception {
		ModContext c = t.run("mm", "luacraft.recipes.shaped('x', { pattern = {'AA','AA'}, key = { A = 'minecraft:stick' }, result = 'minecraft:oak_planks', count = 4 })\n"
				+ "luacraft.recipes.shapeless('y', { ingredients = {'minecraft:stick','minecraft:coal'}, result = 'minecraft:torch', count = 4 })\n"
				+ "luacraft.recipes.smelting('z', { input = 'minecraft:sand', result = 'minecraft:glass', experience = 0.1 })");
		assertFalse(c.failed(), t.logs.toString());
		assertEquals(3, t.runtime.content.recipes.size());
		assertEquals("minecraft:crafting_shaped", t.runtime.content.recipes.get(0).json.get("type").getAsString());
		assertEquals(4, t.runtime.content.recipes.get(0).json.getAsJsonObject("result").get("count").getAsInt());

		TestSupport t2 = new TestSupport();
		ModContext bad = t2.run("mm", "luacraft.recipes.shaped('x', { pattern = {'AB'}, key = { A = 'minecraft:stick' }, result = 'minecraft:stick' })");
		assertTrue(bad.failed());
		assertTrue(t2.logged("no entry for pattern character 'B'"), t2.logs.toString());
	}

	@Test
	void jsonHelpersRoundTrip() throws Exception {
		ModContext c = t.run("mm", "local s = luacraft.json.encode({a = 1, b = {true, 'x'}})\nlocal back = luacraft.json.decode(s)\nluacraft.log.info('rt=' .. back.a .. tostring(back.b[1]) .. back.b[2])");
		assertFalse(c.failed(), t.logs.toString());
		assertTrue(t.logged("rt=1truex"), t.logs.toString());
	}

	@Test
	void modsAreIsolatedButShareTheContentRegistry() throws Exception {
		t.run("oo", "luacraft.items.register('a', {})\nSHARED = 1");
		ModContext two = t.run("tt", "luacraft.items.register('a', {})\nluacraft.log.info('shared=' .. tostring(SHARED))");
		assertFalse(two.failed(), t.logs.toString());
		assertTrue(t.logged("shared=nil"));
		assertEquals(2, t.runtime.content.items.size());
		assertNotNull(t.runtime.content.items.get("oo:a"));
	}
}
