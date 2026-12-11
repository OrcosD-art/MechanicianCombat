package com.tk.gun.client.entity;

import com.tk.gun.TkGun;
import com.tk.gun.entity.BulletEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Renders {@code mechaniciancombat:bullet}: animated billboard projectiles for
 * standard ammo, plus the authored 3D {@code 迫击弹} shell model aligned tip-to-tail
 * along the parabolic trajectory for mortar shells.
 */
public class BulletRenderer extends EntityRenderer<BulletEntity> {
	private static final Identifier TEXTURE = Identifier.of("mechaniciancombat", "textures/entity/bullet.png");
	private static final Identifier CUTTING_TEXTURE =
			Identifier.of("mechaniciancombat", "textures/entity/cutting_bullet.png");
	private static final Identifier SCULK_TEXTURE =
			Identifier.of("mechaniciancombat", "textures/entity/sculk_bullet.png");
	private static final Identifier GRAPESHOT_TEXTURE =
			Identifier.of("mechaniciancombat", "textures/entity/grapeshot.png");
	private static final Identifier THERMAL_WAVE_TEXTURE =
			Identifier.of("mechaniciancombat", "textures/entity/thermal_wave.png");
	private static final Identifier ROSE_QUARTZ_TEXTURE =
			Identifier.of("mechaniciancombat", "textures/entity/rose_quartz_bullet.png");
	private static final Identifier MORTAR_SHELL_TEXTURE =
			Identifier.of("mechaniciancombat", "textures/entity/mortar_shell.png");
	private static final int FRAMES = 4;
	private static final float FRAMES_PER_SECOND = 12.0F;
	private static final float SIZE = 3.0F;

	public BulletRenderer(EntityRendererFactory.Context context) {
		super(context);
		this.shadowRadius = 0.0F;
		this.shadowOpacity = 0.0F;
	}

	@Override
	public void render(BulletEntity entity, float yaw, float tickDelta, MatrixStack matrices,
					   VertexConsumerProvider vertexConsumers, int light) {
		if (entity.isInvisible()) {
			return;
		}
		int style = entity.bulletStyle();
		if (style == BulletEntity.STYLE_TRAIL) {
			return;
		}
		if (style == BulletEntity.STYLE_MORTAR_SHELL) {
			renderMortarShell(entity, tickDelta, matrices, vertexConsumers, light);
			return;
		}
		if (style == BulletEntity.STYLE_GRAPESHOT) {
			renderThermalWave(entity, tickDelta, matrices, vertexConsumers);
			return;
		}
		Identifier texture = switch (style) {
			case BulletEntity.STYLE_CUTTING -> CUTTING_TEXTURE;
			case BulletEntity.STYLE_SCULK -> SCULK_TEXTURE;
			case BulletEntity.STYLE_GRAPESHOT -> GRAPESHOT_TEXTURE;
			case BulletEntity.STYLE_ROSE_QUARTZ -> ROSE_QUARTZ_TEXTURE;
			default -> TEXTURE;
		};
		int frames = style == BulletEntity.STYLE_SCULK ? 6
				: (style == BulletEntity.STYLE_GRAPESHOT ? 3 : FRAMES);
		float framesPerSecond = style == BulletEntity.STYLE_SCULK ? 10.0F
				: (style == BulletEntity.STYLE_GRAPESHOT
				? 60.0F / TkGun.GRAPESHOT_FLIGHT_TICKS
				: (style == BulletEntity.STYLE_ROSE_QUARTZ
				? FRAMES_PER_SECOND * 2.0F : FRAMES_PER_SECOND));
		float seconds = (entity.age() + tickDelta) / 20.0F;
		int frame = ((int) (seconds * framesPerSecond)) % frames;
		float v0 = frame / (float) frames;
		float v1 = (frame + 1) / (float) frames;
		float renderSize = style == BulletEntity.STYLE_GRAPESHOT ? 1.0F : SIZE;
		float half = renderSize / 2.0F;

		matrices.push();
		MatrixStack.Entry entry = matrices.peek();
		entry.getPositionMatrix().rotate(this.dispatcher.getRotation());
		Matrix4f m = entry.getPositionMatrix();
		VertexConsumer vc = vertexConsumers.getBuffer(RenderLayer.getEntityTranslucentEmissive(texture));
		vc.vertex(m, -half, -half, 0.0F).color(255, 255, 255, 255).texture(0.0F, v1)
				.overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
				.normal(0.0F, 1.0F, 0.0F);
		vc.vertex(m, half, -half, 0.0F).color(255, 255, 255, 255).texture(1.0F, v1)
				.overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
				.normal(0.0F, 1.0F, 0.0F);
		vc.vertex(m, half, half, 0.0F).color(255, 255, 255, 255).texture(1.0F, v0)
				.overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
				.normal(0.0F, 1.0F, 0.0F);
		vc.vertex(m, -half, half, 0.0F).color(255, 255, 255, 255).texture(0.0F, v0)
				.overlay(OverlayTexture.DEFAULT_UV).light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
				.normal(0.0F, 1.0F, 0.0F);
		matrices.pop();
	}

	/**
	 * Renders the authored 2-cube mortar shell model ({@code down} tail at -Y,
	 * {@code top} tip at +Y) aligned head-to-tail along the parabolic velocity.
	 */
	private static void renderMortarShell(BulletEntity entity, float tickDelta,
										  MatrixStack matrices,
										  VertexConsumerProvider vertexConsumers,
										  int light) {
		Vec3d dir = entity.mortarTangent(tickDelta);
		Quaternionf rotation = new Quaternionf().rotateTo(
				new Vector3f(0.0F, 1.0F, 0.0F),
				new Vector3f((float) dir.x, (float) dir.y, (float) dir.z));

		matrices.push();
		matrices.multiply(rotation);
		MatrixStack.Entry entry = matrices.peek();
		VertexConsumer vc = vertexConsumers.getBuffer(
				RenderLayer.getEntityCutoutNoCull(MORTAR_SHELL_TEXTURE));
		float inv64 = 1.0F / 64.0F;
		float halfW = 1.5F / 16.0F;

		// Cube "down": from (6.5, 0, 6.5) to (9.5, 6, 9.5) centered at (8, 4, 8)
		float downY0 = -4.0F / 16.0F;
		float downY1 = 2.0F / 16.0F;
		drawBox(entry, vc, -halfW, downY0, -halfW, halfW, downY1, halfW,
				1.0F * inv64, 47.0F * inv64, 4.0F * inv64, 53.0F * inv64,
				1.0F * inv64, 44.0F * inv64, 4.0F * inv64, 47.0F * inv64,
				1.0F * inv64, 47.0F * inv64, 4.0F * inv64, 50.0F * inv64,
				true, true, light);

		// Cube "top": from (6.5, 6, 6.5) to (9.5, 8, 9.5) centered at (8, 4, 8)
		float topY0 = 2.0F / 16.0F;
		float topY1 = 4.0F / 16.0F;
		drawBox(entry, vc, -halfW, topY0, -halfW, halfW, topY1, halfW,
				1.0F * inv64, 44.0F * inv64, 4.0F * inv64, 46.0F * inv64,
				1.0F * inv64, 44.0F * inv64, 4.0F * inv64, 47.0F * inv64,
				0.0F, 0.0F, 0.0F, 0.0F,
				true, false, light);
		matrices.pop();
	}

	/**
	 * Renders the authored 3D {@code 电浆弹.bbmodel} plasma-wave projectile
	 * ({@code shot-sheet.png}, 96x384 = 4 animated 96x96 frames at 12 FPS, uv 96x96):
	 * nose aligned along {@code forward}, level horizontal wings + vertical 3D core
	 * &amp; fins + rear cross-section caps, unshaded emissive with no shadows,
	 * fading smoothly to transparent in the tail.
	 */
	private static void renderThermalWave(BulletEntity entity, float tickDelta,
										  MatrixStack matrices,
										  VertexConsumerProvider vertexConsumers) {
		float alpha = entity.thermalWaveAlpha(tickDelta);
		int alphaByte = Math.round(alpha * 255.0F);
		if (alphaByte <= 2) {
			return;
		}
		Vec3d fwd = entity.thermalWaveDirection(tickDelta);
		Vec3d ref = Math.abs(fwd.y) > 0.98D
				? new Vec3d(1.0D, 0.0D, 0.0D) : new Vec3d(0.0D, 1.0D, 0.0D);
		Vec3d right = fwd.crossProduct(ref).normalize();
		Vec3d up = right.crossProduct(fwd).normalize();

		// Local -Z -> forward, +X -> right, +Y -> up (pure right-handed rotation).
		Matrix4f basis = new Matrix4f(
				(float) right.x, (float) right.y, (float) right.z, 0.0F,
				(float) up.x, (float) up.y, (float) up.z, 0.0F,
				(float) -fwd.x, (float) -fwd.y, (float) -fwd.z, 0.0F,
				0.0F, 0.0F, 0.0F, 1.0F);
		Quaternionf orient = basis.getNormalizedRotation(new Quaternionf());

		// 12 FPS across the 4 stacked 96x96 frames in shot-sheet.png (96x384).
		float seconds = (entity.age() + tickDelta) / 20.0F;
		int frame = ((int) Math.floor(seconds * 12.0F)) & 3;
		int fullBright = LightmapTextureManager.MAX_LIGHT_COORDINATE;
		float px = 1.0F / 16.0F;
		// Pivot at symmetric nose centerline (0, 0, -8).
		float ox = 0.0F;
		float oy = 0.0F;
		float oz = -8.0F;

		matrices.push();
		matrices.multiply(orient);
		MatrixStack.Entry entry = matrices.peek();
		// RenderLayer.getEntityTranslucentEmissive already uses DISABLE_CULLING, so
		// single-sided wing/cap quads remain visible from both sides without double-blending.
		VertexConsumer vc = vertexConsumers.getBuffer(
				RenderLayer.getEntityTranslucentEmissive(THERMAL_WAVE_TEXTURE, false));

		// Cube 1: right flat wing plane from [3, 0, -8] to [35, 0, 32], up face only
		float wz0 = (-8.0F - oz) * px, wz1 = (32.0F - oz) * px;
		float wy = (0.0F - oy) * px;
		thermalQuad(entry, vc,
				(3.0F - ox) * px, wy, wz0,
				(35.0F - ox) * px, wy, wz0,
				(35.0F - ox) * px, wy, wz1,
				(3.0F - ox) * px, wy, wz1,
				57.0F, 8.0F, 17.0F, 40.0F, true, frame, 0.0F, 1.0F, 0.0F, fullBright, alphaByte);

		// Cube 2: left flat wing plane from [-35, 0, -8] to [-3, 0, 32], up face only
		thermalQuad(entry, vc,
				(-35.0F - ox) * px, wy, wz0,
				(-3.0F - ox) * px, wy, wz0,
				(-3.0F - ox) * px, wy, wz1,
				(-35.0F - ox) * px, wy, wz1,
				57.0F, 56.0F, 17.0F, 88.0F, true, frame, 0.0F, 1.0F, 0.0F, fullBright, alphaByte);

		// Cube 3: top vertical fin, from [4.5, 0, -8] to [9.5, 3, 32], origin [1.5, 0, 0], rotZ +90°
		renderPlasmaRotatedBox(matrices, vc, ox, oy, oz, px,
				4.5F, 0.0F, -8.0F, 9.5F, 3.0F, 32.0F,
				1.5F, 0.0F, 0.0F, 90.0F,
				59.0F, 56.0F, 56.0F, 40.0F, true,
				17.0F, 52.0F, 57.0F, 51.0F, false,
				57.0F, 40.0F, 17.0F, 41.0F, false,
				57.0F, 45.0F, 17.0F, 40.0F, true,
				17.0F, 45.0F, 57.0F, 40.0F, true,
				frame, fullBright, alphaByte);

		// Cube 4: central 6x6x40 core, from [-2, -2, -8] to [4, 4, 32], origin [1, 0, 0], rotZ +90°
		renderPlasmaRotatedBox(matrices, vc, ox, oy, oz, px,
				-2.0F, -2.0F, -8.0F, 4.0F, 4.0F, 32.0F,
				1.0F, 0.0F, 0.0F, 90.0F,
				59.0F, 56.0F, 56.0F, 40.0F, true,
				17.0F, 45.0F, 57.0F, 51.0F, false,
				57.0F, 45.0F, 17.0F, 51.0F, false,
				57.0F, 51.0F, 17.0F, 45.0F, true,
				17.0F, 51.0F, 57.0F, 45.0F, true,
				frame, fullBright, alphaByte);

		// Cube 5: bottom vertical fin, from [6.5, -13, -8] to [11.5, -10, 32], origin [1.5, -13, 0], rotZ +90°
		renderPlasmaRotatedBox(matrices, vc, ox, oy, oz, px,
				6.5F, -13.0F, -8.0F, 11.5F, -10.0F, 32.0F,
				1.5F, -13.0F, 0.0F, 90.0F,
				59.0F, 56.0F, 56.0F, 40.0F, true,
				17.0F, 55.0F, 57.0F, 56.0F, false,
				57.0F, 52.0F, 17.0F, 51.0F, false,
				57.0F, 56.0F, 17.0F, 51.0F, true,
				17.0F, 56.0F, 57.0F, 51.0F, true,
				frame, fullBright, alphaByte);

		// Cube 6: rear vertical cap, from [-6.5, 0, 18] to [9.5, 3, 18], origin [1.5, 0, -14], rotZ +90°
		renderPlasmaRearCap(matrices, vc, ox, oy, oz, px,
				-6.5F, 0.0F, 9.5F, 3.0F, 18.0F,
				1.5F, 0.0F, -14.0F, 90.0F,
				55.0F, 43.0F, 58.0F, 38.0F, true,
				frame, fullBright, alphaByte);

		// Cube 7: rear core cap, from [-1, -1, 18] to [5, 5, 18], origin [2, 0, -14], rotZ +90°
		renderPlasmaRearCap(matrices, vc, ox, oy, oz, px,
				-1.0F, -1.0F, 5.0F, 5.0F, 18.0F,
				2.0F, 0.0F, -14.0F, 90.0F,
				55.0F, 43.0F, 58.0F, 38.0F, true,
				frame, fullBright, alphaByte);

		matrices.pop();
	}

	private static void renderPlasmaRotatedBox(MatrixStack matrices, VertexConsumer vc,
											   float ox, float oy, float oz, float px,
											   float fx, float fy, float fz,
											   float tx, float ty, float tz,
											   float cx, float cy, float cz, float rotZDeg,
											   float nUa, float nVa, float nUb, float nVb, boolean nRot,
											   float eUa, float eVa, float eUb, float eVb, boolean eRot,
											   float wUa, float wVa, float wUb, float wVb, boolean wRot,
											   float uUa, float uVa, float uUb, float uVb, boolean uRot,
											   float dUa, float dVa, float dUb, float dVb, boolean dRot,
											   int frame, int light, int alpha) {
		matrices.push();
		matrices.translate((cx - ox) * px, (cy - oy) * px, (cz - oz) * px);
		if (rotZDeg != 0.0F) {
			matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rotZDeg));
		}
		matrices.translate(-cx * px, -cy * px, -cz * px);
		MatrixStack.Entry entry = matrices.peek();

		float x0 = fx * px, x1 = tx * px;
		float y0 = fy * px, y1 = ty * px;
		float z0 = fz * px, z1 = tz * px;
		// north (-Z)
		thermalQuad(entry, vc,
				x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0,
				nUa, nVa, nUb, nVb, nRot, frame, 0.0F, 0.0F, -1.0F, light, alpha);
		// east (+X)
		thermalQuad(entry, vc,
				x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1,
				eUa, eVa, eUb, eVb, eRot, frame, 1.0F, 0.0F, 0.0F, light, alpha);
		// west (-X)
		thermalQuad(entry, vc,
				x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0,
				wUa, wVa, wUb, wVb, wRot, frame, -1.0F, 0.0F, 0.0F, light, alpha);
		// up (+Y)
		thermalQuad(entry, vc,
				x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1,
				uUa, uVa, uUb, uVb, uRot, frame, 0.0F, 1.0F, 0.0F, light, alpha);
		// down (-Y)
		thermalQuad(entry, vc,
				x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0,
				dUa, dVa, dUb, dVb, dRot, frame, 0.0F, -1.0F, 0.0F, light, alpha);
		matrices.pop();
	}

	private static void renderPlasmaRearCap(MatrixStack matrices, VertexConsumer vc,
											float ox, float oy, float oz, float px,
											float fx, float fy, float tx, float ty, float z,
											float cx, float cy, float cz, float rotZDeg,
											float ua, float va, float ub, float vb, boolean rot90,
											int frame, int light, int alpha) {
		matrices.push();
		matrices.translate((cx - ox) * px, (cy - oy) * px, (cz - oz) * px);
		if (rotZDeg != 0.0F) {
			matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rotZDeg));
		}
		matrices.translate(-cx * px, -cy * px, -cz * px);
		MatrixStack.Entry entry = matrices.peek();

		float x0 = fx * px, x1 = tx * px;
		float y0 = fy * px, y1 = ty * px;
		float zPos = z * px;
		// south (+Z)
		thermalQuad(entry, vc,
				x0, y1, zPos, x1, y1, zPos, x1, y0, zPos, x0, y0, zPos,
				ua, va, ub, vb, rot90, frame, 0.0F, 0.0F, 1.0F, light, alpha);
		matrices.pop();
	}

	private static void thermalQuad(MatrixStack.Entry entry, VertexConsumer vc,
									float x0, float y0, float z0,
									float x1, float y1, float z1,
									float x2, float y2, float z2,
									float x3, float y3, float z3,
									float ua, float va, float ub, float vb,
									boolean rot90, int frame,
									float nx, float ny, float nz,
									int light, int alpha) {
		float uA = ua / 96.0F;
		float uB = ub / 96.0F;
		float vA = (frame + va / 96.0F) / 4.0F;
		float vB = (frame + vb / 96.0F) / 4.0F;
		float cu0, cv0, cu1, cv1, cu2, cv2, cu3, cv3;
		if (rot90) {
			cu0 = uA; cv0 = vB;
			cu1 = uA; cv1 = vA;
			cu2 = uB; cv2 = vA;
			cu3 = uB; cv3 = vB;
		} else {
			cu0 = uA; cv0 = vA;
			cu1 = uB; cv1 = vA;
			cu2 = uB; cv2 = vB;
			cu3 = uA; cv3 = vB;
		}
		// Use fixed view-space unshaded normal (0, 1, 0) instead of transformed
		// face normals so vanilla emissive directional shading never darkens the
		// underside or side faces of the energy wave.
		vc.vertex(entry, x0, y0, z0).color(255, 255, 255, alpha).texture(cu0, cv0)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(0.0F, 1.0F, 0.0F);
		vc.vertex(entry, x1, y1, z1).color(255, 255, 255, alpha).texture(cu1, cv1)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(0.0F, 1.0F, 0.0F);
		vc.vertex(entry, x2, y2, z2).color(255, 255, 255, alpha).texture(cu2, cv2)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(0.0F, 1.0F, 0.0F);
		vc.vertex(entry, x3, y3, z3).color(255, 255, 255, alpha).texture(cu3, cv3)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(0.0F, 1.0F, 0.0F);
	}

	private static void drawBox(MatrixStack.Entry entry, VertexConsumer vc,
								float x0, float y0, float z0,
								float x1, float y1, float z1,
								float su0, float sv0, float su1, float sv1,
								float uu0, float uv0, float uu1, float uv1,
								float du0, float dv0, float du1, float dv1,
								boolean drawUp, boolean drawDown, int light) {
		// North (-Z)
		quad(entry, vc, x1, y1, z0, x0, y1, z0, x0, y0, z0, x1, y0, z0,
				su0, sv0, su1, sv1, 0.0F, 0.0F, -1.0F, light);
		// South (+Z)
		quad(entry, vc, x0, y1, z1, x1, y1, z1, x1, y0, z1, x0, y0, z1,
				su0, sv0, su1, sv1, 0.0F, 0.0F, 1.0F, light);
		// West (-X)
		quad(entry, vc, x0, y1, z0, x0, y1, z1, x0, y0, z1, x0, y0, z0,
				su0, sv0, su1, sv1, -1.0F, 0.0F, 0.0F, light);
		// East (+X)
		quad(entry, vc, x1, y1, z1, x1, y1, z0, x1, y0, z0, x1, y0, z1,
				su0, sv0, su1, sv1, 1.0F, 0.0F, 0.0F, light);
		if (drawUp) {
			quad(entry, vc, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1,
					uu0, uv0, uu1, uv1, 0.0F, 1.0F, 0.0F, light);
		}
		if (drawDown) {
			quad(entry, vc, x0, y0, z1, x1, y0, z1, x1, y0, z0, x0, y0, z0,
					du0, dv0, du1, dv1, 0.0F, -1.0F, 0.0F, light);
		}
	}

	private static void quad(MatrixStack.Entry entry, VertexConsumer vc,
							 float x0, float y0, float z0,
							 float x1, float y1, float z1,
							 float x2, float y2, float z2,
							 float x3, float y3, float z3,
							 float u0, float v0, float u1, float v1,
							 float nx, float ny, float nz, int light) {
		vc.vertex(entry, x0, y0, z0).color(255, 255, 255, 255).texture(u0, v0)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
		vc.vertex(entry, x1, y1, z1).color(255, 255, 255, 255).texture(u1, v0)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
		vc.vertex(entry, x2, y2, z2).color(255, 255, 255, 255).texture(u1, v1)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
		vc.vertex(entry, x3, y3, z3).color(255, 255, 255, 255).texture(u0, v1)
				.overlay(OverlayTexture.DEFAULT_UV).light(light).normal(entry, nx, ny, nz);
	}

	@Override
	public Identifier getTexture(BulletEntity entity) {
		return entity.bulletStyle() == BulletEntity.STYLE_MORTAR_SHELL
				? MORTAR_SHELL_TEXTURE : TEXTURE;
	}
}
