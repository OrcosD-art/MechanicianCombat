package com.tk.gun.client;

import com.tk.gun.TkGun;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.feature.FeatureRenderer;
import net.minecraft.client.render.entity.feature.FeatureRendererContext;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.RotationAxis;

/**
 * Renders the undersuit-backed backpack without requiring an Accessories item.
 */
public final class CombatBackpackFeatureRenderer extends FeatureRenderer<
		AbstractClientPlayerEntity,
		PlayerEntityModel<AbstractClientPlayerEntity>> {
	public CombatBackpackFeatureRenderer(
			FeatureRendererContext<AbstractClientPlayerEntity,
					PlayerEntityModel<AbstractClientPlayerEntity>> context) {
		super(context);
	}

	@Override
	public void render(MatrixStack matrices,
			VertexConsumerProvider consumers, int light,
			AbstractClientPlayerEntity player, float limbAngle,
			float limbDistance, float tickDelta, float animationProgress,
			float headYaw, float headPitch) {
		if (TkGun.holdingGun(player)) {
			return;
		}
		ItemStack stack = BackpackPlatformClientState.renderStack(player);
		if (stack.isEmpty()) {
			return;
		}
		PlayerEntityModel<AbstractClientPlayerEntity> model =
				getContextModel();
		matrices.push();
		try {
			model.body.rotate(matrices);
			matrices.translate(0.0F, 12.0F / 16.0F, 0.0F);
			matrices.multiply(
					RotationAxis.POSITIVE_Z.rotationDegrees(180.0F));
			CombatBackpackGeoRenderer renderer =
					CombatBackpackGeoRenderer.getForStack(stack);
			if (renderer != null) {
				renderer.renderAttached(stack, player, matrices, consumers,
						light, tickDelta);
			}
		} finally {
			matrices.pop();
		}
	}
}
