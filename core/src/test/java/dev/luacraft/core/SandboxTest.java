package dev.luacraft.core;

import dev.luacraft.core.runtime.ModContext;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SandboxTest {
	@Test
	void dangerousGlobalsAreAbsent() throws Exception {
		TestSupport t = new TestSupport();
		ModContext c = t.run("sandbox", String.join("\n",
				"local bad = {}",
				"for _, n in ipairs({'io','os_execute','debug','luajava','package','dofile','loadfile','collectgarbage','coroutine','module'}) do",
				"  if _G[n] ~= nil then bad[#bad+1] = n end",
				"end",
				"if os.execute or os.exit or os.remove or os.getenv or os.rename or os.tmpname then bad[#bad+1] = 'os.*' end",
				"if string.dump then bad[#bad+1] = 'string.dump' end",
				"luacraft.log.info('bad=' .. table.concat(bad, ','))"));
		assertFalse(c.failed(), t.logs.toString());
		assertTrue(t.logged("bad=]") || t.logged("bad="), t.logs.toString());
		assertTrue(t.logs.stream().anyMatch(l -> l.endsWith("bad=")), t.logs.toString());
	}

	@Test
	void errorsNameModAndLine() throws Exception {
		TestSupport t = new TestSupport();
		ModContext c = t.run("errmod", "local x = 1\n\nerror('boom')\n");
		assertTrue(c.failed());
		assertTrue(t.logged("[errmod]"), t.logs.toString());
		assertTrue(t.logged("scripts/main.lua:3"), t.logs.toString());
		assertTrue(t.logged("boom"), t.logs.toString());
	}

	@Test
	void syntaxErrorsNameModAndLine() throws Exception {
		TestSupport t = new TestSupport();
		ModContext c = t.run("syntaxmod", "local x = \nlocal = 5\n");
		assertTrue(c.failed());
		assertTrue(t.logged("[syntaxmod]"), t.logs.toString());
		assertTrue(t.logged("scripts/main.lua:"), t.logs.toString());
	}

	@Test
	void infiniteLoopIsAborted() throws Exception {
		TestSupport t = new TestSupport();
		t.runtime.loadBudgetMillis = 300;
		long start = System.nanoTime();
		ModContext c = t.run("loopmod", "while true do end");
		assertTrue(c.failed());
		assertTrue((System.nanoTime() - start) / 1_000_000 < 5000, "should abort quickly");
		assertTrue(t.logged("time budget"), t.logs.toString());
	}

	@Test
	void pcallCannotSwallowTimeout() throws Exception {
		TestSupport t = new TestSupport();
		t.runtime.loadBudgetMillis = 300;
		long start = System.nanoTime();
		ModContext c = t.run("pcallloop", "while true do pcall(function() while true do end end) end");
		assertTrue(c.failed());
		assertTrue((System.nanoTime() - start) / 1_000_000 < 5000, "should abort quickly");
	}

	@Test
	void stringRepIsCapped() throws Exception {
		TestSupport t = new TestSupport();
		ModContext c = t.run("rep", "local s = string.rep('x', 1e9)");
		assertTrue(c.failed());
		assertTrue(t.logged("too large"), t.logs.toString());
	}

	@Test
	void requireIsRestrictedToTheMod() throws Exception {
		TestSupport t = new TestSupport();
		var src = new dev.luacraft.core.source.MemoryModSource("req")
				.put("scripts/main.lua", "local u = require('util'); log.info('v=' .. u.value); local ok, e = pcall(require, '../../etc/passwd'); log.info('ok=' .. tostring(ok))")
				.put("scripts/util.lua", "return {value = 42}");
		var mod = TestSupport.mod("req", src);
		ModContext c = t.runtime.create(mod);
		t.runtime.runEntrypoint(c, "main");
		assertFalse(c.failed(), t.logs.toString());
		assertTrue(t.logged("v=42"), t.logs.toString());
		assertTrue(t.logged("ok=false"), t.logs.toString());
	}

	@Test
	void modsDoNotShareGlobals() throws Exception {
		TestSupport t = new TestSupport();
		t.run("one", "shared = 'a'; string.upper = nil");
		ModContext c = t.run("two", "log.info('shared=' .. tostring(shared) .. ' upper=' .. type(string.upper))");
		assertFalse(c.failed(), t.logs.toString());
		assertTrue(t.logged("shared=nil upper=function"), t.logs.toString());
	}
}
