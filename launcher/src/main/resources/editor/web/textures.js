/* Pixel editor and placeholder texture generators. Everything is drawn into a plain RGBA buffer so the generators are
 * deterministic for a given seed and can be tested without a canvas. */
(function () {
	'use strict';

	// ---- helpers --------------------------------------------------------------------------------------------

	function hexToRgb(hex) {
		var m = /^#?([0-9a-f]{6})$/i.exec(hex || '');
		var v = m ? parseInt(m[1], 16) : 0x808080;
		return [(v >> 16) & 255, (v >> 8) & 255, v & 255];
	}

	function rgbToHex(c) {
		return '#' + c.map(function (v) {
			return Math.max(0, Math.min(255, Math.round(v))).toString(16).padStart(2, '0');
		}).join('');
	}

	function mix(a, b, t) {
		return [a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, a[2] + (b[2] - a[2]) * t];
	}

	function lighten(c, t) {
		return mix(c, [255, 255, 255], t);
	}

	function darken(c, t) {
		return mix(c, [0, 0, 0], t);
	}

	function rng(seed) {
		var s = (seed | 0) || 1;
		return function () {
			s ^= s << 13;
			s ^= s >>> 17;
			s ^= s << 5;
			return ((s >>> 0) % 100000) / 100000;
		};
	}

	function Canvas(w, h) {
		this.w = w;
		this.h = h;
		this.data = new Uint8ClampedArray(w * h * 4);
	}

	Canvas.prototype.set = function (x, y, c, a) {
		x = Math.round(x);
		y = Math.round(y);
		if (x < 0 || y < 0 || x >= this.w || y >= this.h) {
			return;
		}
		var i = (y * this.w + x) * 4;
		this.data[i] = c[0];
		this.data[i + 1] = c[1];
		this.data[i + 2] = c[2];
		this.data[i + 3] = a == null ? 255 : a;
	};

	Canvas.prototype.get = function (x, y) {
		if (x < 0 || y < 0 || x >= this.w || y >= this.h) {
			return null;
		}
		var i = (y * this.w + x) * 4;
		return [this.data[i], this.data[i + 1], this.data[i + 2], this.data[i + 3]];
	};

	Canvas.prototype.rect = function (x, y, w, h, c, a) {
		for (var j = 0; j < h; j++) {
			for (var i = 0; i < w; i++) {
				this.set(x + i, y + j, c, a);
			}
		}
	};

	Canvas.prototype.fillNoise = function (x, y, w, h, c, random, amount) {
		for (var j = 0; j < h; j++) {
			for (var i = 0; i < w; i++) {
				var t = (random() - 0.5) * 2 * amount;
				this.set(x + i, y + j, t >= 0 ? lighten(c, t) : darken(c, -t));
			}
		}
	};

	Canvas.prototype.outline = function (c) {
		var copy = new Uint8ClampedArray(this.data);
		var self = this;
		function solid(x, y) {
			return x >= 0 && y >= 0 && x < self.w && y < self.h && copy[(y * self.w + x) * 4 + 3] > 0;
		}
		for (var y = 0; y < this.h; y++) {
			for (var x = 0; x < this.w; x++) {
				if (!solid(x, y) && (solid(x + 1, y) || solid(x - 1, y) || solid(x, y + 1) || solid(x, y - 1))) {
					this.set(x, y, c);
				}
			}
		}
	};

	// ---- generators -----------------------------------------------------------------------------------------

	var GEM = [
		'................',
		'................',
		'.....oooooo.....',
		'....ohhhbbbo....',
		'...ohhhbbbbbo...',
		'..ohhbbbbbbbso..',
		'.oooooooooooooo.',
		'.obhhbbbbbbbbso.',
		'..obhbbbbbbbso..',
		'...obbbbbbbsso..',
		'....obbbbbsso...',
		'.....obbbsso....',
		'......obsso.....',
		'.......oso......',
		'........o.......',
		'................'
	];

	function drawAscii(cv, rows, palette) {
		for (var y = 0; y < rows.length && y < cv.h; y++) {
			for (var x = 0; x < rows[y].length && x < cv.w; x++) {
				var p = palette[rows[y][x]];
				if (p) {
					cv.set(x, y, p);
				}
			}
		}
	}

	function line(cv, x0, y0, x1, y1, c) {
		var dx = Math.abs(x1 - x0), dy = Math.abs(y1 - y0);
		var sx = x0 < x1 ? 1 : -1, sy = y0 < y1 ? 1 : -1;
		var err = dx - dy;
		for (;;) {
			cv.set(x0, y0, c);
			if (x0 === x1 && y0 === y1) {
				break;
			}
			var e2 = 2 * err;
			if (e2 > -dy) {
				err -= dy;
				x0 += sx;
			}
			if (e2 < dx) {
				err += dx;
				y0 += sy;
			}
		}
	}

	function itemShapes(cv, shape, base, accent, random) {
		var h = lighten(base, 0.45), s = darken(base, 0.3), o = darken(base, 0.62);
		var wood = [139, 98, 52], woodDark = [96, 66, 32];
		var cx = cv.w / 2 - 0.5, cy = cv.h / 2 - 0.5;
		if (shape === 'gem') {
			drawAscii(cv, GEM, { o: o, h: h, b: base, s: s });
		} else if (shape === 'ingot') {
			for (var y = 5; y <= 11; y++) {
				for (var x = 2; x <= 13; x++) {
					cv.set(x, y, y <= 7 ? h : y === 8 ? base : s);
				}
			}
			for (var i = 3; i <= 12; i++) {
				cv.set(i, 6, lighten(base, 0.65));
				cv.set(i, 9, base);
			}
			cv.rect(2, 5, 1, 7, lighten(base, 0.2));
			cv.outline(o);
		} else if (shape === 'orb') {
			for (var yy = 0; yy < cv.h; yy++) {
				for (var xx = 0; xx < cv.w; xx++) {
					var d = Math.hypot(xx - cx, yy - cy);
					if (d <= cv.w * 0.34) {
						var light = Math.hypot(xx - (cx - 2), yy - (cy - 2)) / (cv.w * 0.5);
						cv.set(xx, yy, light < 0.28 ? lighten(base, 0.7) : light < 0.5 ? h : light < 0.9 ? base : s);
					}
				}
			}
			cv.outline(o);
		} else if (shape === 'apple') {
			for (var ay = 0; ay < cv.h; ay++) {
				for (var ax = 0; ax < cv.w; ax++) {
					var ad = Math.hypot((ax - cx) * 1.05, ay - cy - 1);
					if (ad <= cv.w * 0.33) {
						cv.set(ax, ay, ax < cx - 2 && ay < cy ? h : ax > cx + 2 ? s : base);
					}
				}
			}
			cv.set(7, 2, wood); cv.set(7, 3, wood); cv.set(8, 3, woodDark);
			cv.set(9, 2, accent); cv.set(10, 2, accent); cv.set(10, 3, darken(accent, 0.2));
			cv.outline(o);
		} else if (shape === 'sword') {
			for (var t = 0; t < 9; t++) {
				var bx = 4 + t, by = 11 - t;
				cv.set(bx, by, lighten(base, 0.35)); cv.set(bx + 1, by, base); cv.set(bx, by + 1, s);
			}
			cv.set(13, 2, lighten(base, 0.5));
			line(cv, 3, 8, 7, 12, accent);
			line(cv, 4, 8, 8, 12, darken(accent, 0.25));
			line(cv, 1, 14, 4, 11, wood);
			line(cv, 2, 14, 5, 11, woodDark);
			cv.outline(o);
		} else if (shape === 'pickaxe') {
			line(cv, 2, 14, 11, 5, wood);
			line(cv, 3, 14, 12, 5, woodDark);
			var head = [[4, 4], [5, 3], [6, 2], [7, 2], [8, 2], [9, 2], [10, 3], [11, 4], [12, 5], [13, 7], [13, 8]];
			head.forEach(function (p, idx) {
				cv.set(p[0], p[1], idx < 5 ? lighten(base, 0.3) : base);
				cv.set(p[0], p[1] + 1, s);
			});
			cv.outline(o);
		} else if (shape === 'stick') {
			line(cv, 3, 13, 12, 4, wood);
			line(cv, 4, 13, 13, 4, woodDark);
			cv.outline(darken(woodDark, 0.5));
		} else { // dust
			for (var k = 0; k < 34; k++) {
				var dx = Math.floor(5 + random() * 6 + (random() - 0.5) * 3), dy = Math.floor(7 + random() * 6);
				cv.set(dx, dy, random() < 0.3 ? h : random() < 0.5 ? base : s);
			}
			cv.outline(o);
		}
	}

	function blockTexture(cv, preset, base, accent, random) {
		var w = cv.w, h = cv.h;
		if (preset === 'solid') {
			cv.fillNoise(0, 0, w, h, base, random, 0.1);
		} else if (preset === 'stone') {
			cv.fillNoise(0, 0, w, h, base, random, 0.12);
			for (var i = 0; i < 6; i++) {
				var x = Math.floor(random() * (w - 3)), y = Math.floor(random() * h);
				for (var k = 0; k < 3; k++) {
					cv.set(x + k, y, darken(base, 0.28));
				}
			}
		} else if (preset === 'ore') {
			var stone = [128, 128, 128];
			cv.fillNoise(0, 0, w, h, stone, random, 0.1);
			for (var b = 0; b < 6; b++) {
				var ox = 1 + Math.floor(random() * (w - 4)), oy = 1 + Math.floor(random() * (h - 4));
				var shape = [[0, 0], [1, 0], [0, 1], [1, 1], [2, 1]];
				shape.slice(0, 3 + Math.floor(random() * 3)).forEach(function (p) {
					cv.set(ox + p[0], oy + p[1], random() < 0.35 ? lighten(base, 0.45) : base);
				});
				cv.set(ox + 1, oy + 2, darken(base, 0.3));
			}
		} else if (preset === 'bricks') {
			var mortar = lighten(accent, 0.2);
			cv.rect(0, 0, w, h, mortar);
			var bh = Math.max(3, Math.round(h / 4));
			for (var row = 0; row * bh < h; row++) {
				var off = row % 2 ? Math.round(w / 4) : 0;
				for (var bx = -off; bx < w; bx += w / 2) {
					var c = random() < 0.5 ? base : mix(base, darken(base, 0.18), random());
					cv.rect(Math.round(bx) + 1, row * bh + 1, Math.round(w / 2) - 1, bh - 1, c);
				}
			}
		} else if (preset === 'planks') {
			var rows = 4, ph = Math.floor(h / rows);
			for (var r = 0; r < rows; r++) {
				var shade = mix(base, darken(base, 0.18), random());
				cv.fillNoise(0, r * ph, w, ph - 1, shade, random, 0.04);
				cv.rect(0, r * ph + ph - 1, w, 1, darken(base, 0.35));
				cv.set(Math.floor(random() * w), r * ph + 1, darken(base, 0.3));
			}
		} else if (preset === 'frame') {
			cv.fillNoise(0, 0, w, h, base, random, 0.08);
			cv.rect(0, 0, w, 1, darken(base, 0.4)); cv.rect(0, h - 1, w, 1, darken(base, 0.4));
			cv.rect(0, 0, 1, h, darken(base, 0.4)); cv.rect(w - 1, 0, 1, h, darken(base, 0.4));
			cv.rect(1, 1, w - 2, 1, lighten(base, 0.3)); cv.rect(1, 1, 1, h - 2, lighten(base, 0.3));
		} else if (preset === 'glass') {
			for (var gx = 0; gx < w; gx++) {
				cv.set(gx, 0, base); cv.set(gx, h - 1, base);
			}
			for (var gy = 0; gy < h; gy++) {
				cv.set(0, gy, base); cv.set(w - 1, gy, base);
			}
			[[2, 2], [3, 3], [2, 4], [4, 2]].forEach(function (p) {
				cv.set(p[0], p[1], lighten(base, 0.7));
			});
		} else if (preset === 'grass') {
			cv.fillNoise(0, 0, w, h, base, random, 0.1);
			for (var d = 0; d < 14; d++) {
				cv.set(Math.floor(random() * w), Math.floor(random() * h), darken(base, 0.25));
			}
		} else { // checker
			for (var cy = 0; cy < h; cy++) {
				for (var cx = 0; cx < w; cx++) {
					cv.set(cx, cy, ((cx >> 2) + (cy >> 2)) % 2 ? base : accent);
				}
			}
		}
	}

	function entityTexture(cv, base, accent, random, baseModel) {
		var skin = base, cloth = accent, eye = [255, 255, 255];
		if (baseModel === 'humanoid' || cv.h >= 64) {
			cv.fillNoise(0, 0, 32, 16, skin, random, 0.07);
			cv.fillNoise(16, 16, 24, 16, cloth, random, 0.07);
			cv.fillNoise(40, 16, 16, 16, skin, random, 0.07);
			cv.fillNoise(32, 48, 16, 16, skin, random, 0.07);
			cv.fillNoise(0, 16, 16, 16, darken(cloth, 0.2), random, 0.07);
			cv.fillNoise(16, 48, 16, 16, darken(cloth, 0.2), random, 0.07);
			cv.rect(9, 11, 2, 1, eye); cv.rect(13, 11, 2, 1, eye);
			cv.rect(10, 11, 1, 1, [20, 20, 20]); cv.rect(14, 11, 1, 1, [20, 20, 20]);
			cv.rect(10, 14, 4, 1, darken(skin, 0.5));
			cv.rect(20, 20, 8, 1, darken(cloth, 0.3));
		} else {
			cv.fillNoise(0, 0, cv.w, cv.h, skin, random, 0.08);
			cv.fillNoise(16, 8, 24, 12, cloth, random, 0.08);
			[[9, 10], [13, 10], [34, 8], [38, 8]].forEach(function (p) {
				cv.rect(p[0], p[1], 2, 2, eye);
				cv.set(p[0] + 1, p[1] + 1, [20, 20, 20]);
			});
		}
	}

	var PRESETS = {
		item: [
			{ id: 'gem', label: 'Gem' }, { id: 'ingot', label: 'Ingot' }, { id: 'orb', label: 'Orb / pearl' }, { id: 'apple', label: 'Fruit' },
			{ id: 'sword', label: 'Sword' }, { id: 'pickaxe', label: 'Pickaxe' }, { id: 'stick', label: 'Stick' }, { id: 'dust', label: 'Dust' }
		],
		block: [
			{ id: 'stone', label: 'Stone' }, { id: 'ore', label: 'Ore (stone + coloured veins)' }, { id: 'solid', label: 'Solid colour' }, { id: 'bricks', label: 'Bricks' },
			{ id: 'planks', label: 'Planks' }, { id: 'frame', label: 'Bordered tile' }, { id: 'glass', label: 'Glass' }, { id: 'grass', label: 'Grass' }, { id: 'checker', label: 'Checkerboard' }
		],
		entity: [{ id: 'skin', label: 'Creature skin (face + clothes)' }]
	};

	/** Returns a {w,h,data} buffer. */
	function generate(kind, preset, w, h, baseHex, accentHex, seed, baseModel) {
		var cv = new Canvas(w, h);
		var random = rng(seed || 1);
		var base = hexToRgb(baseHex), accent = hexToRgb(accentHex || '#888888');
		if (kind === 'item') {
			itemShapes(cv, preset, base, accent, random);
		} else if (kind === 'block') {
			blockTexture(cv, preset, base, accent, random);
		} else {
			entityTexture(cv, base, accent, random, baseModel);
		}
		return cv;
	}

	var SIZES = { item: [16, 16], block: [16, 16], 'entity:humanoid': [64, 64], 'entity:spider': [64, 32], 'entity:pig': [64, 32] };

	function sizeFor(kind, base) {
		return (kind === 'entity' ? SIZES['entity:' + (base || 'humanoid')] : SIZES[kind]) || [16, 16];
	}

	// ---- editor dialog --------------------------------------------------------------------------------------

	var BASE_PALETTE = ['#000000', '#3f3f3f', '#7f7f7f', '#bfbfbf', '#ffffff', '#8b0000', '#d32f2f', '#ff8a65', '#ff9800', '#ffd54f', '#fff176', '#aed581', '#4caf50', '#1b5e20', '#26c6da', '#1565c0', '#7e57c2', '#ec407a', '#8d6e63', '#4e342e'];

	function el(tag, attrs, children) {
		var e = document.createElement(tag);
		Object.keys(attrs || {}).forEach(function (k) {
			if (k === 'text') {
				e.textContent = attrs[k];
			} else if (k === 'class') {
				e.className = attrs[k];
			} else if (k.indexOf('on') === 0) {
				e.addEventListener(k.slice(2), attrs[k]);
			} else {
				e.setAttribute(k, attrs[k]);
			}
		});
		(children || []).forEach(function (c) {
			e.appendChild(typeof c === 'string' ? document.createTextNode(c) : c);
		});
		return e;
	}

	/**
	 * open({ title, kind, base, name, existingUrl, onSave(blob, name) }) shows the pixel editor.
	 * Returns { close }.
	 */
	function open(opts) {
		var size = sizeFor(opts.kind, opts.base);
		var W = size[0], H = size[1];
		var zoom = W >= 64 ? 8 : 20;
		var cv = new Canvas(W, H);
		var undo = [], redo = [];
		var tool = 'pencil', color = '#c0392b', mirror = false, grid = true;
		var seed = 1 + Math.floor(Math.random() * 9999);
		var recent = [];

		var root = document.getElementById('modal-root');
		var backdrop = el('div', { class: 'modal-backdrop', 'data-testid': 'texture-dialog' });
		var dlg = el('div', { class: 'modal texture-modal', role: 'dialog', 'aria-modal': 'true', 'aria-label': opts.title || 'Texture editor' });
		backdrop.appendChild(dlg);

		var main = el('canvas', { class: 'px-canvas', width: String(W * zoom), height: String(H * zoom), 'data-testid': 'pixel-canvas' });
		var mctx = main.getContext('2d');
		var off = document.createElement('canvas');
		off.width = W;
		off.height = H;
		var octx = off.getContext('2d');
		var prev1 = el('canvas', { class: 'px-prev', width: String(W), height: String(H) });
		var prev4 = el('canvas', { class: 'px-prev', width: String(W * (W >= 64 ? 2 : 4)), height: String(H * (W >= 64 ? 2 : 4)) });

		function paint() {
			octx.putImageData(new ImageData(new Uint8ClampedArray(cv.data), W, H), 0, 0);
			mctx.imageSmoothingEnabled = false;
			mctx.clearRect(0, 0, main.width, main.height);
			var cs = zoom / 2;
			for (var y = 0; y < H * 2; y++) {
				for (var x = 0; x < W * 2; x++) {
					mctx.fillStyle = (x + y) % 2 ? '#2b3140' : '#394055';
					mctx.fillRect(x * cs, y * cs, cs, cs);
				}
			}
			mctx.drawImage(off, 0, 0, main.width, main.height);
			if (grid) {
				mctx.strokeStyle = 'rgba(255,255,255,0.10)';
				mctx.lineWidth = 1;
				mctx.beginPath();
				var step = W >= 64 ? 8 : 1;
				for (var gx = 0; gx <= W; gx += step) {
					mctx.moveTo(gx * zoom + 0.5, 0);
					mctx.lineTo(gx * zoom + 0.5, main.height);
				}
				for (var gy = 0; gy <= H; gy += step) {
					mctx.moveTo(0, gy * zoom + 0.5);
					mctx.lineTo(main.width, gy * zoom + 0.5);
				}
				mctx.stroke();
			}
			[prev1, prev4].forEach(function (p) {
				var c = p.getContext('2d');
				c.imageSmoothingEnabled = false;
				c.clearRect(0, 0, p.width, p.height);
				c.drawImage(off, 0, 0, p.width, p.height);
			});
		}

		function snapshot() {
			undo.push(new Uint8ClampedArray(cv.data));
			if (undo.length > 60) {
				undo.shift();
			}
			redo = [];
		}

		function applyData(d) {
			cv.data = new Uint8ClampedArray(d);
			paint();
		}

		function cellAt(ev) {
			var r = main.getBoundingClientRect();
			var x = Math.floor((ev.clientX - r.left) / r.width * W);
			var y = Math.floor((ev.clientY - r.top) / r.height * H);
			return [Math.max(0, Math.min(W - 1, x)), Math.max(0, Math.min(H - 1, y))];
		}

		function plot(x, y) {
			var targets = [[x, y]];
			if (mirror) {
				targets.push([W - 1 - x, y]);
			}
			targets.forEach(function (t) {
				if (tool === 'eraser') {
					cv.set(t[0], t[1], [0, 0, 0], 0);
				} else {
					cv.set(t[0], t[1], hexToRgb(color));
				}
			});
		}

		function fill(x, y) {
			var target = cv.get(x, y);
			var repl = tool === 'eraser' ? [0, 0, 0, 0] : hexToRgb(color).concat([255]);
			if (!target || target.join() === repl.join()) {
				return;
			}
			var stack = [[x, y]];
			while (stack.length) {
				var p = stack.pop();
				var c = cv.get(p[0], p[1]);
				if (!c || c.join() !== target.join()) {
					continue;
				}
				cv.set(p[0], p[1], repl, repl[3]);
				stack.push([p[0] + 1, p[1]], [p[0] - 1, p[1]], [p[0], p[1] + 1], [p[0], p[1] - 1]);
			}
		}

		var drawing = false, last = null;
		main.addEventListener('pointerdown', function (ev) {
			ev.preventDefault();
			var c = cellAt(ev);
			if (tool === 'picker') {
				var px = cv.get(c[0], c[1]);
				if (px && px[3] > 0) {
					setColor(rgbToHex(px));
					setTool('pencil');
				}
				return;
			}
			snapshot();
			if (tool === 'fill') {
				fill(c[0], c[1]);
				paint();
				return;
			}
			main.setPointerCapture(ev.pointerId);
			drawing = true;
			last = c;
			plot(c[0], c[1]);
			paint();
		});
		main.addEventListener('pointermove', function (ev) {
			var c = cellAt(ev);
			status.textContent = 'x ' + c[0] + ', y ' + c[1];
			if (!drawing) {
				return;
			}
			var dx = Math.abs(c[0] - last[0]), dy = Math.abs(c[1] - last[1]);
			var sx = last[0] < c[0] ? 1 : -1, sy = last[1] < c[1] ? 1 : -1;
			var err = dx - dy, x = last[0], y = last[1];
			for (;;) {
				plot(x, y);
				if (x === c[0] && y === c[1]) {
					break;
				}
				var e2 = 2 * err;
				if (e2 > -dy) {
					err -= dy;
					x += sx;
				}
				if (e2 < dx) {
					err += dx;
					y += sy;
				}
			}
			last = c;
			paint();
		});
		function endDraw() {
			if (drawing) {
				drawing = false;
				rememberColor();
			}
		}
		main.addEventListener('pointerup', endDraw);
		main.addEventListener('pointercancel', endDraw);

		// ---- controls ---------------------------------------------------------------------------------------

		var status = el('span', { class: 'muted small', text: ' ' });
		var colorInput = el('input', { type: 'color', value: color, 'aria-label': 'Drawing colour', 'data-testid': 'px-color' });
		var swatches = el('div', { class: 'swatches' });
		var recentBox = el('div', { class: 'swatches' });

		function setColor(c) {
			color = c;
			colorInput.value = c;
		}

		function rememberColor() {
			recent = [color].concat(recent.filter(function (c) {
				return c !== color;
			})).slice(0, 10);
			recentBox.innerHTML = '';
			recent.forEach(function (c) {
				recentBox.appendChild(swatch(c));
			});
		}

		function swatch(c) {
			var b = el('button', { type: 'button', class: 'swatch', title: c, 'aria-label': 'Colour ' + c, onclick: function () {
				setColor(c);
				if (tool === 'eraser') {
					setTool('pencil');
				}
			} });
			b.style.background = c;
			return b;
		}

		BASE_PALETTE.forEach(function (c) {
			swatches.appendChild(swatch(c));
		});
		colorInput.addEventListener('input', function () {
			color = colorInput.value;
		});

		var toolButtons = {};
		var toolbar = el('div', { class: 'px-toolbar' });
		[['pencil', 'Pencil (B)'], ['eraser', 'Eraser (E)'], ['fill', 'Fill (G)'], ['picker', 'Pick colour (I)']].forEach(function (t) {
			var b = el('button', { type: 'button', class: 'btn small tool', text: t[1], 'data-testid': 'tool-' + t[0], onclick: function () {
				setTool(t[0]);
			} });
			toolButtons[t[0]] = b;
			toolbar.appendChild(b);
		});
		function setTool(t) {
			tool = t;
			Object.keys(toolButtons).forEach(function (k) {
				toolButtons[k].classList.toggle('active', k === t);
			});
		}
		setTool('pencil');

		var mirrorBox = el('input', { type: 'checkbox', onchange: function () {
			mirror = mirrorBox.checked;
		} });
		var gridBox = el('input', { type: 'checkbox', checked: 'checked', onchange: function () {
			grid = gridBox.checked;
			paint();
		} });
		toolbar.appendChild(el('label', { class: 'inline' }, [mirrorBox, ' Mirror']));
		toolbar.appendChild(el('label', { class: 'inline' }, [gridBox, ' Grid']));
		toolbar.appendChild(el('button', { type: 'button', class: 'btn small', text: 'Undo', onclick: doUndo }));
		toolbar.appendChild(el('button', { type: 'button', class: 'btn small', text: 'Redo', onclick: doRedo }));
		toolbar.appendChild(el('button', { type: 'button', class: 'btn small', text: 'Clear', onclick: function () {
			snapshot();
			cv.data.fill(0);
			paint();
		} }));

		function doUndo() {
			if (undo.length) {
				redo.push(new Uint8ClampedArray(cv.data));
				applyData(undo.pop());
			}
		}

		function doRedo() {
			if (redo.length) {
				undo.push(new Uint8ClampedArray(cv.data));
				applyData(redo.pop());
			}
		}

		// generator
		var presetSel = el('select', { 'data-testid': 'gen-preset', 'aria-label': 'Generator preset' });
		(PRESETS[opts.kind] || PRESETS.item).forEach(function (p) {
			presetSel.appendChild(el('option', { value: p.id, text: p.label }));
		});
		var baseColor = el('input', { type: 'color', value: opts.kind === 'block' ? '#6d6d6d' : opts.kind === 'entity' ? '#5a8f4e' : '#d6293a', 'aria-label': 'Base colour', 'data-testid': 'gen-base' });
		var accentColor = el('input', { type: 'color', value: opts.kind === 'entity' ? '#3b5bdb' : '#8b6b3e', 'aria-label': 'Accent colour', 'data-testid': 'gen-accent' });
		function runGenerator(rerollSeed) {
			if (rerollSeed) {
				seed = 1 + Math.floor(Math.random() * 99999);
			}
			snapshot();
			cv = generate(opts.kind, presetSel.value, W, H, baseColor.value, accentColor.value, seed, opts.base);
			paint();
		}
		var genBox = el('div', { class: 'gen-box' }, [
			el('h4', { text: 'Generate a placeholder' }),
			el('div', { class: 'row' }, [presetSel]),
			el('div', { class: 'row' }, [el('label', { class: 'inline' }, ['Base ', baseColor]), el('label', { class: 'inline' }, ['Accent ', accentColor])]),
			el('div', { class: 'row' }, [
				el('button', { type: 'button', class: 'btn small primary', text: 'Generate', 'data-testid': 'gen-apply', onclick: function () {
					runGenerator(false);
				} }),
				el('button', { type: 'button', class: 'btn small', text: 'Randomise', 'data-testid': 'gen-random', onclick: function () {
					runGenerator(true);
				} })
			])
		]);

		var fileInput = el('input', { type: 'file', accept: 'image/png', class: 'hidden', 'data-testid': 'texture-import' });
		fileInput.addEventListener('change', function () {
			var f = fileInput.files[0];
			if (!f) {
				return;
			}
			var url = URL.createObjectURL(f);
			loadImage(url, true).then(function () {
				URL.revokeObjectURL(url);
			});
			fileInput.value = '';
		});

		function loadImage(url, stretch) {
			return new Promise(function (resolve) {
				var img = new Image();
				img.onload = function () {
					if (stretch !== undefined) {
						snapshot();
					}
					var t = document.createElement('canvas');
					t.width = W;
					t.height = H;
					var tc = t.getContext('2d');
					tc.imageSmoothingEnabled = false;
					tc.drawImage(img, 0, 0, W, H);
					cv.data = new Uint8ClampedArray(tc.getImageData(0, 0, W, H).data);
					paint();
					resolve(true);
				};
				img.onerror = function () {
					resolve(false);
				};
				img.src = url;
			});
		}

		var nameInput = el('input', { type: 'text', value: opts.name || '', 'aria-label': 'Texture file name', 'data-testid': 'texture-name', pattern: '[a-z0-9_]+' });
		var errorBox = el('div', { class: 'error-text', role: 'alert' });

		function close() {
			document.removeEventListener('keydown', onKey, true);
			backdrop.remove();
		}

		function save() {
			var name = nameInput.value.trim();
			if (!/^[a-z0-9_]{1,64}$/.test(name)) {
				errorBox.textContent = 'Use lowercase letters, digits and underscores for the file name.';
				return;
			}
			octx.putImageData(new ImageData(new Uint8ClampedArray(cv.data), W, H), 0, 0);
			off.toBlob(function (blob) {
				Promise.resolve(opts.onSave(blob, name)).then(function () {
					close();
				}, function (e) {
					errorBox.textContent = String(e && e.message || e);
				});
			}, 'image/png');
		}

		function onKey(ev) {
			if (ev.target && /^(INPUT|SELECT|TEXTAREA)$/.test(ev.target.tagName) && ev.target.type !== 'color' && ev.target.type !== 'checkbox') {
				if (ev.key === 'Escape') {
					close();
				}
				return;
			}
			if (ev.key === 'Escape') {
				close();
			} else if ((ev.ctrlKey || ev.metaKey) && ev.key.toLowerCase() === 'z') {
				ev.preventDefault();
				ev.shiftKey ? doRedo() : doUndo();
			} else if (!ev.ctrlKey && !ev.metaKey) {
				var map = { b: 'pencil', e: 'eraser', g: 'fill', i: 'picker' };
				if (map[ev.key.toLowerCase()]) {
					setTool(map[ev.key.toLowerCase()]);
				}
			}
		}
		document.addEventListener('keydown', onKey, true);

		var left = el('div', { class: 'px-left' }, [toolbar, el('div', { class: 'px-stage' }, [main]), status]);
		var right = el('div', { class: 'px-right' }, [
			el('h4', { text: 'Colour' }),
			el('div', { class: 'row' }, [colorInput, el('span', { class: 'muted small', text: 'Recent' })]),
			recentBox,
			swatches,
			genBox,
			el('div', { class: 'row' }, [
				el('button', { type: 'button', class: 'btn small', text: 'Import PNG...', onclick: function () {
					fileInput.click();
				} }),
				fileInput
			]),
			el('h4', { text: 'Preview' }),
			el('div', { class: 'preview-row' }, [prev1, prev4])
		]);
		dlg.appendChild(el('div', { class: 'modal-head' }, [
			el('h3', { text: (opts.title || 'Texture') + ' (' + W + 'x' + H + ')' }),
			el('button', { type: 'button', class: 'btn icon', 'aria-label': 'Close', text: 'x', onclick: close })
		]));
		dlg.appendChild(el('div', { class: 'px-body' }, [left, right]));
		dlg.appendChild(el('div', { class: 'modal-foot' }, [
			el('label', { class: 'inline grow' }, ['File name ', nameInput, el('span', { class: 'muted small', text: '.png' })]),
			errorBox,
			el('button', { type: 'button', class: 'btn', text: 'Cancel', onclick: close }),
			el('button', { type: 'button', class: 'btn primary', text: 'Save texture', 'data-testid': 'texture-save', onclick: save })
		]));
		root.appendChild(backdrop);
		paint();
		rememberColor();
		if (opts.existingUrl) {
			loadImage(opts.existingUrl).then(function (ok) {
				if (!ok) {
					paint();
				}
			});
		}
		return { close: close };
	}

	window.LCTextures = { open: open, generate: generate, presets: PRESETS, sizeFor: sizeFor, hexToRgb: hexToRgb };
})();
