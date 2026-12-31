package com.tk.gun.client;

import com.tk.gun.TkGun;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;

/** Resolves server-authoritative Thunder Hammer state into FPA clips. */
public final class ThunderHammerFirstPersonState {
	public record Snapshot(String animation, long revision, double speed) {
	}

	private static volatile Snapshot snapshot =
			new Snapshot("idle", 0L, 1.0D);
	private static volatile double animationTick;
	private static int runTransitionUntil = -1;
	private static int runBackIdleUntil = -1;
	private static boolean wasRunning;
	private static int runStartTick = -1;
	private static int runBackIdleCooldownUntil = -1;
	private static int gallopEnterUntil = -1;
	private static int gallopExitUntil = -1;
	private static boolean wasGalloping;
	private static boolean gallopFromRun;
	private static boolean gallopToRun;
	/** Authored idle_to_run length: 0.25 s = 5 client ticks. */
	private static final int RUN_ENTRY_TICKS = 5;
	private static final int GALLOP_ENTRY_TICKS = 5;
	private static final int GALLOP_EXIT_TICKS = 8;
	private static final int GALLOP_RUN_TICKS = 3;

	public static Snapshot resolve(ClientPlayerEntity player) {
		int id = player.getId();
		GunClientState.Entry gun = GunClientState.get(id);
		SoulAnchorSkillClientState.Entry anchor =
				SoulAnchorSkillClientState.get(id);
		if (anchor != null && anchor.swordSkill()) {
			String name = SoulAnchorSkillClientState.animationName(id);
			if (name != null) {
				resetRunBridges();
				return new Snapshot(name, anchor.revision(), 1.0D);
			}
		}
		if (SoulAnchorSkillClientState.postSwordDragActive(id)) {
			if (player.isOnGround()) {
				SoulAnchorSkillClientState.clearPostSwordDrag(id);
			} else {
				String name = "chain_drag_fall_hammer";
				resetRunBridges();
				return new Snapshot(name, gun == null ? 0L : gun.shotSeq,
						1.0D);
			}
		}
		long revision = gun == null ? 0L : gun.shotSeq;
		String name;
		boolean movingInput = player.isOnGround()
				&& (TkGunClient.hasMovementInput(id) || TkGunClient.isMoving(id));
		boolean earlyExitMelee = gun != null && gun.state == TkGun.State.MELEE
				&& (gun.meleeReturning || gun.thunderHammerExReturning)
				&& movingInput
				&& gun.total > 0 && gun.total - gun.elapsed <= 2;
		boolean earlyExitLanding = gun != null && gun.state == TkGun.State.IDLE
				&& movingInput
				&& TkGunClient.ticks() < gun.kineticSwordLandingIdleUntil
				&& gun.kineticSwordLandingIdleUntil - TkGunClient.ticks() <= 2;
		if (gun != null && gun.state == TkGun.State.MELEE && !earlyExitMelee) {
			int step = Math.max(1, Math.min(4, gun.shotIndex));
			if (gun.thunderHammerExReturning) {
				name = gun.thunderHammerExStage <= 2
						? "GH_ATK_1_back-idle"
						: "GS_ATK_EX_stage4_back-idle";
			} else if (gun.thunderHammerExHolding) {
				name = TkGun.thunderHammerExEntryAnimation(step);
			} else if (gun.thunderHammerExAttack) {
				name = TkGun.thunderHammerExAttackAnimation(
						gun.thunderHammerExStage);
			} else {
				name = gun.meleeReturning
						? "GH_ATK_" + step + "_back-idle"
						: "GH_ATK_" + step;
			}
		} else if (gun != null && gun.state == TkGun.State.FALL_ATTACK) {
			resetRunBridges(gun.kineticSwordRunJump);
			if (player.isOnGround()
					&& !GunClientState.isMeleeJumpThrusterActive(id)) {
				name = "GH-EX_ATK_fall_slam";
			} else {
				name = gun.kineticSwordRunJump ? "GS_run_fall-attack" : "fall-attack";
			}
		} else if (gun != null && gun.state == TkGun.State.SKILL_JUMP) {
			resetRunBridges(gun.kineticSwordRunJump);
			name = GunClientState.thunderHammerJumpAnimation(
					id, gun.kineticSwordRunJump);
		} else if (gun != null && gun.state == TkGun.State.IDLE
				&& player.isOnGround()
				&& TkGunClient.ticks() < gun.kineticSwordLandingIdleUntil
				&& !(earlyExitLanding && !(gun.kineticSwordLandingFromRunJump
						&& (TkGunClient.hasMovementInput(id)
								|| player.isSprinting()
								|| GunClientState.dashing(id))))) {
			resetRunBridges(gun.kineticSwordLandingFromRunJump);
			boolean keepRunning = gun.kineticSwordLandingFromRunJump
					&& (TkGunClient.hasMovementInput(id)
							|| player.isSprinting()
							|| GunClientState.dashing(id));
			name = keepRunning
					? "run_fall_back-run"
					: gun.kineticSwordLandingFromRunJump
							? "run_fall_back-idle" : "fall_back-idle";
		} else if (!player.isOnGround()) {
			boolean running = player.isSprinting()
					|| GunClientState.dashing(id)
					|| TkGunClient.hasMovementInput(id);
			resetRunBridges(running);
			boolean descending = GunClientState.meleeAirborneDescent(
					id, player.getVelocity().y, false);
			name = !descending
					? running ? "GS_run_jump" : "jump"
					: running ? "GS_run_fall" : "fall";
		} else {
			String walk = TkGunClient.walkAnimation(id);
			boolean hasInput = TkGunClient.hasMovementInput(id);
			boolean moving = TkGunClient.isMoving(id) || hasInput;
			boolean sprintInput = player.isSprinting();
			MinecraftClient client = MinecraftClient.getInstance();
			boolean localPlayer = player == client.player;
			boolean dashActive = GunClientState.dashing(id);
			double runThreshold = wasRunning ? 0.18D : 0.25D;
			boolean running = (!localPlayer || hasInput) && moving
					&& dashActive
					&& (sprintInput
							|| "run".equals(walk)
							|| player.getVelocity().horizontalLength() >= runThreshold);
			boolean wasRunningBefore = wasRunning;
			boolean gallopWanted = !player.isSneaking()
					&& !running
					&& GunClientState.dashing(id);
			int nowTicks = TkGunClient.ticks();
			if (gallopWanted && !wasGalloping) {
				gallopEnterUntil = nowTicks
						+ (wasRunningBefore
								? GALLOP_RUN_TICKS
								: GALLOP_ENTRY_TICKS);
				gallopFromRun = wasRunningBefore;
				gallopExitUntil = -1;
			} else if (!gallopWanted && wasGalloping) {
				gallopExitUntil = nowTicks
						+ (running ? GALLOP_RUN_TICKS
								: GALLOP_EXIT_TICKS);
				gallopToRun = running;
				gallopEnterUntil = -1;
			}
			wasGalloping = gallopWanted;
			if (running && !wasRunning) {
				runStartTick = nowTicks;
				runBackIdleUntil = -1;
				runTransitionUntil = nowTicks + RUN_ENTRY_TICKS;
			}
			if (!running && wasRunning) {
				runTransitionUntil = -1;
				if (runStartTick >= 0
						&& nowTicks - runStartTick >= 3
						&& nowTicks >= runBackIdleCooldownUntil) {
					runBackIdleUntil = nowTicks + 6;
					runBackIdleCooldownUntil = nowTicks + 8;
				}
				runStartTick = -1;
			}
			wasRunning = running;
			if (gallopWanted) {
				name = TkGunClient.ticks() < gallopEnterUntil
						? gallopFromRun
								? "GS_run_to_idle-gallop"
								: "idle_to_idle-gallop"
						: "idle-gallop";
			} else if (running) {
				name = TkGunClient.ticks() < gallopExitUntil
						&& gallopToRun
						? "idle-gallop_to_run"
						: TkGunClient.ticks() < runTransitionUntil
								? "idle_to_run" : "GS_run";
			} else if ((!localPlayer || hasInput)
					&& walk != null && walk.startsWith("walk_")) {
				name = "GS_" + walk;
			} else if (TkGunClient.ticks() < gallopExitUntil
					&& !gallopToRun) {
				name = "idle-gallop_to_idle";
			} else if (TkGunClient.ticks() < runBackIdleUntil) {
				name = "GS_run_back-idle";
			} else {
				name = "idle";
			}
		}
		double speed = name.startsWith("GS_walk_")
				|| "GS_run".equals(name)
				? TkGunClient.walkAnimationSpeed(id)
				: (TkGun.isHitstopEligibleMeleeAnimation(name)
						? MeleeImpactClientState.hitstopSpeedMultiplier(player, name)
						: 1.0D);
		return new Snapshot(name, revision, speed);
	}

	public static void update(Snapshot value) {
		snapshot = value == null
				? new Snapshot("idle", 0L, 1.0D) : value;
	}

	public static String animationName() {
		return snapshot.animation();
	}

	public static long revision() {
		return snapshot.revision();
	}

	public static double animationSpeed() {
		return snapshot.speed();
	}

	public static void animationTick(double value) {
		animationTick = Math.max(0.0D, value);
	}

	public static double animationTick() {
		return animationTick;
	}

	public static void reset() {
		snapshot = new Snapshot("idle", 0L, 1.0D);
		animationTick = 0.0D;
		ThunderHammerParticleEvents.clear();
		resetRunBridges();
	}

	private static void resetRunBridges() {
		resetRunBridges(false);
	}

	private static void resetRunBridges(boolean keepSprintPose) {
		runTransitionUntil = -1;
		runBackIdleUntil = -1;
		wasRunning = keepSprintPose;
		gallopEnterUntil = -1;
		gallopExitUntil = -1;
		wasGalloping = false;
		gallopFromRun = false;
		gallopToRun = false;
		runStartTick = keepSprintPose ? TkGunClient.ticks() - 3 : -1;
		runBackIdleCooldownUntil = -1;
	}

	private ThunderHammerFirstPersonState() {
	}
}
