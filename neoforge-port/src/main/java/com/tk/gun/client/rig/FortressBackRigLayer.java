package com.tk.gun.client.rig;

import com.tk.gun.client.FortressBackGeoRenderer;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Draws the stowed Fortress Destroyer Gun on the {@code chest} bone while the
 * player is wielding a custom-rig melee weapon (Kinetic Sword / Thunder Hammer).
 */
public final class FortressBackRigLayer extends GeoRenderLayer<BowgunRig> {
	public FortressBackRigLayer(BowgunRigRenderer renderer) {
		super(renderer);
	}

	@Override
	public void renderForBone(MatrixStack matrices, BowgunRig animatable, GeoBone bone,
							  RenderLayer renderLayer, VertexConsumerProvider consumers,
							  VertexConsumer buffer, float tickDelta, int light, int overlay) {
		if (!"chest".equals(bone.getName())) {
			return;
		}
		Entity entity = ((BowgunRigRenderer) getRenderer()).getCurrentEntity();
		if (!(entity instanceof AbstractClientPlayerEntity player)
				|| !FortressBackGeoRenderer.shouldRenderStowedFortress(player)) {
			return;
		}
		matrices.push();
		try {
			// GeckoLib translates away from the chest bone's (0,12,0) pivot before
			// invoking renderForBone; shift back up 12 px to align with waist y=12.
			matrices.translate(0.0D, 12.0D / 16.0D, 0.0D);
			// Counter-compensate 75% of the chest bone's running Y/Z twist,
			// and include parent body forward pitch for gravity equilibrium.
			double compYDeg = 0.75D * Math.toDegrees(bone.getRotY());
			double compZDeg = -0.75D * Math.toDegrees(bone.getRotZ());
			GeoBone parent = bone.getParent();
			double combinedRotX = bone.getRotX()
					+ (parent != null ? parent.getRotX() : 0.0D);
			double torsoForwardPitchDeg = -Math.toDegrees(combinedRotX);
			FortressBackGeoRenderer.renderAttached(
					player, matrices, consumers, light, tickDelta,
					compYDeg, compZDeg, torsoForwardPitchDeg);
		} finally {
			matrices.pop();
		}
	}
}
