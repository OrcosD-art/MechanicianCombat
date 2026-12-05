package com.tk.gun.client.entity;

import com.tk.gun.client.FortressDropPodGeoModel;
import com.tk.gun.entity.FortressDropPodEntity;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.util.Color;

public final class FortressDropPodEntityRenderer
		extends GeoEntityRenderer<FortressDropPodEntity> {
	public FortressDropPodEntityRenderer(EntityRendererFactory.Context context) {
		super(context, new FortressDropPodGeoModel());
	}

	@Override
	public boolean shouldRender(FortressDropPodEntity entity, Frustum frustum,
								double x, double y, double z) {
		if (!entity.shouldRender(x, y, z)) {
			return false;
		}
		// The landing clip begins 20 blocks above ground (y=320 model units).
		return frustum.isVisible(entity.getBoundingBox().expand(2.5D, 24.0D, 2.5D));
	}

	@Override
	public RenderLayer getRenderType(FortressDropPodEntity animatable,
									 Identifier texture,
									 VertexConsumerProvider bufferSource,
									 float partialTick) {
		return RenderLayer.getEntityTranslucent(texture);
	}

	@Override
	public Color getRenderColor(FortressDropPodEntity animatable,
								float partialTick, int packedLight) {
		return Color.ofRGBA(1.0F, 1.0F, 1.0F, animatable.fadeAlpha(partialTick));
	}

	@Override
	public void renderRecursively(MatrixStack matrices,
								  FortressDropPodEntity animatable,
								  GeoBone bone, RenderLayer renderType,
								  VertexConsumerProvider consumers,
								  VertexConsumer buffer, boolean isReRender,
								  float tickDelta, int packedLight,
								  int packedOverlay, int colour) {
		if ("gun".equals(bone.getName()) && animatable.isGunTaken()) {
			return;
		}
		super.renderRecursively(matrices, animatable, bone, renderType,
				consumers, buffer, isReRender, tickDelta, packedLight,
				packedOverlay, colour);
	}

	@Override
	protected void applyRotations(FortressDropPodEntity animatable,
								  MatrixStack matrices, float rotationYaw,
								  float rotationPitch, float scale,
								  float tickDelta) {
		matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(
				180.0F - animatable.visualYaw()));
	}

	@Override
	protected float getShadowRadius(FortressDropPodEntity entity) {
		return 1.0F * entity.fadeAlpha(0.0F);
	}
}
