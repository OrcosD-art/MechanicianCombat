package com.tk.gun.client.entity;

import com.tk.gun.TkGun;
import com.tk.gun.client.FortressDropPodGeoModel;
import com.tk.gun.entity.FortressDropPodEntity;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.renderer.GeoEntityRenderer;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.Color;

public final class FortressDropPodEntityRenderer
		extends GeoEntityRenderer<FortressDropPodEntity> {
	private static final Identifier FIRE_TEXTURE =
			TkGun.id("textures/entity/fortress_drop_pod_fire.png");
	private static final double FIRE_FPS = 12.0D;
	private static final int FIRE_FRAME_COUNT = 3;
	/** Base geo uses 128x64; each animated jet fire frame is 16x16 in a 16x48 strip. */
	private static final float FIRE_U_SCALE = 128.0F / 16.0F;
	private static final float FIRE_V_SCALE = 64.0F / 16.0F;

	public FortressDropPodEntityRenderer(EntityRendererFactory.Context context) {
		super(context, new FortressDropPodGeoModel());
		addRenderLayer(new JetFireLayer(this));
	}

	private static boolean isFireBone(String name) {
		return name != null && name.startsWith("fire_");
	}

	@Override
	public boolean shouldRender(FortressDropPodEntity entity, Frustum frustum,
								double x, double y, double z) {
		if (!entity.shouldRender(x, y, z)) {
			return false;
		}
		// Both landing (y=320->0) and recycle (y=-35.75->320) travel 20 blocks vertically.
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
	public void renderCubesOfBone(MatrixStack matrices, GeoBone bone,
								  VertexConsumer buffer, int packedLight,
								  int packedOverlay, int colour) {
		if (isFireBone(bone.getName())) {
			return;
		}
		super.renderCubesOfBone(matrices, bone, buffer, packedLight,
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

	private static final class JetFireLayer
			extends GeoRenderLayer<FortressDropPodEntity> {
		private JetFireLayer(GeoRenderer<FortressDropPodEntity> renderer) {
			super(renderer);
		}

		@Override
		public void renderForBone(MatrixStack poseStack,
								  FortressDropPodEntity animatable,
								  GeoBone bone, RenderLayer type,
								  VertexConsumerProvider bufferSource,
								  VertexConsumer buffer, float partialTick,
								  int packedLight, int packedOverlay) {
			if (!isFireBone(bone.getName()) || bone.getCubes().isEmpty()) {
				return;
			}
			if (Math.abs(bone.getScaleX()) < 1.0E-4F
					|| Math.abs(bone.getScaleY()) < 1.0E-4F
					|| Math.abs(bone.getScaleZ()) < 1.0E-4F) {
				return;
			}
			float alpha = animatable.fadeAlpha(partialTick);
			if (alpha <= 0.001F) {
				return;
			}
			int frame = Math.floorMod(
					(int) Math.floor((animatable.age + partialTick) * FIRE_FPS / 20.0D),
					FIRE_FRAME_COUNT);
			// Match gun muzzle fire (BowgunGunLayer): additive eyes layer without
			// directional shading; scale RGB with alpha so additive glow fades out cleanly.
			int colour = Color.ofRGBA(alpha, alpha, alpha, alpha).argbInt();
			VertexConsumer fireBuffer = bufferSource.getBuffer(
					RenderLayer.getEyes(FIRE_TEXTURE));
			for (GeoCube cube : bone.getCubes()) {
				poseStack.push();
				this.renderer.renderCube(poseStack, remapFireUv(cube, frame),
						fireBuffer, LightmapTextureManager.MAX_LIGHT_COORDINATE,
						packedOverlay, colour);
				poseStack.pop();
			}
		}

		private static GeoCube remapFireUv(GeoCube cube, int frame) {
			GeoQuad[] source = cube.quads();
			GeoQuad[] remapped = new GeoQuad[source.length];
			for (int i = 0; i < source.length; i++) {
				GeoQuad quad = source[i];
				if (quad == null) {
					continue;
				}
				GeoVertex[] vertices = quad.vertices();
				GeoVertex[] updated = new GeoVertex[vertices.length];
				for (int j = 0; j < vertices.length; j++) {
					GeoVertex vertex = vertices[j];
					float u = vertex.texU() * FIRE_U_SCALE;
					float v = (frame + vertex.texV() * FIRE_V_SCALE)
							/ (float) FIRE_FRAME_COUNT;
					updated[j] = vertex.withUVs(u, v);
				}
				remapped[i] = new GeoQuad(updated, quad.normal(), quad.direction());
			}
			return new GeoCube(remapped, cube.pivot(), cube.rotation(),
					cube.size(), cube.inflate(), cube.mirror());
		}
	}
}
