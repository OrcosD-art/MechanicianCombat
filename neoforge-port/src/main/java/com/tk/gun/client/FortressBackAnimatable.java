package com.tk.gun.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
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
 * Per-player GeckoLib animatable and second-order spring physics for the
 * chain-slung stowed Fortress Destroyer Gun ({@code back} bone only).
 *
 * <ul>
 *   <li>Horizontal movement swings backward up to {@code 67.5 deg}.</li>
 *   <li>Free-fall swings backward/upward up to {@code 135.0 deg}.</li>
 *   <li>Applies live torso counter-compensation so running chest twist does
 *       not drag the heavy cannon wildly side-to-side.</li>
 *   <li>Distance LOD skips spring stepping beyond 48 blocks from camera.</li>
 * </ul>
 */
public final class FortressBackAnimatable implements GeoAnimatable {
	private static final RawAnimation SWAY =
			RawAnimation.begin().thenLoop("sway");
	private static final Map<UUID, FortressBackAnimatable> INSTANCES =
			new HashMap<>();

	private static final double LOD_MAX_DIST_SQ = 48.0D * 48.0D;
	private static final double MAX_GROUND_PITCH_DEG = 22.5D;
	private static final double MAX_FALL_PITCH_DEG = 135.0D;
	private static final double MAX_ROLL_DEG = 12.0D;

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

	// Second-order spring states
	private double pitchDeg;
	private double pitchVel;
	private double smoothedPitchCeiling = MAX_GROUND_PITCH_DEG;
	private double rollDeg;
	private double rollVel;
	private double sagPx;
	private double sagVel;

	// Cached Molang outputs
	private double outBackPitchDeg;
	private double outCompYDeg;
	private double outRollDeg;
	private double outSagPx;

	public static FortressBackAnimatable forPlayer(PlayerEntity player) {
		return INSTANCES.computeIfAbsent(player.getUuid(),
				uuid -> new FortressBackAnimatable());
	}

	public static void clearSession() {
		INSTANCES.clear();
	}

	public void updateMotion(PlayerEntity player,
							 double chestCompYDeg,
							 double chestCompZDeg) {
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
			}
		} else if (!wasOnGround) {
			double impact = MathHelper.clamp(peakAirFallSpeed / 12.0D, 0.25D, 1.45D);
			sagVel -= 15.0D * impact;
			pitchVel -= 24.0D * impact;
			peakAirFallSpeed = 0.0D;
		}
		wasOnGround = onGround;

		// Dynamic pitch ceiling: 22.5 deg on ground -> up to 135 deg falling.
		// Smoothly track downward ceiling shrink so landing from a 135-deg fall
		// swings back gracefully under spring gravity instead of hard-snapping.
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
			// Hard back-plate stop with muted steel rebound (never clips into torso)
			pitchDeg = 0.0D;
			if (pitchVel < -6.0D) {
				pitchVel = -pitchVel * 0.26D;
			} else {
				pitchVel = 0.0D;
			}
		}

		// Taut-chain tanh soft saturation strictly capped at smoothedPitchCeiling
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

		outBackPitchDeg = tautPitch;
		outRollDeg = tautRoll + clampedCompZ;
		outSagPx = sagPx;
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
		outBackPitchDeg = 0.0D;
		outCompYDeg = 0.0D;
		outRollDeg = 0.0D;
		outSagPx = 0.0D;
	}

	public double smoothedGroundSpeed() {
		return smoothedGroundSpeed;
	}

	/** Outward swing for the {@code back} bone (0..67.5 deg moving, up to 135 deg falling). */
	public double primaryPitchDeg() {
		return outBackPitchDeg;
	}

	/** Live Y counter-compensation resisting chest twist while running. */
	public double compYDeg() {
		return outCompYDeg;
	}

	/** Combined centrifugal/stride roll + live chest roll counter-compensation. */
	public double rollDeg() {
		return outRollDeg;
	}

	/** Landing/jump vertical suspension sag in pixels (-1.25..+0.35 px). */
	public double sagPx() {
		return outSagPx;
	}

	@Override
	public void registerControllers(
			AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "fortress_back_sway", 0,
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
