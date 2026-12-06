package com.tk.gun;

import net.minecraft.entity.Entity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared ballistic trajectory solver and discrete flight model for the
 * Fortress Destroyer Gun's mortar mode.
 *
 * <p>Solves launch speed at a high mortar elevation angle so the parabola apex
 * rises monotonically as landing distance increases, and ignores entities during
 * aim/preview raycasts so the landing marker never snaps onto mobs.</p>
 */
public final class MortarTrajectory {
	public static final double GRAVITY = 0.05D;
	public static final double DRAG = 0.99D;
	public static final double MIN_LAUNCH_SPEED = 0.25D;
	public static final double MAX_LAUNCH_SPEED = 2.40D;
	public static final double MAX_AIM_RANGE = 64.0D;
	public static final int MAX_FLIGHT_TICKS = 160;
	private static final double BASE_PITCH_RAD = Math.toRadians(60.0D);
	private static final double MAX_PITCH_RAD = Math.toRadians(82.0D);
	private static final double UPHILL_CLEARANCE_RAD = Math.toRadians(15.0D);

	public record Result(
			List<Vec3d> points,
			Vec3d launchOrigin,
			Vec3d launchVelocity,
			Vec3d hitPos,
			Vec3d hitNormal,
			boolean hitSurface) {
	}

	private MortarTrajectory() {
	}

	/** Discrete per-tick velocity update shared with server BulletEntity flight. */
	public static Vec3d stepVelocity(Vec3d velocity) {
		return new Vec3d(
				velocity.x * DRAG,
				(velocity.y - GRAVITY) * DRAG,
				velocity.z * DRAG);
	}

	/**
	 * Finds the aimed world point using block-only raycasting (never snaps to
	 * entities), with a ground projection fallback when aiming at the sky.
	 */
	public static Vec3d findAimTarget(World world, Entity shooter,
									  Vec3d eyePos, Vec3d lookDir) {
		Vec3d dir = lookDir.lengthSquared() < 1.0E-8D
				? new Vec3d(0.0D, 0.0D, 1.0D) : lookDir.normalize();
		Vec3d end = eyePos.add(dir.multiply(MAX_AIM_RANGE));
		BlockHitResult blockHit = world.raycast(new RaycastContext(
				eyePos, end,
				RaycastContext.ShapeType.COLLIDER,
				RaycastContext.FluidHandling.NONE,
				shooter));
		if (blockHit.getType() != HitResult.Type.MISS) {
			return blockHit.getPos();
		}
		// Aiming into the sky: project horizontal direction onto terrain below.
		double horizLen = Math.hypot(dir.x, dir.z);
		double hx = horizLen < 1.0E-4D ? 0.0D : dir.x / horizLen;
		double hz = horizLen < 1.0E-4D ? 1.0D : dir.z / horizLen;
		Vec3d probeTop = new Vec3d(
				shooter.getX() + hx * MAX_AIM_RANGE,
				shooter.getY() + 24.0D,
				shooter.getZ() + hz * MAX_AIM_RANGE);
		Vec3d probeBottom = new Vec3d(probeTop.x, shooter.getY() - 48.0D, probeTop.z);
		BlockHitResult ground = world.raycast(new RaycastContext(
				probeTop, probeBottom,
				RaycastContext.ShapeType.COLLIDER,
				RaycastContext.FluidHandling.NONE,
				shooter));
		if (ground.getType() != HitResult.Type.MISS) {
			return ground.getPos();
		}
		return new Vec3d(probeTop.x, shooter.getY(), probeTop.z);
	}

	/** Solves mortar launch velocity whose apex grows with distance and traces blocks. */
	public static Result solve(World world, Entity shooter,
							   Vec3d launchOrigin, Vec3d target) {
		double dx = target.x - launchOrigin.x;
		double dz = target.z - launchOrigin.z;
		double horizDist = Math.hypot(dx, dz);
		double dy = target.y - launchOrigin.y;
		double nx;
		double nz;
		if (horizDist < 1.0E-4D) {
			double yawRad = Math.toRadians(shooter.getYaw());
			nx = -Math.sin(yawRad);
			nz = Math.cos(yawRad);
			horizDist = 3.0D;
		} else {
			nx = dx / horizDist;
			nz = dz / horizDist;
		}
		Vec3d launchVelocity = computeLaunchVelocity(nx, nz, horizDist, dy);
		return simulate(world, shooter, launchOrigin, launchVelocity);
	}

	private static Vec3d computeLaunchVelocity(double nx, double nz,
											   double horizDist, double dy) {
		double targetAngle = Math.atan2(dy, Math.max(0.5D, horizDist));
		double pitch = MathHelper.clamp(
				Math.max(BASE_PITCH_RAD, targetAngle + UPHILL_CLEARANCE_RAD),
				BASE_PITCH_RAD, MAX_PITCH_RAD);

		double maxReach = horizontalRangeAtDeltaY(pitch, MAX_LAUNCH_SPEED, dy);
		double speed;
		if (horizDist >= maxReach) {
			speed = MAX_LAUNCH_SPEED;
		} else {
			double lo = MIN_LAUNCH_SPEED;
			double hi = MAX_LAUNCH_SPEED;
			for (int i = 0; i < 16; i++) {
				double mid = (lo + hi) * 0.5D;
				double r = horizontalRangeAtDeltaY(pitch, mid, dy);
				if (r < horizDist) {
					lo = mid;
				} else {
					hi = mid;
				}
			}
			speed = (lo + hi) * 0.5D;
		}
		double vx = Math.cos(pitch) * speed;
		double vy = Math.sin(pitch) * speed;
		return new Vec3d(nx * vx, vy, nz * vx);
	}

	/** Computes where the descending branch of a discrete-stepped arc crosses y = targetDy. */
	private static double horizontalRangeAtDeltaY(double pitchRad, double speed,
												  double targetDy) {
		double x = 0.0D;
		double y = 0.0D;
		double vx = Math.cos(pitchRad) * speed;
		double vy = Math.sin(pitchRad) * speed;
		for (int t = 0; t < MAX_FLIGHT_TICKS; t++) {
			double nextX = x + vx;
			double nextY = y + vy;
			if (vy <= 0.0D && nextY <= targetDy) {
				double span = y - nextY;
				double frac = span > 1.0E-6D
						? MathHelper.clamp((y - targetDy) / span, 0.0D, 1.0D)
						: 1.0D;
				return x + (nextX - x) * frac;
			}
			x = nextX;
			y = nextY;
			vx *= DRAG;
			vy = (vy - GRAVITY) * DRAG;
		}
		return x;
	}

	/** Traces the discrete mortar trajectory against world blocks only (no entity snapping). */
	public static Result simulate(World world, Entity shooter,
								  Vec3d launchOrigin, Vec3d launchVelocity) {
		List<Vec3d> points = new ArrayList<>(56);
		Vec3d pos = launchOrigin;
		Vec3d vel = launchVelocity;
		points.add(pos);

		Vec3d hitPos = pos;
		Vec3d hitNormal = new Vec3d(0.0D, 1.0D, 0.0D);
		boolean hitSurface = false;

		for (int t = 0; t < MAX_FLIGHT_TICKS; t++) {
			Vec3d next = pos.add(vel);
			BlockHitResult blockHit = world.raycast(new RaycastContext(
					pos, next,
					RaycastContext.ShapeType.COLLIDER,
					RaycastContext.FluidHandling.NONE,
					shooter));
			if (blockHit.getType() != HitResult.Type.MISS) {
				hitPos = blockHit.getPos();
				Direction side = blockHit.getSide();
				hitNormal = new Vec3d(side.getOffsetX(), side.getOffsetY(),
						side.getOffsetZ());
				hitSurface = true;
				points.add(hitPos);
				break;
			}
			pos = next;
			points.add(pos);
			vel = stepVelocity(vel);
			hitPos = pos;
		}
		return new Result(points, launchOrigin, launchVelocity,
				hitPos, hitNormal, hitSurface);
	}
}
