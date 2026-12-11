/* LuaCraft Mod Creator: project list, schema-driven forms, live Lua view, validation and the Launch button.
 * No build step and no dependencies; everything the server needs to know about the Lua API lives in /api/schema. */
(function () {
	'use strict';

	var TOKEN = document.querySelector('meta[name=luacraft-token]').content;
	var APP = document.getElementById('app');
	var SECTION_LISTS = { item: 'items', block: 'blocks', mob: 'mobs', recipe: 'recipes' };
	var SECTION_ORDER = ['item', 'block', 'mob', 'recipe'];
	var MC_ITEMS = ['stick', 'diamond', 'iron_ingot', 'gold_ingot', 'copper_ingot', 'netherite_ingot', 'emerald', 'coal', 'charcoal', 'redstone', 'lapis_lazuli', 'quartz', 'string', 'leather', 'feather', 'bone', 'gunpowder', 'blaze_rod', 'ender_pearl', 'flint', 'clay_ball', 'brick', 'slime_ball', 'rotten_flesh', 'apple', 'bread', 'cooked_beef', 'carrot', 'stone', 'cobblestone', 'dirt', 'sand', 'gravel', 'glass', 'oak_log', 'oak_planks', 'iron_block', 'gold_block', 'diamond_block', 'obsidian', 'torch', 'iron_ore', 'diamond_ore', 'iron_sword', 'iron_pickaxe', 'diamond_sword', 'diamond_pickaxe', 'arrow', 'bow'].map(function (n) {
		return 'minecraft:' + n;
	});
	var MC_ENTITIES = ['player', 'minecraft:zombie', 'minecraft:skeleton', 'minecraft:creeper', 'minecraft:spider', 'minecraft:villager', 'minecraft:pig', 'minecraft:cow', 'minecraft:sheep', 'minecraft:chicken', 'minecraft:wolf', 'minecraft:iron_golem'];
	var GOAL_DEFAULTS = {
		melee_attack: { speed: 1.0 }, wander: { speed: 1.0 }, look_at_player: { distance: 8 }, panic: { speed: 1.25 }, leap_at_target: { strength: 0.4 },
		flee_sun: { speed: 1.0 }, avoid: { target: 'player', distance: 8, speed: 1.0 }, nearest: { target: 'player' }
	};
	var MOD_FIELDS = [
		{ key: 'name', label: 'Mod name', type: 'string' },
		{ key: 'version', label: 'Version', type: 'string', default: '0.1.0', help: 'For example 1.0.0' },
		{ key: 'description', label: 'Description', type: 'string' },
		{ key: 'authors', label: 'Authors', type: 'strings' },
		{ key: 'license', label: 'License', type: 'string', help: 'For example MIT' },
		{ key: 'homepage', label: 'Homepage', type: 'string' }
	];

	var S = {
		schema: null, status: null, projects: [], p: null, sel: { section: 'mod' }, saveState: 'saved', problems: null,
		tab: 'generated', run: null, texVer: 1, validating: false, setupRun: null,
		launchOpts: Object.assign({ side: 'client', username: 'Player', memory: '', eula: false, smoke: false, commands: '', expect: '' }, loadOpts())
	};
	var W = null;

	// ---- tiny DOM helpers -----------------------------------------------------------------------------------

	function h(tag, attrs, children) {
		var e = document.createElement(tag);
		Object.keys(attrs || {}).forEach(function (k) {
			var v = attrs[k];
			if (v === undefined || v === null || v === false) {
				return;
			}
			if (k === 'text') {
				e.textContent = v;
			} else if (k === 'class') {
				e.className = v;
			} else if (k === 'value') {
				e.value = v;
			} else if (k === 'checked') {
				e.checked = !!v;
			} else if (k.indexOf('on') === 0) {
				e.addEventListener(k.slice(2), v);
			} else {
				e.setAttribute(k, v === true ? '' : v);
			}
		});
		(children || []).forEach(function (c) {
			if (c != null) {
				e.appendChild(typeof c === 'string' ? document.createTextNode(c) : c);
			}
		});
		return e;
	}

	function btn(text, cls, onclick, attrs) {
		return h('button', Object.assign({ type: 'button', class: 'btn ' + (cls || ''), text: text, onclick: onclick }, attrs || {}));
	}

	function clear(node) {
		while (node.firstChild) {
			node.removeChild(node.firstChild);
		}
		return node;
	}

	function toast(msg, kind) {
		var t = h('div', { class: 'toast ' + (kind || ''), text: msg, role: 'status' });
		document.getElementById('toasts').appendChild(t);
		setTimeout(function () {
			t.remove();
		}, kind === 'err' ? 8000 : 3500);
	}

	function loadOpts() {
		try {
			return JSON.parse(localStorage.getItem('luacraft.launch') || '{}');
		} catch (e) {
			return {};
		}
	}

	function saveOpts() {
		try {
			localStorage.setItem('luacraft.launch', JSON.stringify(S.launchOpts));
		} catch (e) {
			// storage may be disabled
		}
	}

	function modal(opts) {
		var root = document.getElementById('modal-root');
		var back = h('div', { class: 'modal-backdrop', 'data-testid': opts.testid || 'modal' });
		var body = h('div', { class: 'modal-body' });
		var foot = h('div', { class: 'modal-foot' });
		var dlg = h('div', { class: 'modal', role: 'dialog', 'aria-modal': 'true', 'aria-label': opts.title }, [
			h('div', { class: 'modal-head' }, [h('h3', { text: opts.title }), h('button', { type: 'button', class: 'btn icon', 'aria-label': 'Close', text: 'x', onclick: close })]),
			body, foot
		]);
		back.appendChild(dlg);
		function close() {
			document.removeEventListener('keydown', onKey);
			back.remove();
			if (opts.onClose) {
				opts.onClose();
			}
		}
		function onKey(e) {
			if (e.key === 'Escape') {
				close();
			}
		}
		document.addEventListener('keydown', onKey);
		(opts.buttons || []).forEach(function (b) {
			foot.appendChild(btn(b.label, (b.primary ? 'primary ' : '') + (b.danger ? 'danger' : ''), function () {
				var r = b.onclick ? b.onclick(close, dlg) : undefined;
				if (r !== false && !b.keepOpen) {
					close();
				}
			}, b.testid ? { 'data-testid': b.testid } : {}));
		});
		root.appendChild(back);
		if (opts.render) {
			opts.render(body, dlg, close);
		}
		return { close: close, body: body, foot: foot, dlg: dlg };
	}

	function confirmDialog(title, text, okLabel, onOk) {
		modal({
			title: title, testid: 'confirm-dialog', render: function (b) {
				b.appendChild(h('p', { text: text }));
			},
			buttons: [{ label: 'Cancel' }, { label: okLabel, danger: true, primary: false, testid: 'confirm-ok', onclick: function () {
				onOk();
			} }]
		});
	}

	// ---- API ------------------------------------------------------------------------------------------------

	async function api(method, path, body, opts) {
		var init = { method: method, headers: { 'X-LuaCraft-Token': TOKEN } };
		if (body !== undefined && body !== null) {
			if (body instanceof Blob || body instanceof ArrayBuffer || typeof body === 'string') {
				init.body = body;
				if (opts && opts.contentType) {
					init.headers['Content-Type'] = opts.contentType;
				}
			} else {
				init.body = JSON.stringify(body);
				init.headers['Content-Type'] = 'application/json';
			}
		}
		var res = await fetch(path, init);
		var text = await res.text();
		var data = null;
		if (text) {
			try {
				data = JSON.parse(text);
			} catch (e) {
				data = text;
			}
		}
		if (!res.ok) {
			var err = new Error(data && data.error ? data.error : (typeof data === 'string' ? data : 'HTTP ' + res.status));
			err.status = res.status;
			err.data = data;
			throw err;
		}
		return data;
	}

	function pUrl(suffix) {
		return '/api/projects/' + encodeURIComponent(S.p.id) + (suffix || '');
	}

	function texUrl(kind, name) {
		return pUrl('/textures/' + kind + '/' + encodeURIComponent(name) + '.png') + '?token=' + TOKEN + '&v=' + S.texVer;
	}

	function textureExists(kind, name) {
		return !!(S.p && name && S.p.textures.some(function (t) {
			return t.kind === kind && t.name === name;
		}));
	}

	// ---- project list ---------------------------------------------------------------------------------------

	async function showHome() {
		leaveProject();
		clear(APP);
		var inner = h('div', { class: 'home-inner' });
		APP.appendChild(h('div', { class: 'topbar' }, [brand(), h('div', { class: 'grow' }), statusPill()]));
		APP.appendChild(h('div', { class: 'home' }, [inner]));
		inner.appendChild(h('h1', { text: 'Your mods' }));
		inner.appendChild(h('p', { class: 'muted', text: 'Create items, blocks and mobs with forms. The editor writes ordinary LuaCraft mod folders and runs the real game for you.' }));
		var list = h('div', { 'data-testid': 'project-list' });
		inner.appendChild(list);
		try {
			S.projects = await api('GET', '/api/projects');
		} catch (e) {
			list.appendChild(h('div', { class: 'banner err', text: 'Could not load projects: ' + e.message }));
			S.projects = [];
		}
		renderProjectCards(list);
		inner.appendChild(createBox());
		if (S.status) {
			inner.appendChild(h('p', { class: 'muted small', text: 'Projects are stored in ' + S.status.projectsDir }));
		}
	}

	function brand() {
		return h('button', { type: 'button', class: 'brand', 'aria-label': 'All projects', onclick: function () {
			location.hash = '#/';
		} }, [h('img', { src: 'favicon.svg', alt: '' }), h('span', {}, ['Lua', h('em', { text: 'Craft' }), ' Mod Creator'])]);
	}

	function renderProjectCards(list) {
		clear(list);
		if (!S.projects.length) {
			list.appendChild(h('div', { class: 'empty', text: 'No mods yet. Create your first one below.' }));
			return;
		}
		var cards = h('div', { class: 'cards' });
		S.projects.forEach(function (p) {
			var card = h('div', { class: 'card', 'data-testid': 'project-card', 'data-id': p.id }, [
				h('h3', {}, [h('span', { text: p.name || p.id }), h('span', { class: 'muted mono small', text: p.id })]),
				p.error ? h('div', { class: 'error-text', text: p.error }) : h('div', { class: 'counts' }, [
					h('span', { text: (p.items || 0) + ' items' }), h('span', { text: (p.blocks || 0) + ' blocks' }), h('span', { text: (p.mobs || 0) + ' mobs' }), h('span', { text: 'v' + (p.version || '') })
				]),
				h('div', { class: 'actions' }, [
					p.error ? null : btn('Open', 'primary', function () {
						location.hash = '#/p/' + p.id;
					}, { 'data-testid': 'open-project' }),
					btn('Delete', 'danger', function () {
						confirmDialog('Delete ' + p.id + '?', 'This permanently deletes the folder ' + p.path + ' including textures and your custom Lua.', 'Delete mod', async function () {
							try {
								await api('DELETE', '/api/projects/' + encodeURIComponent(p.id));
								S.projects = S.projects.filter(function (x) {
									return x.id !== p.id;
								});
								renderProjectCards(list);
							} catch (e) {
								toast(e.message, 'err');
							}
						});
					})
				])
			]);
			cards.appendChild(card);
		});
		list.appendChild(cards);
	}

	function slug(s) {
		return s.toLowerCase().replace(/[^a-z0-9]+/g, '_').replace(/^_+|_+$/g, '').replace(/^[^a-z]+/, '');
	}

	function createBox() {
		var name = h('input', { type: 'text', placeholder: 'My Awesome Mod', 'data-testid': 'new-name', maxlength: '60' });
		var id = h('input', { type: 'text', placeholder: 'my_awesome_mod', 'data-testid': 'new-id', maxlength: '64' });
		var tpl = h('select', { 'data-testid': 'new-template' }, [
			h('option', { value: 'starter', text: 'Starter: ruby, ore block, mob, recipe' }), h('option', { value: 'empty', text: 'Empty' })
		]);
		var err = h('div', { class: 'error-text span2', role: 'alert' });
		var idTouched = false;
		id.addEventListener('input', function () {
			idTouched = true;
		});
		name.addEventListener('input', function () {
			if (!idTouched) {
				id.value = slug(name.value);
			}
		});
		async function create() {
			err.textContent = '';
			try {
				var created = await api('POST', '/api/projects', { id: id.value.trim(), name: name.value.trim(), template: tpl.value });
				location.hash = '#/p/' + created.id;
			} catch (e) {
				err.textContent = e.message;
			}
		}
		[name, id].forEach(function (i) {
			i.addEventListener('keydown', function (e) {
				if (e.key === 'Enter') {
					create();
				}
			});
		});
		return h('div', { class: 'create-box', 'data-testid': 'create-box' }, [
			h('label', {}, ['Mod name', name]), h('label', {}, ['Mod id (folder name)', id]), h('label', {}, ['Start with', tpl]),
			h('div', {}, [btn('Create mod', 'primary', create, { 'data-testid': 'create-project' })]), err
		]);
	}

	// ---- status pill ----------------------------------------------------------------------------------------

	function sideReady(side) {
		return S.status && S.status.ready && S.status.ready[side];
	}

	function statusPill() {
		var pill = h('button', { type: 'button', class: 'pill', 'data-testid': 'status-pill', onclick: function () {
			openSetupDialog(false);
		} });
		function fill() {
			var st = S.status;
			pill.className = 'pill';
			clear(pill);
			if (!st) {
				pill.appendChild(h('span', { class: 'dot' }));
				pill.appendChild(document.createTextNode('Checking Java and game...'));
				return;
			}
			var ready = st.ready.client;
			pill.classList.add(ready ? 'ok' : 'bad');
			pill.appendChild(h('span', { class: 'dot' }));
			pill.appendChild(document.createTextNode(ready ? 'Ready to launch' : (st.java.ok ? 'Game download needed' : 'Java 21 needed')));
			pill.title = 'Java: ' + (st.java.ok ? st.java.runtimes[0].executable || st.java.runtimes[0].path : 'not found') + '\nMinecraft ' + st.minecraft;
		}
		fill();
		pill.refresh = fill;
		statusPills.push(pill);
		return pill;
	}
	var statusPills = [];

	async function refreshStatus(force) {
		try {
			S.status = await api('GET', '/api/status' + (force ? '?refresh=1' : ''));
		} catch (e) {
			S.status = null;
		}
		statusPills = statusPills.filter(function (p) {
			return document.body.contains(p);
		});
		statusPills.forEach(function (p) {
			p.refresh();
		});
		return S.status;
	}

	// ---- workspace ------------------------------------------------------------------------------------------

	function leaveProject() {
		if (S.run && S.run.follow) {
			S.run.follow.close();
		}
		clearTimeout(saveTimer);
		clearTimeout(validateTimer);
		S.p = null;
		W = null;
	}

	async function openProject(id) {
		leaveProject();
		clear(APP).appendChild(h('div', { class: 'home' }, [h('p', { class: 'muted', text: 'Opening ' + id + '...' })]));
		try {
			S.p = await api('GET', '/api/projects/' + encodeURIComponent(id));
		} catch (e) {
			toast(e.message, 'err');
			location.hash = '#/';
			return;
		}
		S.sel = { section: 'mod' };
		S.problems = null;
		S.saveState = 'saved';
		S.tab = 'generated';
		buildWorkspace();
		validateSoon(50);
	}

	function buildWorkspace() {
		clear(APP);
		W = {};
		W.topbar = h('div', { class: 'topbar' });
		W.banner = h('div', { class: 'banner hidden', 'data-testid': 'banner' });
		W.nav = h('nav', { class: 'nav', 'aria-label': 'Mod contents' });
		W.center = h('main', { class: 'center', 'data-testid': 'form-area' });
		W.splitter = h('div', { class: 'splitter', role: 'separator', 'aria-orientation': 'vertical', title: 'Drag to resize' });
		W.code = h('section', { class: 'code-panel', 'aria-label': 'Lua code' });
		W.work = h('div', { class: 'workspace' }, [W.nav, W.center, W.splitter, W.code]);
		APP.appendChild(W.topbar);
		APP.appendChild(W.banner);
		APP.appendChild(W.work);
		buildCodePanel();
		var saved = parseFloat(localStorage.getItem('luacraft.codeWidth') || '');
		if (saved > 20 && saved < 80) {
			W.work.style.setProperty('--code-w', saved + '%');
		}
		W.splitter.addEventListener('pointerdown', function (e) {
			e.preventDefault();
			W.splitter.setPointerCapture(e.pointerId);
			function move(ev) {
				var r = W.work.getBoundingClientRect();
				var pct = Math.max(25, Math.min(75, (r.right - ev.clientX) / r.width * 100));
				W.work.style.setProperty('--code-w', pct + '%');
				localStorage.setItem('luacraft.codeWidth', String(pct));
			}
			function up() {
				W.splitter.removeEventListener('pointermove', move);
				W.splitter.removeEventListener('pointerup', up);
			}
			W.splitter.addEventListener('pointermove', move);
			W.splitter.addEventListener('pointerup', up);
		});
		renderTopbar();
		renderNav();
		renderForm();
		refreshGenerated();
		renderProblems();
		if (S.run && S.run.status === 'running') {
			updateBanner();
		}
	}

	function renderTopbar() {
		var t = clear(W.topbar);
		var title = h('div', { class: 'project-title', 'data-testid': 'project-title', text: S.p.model.mod.name || S.p.id });
		W.saveState = h('span', { class: 'save-state', 'data-testid': 'save-state' });
		t.appendChild(brand());
		t.appendChild(h('span', { class: 'muted', text: '/' }));
		t.appendChild(title);
		t.appendChild(W.saveState);
		t.appendChild(h('div', { class: 'grow' }));
		t.appendChild(statusPill());
		t.appendChild(btn('Validate', '', function () {
			validateNow(true);
		}, { 'data-testid': 'btn-validate', title: 'Runs luacraft validate on the mod' }));
		t.appendChild(exportMenu());
		var running = S.run && S.run.kind === 'launch' && S.run.status === 'running';
		W.launchBtn = btn(running ? 'Stop game' : 'Launch mod', 'primary launch-btn' + (running ? ' stop' : ''), launchClicked, { 'data-testid': 'btn-launch', title: 'Validate, then start Minecraft with this mod' });
		W.launchBtn.prepend(document.createTextNode(running ? '\u25A0 ' : '\u25B6 '));
		var gear = btn('\u25BE', '', function () {
			openLaunchOptions();
		}, { 'data-testid': 'btn-launch-options', 'aria-label': 'Launch options', title: 'Launch options (client or server, username, memory)' });
		t.appendChild(h('div', { class: 'split' }, [W.launchBtn, gear]));
		updateSaveState();
	}

	function updateSaveState() {
		if (!W || !W.saveState) {
			return;
		}
		var m = { saved: 'All changes saved', dirty: 'Unsaved changes...', saving: 'Saving...', error: 'Save failed' };
		W.saveState.textContent = m[S.saveState];
		W.saveState.className = 'save-state' + (S.saveState === 'saved' ? '' : ' dirty');
		W.saveState.setAttribute('data-state', S.saveState);
	}

	function exportMenu() {
		var wrap = h('div', { class: 'menu-wrap' });
		var button = btn('Export \u25BE', '', function (e) {
			e.stopPropagation();
			var open = wrap.querySelector('.menu');
			if (open) {
				open.remove();
				return;
			}
			var m = h('div', { class: 'menu', role: 'menu' }, [
				h('a', { href: pUrl('/export/mod.zip') + '?token=' + TOKEN, download: S.p.id + '.zip', text: 'Mod (.zip) for your luamods folder', 'data-testid': 'export-mod' }),
				h('a', { href: pUrl('/export/pack.zip') + '?token=' + TOKEN, download: S.p.id + '-resourcepack.zip', text: 'Generated resource/data pack (.zip)', 'data-testid': 'export-pack' }),
				h('div', { class: 'sep' }),
				h('button', { type: 'button', text: 'Open project folder', onclick: async function () {
					try {
						var r = await api('POST', pUrl('/reveal'));
						toast(r.opened ? 'Opened the project folder' : 'Project folder: ' + S.p.path);
					} catch (err) {
						toast(err.message, 'err');
					}
				} }),
				h('button', { type: 'button', text: 'Copy folder path', onclick: function () {
					if (navigator.clipboard) {
						navigator.clipboard.writeText(S.p.path).then(function () {
							toast('Copied ' + S.p.path);
						});
					}
				} })
			]);
			wrap.appendChild(m);
			setTimeout(function () {
				document.addEventListener('click', function close() {
					m.remove();
					document.removeEventListener('click', close);
				});
			}, 0);
		}, { 'data-testid': 'btn-export' });
		wrap.appendChild(button);
		return wrap;
	}

	// ---- nav ------------------------------------------------------------------------------------------------

	function entries(section) {
		return S.p.model[SECTION_LISTS[section]];
	}

	function currentEntry() {
		return S.sel.section === 'mod' ? null : entries(S.sel.section)[S.sel.index];
	}

	function problemKeys() {
		var keys = {};
		if (S.problems) {
			S.problems.items.forEach(function (p) {
				if (p.entry) {
					var k = p.entry.kind + ':' + p.entry.id;
					keys[k] = Math.max(keys[k] || 0, p.level === 'error' ? 2 : 1);
				}
			});
		}
		return keys;
	}

	function renderNav() {
		var nav = clear(W.nav);
		var pk = problemKeys();
		nav.appendChild(navItem('Mod details', null, S.sel.section === 'mod', function () {
			select({ section: 'mod' });
		}, 'nav-mod'));
		SECTION_ORDER.forEach(function (sec) {
			var def = S.schema.sections[sec];
			nav.appendChild(h('h4', {}, [h('span', { text: def.plural }), btn('+ New', 'small', function () {
				addEntry(sec);
			}, { 'data-testid': 'add-' + sec, 'aria-label': 'New ' + def.label.toLowerCase() })]));
			entries(sec).forEach(function (e, i) {
				var active = S.sel.section === sec && S.sel.index === i;
				var kind = def.kind;
				var thumb = null;
				if (kind && e.id) {
					var tex = e.texture || e.id;
					if (textureExists(kind, tex)) {
						thumb = h('img', { class: 'thumb', src: texUrl(kind, tex), alt: '' });
					}
				}
				var mark = pk[sec + ':' + e.id];
				nav.appendChild(navItem(e.name || e.id || '(no id)', thumb, active, function () {
					select({ section: sec, index: i });
				}, 'nav-' + sec + '-' + (e.id || i), mark));
			});
		});
		nav.appendChild(h('h4', {}, [h('span', { text: 'Code' })]));
		nav.appendChild(navItem('custom.lua (your code)', null, false, function () {
			setTab('custom');
			W.customEditor.focus();
		}, 'nav-custom'));
	}

	function navItem(label, thumb, active, onclick, testid, mark) {
		return h('button', { type: 'button', class: 'nav-item' + (active ? ' active' : ''), onclick: onclick, 'data-testid': testid, 'aria-current': active ? 'true' : null }, [
			thumb, h('span', { class: 'label', text: label }),
			mark === 2 ? h('span', { class: 'bad', title: 'Has errors', text: '!' }) : mark === 1 ? h('span', { class: 'warnmark', title: 'Has warnings', text: '\u25B2' }) : null
		]);
	}

	function select(sel) {
		S.sel = sel;
		renderNav();
		renderForm();
		highlightSelection(true);
	}

	function uniqueId(section, base) {
		var used = {};
		['items', 'blocks', 'mobs', 'recipes'].forEach(function (l) {
			S.p.model[l].forEach(function (e) {
				used[e.id] = true;
			});
		});
		var n = 1;
		var id = base;
		while (used[id]) {
			n++;
			id = base + '_' + n;
		}
		return id;
	}

	function addEntry(section) {
		var base = { item: 'new_item', block: 'new_block', mob: 'new_mob', recipe: 'new_recipe' }[section];
		var e = { id: uniqueId(section, base) };
		if (section === 'mob') {
			e.goals = [{ type: 'float' }, { type: 'wander', speed: 1.0 }, { type: 'look_at_player' }, { type: 'random_look' }];
		}
		if (section === 'recipe') {
			e.type = 'shaped';
		}
		entries(section).push(e);
		markDirty();
		select({ section: section, index: entries(section).length - 1 });
		var idInput = W.center.querySelector('[data-key=id]');
		if (idInput) {
			idInput.focus();
			idInput.select();
		}
	}

	// ---- forms ----------------------------------------------------------------------------------------------

	function renderForm() {
		var c = clear(W.center);
		if (S.sel.section === 'mod') {
			renderModForm(c);
			return;
		}
		var sec = S.sel.section;
		var def = S.schema.sections[sec];
		var entry = currentEntry();
		if (!entry) {
			S.sel = { section: 'mod' };
			renderModForm(c);
			return;
		}
		var ctx = { entry: entry, section: sec, def: def, lists: {} };
		c.appendChild(h('div', { class: 'form-head' }, [
			h('h2', { 'data-testid': 'form-title', text: def.label + ': ' + (entry.name || entry.id || '(no id)') }),
			btn('Show in Lua', 'small', function () {
				highlightSelection(true, true);
			}, { 'data-testid': 'btn-show-lua' }),
			btn('Duplicate', 'small', function () {
				var copy = JSON.parse(JSON.stringify(entry));
				copy.id = uniqueId(sec, entry.id + '_copy');
				entries(sec).push(copy);
				markDirty();
				select({ section: sec, index: entries(sec).length - 1 });
			}),
			btn('Delete', 'small danger', function () {
				confirmDialog('Delete ' + def.label.toLowerCase() + ' ' + entry.id + '?', 'Textures you uploaded stay in the project folder.', 'Delete', function () {
					entries(sec).splice(S.sel.index, 1);
					markDirty();
					select({ section: 'mod' });
				});
			}, { 'data-testid': 'btn-delete-entry' })
		]));
		if (sec === 'recipe') {
			c.appendChild(h('div', { class: 'section-note', text: 'Recipes use full item ids: your own items look like ' + S.p.id + ':ruby, vanilla ones like minecraft:iron_ingot.' }));
		}
		var fields = h('div', { class: 'fields' });
		renderFields(fields, def.fields, entry, ctx, 0);
		c.appendChild(fields);
		itemDatalist();
	}

	function renderModForm(c) {
		var mod = S.p.model.mod;
		c.appendChild(h('div', { class: 'form-head' }, [h('h2', { text: 'Mod details' })]));
		c.appendChild(h('div', { class: 'section-note' }, [
			'Mod id: ', h('b', { class: 'mono', text: S.p.id }), '. Folder: ', h('span', { class: 'mono', text: S.p.path }),
			'. Add content with the New buttons on the left; the generated Lua appears on the right.'
		]));
		var fields = h('div', { class: 'fields' });
		renderFields(fields, MOD_FIELDS, mod, { entry: mod, section: 'mod', lists: {} }, 1);
		c.appendChild(fields);
		c.appendChild(h('h4', { text: 'Project at a glance' }));
		c.appendChild(h('p', { class: 'muted', text: S.p.model.items.length + ' items, ' + S.p.model.blocks.length + ' blocks, ' + S.p.model.mobs.length + ' mobs, ' + S.p.model.recipes.length + ' recipes' }));
	}

	function changed(rerender) {
		markDirty();
		if (rerender) {
			var y = W.center.scrollTop;
			renderForm();
			W.center.scrollTop = y;
		}
		var entry = currentEntry();
		var title = W.center.querySelector('[data-testid=form-title]');
		if (title && entry) {
			title.textContent = S.schema.sections[S.sel.section].label + ': ' + (entry.name || entry.id || '(no id)');
		}
		if (S.sel.section === 'mod') {
			W.topbar.querySelector('[data-testid=project-title]').textContent = S.p.model.mod.name || S.p.id;
		}
		renderNav();
	}

	function whenHolds(f, root) {
		if (!f.when) {
			return true;
		}
		return Object.keys(f.when).every(function (k) {
			var want = f.when[k];
			var actual = root[k];
			if (typeof want === 'boolean') {
				return (actual === undefined ? k === 'item_enabled' : !!actual) === want;
			}
			if (actual === undefined || actual === null) {
				actual = k === 'type' ? 'shaped' : actual;
			}
			return Array.isArray(want) ? want.indexOf(actual) >= 0 : actual === want;
		});
	}

	function renderFields(container, fields, obj, ctx, depth) {
		fields.forEach(function (f) {
			if (!whenHolds(f, ctx.entry)) {
				return;
			}
			if (ctx.section === 'block' && f.key === 'texture' && depth === 0 && obj.textures) {
				return;
			}
			var row = renderField(f, obj, ctx, depth);
			if (row) {
				container.appendChild(row);
			}
		});
	}

	function setVal(obj, key, val) {
		if (val === undefined || val === null || val === '') {
			delete obj[key];
		} else {
			obj[key] = val;
		}
	}

	function help(f) {
		return f.help ? h('div', { class: 'help', text: f.help }) : null;
	}

	function labelFor(f, forId) {
		return h('label', { class: 'name', text: f.label, for: forId });
	}

	var fieldCounter = 0;

	function renderField(f, obj, ctx, depth) {
		var uid = 'f' + (++fieldCounter);
		var t = f.type;
		if (t === 'object') {
			return objectField(f, obj, ctx, depth);
		}
		if (t === 'code') {
			return codeField(f, obj, ctx);
		}
		if (t === 'texture') {
			return textureField(f, obj, ctx, depth);
		}
		if (t === 'goals' || t === 'targets') {
			return goalsField(f, obj, ctx);
		}
		if (t === 'list') {
			return listField(f, obj, ctx);
		}
		if (t === 'blockdrops') {
			return dropsField(f, obj, ctx);
		}
		if (t === 'pattern') {
			return patternField(f, obj, ctx);
		}
		if (t === 'map') {
			return mapField(f, obj, ctx, uid);
		}
		if (t === 'strings') {
			return stringsField(f, obj, ctx, uid);
		}
		var control = scalarControl(f, obj, ctx, uid, depth);
		var err = null;
		if (t === 'id' && depth === 0) {
			err = h('div', { class: 'err', 'data-testid': 'id-error' });
			var check = function () {
				var v = obj.id || '';
				var msg = '';
				if (!/^[a-z][a-z0-9_]*$/.test(v)) {
					msg = 'Ids start with a letter and use only a-z, 0-9 and _';
				} else if (isDuplicateId(ctx, v)) {
					msg = 'Another entry already uses this id';
				}
				err.textContent = msg;
			};
			control.addEventListener('input', check);
			check();
		}
		return h('div', { class: 'field' + (t === 'bool' ? '' : ''), 'data-field': f.key }, [labelFor(f, uid), control, help(f), err]);
	}

	function isDuplicateId(ctx, v) {
		var dup = 0;
		var lists = ctx.section === 'recipe' ? ['recipes'] : ['items', 'blocks', 'mobs'];
		lists.forEach(function (l) {
			S.p.model[l].forEach(function (e) {
				if (e.id === v) {
					dup++;
				}
			});
		});
		return dup > 1;
	}

	var RERENDER_KEYS = { type: true, base: true, item_enabled: true };

	/** The input for a scalar field (string, id, int, number, bool, enum, color, itemref); used in rows and lists too. */
	function scalarControl(f, obj, ctx, uid, depth, onAfter) {
		var t = f.type;
		var key = f.key;
		var after = function (rerender) {
			changed(!!rerender);
			if (onAfter) {
				onAfter();
			}
		};
		if (t === 'bool') {
			var def = !!f.default;
			var cb = h('input', { type: 'checkbox', id: uid, 'data-key': key, checked: obj[key] === undefined ? def : !!obj[key] });
			cb.addEventListener('change', function () {
				if (cb.checked === def) {
					delete obj[key];
				} else {
					obj[key] = cb.checked;
				}
				after(RERENDER_KEYS[key]);
			});
			return cb;
		}
		if (t === 'enum') {
			var opts = S.schema.enums[f.enum];
			var defv = f.default === undefined || f.default === null ? '' : f.default;
			var sel = h('select', { id: uid, 'data-key': key }, opts.map(function (o) {
				return h('option', { value: o, text: o === '' ? '(default)' : o });
			}));
			sel.value = obj[key] === undefined ? defv : obj[key];
			sel.addEventListener('change', function () {
				if (sel.value === defv && !f.always) {
					delete obj[key];
				} else {
					obj[key] = sel.value;
				}
				after(RERENDER_KEYS[key] || key === 'texture');
			});
			if (f.always && obj[key] === undefined) {
				obj[key] = sel.value;
			}
			return sel;
		}
		if (t === 'int' || t === 'number') {
			var num = h('input', {
				type: 'number', id: uid, 'data-key': key, min: f.min, max: f.max, step: t === 'int' ? '1' : 'any',
				placeholder: f.default !== null && f.default !== undefined ? String(f.default) : 'default', value: obj[key] === undefined ? '' : obj[key]
			});
			num.addEventListener('input', function () {
				if (num.value === '' || isNaN(parseFloat(num.value))) {
					delete obj[key];
				} else {
					obj[key] = t === 'int' ? Math.round(parseFloat(num.value)) : parseFloat(num.value);
				}
				after(false);
			});
			return num;
		}
		if (t === 'color') {
			var col = h('input', { type: 'color', id: uid, 'data-key': key, value: obj[key] || f.default || '#888888' });
			col.addEventListener('input', function () {
				obj[key] = col.value;
				after(false);
			});
			if (obj[key] === undefined && f.default) {
				obj[key] = f.default;
			}
			return col;
		}
		var inp = h('input', {
			type: 'text', id: uid, 'data-key': key, value: obj[key] === undefined ? '' : obj[key], autocomplete: 'off', spellcheck: 'false',
			placeholder: f.default ? String(f.default) : (t === 'itemref' ? 'namespace:item' : ''), list: t === 'itemref' ? 'items-datalist' : null,
			class: t === 'itemref' ? 'itemref' : ''
		});
		if (t === 'id') {
			inp.addEventListener('input', function () {
				var v = inp.value.toLowerCase().replace(/[^a-z0-9_]/g, '_');
				if (v !== inp.value) {
					inp.value = v;
				}
				setVal(obj, key, v);
				after(false);
			});
		} else {
			inp.addEventListener('input', function () {
				setVal(obj, key, inp.value);
				after(false);
			});
		}
		return inp;
	}

	function itemDatalist() {
		var dl = document.getElementById('items-datalist');
		if (!dl) {
			dl = h('datalist', { id: 'items-datalist' });
			document.body.appendChild(dl);
			var el2 = h('datalist', { id: 'entities-datalist' });
			MC_ENTITIES.forEach(function (e) {
				el2.appendChild(h('option', { value: e }));
			});
			document.body.appendChild(el2);
		}
		clear(dl);
		var seen = {};
		var add = function (v) {
			if (!seen[v]) {
				seen[v] = true;
				dl.appendChild(h('option', { value: v }));
			}
		};
		S.p.model.items.forEach(function (e) {
			if (e.id) {
				add(S.p.id + ':' + e.id);
			}
		});
		S.p.model.blocks.forEach(function (e) {
			if (e.id) {
				add(S.p.id + ':' + e.id);
			}
		});
		S.p.model.mobs.forEach(function (e) {
			if (e.id && e.spawn_egg) {
				add(S.p.id + ':' + e.id + '_spawn_egg');
			}
		});
		MC_ITEMS.forEach(add);
	}

	function stringsField(f, obj, ctx, uid) {
		var ta = h('textarea', { id: uid, 'data-key': f.key, rows: f.key === 'authors' ? '2' : '3', placeholder: 'One per line', spellcheck: 'false' });
		ta.value = Array.isArray(obj[f.key]) ? obj[f.key].join('\n') : '';
		ta.addEventListener('input', function () {
			var lines = ta.value.split('\n').filter(function (l) {
				return l.trim() !== '';
			});
			if (lines.length) {
				obj[f.key] = lines;
			} else {
				delete obj[f.key];
			}
			changed(false);
		});
		return h('div', { class: 'field', 'data-field': f.key }, [labelFor(f, uid), ta, help(f)]);
	}

	function mapField(f, obj, ctx, uid) {
		var box = h('div', { class: 'rows' });
		function collect() {
			var m = {};
			box.querySelectorAll('.kv').forEach(function (row) {
				var k = row.children[0].value.trim();
				var v = row.children[1].value;
				if (k) {
					m[k] = v;
				}
			});
			if (Object.keys(m).length) {
				obj[f.key] = m;
			} else {
				delete obj[f.key];
			}
			changed(false);
		}
		function addRow(k, v) {
			var row = h('div', { class: 'kv' }, [
				h('input', { type: 'text', value: k, placeholder: 'de_de', 'aria-label': 'Language code', oninput: collect }),
				h('input', { type: 'text', value: v, placeholder: 'Translated name', 'aria-label': 'Translated name', oninput: collect }),
				btn('x', 'small icon', function () {
					row.remove();
					collect();
				}, { 'aria-label': 'Remove translation' })
			]);
			box.appendChild(row);
		}
		Object.keys(obj[f.key] || {}).forEach(function (k) {
			addRow(k, obj[f.key][k]);
		});
		var wrap = h('div', {}, [box, btn('+ Add translation', 'small', function () {
			addRow('', '');
		})]);
		return h('div', { class: 'field', 'data-field': f.key }, [labelFor(f, uid), wrap, help(f)]);
	}

	function objectField(f, obj, ctx, depth) {
		var optional = !!f.optional;
		var present = obj[f.key] && typeof obj[f.key] === 'object';
		var legend = h('legend', {}, [document.createTextNode(f.label)]);
		var fs = h('fieldset', { 'data-field': f.key }, [legend]);
		if (optional) {
			var cb = h('input', { type: 'checkbox', checked: present, 'aria-label': 'Enable ' + f.label, 'data-testid': 'toggle-' + f.key });
			cb.addEventListener('change', function () {
				if (cb.checked) {
					obj[f.key] = {};
					if (ctx.section === 'block' && f.key === 'textures') {
						delete obj.texture;
					}
				} else {
					delete obj[f.key];
				}
				changed(true);
			});
			legend.prepend(h('label', { class: 'inline' }, [cb]));
			if (!present) {
				if (f.help) {
					fs.appendChild(h('div', { class: 'help', text: f.help }));
				}
				return fs;
			}
		} else if (!present) {
			obj[f.key] = {};
		}
		if (f.help) {
			fs.appendChild(h('div', { class: 'help', text: f.help }));
		}
		var inner = h('div', { class: 'fields' });
		renderFields(inner, f.fields, obj[f.key], ctx, depth + 1);
		fs.appendChild(inner);
		return fs;
	}

	function codeField(f, obj, ctx) {
		var host = h('div');
		var ed = LuaEditor.create(host, {
			value: obj[f.key] || '', minLines: 3, maxLines: 18, ariaLabel: f.label, testid: 'code-' + f.key,
			onChange: function (v) {
				if (v.trim() === '') {
					delete obj[f.key];
				} else {
					obj[f.key] = v;
				}
				changed(false);
			}
		});
		return h('div', { class: 'field stack code-field', 'data-field': f.key }, [
			h('label', { class: 'name', text: f.label }),
			h('div', { class: 'code-cap', text: f.key + ' = function(ctx)' }), host, h('div', { class: 'code-cap', text: 'end' }), help(f)
		]);
	}

	function patternField(f, obj, ctx) {
		var rows = Array.isArray(obj[f.key]) ? obj[f.key].slice(0, 3) : [];
		while (rows.length < 3) {
			rows.push('');
		}
		var grid = h('div', { class: 'pattern-grid', 'data-testid': 'pattern-grid' });
		var cells = [];
		for (var r = 0; r < 3; r++) {
			for (var c = 0; c < 3; c++) {
				(function (r2, c2) {
					var ch = (rows[r2] || '')[c2] || '';
					var inp = h('input', { type: 'text', maxlength: '1', value: ch === ' ' ? '' : ch, 'aria-label': 'Row ' + (r2 + 1) + ' column ' + (c2 + 1), 'data-cell': r2 + ',' + c2 });
					inp.addEventListener('input', function () {
						if (inp.value.length > 1) {
							inp.value = inp.value.slice(-1);
						}
						var out = [];
						for (var rr = 0; rr < 3; rr++) {
							var line = '';
							for (var cc = 0; cc < 3; cc++) {
								line += cells[rr * 3 + cc].value || ' ';
							}
							out.push(line);
						}
						if (out.every(function (l) {
							return l.trim() === '';
						})) {
							delete obj[f.key];
						} else {
							obj[f.key] = out;
						}
						syncKeyRows(obj, ctx);
						changed(false);
					});
					cells.push(inp);
					grid.appendChild(inp);
				})(r, c);
			}
		}
		return h('div', { class: 'field', 'data-field': f.key }, [labelFor(f, null), grid, help(f)]);
	}

	function syncKeyRows(obj, ctx) {
		var chars = [];
		(obj.pattern || []).forEach(function (row) {
			row.split('').forEach(function (ch) {
				if (ch !== ' ' && chars.indexOf(ch) < 0) {
					chars.push(ch);
				}
			});
		});
		var key = obj.key || [];
		var next = [];
		chars.forEach(function (ch) {
			var existing = key.filter(function (k) {
				return k.char === ch;
			})[0];
			next.push(existing || { char: ch, item: '' });
		});
		obj.key = next;
		if (ctx.lists.key) {
			ctx.lists.key();
		}
	}

	function listEditor(fields, holder, arrKey, ctx, opts) {
		var box = h('div', { class: 'rows' });
		function draw() {
			clear(box);
			var arr = holder[arrKey];
			(arr || []).forEach(function (entry, i) {
				var row = h('div', { class: 'list-row', 'data-row': String(i) });
				fields.forEach(function (sf) {
					var control = scalarControl(sf, entry, ctx, 'lf' + (++fieldCounter), 1);
					if (sf.key === 'char') {
						control.maxLength = 1;
						control.style.width = '46px';
						control.readOnly = !!opts.isKey;
					}
					row.appendChild(h('label', {}, [sf.label.replace(/ \(.*\)/, ''), control]));
				});
				row.appendChild(btn('x', 'small icon', function () {
					arr.splice(i, 1);
					if (!arr.length && opts.dropEmpty) {
						delete holder[arrKey];
					}
					changed(false);
					draw();
				}, { 'aria-label': 'Remove row' }));
				box.appendChild(row);
			});
		}
		draw();
		var wrap = h('div', { class: 'rows' }, [box]);
		if (!opts.isKey) {
			wrap.appendChild(h('div', {}, [btn('+ Add ' + (opts.addLabel || 'row'), 'small', function () {
				holder[arrKey] = holder[arrKey] || [];
				holder[arrKey].push({});
				changed(false);
				draw();
			}, { 'data-testid': opts.addTestId })]));
		}
		wrap.redraw = draw;
		return wrap;
	}

	function listField(f, obj, ctx) {
		var isKey = f.key === 'key';
		var wrap = listEditor(f.fields, obj, f.key, ctx, { isKey: isKey, dropEmpty: true, addLabel: f.key === 'drops' ? 'loot drop' : 'row', addTestId: 'add-' + f.key });
		ctx.lists[f.key] = wrap.redraw;
		return h('div', { class: 'field stack', 'data-field': f.key }, [h('label', { class: 'name', text: f.label }), wrap, help(f)]);
	}

	function dropsField(f, obj, ctx) {
		var d = obj[f.key] && typeof obj[f.key] === 'object' ? obj[f.key] : null;
		var mode = d ? d.mode || 'self' : 'self';
		var sel = h('select', { 'data-key': 'drops-mode', 'aria-label': 'Drop mode' }, S.schema.enums.drop_mode.map(function (m) {
			return h('option', { value: m, text: { self: 'Drops itself', none: 'Drops nothing', custom: 'Custom loot table' }[m] });
		}));
		sel.value = mode;
		sel.addEventListener('change', function () {
			if (sel.value === 'self') {
				delete obj[f.key];
			} else {
				obj[f.key] = { mode: sel.value, entries: (d && d.entries) || [] };
			}
			changed(true);
		});
		var wrap = h('div', { class: 'rows' }, [sel]);
		if (mode === 'custom') {
			wrap.appendChild(listEditor(f.fields, d, 'entries', ctx, { addLabel: 'loot drop', addTestId: 'add-drops' }));
		}
		return h('div', { class: 'field', 'data-field': f.key }, [labelFor(f, null), wrap, help(f)]);
	}

	function goalsField(f, obj, ctx) {
		var kind = f.type === 'goals' ? 'goal' : 'target';
		var names = S.schema.enums[kind];
		var box = h('div', { class: 'rows', 'data-testid': 'list-' + f.key });
		function draw() {
			clear(box);
			var arr = obj[f.key] || [];
			arr.forEach(function (g, i) {
				var row = h('div', { class: 'list-row', 'data-row': String(i) });
				row.appendChild(h('span', { class: 'muted mono small', text: '#' + (i + 1) }));
				var sel = h('select', { 'aria-label': kind + ' type' }, names.map(function (n) {
					return h('option', { value: n, text: n });
				}));
				sel.value = g.type;
				sel.addEventListener('change', function () {
					var type = sel.value;
					Object.keys(g).forEach(function (k) {
						delete g[k];
					});
					g.type = type;
					changed(false);
					draw();
				});
				row.appendChild(sel);
				(S.schema.goalParams[g.type] || []).forEach(function (p) {
					var def = (GOAL_DEFAULTS[g.type] || {})[p];
					if (p === 'must_see') {
						var cb = h('input', { type: 'checkbox', checked: g[p] !== false, 'aria-label': 'must see target' });
						cb.addEventListener('change', function () {
							if (cb.checked) {
								delete g[p];
							} else {
								g[p] = false;
							}
							changed(false);
						});
						row.appendChild(h('label', {}, ['must_see', cb]));
					} else if (p === 'target') {
						var ti = h('input', { type: 'text', list: 'entities-datalist', value: g[p] || '', placeholder: def || 'player', 'aria-label': 'target entity' });
						ti.addEventListener('input', function () {
							setVal(g, p, ti.value.trim());
							changed(false);
						});
						row.appendChild(h('label', {}, ['target', ti]));
					} else {
						var ni = h('input', { type: 'number', step: 'any', min: '0', value: g[p] === undefined ? '' : g[p], placeholder: def === undefined ? '' : String(def), 'aria-label': p });
						ni.addEventListener('input', function () {
							if (ni.value === '' || isNaN(parseFloat(ni.value))) {
								delete g[p];
							} else {
								g[p] = parseFloat(ni.value);
							}
							changed(false);
						});
						row.appendChild(h('label', {}, [p, ni]));
					}
				});
				row.appendChild(h('span', { class: 'grow' }));
				row.appendChild(btn('\u2191', 'small icon', function () {
					if (i > 0) {
						arr.splice(i - 1, 0, arr.splice(i, 1)[0]);
						changed(false);
						draw();
					}
				}, { 'aria-label': 'Move up' }));
				row.appendChild(btn('\u2193', 'small icon', function () {
					if (i < arr.length - 1) {
						arr.splice(i + 1, 0, arr.splice(i, 1)[0]);
						changed(false);
						draw();
					}
				}, { 'aria-label': 'Move down' }));
				row.appendChild(btn('x', 'small icon', function () {
					arr.splice(i, 1);
					if (!arr.length) {
						delete obj[f.key];
					}
					changed(false);
					draw();
				}, { 'aria-label': 'Remove ' + kind }));
				box.appendChild(row);
			});
		}
		draw();
		var add = h('select', { 'aria-label': 'Add ' + kind, 'data-testid': 'add-' + kind }, [h('option', { value: '', text: '+ Add ' + kind + '...' })].concat(names.map(function (n) {
			return h('option', { value: n, text: n });
		})));
		add.addEventListener('change', function () {
			if (!add.value) {
				return;
			}
			obj[f.key] = obj[f.key] || [];
			obj[f.key].push({ type: add.value });
			add.value = '';
			changed(false);
			draw();
		});
		return h('div', { class: 'field stack', 'data-field': f.key }, [h('label', { class: 'name', text: f.label }), box, h('div', {}, [add])]);
	}

	// ---- textures -------------------------------------------------------------------------------------------

	function textureField(f, obj, ctx, depth) {
		var kind = f.kind;
		var face = depth > 0;
		var entry = ctx.entry;
		var img = h('img', { class: 'thumb', alt: '' });
		var nameIn = h('input', { type: 'text', value: obj[f.key] || '', 'data-key': f.key, placeholder: face ? 'texture name' : (entry.id || '(set an id first)'), 'aria-label': f.label + ' file name' });
		var hint = h('div', { class: 'hint-pill' });
		function effective() {
			return nameIn.value.trim() || (face ? '' : entry.id || '');
		}
		function sizeText() {
			var s = LCTextures.sizeFor(kind, kind === 'entity' ? entry.base || 'humanoid' : null);
			return s[0] + 'x' + s[1];
		}
		function refresh() {
			var name = effective();
			var ok = textureExists(kind, name);
			img.classList.toggle('missing', !ok);
			if (ok) {
				img.src = texUrl(kind, name);
				hint.textContent = '';
			} else {
				img.removeAttribute('src');
				hint.textContent = name ? 'No ' + sizeText() + ' PNG yet; a placeholder is generated at launch.' : 'Set an id or a texture name first.';
			}
		}
		nameIn.addEventListener('input', function () {
			var v = nameIn.value.toLowerCase().replace(/[^a-z0-9_]/g, '_');
			if (v !== nameIn.value) {
				nameIn.value = v;
			}
			setVal(obj, f.key, v);
			changed(false);
			refresh();
		});
		async function store(blob, name) {
			var buf = await blob.arrayBuffer();
			await api('PUT', pUrl('/textures/' + kind + '/' + encodeURIComponent(name)), buf, { contentType: 'image/png' });
			if (face || name !== entry.id) {
				if (name !== entry.id || face) {
					obj[f.key] = name;
				}
			}
			S.p.textures = await api('GET', pUrl('/textures'));
			S.texVer++;
			markDirty();
			validateSoon(300);
			renderNav();
			renderForm();
			toast('Saved texture ' + name + '.png', 'ok');
		}
		function defaultName() {
			return effective() || (face ? (entry.id || 'texture') + '_' + f.key : '');
		}
		var file = h('input', { type: 'file', accept: 'image/png', class: 'hidden', 'data-testid': 'upload-' + f.key });
		file.addEventListener('change', async function () {
			var fl = file.files[0];
			if (!fl) {
				return;
			}
			var name = defaultName();
			if (!name) {
				toast('Set an id first so the texture has a name.', 'err');
				return;
			}
			try {
				var bmp = await createImageBitmap(fl);
				var want = LCTextures.sizeFor(kind, kind === 'entity' ? entry.base || 'humanoid' : null);
				if (bmp.width !== want[0] || bmp.height !== want[1]) {
					toast('This PNG is ' + bmp.width + 'x' + bmp.height + '; ' + want[0] + 'x' + want[1] + ' is expected, so it may look stretched.', 'err');
				}
				await store(fl, name);
			} catch (e) {
				toast(e.message || 'Could not read that PNG', 'err');
			}
			file.value = '';
		});
		function draw() {
			var name = defaultName();
			if (!name) {
				toast('Set an id first so the texture has a name.', 'err');
				return;
			}
			LCTextures.open({
				title: f.label + ' for ' + (entry.id || 'new'), kind: kind, base: entry.base || 'humanoid', name: name,
				existingUrl: textureExists(kind, name) ? texUrl(kind, name) : null,
				onSave: function (blob, chosen) {
					return store(blob, chosen);
				}
			});
		}
		function quick() {
			var name = defaultName();
			if (!name) {
				toast('Set an id first so the texture has a name.', 'err');
				return;
			}
			var size = LCTextures.sizeFor(kind, entry.base || 'humanoid');
			var presets = LCTextures.presets[kind];
			var hue = Math.floor(Math.random() * 360);
			var base = hslToHex(hue, 0.65, 0.5);
			var buf = LCTextures.generate(kind, presets[0].id, size[0], size[1], base, hslToHex((hue + 40) % 360, 0.5, 0.4), 1 + Math.floor(Math.random() * 9999), entry.base || 'humanoid');
			var c = document.createElement('canvas');
			c.width = size[0];
			c.height = size[1];
			c.getContext('2d').putImageData(new ImageData(new Uint8ClampedArray(buf.data), size[0], size[1]), 0, 0);
			c.toBlob(function (blob) {
				store(blob, name).catch(function (e) {
					toast(e.message, 'err');
				});
			}, 'image/png');
		}
		var actions = h('div', { class: 'texture-actions' }, [
			btn('Upload PNG...', 'small', function () {
				file.click();
			}, { 'data-testid': 'btn-upload-' + f.key }),
			btn('Draw / generate...', 'small', draw, { 'data-testid': 'btn-draw-' + f.key }),
			btn('Quick placeholder', 'small', quick, { 'data-testid': 'btn-quick-' + f.key, title: 'Generate and save a coloured texture right away' }),
			file
		]);
		refresh();
		var info = h('div', { class: 'info' }, [nameIn, actions, hint]);
		return h('div', { class: 'field', 'data-field': f.key }, [h('label', { class: 'name', text: f.label }), h('div', { class: 'texture-field' }, [img, info]), help(f)]);
	}

	function hslToHex(hDeg, s, l) {
		var a = s * Math.min(l, 1 - l);
		function f(n) {
			var k = (n + hDeg / 30) % 12;
			var c = l - a * Math.max(-1, Math.min(k - 3, Math.min(9 - k, 1)));
			return Math.round(255 * c).toString(16).padStart(2, '0');
		}
		return '#' + f(0) + f(8) + f(4);
	}

	// ---- code panel -----------------------------------------------------------------------------------------

	function buildCodePanel() {
		var p = clear(W.code);
		W.tabs = {};
		W.panes = {};
		var tabbar = h('div', { class: 'tabs', role: 'tablist' });
		[['generated', 'Generated Lua'], ['custom', 'Your Lua (custom.lua)'], ['problems', 'Problems'], ['log', 'Game log']].forEach(function (t) {
			var badge = h('span', { class: 'badge zero hidden' });
			var tab = h('button', { type: 'button', class: 'tab', role: 'tab', 'data-testid': 'tab-' + t[0], onclick: function () {
				setTab(t[0]);
			} }, [h('span', { text: t[1] }), badge]);
			tab.badge = badge;
			W.tabs[t[0]] = tab;
			tabbar.appendChild(tab);
		});
		p.appendChild(tabbar);

		var gHead = h('div', { class: 'pane-head' }, [h('span', { class: 'grow', text: 'scripts/generated.lua, rebuilt from the forms on every change. Edit your own code in the next tab.' })]);
		var gBody = h('div', { class: 'pane-body' });
		W.generatedEditor = LuaEditor.create(gBody, { value: '', readOnly: true, ariaLabel: 'Generated Lua', testid: 'generated-lua' });
		W.panes.generated = h('div', { class: 'tabpane' }, [gHead, gBody]);

		var cHead = h('div', { class: 'pane-head' }, [h('span', { class: 'grow', text: 'scripts/custom.lua runs after the generated code. Use it for events, commands and anything the forms cannot express.' })]);
		var cBody = h('div', { class: 'pane-body' });
		W.customEditor = LuaEditor.create(cBody, { value: S.p.custom, ariaLabel: 'custom.lua', testid: 'custom-lua', onChange: function () {
			markCustomDirty();
		} });
		W.panes.custom = h('div', { class: 'tabpane' }, [cHead, cBody]);

		W.problemsList = h('div', { 'data-testid': 'problems' });
		var pHead = h('div', { class: 'pane-head' }, [h('span', { class: 'grow', 'data-testid': 'problems-summary', text: '' }), btn('Validate now', 'small', function () {
			validateNow(true);
		})]);
		W.problemsSummary = pHead.firstChild;
		W.panes.problems = h('div', { class: 'tabpane' }, [pHead, h('div', { class: 'pane-body' }, [W.problemsList])]);

		W.logBody = h('pre', { class: 'log', 'data-testid': 'log' });
		var lHead = h('div', { class: 'pane-head' }, [h('span', { class: 'grow', 'data-testid': 'log-title', text: 'Launcher and game output appears here.' }), btn('Clear', 'small', function () {
			clear(W.logBody);
		})]);
		W.logScroll = h('div', { class: 'pane-body' }, [W.logBody]);
		W.panes.log = h('div', { class: 'tabpane' }, [lHead, W.logScroll]);
		W.logTitle = lHead.firstChild;
		Object.keys(W.panes).forEach(function (k) {
			p.appendChild(W.panes[k]);
		});
		setTab(S.tab);
		if (S.logBuffer && S.logBuffer.project === S.p.id) {
			S.logBuffer.lines.forEach(function (l) {
				appendLog(l[0], l[1], true);
			});
		}
	}

	function setTab(t) {
		S.tab = t;
		Object.keys(W.tabs).forEach(function (k) {
			W.tabs[k].classList.toggle('active', k === t);
			W.tabs[k].setAttribute('aria-selected', k === t ? 'true' : 'false');
			W.panes[k].classList.toggle('active', k === t);
		});
		if (t === 'generated') {
			highlightSelection(false);
		}
	}

	function refreshGenerated() {
		W.generatedEditor.setValue(S.p.generated.lua);
		highlightSelection(false);
	}

	function lineRangeFor(sel) {
		var e = sel.section === 'mod' ? null : entries(sel.section)[sel.index];
		if (!e) {
			return null;
		}
		var hit = (S.p.generated.lineMap || []).filter(function (m) {
			return m.kind === sel.section && m.id === e.id;
		})[0];
		return hit ? [hit.start, hit.end] : null;
	}

	function highlightSelection(scroll, focusTab) {
		if (!W || !W.generatedEditor) {
			return;
		}
		var r = lineRangeFor(S.sel);
		W.generatedEditor.setMarked(r ? r[0] : null, r ? r[1] : null);
		if (r && scroll) {
			W.generatedEditor.reveal(r[0]);
		}
		if (focusTab && r) {
			setTab('generated');
			W.generatedEditor.reveal(r[0]);
		}
	}

	// ---- saving ---------------------------------------------------------------------------------------------

	var saveTimer = null;
	var customTimer = null;
	var validateTimer = null;
	var saving = Promise.resolve();
	var customDirty = false;

	function markDirty() {
		S.saveState = 'dirty';
		updateSaveState();
		clearTimeout(saveTimer);
		saveTimer = setTimeout(saveNow, 450);
	}

	function markCustomDirty() {
		customDirty = true;
		S.saveState = 'dirty';
		updateSaveState();
		clearTimeout(customTimer);
		customTimer = setTimeout(saveNow, 600);
	}

	function saveNow() {
		clearTimeout(saveTimer);
		clearTimeout(customTimer);
		saveTimer = null;
		customTimer = null;
		saving = saving.then(doSave);
		return saving;
	}

	async function doSave() {
		if (!S.p) {
			return;
		}
		var project = S.p;
		S.saveState = 'saving';
		updateSaveState();
		try {
			if (S.saveState !== 'saved') {
				var gen = await api('PUT', '/api/projects/' + encodeURIComponent(project.id), project.model);
				project.generated = gen;
			}
			if (customDirty && W && W.customEditor) {
				customDirty = false;
				await api('PUT', '/api/projects/' + encodeURIComponent(project.id) + '/custom', W.customEditor.getValue(), { contentType: 'text/plain' });
				project.custom = W.customEditor.getValue();
			}
			if (S.p === project) {
				S.saveState = saveTimer || customTimer || customDirty ? 'dirty' : 'saved';
				updateSaveState();
				if (W) {
					refreshGenerated();
				}
				validateSoon(700);
			}
		} catch (e) {
			S.saveState = 'error';
			updateSaveState();
			toast('Could not save: ' + e.message, 'err');
		}
	}

	function validateSoon(ms) {
		clearTimeout(validateTimer);
		validateTimer = setTimeout(function () {
			validateNow(false);
		}, ms);
	}

	async function validateNow(explicit) {
		if (!S.p) {
			return null;
		}
		if (explicit) {
			await saveNow();
		}
		var project = S.p;
		try {
			S.validating = true;
			var v = await api('POST', '/api/projects/' + encodeURIComponent(project.id) + '/validate');
			if (S.p !== project) {
				return null;
			}
			project.generated.lineMap = v.lineMap || project.generated.lineMap;
			S.problems = analyse(v);
			renderProblems();
			renderNav();
			highlightSelection(false);
			if (explicit) {
				if (S.problems.errors) {
					setTab('problems');
					toast('Validation found ' + S.problems.errors + ' error(s)', 'err');
				} else {
					toast('Validation passed' + (S.problems.warnings ? ' with ' + S.problems.warnings + ' warning(s)' : ''), 'ok');
				}
			}
			return v;
		} catch (e) {
			toast('Validation failed to run: ' + e.message, 'err');
			return null;
		} finally {
			S.validating = false;
		}
	}

	function findEntryById(id, hintKind) {
		var order = hintKind ? [hintKind] : SECTION_ORDER;
		for (var s = 0; s < order.length; s++) {
			var list = entries(order[s]);
			for (var i = 0; i < list.length; i++) {
				if (list[i].id === id) {
					return { kind: order[s], id: id, index: i };
				}
			}
		}
		return null;
	}

	function locate(text) {
		var m = /scripts\/([A-Za-z0-9_\-.\/]+\.lua):(\d+)/.exec(text);
		if (m) {
			var line = parseInt(m[2], 10);
			if (m[1] === 'custom.lua') {
				return { file: 'custom', line: line };
			}
			if (m[1] === 'generated.lua') {
				var hit = (S.p.generated.lineMap || []).filter(function (e) {
					return line >= e.start && line <= e.end;
				})[0];
				return { file: 'generated', line: line, entry: hit ? findEntryById(hit.id, hit.kind) : null };
			}
		}
		var re = new RegExp('\\b' + S.p.id + ':([a-z0-9_]+)', 'g');
		var best = null;
		var mm;
		while ((mm = re.exec(text)) !== null) {
			var id = mm[1];
			var found = findEntryById(id) || (/_spawn_egg$/.test(id) ? findEntryById(id.replace(/_spawn_egg$/, ''), 'mob') : null);
			if (found) {
				best = best || { file: 'entry', entry: found };
			}
		}
		return best;
	}

	function analyse(v) {
		var items = [];
		(v.errors || []).forEach(function (t) {
			items.push({ level: 'error', text: t, where: locate(t) });
		});
		(v.warnings || []).forEach(function (t) {
			items.push({ level: 'warning', text: t, where: locate(t) });
		});
		(S.p.generated.warnings || []).forEach(function (t) {
			items.push({ level: 'warning', text: t, where: null });
		});
		items.forEach(function (it) {
			it.entry = it.where && it.where.entry ? it.where.entry : null;
		});
		return {
			ok: !!v.ok, items: items,
			errors: items.filter(function (i) {
				return i.level === 'error';
			}).length,
			warnings: items.filter(function (i) {
				return i.level !== 'error';
			}).length,
			raw: v
		};
	}

	function renderProblems() {
		if (!W || !W.problemsList) {
			return;
		}
		var list = clear(W.problemsList);
		var p = S.problems;
		var customLines = [];
		Object.keys(W.tabs).forEach(function (k) {
			W.tabs[k].classList.remove('has-problems');
		});
		var badge = W.tabs.problems.badge;
		if (!p) {
			W.problemsSummary.textContent = 'Not validated yet.';
			badge.classList.add('hidden');
			return;
		}
		W.problemsSummary.textContent = p.errors + ' error(s), ' + p.warnings + ' warning(s). Checked with luacraft validate.';
		badge.classList.remove('hidden');
		badge.textContent = String(p.errors + p.warnings);
		badge.className = 'badge' + (p.errors ? '' : p.warnings ? ' warn' : ' zero');
		if (!p.items.length) {
			list.appendChild(h('div', { class: 'ok-box', 'data-testid': 'validation-ok', text: 'No problems. The mod validates.' }));
		}
		var ul = h('ul', { class: 'problems' });
		p.items.forEach(function (it) {
			var w = it.where;
			var clickable = !!w;
			var where = w ? (w.file === 'custom' ? 'custom.lua:' + w.line : w.file === 'generated' ? (it.entry ? it.entry.kind + ' ' + it.entry.id : 'generated.lua:' + w.line) : it.entry.kind + ' ' + it.entry.id) : '';
			if (w && w.file === 'custom') {
				customLines.push(w.line);
			}
			var li = h('li', { class: 'problem ' + it.level + (clickable ? ' clickable' : ''), 'data-level': it.level, onclick: clickable ? function () {
				gotoProblem(it);
			} : null }, [
				h('span', { class: 'where', text: where }),
				h('span', { class: 'text', text: it.text.replace(/^\[(ERROR|WARN)\]\s*/, '') })
			]);
			ul.appendChild(li);
		});
		list.appendChild(ul);
		W.customEditor.setErrors(customLines);
	}

	function gotoProblem(it) {
		var w = it.where;
		if (w.file === 'custom') {
			setTab('custom');
			W.customEditor.focusLine(w.line);
			return;
		}
		if (it.entry) {
			select({ section: it.entry.kind, index: it.entry.index });
			setTab('generated');
		}
	}

	// ---- launch ---------------------------------------------------------------------------------------------

	function appendLog(text, cls, noBuffer) {
		if (!W || !W.logBody) {
			return;
		}
		var near = W.logScroll.scrollHeight - W.logScroll.scrollTop - W.logScroll.clientHeight < 60;
		W.logBody.appendChild(h('span', { class: 'ln ' + (cls || ''), text: text }));
		while (W.logBody.childNodes.length > 4000) {
			W.logBody.removeChild(W.logBody.firstChild);
		}
		if (near) {
			W.logScroll.scrollTop = W.logScroll.scrollHeight;
		}
		if (!noBuffer) {
			S.logBuffer = S.logBuffer && S.logBuffer.project === (S.p && S.p.id) ? S.logBuffer : { project: S.p && S.p.id, lines: [] };
			S.logBuffer.lines.push([text, cls]);
			if (S.logBuffer.lines.length > 4000) {
				S.logBuffer.lines.shift();
			}
		}
	}

	function setBanner(kind, children) {
		if (!W) {
			return;
		}
		clear(W.banner);
		W.banner.className = 'banner ' + (kind || 'hidden');
		if (!kind) {
			W.banner.className = 'banner hidden';
			return;
		}
		children.forEach(function (c) {
			if (c) {
				W.banner.appendChild(typeof c === 'string' ? h('span', { class: 'msg', text: c }) : c);
			}
		});
	}

	function updateBanner() {
		var r = S.run;
		if (!r) {
			setBanner(null);
			return;
		}
		var stopBtn = btn('Stop', 'small', stopRun, { 'data-testid': 'btn-stop' });
		var logBtn = btn('Show log', 'small', function () {
			setTab('log');
		});
		var title = r.kind === 'setup' ? 'Setting up' : r.side === 'server' ? 'Server' : 'Game';
		if (r.status === 'running') {
			var bar = h('div', { class: 'progress', 'data-testid': 'progress' }, [h('div', { style: 'width:' + Math.round((r.progress || 0) * 100) + '%' })]);
			setBanner('info', [h('span', { class: 'msg', 'data-testid': 'run-state', 'data-state': r.phase || 'preparing', text: r.message || 'Working...' }), r.progress !== undefined && r.phase !== 'running' ? bar : null, stopBtn, logBtn]);
		} else if (r.status === 'succeeded' && !r.failedSmoke) {
			setBanner('ok', [h('span', { class: 'msg', 'data-testid': 'run-state', 'data-state': 'done', text: r.message || (title + ' finished.') }), logBtn, btn('Dismiss', 'small', dismissRun)]);
		} else if (r.status === 'stopped') {
			setBanner('info', [h('span', { class: 'msg', 'data-testid': 'run-state', 'data-state': 'stopped', text: title + ' stopped.' }), btn('Dismiss', 'small', dismissRun)]);
		} else {
			var extra = [];
			if (r.setupNeeded) {
				extra.push(btn('Set up now', 'primary small', function () {
					openSetupDialog(true);
				}, { 'data-testid': 'btn-setup-now' }));
			}
			setBanner('err', [h('span', { class: 'msg', 'data-testid': 'run-state', 'data-state': 'failed', text: r.message || (title + ' failed.') }), logBtn].concat(extra, [btn('Dismiss', 'small', dismissRun)]));
		}
	}

	function dismissRun() {
		if (S.run && S.run.status !== 'running') {
			S.run = null;
		}
		setBanner(null);
	}

	async function stopRun() {
		if (S.run && S.run.id) {
			try {
				await api('POST', '/api/runs/' + S.run.id + '/stop');
				appendLog('Stop requested...', 'sys');
			} catch (e) {
				toast(e.message, 'err');
			}
		}
	}

	async function launchClicked() {
		if (S.run && S.run.kind === 'launch' && S.run.status === 'running') {
			stopRun();
			return;
		}
		if (S.run && S.run.status === 'running') {
			toast('Setup is still running. It will launch the game when it is done.');
			return;
		}
		await saveNow();
		var checked = await validateNow(false);
		if (checked && !checked.ok) {
			setTab('problems');
			toast('Fix the errors before launching.', 'err');
			return;
		}
		var st = await refreshStatus(true);
		var side = S.launchOpts.side;
		if (!st || !st.ready[side]) {
			openSetupDialog(true);
			return;
		}
		await doLaunch();
	}

	async function doLaunch() {
		var o = S.launchOpts;
		if (o.side === 'server' && !o.eula) {
			openLaunchOptions('Running a server needs you to accept the Minecraft EULA.');
			return;
		}
		var body = { side: o.side, username: o.username, memory: o.memory || undefined };
		if (o.side === 'server') {
			body.eula = true;
			body.smoke = !!o.smoke;
			if (o.smoke) {
				body.commands = o.commands.split('\n').map(function (s) {
					return s.trim();
				}).filter(Boolean);
				body.expect = o.expect.split('\n').map(function (s) {
					return s.trim();
				}).filter(Boolean);
			}
		}
		var v = await validateNow(false);
		if (v && !v.ok) {
			setTab('problems');
			toast('Fix the errors before launching.', 'err');
			return;
		}
		clear(W.logBody);
		S.logBuffer = { project: S.p.id, lines: [] };
		setTab('log');
		appendLog('Launching ' + S.p.id + ' (' + o.side + ')...', 'sys');
		try {
			var run = await api('POST', pUrl('/launch'), body);
			startFollowing(run, { kind: 'launch', side: o.side });
		} catch (e) {
			if (e.status === 422 && e.data && e.data.validate) {
				S.problems = analyse(e.data.validate);
				renderProblems();
				setTab('problems');
				toast('The mod has errors. Fix them first.', 'err');
			} else {
				S.run = { kind: 'launch', status: 'failed', message: e.message };
				updateBanner();
				appendLog(e.message, 'error');
			}
		}
	}

	function startFollowing(run, extra) {
		if (S.run && S.run.follow) {
			S.run.follow.close();
		}
		S.run = Object.assign({ id: run.id, kind: run.kind, status: 'running', phase: 'preparing', message: 'Preparing...', progress: undefined, project: run.project }, extra || {});
		var r = S.run;
		renderTopbar();
		updateBanner();
		var last = -1;
		var closed = false;
		var es = null;
		function open() {
			es = new EventSource('/api/runs/' + run.id + '/events?token=' + TOKEN + '&from=' + (last + 1));
			es.onmessage = function (m) {
				last = parseInt(m.lastEventId, 10);
				var ev;
				try {
					ev = JSON.parse(m.data);
				} catch (e) {
					return;
				}
				handleEvent(r, ev);
				if (ev.event === 'run_exit') {
					closed = true;
					es.close();
				}
			};
			es.onerror = function () {
				es.close();
				if (!closed) {
					setTimeout(open, 800);
				}
			};
		}
		open();
		r.follow = { close: function () {
			closed = true;
			if (es) {
				es.close();
			}
		} };
	}

	function handleEvent(r, ev) {
		var name = ev.event;
		if (name === 'step') {
			appendLog('$ luacraft ' + ev.command, 'sys');
			r.message = r.kind === 'setup' ? 'Setting up: ' + ev.command.split(' ')[0] + '...' : 'Preparing: checking the mod and the game files...';
		} else if (name === 'log') {
			appendLog((ev.level === 'warn' ? 'WARN ' : '') + ev.message, ev.level === 'warn' ? 'warn' : 'dim');
			r.message = ev.message;
		} else if (name === 'progress') {
			r.progress = ev.total > 0 ? Math.min(1, ev.done / ev.total) : undefined;
			r.message = (r.kind === 'setup' ? 'Downloading ' : 'Preparing: ') + ev.task + (ev.total > 0 ? ' (' + Math.round(100 * ev.done / ev.total) + '%)' : '');
		} else if (name === 'launch') {
			appendLog('Mods: ' + (ev.mods ? JSON.stringify(ev.mods) : 'ready'), 'sys');
			r.message = 'Starting Minecraft...';
			r.progress = undefined;
			r.phase = 'starting';
		} else if (name === 'started') {
			r.phase = 'running';
			r.message = (r.side === 'server' ? 'Server' : 'Game') + ' is running (process ' + ev.pid + '). Close the game window or press Stop to end it.';
			appendLog('Process started (pid ' + ev.pid + ')', 'sys');
			r.progress = undefined;
		} else if (name === 'game_output') {
			var cls = /\b(ERROR|FATAL)\b|Exception/.test(ev.line) ? 'error' : /\bWARN\b/.test(ev.line) ? 'warn' : 'game';
			appendLog(ev.line, cls);
		} else if (name === 'exited') {
			appendLog('Game exited with code ' + ev.exitCode, ev.exitCode === 0 ? 'sys' : 'error');
			r.exitCode = ev.exitCode;
			r.message = ev.exitCode === 0 ? 'The game closed normally.' : 'The game exited with code ' + ev.exitCode + '. See the log for details.';
		} else if (name === 'smoke') {
			appendLog('Smoke test ' + (ev.ok ? 'PASSED' : 'FAILED') + ': ' + JSON.stringify(ev), ev.ok ? 'sys' : 'error');
			r.smoke = ev;
			r.failedSmoke = !ev.ok;
			r.message = 'Server smoke test ' + (ev.ok ? 'passed: the server started with your mod.' : 'FAILED. See the log.');
		} else if (name === 'error') {
			var msg = ev.message || 'unknown error';
			appendLog('ERROR: ' + msg, 'error');
			r.message = msg;
			r.errorMessage = msg;
			r.setupNeeded = /java|jdk|jre/i.test(msg) || /not (been )?(downloaded|installed|set up)|run .*setup|missing game/i.test(msg);
		} else if (name === 'setup' || name === 'java' || name === 'plan') {
			appendLog(JSON.stringify(ev), 'dim');
		} else if (name === 'cli_output') {
			appendLog(ev.line, /ERROR|Exception/.test(ev.line) ? 'error' : 'dim');
		} else if (name === 'run_exit') {
			r.status = ev.status;
			r.exitCode = ev.exitCode;
			if (ev.status === 'failed' && !r.errorMessage) {
				r.message = (r.kind === 'setup' ? 'Setup' : 'Launch') + ' failed (exit code ' + ev.exitCode + '). See the log.';
			}
			if (ev.status === 'succeeded' && r.kind === 'setup') {
				r.message = 'Setup finished.';
			}
			appendLog('--- ' + ev.status + (ev.exitCode !== undefined ? ' (exit code ' + ev.exitCode + ')' : '') + ' ---', ev.status === 'succeeded' ? 'sys' : 'error');
			renderTopbar();
			if (r.kind === 'setup' && ev.status === 'succeeded') {
				refreshStatus(true).then(function () {
					if (r.thenLaunch) {
						S.run = null;
						setBanner(null);
						doLaunch();
					}
				});
			}
			if (r.kind === 'launch') {
				refreshStatus(true);
			}
		}
		if (S.run === r) {
			updateBanner();
		}
	}

	// ---- setup dialog ---------------------------------------------------------------------------------------

	async function openSetupDialog(thenLaunch) {
		var st = await refreshStatus(true);
		var side = S.launchOpts.side;
		var body;
		var m = modal({
			title: 'Set up LuaCraft', testid: 'setup-dialog',
			render: function (b) {
				body = b;
				draw();
			},
			buttons: [{ label: 'Close' }]
		});
		function draw() {
			clear(body);
			var s = S.status;
			if (!s) {
				body.appendChild(h('p', { class: 'error-text', text: 'The editor could not read the setup state.' }));
				return;
			}
			var ready = s.ready[side];
			var steps = h('div', { class: 'setup-steps' }, [
				step(s.java.ok, 'Java ' + s.java.required + ' or newer', s.java.ok ? (s.java.runtimes[0].executable || s.java.runtimes[0].path || 'found') : 'not found. LuaCraft can download a private copy (about 200 MB).'),
				step(side === 'server' ? s.game.server : s.game.client, 'Minecraft ' + s.minecraft + ' ' + side + ' files', (side === 'server' ? s.game.server : s.game.client) ? 'downloaded' : 'not downloaded yet. They are fetched from Mojang and remapped once (a few minutes).'),
				step(s.distribution.ok, 'LuaCraft runtime', s.distribution.ok ? 'found' : (s.distribution.error || 'missing'))
			]);
			body.appendChild(h('p', { text: ready ? 'Everything needed to run the mod is installed.' : 'A few things are missing before the game can start. One click installs them.' }));
			body.appendChild(steps);
			if (!ready) {
				var go = btn('Install and set up', 'primary', function () {
					go.disabled = true;
					m.close();
					startSetup(thenLaunch);
				}, { 'data-testid': 'btn-setup-run' });
				body.appendChild(h('div', {}, [go]));
				body.appendChild(h('p', { class: 'muted small', text: 'Runs: luacraft ' + (s.java.ok ? '' : 'java --install, then ') + 'setup' + (side === 'server' ? ' --server' : '') + '. Progress is shown at the top of the page and in the Game log tab.' }));
			} else if (thenLaunch) {
				body.appendChild(h('div', {}, [btn('Launch now', 'primary', function () {
					m.close();
					doLaunch();
				})]));
			}
		}
		function step(ok, title, detail) {
			return h('div', { class: 'setup-step' }, [h('span', { class: 'tick ' + (ok ? 'ok' : 'no'), text: ok ? '\u2713' : '!' }), h('span', {}, [h('b', { text: title }), ' ', h('span', { class: 'muted', text: detail })])]);
		}
		void st;
	}

	async function startSetup(thenLaunch) {
		clear(W.logBody);
		S.logBuffer = { project: S.p.id, lines: [] };
		setTab('log');
		appendLog('Starting setup...', 'sys');
		try {
			var run = await api('POST', '/api/setup', { side: S.launchOpts.side });
			startFollowing(run, { kind: 'setup', thenLaunch: !!thenLaunch, side: S.launchOpts.side });
		} catch (e) {
			S.run = { kind: 'setup', status: 'failed', message: e.message };
			updateBanner();
		}
	}

	function openLaunchOptions(notice) {
		var o = S.launchOpts;
		var side = h('select', { 'data-testid': 'opt-side', 'aria-label': 'Where to run' }, [
			h('option', { value: 'client', text: 'Play: Minecraft client (opens the game window)' }),
			h('option', { value: 'server', text: 'Test: headless dedicated server' })
		]);
		side.value = o.side;
		var user = h('input', { type: 'text', value: o.username, maxlength: '16', 'data-testid': 'opt-username' });
		var mem = h('input', { type: 'text', value: o.memory, placeholder: 'default, for example 4G', 'data-testid': 'opt-memory' });
		var eula = h('input', { type: 'checkbox', checked: o.eula, 'data-testid': 'opt-eula' });
		var smoke = h('input', { type: 'checkbox', checked: o.smoke, 'data-testid': 'opt-smoke' });
		var cmds = h('textarea', { rows: '2', placeholder: 'Server commands to run, one per line', 'data-testid': 'opt-commands' });
		cmds.value = o.commands;
		var expect = h('textarea', { rows: '2', placeholder: 'Text that must appear in the output, one per line', 'data-testid': 'opt-expect' });
		expect.value = o.expect;
		var serverBox = h('div', { class: 'rows' }, [
			h('label', { class: 'inline' }, [eula, h('span', {}, ['I accept the ', h('a', { href: 'https://aka.ms/MinecraftEULA', target: '_blank', rel: 'noopener', text: 'Minecraft EULA' })])]),
			h('label', { class: 'inline' }, [smoke, 'Smoke test: start, run the commands, then stop automatically']), cmds, expect
		]);
		var clientBox = h('div', { class: 'rows' }, [h('label', {}, ['Player name', user])]);
		function sync() {
			serverBox.classList.toggle('hidden', side.value !== 'server');
			clientBox.classList.toggle('hidden', side.value !== 'client');
		}
		side.addEventListener('change', sync);
		modal({
			title: 'Launch options', testid: 'launch-options',
			render: function (b) {
				if (notice) {
					b.appendChild(h('div', { class: 'banner', text: notice }));
				}
				b.appendChild(h('label', {}, ['Run as', side]));
				b.appendChild(clientBox);
				b.appendChild(serverBox);
				b.appendChild(h('label', {}, ['Memory (optional)', mem]));
				sync();
			},
			buttons: [{ label: 'Cancel' }, { label: 'Save options', primary: true, testid: 'opt-save', onclick: function () {
				S.launchOpts = { side: side.value, username: user.value.trim() || 'Player', memory: mem.value.trim(), eula: eula.checked, smoke: smoke.checked, commands: cmds.value, expect: expect.value };
				saveOpts();
				toast('Launch options saved');
			} }]
		});
	}

	// ---- boot -----------------------------------------------------------------------------------------------

	async function route() {
		var m = /^#\/p\/([a-z][a-z0-9_]*)/.exec(location.hash);
		if (m) {
			if (S.p && S.p.id === m[1] && W) {
				return;
			}
			await openProject(m[1]);
		} else {
			await showHome();
		}
	}

	document.addEventListener('keydown', function (e) {
		if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 's' && S.p) {
			e.preventDefault();
			saveNow().then(function () {
				toast('Saved', 'ok');
			});
		}
	});
	window.addEventListener('beforeunload', function (e) {
		if (S.p && S.saveState !== 'saved') {
			e.preventDefault();
			e.returnValue = '';
		}
	});
	window.addEventListener('hashchange', route);

	(async function boot() {
		try {
			S.schema = await api('GET', '/api/schema');
		} catch (e) {
			APP.appendChild(h('div', { class: 'banner err', text: 'Could not load the editor schema: ' + e.message + '. Reload the page.' }));
			return;
		}
		refreshStatus(false);
		await route();
	})();

	window.LuaCraftEditor = { state: S };
})();
