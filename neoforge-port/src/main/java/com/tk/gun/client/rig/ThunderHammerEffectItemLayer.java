package com.tk.gun.client.rig;

import com.tk.gun.item.ThunderHammerFpaItem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.renderer.GeoItemRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** First-person full-bright Thunder Hammer effect atlas renderer. */
public final class ThunderHammerEffectItemLayer
		extends GeoRenderLayer<ThunderHammerFpaItem> {
	public ThunderHammerEffectItemLayer(
			GeoItemRenderer<ThunderHammerFpaItem> renderer) {
		super(renderer);
	}

	@Override
	public void renderForBone(MatrixStack poseStack,
			ThunderHammerFpaItem animatable, GeoBone bone, RenderLayer type,
			VertexConsumerProvider bufferSource, VertexConsumer buffer,
			float partialTick, int packedLight, int packedOverlay) {
		ClientPlayerEntity player = MinecraftClient.getInstance().player;
		if (player == null || !ThunderHammerEffect.isEffectBone(
				bone.getName()) || bone.getCubes().isEmpty()
				|| !visible(bone)) {
			return;
		}
		VertexConsumer effect = bufferSource.getBuffer(
				RenderLayer.getEntityTranslucentEmissive(
						ThunderHammerEffectLayer.TEXTURE, false));
		for (GeoCube cube : bone.getCubes()) {
			poseStack.push();
			BowgunCloseCombatEffectLayer.renderUnshadedCube(
					poseStack, ThunderHammerEffectLayer.rescaleUv(cube),
					effect, packedOverlay, 155);
			poseStack.pop();
		}
	}

	private static boolean visible(GeoBone bone) {
		return Math.abs(bone.getScaleX()) > 1.0E-4F
				&& Math.abs(bone.getScaleY()) > 1.0E-4F
				&& Math.abs(bone.getScaleZ()) > 1.0E-4F;
	}
}
