package dev.luacraft.core.manifest;

import dev.luacraft.core.source.ModSource;

/** A discovered mod: manifest plus its files. */
public final class LuaMod {
	public final ModManifest manifest;
	public final ModSource source;

	public LuaMod(ModManifest manifest, ModSource source) {
		this.manifest = manifest;
		this.source = source;
	}

	public String id() {
		return manifest.id;
	}

	@Override
	public String toString() {
		return manifest.id + "@" + manifest.version + " (" + source.describe() + ")";
	}
}
