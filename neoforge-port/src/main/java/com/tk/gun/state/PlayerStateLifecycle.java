package com.tk.gun.state;

import com.tk.gun.TkGun;
import com.tk.gun.TkGunServer;
import net.minecraft.item.ItemStack;

/**
 * Cohesive lifecycle reset helpers for {@link TkGunServer.PState}.
 *
 * <p>Grouping related fields into atomic reset methods prevents partial state
 * cleanup across weapon switches, sheathing to empty hand, death, disconnect,
 * and state transitions.
 */
public final class PlayerStateLifecycle {
	private PlayerStateLifecycle() {
	}

	public static boolean hasActiveWeaponCombatState(TkGunServer.PState st) {
		if (st == null) {
			return false;
		}
		return st.state != TkGun.State.IDLE
				|| st.deployed
				|| st.shotAnimating
				|| !st.shotQueue.isEmpty()
				|| st.boltAt > 0L
				|| st.reloadUntil > 0L
				|| st.slideMeasuring
				|| st.slideUntil > 0L
				|| st.slideFastFocusUntil > 0L
				|| st.kineticSwordAttack
				|| st.kineticSwordReturn
				|| st.kineticSwordDodgeBoost
				|| st.kineticSwordExLaunched
				|| !st.kineticSwordExPulls.isEmpty()
				|| st.thunderHammerAttack
				|| st.thunderHammerReturn
				|| st.thunderHammerExHolding
				|| st.thunderHammerExAttack
				|| st.thunderHammerExReturning
				|| !st.thunderHammerExLaunches.isEmpty()
				|| st.meleeReturning
				|| st.meleeDashAttack
				|| st.meleeHoldOver
				|| st.skillJumpHovering
				|| st.skillJumpAirborne
				|| st.skillJumpThrusterFlight
				|| st.skillFallDiveStarted
				|| st.airborneIdle
				|| st.hipAimUsingLast
				|| st.rollFallbackPending;
	}

	public static void resetFocusAndShotTransient(TkGunServer.PState st) {
		st.deployed = false;
		st.focusShots = 0;
		st.focusRamp = 0;
		st.focusWindowUntil = 0L;
		st.combo = 0;
		st.comboWindowUntil = 0L;
		st.probeShot = false;
		st.shotAnimating = false;
		st.equipSoundPlayed = false;
		st.shootStartTick = 0L;
		st.shotReleaseAt = 0L;
		st.shotCycleAt = 0L;
		st.boltAt = 0L;
		st.reloadUntil = 0L;
		st.reloadClickAt = 0L;
		st.reloadAuxSoundAt = 0L;
		st.aimSoundAt = 0L;
		st.hipAimUsingLast = false;
		st.hipAimReadyAt = 0L;
		st.hipAimLowerStartedAt = 0L;
		st.hipAimLowerUntil = 0L;
		st.aimLockUntil = 0L;
		st.fastAimUntil = 0L;
	}

	public static void resetRollTransitionFlags(TkGunServer.PState st) {
		st.rollFocusUntil = 0L;
		st.rollFocusRequested = false;
		st.rollFocusAt = 0L;
		st.rollStartedFromFocus = false;
		st.rollQuickFocusEligible = false;
		st.rollFallbackPending = false;
		st.rollFallbackAt = 0L;
		st.rollInputAccepted = false;
		st.quickFocusGuardUntil = 0L;
		st.dodgeFocusQueued = false;
		st.dodgeFocusQueuedAt = 0L;
		st.rollMoveIntent = false;
		st.rollRequestX = 0.0D;
		st.rollRequestZ = 0.0D;
		st.rollRequestBackward = false;
		st.veritasRollLoop = false;
		st.aimRollGlideActive = false;
		st.aimRollGlideDirX = 0.0D;
		st.aimRollGlideDirZ = 0.0D;
		st.aimRollGlideFromX = 0.0D;
		st.aimRollGlideFromZ = 0.0D;
		st.aimRollGlideTargetDistance = 0.0D;
	}

	public static void resetSlideFastFocusInertia(TkGunServer.PState st) {
		st.slideFastFocusStart = 0L;
		st.slideFastFocusUntil = 0L;
		st.slideFastFocusDirX = 0.0D;
		st.slideFastFocusDirZ = 0.0D;
		st.slideFastFocusStartSpeed = 0.0D;
		st.slideFastFocusFadeTicks = 0;
		st.slideFastFocusTraveled = 0.0D;
	}

	public static void resetSlideState(TkGunServer.PState st) {
		st.slideUntil = 0L;
		st.slideMeasuring = false;
		st.slideCurrentSpeed = 0.0D;
		st.slideDistanceMultiplier = 1.0D;
		st.slideDurationTicks = TkGun.SLIDE_TICKS;
		st.slideElapsedTicks = 0;
		st.slideLastProcessedTick = -1L;
		resetSlideFastFocusInertia(st);
	}

	public static void resetMortarState(TkGunServer.PState st) {
		st.mortarShotFired = false;
		st.mortarPendingOrigin = null;
		st.mortarPendingVelocity = null;
		st.mortarPendingTarget = null;
		st.mortarPendingAmmoId = "";
		st.mortarPendingAmmoStack = ItemStack.EMPTY;
		st.mortarSoundMask = 0;
	}

	public static void resetVeritasMelee(TkGunServer.PState st) {
		st.meleeCombo = 0;
		st.meleeHitDone = false;
		st.meleeQueued = false;
		st.meleeInputHeld = false;
		st.meleeInputPressedAt = 0L;
		st.veritasStandingPressAt = 0L;
		st.veritasRollDashQueued = false;
		st.veritasRollLoop = false;
		st.veritasRollDashActive = false;
		st.veritasRollDashStillTicks = 0;
		st.veritasDashDodgeQueued = false;
		st.meleeAtk3MainEnded = false;
		st.meleeAtk3Lunge = false;
		st.meleeAtk4Empowered = false;
		st.meleeHoldOver = false;
		st.meleeHoldOverHits = 0;
		st.meleeReturning = false;
		st.meleeSpLoadPhase = false;
		st.veritasSpJumpHeld = false;
		st.veritasSpQueued = false;
		st.veritasSpShotsFired = 0;
		st.veritasSpRecoilActive = false;
		st.veritasSpRecoilStartedAt = 0L;
		st.veritasSpRecoilFromX = 0.0D;
		st.veritasSpRecoilFromZ = 0.0D;
		st.veritasSpRecoilDirX = 0.0D;
		st.veritasSpRecoilDirZ = 0.0D;
		st.veritasMeleeLungeActive = false;
		st.veritasMeleeLungeStartedAt = 0L;
		st.veritasMeleeLungeTicks = 0;
		st.veritasMeleeLungeFromX = 0.0D;
		st.veritasMeleeLungeFromZ = 0.0D;
		st.veritasMeleeLungeDirX = 0.0D;
		st.veritasMeleeLungeDirZ = 0.0D;
		st.meleeDashAttack = false;
		st.meleeDashReturn = false;
		st.meleeReturnToRun = false;
		st.meleeDashResumeSprint = false;
		st.meleeDashStunHits.clear();
		st.meleePlayedSoundCues.clear();
		st.lastMeleeAt = 0L;
	}

	public static void resetKineticSwordState(TkGunServer.PState st) {
		st.kineticSwordDodgeBoost = false;
		st.conditionDodgeWeapon = "";
		st.meleeDodgeIdleSince = 0L;
		st.kineticSwordRunJump = false;
		st.kineticSwordMoveInput = false;
		st.kineticSwordBackwardInput = false;
		st.kineticSwordForwardInput = false;
		st.basicCombatFirstPerson = false;
		st.kineticSwordAttack = false;
		st.kineticSwordReturn = false;
		st.kineticSwordQueued = false;
		st.kineticSwordDraft = false;
		st.kineticSwordAccelerationAttack = false;
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		st.kineticSwordHitIndex = 0;
		st.kineticSwordMoveDistance = 0.0D;
		st.kineticSwordMoveTraveled = 0.0D;
		st.kineticSwordSprintAttackQueuedUntil = 0L;
		st.kineticSwordExLanded = false;
		st.kineticSwordExLaunched = false;
		st.kineticSwordExApexReached = false;
		st.kineticSwordExHitDealt = false;
		st.kineticSwordExNoAscentBoost = false;
		st.kineticSwordEx3ImpactDone = false;
	}

	public static void resetThunderHammerState(TkGunServer.PState st) {
		st.thunderHammerAttack = false;
		st.thunderHammerReturn = false;
		st.thunderHammerQueued = false;
		st.thunderHammerExHeld = false;
		st.thunderHammerExQueued = false;
		st.thunderHammerExHolding = false;
		st.thunderHammerExAttack = false;
		st.thunderHammerExReturning = false;
		st.thunderHammerExImpactStarted = false;
		st.thunderHammerExPendingSlamFeedback = false;
		st.thunderHammerExPendingSlamScale = 1.15F;
		st.thunderHammerExFullChargeRelease = false;
		st.thunderHammerExAimValid = false;
		st.thunderHammerExAimYaw = 0.0F;
		st.thunderHammerExStage = 0;
		st.thunderHammerFallAttackNoStrongKnockback = false;
		st.thunderHammerFallAttackDamage = 0.0F;
		st.thunderHammerFallAttackSlamScale = 1.15F;
		st.thunderHammerHitIndex = 0;
		st.meleeHitstopTicks = 0;
		st.meleeHitstopClaimedMask = 0;
		st.thunderHammerMoveDistance = 0.0D;
		st.thunderHammerMoveTraveled = 0.0D;
		st.thunderHammerCarryVx = 0.0D;
		st.thunderHammerCarryVz = 0.0D;
		st.thunderHammerExSweepHits.clear();
	}

	public static void resetSkillJumpAndFall(TkGunServer.PState st) {
		st.skillJumpHovering = false;
		st.skillJumpHoverConsumed = false;
		st.skillJumpThrusterFlight = false;
		st.skillJumpThrusterStartedAt = 0L;
		st.skillJumpHoverUntil = 0L;
		st.skillJumpAirborne = false;
		st.skillJumpFalling = false;
		st.skillJumpResumeSprint = false;
		st.basicCombatJumpHeld = false;
		st.basicCombatFallAttackQueued = false;
		st.basicCombatFallAttackActive = false;
		st.basicCombatFallAttackRunJump = false;
		st.basicCombatFallAttackHeld = false;
		st.basicCombatFallAttackThrusting = false;
		st.basicCombatFallAttackThrustLocked = false;
		st.basicCombatFallAttackPlungeKicked = false;
		st.skillJumpOriginX = 0.0D;
		st.skillJumpOriginZ = 0.0D;
		st.skillJumpPeakY = 0.0D;
		st.basicCombatFallAttackOriginX = 0.0D;
		st.basicCombatFallAttackOriginZ = 0.0D;
		st.basicCombatFallAttackPeakY = 0.0D;
		st.basicCombatFallAttackPathDist = 0.0D;
		st.basicCombatFallAttackLastX = 0.0D;
		st.basicCombatFallAttackLastZ = 0.0D;
		st.silentStormLastGroundedAt = 0L;
		st.silentStormJumpBufferUntil = 0L;
		st.skillFallAttackQueued = false;
		st.skillFallDiveStarted = false;
		st.skillFallImpactDone = false;
		st.skillFallHeatEffectStarted = false;
		st.skillFallExtendedDetection = false;
		st.skillFallTailPose = false;
		st.skillFallSlowUntil = 0L;
		st.skillFallStartY = 0.0D;
		st.skillFallDiveTicks = 0;
		st.skillFallAimGround = null;
		st.skillFallSliding = false;
		st.skillFallSlideStartedAt = 0L;
		st.skillFallSlideDirX = 0.0D;
		st.skillFallSlideDirZ = 0.0D;
		st.skillFallSlideInitialSpeed = 0.0D;
		st.skillFallSlidePushed.clear();
		st.fallAttackDodgeQueued = false;
		st.fallAttackDodgeDirX = 0.0D;
		st.fallAttackDodgeDirZ = 0.0D;
		st.fallAttackDodgeBackward = false;
		st.fallAttackQuickFocusQueued = false;
		st.fallAttackQuickFocusUntil = 0L;
		st.airborneIdle = false;
		st.landingRollArmed = false;
	}

	public static void resetGunDashTimers(TkGunServer.PState st) {
		st.dashUntil = 0L;
		st.speedBoostUntil = 0L;
		st.dashSyncActive = false;
		st.veritasRollDashActive = false;
		st.veritasRollDashStillTicks = 0;
		st.heavySprintLastActive = false;
		st.heavySprintLastDirX = 0.0D;
		st.heavySprintLastDirZ = 0.0D;
		st.heavySprintLastSpeed = 0.0D;
		st.heavySprintBrakeUntil = 0L;
		st.heavySprintBrakeElapsed = 0;
		st.heavySprintBrakeDirX = 0.0D;
		st.heavySprintBrakeDirZ = 0.0D;
	}
}
