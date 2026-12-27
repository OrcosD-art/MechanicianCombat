package com.tk.gun.client.rig;

import com.tk.gun.TkGun;
import com.tk.gun.client.SoulAnchorSkillClientState;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.util.Identifier;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Renders the spinning Soul Anchor hook ({@code 投掷物}) and the live animated
 * chain connecting the hand palm {@code locator} to the hook tail {@code locator2}
 * directly inside {@code arm_left}'s evaluated GeckoLib {@code poseStack}.
 *
 * <p>Note on GeckoLib coordinates: {@code BakedModelFactory} negates Bedrock
 * {@code pivot.x}, vertex {@code x}, and {@code rotX/rotY} during baking, so
 * runtime GeckoLib model space matches Blockbench native right-handed space
 * ({@code arm_left} pivot {@code (-4, 22, 0)}, {@code locator}/{@code 投掷物}
 * pivot {@code (-6, 12, 0)}, {@code locator2} at {@code (-6, 5, 0)}).</p>
 */
public final class SoulAnchorReadyHookLayer extends GeoRenderLayer<BowgunRig> {
	private static final Identifier HOOK_TEXTURE =
			TkGun.id("textures/entity/soul_anchor_ready_hook.png");
	private static final Identifier CHAIN_TEXTURE =
			TkGun.id("textures/entity/connect_chain.png");
	private static final float HOOK_TEX_SIZE = 32.0F;
	private static final float CHAIN_TEX_W = 16.0F;
	private static final float CHAIN_TEX_H = 80.0F;
	private static final int CHAIN_FRAMES = 5;
	private static final float CHAIN_FRAME_H = 16.0F;
	private static final float PX = 1.0F / 16.0F;

	/** Blockbench native / GeckoLib runtime coordinates of 投掷物 pivot (= locator). */
	private static final float HOOK_PIVOT_MODEL_X = -6.0F * PX;
	private static final float HOOK_PIVOT_MODEL_Y = 12.0F * PX;
	private static final float HOOK_PIVOT_MODEL_Z = 0.0F;
	/** Span from hand locator (0, 0, 0) to hook tail locator2 (0, -7 px, 0). */
	private static final float CHAIN_LENGTH_PX = 7.0F;

	/** chain_ready windup (0.125 s) followed by looping chain_ready2 (0.33333 s, -360 deg X). */
	private static final double READY_WINDUP_SECONDS = 0.125D;
	private static final double SPIN_CYCLE_SECONDS = 1.0D / 3.0D;
	private static final float BASE_ROT_X_DEG = 22.5F;
	private static final float BASE_ROT_Y_DEG = 20.941F;
	private static final float BASE_ROT_Z_DEG = 29.3621F;

	private static final float DEG_TO_RAD = (float) (Math.PI / 180.0D);

	public SoulAnchorReadyHookLayer(GeoRenderer<BowgunRig> renderer) {
		super(renderer);
	}

	@Override
	public void renderForBone(MatrixStack poseStack, BowgunRig animatable,
			GeoBone bone, RenderLayer type, VertexConsumerProvider bufferSource,
			VertexConsumer buffer, float partialTick, int packedLight,
			int packedOverlay) {
		if (!"arm_left".equals(bone.getName())
				|| !(this.renderer instanceof BowgunRigRenderer rig)) {
			return;
		}
		Entity entity = rig.getCurrentEntity();
		if (entity == null || entity.getWorld() == null
				|| !SoulAnchorSkillClientState.ready(entity.getId())) {
			return;
		}
		double readySeconds = SoulAnchorSkillClientState.readySeconds(
				entity.getId(), partialTick);
		float bbRotXDeg = BASE_ROT_X_DEG;
		if (readySeconds > READY_WINDUP_SECONDS) {
			double spinPhase = ((readySeconds - READY_WINDUP_SECONDS)
					% SPIN_CYCLE_SECONDS) / SPIN_CYCLE_SECONDS;
			bbRotXDeg = (float) (BASE_ROT_X_DEG - 360.0D * spinPhase);
		}
		Quaternionf hookRotation = new Quaternionf().rotationZYX(
				BASE_ROT_Z_DEG * DEG_TO_RAD,
				BASE_ROT_Y_DEG * DEG_TO_RAD,
				bbRotXDeg * DEG_TO_RAD);

		poseStack.push();
		poseStack.translate(HOOK_PIVOT_MODEL_X, HOOK_PIVOT_MODEL_Y,
				HOOK_PIVOT_MODEL_Z);
		poseStack.multiply(hookRotation);

		// 1. Render the 3 authored cubes of 投掷物 relative to (-6, 12, 0).
		VertexConsumer hookBuffer = bufferSource.getBuffer(
				RenderLayer.getEntityCutoutNoCull(HOOK_TEXTURE));
		renderShaftCube(poseStack, hookBuffer);
		renderBladePlane(poseStack, hookBuffer, 45.0F,
				-2.5F * PX, 2.5F * PX, -16.0F * PX, -14.0F * PX,
				7.0F, 10.0F, 5.0F, 5.0F, 90);
		renderBladePlane(poseStack, hookBuffer, -45.0F,
				-2.5F * PX, 2.5F * PX, -16.0F * PX, -12.0F * PX,
				4.0F, 10.0F, 0.0F, 5.0F, 90);

		// 2. Render crossed animated chain planes linking hand locator (0,0,0)
		//    to hook tail locator2 (0, -7px, 0) in the exact same poseStack.
		int chainFrame = (int) Math.floorMod(
				entity.getWorld().getTime(), CHAIN_FRAMES);
		VertexConsumer chainBuffer = bufferSource.getBuffer(
				RenderLayer.getEntityCutoutNoCull(CHAIN_TEXTURE));
		renderCrossedChain(poseStack, chainBuffer, chainFrame);

		poseStack.pop();
	}

	/** Two orthogonal crossed planes of connect_chain.png (1:1 pixel density) from 0 to -7 px. */
	private static void renderCrossedChain(MatrixStack poseStack,
			VertexConsumer buffer, int frame) {
		float halfW = (CHAIN_TEX_W * 0.5F) * PX;
		float yTop = 0.0F;
		float yBot = -CHAIN_LENGTH_PX * PX;
		float v0 = (frame * CHAIN_FRAME_H) / CHAIN_TEX_H;
		float v1 = (frame * CHAIN_FRAME_H + CHAIN_LENGTH_PX) / CHAIN_TEX_H;

		// Plane 1 (XY plane, z = 0)
		Matrix4f mat1 = poseStack.peek().getPositionMatrix();
		Matrix3f norm1 = poseStack.peek().getNormalMatrix();
		emitRawQuad(mat1, norm1, buffer,
				-halfW, yTop, 0.0F,
				halfW, yTop, 0.0F,
				halfW, yBot, 0.0F,
				-halfW, yBot, 0.0F,
				0.0F, 0.0F, 1.0F,
				0.0F, v0, 1.0F, v1);

		// Plane 2 (ZY plane, x = 0 — perpendicular so chain stays visible at all spin angles)
		emitRawQuad(mat1, norm1, buffer,
				0.0F, yTop, -halfW,
				0.0F, yTop, halfW,
				0.0F, yBot, halfW,
				0.0F, yBot, -halfW,
				1.0F, 0.0F, 0.0F,
				0.0F, v0, 1.0F, v1);
	}

	/** Shaft box `down`: relative x=[-1,1], y=[-12,-7], z=[-1,1] px. */
	private static void renderShaftCube(MatrixStack poseStack,
			VertexConsumer buffer) {
		float x0 = -1.0F * PX;
		float x1 = 1.0F * PX;
		float y0 = -12.0F * PX;
		float y1 = -7.0F * PX;
		float z0 = -1.0F * PX;
		float z1 = 1.0F * PX;
		Matrix4f mat = poseStack.peek().getPositionMatrix();
		Matrix3f norm = poseStack.peek().getNormalMatrix();
		// North (z = z0, facing -Z)
		emitHookQuad(mat, norm, buffer,
				x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0,
				0.0F, 0.0F, -1.0F, 0.0F, 0.0F, 5.0F, 2.0F, 90);
		// South (z = z1, facing +Z)
		emitHookQuad(mat, norm, buffer,
				x0, y1, z1, x1, y1, z1, x1, y0, z1, x0, y0, z1,
				0.0F, 0.0F, 1.0F, 5.0F, 1.0F, 0.0F, 3.0F, 90);
		// East (+X in Blockbench / GeckoLib space)
		emitHookQuad(mat, norm, buffer,
				x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1,
				1.0F, 0.0F, 0.0F, 5.0F, 0.0F, 0.0F, 2.0F, 90);
		// West (-X in Blockbench / GeckoLib space)
		emitHookQuad(mat, norm, buffer,
				x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0,
				-1.0F, 0.0F, 0.0F, 0.0F, 1.0F, 5.0F, 3.0F, 90);
		// Up (y = y1, facing +Y)
		emitHookQuad(mat, norm, buffer,
				x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1,
				0.0F, 1.0F, 0.0F, 4.0F, 4.0F, 6.0F, 2.0F, 180);
		// Down (y = y0, facing -Y)
		emitHookQuad(mat, norm, buffer,
				x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0,
				0.0F, -1.0F, 0.0F, 6.0F, 1.0F, 4.0F, 3.0F, 90);
	}

	/** Crossed blade plane (`cube` / `bottom`) rotated around (0, -16px, 0). */
	private static void renderBladePlane(MatrixStack poseStack,
			VertexConsumer buffer, float yRotDeg,
			float x0, float x1, float y0, float y1,
			float u0, float v0, float u1, float v1, int uvRotDeg) {
		poseStack.push();
		poseStack.translate(0.0F, -16.0F * PX, 0.0F);
		poseStack.multiply(new Quaternionf().rotationY(yRotDeg * DEG_TO_RAD));
		poseStack.translate(0.0F, 16.0F * PX, 0.0F);
		Matrix4f mat = poseStack.peek().getPositionMatrix();
		Matrix3f norm = poseStack.peek().getNormalMatrix();
		emitHookQuad(mat, norm, buffer,
				x1, y1, 0.0F, x0, y1, 0.0F, x0, y0, 0.0F, x1, y0, 0.0F,
				0.0F, 0.0F, -1.0F, u0, v0, u1, v1, uvRotDeg);
		poseStack.pop();
	}

	private static void emitHookQuad(Matrix4f mat, Matrix3f norm,
			VertexConsumer buffer,
			float x0, float y0, float z0,
			float x1, float y1, float z1,
			float x2, float y2, float z2,
			float x3, float y3, float z3,
			float nx, float ny, float nz,
			float u0, float v0, float u1, float v1, int uvRotDeg) {
		float[] baseU = {u0 / HOOK_TEX_SIZE, u1 / HOOK_TEX_SIZE, u1 / HOOK_TEX_SIZE, u0 / HOOK_TEX_SIZE};
		float[] baseV = {v0 / HOOK_TEX_SIZE, v0 / HOOK_TEX_SIZE, v1 / HOOK_TEX_SIZE, v1 / HOOK_TEX_SIZE};
		int shift = ((uvRotDeg / 90) % 4 + 4) % 4;
		int i0 = (4 - shift) & 3;
		int i1 = (5 - shift) & 3;
		int i2 = (6 - shift) & 3;
		int i3 = (7 - shift) & 3;
		Vector3f n = norm.transform(new Vector3f(nx, ny, nz)).normalize();
		emitVertex(mat, buffer, x0, y0, z0, baseU[i0], baseV[i0], n);
		emitVertex(mat, buffer, x1, y1, z1, baseU[i1], baseV[i1], n);
		emitVertex(mat, buffer, x2, y2, z2, baseU[i2], baseV[i2], n);
		emitVertex(mat, buffer, x3, y3, z3, baseU[i3], baseV[i3], n);
	}

	private static void emitRawQuad(Matrix4f mat, Matrix3f norm,
			VertexConsumer buffer,
			float x0, float y0, float z0,
			float x1, float y1, float z1,
			float x2, float y2, float z2,
			float x3, float y3, float z3,
			float nx, float ny, float nz,
			float u0, float v0, float u1, float v1) {
		Vector3f n = norm.transform(new Vector3f(nx, ny, nz)).normalize();
		emitVertex(mat, buffer, x0, y0, z0, u0, v0, n);
		emitVertex(mat, buffer, x1, y1, z1, u1, v0, n);
		emitVertex(mat, buffer, x2, y2, z2, u1, v1, n);
		emitVertex(mat, buffer, x3, y3, z3, u0, v1, n);
	}

	private static void emitVertex(Matrix4f mat, VertexConsumer buffer,
			float x, float y, float z, float u, float v, Vector3f normal) {
		Vector3f p = mat.transformPosition(new Vector3f(x, y, z));
		buffer.vertex(p.x, p.y, p.z)
				.color(255, 255, 255, 255)
				.texture(u, v)
				.overlay(OverlayTexture.DEFAULT_UV)
				.light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
				.normal(normal.x, normal.y, normal.z);
	}
}
