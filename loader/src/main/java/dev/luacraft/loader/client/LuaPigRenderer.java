package dev.luacraft.loader.client;

import net.minecraft.client.model.animal.pig.PigModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Mob;

final class LuaPigRenderer extends MobRenderer<Mob, LivingEntityRenderState, PigModel> {
	private final Identifier texture;

	LuaPigRenderer(EntityRendererProvider.Context ctx, Identifier texture) {
		super(ctx, new PigModel(ctx.bakeLayer(ModelLayers.PIG)), 0.7f);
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
