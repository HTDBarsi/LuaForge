package dev.luacraft.core.runtime;

import dev.luacraft.core.LuaCraft;
import dev.luacraft.core.api.LuaApi;
import dev.luacraft.core.bridge.ContentSink;
import dev.luacraft.core.bridge.GameHost;
import dev.luacraft.core.manifest.LuaMod;
import dev.luacraft.core.manifest.ModPaths;
import org.luaj.vm2.Globals;
import org.luaj.vm2.LoadState;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaFunction;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;
import org.luaj.vm2.compiler.LuaC;
import org.luaj.vm2.lib.Bit32Lib;
import org.luaj.vm2.lib.DebugLib;
import org.luaj.vm2.lib.PackageLib;
import org.luaj.vm2.lib.StringLib;
import org.luaj.vm2.lib.TableLib;
import org.luaj.vm2.lib.jse.JseBaseLib;
import org.luaj.vm2.lib.jse.JseMathLib;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The sandboxed Lua runtime shared by all mods. One LuaJ {@link Globals} holds the (never exposed) standard libraries;
 * every mod runs in its own environment table that contains only vetted functions. All Lua execution is serialised by
 * a lock (LuaJ is not thread-safe, and Minecraft may call from client and server threads) and bounded by a time budget.
 */
public final class LuaRuntime {
	private static final String[] SAFE_BASE = {
			"assert", "error", "ipairs", "next", "pairs", "rawequal", "rawget", "rawset", "select", "setmetatable",
			"tonumber", "tostring", "type"
	};
	private static final String[] SAFE_STRING = {
			"byte", "char", "find", "format", "gmatch", "gsub", "len", "lower", "match", "reverse", "sub", "upper"
	};
	private static final String[] SAFE_TABLE = {"concat", "insert", "pack", "remove", "sort", "unpack"};
	private static final int MAX_STRING_BYTES = 8 * 1024 * 1024;

	private final Globals globals;
	private final ExecutionGuard guard = new ExecutionGuard();
	private final ReentrantLock lock = new ReentrantLock();
	private final ModLogger logger;
	private final GameHost host;
	private final ContentSink sink;
	private final Map<String, ModContext> contexts = new LinkedHashMap<>();

	public final EventBus events = new EventBus();
	public final ContentRegistry content = new ContentRegistry();

	/** Time one Lua call (callback or entrypoint) may use, in milliseconds. */
	public long callBudgetMillis = 1000;
	public long loadBudgetMillis = 10_000;

	public LuaRuntime(ModLogger logger, GameHost host, ContentSink sink) {
		this.logger = logger;
		this.host = host;
		this.sink = sink;
		this.globals = new Globals();
		globals.load(new JseBaseLib());
		globals.load(new PackageLib());
		globals.load(new Bit32Lib());
		globals.load(new TableLib());
		globals.load(new StringLib());
		globals.load(new JseMathLib());
		LoadState.install(globals);
		LuaC.install(globals);
	}

	/**
	 * LuaJ only runs instruction hooks for closures whose environment is a {@link Globals}, so every mod environment
	 * is one. The debug library is loaded just to install the time-budget hook and is then hidden from scripts.
	 */
	private Globals newModEnvironment() {
		Globals env = new Globals();
		LuaTable pkg = new LuaTable();
		pkg.set("loaded", new LuaTable());
		env.set("package", pkg);
		env.load(new DebugLib());
		env.set("package", LuaValue.NIL);
		LuaValue hook = LuaFn.of("hook", a -> {
			if (guard.check()) {
				throw new LuaError("script took too long and was aborted (time budget exceeded)");
			}
			return LuaValue.NONE;
		});
		env.get("debug").get("sethook").invoke(LuaValue.varargsOf(hook, LuaValue.valueOf(""), LuaValue.valueOf(20_000)));
		env.set("debug", LuaValue.NIL);
		return env;
	}

	public ModLogger logger() {
		return logger;
	}

	public GameHost host() {
		return host;
	}

	public ContentSink sink() {
		return sink;
	}

	public List<ModContext> contexts() {
		return new ArrayList<>(contexts.values());
	}

	public ModContext context(String modId) {
		return contexts.get(modId);
	}

	/** Creates the sandbox environment for a mod. Does not run any script yet. */
	public ModContext create(LuaMod mod) {
		ModContext ctx = new ModContext(this, mod, newModEnvironment());
		contexts.put(mod.id(), ctx);
		LuaTable env = ctx.env;
		for (String name : SAFE_BASE) {
			env.set(name, globals.get(name));
		}
		env.set("_VERSION", "LuaCraft Lua 5.2 (LuaJ)");
		env.set("_G", env);
		env.set("pcall", pcall(ctx));
		env.set("xpcall", xpcall(ctx));
		env.set("getmetatable", LuaFn.of("getmetatable", a -> {
			LuaValue v = a.arg1();
			if (v.istable()) {
				LuaValue mt = v.getmetatable();
				return mt == null ? LuaValue.NIL : mt;
			}
			return LuaValue.NIL;
		}));
		env.set("print", LuaFn.of("print", a -> {
			StringBuilder sb = new StringBuilder();
			for (int i = 1; i <= a.narg(); i++) {
				if (i > 1) {
					sb.append('\t');
				}
				sb.append(a.arg(i).tojstring());
			}
			logger.info(mod.id(), sb.toString());
			return LuaValue.NONE;
		}));
		env.set("string", copyLib("string", SAFE_STRING));
		env.get("string").set("rep", LuaFn.of("rep", a -> {
			String s = a.checkjstring(1);
			int n = a.checkint(2);
			String sep = a.optjstring(3, "");
			long size = (long) Math.max(0, n) * (s.length() + sep.length());
			if (size > MAX_STRING_BYTES) {
				throw new LuaError("string.rep result too large (limit " + MAX_STRING_BYTES + " bytes)");
			}
			StringBuilder sb = new StringBuilder();
			for (int i = 0; i < n; i++) {
				if (i > 0) sb.append(sep);
				sb.append(s);
			}
			return LuaValue.valueOf(sb.toString());
		}));
		LuaTable table = copyLib("table", SAFE_TABLE);
		env.set("table", table);
		env.set("unpack", table.get("unpack"));
		env.set("math", copyAll(globals.get("math").checktable()));
		env.set("bit32", copyAll(globals.get("bit32").checktable()));
		env.set("os", osLib());
		env.set("require", require(ctx));
		env.set("load", load(ctx));
		env.set("luacraft", LuaApi.create(ctx));
		env.set("log", env.get("luacraft").get("log"));
		env.set("mod", env.get("luacraft").get("mod"));
		return ctx;
	}

	private LuaTable copyLib(String lib, String[] names) {
		LuaTable src = globals.get(lib).checktable();
		LuaTable out = new LuaTable();
		for (String n : names) {
			LuaValue v = src.get(n);
			if (!v.isnil()) {
				out.set(n, v);
			}
		}
		return out;
	}

	private static LuaTable copyAll(LuaTable src) {
		LuaTable out = new LuaTable();
		LuaValue k = LuaValue.NIL;
		while (true) {
			Varargs n = src.next(k);
			if ((k = n.arg1()).isnil()) {
				break;
			}
			out.set(k, n.arg(2));
		}
		return out;
	}

	private static LuaTable osLib() {
		LuaTable os = new LuaTable();
		os.set("time", LuaFn.of("time", a -> LuaValue.valueOf(System.currentTimeMillis() / 1000)));
		os.set("clock", LuaFn.of("clock", a -> LuaValue.valueOf(System.nanoTime() / 1e9)));
		os.set("difftime", LuaFn.of("difftime", a -> LuaValue.valueOf(a.checkdouble(1) - a.optdouble(2, 0))));
		os.set("date", LuaFn.of("date", a -> LuaValue.valueOf(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(java.time.LocalDateTime.now()))));
		return os;
	}

	private LuaValue pcall(ModContext ctx) {
		return LuaFn.of("pcall", a -> {
			LuaValue f = a.checkvalue(1);
			try {
				return LuaValue.varargsOf(LuaValue.TRUE, f.invoke(a.subargs(2)));
			} catch (LuaError e) {
				if (guard.tripped()) {
					throw e;
				}
				return LuaValue.varargsOf(LuaValue.FALSE, e.getMessageObject() == null ? LuaValue.valueOf(e.getMessage()) : e.getMessageObject());
			} catch (RuntimeException e) {
				return LuaValue.varargsOf(LuaValue.FALSE, LuaValue.valueOf(String.valueOf(e.getMessage())));
			}
		});
	}

	private LuaValue xpcall(ModContext ctx) {
		return LuaFn.of("xpcall", a -> {
			LuaValue f = a.checkvalue(1);
			LuaValue handler = a.checkvalue(2);
			try {
				return LuaValue.varargsOf(LuaValue.TRUE, f.invoke(a.subargs(3)));
			} catch (LuaError e) {
				if (guard.tripped()) {
					throw e;
				}
				LuaValue msg = e.getMessageObject() == null ? LuaValue.valueOf(e.getMessage()) : e.getMessageObject();
				return LuaValue.varargsOf(LuaValue.FALSE, handler.invoke(msg));
			}
		});
	}

	private LuaValue load(ModContext ctx) {
		return LuaFn.of("load", a -> {
			LuaValue chunk = a.arg1();
			String name = a.optjstring(2, "=(load)");
			String text;
			if (chunk.isstring()) {
				text = chunk.tojstring();
			} else if (chunk.isfunction()) {
				StringBuilder sb = new StringBuilder();
				while (true) {
					LuaValue piece = chunk.call();
					if (piece.isnil() || piece.tojstring().isEmpty()) {
						break;
					}
					sb.append(piece.tojstring());
				}
				text = sb.toString();
			} else {
				return LuaValue.varargsOf(LuaValue.NIL, LuaValue.valueOf("bad argument #1 to 'load' (string or function expected)"));
			}
			LuaTable env = a.arg(4).istable() ? a.arg(4).checktable() : ctx.env;
			try {
				return globals.load(text, name.startsWith("=") || name.startsWith("@") ? name.substring(1) : name, env);
			} catch (LuaError e) {
				return LuaValue.varargsOf(LuaValue.NIL, LuaValue.valueOf(String.valueOf(e.getMessage())));
			}
		});
	}

	private LuaValue require(ModContext ctx) {
		return LuaFn.of("require", a -> {
			String name = a.checkjstring(1);
			if (name.equals("luacraft")) {
				return ctx.env.get("luacraft");
			}
			if (!name.matches("[A-Za-z0-9_.\\-/]+")) {
				throw new LuaError("bad module name '" + name + "'");
			}
			String base = name.replace('.', '/');
			String[] candidates = {base + ".lua", base + "/init.lua", "scripts/" + base + ".lua", "scripts/" + base + "/init.lua"};
			for (String c : candidates) {
				if (ModPaths.normalize(c) != null && ctx.mod.source.exists(c)) {
					LuaValue cached = ctx.requireCache.get(c);
					if (cached != null) {
						if (cached == LuaValue.NONE) {
							throw new LuaError("loop or previous error loading module '" + name + "'");
						}
						return cached;
					}
					ctx.requireCache.put(c, LuaValue.NONE);
					LuaValue result = compile(ctx, c).invoke(LuaValue.valueOf(name)).arg1();
					if (result.isnil()) {
						result = LuaValue.TRUE;
					}
					ctx.requireCache.put(c, result);
					return result;
				}
			}
			throw new LuaError("module '" + name + "' not found in mod '" + ctx.id() + "' (tried: " + String.join(", ", candidates) + ")");
		});
	}

	/** Compiles a mod script into a function bound to the mod's environment. Chunk name is {@code modid:path}. */
	LuaFunction compile(ModContext ctx, String path) {
		String text;
		try {
			text = ctx.mod.source.readText(path);
		} catch (IOException e) {
			throw new LuaError("cannot read " + path + ": " + e.getMessage());
		}
		if (text.startsWith("\uFEFF")) {
			text = text.substring(1);
		}
		return (LuaFunction) globals.load(text, ctx.id() + ":" + path, ctx.env);
	}

	/**
	 * Invokes a Lua function under the lock and time budget.
	 *
	 * @throws ScriptError when the script raised an error
	 */
	public Varargs invoke(ModContext ctx, String label, LuaFunction fn, Varargs args) {
		lock.lock();
		guard.enter(ctx.phase != null ? loadBudgetMillis : callBudgetMillis);
		try {
			return fn.invoke(args);
		} catch (LuaError e) {
			throw new ScriptError(ctx.id(), describe(e), e);
		} catch (StackOverflowError e) {
			throw new ScriptError(ctx.id(), "stack overflow (infinite recursion?)", e);
		} catch (RuntimeException e) {
			throw new ScriptError(ctx.id(), "internal error: " + e, e);
		} finally {
			guard.exit();
			lock.unlock();
		}
	}

	private static String describe(LuaError e) {
		String m = e.getMessage();
		return m == null ? e.toString() : m;
	}

	/**
	 * Runs {@code entrypoint} ({@code main}, {@code client} or {@code server}) scripts of a mod.
	 *
	 * @return false if a script failed (the error has been logged)
	 */
	public boolean runEntrypoint(ModContext ctx, String entrypoint) {
		List<String> scripts = ctx.mod.manifest.entrypoints.get(entrypoint);
		if (scripts == null || ctx.failed()) {
			return true;
		}
		ctx.phase = entrypoint;
		try {
			for (String script : scripts) {
				try {
					LuaFunction fn = compile(ctx, script);
					invoke(ctx, entrypoint + " entrypoint " + script, fn, LuaValue.NONE);
				} catch (ScriptError e) {
					ctx.markFailed();
					logger.error(ctx.id(), "failed to run " + entrypoint + " script " + script + ": " + e.getMessage());
					return false;
				} catch (LuaError e) {
					ctx.markFailed();
					logger.error(ctx.id(), "failed to load " + script + ": " + describe(e));
					return false;
				}
			}
			return true;
		} finally {
			ctx.phase = null;
		}
	}

	/** Loads every mod and runs the given entrypoint, in order. */
	public void loadAll(List<LuaMod> mods, String entrypoint) {
		for (LuaMod mod : mods) {
			ModContext ctx = contexts.get(mod.id());
			if (ctx == null) {
				ctx = create(mod);
				logger.info("luacraft", "Loading Lua mod " + mod.manifest.name + " " + mod.manifest.version + " [" + mod.id() + "]");
			}
			runEntrypoint(ctx, entrypoint);
		}
	}

	public String version() {
		return LuaCraft.API_VERSION;
	}
}
