'use strict';
/*
 * Scripted walkthrough for screen recordings: creates a mod with the starter template, edits it, then presses
 * "Launch mod" to start the real Minecraft client. Needs a display (DISPLAY=:1) and a LuaCraft home that already has the
 * game (E2E_HOME). When the game process is up it writes <E2E_FLAG_DIR>/game-started and waits for <E2E_FLAG_DIR>/finish.
 */
const fs = require('fs');
const path = require('path');
const { chromium } = require('playwright');
const { startEditor, addCursor, tmpdir } = require('./lib');

const flagDir = process.env.E2E_FLAG_DIR || '/tmp/luacraft-demo';
fs.mkdirSync(flagDir, { recursive: true });
for (const f of ['game-started', 'finish']) {
	fs.rmSync(path.join(flagDir, f), { force: true });
}

(async () => {
	const work = tmpdir('luacraft-demo-');
	const editor = await startEditor({ home: process.env.E2E_HOME, projects: path.join(work, 'projects') });
	const browser = await chromium.launch({ headless: false, slowMo: 220, args: ['--window-position=0,0', '--window-size=1180,1130', '--no-first-run'] });
	const context = await browser.newContext({ viewport: null });
	const page = await context.newPage();
	await addCursor(page);
	page.on('dialog', (d) => d.accept());
	const wait = (ms) => page.waitForTimeout(ms);

	await page.goto(editor.url);
	await page.waitForSelector('[data-testid=create-box]');
	await wait(800);
	await page.click('[data-testid=new-name]');
	await page.keyboard.type('Ruby Realm', { delay: 60 });
	await wait(400);
	await page.click('[data-testid=create-project]');
	await page.waitForSelector('[data-testid=nav-item-ruby]');
	await wait(1200);

	await page.click('[data-testid=nav-item-ruby]');
	await wait(600);
	await page.click('[data-testid=btn-draw-texture]');
	await page.waitForSelector('[data-testid=texture-dialog]');
	await wait(700);
	await page.click('[data-testid=gen-apply]');
	await wait(1200);
	await page.click('[data-testid=gen-random]');
	await wait(900);
	await page.click('[data-testid=texture-save]');
	await wait(1000);

	await page.click('[data-testid=nav-mob-stone_golem]');
	await wait(700);
	await page.click('[data-testid=btn-quick-texture]');
	await wait(1500);
	await page.fill('fieldset[data-field=attributes] [data-field=max_health] input', '60');
	await wait(800);
	await page.selectOption('[data-testid=add-goal]', 'panic');
	await wait(1000);

	await page.click('[data-testid=tab-custom]');
	await wait(500);
	await page.click('[data-testid=custom-lua]');
	await page.keyboard.press('Control+End');
	await page.keyboard.type('\nluacraft.events.on("player_join", function(ctx)\n  ctx.player:send_message("Welcome to Ruby Realm! Built with the LuaCraft editor.")\nend)\n', { delay: 25 });
	await wait(1500);
	await page.click('[data-testid=tab-generated]');
	await wait(600);
	await page.click('[data-testid=btn-validate]');
	await wait(1800);

	await page.click('[data-testid=btn-launch]');
	await page.waitForSelector('[data-testid=tab-log].active', { timeout: 30000 });
	await page.waitForSelector('[data-testid=run-state][data-state=running]', { timeout: 15 * 60 * 1000 });
	fs.writeFileSync(path.join(flagDir, 'game-started'), String(Date.now()));
	const end = Date.now() + 20 * 60 * 1000;
	while (!fs.existsSync(path.join(flagDir, 'finish')) && Date.now() < end) {
		await wait(1000);
	}
	await page.screenshot({ path: path.join(flagDir, 'final.png') });
	await browser.close();
	editor.stop();
	process.exit(0);
})().catch((e) => {
	console.error(e);
	process.exit(1);
});
