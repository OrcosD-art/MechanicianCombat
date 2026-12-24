package com.tk.gun.client;

import com.tk.gun.TkGun;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;
import software.bernie.geckolib.util.RenderUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Per-player GeckoLib animatable and multi-stage spring + analytical chain
 * physics for the dual-chain stowed heavy cannons ({@code fortress_back},
 * {@code silent_storm_back}, {@code veritas_back}).
 *
 * <ul>
 *   <li>{@code back} (shoulder mounting brackets) stays bolted to the player's
 *       back without clipping or lifting.</li>
 *   <li>{@code sling_gun} drives the primary suspended pendulum around the
 *       shoulder anchor bar (up to 22.5 deg on ground, 135 deg in free-fall,
 *       with smooth landing ceiling and torso twist counter-compensation).</li>
 *   <li>{@code gun} adds delayed heavy-cannon inertia rocking around its hook
 *       axis and subtle barrel seesaw lag.</li>
 *   <li>{@code left_chain_1..4} and {@code right_chain_1..6} solve exact 3D
 *       anchor-to-hook alignment every frame plus symmetric multi-link
 *       catenary slack/whip bowing while keeping both ends locked to the
 *       shoulder ring and cannon hook locator.</li>
 *   <li>Distance LOD skips stepping beyond 48 blocks from the camera.</li>
 * </ul>
 */
public final class FortressBackAnimatable implements GeoAnimatable {
	private static final RawAnimation SWAY =
			RawAnimation.begin().thenLoop("sway");
	private static final Map<UUID, FortressBackAnimatable> INSTANCES =
			new HashMap<>();

	private static final Identifier SILENT_STORM_ID =
			TkGun.id("abyssal_ancient_cannon");
	private static final Identifier VERITAS_ID =
			TkGun.id("veritas_et_justitia");

	private static final double LOD_MAX_DIST_SQ = 48.0D * 48.0D;
	private static final double MAX_GROUND_PITCH_DEG = 22.5D;
	private static final double MAX_FALL_PITCH_DEG = 135.0D;
	private static final double MAX_ROLL_DEG = 12.0D;

	/** Shared shoulder anchor geometry in GeckoLib render space (BB x, y-12, z). */
	private static final double SLING_PX = 0.0D;
	private static final double SLING_PY = 10.5D;
	private static final double SLING_PZ = 3.0D;
	private static final double ANCHOR_LX = -3.11418D;
	private static final double ANCHOR_LY = 10.57403D;
	private static final double ANCHOR_LZ = 3.0D;
	private static final double ANCHOR_RX = 3.29096D;
	private static final double ANCHOR_RY = 10.39725D;
	private static final double ANCHOR_RZ = 3.0D;
	private static final double BIND_RZ_DEG = 45.0D;
	private static final double GUN_BIND_Y_DEG = -90.0D;

	/** Per-cannon authored hook locator offsets (in gun local space), bind angles, and link counts. */
	private enum GunProfile {
		FORTRESS(
				-10.0D, 1.0D, 3.0D, -22.5D, -67.5D,
				0.0D, 5.0D, 4.0D, 4,
				0.0D, 8.5D, -21.5D, 6),
		SILENT_STORM(
				-13.63402D, 2.89457D, 3.0D, -22.5D, -67.5D,
				-0.04098D, 6.10543D, -1.5D, 3,
				0.63402D, 8.85543D, -24.0D, 5),
		VERITAS(
				-12.95574D, -2.34302D, 3.0D, -12.5D, -45.0D,
				-0.15016D, 6.7451D, -2.0D, 4,
				-0.15016D, 7.9951D, -24.75D, 6);

		final double gunPx, gunPy, gunPz;
		final double gunBindZDeg;
		final double bindLzDeg;
		final double locLx, locLy, locLz;
		final int linksL;
		final double locRx, locRy, locRz;
		final int linksR;
		final double restDistL, restRxL, restRzL;
		final double restDistR, restRxR, restRzR;

		GunProfile(double gunPx, double gunPy, double gunPz,
				   double gunBindZDeg, double bindLzDeg,
				   double locLx, double locLy, double locLz, int linksL,
				   double locRx, double locRy, double locRz, int linksR) {
			this.gunPx = gunPx;
			this.gunPy = gunPy;
			this.gunPz = gunPz;
			this.gunBindZDeg = gunBindZDeg;
			this.bindLzDeg = bindLzDeg;
			this.locLx = locLx;
			this.locLy = locLy;
			this.locLz = locLz;
			this.linksL = linksL;
			this.locRx = locRx;
			this.locRy = locRy;
			this.locRz = locRz;
			this.linksR = linksR;

			double[] restHL = computeHookPos(
					gunPx, gunPy, gunPz, gunBindZDeg, locLx, locLy, locLz,
					0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D);
			double[] aimL = solveRestAim(
					restHL[0] - ANCHOR_LX, restHL[1] - ANCHOR_LY,
					restHL[2] - ANCHOR_LZ, bindLzDeg);
			this.restDistL = aimL[0];
			this.restRxL = aimL[1];
			this.restRzL = aimL[2];

			double[] restHR = computeHookPos(
					gunPx, gunPy, gunPz, gunBindZDeg, locRx, locRy, locRz,
					0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D);
			double[] aimR = solveRestAim(
					restHR[0] - ANCHOR_RX, restHR[1] - ANCHOR_RY,
					restHR[2] - ANCHOR_RZ, BIND_RZ_DEG);
			this.restDistR = aimR[0];
			this.restRxR = aimR[1];
			this.restRzR = aimR[2];
		}

		static GunProfile forGunId(Identifier gunId) {
			if (SILENT_STORM_ID.equals(gunId)) {
				return SILENT_STORM;
			}
			if (VERITAS_ID.equals(gunId)) {
				return VERITAS;
			}
			return FORTRESS;
		}
	}

	private final AnimatableInstanceCache cache =
			GeckoLibUtil.createInstanceCache(this);

	// Motion tracking (primitives only: zero per-frame allocation)
	private long lastSampleNanos;
	private double smoothedGroundSpeed;
	private double prevSmoothedSpeed;
	private double stridePhase;
	private float prevBodyYaw;
	private double smoothedYawRate;
	private boolean wasOnGround = true;
	private double peakAirFallSpeed;

	// Primary pendulum spring states (sling_gun)
	private double pitchDeg;
	private double pitchVel;
	private double smoothedPitchCeiling = MAX_GROUND_PITCH_DEG;
	private double rollDeg;
	private double rollVel;
	private double sagPx;
	private double sagVel;

	// Secondary heavy-cannon inertia & chain whip springs
	private double gunRockDeg;
	private double gunRockVel;
	private double gunSeesawDeg;
	private double gunSeesawVel;
	private double chainWhipDeg;
	private double chainWhipVel;

	// Cached Molang outputs
	private double outBackPitchDeg;
	private double outCompYDeg;
	private double outRollDeg;
	private double outSagPx;
	private double outGunRxDeg;
	private double outGunRzDeg;
	private double outLc1RxDeg;
	private double outLc1RzDeg;
	private double outLcBendDeg;
	private double outLcScaleY = 1.0D;
	private double outRc1RxDeg;
	private double outRc1RzDeg;
	private double outRcBendDeg;
	private double outRcScaleY = 1.0D;

	public static FortressBackAnimatable forPlayer(PlayerEntity player) {
		return INSTANCES.computeIfAbsent(player.getUuid(),
				uuid -> new FortressBackAnimatable());
	}

	public static void clearSession() {
		INSTANCES.clear();
	}

	public void updateMotion(PlayerEntity player,
							 Identifier gunId,
							 double chestCompYDeg,
							 double chestCompZDeg) {
		GunProfile profile = GunProfile.forGunId(gunId);
		long now = System.nanoTime();
		if (isBeyondLod(player)) {
			resetSprings();
			lastSampleNanos = now;
			prevBodyYaw = player.bodyYaw;
			wasOnGround = player.isOnGround();
			return;
		}
		double dx = player.getX() - player.prevX;
		double dy = player.getY() - player.prevY;
		double dz = player.getZ() - player.prevZ;
		double rawSpeed = Math.hypot(dx, dz) * 20.0D;
		if (rawSpeed < 0.08D) {
			rawSpeed = 0.0D;
		}
		double rawVy = dy * 20.0D;
		if (lastSampleNanos == 0L || now - lastSampleNanos > 250_000_000L) {
			smoothedGroundSpeed = rawSpeed;
			prevSmoothedSpeed = rawSpeed;
			prevBodyYaw = player.bodyYaw;
			smoothedYawRate = 0.0D;
			wasOnGround = player.isOnGround();
			peakAirFallSpeed = 0.0D;
			lastSampleNanos = now;
			double initCompWeight = MathHelper.clamp(
					(smoothedGroundSpeed - 0.35D) / 3.8D, 0.0D, 1.0D);
			outCompYDeg = MathHelper.clamp(
					chestCompYDeg * initCompWeight, -55.0D, 55.0D);
			outRollDeg = MathHelper.clamp(
					chestCompZDeg * initCompWeight, -25.0D, 25.0D);
			solveChains(profile);
			return;
		}
		double dt = Math.max(1.0E-4D,
				Math.min(0.05D, (now - lastSampleNanos) * 1.0E-9D));
		lastSampleNanos = now;

		// Smooth horizontal speed and acceleration
		double speedAlpha = 1.0D - Math.exp(-dt * 14.0D);
		prevSmoothedSpeed = smoothedGroundSpeed;
		smoothedGroundSpeed += (rawSpeed - smoothedGroundSpeed) * speedAlpha;
		if (smoothedGroundSpeed < 0.02D) {
			smoothedGroundSpeed = 0.0D;
		}
		double accel = (smoothedGroundSpeed - prevSmoothedSpeed) / dt;
		double speedNorm = MathHelper.clamp(smoothedGroundSpeed / 5.6D, 0.0D, 1.0D);

		// Only engage chest twist counter-compensation while moving/running;
		// standing idle (especially sword/hammer battle stance) gets 0 compensation.
		double moveCompWeight = MathHelper.clamp(
				(smoothedGroundSpeed - 0.35D) / 3.8D, 0.0D, 1.0D);
		outCompYDeg = MathHelper.clamp(
				chestCompYDeg * moveCompWeight, -55.0D, 55.0D);
		double clampedCompZ = MathHelper.clamp(
				chestCompZDeg * moveCompWeight, -25.0D, 25.0D);

		// Smooth yaw angular velocity (deg/s) for centrifugal lateral roll
		float yawDelta = MathHelper.wrapDegrees(player.bodyYaw - prevBodyYaw);
		prevBodyYaw = player.bodyYaw;
		double rawYawRate = yawDelta / dt;
		double yawAlpha = 1.0D - Math.exp(-dt * 12.0D);
		smoothedYawRate += (rawYawRate - smoothedYawRate) * yawAlpha;

		// Stride cadence scaled to speed (heavy cannon lower natural frequency)
		if (smoothedGroundSpeed > 0.2D && player.isOnGround()) {
			double hz = 1.35D + 0.18D * smoothedGroundSpeed;
			stridePhase += dt * hz * Math.PI * 2.0D;
			if (stridePhase > Math.PI * 4.0D) {
				stridePhase -= Math.PI * 4.0D;
			}
		}

		// Jump takeoff & landing heavy shock impulses
		boolean onGround = player.isOnGround();
		if (!onGround) {
			if (rawVy < 0.0D) {
				peakAirFallSpeed = Math.max(peakAirFallSpeed, -rawVy);
			}
			if (wasOnGround && rawVy > 0.15D) {
				pitchVel += 45.0D;
				sagVel -= 3.5D;
				gunRockVel += 42.0D;
				chainWhipVel += 65.0D;
			}
		} else if (!wasOnGround) {
			double impact = MathHelper.clamp(peakAirFallSpeed / 12.0D, 0.25D, 1.45D);
			sagVel -= 15.0D * impact;
			pitchVel -= 24.0D * impact;
			gunRockVel -= 55.0D * impact;
			chainWhipVel += 95.0D * impact;
			peakAirFallSpeed = 0.0D;
		}
		wasOnGround = onGround;

		// Dynamic pitch ceiling: 22.5 deg on ground -> up to 135 deg falling.
		double fallFactor = !onGround && rawVy < -0.6D
				? MathHelper.clamp((-rawVy - 0.6D) / 14.0D, 0.0D, 1.0D)
				: 0.0D;
		double targetCeiling = MathHelper.lerp(fallFactor,
				MAX_GROUND_PITCH_DEG, MAX_FALL_PITCH_DEG);
		if (targetCeiling >= smoothedPitchCeiling) {
			double upAlpha = 1.0D - Math.exp(-dt * 14.0D);
			smoothedPitchCeiling += (targetCeiling - smoothedPitchCeiling) * upAlpha;
		} else {
			double floorCap = Math.max(targetCeiling, pitchDeg * 1.05D);
			double downAlpha = 1.0D - Math.exp(-dt * 8.0D);
			smoothedPitchCeiling += (floorCap - smoothedPitchCeiling) * downAlpha;
			if (smoothedPitchCeiling < targetCeiling) {
				smoothedPitchCeiling = targetCeiling;
			}
		}

		// 1. Primary pitch spring (outward swing from back)
		double stridePulse = 0.5D + 0.5D * Math.sin(stridePhase);
		double accelKick = MathHelper.clamp(accel * 0.55D, -4.5D, 7.0D);
		double groundTarget = (12.0D * speedNorm)
				+ (9.5D * speedNorm * stridePulse)
				+ accelKick;
		double fallTarget = fallFactor * 155.0D;
		double pitchTarget = Math.max(groundTarget, fallTarget);
		double pitchForce = (pitchTarget - pitchDeg) * 32.0D - pitchVel * 7.4D;
		pitchVel += pitchForce * dt;
		pitchDeg += pitchVel * dt;
		if (pitchDeg < 0.0D) {
			// Hard back-plate stop with muted steel rebound
			pitchDeg = 0.0D;
			if (pitchVel < -6.0D) {
				chainWhipVel += Math.min(80.0D, -pitchVel * 0.6D);
				pitchVel = -pitchVel * 0.26D;
			} else {
				pitchVel = 0.0D;
			}
		}

		double tautScale = Math.max(1.0D, smoothedPitchCeiling * 0.78D);
		double tautPitch = smoothedPitchCeiling * Math.tanh(pitchDeg / tautScale);

		// 2. Lateral roll spring (centrifugal turn swing + gentle stride sway)
		double centrifugal = MathHelper.clamp(-smoothedYawRate * 0.042D, -10.5D, 10.5D);
		double strideRoll = 3.5D * speedNorm * Math.cos(stridePhase * 0.5D);
		double rollTarget = centrifugal + strideRoll;
		double rollForce = (rollTarget - rollDeg) * 30.0D - rollVel * 7.2D;
		rollVel += rollForce * dt;
		rollDeg += rollVel * dt;
		double tautRoll = MAX_ROLL_DEG * Math.tanh(rollDeg / 11.0D);

		// 3. Vertical chain-suspension sag spring (pixels)
		double sagForce = (0.0D - sagPx) * 82.0D - sagVel * 11.2D;
		sagVel += sagForce * dt;
		sagPx = MathHelper.clamp(sagPx + sagVel * dt, -1.25D, 0.35D);

		// 4. Secondary heavy-cannon lag springs (delayed rocking around hook axis
		//    + subtle seesaw tilt during turns and stride impulses)
		double rockTarget = MathHelper.clamp(
				-pitchVel * 0.045D + sagVel * 0.28D, -9.0D, 9.0D);
		double rockForce = (rockTarget - gunRockDeg) * 46.0D - gunRockVel * 8.2D;
		gunRockVel += rockForce * dt;
		gunRockDeg = MathHelper.clamp(gunRockDeg + gunRockVel * dt, -10.0D, 10.0D);

		double seesawTarget = MathHelper.clamp(
				-rollVel * 0.045D + 1.4D * speedNorm * Math.sin(stridePhase),
				-4.5D, 4.5D);
		double seesawForce = (seesawTarget - gunSeesawDeg) * 40.0D - gunSeesawVel * 7.8D;
		gunSeesawVel += seesawForce * dt;
		gunSeesawDeg = MathHelper.clamp(gunSeesawDeg + gunSeesawVel * dt, -5.0D, 5.0D);

		// 5. Chain whip / catenary ripple spring (excited by shocks & sudden stops)
		double whipDrive = MathHelper.clamp(-accel * 0.45D, -5.0D, 6.0D);
		double whipForce = (whipDrive - chainWhipDeg) * 58.0D - chainWhipVel * 8.6D;
		chainWhipVel += whipForce * dt;
		chainWhipDeg = MathHelper.clamp(chainWhipDeg + chainWhipVel * dt, -12.0D, 18.0D);

		outBackPitchDeg = tautPitch;
		outRollDeg = tautRoll + clampedCompZ;
		outSagPx = sagPx;
		outGunRxDeg = gunRockDeg;
		outGunRzDeg = gunSeesawDeg;

		solveChains(profile);
	}

	/**
	 * Computes exact live 3D positions of {@code left_chain_end} and
	 * {@code right_chain_end} on the moving gun, then solves both multi-link
	 * chains analytically so every link curves naturally while keeping both ends
	 * locked to the shoulder brackets and cannon hook rings.
	 */
	private void solveChains(GunProfile profile) {
		double[] liveHL = computeHookPos(
				profile.gunPx, profile.gunPy, profile.gunPz,
				profile.gunBindZDeg,
				profile.locLx, profile.locLy, profile.locLz,
				outBackPitchDeg, outCompYDeg, outRollDeg, outSagPx,
				outGunRxDeg, outGunRzDeg);
		double[] solvedL = solveChainToHook(
				liveHL[0] - ANCHOR_LX, liveHL[1] - ANCHOR_LY, liveHL[2] - ANCHOR_LZ,
				profile.bindLzDeg, profile.restDistL, profile.restRxL, profile.restRzL,
				profile.linksL, chainWhipDeg);
		outLc1RxDeg = solvedL[0];
		outLc1RzDeg = solvedL[1];
		outLcBendDeg = solvedL[2];
		outLcScaleY = solvedL[3];

		double[] liveHR = computeHookPos(
				profile.gunPx, profile.gunPy, profile.gunPz,
				profile.gunBindZDeg,
				profile.locRx, profile.locRy, profile.locRz,
				outBackPitchDeg, outCompYDeg, outRollDeg, outSagPx,
				outGunRxDeg, outGunRzDeg);
		double[] solvedR = solveChainToHook(
				liveHR[0] - ANCHOR_RX, liveHR[1] - ANCHOR_RY, liveHR[2] - ANCHOR_RZ,
				BIND_RZ_DEG, profile.restDistR, profile.restRxR, profile.restRzR,
				profile.linksR, chainWhipDeg * 1.15D);
		outRc1RxDeg = solvedR[0];
		outRc1RzDeg = solvedR[1];
		outRcBendDeg = solvedR[2];
		outRcScaleY = solvedR[3];
	}

	/**
	 * Mirrors GeckoLib's exact {@code sling_gun -> gun} transform in render space:
	 * {@code rotX = -rad(animX)}, {@code rotY = -rad(animY)}, {@code rotZ = +rad(animZ)}
	 * applied in {@code Rz * Ry * Rx} order around each bone's pivot.
	 */
	private static double[] computeHookPos(
			double gunPx, double gunPy, double gunPz,
			double gunBindZDeg,
			double locX, double locY, double locZ,
			double slingPitchDeg, double slingCompYDeg, double slingRollDeg,
			double slingSagPx, double gunAnimRxDeg, double gunAnimRzDeg) {
		// 1. Gun local rotation around gunPivot: Rz(bindZ + animRz) * Ry(bindY) * Rx(-animRx)
		double gx = locX;
		double gy = locY;
		double gz = locZ;
		double gRx = Math.toRadians(-gunAnimRxDeg);
		double gRy = Math.toRadians(GUN_BIND_Y_DEG);
		double gRz = Math.toRadians(gunBindZDeg + gunAnimRzDeg);
		double cgx = Math.cos(gRx), sgx = Math.sin(gRx);
		double y1 = cgx * gy - sgx * gz;
		double z1 = sgx * gy + cgx * gz;
		double x1 = gx;
		double cgy = Math.cos(gRy), sgy = Math.sin(gRy);
		double x2 = cgy * x1 + sgy * z1;
		double z2 = -sgy * x1 + cgy * z1;
		double y2 = y1;
		double cgz = Math.cos(gRz), sgz = Math.sin(gRz);
		double x3 = cgz * x2 - sgz * y2 + gunPx;
		double y3 = sgz * x2 + cgz * y2 + gunPy;
		double z3 = z2 + gunPz;

		// 2. Sling pendulum transform around SLING_P + vertical sag
		double sx = x3 - SLING_PX;
		double sy = y3 - SLING_PY;
		double sz = z3 - SLING_PZ;
		double sRx = Math.toRadians(-slingPitchDeg);
		double sRy = Math.toRadians(-slingCompYDeg);
		double sRz = Math.toRadians(slingRollDeg);
		double csx = Math.cos(sRx), ssx = Math.sin(sRx);
		double sy1 = csx * sy - ssx * sz;
		double sz1 = ssx * sy + csx * sz;
		double sx1 = sx;
		double csy = Math.cos(sRy), ssy = Math.sin(sRy);
		double sx2 = csy * sx1 + ssy * sz1;
		double sz2 = -ssy * sx1 + csy * sz1;
		double sy2 = sy1;
		double csz = Math.cos(sRz), ssz = Math.sin(sRz);
		double wx = csz * sx2 - ssz * sy2 + SLING_PX;
		double wy = ssz * sx2 + csz * sy2 + SLING_PY + slingSagPx;
		double wz = sz2 + SLING_PZ;
		return new double[]{wx, wy, wz};
	}

	private static double[] solveRestAim(double dx, double dy, double dz,
										 double bindZDeg) {
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (dist < 1.0E-5D) {
			return new double[]{1.0D, 0.0D, 0.0D};
		}
		double ux = dx / dist;
		double uy = dy / dist;
		double uz = dz / dist;
		double rxDeg = -Math.toDegrees(Math.asin(MathHelper.clamp(-uz, -1.0D, 1.0D)));
		double rzDeg = Math.toDegrees(Math.atan2(ux, -uy)) - bindZDeg;
		return new double[]{dist, rxDeg, rzDeg};
	}

	/**
	 * Returns {@code [link1AnimRx, link1AnimRz, perChildLinkBendRx, link1ScaleY]}.
	 */
	private static double[] solveChainToHook(
			double dx, double dy, double dz,
			double bindZDeg, double restDist,
			double restRxDeg, double restRzDeg,
			int linkCount, double whipDeg) {
		double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (dist < 1.0E-5D || restDist < 1.0E-5D) {
			return new double[]{0.0D, 0.0D, 0.0D, 1.0D};
		}
		double ux = dx / dist;
		double uy = dy / dist;
		double uz = dz / dist;
		double animRxBase = -Math.toDegrees(Math.asin(MathHelper.clamp(-uz, -1.0D, 1.0D)))
				- restRxDeg;
		double rawRz = Math.toDegrees(Math.atan2(ux, -uy)) - bindZDeg - restRzDeg;
		double animRz = MathHelper.wrapDegrees((float) rawRz);

		double ratio = dist / restDist;
		double scaleY = ratio > 1.0D ? MathHelper.clamp(ratio, 1.0D, 1.18D) : 1.0D;
		double slackBendDeg = 0.0D;
		if (ratio < 0.998D) {
			double clamped = Math.max(0.76D, ratio);
			slackBendDeg = Math.toDegrees(Math.sqrt(6.0D * (1.0D - clamped)));
		}
		// Symmetric multi-link arch: link 1 tilts outward by +bend while links 2..N
		// curve back by -2*bend/(N-1) so the chain bows in the middle yet lands
		// right on the lower hook locator.
		double totalBendDeg = MathHelper.clamp(slackBendDeg + whipDeg, -14.0D, 26.0D);
		int childLinks = Math.max(1, linkCount - 1);
		double perChildBend = (-2.0D * totalBendDeg) / childLinks;
		return new double[]{
				animRxBase + totalBendDeg,
				animRz,
				perChildBend,
				scaleY
		};
	}

	private static boolean isBeyondLod(PlayerEntity player) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.gameRenderer == null
				|| client.gameRenderer.getCamera() == null) {
			return false;
		}
		Vec3d cam = client.gameRenderer.getCamera().getPos();
		return player.getPos().squaredDistanceTo(cam) > LOD_MAX_DIST_SQ;
	}

	private void resetSprings() {
		smoothedGroundSpeed = 0.0D;
		prevSmoothedSpeed = 0.0D;
		smoothedYawRate = 0.0D;
		peakAirFallSpeed = 0.0D;
		pitchDeg = 0.0D;
		pitchVel = 0.0D;
		smoothedPitchCeiling = MAX_GROUND_PITCH_DEG;
		rollDeg = 0.0D;
		rollVel = 0.0D;
		sagPx = 0.0D;
		sagVel = 0.0D;
		gunRockDeg = 0.0D;
		gunRockVel = 0.0D;
		gunSeesawDeg = 0.0D;
		gunSeesawVel = 0.0D;
		chainWhipDeg = 0.0D;
		chainWhipVel = 0.0D;
		outBackPitchDeg = 0.0D;
		outCompYDeg = 0.0D;
		outRollDeg = 0.0D;
		outSagPx = 0.0D;
		outGunRxDeg = 0.0D;
		outGunRzDeg = 0.0D;
		outLc1RxDeg = 0.0D;
		outLc1RzDeg = 0.0D;
		outLcBendDeg = 0.0D;
		outLcScaleY = 1.0D;
		outRc1RxDeg = 0.0D;
		outRc1RzDeg = 0.0D;
		outRcBendDeg = 0.0D;
		outRcScaleY = 1.0D;
	}

	public double smoothedGroundSpeed() { return smoothedGroundSpeed; }
	public double primaryPitchDeg() { return outBackPitchDeg; }
	public double compYDeg() { return outCompYDeg; }
	public double rollDeg() { return outRollDeg; }
	public double sagPx() { return outSagPx; }
	public double gunRxDeg() { return outGunRxDeg; }
	public double gunRzDeg() { return outGunRzDeg; }
	public double leftChain1RxDeg() { return outLc1RxDeg; }
	public double leftChain1RzDeg() { return outLc1RzDeg; }
	public double leftChainBendDeg() { return outLcBendDeg; }
	public double leftChainScaleY() { return outLcScaleY; }
	public double rightChain1RxDeg() { return outRc1RxDeg; }
	public double rightChain1RzDeg() { return outRc1RzDeg; }
	public double rightChainBendDeg() { return outRcBendDeg; }
	public double rightChainScaleY() { return outRcScaleY; }

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "sway", 0,
				state -> state.setAndContinue(SWAY)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}

	@Override
	public double getTick(Object object) {
		return RenderUtil.getCurrentTick();
	}
}
