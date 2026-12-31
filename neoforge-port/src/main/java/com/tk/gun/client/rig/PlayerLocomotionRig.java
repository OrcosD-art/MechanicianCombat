package com.tk.gun.client.rig;

import com.tk.gun.GunAirborneRules;
import com.tk.gun.client.HunterSpearSkillClientState;
import com.tk.gun.client.JumpBackpackClientState;
import com.tk.gun.client.PlayerLocomotionAnimation;
import com.tk.gun.client.TkGunClient;
import com.tk.gun.client.WarBannerSkillClientState;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.util.math.BlockPos;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 3-Layer Orthogonal GeckoLib evaluator for non-weapon player poses:
 * <ol>
 *   <li><b>Layer 1 ({@code lower_locomotion})</b>: Permanent grounded lower-body
 *       gait ({@code idle_lower}, {@code player_walk_*_lower}, {@code player_run_lower}),
 *       owning {@code body} (including vertical walk bob) and {@code leg_left/right}.</li>
 *   <li><b>Layer 2 ({@code upper_pose})</b>: Permanent grounded upper-body layer
 *       (never {@code STOP} while grounded), unifying non-weapon skills
 *       ({@code hunter_spear_deploy}, {@code flag_skill}), landing recovery
 *       ({@code fall_back-idle}), and grounded gait uppers
 *       ({@code idle_upper}, {@code player_walk_*_upper}, {@code player_run_upper}).</li>
 *   <li><b>Layer 3 ({@code fullbody_override})</b>: Registered last so true
 *       full-body states cleanly take over all bones — fixed armor-station preview,
 *       jump-backpack flight ({@code backpack_air_*}), and airborne jump/fall clips.</li>
 * </ol>
 */
public final class PlayerLocomotionRig implements GeoReplacedEntity {
	private static final Set<String> GAIT = Set.of(
			"player_walk_front", "player_walk_back",
			"player_walk_left", "player_walk_right", "player_run");
	private static final Set<String> LOOPING = Set.of(
			"idle", "idle_lower", "idle_upper",
			"player_walk_front", "player_walk_front_lower", "player_walk_front_upper",
			"player_walk_back", "player_walk_back_lower", "player_walk_back_upper",
			"player_walk_left", "player_walk_left_lower", "player_walk_left_upper",
			"player_walk_right", "player_walk_right_lower", "player_walk_right_upper",
			"player_run", "player_run_lower", "player_run_upper");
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

	// Unified evaluated frame state shared across the 3 orthogonal controllers
	private String currentAnimation = "idle";
	private String activeLowerBase = "idle";
	private String activeUpperClip = "idle_upper";
	private String activeFullBodyClip;
	private String lastLowerClip;
	private String lastUpperClip;
	private String lastFullBodyClip;
	private int lowerTransitionTicks = 2;
	private long lowerTransitionUntil = Long.MIN_VALUE;
	private int fullBodyTransitionTicks = 2;
	private long fullBodyTransitionUntil = Long.MIN_VALUE;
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
	private boolean basePoseActive;
	private boolean jumpBackpackActive;
	private boolean fixedIdlePreviewActive;
	private boolean skillUpperActive;
	private String lastSkillClip;
	private long lastSkillStartedAt = Long.MIN_VALUE;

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

	public boolean isBasePoseActive() {
		return basePoseActive;
	}

	public boolean isJumpBackpackActive() {
		return jumpBackpackActive;
	}

	public boolean isFixedIdlePreviewActive() {
		return fixedIdlePreviewActive;
	}

	public boolean isSkillUpperActive() {
		return skillUpperActive;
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
		// Layer 1: Permanent lower-body locomotion (body + leg_left + leg_right)
		registrar.add(new AnimationController<>(this, "lower_locomotion", 1,
				this::pickLower)
				.setAnimationSpeedHandler(rig ->
						basePoseActive && activeFullBodyClip == null
								&& GAIT.contains(activeLowerBase)
								? TkGunClient.walkAnimationSpeed(player.getId())
								: 1.0D));
		// Layer 2: Permanent upper-body pose (skills > landing recovery > gait upper)
		registrar.add(new AnimationController<>(this, "upper_pose", 1,
				this::pickUpper)
				.setAnimationSpeedHandler(rig ->
						basePoseActive && activeFullBodyClip == null
								&& !skillUpperActive && !landingOverlayActive
								&& GAIT.contains(activeLowerBase)
								? TkGunClient.walkAnimationSpeed(player.getId())
								: 1.0D));
		// Layer 3: Full-body exclusive override (preview / jump backpack / jump / fall)
		registrar.add(new AnimationController<>(this, "fullbody_override", 1,
				this::pickFullBody)
				.setAnimationSpeedHandler(rig -> 1.0D));
	}

	/**
	 * Evaluates the authoritative 3-layer frame decision once per render pass
	 * (called by Layer 1 so Layer 2 and Layer 3 read identical state).
	 */
	private void evaluateFrame(AbstractClientPlayerEntity current) {
		int entityId = current.getId();
		long now = current.getWorld().getTime();

		if (PlayerLocomotionAnimation.isFixedIdlePreview(entityId)) {
			basePoseActive = true;
			fixedIdlePreviewActive = true;
			jumpBackpackActive = false;
			skillUpperActive = false;
			landingOverlayActive = false;
			activeFullBodyClip = "idle";
			currentAnimation = "idle";
			return;
		}
		fixedIdlePreviewActive = false;

		if (PlayerLocomotionRigClient.isJumpBackpackPoseActive(current)) {
			basePoseActive = true;
			jumpBackpackActive = true;
			skillUpperActive = false;
			landingOverlayActive = false;
			JumpBackpackClientState.Phase phase = JumpBackpackClientState.phase(entityId);
			String selected = switch (phase) {
				case READY_TO_FLY, FLYING ->
						JumpBackpackClientState.isFlyingBackward(entityId)
								? "backpack_air_falling" : "backpack_air_jump";
				default -> "backpack_air_falling";
			};
			airMode = AirMode.GROUND;
			wasAirborne = false;
			fallBackUntil = Long.MIN_VALUE;
			activeFullBodyClip = selected;
			currentAnimation = selected;
			return;
		}
		jumpBackpackActive = false;

		if (!PlayerLocomotionRigClient.shouldEvaluateOrdinaryLocomotion(current)) {
			basePoseActive = false;
			skillUpperActive = false;
			landingOverlayActive = false;
			activeFullBodyClip = null;
			return;
		}
		basePoseActive = true;

		boolean airborne = GunAirborneRules.isOrdinaryAirborne(current);
		if (now != lastAirborneSampleTick) {
			updateAirborneState(current, now, airborne);
		}

		// Layer 3 full-body check: airborne jumps & falls take exclusive ownership
		if (isJumpMode()) {
			activeFullBodyClip = activeJumpClip;
			currentAnimation = activeJumpClip;
			landingOverlayActive = false;
			skillUpperActive = false;
			return;
		}
		if (airMode == AirMode.FALL) {
			activeFullBodyClip = "fall";
			currentAnimation = "fall";
			landingOverlayActive = false;
			skillUpperActive = false;
			return;
		}

		// Grounded split mode: Layer 3 yields; Layer 1 (lower) + Layer 2 (upper) run orthogonally!
		activeFullBodyClip = null;
		String groundGait = selectGroundAnimation(current);
		activeLowerBase = groundGait;
		currentAnimation = groundGait;

		// Layer 2 upper priority: non-weapon skill > landing recovery > grounded gait upper
		String skillClip = null;
		long skillStartedAt = Long.MIN_VALUE;
		if (HunterSpearSkillClientState.isActive(entityId)) {
			skillClip = "hunter_spear_deploy";
			skillStartedAt = HunterSpearSkillClientState.startedAt(entityId);
		} else if (WarBannerSkillClientState.isActive(entityId)
				&& !WarBannerSkillClientState.usesGunAnimation(entityId)) {
			skillClip = "flag_skill";
			skillStartedAt = WarBannerSkillClientState.startedAt(entityId);
		}
		if (skillClip != null) {
			skillUpperActive = true;
			landingOverlayActive = false;
			activeUpperClip = skillClip;
			if (!skillClip.equals(lastSkillClip) || skillStartedAt != lastSkillStartedAt) {
				lastSkillClip = skillClip;
				lastSkillStartedAt = skillStartedAt;
			}
		} else {
			skillUpperActive = false;
			lastSkillClip = null;
			lastSkillStartedAt = Long.MIN_VALUE;
			if (now < fallBackUntil) {
				landingOverlayActive = true;
				activeUpperClip = "fall_back-idle";
			} else {
				landingOverlayActive = false;
				activeUpperClip = groundGait + "_upper";
			}
		}
	}

	private PlayState pickLower(AnimationState<PlayerLocomotionRig> state) {
		Object raw = state.getExtraData().get(DataTickets.ENTITY);
		Entity entity = raw instanceof Entity value ? value : null;
		if (!(entity instanceof AbstractClientPlayerEntity current)) {
			basePoseActive = false;
			jumpBackpackActive = false;
			fixedIdlePreviewActive = false;
			landingOverlayActive = false;
			skillUpperActive = false;
			activeFullBodyClip = null;
			return PlayState.STOP;
		}
		evaluateFrame(current);
		if (!basePoseActive || activeFullBodyClip != null) {
			lastLowerClip = null;
			return PlayState.STOP;
		}
		long now = current.getWorld().getTime();
		String selected = activeLowerBase + "_lower";
		if (!selected.equals(lastLowerClip)) {
			String prevBase = stripSuffix(lastLowerClip, "_lower");
			lowerTransitionTicks = transitionTicksFor(prevBase, activeLowerBase);
			lowerTransitionUntil = now + lowerTransitionTicks;
			lastLowerClip = selected;
		}
		state.getController().transitionLength(
				now < lowerTransitionUntil ? lowerTransitionTicks : 0);
		return state.setAndContinue(rawFor(selected));
	}

	private PlayState pickUpper(AnimationState<PlayerLocomotionRig> state) {
		Object raw = state.getExtraData().get(DataTickets.ENTITY);
		if (!(raw instanceof AbstractClientPlayerEntity current)
				|| !basePoseActive || activeFullBodyClip != null) {
			lastUpperClip = null;
			return PlayState.STOP;
		}
		AnimationController<PlayerLocomotionRig> controller = state.getController();
		String selected = activeUpperClip;
		boolean changed = !selected.equals(lastUpperClip);
		if (skillUpperActive) {
			if (changed || controller.getAnimationState() == AnimationController.State.STOPPED) {
				controller.forceAnimationReset();
			}
			controller.transitionLength(3);
			lastUpperClip = selected;
			return state.setAndContinue(rawFor(selected));
		}
		if (landingOverlayActive) {
			if (changed || appliedLandingSeq != landingTriggerSeq
					|| controller.getAnimationState() == AnimationController.State.STOPPED) {
				appliedLandingSeq = landingTriggerSeq;
				controller.forceAnimationReset();
			}
			controller.transitionLength(2);
			lastUpperClip = selected;
			return state.setAndContinue(rawFor(selected));
		}
		long now = current.getWorld().getTime();
		controller.transitionLength(
				now < lowerTransitionUntil ? lowerTransitionTicks : 0);
		lastUpperClip = selected;
		return state.setAndContinue(rawFor(selected));
	}

	private PlayState pickFullBody(AnimationState<PlayerLocomotionRig> state) {
		Object raw = state.getExtraData().get(DataTickets.ENTITY);
		if (!(raw instanceof AbstractClientPlayerEntity current)
				|| !basePoseActive || activeFullBodyClip == null) {
			lastFullBodyClip = null;
			return PlayState.STOP;
		}
		long now = current.getWorld().getTime();
		String selected = activeFullBodyClip;
		boolean freshJump = appliedJumpSeq != jumpTriggerSeq && isJumpMode();
		boolean changed = !selected.equals(lastFullBodyClip);
		if (fixedIdlePreviewActive) {
			state.getController().transitionLength(0);
			lastFullBodyClip = selected;
			return state.setAndContinue(rawFor(selected));
		}
		if (changed || freshJump) {
			fullBodyTransitionTicks = jumpBackpackActive
					? 2 : transitionTicksFor(lastFullBodyClip, selected);
			fullBodyTransitionUntil = now + fullBodyTransitionTicks;
			if (freshJump || jumpBackpackActive) {
				appliedJumpSeq = jumpTriggerSeq;
				state.getController().forceAnimationReset();
			}
		}
		state.getController().transitionLength(
				now < fullBodyTransitionUntil ? fullBodyTransitionTicks : 0);
		lastFullBodyClip = selected;
		return state.setAndContinue(rawFor(selected));
	}

	private void updateAirborneState(AbstractClientPlayerEntity current,
			long now, boolean airborne) {
		lastAirborneSampleTick = now;
		double y = current.getY();
		double deltaY = Double.isNaN(lastSampledY) ? 0.0D : (y - lastSampledY);
		lastSampledY = y;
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
				boolean pastApex = effectiveVy < -0.05D;
				if ((pastApex && expectedDropBlocks >= HIGH_FALL_DROP_THRESHOLD)
						|| effectiveVy <= HIGH_FALL_VY_THRESHOLD) {
					airMode = AirMode.FALL;
				}
			} else if (airMode == AirMode.FALL && effectiveVy > 0.22D) {
				startJump(current);
			}
		} else {
			if (initialized && wasAirborne && current.isOnGround()) {
				double fallenDistance = Double.isNaN(maxAirborneY)
						? 0.0D : Math.max(0.0D, maxAirborneY - y);
				boolean minorStepDrop = airMode != AirMode.JUMP_IDLE
						&& fallenDistance < 1.35D
						&& peakFallSpeed < 0.42D;
				boolean heavyOrFall = !minorStepDrop
						&& (airMode == AirMode.FALL
								|| fallenDistance >= 1.5D
								|| peakFallSpeed >= 0.48D);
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

	private static String stripSuffix(String clip, String suffix) {
		if (clip == null || !clip.endsWith(suffix)) {
			return clip;
		}
		return clip.substring(0, clip.length() - suffix.length());
	}

	private static int transitionTicksFor(String from, String to) {
		if (to == null) {
			return 2;
		}
		if ("player_run_jump_1".equals(to) || "player_run_jump_2".equals(to)
				|| "walk_jump_1".equals(to) || "walk_jump_2".equals(to)
				|| "jump".equals(to)) {
			return 1;
		}
		if ("fall".equals(to)) {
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
