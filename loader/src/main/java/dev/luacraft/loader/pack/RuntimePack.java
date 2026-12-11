package dev.luacraft.loader.pack;

import dev.luacraft.core.assets.GeneratedPack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.AbstractPackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

/** Serves the generated assets and data of all Lua mods straight from memory. */
public final class RuntimePack implements PackResources {
	public static final String ID = "luacraft_runtime";
	public static final PackLocationInfo INFO = new PackLocationInfo(ID, Component.literal("LuaCraft mods"), PackSource.BUILT_IN, Optional.empty());

	private final GeneratedPack pack;

	public RuntimePack(GeneratedPack pack) {
		this.pack = pack;
	}

	private static String dir(PackType type) {
		return type.getDirectory() + "/";
	}

	@Override
	public IoSupplier<InputStream> getRootResource(String... elements) {
		return supplier(String.join("/", elements));
	}

	private IoSupplier<InputStream> supplier(String path) {
		byte[] b = pack.files.get(path);
		return b == null ? null : () -> new ByteArrayInputStream(b);
	}

	@Override
	public IoSupplier<InputStream> getResource(PackType type, Identifier id) {
		return supplier(dir(type) + id.getNamespace() + "/" + id.getPath());
	}

	@Override
	public void listResources(PackType type, String namespace, String prefix, ResourceOutput output) {
		String base = dir(type) + namespace + "/";
		String start = base + prefix;
		for (Map.Entry<String, byte[]> e : pack.files.entrySet()) {
			String path = e.getKey();
			if (path.startsWith(start)) {
				byte[] b = e.getValue();
				output.accept(Identifier.fromNamespaceAndPath(namespace, path.substring(base.length())), () -> new ByteArrayInputStream(b));
			}
		}
	}

	@Override
	public Set<String> getNamespaces(PackType type) {
		Set<String> out = new TreeSet<>();
		String d = dir(type);
		for (String path : pack.files.keySet()) {
			if (path.startsWith(d)) {
				int slash = path.indexOf('/', d.length());
				if (slash > 0) {
					out.add(path.substring(d.length(), slash));
				}
			}
		}
		return out;
	}

	@Override
	public <T> T getMetadataSection(MetadataSectionType<T> type) throws java.io.IOException {
		IoSupplier<InputStream> s = getRootResource(PACK_META);
		if (s == null) {
			return null;
		}
		try (InputStream in = s.get()) {
			return AbstractPackResources.getMetadataFromStream(type, in, INFO);
		}
	}

	@Override
	public PackLocationInfo location() {
		return INFO;
	}

	@Override
	public void close() {
	}
}
