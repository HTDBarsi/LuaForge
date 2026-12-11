'use strict';
const { spawn } = require('child_process');
const fs = require('fs');
const os = require('os');
const path = require('path');
const zlib = require('zlib');

const root = path.resolve(__dirname, '..');
const isWindows = process.platform === 'win32';

/** Starts `luacraft editor` from the built distribution and resolves with { url, stop(), projects, home }. */
function startEditor({ home, projects, dist }) {
	dist = dist || process.env.LUACRAFT_DIST || path.join(root, 'build', 'dist', 'luacraft');
	const exe = path.join(dist, isWindows ? 'luacraft.cmd' : 'luacraft');
	if (!fs.existsSync(exe)) {
		throw new Error('Build the distribution first: ./gradlew dist (missing ' + exe + ')');
	}
	const args = ['editor', '--no-open', '--port', '0', '--projects', projects, '--home', home, '--json'];
	const child = isWindows ? spawn('cmd.exe', ['/c', exe, ...args], { stdio: ['ignore', 'pipe', 'pipe'] }) : spawn(exe, args, { stdio: ['ignore', 'pipe', 'pipe'] });
	return new Promise((resolve, reject) => {
		let buf = '';
		const timer = setTimeout(() => reject(new Error('editor did not start in 60s; output: ' + buf)), 60000);
		child.stdout.on('data', (d) => {
			buf += d;
			for (const line of buf.split(/\r?\n/)) {
				if (line.startsWith('{')) {
					try {
						const o = JSON.parse(line);
						if (o.event === 'editor') {
							clearTimeout(timer);
							resolve({ url: o.url, projects, home, stop: () => child.kill() });
							return;
						}
					} catch (e) { /* partial line */ }
				}
			}
		});
		child.stderr.on('data', (d) => { buf += d; });
		child.on('exit', (c) => reject(new Error('editor exited with ' + c + ': ' + buf)));
	});
}

function crc32(buf) {
	let c, crc = 0xffffffff;
	for (let n = 0; n < buf.length; n++) {
		c = (crc ^ buf[n]) & 0xff;
		for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
		crc = (crc >>> 8) ^ c;
	}
	return (crc ^ 0xffffffff) >>> 0;
}

/** A tiny RGBA PNG writer so tests can upload real PNG files. pixel(x, y) -> [r, g, b, a]. */
function png(w, h, pixel) {
	const raw = Buffer.alloc((w * 4 + 1) * h);
	for (let y = 0; y < h; y++) {
		raw[y * (w * 4 + 1)] = 0;
		for (let x = 0; x < w; x++) {
			const p = pixel(x, y);
			raw.set(p, y * (w * 4 + 1) + 1 + x * 4);
		}
	}
	const chunk = (type, data) => {
		const len = Buffer.alloc(4); len.writeUInt32BE(data.length);
		const td = Buffer.concat([Buffer.from(type), data]);
		const crc = Buffer.alloc(4); crc.writeUInt32BE(crc32(td));
		return Buffer.concat([len, td, crc]);
	};
	const ihdr = Buffer.alloc(13);
	ihdr.writeUInt32BE(w, 0); ihdr.writeUInt32BE(h, 4); ihdr[8] = 8; ihdr[9] = 6;
	return Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), chunk('IHDR', ihdr), chunk('IDAT', zlib.deflateSync(raw)), chunk('IEND', Buffer.alloc(0))]);
}

/** Adds a visible mouse pointer to the page so recordings show where the test clicks. */
async function addCursor(page) {
	await page.addInitScript(() => {
		window.addEventListener('DOMContentLoaded', () => {
			const dot = document.createElement('div');
			dot.style.cssText = 'position:fixed;z-index:2147483647;width:18px;height:18px;border-radius:50%;background:rgba(255,200,40,.85);border:2px solid #fff;box-shadow:0 0 6px #000;pointer-events:none;transform:translate(-50%,-50%);left:-50px;top:-50px;transition:left .06s,top .06s';
			document.body.appendChild(dot);
			document.addEventListener('mousemove', (e) => { dot.style.left = e.clientX + 'px'; dot.style.top = e.clientY + 'px'; }, true);
			document.addEventListener('mousedown', () => { dot.style.background = 'rgba(255,80,40,.95)'; }, true);
			document.addEventListener('mouseup', () => { dot.style.background = 'rgba(255,200,40,.85)'; }, true);
		});
	});
}

function tmpdir(prefix) {
	return fs.mkdtempSync(path.join(os.tmpdir(), prefix));
}

module.exports = { startEditor, png, addCursor, tmpdir, root };
