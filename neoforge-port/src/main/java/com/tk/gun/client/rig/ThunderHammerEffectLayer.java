package com.tk.gun.client.rig;

import com.tk.gun.TkGun;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** Third-person full-bright Thunder Hammer effect atlas renderer. */
public final class ThunderHammerEffectLayer
		extends GeoRenderLayer<BowgunRig> {
	public static final Identifier TEXTURE =
			TkGun.id("textures/entity/thunder_hammer_effect.png");
	private static final float ATLAS_U = 48.0F / 144.0F;
	private static final float ATLAS_V = 48.0F / 96.0F;

	public ThunderHammerEffectLayer(GeoRenderer<BowgunRig> renderer) {
		super(renderer);
	}

	@Override
	public void renderForBone(MatrixStack poseStack, BowgunRig animatable,
			GeoBone bone, RenderLayer type,
			VertexConsumerProvider bufferSource, VertexConsumer buffer,
			float partialTick, int packedLight, int packedOverlay) {
		if (!ThunderHammerEffect.isEffectBone(bone.getName())
				|| bone.getCubes().isEmpty() || !visible(bone)) {
			return;
		}
		VertexConsumer effect = bufferSource.getBuffer(
				RenderLayer.getEntityTranslucentEmissive(TEXTURE, false));
		for (GeoCube cube : bone.getCubes()) {
			poseStack.push();
			BowgunCloseCombatEffectLayer.renderUnshadedCube(
					poseStack, rescaleUv(cube), effect, OverlayTexture.DEFAULT_UV);
			poseStack.pop();
		}
	}

	private static boolean visible(GeoBone bone) {
		return Math.abs(bone.getScaleX()) > 1.0E-4F
				&& Math.abs(bone.getScaleY()) > 1.0E-4F
				&& Math.abs(bone.getScaleZ()) > 1.0E-4F;
	}

	static GeoCube rescaleUv(GeoCube cube) {
		GeoQuad[] source = cube.quads();
		GeoQuad[] scaled = new GeoQuad[source.length];
		for (int index = 0; index < source.length; index++) {
			GeoQuad quad = source[index];
			if (quad == null) {
				continue;
			}
			GeoVertex[] vertices = quad.vertices();
			GeoVertex[] updated = new GeoVertex[vertices.length];
			for (int vertex = 0; vertex < vertices.length; vertex++) {
				updated[vertex] = vertices[vertex].withUVs(
						vertices[vertex].texU() * ATLAS_U,
						vertices[vertex].texV() * ATLAS_V);
			}
			scaled[index] = new GeoQuad(updated, quad.normal(),
					quad.direction());
		}
		return new GeoCube(scaled, cube.pivot(), cube.rotation(),
				cube.size(), cube.inflate(), cube.mirror());
	}
}
