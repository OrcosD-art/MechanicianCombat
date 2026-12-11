package com.tk.gun.client.rig;

import com.tk.gun.GunAirborneRules;
import com.tk.gun.client.TkGunClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.util.math.BlockPos;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * GeckoLib evaluator for the ordinary player locomotion authored in the
 * player-animation bbmodel. It draws no geometry; its evaluated body hierarchy
 * is consumed by {@link PlayerLocomotionPoseBridge}.
 *
 * <p>Airborne and landing playback uses two controllers plus lookahead ground
 * probing (inspired by Punchy! Moves):
 * <ul>
 *   <li>Sprint jumps alternate {@code player_run_jump_1} and {@code player_run_jump_2}
 *       while preserving forward sprint lean; walking jumps alternate
 *       {@code walk_jump_1} and {@code walk_jump_2}; standing jumps use {@code jump}.</li>
 *   <li>Normal short hops hold their jump arc without flashing {@code fall}; walking
 *       down stairs/slabs is debounced against brief airborne ticks.</li>
 *   <li>High drops (expected drop >= 4.5 blocks or fast descent) smoothly blend into
 *       {@code fall}.</li>
 *   <li>Touchdown shock absorption ({@code fall_back-idle}, upper-body only) runs on
 *       a dedicated overlay controller so walking/running legs never stiffen.</li>
 * </ul>
 */
public final class PlayerLocomotionRig implements GeoReplacedEntity {
	private static final Set<String> GAIT = Set.of(
			"player_walk_front", "player_walk_back",
			"player_walk_left", "player_walk_right", "player_run");
	private static final Set<String> LOOPING = Set.of(
			"idle", "player_walk_front", "player_walk_back",
			"player_walk_left", "player_walk_right", "player_run");
	private static final Map<String, RawAnimation> RAW = new HashMap<>();
	private static final int LAND_RECOVERY_TICKS = 5;
	private static final int GROUND_SCAN_MAX_BLOCKS = 12;
	private static final double STAIR_FALL_DROP_THRESHOLD = 2.2D;
	private static final double HIGH_FALL_DROP_THRESHOLD = 4.5D;
	private static final double HIGH_FALL_VY_THRESHOLD = -0.45D;
	private static final double TAKEOFF_VY_THRESHOLD = 0.08D;
	private static final double SPRINT_JUMP_SPEED_THRESHOLD = 0.21D;
	private static final double WALK_JUMP_SPEED_THRESHOLD = 0.03D;

	private enum AirMode {
		GROUND,
		JUMP_IDLE,
		JUMP_WALK,
		JUMP_RUN,
		FALL
	}

	private final AnimatableInstanceCache cache =
			GeckoLibUtil.createInstanceCache(this);
	private final AbstractClientPlayerEntity player;
	private String currentAnimation = "idle";
	private String lastSelected;
	private int activeTransitionTicks = 2;
	private long transitionUntilTick = Long.MIN_VALUE;
	private boolean initialized;
	private boolean wasAirborne;
	private long lastAirborneSampleTick = Long.MIN_VALUE;
	private double lastSampledY = Double.NaN;
	private double maxAirborneY = Double.NaN;
	private double peakFallSpeed;
	private double expectedDropBlocks;
	private int airborneTicks;
	private AirMode airMode = AirMode.GROUND;
	private boolean runJumpUseSecond;
	private boolean walkJumpUseSecond;
	private String activeJumpClip = "jump";
	private int jumpTriggerSeq;
	private int appliedJumpSeq;
	private long fallBackUntil = Long.MIN_VALUE;
	private int landingTriggerSeq;
	private int appliedLandingSeq;
	private boolean landingOverlayActive;

	public PlayerLocomotionRig(AbstractClientPlayerEntity player) {
		this.player = player;
	}

	public AbstractClientPlayerEntity player() {
		return player;
	}

	public String currentAnimation() {
		return currentAnimation;
	}

	public boolean isLandingOverlayActive() {
		return landingOverlayActive;
	}

	@Override
	public EntityType<?> getReplacingEntityType() {
		return EntityType.PLAYER;
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return cache;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar registrar) {
		registrar.add(new AnimationController<>(this, "locomotion", 1, this::pick)
				.setAnimationSpeedHandler(rig ->
						GAIT.contains(currentAnimation)
								? TkGunClient.walkAnimationSpeed(player.getId())
								: 1.0D));
		// Upper-body landing recovery overlay: fall_back-idle only authors
		// chest/arm_left/arm_right, so running/walking legs continue smoothly
		// underneath instead of freezing to vertical bind pose on touchdown.
		registrar.add(new AnimationController<>(this, "landing_upper", 1,
				this::pickLandingOverlay)
				.setAnimationSpeedHandler(rig -> 1.0D));
	}

	private PlayState pick(AnimationState<PlayerLocomotionRig> state) {
		Object raw = state.getExtraData().get(DataTickets.ENTITY);
		Entity entity = raw instanceof Entity value ? value : null;
		if (!(entity instanceof AbstractClientPlayerEntity current)) {
			landingOverlayActive = false;
			return state.setAndContinue(rawFor("idle"));
		}
		long now = current.getWorld().getTime();
		boolean airborne = GunAirborneRules.isOrdinaryAirborne(current);
		if (now != lastAirborneSampleTick) {
			updateAirborneState(current, now, airborne);
		}

		String selected;
		if (isJumpMode()) {
			selected = activeJumpClip;
		} else if (airMode == AirMode.FALL) {
			selected = "fall";
		} else {
			selected = selectGroundAnimation(current);
		}

		boolean freshJump = appliedJumpSeq != jumpTriggerSeq && isJumpMode();
		boolean changed = !selected.equals(lastSelected);
		if (changed || freshJump) {
			activeTransitionTicks = transitionTicksFor(lastSelected, selected);
			transitionUntilTick = now + activeTransitionTicks;
			if (freshJump) {
				appliedJumpSeq = jumpTriggerSeq;
				state.getController().forceAnimationReset();
			}
		}
		// Keep transitionLength active for the full crossfade window instead of
		// overwriting it to 0 on the next render frame (which cut off blends).
		int blendTicks = now < transitionUntilTick ? activeTransitionTicks : 0;
		state.getController().transitionLength(blendTicks);
		lastSelected = selected;
		currentAnimation = selected;
		return state.setAndContinue(rawFor(selected));
	}

	private PlayState pickLandingOverlay(AnimationState<PlayerLocomotionRig> state) {
		Object raw = state.getExtraData().get(DataTickets.ENTITY);
		if (!(raw instanceof AbstractClientPlayerEntity current)) {
			landingOverlayActive = false;
			return PlayState.STOP;
		}
		long now = current.getWorld().getTime();
		if (airMode != AirMode.GROUND || now >= fallBackUntil) {
			landingOverlayActive = false;
			return PlayState.STOP;
		}
		landingOverlayActive = true;
		AnimationController<PlayerLocomotionRig> controller = state.getController();
		if (controller.getAnimationState() == AnimationController.State.STOPPED
				|| appliedLandingSeq != landingTriggerSeq) {
			appliedLandingSeq = landingTriggerSeq;
			controller.forceAnimationReset();
		}
		controller.transitionLength(1);
		return state.setAndContinue(rawFor("fall_back-idle"));
	}

	private void updateAirborneState(AbstractClientPlayerEntity current,
			long now, boolean airborne) {
		lastAirborneSampleTick = now;
		double y = current.getY();
		double deltaY = Double.isNaN(lastSampledY) ? 0.0D : (y - lastSampledY);
		lastSampledY = y;
		// Remote players often keep velocity.y == 0 on the client; fall back to
		// real per-tick Y displacement when velocity is absent or much smaller.
		double velY = current.getVelocity().y;
		double effectiveVy = Math.abs(velY) > 1.0E-4D ? velY : deltaY;

		if (airborne) {
			airborneTicks++;
			if (!wasAirborne) {
				maxAirborneY = y;
				peakFallSpeed = 0.0D;
				fallBackUntil = Long.MIN_VALUE;
			} else if (y > maxAirborneY) {
				maxAirborneY = y;
			}
			if (effectiveVy < 0.0D) {
				peakFallSpeed = Math.max(peakFallSpeed, -effectiveVy);
			}
			double fallenSoFar = Math.max(0.0D, maxAirborneY - y);
			double groundBelow = probeGroundBelow(current);
			expectedDropBlocks = Math.max(fallenSoFar, fallenSoFar + groundBelow);

			if (airMode == AirMode.GROUND) {
				if (effectiveVy > TAKEOFF_VY_THRESHOLD) {
					startJump(current);
				} else if (airborneTicks >= 3
						|| expectedDropBlocks >= STAIR_FALL_DROP_THRESHOLD) {
					airMode = AirMode.FALL;
				}
			} else if (isJumpMode()) {
				// Hold the jump pose across ordinary flat hops; only escalate into
				// fall on genuine drops or fast sustained descent past the apex.
				boolean pastApex = effectiveVy < -0.05D;
				if ((pastApex && expectedDropBlocks >= HIGH_FALL_DROP_THRESHOLD)
						|| effectiveVy <= HIGH_FALL_VY_THRESHOLD) {
					airMode = AirMode.FALL;
				}
			} else if (airMode == AirMode.FALL && effectiveVy > 0.22D) {
				// Bounce (e.g., slime block / wind charge) re-enters jump cleanly.
				startJump(current);
			}
		} else {
			if (initialized && wasAirborne && current.isOnGround()) {
				double fallenDistance = Double.isNaN(maxAirborneY)
						? 0.0D : Math.max(0.0D, maxAirborneY - y);
				boolean heavyOrFall = airMode == AirMode.FALL
						|| fallenDistance >= 1.5D
						|| peakFallSpeed >= 0.48D;
				boolean completedStandingJump = airMode == AirMode.JUMP_IDLE
						&& airborneTicks >= 7;
				if (heavyOrFall || completedStandingJump) {
					fallBackUntil = now + LAND_RECOVERY_TICKS;
					landingTriggerSeq++;
				}
			}
			airborneTicks = 0;
			airMode = AirMode.GROUND;
			maxAirborneY = y;
			peakFallSpeed = 0.0D;
			expectedDropBlocks = 0.0D;
		}
		initialized = true;
		wasAirborne = airborne;
	}

	private boolean isJumpMode() {
		return airMode == AirMode.JUMP_IDLE
				|| airMode == AirMode.JUMP_WALK
				|| airMode == AirMode.JUMP_RUN;
	}

	private void startJump(AbstractClientPlayerEntity current) {
		String walk = TkGunClient.walkAnimation(current.getId());
		double horizSpeed = current.getVelocity().horizontalLength();
		boolean sprintJump = current.isSprinting()
				|| "run".equals(walk)
				|| "player_run".equals(currentAnimation)
				|| horizSpeed >= SPRINT_JUMP_SPEED_THRESHOLD;
		boolean walkJump = !sprintJump && (TkGunClient.isMoving(current.getId())
				|| (walk != null && walk.startsWith("walk_"))
				|| (currentAnimation != null && currentAnimation.startsWith("player_walk_"))
				|| horizSpeed >= WALK_JUMP_SPEED_THRESHOLD);
		if (sprintJump) {
			runJumpUseSecond = !runJumpUseSecond;
			activeJumpClip = runJumpUseSecond
					? "player_run_jump_2" : "player_run_jump_1";
			airMode = AirMode.JUMP_RUN;
		} else if (walkJump) {
			walkJumpUseSecond = !walkJumpUseSecond;
			activeJumpClip = walkJumpUseSecond
					? "walk_jump_2" : "walk_jump_1";
			airMode = AirMode.JUMP_WALK;
		} else {
			activeJumpClip = "jump";
			airMode = AirMode.JUMP_IDLE;
		}
		jumpTriggerSeq++;
	}

	private static String selectGroundAnimation(AbstractClientPlayerEntity current) {
		String movement = TkGunClient.walkAnimation(current.getId());
		return switch (movement == null ? "" : movement) {
			case "run" -> "player_run";
			case "walk_front" -> "player_walk_front";
			case "walk_back" -> "player_walk_back";
			case "walk_left" -> "player_walk_left";
			case "walk_right" -> "player_walk_right";
			default -> "idle";
		};
	}

	private static int transitionTicksFor(String from, String to) {
		if (to == null) {
			return 2;
		}
		if ("player_run_jump_1".equals(to) || "player_run_jump_2".equals(to)
				|| "walk_jump_1".equals(to) || "walk_jump_2".equals(to)
				|| "jump".equals(to)) {
			// Snappy takeoff: run/walk -> jump clips share the exact takeoff stride.
			return 1;
		}
		if ("fall".equals(to)) {
			// Smooth fade from jump apex or ledge step-off into fall.
			return 3;
		}
		if ("fall".equals(from) || "jump".equals(from)
				|| "walk_jump_1".equals(from) || "walk_jump_2".equals(from)
				|| "player_run_jump_1".equals(from)
				|| "player_run_jump_2".equals(from)) {
			return 2;
		}
		boolean fromGait = from != null && GAIT.contains(from);
		return fromGait && GAIT.contains(to) ? 2 : 3;
	}

	/** Cheap downward voxel probe (up to 12 blocks) for lookahead fall detection. */
	private static double probeGroundBelow(AbstractClientPlayerEntity player) {
		var world = player.getWorld();
		if (world == null) {
			return 0.0D;
		}
		double feetY = player.getY();
		int bx = (int) Math.floor(player.getX());
		int bz = (int) Math.floor(player.getZ());
		int startY = (int) Math.floor(feetY - 0.05D);
		BlockPos.Mutable cursor = new BlockPos.Mutable();
		for (int dy = 0; dy < GROUND_SCAN_MAX_BLOCKS; dy++) {
			cursor.set(bx, startY - dy, bz);
			var blockState = world.getBlockState(cursor);
			if (!blockState.getCollisionShape(world, cursor).isEmpty()) {
				double topY = cursor.getY()
						+ blockState.getCollisionShape(world, cursor)
								.getMax(net.minecraft.util.math.Direction.Axis.Y);
				return Math.max(0.0D, feetY - topY);
			}
		}
		return GROUND_SCAN_MAX_BLOCKS;
	}

	private static RawAnimation rawFor(String name) {
		return RAW.computeIfAbsent(name, clip -> LOOPING.contains(clip)
				? RawAnimation.begin().thenLoop(clip)
				: RawAnimation.begin().thenPlayAndHold(clip));
	}
}
