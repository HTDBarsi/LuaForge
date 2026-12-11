package dev.luacraft.loader.client;

import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.monster.spider.SpiderModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Mob;

final class LuaSpiderRenderer extends MobRenderer<Mob, LivingEntityRenderState, SpiderModel> {
	private final Identifier texture;

	LuaSpiderRenderer(EntityRendererProvider.Context ctx, Identifier texture) {
		super(ctx, new SpiderModel(ctx.bakeLayer(ModelLayers.SPIDER)), 0.8f);
		this.texture = texture;
	}

	@Override
	public Identifier getTextureLocation(LivingEntityRenderState state) {
		return texture;
	}

	@Override
	public LivingEntityRenderState createRenderState() {
		return new LivingEntityRenderState();
	}
}
