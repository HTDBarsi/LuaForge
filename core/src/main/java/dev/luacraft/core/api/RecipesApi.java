package dev.luacraft.core.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.luacraft.core.runtime.ContentRegistry;
import dev.luacraft.core.runtime.LuaFn;
import dev.luacraft.core.runtime.LuaOpts;
import dev.luacraft.core.runtime.ModContext;
import org.luaj.vm2.LuaError;
import org.luaj.vm2.LuaTable;
import org.luaj.vm2.LuaValue;
import org.luaj.vm2.Varargs;

import java.util.List;

/** {@code luacraft.recipes}: generates data-pack recipe JSON. */
final class RecipesApi {
	private RecipesApi() { }

	static LuaTable create(ModContext ctx) {
		LuaTable t = new LuaTable();
		t.set("shaped", LuaFn.of("recipes.shaped", a -> {
			String id = a.checkjstring(1);
			String context = "recipes.shaped('" + id + "')";
			Ids.checkLocal(context, id);
			LuaOpts o = new LuaOpts(context, a.arg(2));
			JsonObject j = new JsonObject();
			j.addProperty("type", "minecraft:crafting_shaped");
			j.addProperty("category", "misc");
			List<String> pattern = o.strings("pattern");
			if (pattern.isEmpty() || pattern.size() > 3) {
				throw o.error("pattern", "must be 1 to 3 strings of up to 3 characters");
			}
			JsonArray pa = new JsonArray();
			for (String row : pattern) {
				if (row.isEmpty() || row.length() > 3 || row.length() != pattern.get(0).length()) {
					throw o.error("pattern", "rows must be 1 to 3 characters and equally long");
				}
				pa.add(row);
			}
			j.add("pattern", pa);
			LuaTable key = o.table("key");
			if (key == null) {
				throw o.error("key", "is required (map of pattern character to item id)");
			}
			JsonObject keys = new JsonObject();
			LuaValue k = LuaValue.NIL;
			while (true) {
				Varargs n = key.next(k);
				if ((k = n.arg1()).isnil()) {
					break;
				}
				String ch = k.tojstring();
				if (ch.length() != 1) {
					throw o.error("key", "keys must be single characters, got '" + ch + "'");
				}
				keys.addProperty(ch, Ids.reference(context, "key." + ch, n.arg(2).tojstring()));
			}
			for (String row : pattern) {
				for (char c : row.toCharArray()) {
					if (c != ' ' && !keys.has(String.valueOf(c))) {
						throw o.error("key", "has no entry for pattern character '" + c + "'");
					}
				}
			}
			j.add("key", keys);
			j.add("result", result(context, o));
			finish(ctx, context, o, id, j);
			return LuaValue.NONE;
		}));
		t.set("shapeless", LuaFn.of("recipes.shapeless", a -> {
			String id = a.checkjstring(1);
			String context = "recipes.shapeless('" + id + "')";
			Ids.checkLocal(context, id);
			LuaOpts o = new LuaOpts(context, a.arg(2));
			JsonObject j = new JsonObject();
			j.addProperty("type", "minecraft:crafting_shapeless");
			j.addProperty("category", "misc");
			List<String> ing = o.strings("ingredients");
			if (ing.isEmpty() || ing.size() > 9) {
				throw o.error("ingredients", "must list 1 to 9 item ids");
			}
			JsonArray arr = new JsonArray();
			for (String s : ing) {
				arr.add(Ids.reference(context, "ingredients", s));
			}
			j.add("ingredients", arr);
			j.add("result", result(context, o));
			finish(ctx, context, o, id, j);
			return LuaValue.NONE;
		}));
		t.set("smelting", LuaFn.of("recipes.smelting", a -> {
			String id = a.checkjstring(1);
			String context = "recipes.smelting('" + id + "')";
			Ids.checkLocal(context, id);
			LuaOpts o = new LuaOpts(context, a.arg(2));
			String kind = o.oneOf("kind", "smelting", "smelting", "blasting", "smoking", "campfire_cooking");
			JsonObject j = new JsonObject();
			j.addProperty("type", "minecraft:" + kind);
			j.addProperty("category", "misc");
			j.addProperty("ingredient", Ids.reference(context, "input", o.requireStr("input")));
			JsonObject res = new JsonObject();
			res.addProperty("id", Ids.reference(context, "result", o.requireStr("result")));
			j.add("result", res);
			j.addProperty("experience", o.number("experience", 0.1, 0, 100));
			int defTime = kind.equals("smelting") ? 200 : kind.equals("campfire_cooking") ? 600 : 100;
			j.addProperty("cookingtime", o.integer("time", defTime, 1, 72_000));
			finish(ctx, context, o, id, j);
			return LuaValue.NONE;
		}));
		return t;
	}

	private static JsonObject result(String context, LuaOpts o) {
		JsonObject res = new JsonObject();
		res.addProperty("id", Ids.reference(context, "result", o.requireStr("result")));
		int count = o.integer("count", 1, 1, 64);
		if (count != 1) {
			res.addProperty("count", count);
		}
		return res;
	}

	private static void finish(ModContext ctx, String context, LuaOpts o, String id, JsonObject json) {
		o.warnUnknown(ctx.runtime().logger(), ctx.id());
		for (ContentRegistry.RecipeDef r : ctx.runtime().content.recipes) {
			if (r.modId.equals(ctx.id()) && r.id.equals(id)) {
				throw new LuaError(context + ": recipe id '" + id + "' is already used");
			}
		}
		ctx.runtime().content.recipes.add(new ContentRegistry.RecipeDef(ctx.id(), id, json));
	}
}
