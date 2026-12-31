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
 *       shoulder anchor bar (up to 46 deg on ground to clear enlarged walking
 *       strides, 135 deg in free-fall, with smooth landing ceiling and torso
 *       twist counter-compensation).</li>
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
	private static final double MAX_GROUND_PITCH_DEG = 44.0D;
	private static final double MAX_ROLL_SLIDE_PITCH_DEG = 16.0D;
	private static final double MAX_ELYTRA_PITCH_DEG = 22.0D;
	private static final double MAX_WATER_PITCH_DEG = 28.0D;
	private static final double MAX_FLIGHT_PITCH_DEG = 36.0D;
	private static final double MAX_CONTROLLED_FALL_PITCH_DEG = 62.0D;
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
	private int lastPlayerAge = Integer.MIN_VALUE;
	private double smoothedGroundSpeed;
	private double smoothedFwdSpeed;
	private double smoothedRightSpeed;
	private double prevTickFwdSpeed;
	private double smoothedFwdAccel;
	private double smoothedRightAccel;
	private double prevTickRightSpeed;
	private double stridePhase;
	private float prevBodyYaw;
	private double smoothedYawRate;
	private double prevChestCompYDeg;
	private double smoothedChestYawRate;
	private boolean wasOnGround = true;
	private boolean wasRollOrSlide;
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
		updateMotion(player, gunId, chestCompYDeg, chestCompZDeg, 0.0D);
	}

	public void updateMotion(PlayerEntity player,
							 Identifier gunId,
							 double chestCompYDeg,
							 double chestCompZDeg,
							 double torsoForwardPitchDeg) {
		GunProfile profile = GunProfile.forGunId(gunId);
		long now = System.nanoTime();
		if (isBeyondLod(player)) {
			resetSprings();
			lastSampleNanos = now;
			lastPlayerAge = player.age;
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
			dx = 0.0D;
			dz = 0.0D;
		}
		double rawVy = dy * 20.0D;

		// Project world displacement onto player bodyYaw forward & right axes
		double bodyYawRad = Math.toRadians(player.bodyYaw);
		double fx = -Math.sin(bodyYawRad);
		double fz = Math.cos(bodyYawRad);
		double rx = -Math.cos(bodyYawRad);
		double rz = -Math.sin(bodyYawRad);
		double rawFwdSpeed = (dx * fx + dz * fz) * 20.0D;
		double rawRightSpeed = (dx * rx + dz * rz) * 20.0D;

		if (lastSampleNanos == 0L || now - lastSampleNanos > 250_000_000L) {
			smoothedGroundSpeed = rawSpeed;
			smoothedFwdSpeed = rawFwdSpeed;
			smoothedRightSpeed = rawRightSpeed;
			prevTickFwdSpeed = rawFwdSpeed;
			prevTickRightSpeed = rawRightSpeed;
			smoothedFwdAccel = 0.0D;
			smoothedRightAccel = 0.0D;
			prevBodyYaw = player.bodyYaw;
			smoothedYawRate = 0.0D;
			prevChestCompYDeg = chestCompYDeg;
			smoothedChestYawRate = 0.0D;
			wasOnGround = player.isOnGround();
			wasRollOrSlide = false;
			peakAirFallSpeed = 0.0D;
			lastSampleNanos = now;
			lastPlayerAge = player.age;
			double initCompWeight = MathHelper.clamp(
					(smoothedGroundSpeed - 0.35D) / 3.8D, 0.0D, 1.0D);
			outCompYDeg = MathHelper.clamp(
					chestCompYDeg * initCompWeight, -55.0D, 55.0D);
			outRollDeg = MathHelper.clamp(
					chestCompZDeg * initCompWeight, -25.0D, 25.0D);
			solveChains(profile);
			return;
		}
		double rawDt = Math.max(1.0E-4D,
				Math.min(0.05D, (now - lastSampleNanos) * 1.0E-9D));
		lastSampleNanos = now;

		// 0. Sync melee hitstop freeze/slow-mo/snap so the heavy cannon freezes in
		//    lockstep with the player & weapon on impact instead of drifting live.
		double hitstopMult = MeleeImpactClientState.hitstopSpeedMultiplier(player);
		if (hitstopMult <= 1.0E-4D) {
			return;
		}
		double dt = Math.min(0.06D, rawDt * hitstopMult);

		// Query active combat / flight / movement states
		int entityId = player.getId();
		GunClientState.Entry gunEntry = GunClientState.get(entityId);
		TkGun.State gunState = gunEntry != null ? gunEntry.state : TkGun.State.IDLE;
		boolean inMeleeSwing = gunEntry != null
				&& gunState == TkGun.State.MELEE && !gunEntry.meleeReturning;
		boolean inRoll = gunState == TkGun.State.ROLL
				|| gunState == TkGun.State.ROLL_TO_IDLE
				|| gunState == TkGun.State.ROLL_TO_RUN;
		boolean inSlide = gunState == TkGun.State.SLIDE
				|| gunState == TkGun.State.SLIDE_READY
				|| gunState == TkGun.State.SLIDE_TO_IDLE
				|| gunState == TkGun.State.SLIDE_TO_RUN
				|| gunState == TkGun.State.AIM_SLIDE;
		boolean inRollOrSlide = inRoll || inSlide;
		JumpBackpackClientState.Phase jbPhase =
				JumpBackpackClientState.phase(entityId);
		boolean jbFlying = jbPhase == JumpBackpackClientState.Phase.READY_TO_FLY
				|| jbPhase == JumpBackpackClientState.Phase.FLYING
				|| jbPhase == JumpBackpackClientState.Phase.HOVERING;
		boolean jbFalling = jbPhase == JumpBackpackClientState.Phase.FALLING;
		boolean jbThruster = JumpBackpackClientState.isThrusterFiring(entityId);
		boolean jbBackward = JumpBackpackClientState.isFlyingBackward(entityId);
		boolean anchorDrag = SoulAnchorSkillClientState.playerDragging(entityId);
		boolean elytraFlying = player.isFallFlying();
		boolean inWater = player.isTouchingWater() || player.isSwimming();
		boolean suppressGaitWaves = inMeleeSwing || inRollOrSlide || jbFlying
				|| jbFalling || anchorDrag || elytraFlying || inWater;

		// Tick-aligned acceleration sampling (avoids 20Hz stair-step spikes at high FPS)
		if (player.age != lastPlayerAge) {
			int tickSpan = Math.max(1, Math.min(4, player.age - lastPlayerAge));
			double tickDt = tickSpan * 0.05D;
			lastPlayerAge = player.age;
			double rawFwdAccel = (rawFwdSpeed - prevTickFwdSpeed) / tickDt;
			double rawRightAccel = (rawRightSpeed - prevTickRightSpeed) / tickDt;
			prevTickFwdSpeed = rawFwdSpeed;
			prevTickRightSpeed = rawRightSpeed;
			smoothedFwdAccel += (rawFwdAccel - smoothedFwdAccel) * 0.65D;
			smoothedRightAccel += (rawRightAccel - smoothedRightAccel) * 0.65D;
			// Crisp heavy-steel braking impulse when coming to a sudden stop
			if (!inRollOrSlide && !jbFlying && !elytraFlying && !inWater
					&& rawFwdAccel < -10.0D && player.isOnGround() && pitchDeg > 4.0D) {
				double brakeMag = MathHelper.clamp((-rawFwdAccel - 10.0D) / 32.0D,
						0.0D, 1.2D);
				pitchVel -= 29.0D * brakeMag;
				gunRockVel -= 26.0D * brakeMag;
				chainWhipVel += 38.0D * brakeMag;
			}
		} else {
			double accelDecay = Math.exp(-dt * 7.0D);
			smoothedFwdAccel *= accelDecay;
			smoothedRightAccel *= accelDecay;
		}

		// Smooth directional horizontal speeds
		double speedAlpha = 1.0D - Math.exp(-dt * 12.0D);
		smoothedGroundSpeed += (rawSpeed - smoothedGroundSpeed) * speedAlpha;
		smoothedFwdSpeed += (rawFwdSpeed - smoothedFwdSpeed) * speedAlpha;
		smoothedRightSpeed += (rawRightSpeed - smoothedRightSpeed) * speedAlpha;
		if (smoothedGroundSpeed < 0.02D) {
			smoothedGroundSpeed = 0.0D;
			smoothedFwdSpeed = 0.0D;
			smoothedRightSpeed = 0.0D;
		}

		double speedNorm = MathHelper.clamp(smoothedGroundSpeed / 5.6D, 0.0D, 1.0D);
		double fwdNorm = MathHelper.clamp(smoothedFwdSpeed / 4.32D, 0.0D, 1.0D);
		double backNorm = MathHelper.clamp(-smoothedFwdSpeed / 4.32D, 0.0D, 1.0D);
		double strafeNorm = MathHelper.clamp(smoothedRightSpeed / 4.32D, -1.0D, 1.0D);
		double strafeOnly = Math.abs(strafeNorm) * (1.0D - Math.max(fwdNorm, backNorm));
		double moveOn = MathHelper.clamp((smoothedGroundSpeed - 0.25D) / 1.8D,
				0.0D, 1.0D);

		// Track torso-twist angular velocity (captures rapid chest.rotY melee swings
		// where player.bodyYaw barely changes).
		double chestYawDelta = MathHelper.wrapDegrees(
				(float) (chestCompYDeg - prevChestCompYDeg));
		prevChestCompYDeg = chestCompYDeg;
		double rawChestYawRate = chestYawDelta / dt;
		double chestYawAlpha = 1.0D - Math.exp(-dt * 14.0D);
		smoothedChestYawRate += (rawChestYawRate - smoothedChestYawRate) * chestYawAlpha;

		// Only engage chest twist counter-compensation while moving/running;
		// during active melee swings keep light 25% lag so the cannon swings with the slash.
		double moveCompWeight = inMeleeSwing
				? 0.25D
				: MathHelper.clamp((smoothedGroundSpeed - 0.35D) / 3.8D, 0.0D, 1.0D);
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

		// Step-cadence phase locked directly to the active gait cycle & playback speed
		boolean onGround = player.isOnGround();
		String walkClip = TkGunClient.walkAnimation(entityId);
		if (!suppressGaitWaves && smoothedGroundSpeed > 0.2D && onGround) {
			float animSpeed = TkGunClient.walkAnimationSpeed(entityId);
			double cycleSec = "run".equals(walkClip) ? 0.50D : 0.75D;
			double stepHz = (2.0D / cycleSec) * MathHelper.clamp(animSpeed, 0.55F, 1.50F);
			stridePhase += dt * stepHz * Math.PI * 2.0D;
			if (stridePhase > Math.PI * 4.0D) {
				stridePhase -= Math.PI * 4.0D;
			}
		}

		// Subtle inertial release pulse when exiting roll/slide dodge
		if (wasRollOrSlide && !inRollOrSlide && !inWater) {
			pitchVel += 18.0D;
			gunRockVel += 14.0D;
			chainWhipVel += 22.0D;
		}
		wasRollOrSlide = inRollOrSlide;

		// Jump takeoff & landing heavy shock impulses (damped in water/elytra/flight)
		if (!onGround) {
			if (rawVy < 0.0D && !jbFlying && !elytraFlying && !inWater) {
				peakAirFallSpeed = Math.max(peakAirFallSpeed, -rawVy);
			}
			if (wasOnGround && rawVy > 0.15D && !inWater && !elytraFlying) {
				pitchVel += jbThruster ? 24.0D : 48.0D;
				sagVel -= jbThruster ? 8.5D : 5.0D;
				gunRockVel += 40.0D;
				chainWhipVel += 55.0D;
			}
		} else if (!wasOnGround) {
			if (!inWater) {
				double impact = MathHelper.clamp(peakAirFallSpeed / 12.0D, 0.25D, 1.55D);
				sagVel -= 16.0D * impact;
				pitchVel -= 26.0D * impact;
				gunRockVel -= 50.0D * impact;
				chainWhipVel += 85.0D * impact;
			}
			peakAirFallSpeed = 0.0D;
		}
		wasOnGround = onGround;

		// Dynamic pitch ceiling adapted to state (ground / roll-slide / flight / elytra / water / free-fall)
		boolean allowFreeFallFlip = !onGround && !jbFlying && !jbFalling
				&& !elytraFlying && !anchorDrag && !inWater && !inRollOrSlide;
		double fallFactor = allowFreeFallFlip && rawVy < -0.6D
				? MathHelper.clamp((-rawVy - 0.6D) / 14.0D, 0.0D, 1.0D)
				: 0.0D;
		double targetCeiling;
		if (inRoll) {
			targetCeiling = 14.0D;
		} else if (inSlide) {
			targetCeiling = 18.0D;
		} else if (elytraFlying) {
			targetCeiling = MAX_ELYTRA_PITCH_DEG;
		} else if (inWater) {
			targetCeiling = MAX_WATER_PITCH_DEG;
		} else if (jbFlying || anchorDrag) {
			targetCeiling = MAX_FLIGHT_PITCH_DEG;
		} else if (jbFalling) {
			double descent = MathHelper.clamp((-rawVy - 0.6D) / 14.0D, 0.0D, 1.0D);
			targetCeiling = MathHelper.lerp(descent,
					MAX_FLIGHT_PITCH_DEG, MAX_CONTROLLED_FALL_PITCH_DEG);
		} else {
			targetCeiling = MathHelper.lerp(fallFactor,
					MAX_GROUND_PITCH_DEG, MAX_FALL_PITCH_DEG);
		}
		if (targetCeiling >= smoothedPitchCeiling) {
			double upAlpha = 1.0D - Math.exp(-dt * 14.0D);
			smoothedPitchCeiling += (targetCeiling - smoothedPitchCeiling) * upAlpha;
		} else {
			double floorCap = Math.max(targetCeiling, pitchDeg * 1.05D);
			double downAlpha = 1.0D - Math.exp(-dt * 10.0D);
			smoothedPitchCeiling += (floorCap - smoothedPitchCeiling) * downAlpha;
			if (smoothedPitchCeiling < targetCeiling) {
				smoothedPitchCeiling = targetCeiling;
			}
		}

		// Hydrodynamic & dodge spring modifiers
		double springStiffScale = inWater ? 0.45D : (inRollOrSlide ? 1.35D : 1.0D);
		double springDampScale = inWater ? 1.85D : (inRollOrSlide ? 1.65D : 1.0D);

		// 1. Layer-1 Slow Heavy Inertial Pendulum (mode-aware target)
		double torsoGravPull = Math.max(0.0D, torsoForwardPitchDeg) * 0.42D;
		double accelKick = MathHelper.clamp(smoothedFwdAccel * 0.95D, -22.0D, 13.0D);
		double pitchTarget;
		if (inRollOrSlide) {
			// Hug armor tightly during rolls/slides so the heavy cannon never clips ground
			pitchTarget = MathHelper.clamp(
					(inRoll ? 6.0D : 10.0D) + speedNorm * 4.0D - torsoGravPull * 0.3D,
					0.0D, targetCeiling);
		} else if (elytraFlying) {
			// Streamlined aerodynamic trail along the gliding back (never flips vertical!)
			pitchTarget = MathHelper.clamp(6.0D + smoothedGroundSpeed * 0.65D,
					4.0D, 18.0D);
		} else if (jbFlying) {
			// Jetpack flight: backward flight presses cannon into back plate;
			// forward flight trails sleekly behind without flipping overhead
			if (jbBackward) {
				pitchTarget = MathHelper.clamp(4.0D - Math.abs(smoothedFwdSpeed) * 0.4D,
						0.0D, 5.0D);
			} else {
				pitchTarget = MathHelper.clamp(
						10.0D + Math.max(0.0D, smoothedFwdSpeed) * 2.2D - torsoGravPull * 0.5D,
						6.0D, 32.0D);
			}
		} else if (jbFalling) {
			double descent = MathHelper.clamp((-rawVy - 0.6D) / 14.0D, 0.0D, 1.0D);
			pitchTarget = Math.max(10.0D + Math.max(0.0D, smoothedFwdSpeed) * 1.5D,
					descent * 68.0D);
		} else if (anchorDrag) {
			pitchTarget = MathHelper.clamp(12.0D + smoothedGroundSpeed * 1.4D,
					12.0D, 32.0D);
		} else if (inWater) {
			pitchTarget = MathHelper.clamp(8.0D + smoothedGroundSpeed * 2.6D,
					4.0D, 24.0D);
		} else if (inMeleeSwing) {
			// Melee swing: centrifugal outward swing driven by torso whip + lunge speed
			double meleeCentrifugal = Math.min(18.0D,
					Math.abs(smoothedChestYawRate) * 0.032D);
			pitchTarget = Math.max(0.0D,
					10.0D * fwdNorm + meleeCentrifugal - torsoGravPull + accelKick * 0.6D);
		} else {
			double basePitch = (24.5D * fwdNorm)
					+ (14.0D * backNorm)
					+ (10.5D * strafeOnly);
			double groundBaseTarget = Math.max(0.0D, basePitch - torsoGravPull + accelKick);
			double fallTarget = fallFactor * 155.0D;
			pitchTarget = Math.max(groundBaseTarget, fallTarget);
		}

		double pitchForce = (pitchTarget - pitchDeg) * (22.0D * springStiffScale)
				- pitchVel * (4.8D * springDampScale);
		pitchVel += pitchForce * dt;
		pitchDeg += pitchVel * dt;
		if (pitchDeg < 0.0D) {
			// Hard armor back-plate stop with damped heavy-steel rebound
			pitchDeg = 0.0D;
			if (pitchVel < -4.0D && !inWater) {
				double impactSpeed = -pitchVel;
				chainWhipVel += Math.min(58.0D, impactSpeed * 0.48D);
				gunRockVel -= Math.min(38.0D, impactSpeed * 0.45D);
				sagVel -= Math.min(4.8D, impactSpeed * 0.07D);
				pitchVel = impactSpeed * 0.25D;
			} else {
				pitchVel = 0.0D;
			}
		}

		// Layer-2 Smooth Thigh-Clearance Wave (normal ground walking only;
		// suppressed in melee/flight/roll/slide/elytra/water)
		boolean isSprintGait = "run".equals(walkClip) || smoothedGroundSpeed > 4.9D;
		double legBumpDeg = 0.0D;
		if (!suppressGaitWaves && onGround && moveOn > 0.01D) {
			if (isSprintGait) {
				legBumpDeg = moveOn * (10.5D * fwdNorm);
			} else {
				double nudgeWave = 0.5D + 0.5D * Math.sin(stridePhase);
				legBumpDeg = moveOn * (14.5D * fwdNorm + 11.5D * backNorm + 2.0D * strafeOnly)
						* nudgeWave;
			}
		}
		double combinedPitch = Math.max(0.0D, pitchDeg + legBumpDeg);
		double tautScale = Math.max(1.0D, smoothedPitchCeiling * 0.88D);
		double tautPitch = smoothedPitchCeiling * Math.tanh(combinedPitch / tautScale);

		// 2. Lateral roll spring (bodyYaw centrifugal + melee chest-twist centrifugal + strafe)
		double centrifugal = MathHelper.clamp(-smoothedYawRate * 0.042D, -10.5D, 10.5D);
		double meleeTwistRoll = inMeleeSwing
				? MathHelper.clamp(smoothedChestYawRate * 0.028D, -10.0D, 10.0D)
				: 0.0D;
		double strafeInertia = -9.0D * strafeNorm
				- MathHelper.clamp(smoothedRightAccel * 0.35D, -5.0D, 5.0D);
		double strideRoll = !suppressGaitWaves && onGround
				? 3.5D * speedNorm * Math.cos(stridePhase * 0.5D)
				: 0.0D;
		double rollTarget = centrifugal + meleeTwistRoll + strafeInertia + strideRoll;
		double rollForce = (rollTarget - rollDeg) * (24.0D * springStiffScale)
				- rollVel * (5.8D * springDampScale);
		rollVel += rollForce * dt;
		rollDeg += rollVel * dt;
		double tautRoll = MAX_ROLL_DEG * Math.tanh(rollDeg / 11.0D);

		// 3. Heavy vertical chain-suspension sag (jump/landing shock spring
		//    + thruster upward G-load pull + moderated walk/run footstep drop)
		double sagForce = (0.0D - sagPx) * (72.0D * springStiffScale)
				- sagVel * (10.2D * springDampScale);
		sagVel += sagForce * dt;
		sagPx = MathHelper.clamp(sagPx + sagVel * dt, -1.25D, 0.35D);
		double dynamicSagPx = 0.0D;
		if (jbFlying || jbThruster) {
			// Upward jet thrust pulls the heavy cannon down against the chains
			dynamicSagPx = -MathHelper.clamp(
					0.40D + Math.max(0.0D, rawVy) * 0.14D, 0.30D, 1.25D);
		} else if (!suppressGaitWaves && onGround && moveOn > 0.01D) {
			double sagWave = Math.pow(0.5D + 0.5D * Math.sin(stridePhase - 1.25D), 1.45D);
			dynamicSagPx = moveOn * (-0.14D - 0.94D * speedNorm * sagWave);
		}
		double totalSagPx = MathHelper.clamp(sagPx + dynamicSagPx, -1.60D, 0.35D);

		// 4. Secondary heavy-cannon lag springs:
		//    - Sprint / Flight / Roll-Slide: zero cyclic nod (only macro shock impulses).
		//    - Melee: subtle centrifugal drag from chest whip.
		//    - Walk: half-frequency (1x full gait cycle = ~1.67 Hz) soft drive through spring.
		double walkSlowNod = (!suppressGaitWaves && onGround && !isSprintGait && moveOn > 0.01D)
				? moveOn * (-2.2D * Math.min(1.0D, speedNorm * 1.2D)
						* Math.sin(stridePhase * 0.5D - 1.2D))
				: 0.0D;
		double meleeNodDrive = inMeleeSwing
				? MathHelper.clamp(-Math.abs(smoothedChestYawRate) * 0.012D, -4.5D, 0.0D)
				: 0.0D;
		double shockPitchDrive = (isSprintGait || jbFlying || elytraFlying)
				? 0.0D
				: (-pitchVel * 0.025D);
		double rockTarget = MathHelper.clamp(
				walkSlowNod + meleeNodDrive + shockPitchDrive + sagVel * 0.18D,
				-6.5D, 6.5D);
		double rockForce = (rockTarget - gunRockDeg) * (18.0D * springStiffScale)
				- gunRockVel * (5.6D * springDampScale);
		gunRockVel += rockForce * dt;
		gunRockDeg = MathHelper.clamp(gunRockDeg + gunRockVel * dt, -7.5D, 7.5D);
		double totalGunRockDeg = gunRockDeg;

		double seesawTarget = MathHelper.clamp(
				-rollVel * 0.045D
						+ (!suppressGaitWaves && onGround
								? 1.4D * speedNorm * Math.sin(stridePhase)
								: 0.0D),
				-4.5D, 4.5D);
		double seesawForce = (seesawTarget - gunSeesawDeg) * (34.0D * springStiffScale)
				- gunSeesawVel * (6.8D * springDampScale);
		gunSeesawVel += seesawForce * dt;
		gunSeesawDeg = MathHelper.clamp(gunSeesawDeg + gunSeesawVel * dt, -5.0D, 5.0D);

		// 5. Chain whip ripple spring (shock-excited, damped in water)
		double shockAccel = !inWater && Math.abs(smoothedFwdAccel) > 6.0D
				? Math.copySign(Math.abs(smoothedFwdAccel) - 6.0D, smoothedFwdAccel)
				: 0.0D;
		double whipDrive = MathHelper.clamp(-shockAccel * 0.35D, -4.0D, 5.5D);
		double whipForce = (whipDrive - chainWhipDeg) * (58.0D * springStiffScale)
				- chainWhipVel * (9.2D * springDampScale);
		chainWhipVel += whipForce * dt;
		chainWhipDeg = MathHelper.clamp(chainWhipDeg + chainWhipVel * dt, -10.0D, 14.0D);

		outBackPitchDeg = tautPitch;
		outRollDeg = tautRoll + clampedCompZ;
		outSagPx = totalSagPx;
		outGunRxDeg = totalGunRockDeg;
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
				profile.linksR, chainWhipDeg * 0.85D);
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
		// Keep chains pulled taut under heavy cannon load during normal locomotion
		// (0.90..1.18): absorb minor geometric distance changes along the straight
		// tension line instead of snapping into a limp sqrt-slack banana arch.
		double scaleY = MathHelper.clamp(ratio, 0.90D, 1.18D);
		double slackBendDeg = 0.0D;
		if (ratio < 0.90D) {
			slackBendDeg = (0.90D - Math.max(0.70D, ratio)) * 55.0D;
		}
		// Under load (ratio >= 0.96), tension strongly damps lateral chain bowing so
		// the 6-link right chain swings as a taut, weighty steel sling and only ripples
		// noticeably during genuine weightless/impact shocks.
		double tensionDamp = ratio >= 0.96D ? 0.22D
				: MathHelper.lerp((ratio - 0.85D) / 0.11D, 0.85D, 0.22D);
		tensionDamp = MathHelper.clamp(tensionDamp, 0.22D, 0.85D);
		double totalBendDeg = MathHelper.clamp(
				slackBendDeg + whipDeg * tensionDamp, -8.0D, 14.0D);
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
		lastPlayerAge = Integer.MIN_VALUE;
		smoothedGroundSpeed = 0.0D;
		smoothedFwdSpeed = 0.0D;
		smoothedRightSpeed = 0.0D;
		prevTickFwdSpeed = 0.0D;
		prevTickRightSpeed = 0.0D;
		smoothedFwdAccel = 0.0D;
		smoothedRightAccel = 0.0D;
		smoothedYawRate = 0.0D;
		prevChestCompYDeg = 0.0D;
		smoothedChestYawRate = 0.0D;
		wasRollOrSlide = false;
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
