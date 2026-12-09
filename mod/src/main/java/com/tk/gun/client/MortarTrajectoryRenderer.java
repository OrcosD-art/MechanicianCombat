package com.tk.gun.client;

import com.tk.gun.MortarTrajectory;
import com.tk.gun.TkGun;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.List;

/**
 * Renders the curved mortar trajectory ribbon and looping lock-on landing marker.
 *
 * <ul>
 *   <li>Instead of drawing the entire sky-high parabola, both the launch side
 *       and (when visor-occluded) the landing side stay visible up to roughly
 *       10 blocks above their respective endpoints and fade smoothly to
 *       transparent above that height.</li>
 *   <li>Visor occluded (helmet closed): renders both launch and landing ribbon
 *       segments, the 6-frame looping {@code lock-on} landing target ring, and
 *       the landing arrow.</li>
 *   <li>Visor open (helmet unoccluded): renders only the ascending launch
 *       segment with no landing marker.</li>
 * </ul>
 */
public final class MortarTrajectoryRenderer {
	private static final Identifier TRAJECTORY_TEXTURE =
			TkGun.id("textures/entity/mortar_trajectory.png");
	private static final Identifier TARGET_TEXTURE =
			TkGun.id("textures/entity/mortar_target.png");
	private static final Identifier ARROW_TEXTURE =
			TkGun.id("textures/entity/mortar_arrow.png");
	private static final float RIBBON_HALF_WIDTH = 0.15625F;
	/** Non-transparent arrow columns in 16x16 mortar_trajectory.png span x=0..4. */
	private static final float TRAJECTORY_U_MAX = 5.0F / 16.0F;
	private static final float TARGET_HALF_SIZE = 2.0F;
	/** 6 frames @ 100 ms/frame (= 2 ticks/frame) from lock-on.gif. */
	private static final int TARGET_FRAME_COUNT = 6;
	private static final int TARGET_FRAME_TICKS = 2;
	private static final float UNOCCLUDED_FADE_START = 0.45F;
	/** Height above launch/landing where trajectory ribbon starts fading out. */
	private static final double ENDPOINT_FADE_START_HEIGHT = 10.0D;
	/** Height above launch/landing where trajectory ribbon becomes fully transparent. */
	private static final double ENDPOINT_FADE_END_HEIGHT = 14.0D;
	private static final double SHELL_FADE_INNER_RADIUS = 2.0D;
	private static final double SHELL_FADE_OUTER_RADIUS = 5.0D;
	private static final double ORIGIN_SMOOTH_RATE = 32.0D;
	private static final double TARGET_SMOOTH_RATE = 18.0D;

	private static volatile MortarTrajectory.Result latestResult;
	private static Vec3d smoothedOrigin;
	private static Vec3d smoothedTarget;
	private static long lastSmoothNanos;

	private MortarTrajectoryRenderer() {
	}

	public static MortarTrajectory.Result latestResult() {
		return latestResult;
	}

	public static void clear() {
		latestResult = null;
		smoothedOrigin = null;
		smoothedTarget = null;
		lastSmoothNanos = 0L;
	}

	/** Computes and caches the current local player's mortar trajectory. */
	public static MortarTrajectory.Result computeForLocalPlayer(
			MinecraftClient client, float tickDelta) {
		if (client == null || client.player == null || client.world == null) {
			clear();
			return null;
		}
		PlayerEntity player = client.player;
		if (!TkGun.holdingGun(player)
				|| !TkGun.definition(player).id().equals(TkGun.id("bowgun"))
				|| !GunClientState.isMortarPreviewActive(player.getId())) {
			clear();
			return null;
		}
		Camera camera = client.gameRenderer.getCamera();
		Vec3d camPos = camera.getPos();
		Vec3d camDir = Vec3d.fromPolar(camera.getPitch(), camera.getYaw());
		Vec3d cameraTarget = MortarTrajectory.findAimTarget(
				client.world, player, camPos, camDir);
		Vec3d rawOrigin = launchOrigin(player, tickDelta);

		// Continuously rotate the camera aim vector around Y by the lag between
		// the 8 deg/tick body yaw and camera yaw (no threshold or parallax snap).
		float bodyYaw = ThunderHammerExAimController.renderYaw(player, tickDelta);
		float deltaYaw = MathHelper.wrapDegrees(bodyYaw - camera.getYaw());
		double dx = cameraTarget.x - rawOrigin.x;
		double dz = cameraTarget.z - rawOrigin.z;
		double horizDist = Math.hypot(dx, dz);
		if (horizDist < 1.5D) {
			double yawRad = Math.toRadians(bodyYaw);
			dx = -Math.sin(yawRad) * 1.5D;
			dz = Math.cos(yawRad) * 1.5D;
		} else if (Math.abs(deltaYaw) > 1.0E-3F) {
			double rad = Math.toRadians(deltaYaw);
			double cos = Math.cos(rad);
			double sin = Math.sin(rad);
			double rotX = dx * cos - dz * sin;
			double rotZ = dx * sin + dz * cos;
			dx = rotX;
			dz = rotZ;
		}
		Vec3d rawTarget = new Vec3d(rawOrigin.x + dx, cameraTarget.y,
				rawOrigin.z + dz);

		// Frame-rate-independent damping removes 20 Hz tick quantization and
		// single-frame terrain-ledge snaps during horizontal panning.
		long nowNanos = System.nanoTime();
		if (smoothedOrigin == null || smoothedTarget == null
				|| lastSmoothNanos == 0L
				|| nowNanos - lastSmoothNanos > 250_000_000L) {
			smoothedOrigin = rawOrigin;
			smoothedTarget = rawTarget;
		} else {
			double dt = Math.max(0.0D,
					Math.min(0.1D, (nowNanos - lastSmoothNanos) * 1.0E-9D));
			double originAlpha = 1.0D - Math.exp(-dt * ORIGIN_SMOOTH_RATE);
			double targetAlpha = 1.0D - Math.exp(-dt * TARGET_SMOOTH_RATE);
			smoothedOrigin = smoothedOrigin.lerp(rawOrigin, originAlpha);
			smoothedTarget = smoothedTarget.lerp(rawTarget, targetAlpha);
		}
		lastSmoothNanos = nowNanos;

		MortarTrajectory.Result result = MortarTrajectory.solve(
				client.world, player, smoothedOrigin, smoothedTarget);
		latestResult = result;
		return result;
	}

	private static Vec3d launchOrigin(PlayerEntity player, float tickDelta) {
		Vec3d playerCenter = player.getLerpedPos(tickDelta).add(0.0D, 1.0D, 0.0D);
		Vec3d aim = com.tk.gun.client.rig.BowgunRigRenderer
				.aimPosition(player.getId());
		if (aim == null) {
			aim = TkGunClient.aimWorldPos();
		}
		if (aim != null && aim.squaredDistanceTo(playerCenter) <= 9.0D) {
			return aim;
		}
		Vec3d muzzle = TkGunClient.muzzleWorldPos();
		if (muzzle != null && muzzle.squaredDistanceTo(playerCenter) <= 9.0D) {
			return muzzle;
		}
		double yawRad = Math.toRadians(
				ThunderHammerExAimController.renderYaw(player, tickDelta));
		return player.getLerpedPos(tickDelta).add(-Math.sin(yawRad) * 0.65D, 1.35D,
				Math.cos(yawRad) * 0.65D);
	}

	public static void register() {
		WorldRenderEvents.AFTER_ENTITIES.register(context -> {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client.options.hudHidden || context.world() == null
					|| client.player == null) {
				latestResult = null;
				return;
			}
			float tickDelta = context.tickCounter().getTickDelta(false);
			MortarTrajectory.Result result = computeForLocalPlayer(client, tickDelta);
			if (result == null || result.points().size() < 2) {
				return;
			}
			boolean visorOccluded = HelmetClientState.isVisorOccluded(client.player);
			VertexConsumerProvider consumers = context.consumers();
			MatrixStack matrices = context.matrixStack();
			Camera camera = context.camera();
			Vec3d camPos = camera.getPos();
			long worldTime = context.world().getTime();

			matrices.push();
			Matrix4f matrix = matrices.peek().getPositionMatrix();
			List<Vec3d> flyingShells = activeMortarShellPositions(
					client, tickDelta);
			drawTrajectoryRibbon(matrix, consumers, result.points(), camPos,
					visorOccluded, flyingShells);
			if (visorOccluded && result.hitSurface()) {
				drawTargetRing(matrix, consumers, result.hitPos(),
						result.hitNormal(), camPos, worldTime);
				drawLandingArrow(matrix, consumers, result.hitPos(),
						camera, camPos, worldTime, tickDelta);
			}
			matrices.pop();
		});
	}

	private static List<Vec3d> activeMortarShellPositions(MinecraftClient client,
														  float tickDelta) {
		if (client.world == null || client.player == null) {
			return List.of();
		}
		List<com.tk.gun.entity.BulletEntity> shells =
				client.world.getEntitiesByClass(
						com.tk.gun.entity.BulletEntity.class,
						client.player.getBoundingBox().expand(80.0D),
						b -> b.isAlive()
								&& b.bulletStyle()
										== com.tk.gun.entity.BulletEntity.STYLE_MORTAR_SHELL);
		if (shells.isEmpty()) {
			return List.of();
		}
		List<Vec3d> positions = new java.util.ArrayList<>(shells.size());
		for (com.tk.gun.entity.BulletEntity shell : shells) {
			positions.add(shell.getLerpedPos(tickDelta));
		}
		return positions;
	}

	private static float shellProximityFade(Vec3d point, List<Vec3d> shells) {
		if (shells.isEmpty()) {
			return 1.0F;
		}
		double minDist = Double.MAX_VALUE;
		for (Vec3d shellPos : shells) {
			double d = point.distanceTo(shellPos);
			if (d < minDist) {
				minDist = d;
			}
		}
		if (minDist <= SHELL_FADE_INNER_RADIUS) {
			return 0.0F;
		}
		if (minDist >= SHELL_FADE_OUTER_RADIUS) {
			return 1.0F;
		}
		return (float) ((minDist - SHELL_FADE_INNER_RADIUS)
				/ (SHELL_FADE_OUTER_RADIUS - SHELL_FADE_INNER_RADIUS));
	}

	private static int findApexIndex(List<Vec3d> points) {
		int apex = 0;
		double maxY = points.get(0).y;
		for (int i = 1; i < points.size(); i++) {
			double y = points.get(i).y;
			if (y >= maxY) {
				maxY = y;
				apex = i;
			} else {
				break;
			}
		}
		return Math.max(1, Math.min(points.size() - 1, apex));
	}

	private static float unoccludedAlphaFactor(float progress) {
		if (progress <= UNOCCLUDED_FADE_START) {
			return 1.0F;
		}
		float fade = (progress - UNOCCLUDED_FADE_START)
				/ (1.0F - UNOCCLUDED_FADE_START);
		return MathHelper.clamp(1.0F - fade, 0.0F, 1.0F);
	}

	private static float heightFadeFactor(double heightAboveAnchor) {
		if (heightAboveAnchor <= ENDPOINT_FADE_START_HEIGHT) {
			return 1.0F;
		}
		if (heightAboveAnchor >= ENDPOINT_FADE_END_HEIGHT) {
			return 0.0F;
		}
		return (float) ((ENDPOINT_FADE_END_HEIGHT - heightAboveAnchor)
				/ (ENDPOINT_FADE_END_HEIGHT - ENDPOINT_FADE_START_HEIGHT));
	}

	private static float vertexEndpointAlpha(int vertexIndex,
											 List<Vec3d> points,
											 int apexIndex,
											 double originY,
											 double endY,
											 boolean fullArc,
											 boolean smoothLowApexCliff,
											 float unoccludedProgress) {
		Vec3d point = points.get(vertexIndex);
		if (vertexIndex <= apexIndex) {
			float alpha = heightFadeFactor(point.y - originY);
			if (!fullArc) {
				alpha = Math.min(alpha, unoccludedAlphaFactor(unoccludedProgress));
			} else if (smoothLowApexCliff) {
				float apexTaper = MathHelper.clamp(
						(apexIndex - vertexIndex) / 4.0F, 0.0F, 1.0F);
				alpha = Math.min(alpha, apexTaper);
			}
			return alpha;
		}
		if (!fullArc) {
			return 0.0F;
		}
		return heightFadeFactor(point.y - endY);
	}

	private static void drawTrajectoryRibbon(Matrix4f matrix,
											 VertexConsumerProvider consumers,
											 List<Vec3d> points,
											 Vec3d camPos,
											 boolean fullArc,
											 List<Vec3d> flyingShells) {
		RenderLayer layer = RenderLayer.getEntityTranslucent(TRAJECTORY_TEXTURE);
		VertexConsumer buffer = consumers.getBuffer(layer);
		int apexIndex = findApexIndex(points);
		int endIndex = fullArc ? points.size() - 1 : apexIndex;
		double originY = points.get(0).y;
		double endY = points.get(points.size() - 1).y;
		double apexY = points.get(apexIndex).y;
		boolean smoothLowApexCliff = fullArc
				&& (apexY - originY) < ENDPOINT_FADE_END_HEIGHT
				&& (apexY - endY) > ENDPOINT_FADE_END_HEIGHT;
		double totalAscentDist = 0.0D;
		if (!fullArc) {
			for (int i = 0; i < apexIndex; i++) {
				totalAscentDist += points.get(i).distanceTo(points.get(i + 1));
			}
			totalAscentDist = Math.max(1.0E-3D, totalAscentDist);
		}
		float scroll = -(float) ((System.nanoTime() % 1_000_000_000L) / 1.0E9D);
		float distanceAccum = 0.0F;
		for (int i = 0; i < endIndex; i++) {
			Vec3d a = points.get(i);
			Vec3d b = points.get(i + 1);
			Vec3d seg = b.subtract(a);
			double segLen = seg.length();
			if (segLen < 1.0E-4D) {
				continue;
			}
			Vec3d mid = a.add(b).multiply(0.5D);
			Vec3d toCam = camPos.subtract(mid);
			Vec3d side = seg.crossProduct(toCam);
			if (side.lengthSquared() < 1.0E-6D) {
				side = new Vec3d(1.0D, 0.0D, 0.0D);
			} else {
				side = side.normalize().multiply(RIBBON_HALF_WIDTH);
			}
			float dist0 = distanceAccum;
			float v0 = dist0 * 0.5F + scroll;
			distanceAccum += (float) segLen;
			float dist1 = distanceAccum;
			float v1 = dist1 * 0.5F + scroll;

			float prog0 = fullArc ? 0.0F : (float) (dist0 / totalAscentDist);
			float prog1 = fullArc ? 0.0F : (float) (dist1 / totalAscentDist);
			float f0 = vertexEndpointAlpha(i, points, apexIndex, originY, endY,
					fullArc, smoothLowApexCliff, prog0);
			float f1 = vertexEndpointAlpha(i + 1, points, apexIndex, originY, endY,
					fullArc, smoothLowApexCliff, prog1);
			f0 *= shellProximityFade(a, flyingShells);
			f1 *= shellProximityFade(b, flyingShells);
			int alpha0 = Math.round(220.0F * f0);
			int alpha1 = Math.round(220.0F * f1);
			if (alpha0 <= 1 && alpha1 <= 1) {
				continue;
			}

			Vec3d aL = a.subtract(side).subtract(camPos);
			Vec3d aR = a.add(side).subtract(camPos);
			Vec3d bR = b.add(side).subtract(camPos);
			Vec3d bL = b.subtract(side).subtract(camPos);

			emitGradientQuad(matrix, buffer, aL, aR, bR, bL,
					0.0F, v0, TRAJECTORY_U_MAX, v1, alpha0, alpha1);
			emitGradientQuad(matrix, buffer, bL, bR, aR, aL,
					0.0F, v1, TRAJECTORY_U_MAX, v0, alpha1, alpha0);
		}
	}

	private static void drawTargetRing(Matrix4f matrix,
									   VertexConsumerProvider consumers,
									   Vec3d hitPos, Vec3d normal,
									   Vec3d camPos, long worldTime) {
		RenderLayer layer = RenderLayer.getEntityTranslucent(TARGET_TEXTURE);
		VertexConsumer buffer = consumers.getBuffer(layer);
		int frame = (int) ((worldTime / TARGET_FRAME_TICKS) % TARGET_FRAME_COUNT);
		float v0 = frame / (float) TARGET_FRAME_COUNT;
		float v1 = (frame + 1) / (float) TARGET_FRAME_COUNT;

		Vec3d n = normal.lengthSquared() < 1.0E-4D
				? new Vec3d(0.0D, 1.0D, 0.0D) : normal.normalize();
		Vec3d ref = Math.abs(n.y) > 0.9D
				? new Vec3d(1.0D, 0.0D, 0.0D) : new Vec3d(0.0D, 1.0D, 0.0D);
		Vec3d tangentA = n.crossProduct(ref).normalize().multiply(TARGET_HALF_SIZE);
		Vec3d tangentB = n.crossProduct(tangentA).normalize().multiply(TARGET_HALF_SIZE);
		Vec3d center = hitPos.add(n.multiply(0.05D)).subtract(camPos);

		Vec3d p0 = center.subtract(tangentA).subtract(tangentB);
		Vec3d p1 = center.add(tangentA).subtract(tangentB);
		Vec3d p2 = center.add(tangentA).add(tangentB);
		Vec3d p3 = center.subtract(tangentA).add(tangentB);
		emitQuad(matrix, buffer, p0, p1, p2, p3, 0.0F, v0, 1.0F, v1, 240);
		emitQuad(matrix, buffer, p3, p2, p1, p0, 0.0F, v1, 1.0F, v0, 240);
	}

	private static void drawLandingArrow(Matrix4f matrix,
										 VertexConsumerProvider consumers,
										 Vec3d hitPos, Camera camera,
										 Vec3d camPos, long worldTime,
										 float tickDelta) {
		RenderLayer layer = RenderLayer.getEntityTranslucent(ARROW_TEXTURE);
		VertexConsumer buffer = consumers.getBuffer(layer);
		float bob = MathHelper.sin((worldTime + tickDelta) * 0.25F) * 0.18F;
		Vec3d center = hitPos.add(0.0D, 1.15D + bob, 0.0D).subtract(camPos);
		Vector3f right = camera.getRotation().transform(new Vector3f(0.45F, 0.0F, 0.0F));
		Vector3f up = new Vec3d(0.0D, 0.45D, 0.0D).toVector3f();
		Vec3d p0 = center.add(-right.x - up.x, -right.y - up.y, -right.z - up.z);
		Vec3d p1 = center.add(right.x - up.x, right.y - up.y, right.z - up.z);
		Vec3d p2 = center.add(right.x + up.x, right.y + up.y, right.z + up.z);
		Vec3d p3 = center.add(-right.x + up.x, -right.y + up.y, -right.z + up.z);
		emitQuad(matrix, buffer, p0, p1, p2, p3, 0.0F, 1.0F, 1.0F, 0.0F, 240);
		emitQuad(matrix, buffer, p3, p2, p1, p0, 0.0F, 0.0F, 1.0F, 1.0F, 240);
	}

	private static void emitQuad(Matrix4f matrix, VertexConsumer buffer,
								 Vec3d p0, Vec3d p1, Vec3d p2, Vec3d p3,
								 float u0, float v0, float u1, float v1,
								 int alpha) {
		emitGradientQuad(matrix, buffer, p0, p1, p2, p3,
				u0, v0, u1, v1, alpha, alpha);
	}

	private static void emitGradientQuad(Matrix4f matrix, VertexConsumer buffer,
										 Vec3d p0, Vec3d p1, Vec3d p2, Vec3d p3,
										 float u0, float v0, float u1, float v1,
										 int alphaStart, int alphaEnd) {
		putVertex(matrix, buffer, p0, u0, v0, alphaStart);
		putVertex(matrix, buffer, p1, u1, v0, alphaStart);
		putVertex(matrix, buffer, p2, u1, v1, alphaEnd);
		putVertex(matrix, buffer, p3, u0, v1, alphaEnd);
	}

	private static void putVertex(Matrix4f matrix, VertexConsumer buffer,
								  Vec3d p, float u, float v, int alpha) {
		buffer.vertex(matrix, (float) p.x, (float) p.y, (float) p.z)
				.color(255, 255, 255, alpha)
				.texture(u, v)
				.overlay(OverlayTexture.DEFAULT_UV)
				.light(LightmapTextureManager.MAX_LIGHT_COORDINATE)
				.normal(0.0F, 1.0F, 0.0F);
	}
}
