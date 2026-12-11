'use strict';
/*
 * Browser end-to-end test of the LuaCraft editor (Playwright, Chromium).
 *
 *   ./gradlew dist
 *   cd e2e && npm install && npx playwright install chromium
 *   E2E_HOME=<luacraft home that already has Minecraft> node run.js       # full run incl. the headless-server Launch
 *   node run.js                                                          # without E2E_HOME the Launch step is skipped
 *
 * Environment: E2E_HOME (existing LuaCraft home), E2E_VIDEO_DIR (record a video), E2E_SHOTS (screenshot dir),
 * DEMO=1 (slow down and show a cursor), E2E_HEADED=1.
 */
const assert = require('assert');
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');
const { startEditor, png, addCursor, tmpdir } = require('./lib');

const DEMO = !!process.env.DEMO;
const SHOTS = process.env.E2E_SHOTS || path.join(__dirname, 'out');
fs.mkdirSync(SHOTS, { recursive: true });

const MARKER = 'EDITOR_E2E item=true block=true entity=true';
const CUSTOM_LUA = [
	'luacraft.events.on("server_started", function(ctx)',
	'  local r = luacraft.registry',
	'  log.info("EDITOR_E2E item=" .. tostring(r.has_item("e2e_mod:ruby_gem")) .. " block=" .. tostring(r.has_block("e2e_mod:gem_ore")) .. " entity=" .. tostring(r.has_entity("e2e_mod:gem_golem")))',
	'end)',
	''
].join('\n');

let page;
let passed = 0;

async function step(name, fn) {
	const t0 = Date.now();
	try {
		await fn();
		passed++;
		console.log('  ok   ' + name + ' (' + ((Date.now() - t0) / 1000).toFixed(1) + 's)');
	} catch (e) {
		console.log('  FAIL ' + name + '\n       ' + String(e && e.message || e).split('\n').join('\n       '));
		try {
			await page.screenshot({ path: path.join(SHOTS, 'failure-' + name.replace(/\W+/g, '-') + '.png') });
		} catch (ignored) { /* page may be gone */ }
		throw e;
	}
}

const pause = (ms) => (DEMO ? page.waitForTimeout(ms) : Promise.resolve());
const form = '[data-testid=form-area]';
const field = (key) => form + ' > .fields > :is(.field, fieldset)[data-field="' + key + '"]';
const generated = () => page.inputValue('[data-testid=generated-lua]');

async function waitLua(snippet, timeout) {
	const end = Date.now() + (timeout || 8000);
	let lua = '';
	while (Date.now() < end) {
		lua = await generated();
		if (lua.includes(snippet)) {
			return lua;
		}
		await page.waitForTimeout(150);
	}
	throw new Error('generated Lua never contained ' + JSON.stringify(snippet) + '\n--- last Lua ---\n' + lua);
}

async function saved() {
	await page.waitForSelector('[data-testid=save-state][data-state=saved]', { timeout: 10000 });
}

async function problemsState() {
	return page.evaluate(() => {
		const p = window.LuaCraftEditor.state.problems;
		return p ? { errors: p.errors, warnings: p.warnings, items: p.items.map((i) => i.level + ': ' + i.text) } : null;
	});
}

async function waitValidated(errors) {
	const end = Date.now() + 15000;
	let s = null;
	while (Date.now() < end) {
		s = await problemsState();
		if (s && s.errors === errors) {
			return s;
		}
		await page.waitForTimeout(200);
	}
	throw new Error('expected ' + errors + ' validation errors, state: ' + JSON.stringify(s));
}

async function shot(name) {
	await page.screenshot({ path: path.join(SHOTS, name + '.png') });
}

async function main() {
	const work = tmpdir('luacraft-e2e-');
	const ownHome = !process.env.E2E_HOME;
	const home = process.env.E2E_HOME || path.join(work, 'home');
	const editor = await startEditor({ home, projects: path.join(work, 'projects') });
	console.log('editor at ' + editor.url + ' (projects ' + editor.projects + ', home ' + home + ')');

	const browser = await chromium.launch({ headless: !process.env.E2E_HEADED, slowMo: DEMO ? 140 : 0 });
	const contextOpts = { viewport: { width: 1440, height: 900 }, acceptDownloads: true };
	if (process.env.E2E_VIDEO_DIR) {
		contextOpts.recordVideo = { dir: process.env.E2E_VIDEO_DIR, size: { width: 1440, height: 900 } };
	}
	const context = await browser.newContext(contextOpts);
	page = await context.newPage();
	if (DEMO) {
		await addCursor(page);
	}
	const consoleErrors = [];
	page.on('pageerror', (e) => consoleErrors.push('pageerror: ' + e.message));
	page.on('console', (m) => {
		if (m.type() === 'error') {
			consoleErrors.push(m.text());
		}
	});
	page.on('dialog', (d) => d.accept());

	try {
		await step('create a project from the home screen', async () => {
			await page.goto(editor.url);
			await page.waitForSelector('[data-testid=create-box]');
			await pause(600);
			await shot('01-home');
			await page.fill('[data-testid=new-name]', 'E2E Mod');
			assert.strictEqual(await page.inputValue('[data-testid=new-id]'), 'e2e_mod');
			await page.selectOption('[data-testid=new-template]', 'empty');
			await page.click('[data-testid=create-project]');
			await page.waitForSelector('[data-testid=project-title]');
			assert.strictEqual(await page.textContent('[data-testid=project-title]'), 'E2E Mod');
			assert.ok(page.url().endsWith('#/p/e2e_mod'));
		});

		await step('item form: properties, food, tooltip, code and a generated texture', async () => {
			await page.click('[data-testid=add-item]');
			await page.fill(field('id') + ' input', 'ruby_gem');
			await page.fill(field('name') + ' input', 'Ruby Gem');
			await page.selectOption(field('rarity') + ' select', 'epic');
			await page.fill(field('tooltip') + ' textarea', 'Shiny\nPrecious');
			await page.check('[data-testid=toggle-food]');
			await page.fill('fieldset[data-field=food] [data-field=nutrition] input', '6');
			await page.check(field('glint') + ' input');
			await page.fill('[data-testid=code-on_use]', "ctx.player:send_message('Hello from the editor')");
			await pause(500);
			await page.click('[data-testid=btn-quick-texture]');
			await page.waitForSelector('[data-testid=nav-item-ruby_gem] img.thumb', { timeout: 10000 });
			const lua = await waitLua('rarity = "epic"');
			assert.ok(lua.includes('luacraft.items.register("ruby_gem", {'), lua);
			assert.ok(lua.includes('name = "Ruby Gem"'), lua);
			assert.ok(lua.includes('food = { nutrition = 6 }'), lua);
			assert.ok(lua.includes('glint = true'), lua);
			assert.ok(lua.includes('tooltip = { "Shiny", "Precious" }'), lua);
			assert.ok(lua.includes("on_use = function(ctx)\n    ctx.player:send_message('Hello from the editor')\n  end,"), lua);
			await shot('02-item');
		});

		await step('pixel editor: generate, draw a pixel, save as the block texture', async () => {
			await page.click('[data-testid=add-block]');
			await page.fill(field('id') + ' input', 'gem_ore');
			await page.fill(field('name') + ' input', 'Gem Ore');
			await page.click('[data-testid=btn-draw-texture]');
			await page.waitForSelector('[data-testid=texture-dialog]');
			await page.selectOption('[data-testid=gen-preset]', 'ore');
			await page.fill('[data-testid=gen-base]', '#d6293a');
			await page.click('[data-testid=gen-apply]');
			const box = await page.locator('[data-testid=pixel-canvas]').boundingBox();
			await page.click('[data-testid=tool-pencil]');
			await page.mouse.click(box.x + box.width / 32, box.y + box.height / 32);
			await pause(700);
			await shot('03-pixel-editor');
			assert.strictEqual(await page.inputValue('[data-testid=texture-name]'), 'gem_ore');
			await page.click('[data-testid=texture-save]');
			await page.waitForSelector('[data-testid=nav-block-gem_ore] img.thumb, [data-testid=nav-block-gem_ore] img', { timeout: 10000 });
		});

		await step('block form: uploaded PNG per face, drops, mining rules', async () => {
			await page.check(field('requires_tool') + ' input');
			await page.fill(field('hardness') + ' input', '4');
			await page.selectOption(field('tool') + ' select', 'pickaxe');
			await page.selectOption(field('tool_tier') + ' select', 'iron');
			await page.check('[data-testid=toggle-textures]');
			const top = png(16, 16, (x, y) => [40, 200 - y * 5, 80, 255]);
			await page.setInputFiles('[data-testid=upload-top]', { name: 'top.png', mimeType: 'image/png', buffer: top });
			await page.waitForSelector('fieldset[data-field=textures] [data-field=top] .thumb:not(.missing)', { timeout: 10000 });
			await page.setInputFiles('[data-testid=upload-side]', { name: 'side.png', mimeType: 'image/png', buffer: png(16, 16, (x, y) => [90, 90 + x * 6, 90, 255]) });
			await page.waitForSelector('fieldset[data-field=textures] [data-field=side] .thumb:not(.missing)', { timeout: 10000 });
			await page.selectOption('[data-key=drops-mode]', 'custom');
			await page.click('[data-testid=add-drops]');
			await page.fill('.list-row input.itemref', 'e2e_mod:ruby_gem');
			const lua = await waitLua('drops = {');
			assert.ok(lua.includes('luacraft.blocks.register("gem_ore", {'), lua);
			assert.ok(lua.includes('textures = { top = "block/gem_ore_top", side = "block/gem_ore_side" }'), lua);
			assert.ok(lua.includes('{ item = "e2e_mod:ruby_gem" }'), lua);
			assert.ok(lua.includes('requires_tool = true') && lua.includes('tool = "pickaxe"') && lua.includes('tool_tier = "iron"'), lua);
			assert.ok(!lua.includes('texture = "block/gem_ore"'), 'the single texture must not be emitted together with face textures\n' + lua);
		});

		await step('mob form: attributes, AI goals, targets, loot, spawn egg, event code', async () => {
			await page.click('[data-testid=add-mob]');
			await page.fill(field('id') + ' input', 'gem_golem');
			await page.fill(field('name') + ' input', 'Gem Golem');
			await page.fill('fieldset[data-field=attributes] [data-field=max_health] input', '45');
			await page.fill('fieldset[data-field=attributes] [data-field=attack_damage] input', '7');
			await page.selectOption('[data-testid=add-goal]', 'melee_attack');
			await page.fill('[data-testid=list-goals] .list-row:last-child input[type=number]', '1.3');
			await page.selectOption('[data-testid=add-target]', 'nearest');
			await page.fill('[data-testid=list-targets] .list-row:last-child input[type=text]', 'player');
			await page.click('[data-testid=add-drops]');
			await page.fill('.list-row input.itemref', 'minecraft:diamond');
			await page.check('[data-testid=toggle-spawn_egg]');
			await page.fill('[data-testid=code-on_death]', "log.info('golem died')");
			await page.click('[data-testid=btn-quick-texture]');
			await page.waitForSelector('[data-testid=nav-mob-gem_golem] img.thumb', { timeout: 10000 });
			const lua = await waitLua('spawn_egg');
			assert.ok(lua.includes('luacraft.entities.register("gem_golem", {'), lua);
			assert.ok(lua.includes('attributes = { max_health = 45, attack_damage = 7 }'), lua);
			assert.ok(lua.includes('{ "melee_attack", speed = 1.3 }'), lua);
			assert.ok(lua.includes('{ "nearest", target = "player" }'), lua);
			assert.ok(lua.includes('{ item = "minecraft:diamond" }'), lua);
			assert.ok(lua.includes("on_death = function(ctx)\n    log.info('golem died')\n  end,"), lua);
			await shot('04-mob');
		});

		await step('recipe form: 3x3 pattern builds the key table', async () => {
			await page.click('[data-testid=add-recipe]');
			await page.fill(field('id') + ' input', 'gem_block_recipe');
			for (let r = 0; r < 3; r++) {
				for (let c = 0; c < 3; c++) {
					await page.fill('[data-cell="' + r + ',' + c + '"]', r === 1 && c !== 1 ? '' : 'G');
				}
			}
			const keyInput = form + ' [data-field=key] input.itemref';
			await page.waitForSelector(keyInput);
			await page.fill(keyInput, 'e2e_mod:ruby_gem');
			await page.fill(field('result') + ' input', 'e2e_mod:gem_ore');
			const lua = await waitLua('luacraft.recipes.shaped("gem_block_recipe"');
			assert.ok(lua.includes('pattern = { "GGG", " G ", "GGG" }'), lua);
			assert.ok(lua.includes('key = { ["G"] = "e2e_mod:ruby_gem" }'), lua);
			assert.ok(lua.includes('result = "e2e_mod:gem_ore"'), lua);
		});

		await step('validate with luacraft validate: no errors, textures found', async () => {
			await page.click('[data-testid=btn-validate]');
			const s = await waitValidated(0);
			assert.ok(!s.items.some((i) => /placeholder/.test(i) && /ruby_gem|gem_ore|gem_golem/.test(i)), 'textures were uploaded, so no placeholder warnings expected: ' + s.items.join('\n'));
		});

		await step('hand-written Lua: an error is reported with file and line and links to the editor', async () => {
			await page.click('[data-testid=tab-custom]');
			await page.fill('[data-testid=custom-lua]', 'local x = 1\nluacraft.items.register("Bad Id!", {})\n');
			const s = await waitValidated(1);
			assert.ok(s.items.some((i) => i.includes('custom.lua:2')), s.items.join('\n'));
			await page.click('[data-testid=tab-problems]');
			await page.waitForSelector('li.problem.error');
			assert.ok((await page.textContent('li.problem.error .where')).includes('custom.lua:2'));
			await shot('05-problems');
			await page.click('li.problem.error');
			await page.waitForSelector('[data-testid=tab-custom].active');
			await page.fill('[data-testid=custom-lua]', CUSTOM_LUA);
			await waitValidated(0);
			await saved();
		});

		await step('projects persist as ordinary mod folders and survive a reload', async () => {
			const dir = path.join(editor.projects, 'e2e_mod');
			for (const f of ['mod.json', 'luacraft-project.json', 'scripts/generated.lua', 'scripts/custom.lua', 'assets/e2e_mod/textures/item/ruby_gem.png', 'assets/e2e_mod/textures/block/gem_ore_top.png']) {
				assert.ok(fs.existsSync(path.join(dir, f)), 'missing ' + f);
			}
			assert.strictEqual(fs.readFileSync(path.join(dir, 'scripts/custom.lua'), 'utf8'), CUSTOM_LUA);
			await page.reload();
			await page.waitForSelector('[data-testid=nav-mob-gem_golem]');
			await page.click('[data-testid=nav-item-ruby_gem]');
			assert.strictEqual(await page.inputValue(field('name') + ' input'), 'Ruby Gem');
			assert.ok((await generated()).includes('luacraft.entities.register("gem_golem"'));
		});

		await step('export the mod zip and the generated resource pack', async () => {
			await page.click('[data-testid=btn-export]');
			const [dl] = await Promise.all([page.waitForEvent('download'), page.click('[data-testid=export-mod]')]);
			assert.strictEqual(dl.suggestedFilename(), 'e2e_mod.zip');
			const file = path.join(SHOTS, 'e2e_mod.zip');
			await dl.saveAs(file);
			const head = fs.readFileSync(file).subarray(0, 2).toString();
			assert.strictEqual(head, 'PK');
			await page.click('[data-testid=btn-export]');
			const [dl2] = await Promise.all([page.waitForEvent('download'), page.click('[data-testid=export-pack]')]);
			assert.strictEqual(dl2.suggestedFilename(), 'e2e_mod-resourcepack.zip');
		});

		await step('Launch is blocked while the mod has errors', async () => {
			await page.click('[data-testid=tab-custom]');
			await page.fill('[data-testid=custom-lua]', 'error("boom")');
			await saved();
			await page.click('[data-testid=btn-launch]');
			await page.waitForSelector('[data-testid=tab-problems].active, [data-testid=setup-dialog]', { timeout: 20000 });
			if (await page.isVisible('[data-testid=setup-dialog]')) {
				await page.keyboard.press('Escape');
			}
			await waitValidated(1);
			await page.click('[data-testid=tab-custom]');
			await page.fill('[data-testid=custom-lua]', CUSTOM_LUA);
			await waitValidated(0);
			await saved();
		});

		if (!ownHome) {
			await step('Launch mod: one click starts the headless server with the mod and streams the log', async () => {
				await page.click('[data-testid=btn-launch-options]');
				await page.selectOption('[data-testid=opt-side]', 'server');
				await page.check('[data-testid=opt-eula]');
				await page.check('[data-testid=opt-smoke]');
				await page.fill('[data-testid=opt-expect]', MARKER);
				await page.click('[data-testid=opt-save]');
				await pause(500);
				await page.click('[data-testid=btn-launch]');
				await page.waitForSelector('[data-testid=tab-log].active', { timeout: 30000 });
				await page.waitForSelector('[data-testid=run-state][data-state=done], [data-testid=run-state][data-state=failed]', { timeout: 12 * 60 * 1000 });
				const state = await page.getAttribute('[data-testid=run-state]', 'data-state');
				const log = await page.textContent('[data-testid=log]');
				await shot('06-launch-log');
				assert.strictEqual(state, 'done', 'launch failed. Log:\n' + log.slice(-3000));
				assert.ok(log.includes(MARKER), 'the mod did not register its content on the server:\n' + log.slice(-3000));
				assert.ok(/Smoke test PASSED/.test(log), log.slice(-2000));
				assert.ok(/Done \(/.test(log), 'server never reported it was ready');
			});
		} else {
			console.log('  skip Launch mod on the headless server (set E2E_HOME to a LuaCraft home with Minecraft downloaded to run it)');
		}

		if (ownHome) {
			await step('Launch on a fresh home offers the one-click setup and can be stopped', async () => {
				await page.click('[data-testid=btn-launch]');
				await page.waitForSelector('[data-testid=setup-dialog]', { timeout: 30000 });
				const text = await page.textContent('[data-testid=setup-dialog]');
				assert.ok(/not downloaded yet|not found/.test(text), text);
				await shot('07-setup-needed');
				await page.click('[data-testid=btn-setup-run]');
				await page.waitForSelector('[data-testid=run-state][data-state]', { timeout: 30000 });
				await page.waitForFunction(() => /Setting up|Downloading|Preparing|\//.test(document.querySelector('[data-testid=run-state]').textContent), null, { timeout: 60000 });
				await shot('08-setup-running');
				await page.click('[data-testid=btn-stop]');
				await page.waitForSelector('[data-testid=run-state][data-state=stopped]', { timeout: 30000 });
			});
		}

		assert.deepStrictEqual(consoleErrors.filter((e) => !/Failed to load resource.*(404|422)/.test(e)), [], 'browser console errors');
		console.log('\nAll ' + passed + ' steps passed.');
	} finally {
		await context.close();
		await browser.close();
		editor.stop();
	}
}

main().then(() => process.exit(0), (e) => {
	console.error('\nFAILED: ' + (e && e.stack || e));
	process.exit(1);
});
