/* A small dependency-free Lua code editor: a transparent <textarea> on top of a syntax-highlighted layer. */
(function () {
	'use strict';

	var KEYWORDS = new Set(['and', 'break', 'do', 'else', 'elseif', 'end', 'for', 'function', 'goto', 'if', 'in', 'local', 'not', 'or', 'repeat', 'return', 'then', 'until', 'while']);
	var CONSTANTS = new Set(['true', 'false', 'nil']);
	var BUILTINS = new Set(['luacraft', 'ctx', 'self', 'string', 'table', 'math', 'print', 'pairs', 'ipairs', 'tostring', 'tonumber', 'type', 'error', 'pcall', 'select', 'next', 'setmetatable', 'getmetatable', 'require', 'assert', 'unpack']);

	function esc(s) {
		return s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
	}

	/** Returns one HTML string per source line; tokens that span lines are closed and reopened per line. */
	function highlight(text) {
		var out = [];
		var cur = '';
		function emit(cls, s) {
			var parts = s.split('\n');
			for (var i = 0; i < parts.length; i++) {
				if (i > 0) {
					out.push(cur);
					cur = '';
				}
				if (parts[i] !== '') {
					cur += cls ? '<span class="' + cls + '">' + esc(parts[i]) + '</span>' : esc(parts[i]);
				}
			}
		}
		var i = 0;
		var n = text.length;
		while (i < n) {
			var c = text[i];
			var m;
			if (c === '-' && text[i + 1] === '-') {
				var long = /^--\[(=*)\[/.exec(text.slice(i, i + 40));
				if (long) {
					var close = ']' + long[1] + ']';
					var end = text.indexOf(close, i + long[0].length);
					end = end < 0 ? n : end + close.length;
					emit('tk-comment', text.slice(i, end));
					i = end;
				} else {
					var nl = text.indexOf('\n', i);
					nl = nl < 0 ? n : nl;
					emit('tk-comment', text.slice(i, nl));
					i = nl;
				}
			} else if (c === '"' || c === "'") {
				var j = i + 1;
				while (j < n && text[j] !== c && text[j] !== '\n') {
					if (text[j] === '\\') {
						j++;
					}
					j++;
				}
				j = Math.min(n, j + (text[j] === c ? 1 : 0));
				emit('tk-string', text.slice(i, j));
				i = j;
			} else if (c === '[' && (m = /^\[(=*)\[/.exec(text.slice(i, i + 40)))) {
				var closer = ']' + m[1] + ']';
				var e2 = text.indexOf(closer, i + m[0].length);
				e2 = e2 < 0 ? n : e2 + closer.length;
				emit('tk-string', text.slice(i, e2));
				i = e2;
			} else if (/[0-9]/.test(c) || (c === '.' && /[0-9]/.test(text[i + 1] || ''))) {
				m = /^(0[xX][0-9a-fA-F]+|\d*\.?\d+(?:[eE][+-]?\d+)?)/.exec(text.slice(i, i + 40));
				emit('tk-number', m[0]);
				i += m[0].length;
			} else if (/[A-Za-z_]/.test(c)) {
				m = /^[A-Za-z_][A-Za-z0-9_]*/.exec(text.slice(i, i + 80));
				var word = m[0];
				var cls = KEYWORDS.has(word) ? 'tk-keyword' : CONSTANTS.has(word) ? 'tk-const' : BUILTINS.has(word) ? 'tk-builtin' : '';
				if (!cls) {
					var k = i + word.length;
					while (text[k] === ' ') {
						k++;
					}
					if (text[k] === '(' || text[k] === '{' || text[k] === '"') {
						cls = 'tk-call';
					}
				}
				emit(cls, word);
				i += word.length;
			} else {
				var k2 = i + 1;
				while (k2 < n && !/[-"'\[0-9A-Za-z_.\n]/.test(text[k2])) {
					k2++;
				}
				emit('', text.slice(i, k2));
				i = k2;
			}
		}
		out.push(cur);
		return out;
	}

	/**
	 * create(container, options): options = { value, readOnly, onChange(text), minLines, maxLines, lineNumbers, firstLine }.
	 * Returns { getValue, setValue, setErrors(lines), setMarked(from, to), reveal(line), focus, destroy }.
	 */
	function create(container, options) {
		options = options || {};
		var lineNumbers = options.lineNumbers !== false;
		var root = document.createElement('div');
		root.className = 'le' + (options.readOnly ? ' le-readonly' : '') + (lineNumbers ? '' : ' le-nogutter');
		var gutter = document.createElement('div');
		gutter.className = 'le-gutter';
		var body = document.createElement('div');
		body.className = 'le-body';
		var layer = document.createElement('div');
		layer.className = 'le-layer';
		layer.setAttribute('aria-hidden', 'true');
		var ta = document.createElement('textarea');
		ta.className = 'le-input';
		ta.spellcheck = false;
		ta.setAttribute('autocapitalize', 'off');
		ta.setAttribute('autocomplete', 'off');
		ta.wrap = 'off';
		ta.readOnly = !!options.readOnly;
		if (options.ariaLabel) {
			ta.setAttribute('aria-label', options.ariaLabel);
		}
		if (options.testid) {
			ta.setAttribute('data-testid', options.testid);
		}
		body.appendChild(layer);
		body.appendChild(ta);
		if (lineNumbers) {
			root.appendChild(gutter);
		}
		root.appendChild(body);
		container.appendChild(root);

		var errors = new Set();
		var marked = null;
		var firstLine = options.firstLine || 1;
		var lineCount = 0;

		function lineHeightPx() {
			return parseFloat(getComputedStyle(ta).lineHeight) || 19;
		}

		function fit() {
			if (options.minLines || options.maxLines) {
				var lines = Math.max(lineCount, options.minLines || 1);
				if (options.maxLines) {
					lines = Math.min(lines, options.maxLines);
				}
				root.style.height = (lines * lineHeightPx() + 16 + 14) + 'px';
			}
		}

		function render() {
			var lines = highlight(ta.value);
			lineCount = lines.length;
			var html = '';
			var g = '';
			for (var i = 0; i < lines.length; i++) {
				var no = i + firstLine;
				var cls = 'l' + (errors.has(no) ? ' l-err' : '') + (marked && no >= marked[0] && no <= marked[1] ? ' l-mark' : '');
				html += '<div class="' + cls + '">' + (lines[i] === '' ? ' ' : lines[i]) + '</div>';
				g += '<div class="' + (errors.has(no) ? 'g-err' : '') + '">' + no + '</div>';
			}
			layer.innerHTML = html;
			gutter.innerHTML = g;
			fit();
			syncScroll();
		}

		function syncScroll() {
			layer.style.transform = 'translate(' + (-ta.scrollLeft) + 'px,' + (-ta.scrollTop) + 'px)';
			gutter.scrollTop = ta.scrollTop;
		}

		var changeTimer = null;
		ta.addEventListener('input', function () {
			render();
			if (options.onChange) {
				options.onChange(ta.value);
			}
		});
		ta.addEventListener('scroll', syncScroll);
		ta.addEventListener('keydown', function (e) {
			if (options.readOnly) {
				return;
			}
			var s = ta.selectionStart;
			var en = ta.selectionEnd;
			if (e.key === 'Tab' && !e.ctrlKey && !e.metaKey) {
				e.preventDefault();
				insert('\t', s, en);
			} else if (e.key === 'Enter' && !e.ctrlKey && !e.metaKey && s === en) {
				var lineStart = ta.value.lastIndexOf('\n', s - 1) + 1;
				var lead = /^[ \t]*/.exec(ta.value.slice(lineStart, s))[0];
				var before = ta.value.slice(lineStart, s).trim();
				if (/(\bthen|\bdo|\belse|\bfunction\s*\(.*\)|\brepeat|\{)$/.test(before)) {
					lead += '\t';
				}
				e.preventDefault();
				insert('\n' + lead, s, en);
			}
		});

		function insert(text, s, en) {
			ta.focus();
			if (!document.execCommand || !document.execCommand('insertText', false, text)) {
				ta.value = ta.value.slice(0, s) + text + ta.value.slice(en);
				ta.selectionStart = ta.selectionEnd = s + text.length;
				ta.dispatchEvent(new Event('input'));
			}
		}

		ta.value = options.value || '';
		render();

		return {
			el: root,
			textarea: ta,
			getValue: function () {
				return ta.value;
			},
			setValue: function (v) {
				v = v == null ? '' : v;
				if (ta.value !== v) {
					var top = ta.scrollTop;
					ta.value = v;
					render();
					ta.scrollTop = top;
					syncScroll();
				}
			},
			setErrors: function (lines) {
				errors = new Set(lines || []);
				render();
			},
			setMarked: function (from, to) {
				marked = from ? [from, to || from] : null;
				render();
			},
			reveal: function (line) {
				var y = (line - firstLine) * lineHeightPx();
				var h = ta.clientHeight;
				if (y < ta.scrollTop || y > ta.scrollTop + h - 3 * lineHeightPx()) {
					ta.scrollTop = Math.max(0, y - h / 3);
				}
				syncScroll();
			},
			focusLine: function (line) {
				var lines = ta.value.split('\n');
				var pos = 0;
				for (var i = 0; i < line - firstLine && i < lines.length; i++) {
					pos += lines[i].length + 1;
				}
				ta.focus();
				ta.setSelectionRange(pos, pos + (lines[line - firstLine] || '').length);
				this.reveal(line);
			},
			focus: function () {
				ta.focus();
			},
			destroy: function () {
				clearTimeout(changeTimer);
				root.remove();
			}
		};
	}

	window.LuaEditor = { create: create, highlight: highlight };
})();
