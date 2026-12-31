package com.tk.gun.client;

import com.tk.gun.TkGun;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;

/**
 * Resolves the existing Kinetic Sword state machine into the animation played
 * by the camera-space first-person renderer. Gameplay state is never changed.
 */
public final class KineticSwordFirstPersonState {
	public record Snapshot(String animation, long revision, double speed) {
	}

	private static volatile Snapshot snapshot =
			new Snapshot("idle", 0L, 1.0D);
	private static volatile double animationTick;

	public static Snapshot resolve(ClientPlayerEntity player) {
		int id = player.getId();
		GunClientState.Entry gun = GunClientState.get(id);
		SoulAnchorSkillClientState.Entry anchor =
				SoulAnchorSkillClientState.get(id);

		if (anchor != null && anchor.swordSkill()) {
			String name = SoulAnchorSkillClientState.animationName(id);
			if (name != null) {
				return new Snapshot(name, anchor.revision(), 1.0D);
			}
		}

		if (SoulAnchorSkillClientState.postSwordDragActive(id)) {
			if (player.isOnGround()) {
				SoulAnchorSkillClientState.clearPostSwordDrag(id);
			} else {
				String name = player.getVelocity().y > 0.01D
						? "chain_drag_sword" : "chain_drag_sword_fall";
				return new Snapshot(name, gun == null ? 0L : gun.shotSeq,
						1.0D);
			}
		}

		long revision = gun == null ? 0L : gun.shotSeq;
		String name;
		boolean movingInput = player.isOnGround()
				&& (TkGunClient.hasMovementInput(id) || TkGunClient.isMoving(id));
		boolean earlyExitMelee = gun != null && gun.state == TkGun.State.MELEE
				&& gun.meleeReturning && movingInput
				&& gun.total > 0 && gun.total - gun.elapsed <= 2;
		boolean keepRunningLanding = gun != null && gun.state == TkGun.State.IDLE
				&& gun.kineticSwordLandingFromRunJump
				&& (TkGunClient.hasMovementInput(id)
						|| player.isSprinting()
						|| GunClientState.dashing(id));
		boolean earlyExitLanding = !keepRunningLanding
				&& gun != null && gun.state == TkGun.State.IDLE
				&& movingInput
				&& TkGunClient.ticks() < gun.kineticSwordLandingIdleUntil
				&& gun.kineticSwordLandingIdleUntil - TkGunClient.ticks() <= 2;
		if (gun != null && gun.state == TkGun.State.FALL_ATTACK) {
			name = gun.kineticSwordRunJump ? "GS_run_fall" : "GS_ATK_6_EX2";
		} else if (gun != null && gun.state == TkGun.State.SKILL_JUMP) {
			name = GunClientState.kineticSwordJumpAnimation(
					id, gun.kineticSwordRunJump);
		} else if (gun != null && gun.state == TkGun.State.MELEE && !earlyExitMelee) {
			int step = Math.max(1, Math.min(6, gun.shotIndex));
			name = gun.meleeReturning
					? TkGun.kineticSwordBackIdleAnimation(
							step, gun.kineticSwordSpecial)
					: gun.kineticSwordAccelerationAttack
							? "GS_run_ATK"
							: gun.kineticSwordSpecial > 0
									? TkGun.kineticSwordSpecialAnimation(
											gun.kineticSwordSpecial)
									: "GS_ATK_" + step;
		} else if (gun != null && gun.state == TkGun.State.ROLL
				&& GunClientState.dashing(id)) {
			name = "idle_to_run";
		} else if (gun != null && gun.state == TkGun.State.IDLE
				&& player.isOnGround()
				&& TkGunClient.ticks() < gun.kineticSwordLandingIdleUntil
				&& !earlyExitLanding) {
			name = keepRunningLanding
					? "run_fall_back-run"
					: gun.kineticSwordLandingFromRunJump
							? "run_fall_back-idle" : "fall_back-idle";
		} else if (!player.isOnGround()) {
			boolean boostedAir = gun != null
					&& (gun.kineticSwordRunJump || GunClientState.dashing(id));
			name = GunClientState.kineticSwordJumpAnimation(id, boostedAir);
		} else {
			String walk = TkGunClient.walkAnimation(id);
			boolean hasInput = TkGunClient.hasMovementInput(id);
			boolean moving = TkGunClient.isMoving(id) || hasInput;
			boolean sprintInput = player.isSprinting();
			MinecraftClient client = MinecraftClient.getInstance();
			boolean localPlayer = player == client.player;
			boolean dashActive = GunClientState.dashing(id);
			double horizontalSpeed = player.getVelocity().horizontalLength();
			boolean running = (!localPlayer || hasInput) && moving
					&& dashActive
					&& (walk != null && "run".equals(walk)
							|| sprintInput || horizontalSpeed >= 0.25D);
			if (running) {
				name = "GS_run";
			} else if ((!localPlayer || hasInput)
					&& walk != null && walk.startsWith("walk_")) {
				name = "GS_" + walk;
			} else {
				name = "idle";
			}
		}
		double speed = speedFor(id, name, gun);
		if (TkGun.isHitstopEligibleMeleeAnimation(name)) {
			double hitstopMult = MeleeImpactClientState.hitstopSpeedMultiplier(player, name);
			boolean exHitAlreadyFast = gun != null
					&& gun.state == TkGun.State.MELEE
					&& !gun.meleeReturning
					&& gun.kineticSwordSpecial == TkGun.KINETIC_SWORD_SPECIAL_EX
					&& gun.kineticSwordExHit;
			if (hitstopMult < 1.0D) {
				speed = hitstopMult;
			} else if (!exHitAlreadyFast) {
				speed *= hitstopMult;
			}
		}
		return new Snapshot(name, revision, speed);
	}

	private static double speedFor(int id, String name,
			GunClientState.Entry gun) {
		if (name.startsWith("GS_walk_") || "GS_run".equals(name)) {
			return TkGunClient.walkAnimationSpeed(id);
		}
		if ((name.startsWith("GS_ATK_")
				|| "GS_run_ATK".equals(name)) && gun != null) {
			if (gun.kineticSwordAccelerationAttack) {
				return 1.0D;
			}
			if (gun.state == TkGun.State.MELEE
					&& !gun.meleeReturning
					&& gun.kineticSwordSpecial == TkGun.KINETIC_SWORD_SPECIAL_EX
					&& gun.kineticSwordExHit) {
				return TkGun.KINETIC_SWORD_EX_HIT_ANIM_SPEED;
			}
			if (gun.state == TkGun.State.MELEE
					&& gun.kineticSwordSpecial <= 0
					&& gun.shotIndex >= 2 && gun.shotIndex <= 5) {
				int baseTicks = TkGun.KINETIC_SWORD_ATTACK_TICKS[
						gun.shotIndex - 1];
				return baseTicks / (double) Math.max(1, gun.total);
			}
		}
		return 1.0D;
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
	}

	private KineticSwordFirstPersonState() {
	}
}
