package com.tk.gun.client;

import com.tk.gun.TkGun;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.RotationAxis;

/**
 * Vanilla player feature renderer that draws the stowed Fortress Destroyer Gun
 * on the player's back when they are not holding a custom-rig weapon.
 */
public final class FortressBackFeatureRenderer extends FeatureRenderer<
		AbstractClientPlayerEntity,
		PlayerEntityModel<AbstractClientPlayerEntity>> {
	public FortressBackFeatureRenderer(
			FeatureRendererContext<AbstractClientPlayerEntity,
					PlayerEntityModel<AbstractClientPlayerEntity>> context) {
		super(context);
	}

	@Override
	public void render(MatrixStack matrices,
					   VertexConsumerProvider consumers,
					   int light,
					   AbstractClientPlayerEntity player,
					   float limbAngle,
					   float limbDistance,
					   float tickDelta,
					   float animationProgress,
					   float headYaw,
					   float headPitch) {
		if (TkGun.holdingGun(player)
				|| !FortressBackGeoRenderer.shouldRenderStowedFortress(player)) {
			return;
		}
		matrices.push();
		try {
			var body = getContextModel().body;
			body.rotate(matrices);
			// Vanilla body pivot is at shoulders (y=24 Bedrock) with +Y down;
			// translate 12 px down to waist (y=12) and flip Z by 180 deg to
			// align exactly with Bedrock chest-relative coordinates.
			matrices.translate(0.0F, 12.0F / 16.0F, 0.0F);
			matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(180.0F));
			// Counter-compensate 75% of torso twist/roll during running animations,
			// and pass forward torso lean (positive = leaning forward) for gravity balance.
			double compYDeg = -0.75D * Math.toDegrees(body.yaw);
			double compZDeg = -0.75D * Math.toDegrees(body.roll);
			double torsoForwardPitchDeg = Math.toDegrees(body.pitch);
			FortressBackGeoRenderer.renderAttached(
					player, matrices, consumers, light, tickDelta,
					compYDeg, compZDeg, torsoForwardPitchDeg);
		} finally {
			matrices.pop();
		}
	}
}
