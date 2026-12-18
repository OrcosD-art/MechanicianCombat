package com.tk.gun.client.rig;

import com.tk.gun.TkGun;
import com.tk.gun.client.GunClientState;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders the mortar {@code fire_skill} muzzle-blast bones ({@code step_1..4})
 * from {@code bowgun_effects.png} using the same additive shadowless
 * {@link RenderLayer#getEyes} treatment as regular gun {@code fire}.
 */
public final class BowgunEffectSkillLayer extends GeoRenderLayer<BowgunRig> {
	private static final Identifier TEXTURE =
			Identifier.of("mechaniciancombat", "textures/entity/bowgun_effects.png");
	private static final float SOURCE_ATLAS_SCALE = 64.0F / 160.0F;

	public BowgunEffectSkillLayer(GeoRenderer<BowgunRig> renderer) {
		super(renderer);
	}

	public static boolean isSkillEffectBone(String name) {
		return "step_1".equals(name) || "step_2".equals(name)
				|| "step_3".equals(name) || "step_4".equals(name);
	}

	@Override
	public void renderForBone(MatrixStack poseStack, BowgunRig animatable, GeoBone bone,
							  RenderLayer type, VertexConsumerProvider bufferSource,
							  VertexConsumer buffer, float partialTick, int packedLight,
							  int packedOverlay) {
		if (!isSkillEffectBone(bone.getName()) || bone.getCubes().isEmpty()
				|| !isMortarFireActive()) {
			return;
		}
		if (Math.abs(bone.getScaleX()) < 1.0E-4F
				|| Math.abs(bone.getScaleY()) < 1.0E-4F
				|| Math.abs(bone.getScaleZ()) < 1.0E-4F) {
			return;
		}
		// Match regular gun muzzle fire in BowgunGunLayer: additive eyes layer,
		// full-bright with no directional shading.
		RenderLayer effectLayer = RenderLayer.getEyes(TEXTURE);
		VertexConsumer effectBuffer = bufferSource.getBuffer(effectLayer);
		for (GeoCube cube : bone.getCubes()) {
			poseStack.push();
			this.renderer.renderCube(poseStack, rescaleUv(cube), effectBuffer,
					LightmapTextureManager.MAX_LIGHT_COORDINATE, OverlayTexture.DEFAULT_UV,
					0xFFFFFFFF);
			poseStack.pop();
		}
	}

	private boolean isMortarFireActive() {
		if (!(this.renderer instanceof BowgunRigRenderer rig)) {
			return false;
		}
		Entity entity = rig.getCurrentEntity();
		GunClientState.Entry entry =
				entity == null ? null : GunClientState.get(entity.getId());
		return entry != null && entry.active()
				&& entry.state == TkGun.State.MORTAR_FIRE;
	}

	private static GeoCube rescaleUv(GeoCube cube) {
		GeoQuad[] source = cube.quads();
		boolean flatPlane = Math.abs(cube.size().z) < 1.0E-4;
		List<GeoQuad> quads = new ArrayList<>(source.length + 1);
		for (GeoQuad quad : source) {
			if (quad == null) {
				continue;
			}
			if (flatPlane && quad.direction() != Direction.SOUTH) {
				continue;
			}
			GeoVertex[] vertices = quad.vertices();
			GeoVertex[] rescaled = new GeoVertex[vertices.length];
			for (int j = 0; j < vertices.length; j++) {
				GeoVertex vertex = vertices[j];
				rescaled[j] = vertex.withUVs(
						vertex.texU() * SOURCE_ATLAS_SCALE,
						vertex.texV() * SOURCE_ATLAS_SCALE);
			}
			quads.add(new GeoQuad(rescaled, quad.normal(), quad.direction()));
			if (flatPlane && rescaled.length == 4) {
				// Emit back face so single-plane blast rings stay visible from behind with getEyes culling.
				GeoVertex[] reversed = new GeoVertex[]{
						rescaled[3], rescaled[2], rescaled[1], rescaled[0]
				};
				Vector3f invNormal = new Vector3f(quad.normal()).negate();
				quads.add(new GeoQuad(reversed, invNormal, Direction.NORTH));
			}
		}
		return new GeoCube(quads.toArray(GeoQuad[]::new), cube.pivot(),
				cube.rotation(), cube.size(), cube.inflate(), cube.mirror());
	}
}
