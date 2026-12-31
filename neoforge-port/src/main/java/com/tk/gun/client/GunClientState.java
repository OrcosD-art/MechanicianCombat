package com.tk.gun.client;

import com.tk.gun.CombatRollHook;
import com.tk.gun.GunStateMachine;
import com.tk.gun.TkGun;
import com.tk.gun.net.GunStatePayload;

import java.util.HashMap;
import java.util.Map;

/**
 * 客户端镜像：每个玩家的动作状态 + 已经播了多少 tick + **这一发是弹夹里第几发**。
 *
 * <p>2026-10-13 机械师新素材：射击动画按"弹夹里第几发"分段（Focus_shooting / 2..7），
 * 所以状态包里带了 `shotIndex`；过热也有专用动画（Overheat）了，不再"保持当前姿势"。
 */
public final class GunClientState {
	public static final class Entry {
		public TkGun.State state = TkGun.State.IDLE;
		public int elapsed;
		/** Independent effect timeline used by authored close-combat planes. */
		public int effectElapsed;
		public int total;
		public int heat;
		/** 弹夹里第几发（1..10）：1..3 用 extra，4..10 用 Focus_shooting[2..7]。 */
		public int shotIndex = 1;
		/** 弹夹里**已经打掉**几发（0..MAG_CAPACITY）：HUD 显示用（剩余 = MAG_CAPACITY - mag）。 */
		public int mag;
		/** Per-gun capacities mirrored from the authoritative state packet. */
		public int hipMagazineCapacity = TkGun.MAG_CAPACITY_HIP;
		public int focusMagazineCapacity = TkGun.MAG_CAPACITY_FOCUS;
		public int maxShotIndex = TkGun.SHOT_ANIM_MAX;
		/** Authoritative normal-airborne hold flag from the server. */
		public boolean airborneIdle;
		public boolean skillJumpHovering;
		public boolean fallAttackTailPose;
		/** 服务端正在执行主动装填；HUD 据此显示“装填”。 */
		public boolean reloading;
		/**
		 * **专注（架枪）状态**（2026-10-15；这一位原来叫 `over` = 强化/过载）。
		 * true = 扣扳机播 `Focus_shooting[2..7]`（抬着炮精瞄 + 仰角档）；
		 * false = 播 `stand_shooting`（腰射 / 行走射击的叠层动画）。
		 */
		public boolean focus;
	/**
	 * **翻滚后的加速冲刺窗口里**（服务端 `dashUntil` 未到，2026-10-17 加）—— 客户端据此**禁止右键瞄准**
	 * （用户："疾跑与翻滚加速状态下不允许进行右键瞄准"）。
	 */
	public boolean dashing;
		/** Kinetic Sword's condition-driven post-dodge acceleration. */
		public boolean kineticSwordBoost;
		public boolean kineticSwordDraft;
		public boolean kineticSwordAccelerationAttack;
		public boolean kineticSwordRunJump;
		public boolean kineticSwordExCycloneSpawned;
		public boolean kineticSwordExHit;
		/** Thunder Hammer GH-EX hold/release phases mirrored from the server. */
		public boolean thunderHammerExHolding;
		public boolean thunderHammerExAttack;
		public boolean thunderHammerExReturning;
		public int thunderHammerExStage;
		public boolean heavyGunActive;
		/** Authored special branch start (2=ATK2-5, 3=ATK3-5, 4=ATK4-5). */
		public int kineticSwordSpecial;
		/** Keep the Kinetic Sword's fall-to-landing recovery pose before idle resumes. */
		public int kineticSwordLandingIdleUntil;
		/** True when landing from a boosted sprint jump (selects run_fall_back-idle). */
		public boolean kineticSwordLandingFromRunJump;
		/** Hysteresis latch: once airborne descent starts, stay in fall until ground or strong upward boost. */
		public boolean jumpEnteredFall;
		public boolean dashMeleeActive;
		public boolean meleeReturning;
		public boolean dashMeleeReturn;
		public boolean dashMeleeReturnRun;
		public boolean meleeHoldOver;
		public String lastMeleeAnimation;
		public int meleeGraceUntil;
		/** Local melee lifetime ended; wait briefly for the authoritative server state. */
		public int meleeAwaitUntil;
		public String magAmmo = "";
	/**
	 * 翻滚 / 滑铲结束后继续屏蔽右键瞄准的客户端截止 tick（和服务端 `aimLockUntil` 对齐）。
	 * 注意这只是**右键输入锁**，不是 Alt 闪避冷却。
	 */
	public int aimLockUntil;
	/** Authoritative remaining ticks of the full overheat cooling lock. */
	public int heatLockUntil;
		/**
		 * 服务端的**射击序号**（每入队一发 +1）。
		 *
		 * <p>2026-10-17 加：客户端靠"这个数变了"来决定**重播这一段射击动画**。原来靠"包刚到的
		 * 那一两 tick（`elapsed <= 1`）"，点按一快、两包挨在一起时就会漏掉一次重播 ——
		 * 用户报的"点按过快射击动画丢失"就是这个。
		 */
		public int shotSeq;
		/**
		 * FIRE 状态结束之后的"余韵"截止 tick：到这之前都算还在打枪的姿势里。
		 * 存在的理由（2026-10-13 实测）：服务端的 FIRE(24 tick) 和紧随其后的 AIM_HOLD
		 * 是相隔 1~2 tick 到的（包要在下一个客户端 tick 才处理），中间那一下客户端会掉回 idle，
		 * 而 AIM_HOLD 是 CONTINUE（保持当前姿势）→ 结果"保持"保成了 idle（用户看到的就是"收枪动作"）。
		 */
		public int holdUntil;
		/** 本地先按下的翻滚：服务端状态包到达前先锁一帧 ROLL，避免闪一帧 run。 */
		public boolean predictedRoll;
		public int predictedRollTicks;
		/** 客户端镜像的循环意图：true = 下一次 Alt 应进入滑铲。 */
		public boolean nextDodgeSlide;
		public long localSlidePendingUntil;
		/** Local 0-tick movement pre-lock between pressing Z and receiving the server AIM packet. */
		public int localFocusPendingUntil;
		/** Client-side deadline of the roll movement bonus, used only for Alt prediction. */
		public int dashUntil;
		/** Client-tracked baseline duration (ticks) of the current timed post-dodge sprint. */
		public int dashMaxTicks;
		/** Full-suit armor acceleration remains active until explicitly interrupted. */
		public boolean armorDodgeActive;
		/** Local grace window suppressing stale in-flight packets right after cancel. */
		public int localArmorDodgeCancelUntil;
		public int localMeleeDodgeCancelUntil;
		/** Server-authoritative native roll cooldown, mirrored onto the client tick clock. */
		public int nativeRollReadyAt;
		/** 滑铲结束后客户端本地屏蔽 Alt 的截止 tick（与服务器 1 秒锁对齐）。 */
		public int localDodgeLockUntil;
		public boolean active() {
			if ((state == TkGun.State.SLIDE || state.isAimDeploy()) && total > 0) {
				// Hold sliding / aim-deploy tail briefly across the client/server
				// packet boundary until SLIDE_TO_*/AIM_HOLD arrives.
				return elapsed < total + 2;
			}
			return state.isSustainedHold() || (total > 0 && elapsed < total);
		}

		/** Clears all transient action/camera/melee/dodge flags while keeping magazine & heat HUD data. */
		public void resetTransient() {
			state = TkGun.State.IDLE;
			total = 0;
			elapsed = 0;
			effectElapsed = 0;
			airborneIdle = false;
			skillJumpHovering = false;
			fallAttackTailPose = false;
			focus = false;
			dashing = false;
			armorDodgeActive = false;
			localArmorDodgeCancelUntil = 0;
			localMeleeDodgeCancelUntil = 0;
			kineticSwordBoost = false;
			kineticSwordDraft = false;
			kineticSwordAccelerationAttack = false;
			kineticSwordRunJump = false;
			kineticSwordExCycloneSpawned = false;
			kineticSwordExHit = false;
			thunderHammerExHolding = false;
			thunderHammerExAttack = false;
			thunderHammerExReturning = false;
			thunderHammerExStage = 0;
			kineticSwordSpecial = 0;
			kineticSwordLandingIdleUntil = 0;
			kineticSwordLandingFromRunJump = false;
			dashMeleeActive = false;
			meleeReturning = false;
			dashMeleeReturn = false;
			dashMeleeReturnRun = false;
			meleeHoldOver = false;
			lastMeleeAnimation = null;
			meleeGraceUntil = 0;
			meleeAwaitUntil = 0;
			reloading = false;
			aimLockUntil = 0;
			nativeRollReadyAt = 0;
			predictedRoll = false;
			predictedRollTicks = 0;
			holdUntil = 0;
			nextDodgeSlide = false;
			localSlidePendingUntil = 0;
			localFocusPendingUntil = 0;
			dashUntil = 0;
			dashMaxTicks = 0;
			localDodgeLockUntil = 0;
		}
	}

	private static final Map<Integer, Entry> ENTRIES = new HashMap<>();
	/** 客户端 tick 计数（只给 {@link Entry#holdUntil} 用）。 */
	private static int ticks;
	/** FIRE 状态结束后还保持射击尾帧多少 tick（等下一个状态包）。 */
	public static final int FIRE_HOLD_GRACE = 10;

	public static void apply(GunStatePayload payload) {
		net.minecraft.client.MinecraftClient client =
				net.minecraft.client.MinecraftClient.getInstance();
		if (client.world == null
				|| !(client.world.getEntityById(payload.playerId())
						instanceof net.minecraft.entity.player.PlayerEntity player)) {
			return;
		}
		Entry e = ENTRIES.computeIfAbsent(payload.playerId(), k -> new Entry());
		TkGun.State newState = TkGun.State.byId(payload.state());
		TkGun.State previousState = e.state;
		int previousKineticSwordSpecial = e.kineticSwordSpecial;
		boolean newShotFrame = e.shotSeq != payload.shotSeq();
		boolean sameFrame = e.state == newState && !newShotFrame;
		if (newShotFrame && newState == TkGun.State.MELEE
				&& payload.thunderHammerExAttack()) {
			ThunderHammerParticleEvents.clearConverge(player);
		}
		if (newState != TkGun.State.MELEE || newShotFrame) {
			e.kineticSwordExCycloneSpawned = false;
		}
		if (newState == TkGun.State.MELEE && (!sameFrame || newShotFrame)) {
			SkillSparkParticle.clearForEntity(payload.playerId());
			KineticSwordSparkClientState.clearForEntity(payload.playerId());
		}
		if (newState == TkGun.State.MELEE || newState == TkGun.State.ROLL) {
			e.meleeGraceUntil = 0;
		} else if (previousState == TkGun.State.MELEE) {
			e.meleeGraceUntil = Math.max(e.meleeGraceUntil, ticks + 2);
		}
		if (!sameFrame) {
			e.state = newState;
			e.total = payload.ticks();
			e.elapsed = 0;
			e.effectElapsed = 0;
			e.shotSeq = payload.shotSeq();
		} else if (newState.isSustainedHold() && payload.ticks() > 0) {
			// Server periodic refresh of AIM_HOLD / MORTAR_HOLD keeps the same
			// state & shotSeq; renew the local window without replaying clips.
			e.total = Math.max(e.total, payload.ticks());
			e.elapsed = 0;
		} else if (newState == TkGun.State.SKILL_JUMP && payload.ticks() > 0) {
			// Server extends SKILL_JUMP duration when melee thruster ignites/stops
			// without changing shotSeq; renew local window to prevent 30-tick expiry.
			e.total = Math.max(e.total, e.elapsed + payload.ticks());
		}
		e.heat = payload.heat();
		e.hipMagazineCapacity = Math.max(1, payload.hipMagazineCapacity());
		e.focusMagazineCapacity = Math.max(1, payload.focusMagazineCapacity());
		e.maxShotIndex = Math.max(1, payload.maxShotIndex());
		e.airborneIdle = payload.airborneIdle();
		e.skillJumpHovering = payload.skillJumpHovering();
		e.fallAttackTailPose = payload.fallAttackTailPose();
		e.dashMeleeActive = payload.dashMelee();
		if (e.dashMeleeActive) {
			e.localDodgeLockUntil = 0;
			e.nativeRollReadyAt = 0;
			e.nextDodgeSlide = false;
		}
		e.meleeReturning = payload.meleeReturning();
		e.dashMeleeReturn = payload.dashMeleeReturn();
		e.dashMeleeReturnRun = payload.dashMeleeReturnRun();
		e.meleeHoldOver = payload.meleeHoldOver();
		if (newState != TkGun.State.MELEE || payload.meleeReturning()) {
			e.meleeAwaitUntil = 0;
		}
		int shotUpperBound = newState == TkGun.State.MELEE
				? Math.max(e.maxShotIndex, TkGun.MELEE_STEP_MAX)
				: e.maxShotIndex;
		e.shotIndex = Math.max(1, Math.min(shotUpperBound, payload.shotIndex()));
		e.mag = Math.max(0,
				Math.min(payload.focus() ? e.focusMagazineCapacity : e.hipMagazineCapacity, payload.mag()));
		e.reloading = payload.reloading();
		e.focus = payload.focus();
		e.localFocusPendingUntil = 0;
		if (e.focus) {
			e.localDodgeLockUntil = 0;
			e.nextDodgeSlide = false;
		}
		boolean enteredRoll = newState == TkGun.State.ROLL && previousState != TkGun.State.ROLL;
		if (!payload.armorDodgeActive()) {
			e.localArmorDodgeCancelUntil = 0;
		}
		if (!payload.kineticSwordBoost()) {
			e.localMeleeDodgeCancelUntil = 0;
		}
		boolean cancelGrace = ticks < e.localArmorDodgeCancelUntil
				|| ticks < e.localMeleeDodgeCancelUntil;
		e.dashing = !cancelGrace && payload.dashing();
		e.kineticSwordBoost = payload.kineticSwordBoost()
				&& ticks >= e.localMeleeDodgeCancelUntil;
		e.kineticSwordDraft = payload.kineticSwordDraft();
		e.kineticSwordAccelerationAttack =
				payload.kineticSwordAccelerationAttack();
		boolean previousKineticSwordRunJump = e.kineticSwordRunJump;
		e.kineticSwordRunJump = payload.kineticSwordRunJump();
		e.kineticSwordSpecial = Math.max(0,
				Math.min(TkGun.KINETIC_SWORD_SPECIAL_EX3,
						payload.kineticSwordSpecial()));
		e.kineticSwordExHit = payload.kineticSwordExHit();
		e.thunderHammerExHolding = payload.thunderHammerExHolding();
		e.thunderHammerExAttack = payload.thunderHammerExAttack();
		e.thunderHammerExReturning = payload.thunderHammerExReturning();
		e.thunderHammerExStage = Math.max(0,
				Math.min(TkGun.THUNDER_HAMMER_EX_STAGE_FALL_SLAM,
						payload.thunderHammerExStage()));
		e.heavyGunActive = payload.heavyGunActive();
		if (newShotFrame && newState == TkGun.State.MELEE
				&& !payload.meleeReturning()
				&& e.kineticSwordSpecial > 0
				&& e.kineticSwordSpecial != TkGun.KINETIC_SWORD_SPECIAL_EX3) {
			spawnKineticSwordSpecialSpark(payload.playerId(),
					e.kineticSwordSpecial);
		}
		if ((newState == TkGun.State.MORTAR_READY
				|| newState == TkGun.State.FOCUS_TO_MORTAR)
				&& previousState != newState) {
			spawnMortarReadySpark(payload.playerId());
		}
		if ((previousState == TkGun.State.SKILL_JUMP
				|| previousState == TkGun.State.MELEE
						&& previousKineticSwordSpecial == 6
						&& payload.kineticSwordExLanded())
				&& newState == TkGun.State.IDLE) {
			e.kineticSwordLandingFromRunJump =
					previousState == TkGun.State.SKILL_JUMP
							&& previousKineticSwordRunJump;
			// Use TkGunClient.ticks() to match the exact clock checked by
			// BowgunRig and FirstPersonState.
			e.kineticSwordLandingIdleUntil = TkGunClient.ticks() + 6;
		} else if (newState == TkGun.State.SKILL_JUMP) {
			e.kineticSwordLandingIdleUntil = 0;
			e.kineticSwordLandingFromRunJump = false;
		}
		int previousDashRemaining = Math.max(0, e.dashUntil - ticks);
		e.dashUntil = !cancelGrace && payload.dashTicks() > 0
				? ticks + payload.dashTicks() : 0;
		if (e.dashUntil <= 0) {
			e.dashMaxTicks = 0;
		} else if (!SoulAnchorSkillClientState.active(payload.playerId())) {
			int defaultMax = TkGun.definition(player).id()
					.equals(TkGun.id("veritas_et_justitia"))
					? (int) Math.round(com.tk.gun.GunStateMachine.DASH_TICKS
							* com.tk.gun.GunStateMachine.VERITAS_DASH_DURATION_MULTIPLIER)
					: com.tk.gun.GunStateMachine.DASH_TICKS;
			if (e.dashMaxTicks <= 0
					|| payload.dashTicks() > previousDashRemaining + 4) {
				e.dashMaxTicks = Math.max(defaultMax, payload.dashTicks());
			} else if (payload.dashTicks() > e.dashMaxTicks) {
				e.dashMaxTicks = payload.dashTicks();
			}
		}
		e.armorDodgeActive = payload.armorDodgeActive()
				&& ticks >= e.localArmorDodgeCancelUntil;
		e.magAmmo = payload.magAmmo();
		// 服务端每包都带权威剩余时间；允许快速蹲射结束时用 0 立即解锁。
		e.aimLockUntil = ticks + payload.aimLockTicks();
		e.heatLockUntil = payload.heatLockTicks() > 0
				? ticks + payload.heatLockTicks() : 0;
		e.nativeRollReadyAt = !e.focus && payload.rollCooldownTicks() > 0
				? ticks + payload.rollCooldownTicks() : 0;
		if (newState == TkGun.State.SKILL_JUMP
				|| previousState == TkGun.State.SKILL_JUMP
						&& newState == TkGun.State.IDLE
				|| previousState == TkGun.State.FALL_ATTACK_RECOVERY
						&& newState == TkGun.State.IDLE) {
			e.localDodgeLockUntil = 0;
			e.nativeRollReadyAt = 0;
			e.nextDodgeSlide = false;
		}
		e.predictedRoll = false;
		e.predictedRollTicks = 0;
		if (e.state == TkGun.State.ROLL || e.state == TkGun.State.ROLL_TO_IDLE
				|| e.state == TkGun.State.ROLL_TO_RUN) {
			e.nextDodgeSlide = true;
		} else if (e.state == TkGun.State.SLIDE || e.state == TkGun.State.SLIDE_READY) {
			e.nextDodgeSlide = false;
			e.localDodgeLockUntil = ticks
					+ Math.max(TkGun.SLIDE_TICKS, e.total) + 20;
		}
		boolean movementInput = TkGunClient.hasMovementInput(payload.playerId());
		if (e.state == TkGun.State.ROLL) {
			// 翻滚/翻滚回待机的位移不是玩家输入；别让 MOVING_HOLD_TICKS 把它续成 run。
			TkGunClient.clearMovingHold(payload.playerId());
		} else if (e.state == TkGun.State.ROLL_TO_IDLE
				|| e.state == TkGun.State.ROLL_TO_RUN
				|| e.state == TkGun.State.SLIDE_TO_IDLE
				|| e.state == TkGun.State.SLIDE_TO_RUN) {
			// If the player has already resumed movement, seed the movement
			// sampler from the keys now so there is no one-frame idle_lower.
			if (movementInput) {
				TkGunClient.primeMovementFromInput(payload.playerId());
			} else {
				TkGunClient.clearMovingHold(payload.playerId());
			}
		} else if ((previousState == TkGun.State.ROLL
				|| previousState == TkGun.State.ROLL_TO_RUN
				|| previousState == TkGun.State.SLIDE_TO_RUN)
				&& e.state == TkGun.State.IDLE
				&& movementInput) {
			TkGunClient.primeMovementFromInput(payload.playerId());
		}
		if (e.state != TkGun.State.FIRE) {
			e.holdUntil = 0;
		} else {
			// FIRE owns the focus shooting clip; do not let the fast-deploy
			// tail remain eligible and override it after the next state packet.
		}
	}

	private static void spawnKineticSwordSpecialSpark(int entityId,
			int startStep) {
		net.minecraft.client.MinecraftClient client =
				net.minecraft.client.MinecraftClient.getInstance();
		if (client.world == null) {
			return;
		}
		net.minecraft.entity.Entity entity =
				client.world.getEntityById(entityId);
		if (entity == null) {
			return;
		}
		net.minecraft.util.math.Vec3d position =
				com.tk.gun.client.rig.BowgunRigRenderer
						.effectsPosition(entityId);
		if (position == null) {
			position = com.tk.gun.client.rig.BowgunRigRenderer
					.locatorPosition(entityId);
		}
		if (position == null) {
			position = entity.getEyePos()
					.add(entity.getRotationVec(1.0F).multiply(1.25D))
					.add(0.0D, -0.45D, 0.0D);
		}
		KineticSwordSparkClientState.spawn(entity, position);
	}

	private static void spawnMortarReadySpark(int entityId) {
		net.minecraft.client.MinecraftClient client =
				net.minecraft.client.MinecraftClient.getInstance();
		if (client.world == null) {
			return;
		}
		net.minecraft.entity.Entity entity =
				client.world.getEntityById(entityId);
		if (entity == null) {
			return;
		}
		net.minecraft.util.math.Vec3d position =
				com.tk.gun.client.rig.BowgunRigRenderer.aimPosition(entityId);
		if (position == null) {
			position = com.tk.gun.client.rig.BowgunRigRenderer
					.locatorPosition(entityId);
		}
		if (position == null) {
			position = entity.getEyePos()
					.add(entity.getRotationVec(1.0F).multiply(0.9D))
					.add(0.0D, -0.25D, 0.0D);
		}
		SkillSparkClientState.spawn(entity, position, "aim", "Mortar_ready");
	}

	public static Entry get(int entityId) {
		return ENTRIES.get(entityId);
	}

	public static boolean isMortar(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e != null && e.active() && e.state.isMortar();
	}

	public static boolean heavyGunActive(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e != null && e.heavyGunActive;
	}

	public static void setLocalHeavyGunActive(int entityId, boolean active) {
		Entry e = ENTRIES.computeIfAbsent(entityId, k -> new Entry());
		e.heavyGunActive = active;
	}

	/**
	 * True while an active weapon action is running and hotbar number keys 1-9
	 * must stay locked until the action completes.
	 */
	public static boolean locksHotbarSwitch(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return false;
		}
		if (focusish(entityId) || isMortar(entityId) || e.reloading
				|| holdingShotFire(entityId) || ticks < e.meleeGraceUntil) {
			return true;
		}
		return e.active() && e.state != TkGun.State.IDLE;
	}

	public static boolean isMortarPreviewActive(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e != null && e.active()
				&& (e.state == TkGun.State.MORTAR_HOLD
						|| e.state == TkGun.State.MORTAR_FIRE);
	}

	/** Whether an Alt press may start a real roll or the roll-to-slide follow-up. */
	private static boolean veritasDashLoopDodgeAllowed(Entry e) {
		return e != null && e.state == TkGun.State.MELEE
				&& (dashMeleeRecovery(e)
						|| (e.dashMeleeActive
								&& e.elapsed >= TkGun.VERITAS_DASH_DODGE_CANCEL_TICK));
	}

	public static boolean canTriggerDodge(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return false;
		}
		if (SoulAnchorSkillClientState.chainSlideLocksDodge(entityId)) {
			return false;
		}
		if (veritasDashLoopDodgeAllowed(e)) {
			return true;
		}
		if (GunStateMachine.blocksDodge(e.state, dashMeleeRecovery(e), e.elapsed)) {
			return false;
		}
		if (ticks < e.localDodgeLockUntil) {
			return false;
		}
		if (e.kineticSwordBoost) {
			return false;
		}
		if (dashMeleeRecovery(e)) {
			return true;
		}
		boolean slideWindowOpen = e.nextDodgeSlide && !e.focus && ticks < e.dashUntil;
		return slideWindowOpen || ticks >= e.nativeRollReadyAt;
	}

	/** 本地按下翻滚键时先锁一帧 ROLL；服务端状态包到达后会覆盖这份预测。 */
	public static void beginLocalRoll(int entityId) {
		Entry e = ENTRIES.computeIfAbsent(entityId, k -> new Entry());
		boolean veritasDashCancel = veritasDashLoopDodgeAllowed(e);
		// 专注状态/技能/动作期间等待服务端权威包，避免被拒绝时播放假翻滚。
		if (!veritasDashCancel
				&& GunStateMachine.blocksDodge(e.state, dashMeleeRecovery(e), e.elapsed)) {
			return;
		}
		// Alt enters slide only while the roll movement bonus is still active.
		boolean slideWindowOpen = !veritasDashCancel
				&& e.nextDodgeSlide && !e.focus && ticks < e.dashUntil;
		boolean dashRecovery = dashMeleeRecovery(e) || veritasDashCancel;
		if (slideWindowOpen) {
			// Suppress camera-relative movement on the input frame before the
			// authoritative SLIDE state packet arrives.
			e.localSlidePendingUntil = ticks + 3;
		}
		if (slideWindowOpen || (!veritasDashCancel && ticks < e.localDodgeLockUntil)
				|| (!dashRecovery && ticks < e.nativeRollReadyAt)) {
			return;
		}
		e.meleeGraceUntil = 0;
		e.nextDodgeSlide = false;
		e.localFocusPendingUntil = 0;
		e.dashing = false;
		e.kineticSwordBoost = false;
		e.kineticSwordDraft = false;
		e.kineticSwordAccelerationAttack = false;
		e.kineticSwordRunJump = false;
		e.kineticSwordSpecial = 0;
		e.kineticSwordExHit = false;
		e.kineticSwordLandingIdleUntil = 0;
		e.kineticSwordLandingFromRunJump = false;
		e.dashMeleeActive = false;
		e.meleeReturning = false;
		e.dashMeleeReturn = false;
		e.dashMeleeReturnRun = false;
		e.meleeHoldOver = false;
		e.dashUntil = 0;
		e.state = TkGun.State.ROLL;
		e.shotIndex = veritasDashCancel ? TkGun.VERITAS_ROLL_LOOP_SHOT_INDEX : 0;
		e.total = CombatRollHook.ROLL_STATE_TICKS;
		e.elapsed = 0;
		e.predictedRoll = true;
		e.predictedRollTicks = 0;
	}

	public static void tickAll() {
		ticks++;
		// Periodically evict stale remote-player entries after entities unload or disconnect.
		if ((ticks & 31) == 0 && !ENTRIES.isEmpty()) {
			net.minecraft.client.MinecraftClient client =
					net.minecraft.client.MinecraftClient.getInstance();
			if (client.world == null) {
				ENTRIES.clear();
				return;
			}
			ENTRIES.keySet().removeIf(id -> client.world.getEntityById(id) == null);
		}
		ENTRIES.forEach((entityId, e) -> {
			if (e.state.isSustainedHold()) {
				// Indefinite stance hold (AIM_HOLD / MORTAR_HOLD): remain active
				// until the server explicitly transitions out of the stance.
				if (e.total <= 0) {
					e.total = TkGun.MORTAR_HOLD_TICKS;
				}
				e.elapsed = Math.min(e.elapsed + 1, Math.max(1, e.total - 1));
				return;
			}
			if (e.active()) {
				boolean hitstopFrozen = e.state == TkGun.State.MELEE
						&& !e.meleeReturning && !e.thunderHammerExHolding
						&& MeleeImpactClientState.hitstopActive(entityId);
				if (hitstopFrozen) {
					return;
				}
				if (e.state == TkGun.State.MELEE) {
					e.effectElapsed++;
				}
				e.elapsed++;
				if (e.state == TkGun.State.MELEE
						&& e.kineticSwordSpecial == 6
						&& !e.kineticSwordExCycloneSpawned
						&& e.effectElapsed >= 3) {
					net.minecraft.client.MinecraftClient client =
							net.minecraft.client.MinecraftClient.getInstance();
					net.minecraft.entity.Entity entity = client.world == null
							? null : client.world.getEntityById(entityId);
					if (entity != null) {
						CycloneClientState.spawnFixed(entity,
								entity.getBoundingBox().getCenter(),
								"GS_ATK_6_EX");
					}
					e.kineticSwordExCycloneSpawned = true;
				}
				if (e.predictedRoll && ++e.predictedRollTicks > 4) {
					// 服务端迟迟没有回 ROLL（例如闪避冷却拒绝）：撤销预测，避免模型空滚。
					e.predictedRoll = false;
					if (e.state == TkGun.State.ROLL) {
						e.state = TkGun.State.IDLE;
						e.total = 0;
						e.elapsed = 0;
					}
				}
				if ((e.state == TkGun.State.MORTAR_READY
						|| e.state == TkGun.State.FOCUS_TO_MORTAR) && !e.active()) {
					e.state = TkGun.State.MORTAR_HOLD;
					e.total = TkGun.MORTAR_HOLD_TICKS;
					e.elapsed = 0;
				}
				if (e.state == TkGun.State.MORTAR_FIRE && !e.active()) {
					e.state = TkGun.State.MORTAR_HOLD;
					e.total = TkGun.MORTAR_HOLD_TICKS;
					e.elapsed = 0;
				}
				if (e.state == TkGun.State.FIRE && !e.active()) {
					// ⚠️ 必须在"刚刚过期"这一 tick 就把余韵挂上：晚一 tick 的话，
					//    那一帧 pick() 会掉进 idle 兜底 → 后面 AIM_HOLD 的 CONTINUE 保住的就成了 idle
					//    （2026-10-13 实测过一次，日志里能看到打完紧跟一行 `rig -> idle`）。
					e.holdUntil = ticks + FIRE_HOLD_GRACE;
				}
			} else if (e.state == TkGun.State.FIRE) {
				e.state = TkGun.State.IDLE;
				e.total = 0;
				e.elapsed = 0;
			} else if (e.state == TkGun.State.MELEE) {
				// Server packets own the attack-to-recovery handoff. Keep the
				// authored final pose until that packet arrives rather than
				// exposing idle_upper for one or more local ticks.
				if (e.meleeAwaitUntil == 0) {
					e.meleeAwaitUntil = ticks + 6;
					e.meleeGraceUntil = ticks + 6;
				}
				if (ticks >= e.meleeAwaitUntil) {
					e.state = TkGun.State.IDLE;
					e.total = 0;
					e.elapsed = 0;
					e.meleeAwaitUntil = 0;
				}
			} else if (e.state != TkGun.State.IDLE) {
				e.state = TkGun.State.IDLE;
				e.total = 0;
				e.elapsed = 0;
			}
		});
	}

	/** 刚打完一发的"余韵"里吗（这种时候要保持射击尾帧，不要掉回 idle）。 */
	public static boolean holdingShotFire(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e != null && ticks < e.holdUntil;
	}

	public static void forget(int entityId) {
		ENTRIES.remove(entityId);
	}

	public static void clearAll() {
		ENTRIES.clear();
		ticks = 0;
	}

	/**
	 * 切枪时清掉动作/镜头瞬时状态，但保留弹匣、弹药种类和热量。
	 * 重新持枪时服务端会再广播一次权威值。
	 */
	public static void onGunReleased(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return;
		}
		e.resetTransient();
	}

	/** 状态 -> 要播的动画名（null = 这一帧交给别的 mod 的层 / 别的逻辑）。 */
	public static String animationName(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null || !e.active()) {
			return null;
		}
		if (e.airborneIdle) {
			net.minecraft.entity.Entity entity = net.minecraft.client.MinecraftClient
					.getInstance().world == null ? null
					: net.minecraft.client.MinecraftClient.getInstance()
							.world.getEntityById(entityId);
			return entity != null && entity.getVelocity().y <= 0.01D
					? "fall" : "idle";
		}
		switch (e.state) {
			case MORTAR_READY:
				return "Mortar_ready";
			case FOCUS_TO_MORTAR:
				return "Focus_to_Mortar";
			case MORTAR_TO_FOCUS:
				return "Mortar_to_Focus";
			case MORTAR_HOLD:
				return "Mortar_hold";
			case MORTAR_FIRE:
				return "Mortar_fire";
			case MORTAR_OVER:
				return "Mortar_over";
			case SKILL_JUMP:
				return skillJumpAnimation(entityId);
			case FALL_ATTACK:
				return e.fallAttackTailPose
						? "fall_attack" : "fall";
			case FALL_ATTACK_RECOVERY:
				return "fall_attack_over_to_idle";
			case IDLE:
				return "idle";                       // 待机（作者新做的 idle）
			case AIM:
				return "Focus_ready";                // 架枪（倍速按状态分三档，见 speedFor）
			case AIM_FAST:
			case AIM_SLIDE:
				return "sliding_fast_ready";
			case AIM_ROLL:
				return e.shotIndex == TkGun.AIM_ROLL_SETTLE_SHOT_INDEX
						? "rolling_fast_ready_settle" : "rolling_fast_ready";
			case AIM_HOLD:
				// 打完保持：客户端其实用 CONTINUE 什么都不换（就停在射击动画尾帧），
				// 这里返回名字只是为了让日志/演示截图上的状态名好看、可读。
				return TkGun.shotAnimation(e.shotIndex, e.maxShotIndex);
			case FIRE:
				// 按"弹夹里第几发"分段（`Focus_shooting` / `2..7`）。仰角后缀由 BowgunRig.pick 按
				// "这一枪要打多高"补上（本地玩家看落点方向，别人看 entity pitch）。
				return TkGun.shotAnimation(e.shotIndex, e.maxShotIndex);
			case OVERHEAT:
				return "Overheat";
			case INSPECT:
				return "Focus_over_shooting";        // 过载连射那段（只在 /mechaniciancombat 调试里看到）
			case SLIDE:
				return "sliding";
			case SLIDE_READY:
				return "sliding_fast_ready";
			case SLIDE_TO_IDLE:
				return "sliding-idle";
			case SLIDE_TO_RUN:
				return "sliding-run";
			case EQUIP:
				return "equip";
			case OVER:
				return "Focus_over";                 // 进入强化：把炮抬到肩上（1 秒）
			case RELOAD:
				return "reload";                     // 新素材的真·换弹动画（1.125 秒）
			case ROLL:
				return CombatRollHook.isInstalled()
						? null : "roll";
			case ROLL_TO_IDLE:
				return "roll_to_idle";
			case ROLL_TO_RUN:
				return "focus-roll-run";
			case MELEE:
				if (e.meleeReturning) {
					return TkGun.meleeReturnAnimation(e.shotIndex);
				}
				if (e.meleeHoldOver) {
					return "ATK_EX-Strike";
				}
				return TkGun.meleeAnimation(e.shotIndex);
			default:
				return null;
		}
	}

	/**
	 * 动画倍速。**架枪三档**和 {@link TkGun#AIM_TICKS_NORMAL}/{@link TkGun#AIM_TICKS_FAST}/
	 * {@link TkGun#AIM_TICKS_SLIDE} 是同一套数。所有部署都使用 Focus_ready
	 * 的 1 秒时间轴，并按状态时长缩放。
	 */
	/**
	 * True when a player in melee SKILL_JUMP currently has the jump backpack
	 * thruster actively firing (synced via CombatBackpackStatusPayload PHASE_FLYING).
	 */
	public static boolean isMeleeJumpThrusterActive(int entityId) {
		Entry entry = ENTRIES.get(entityId);
		return entry != null
				&& entry.state == TkGun.State.SKILL_JUMP
				&& CombatBackpackClientState.launcherType(entityId)
						== com.tk.gun.item.BackpackUpgradeData.LauncherType.JUMP_THRUSTER
				&& CombatBackpackClientState.statusPhase(entityId)
						== com.tk.gun.net.CombatBackpackStatusPayload.PHASE_FLYING;
	}

	/**
	 * Hysteresis-stabilized airborne descent detector for melee jumps:
	 * enters descent only once {@code vy < -0.06} and stays in descent until
	 * grounded or given a strong upward impulse ({@code vy > 0.18}), avoiding
	 * jump/fall flicker on stair edges and low ceilings.
	 */
	public static boolean meleeAirborneDescent(int entityId, double vy,
			boolean onGround) {
		Entry entry = ENTRIES.get(entityId);
		if (onGround) {
			if (entry != null) {
				entry.jumpEnteredFall = false;
			}
			return false;
		}
		if (entry == null) {
			return vy <= -0.06D;
		}
		if (!entry.jumpEnteredFall) {
			if (vy <= -0.06D) {
				entry.jumpEnteredFall = true;
			}
		} else if (vy >= 0.18D) {
			entry.jumpEnteredFall = false;
		}
		return entry.jumpEnteredFall;
	}

	/** The authored jump clip covers ascent; fall covers the descent. */
	public static String skillJumpAnimation(int entityId) {
		Entry entry = ENTRIES.get(entityId);
		if (isMeleeJumpThrusterActive(entityId)) {
			// Original Space-only jump thruster mode: boosted glide shows fall pose,
			// vertical ascent stays in jump pose.
			if (entry != null) {
				entry.jumpEnteredFall = entry.kineticSwordRunJump;
			}
			return entry.kineticSwordRunJump ? "fall" : "jump";
		}
		// During the first 2 ticks after SKILL_JUMP starts, the upward velocity
		// packet may still be in flight; never flash a falling pose on launch.
		if (entry != null && entry.state == TkGun.State.SKILL_JUMP
				&& entry.elapsed <= 2) {
			entry.jumpEnteredFall = false;
			return "jump";
		}
		net.minecraft.client.MinecraftClient client =
				net.minecraft.client.MinecraftClient.getInstance();
		if (client.world == null) {
			return "jump";
		}
		net.minecraft.entity.Entity entity = client.world.getEntityById(entityId);
		if (entity == null) {
			return "jump";
		}
		if (entity.isOnGround()) {
			if (entry != null) {
				entry.jumpEnteredFall = false;
			}
			return "jump";
		}
		double vy = entity.getVelocity().y;
		if (entity instanceof net.minecraft.entity.player.PlayerEntity player
				&& TkGun.holdingGun(player)
				&& TkGun.definition(player).id().equals(TkGun.id("abyssal_ancient_cannon"))) {
			// Silent Storm auto-chains into FALL_ATTACK at apex; avoid flashing a
			// 1-2 tick "fall" frame around vy==0 before the server packet arrives.
			if (entry != null) {
				if (!entry.jumpEnteredFall && vy <= -0.18D) {
					entry.jumpEnteredFall = true;
				} else if (entry.jumpEnteredFall && vy >= 0.18D) {
					entry.jumpEnteredFall = false;
				}
				return entry.jumpEnteredFall ? "fall" : "jump";
			}
			return vy > -0.18D ? "jump" : "fall";
		}
		return meleeAirborneDescent(entityId, vy, false) ? "fall" : "jump";
	}

	/**
	 * Kinetic Sword jump/fall selector:
	 * <ul>
	 *   <li>Boosted sprint jump ({@code runJump == true}): {@code GS_run_jump} -> {@code GS_run_fall}.</li>
	 *   <li>Unboosted jump/airborne ({@code runJump == false}): {@code jump} -> {@code GS_fall}.</li>
	 * </ul>
	 */
	public static String kineticSwordJumpAnimation(int entityId,
			boolean runJump) {
		String animation = skillJumpAnimation(entityId);
		if (!runJump) {
			return "fall".equals(animation) ? "GS_fall" : animation;
		}
		if ("jump".equals(animation)) {
			return "GS_run_jump";
		}
		return "fall".equals(animation) ? "GS_run_fall" : animation;
	}

	/** Thunder Hammer jump/fall selector using its authored jump/fall/GS_run_* clips. */
	public static String thunderHammerJumpAnimation(int entityId,
			boolean runJump) {
		String animation = skillJumpAnimation(entityId);
		if (!runJump) {
			return animation;
		}
		if ("jump".equals(animation)) {
			return "GS_run_jump";
		}
		return "fall".equals(animation) ? "GS_run_fall" : animation;
	}

	public static double speedFor(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return 1.0D;
		}
		if (!e.active()) {
			return 1.0D;
		}
		return switch (e.state) {
			// Normal deploy uses the authored 1 s Focus_ready timeline at the
			// original 0.833x pace. The quick clips are authored at 0.5 s.
			case AIM -> 20.0D / TkGun.AIM_TICKS_NORMAL;
			case AIM_FAST -> 1.0D;
			case AIM_SLIDE -> 1.0D;
			case AIM_ROLL -> 1.0D;
			case SLIDE -> TkGun.SLIDE_TICKS / (double) Math.max(
					TkGun.SLIDE_TICKS, e.total);
			case FALL_ATTACK -> e.fallAttackTailPose
					? TkGun.SKILL_FALL_LANDING_ANIM_SPEED : 1.0D;
			default -> 1.0D;
		};
	}

	/** 这位玩家现在在**专注（架枪）**里吗（镜像服务端的 focus 位）。 */
	public static boolean focused(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e != null && e.focus;
	}

	/**
	 * 这位玩家**正在过热**吗（镜像服务端的状态位）。
	 *
	 * <p>注意：这只是"过热动画正在播"那一段（`OVERHEAT` 状态）。**散热窗口**（动画播完、热量还没降下来）
	 * 客户端看不到，那一段由服务端权威拦（见 `TkGunServer` 的 F 键接收器）。
	 */
	public static boolean overheated(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e != null && e.state == TkGun.State.OVERHEAT;
	}

	/** 这位玩家现在在**翻滚后的加速冲刺窗口**里吗（服务端广播的 `dashing` 位；禁止右键瞄准）。 */
	public static boolean dashing(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e != null && (e.armorDodgeActive || e.kineticSwordBoost
				|| e.dashing && ticks < e.dashUntil);
	}

	/** True while the post-dodge sprint is condition-driven (melee or full-suit non-gun) rather than countdown-based. */
	public static boolean isConditionDrivenDash(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e != null && (e.armorDodgeActive || e.kineticSwordBoost);
	}

	/** Sub-tick remaining duration of a timed post-dodge sprint window (0 when inactive or condition-driven). */
	public static float timedDashRemainingTicks(int entityId, float tickDelta) {
		Entry e = ENTRIES.get(entityId);
		if (e == null || !e.dashing || e.dashUntil <= ticks) {
			return 0.0F;
		}
		float clampedDelta = net.minecraft.util.math.MathHelper.clamp(
				tickDelta, 0.0F, 1.0F);
		return Math.max(0.0F, (e.dashUntil - ticks) - clampedDelta);
	}

	/** Baseline total ticks of the current timed post-dodge sprint window. */
	public static int timedDashMaxTicks(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e == null ? 0 : e.dashMaxTicks;
	}

	public static boolean armorDodgeBoostActive(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e != null && e.armorDodgeActive;
	}

	/** Immediately ends local armor-dodge boost on toggle-off before server RTT. */
	public static void clearLocalArmorDodge(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return;
		}
		e.armorDodgeActive = false;
		e.dashing = false;
		e.dashUntil = 0;
		e.dashMaxTicks = 0;
		e.localArmorDodgeCancelUntil = ticks + 4;
	}

	/** Immediately ends local melee-dodge boost on toggle-off before server RTT. */
	public static void clearLocalMeleeDodge(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return;
		}
		e.kineticSwordBoost = false;
		e.dashing = false;
		e.dashUntil = 0;
		e.dashMaxTicks = 0;
		e.localMeleeDodgeCancelUntil = ticks + 4;
	}

	/** True while the same dodge key should toggle off a melee dodge reward. */
	public static boolean meleeDodgeBoostActive(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e != null && e.kineticSwordBoost;
	}

	/** Full-suit armor dodge is unavailable during its reward or follow-up cooldown. */
	public static boolean armorDodgeLocked(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return false;
		}
		return e.armorDodgeActive || ticks < e.nativeRollReadyAt;
	}

	public static boolean meleeGraceActive(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e != null && e.state == TkGun.State.IDLE && ticks < e.meleeGraceUntil
				&& e.lastMeleeAnimation != null && !e.lastMeleeAnimation.isBlank()
				&& !e.lastMeleeAnimation.endsWith("_to_idle")
				&& !e.lastMeleeAnimation.endsWith("_to_idle_upper")
				&& !"ATK_SP".equals(e.lastMeleeAnimation)
				&& !"ATK_SP_chain".equals(e.lastMeleeAnimation)
				&& !e.lastMeleeAnimation.endsWith("_to_run");
	}

	/** 这位玩家现在是否处于翻滚 / 滑铲及其结束后的右键瞄准锁里。 */
	public static boolean aimLocked(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return false;
		}
		return dashing(entityId) || ticks < e.heatLockUntil || e.heat >= TkGun.HEAT_MAX
				|| GunStateMachine.blocksAimInput(e.state)
				|| (e.state == TkGun.State.EQUIP && e.active()
						&& e.elapsed < TkGun.EQUIP_FIRE_LOCK_TICKS)
				|| ticks < e.aimLockUntil;
	}

	/**
	 * **"算在专注里"**：focus 位为真，**或者**状态本身就是专注那几个
	 * （`AIM`/`AIM_FAST`/`AIM_SLIDE`/`AIM_HOLD`）。
	 */
	public static boolean focusish(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return false;
		}
		return e.focus || TkGun.State.isAiming(e.state);
	}

	/** Starts a short client-side pre-lock on the Z-press tick until the server confirms AIM. */
	public static void beginLocalFocus(int entityId) {
		Entry e = ENTRIES.computeIfAbsent(entityId, k -> new Entry());
		e.localFocusPendingUntil = ticks + 4;
	}

	/**
	 * True whenever focus movement locking should suppress client input:
	 * authoritative focus state OR the 0-tick local pre-lock right after pressing Z.
	 */
	public static boolean focusMovementLocked(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null || e.predictedRoll) {
			return false;
		}
		return e.focus || TkGun.State.isAiming(e.state)
				|| (e.active() && e.state == TkGun.State.OVER)
				|| ticks < e.localFocusPendingUntil;
	}

	/**
	 * 专注的 HUD 文案（没在专注里 = null）。
	 *
	 * <p>专注**没有倒计时**（2026-10-15 起它不是"持续 30 秒的强化"，而是"架着枪一直保持"），
	 * 所以这里只给两个字。
	 */
	public static String focusText(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null || !e.focus) {
			return null;
		}
		// 原文"专注"：文案集中在 TkGunTexts；空串 = 那一行不画（2026-10-17 用户要求先清空所有状态提示）
		String label = com.tk.gun.TkGunTexts.HUD_FOCUS;
		return label.isEmpty() ? null : label;
	}

	/** 该状态当前应该取动画的第几帧（0 基）。 */
	public static int frameFor(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return 0;
		}
		if (e.state == TkGun.State.ROLL) {
			// combat_roll 把 13 帧的动画压到 ROLL_DURATION 帧播，这里按同样比例换算
			return Math.min(13, (int) Math.round(e.elapsed * 13.0 / CombatRollHook.ROLL_DURATION));
		}
		return e.elapsed;
	}

	/** Effect-only melee clock. */
	public static int effectElapsed(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e == null ? 0 : e.effectElapsed;
	}

	public static boolean rolling(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e != null && e.active() && e.state == TkGun.State.ROLL;
	}

	public static boolean slideMovementLocked(int entityId) {
		Entry entry = ENTRIES.get(entityId);
		return entry != null && (entry.state == TkGun.State.SLIDE
				|| entry.state == TkGun.State.SLIDE_READY
				|| ticks < entry.localSlidePendingUntil);
	}

	/** Combat Roll may not start a second physical dash while the gun sequence owns dodge input. */
	public static boolean combatRollSuppressed(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return false;
		}
		if (ticks < e.localDodgeLockUntil || e.kineticSwordBoost) {
			return true;
		}
		return GunStateMachine.blocksDodge(e.state, dashMeleeRecovery(e), e.elapsed);
	}

	/** Dash attack is rollable after its authored recovery has ended. */
	private static boolean dashMeleeRecovery(Entry e) {
		return e != null && e.state == TkGun.State.MELEE
				&& e.meleeReturning && e.dashMeleeReturn;
	}

	/** 弹夹里还剩几发（HUD 用；没数据时当满弹夹）。 */
	public static int roundsLeft(int entityId) {
		Entry e = ENTRIES.get(entityId);
		int capacity = capacity(entityId);
		return Math.max(0, capacity - (e == null ? 0 : e.mag));
	}

	/** 当前弹匣容量：专注 10 / 非专注 6。 */
	public static int capacity(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return TkGun.MAG_CAPACITY_HIP;
		}
		return e.focus ? e.focusMagazineCapacity : e.hipMagazineCapacity;
	}

	/** Current server-side heat as a 0..100 percentage for the HUD. */
	public static int heatPercent(int entityId) {
		Entry e = ENTRIES.get(entityId);
		if (e == null) {
			return 0;
		}
		return Math.max(0, Math.min(100, Math.round(e.heat)));
	}

	/** Registry id of the ammo currently loaded into a hip-fire magazine. */
	public static String magAmmo(int entityId) {
		Entry e = ENTRIES.get(entityId);
		return e == null ? "" : e.magAmmo;
	}

	/** 服务端广播的主动装填状态。 */
	public static boolean reloading(int entityId) {
		Entry e = ENTRIES.get(entityId);
		// 同时检查状态存活，旧状态到期后 HUD 不会残留“装填”。
		return e != null && e.reloading && e.active();
	}

	private GunClientState() {
	}
}
