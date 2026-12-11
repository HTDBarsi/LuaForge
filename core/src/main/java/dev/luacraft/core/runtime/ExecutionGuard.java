package dev.luacraft.core.runtime;

/** Wall-clock budget for a single Lua call, enforced from a debug hook so endless loops cannot hang the game. */
final class ExecutionGuard {
	private long deadline = Long.MAX_VALUE;
	private boolean tripped;
	private int depth;

	void enter(long budgetMillis) {
		if (depth++ == 0) {
			deadline = System.nanoTime() + budgetMillis * 1_000_000L;
			tripped = false;
		}
	}

	void exit() {
		if (--depth == 0) {
			deadline = Long.MAX_VALUE;
		}
	}

	/** Called from the instruction hook; returns true once the budget is exhausted. */
	boolean check() {
		if (System.nanoTime() > deadline) {
			tripped = true;
			return true;
		}
		return false;
	}

	boolean tripped() {
		return tripped;
	}
}
