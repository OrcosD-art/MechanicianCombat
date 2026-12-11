package com.tk.gun;

import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/**
 * 破垒重炮的服务端权威状态规则。
 *
 * <p>状态集合以 {@link TkGun.State} 为准。主要分组：
 * <ul>
 *   <li>{@code IDLE} / {@code AIM*}：待机、行走、右键瞄准及保持；移动表现由客户端根据输入选择。</li>
 *   <li>专注：按 Z 切换 {@code deployed}，进入 {@code AIM*}，按住左键自动射击；专注期间移动、跳跃和
 *       除射击/翻滚外的按键输入被屏蔽。</li>
 *   <li>{@code FIRE} / {@code RELOAD}：射击队列和主动装填；腰射与专注分别使用 6 / 10 发容量。</li>
 *   <li>{@code ROLL} / {@code SLIDE}：翻滚、滑铲及其过渡状态；动作期间禁止开火。</li>
 *   <li>{@code OVERHEAT}：专注弹匣最后一发后进入，禁止开火、移动、跳跃和装填，可被翻滚打断。</li>
 *   <li>{@code OVER}：退出专注的 Focus_over 过门，结束后回到 {@code IDLE}。</li>
 * </ul>
 *
 * <p>{@code RUN} 仍在枚举中，但当前服务端不主动广播；站立、行走和奔跑由客户端动画层按移动输入区分。
 * 客户端只镜像服务端状态，真正的状态转移发生在服务端。
 */
public final class GunStateMachine {
	/** 翻滚之后的"加速冲刺"持续 tick（用户 2026-10-16："持续个 3 秒呗…相当于获得一个加速爆发冲刺"）。 */
	public static final int DASH_TICKS = 60;
	/** Veritas keeps its dash reward 30% longer than other guns. */
	public static final double VERITAS_DASH_DURATION_MULTIPLIER = 1.30D;
	/** A completed slide adds this much speed-only buff after the current dash ends. */
	public static final int SLIDE_SPEED_BOOST_EXTENSION_TICKS = 40;
	/**
	 * 冲刺时的移速加成（乘算：**+50% 总移速**）。
	 *
	 * <p>2026-10-17 用户："将翻滚后的速度加成提升至 50%"（原来是 +30%）。
	 */
	public static final double DASH_SPEED_BONUS = 0.50D;
	/** 两次闪避（翻滚/滑铲）间隔小于这个 tick = **连锁** → 之后闪避键失效。 */
	public static final int DODGE_CHAIN_WINDOW = 40;
	/**
	 * **"水平速度大到像在翻滚"的阈值**（格/tick）。
	 *
	 * <p>⚠️ 2026-10-17（用户把冲刺加成提到 +50%）：疾跑 0.28 × 1.5 ≈ **0.42** —— 再用老的 0.35
	 * 当阈值，"加了速的疾跑"会被当成翻滚（过热里一跑就被判成翻滚打断动画、`tickImmovable` 也不压速度了）。
	 * 取 0.55：比冲刺疾跑高一截，又低于我们自己补的那次翻滚冲刺（{@link TkGun#ROLL_DASH_SPEED} = 0.75）。
	 */
	public static final double ROLL_DETECT_SPEED = 0.55D;
	/** 连锁之后闪避键失效的 tick。 */
	public static final int DODGE_LOCK_TICKS = 60;
	/** 冲刺加速用的属性修饰符 id（同一份，反复加/删）。 */
	private static final Identifier DASH_MODIFIER = TkGun.id("roll_dash");
	/** 闪避/冲刺期间免击退属性修饰符 id。 */
	private static final Identifier DODGE_DASH_KB_RESIST_MODIFIER =
			TkGun.id("dodge_dash_knockback_resistance");
	private static final Identifier DODGE_DASH_EXPLOSION_KB_RESIST_MODIFIER =
			TkGun.id("dodge_dash_explosion_knockback_resistance");
	/** "散热期间跳不起来"用的属性修饰符 id（同一份，反复加/删）。 */
	private static final Identifier NO_JUMP_MODIFIER = TkGun.id("overheat_no_jump");
	private static final Identifier GUN_STEP_MODIFIER = TkGun.id("gun_step_height");

	// ---------------------------------------------------------------- 状态表（统一收口到 TkGun.State 语义谓词）

	/**
	 * 这个状态里**能不能扣扳机**。
	 * 翻滚/滑铲、过热、装填、近战和技能动作期间均不允许开火。
	 */
	public static boolean canFire(TkGun.State state) {
		return state != null && !state.blocksFire();
	}

	/** 这个状态里能不能主动装填（不考虑过热/正在装填窗口）。 */
	public static boolean canReload(TkGun.State state) {
		return state != null && !state.blocksReload();
	}

	/** 这个状态本身是否锁定右键瞄准输入（不含时间锁 aimLockUntil/dashUntil/overheatUntil）。 */
	public static boolean blocksAimInput(TkGun.State state) {
		return state != null && state.blocksAimInput();
	}

	/** 这个状态是否阻止进入专注模式。 */
	public static boolean blocksFocus(TkGun.State state) {
		return state != null && (state == TkGun.State.MELEE || state.isSkillAirborne());
	}

	/**
	 * 统一的闪避（Alt）动作状态门槛，服务端与客户端共用同一规则：
	 * <ul>
	 *   <li>{@code AIM*} 过门 / 翻滚 / 滑铲 / 空中技能：一律不允许；</li>
	 *   <li>{@code MELEE}：仅允许冲刺攻击收势阶段打断。</li>
	 * </ul>
	 */
	public static boolean blocksDodge(TkGun.State state, boolean dashMeleeRecovery,
									  long elapsedTicks) {
		if (state == null) {
			return false;
		}
		if (state.blocksDodgeUnconditionally()) {
			return true;
		}
		return state == TkGun.State.MELEE && !dashMeleeRecovery;
	}

	/**
	 * Authoritative server-side movement lock check covering overheat, stationary
	 * focus stances (excluding AIM_SLIDE forward glide), and mortar stances.
	 */
	public static boolean movementLocked(TkGun.State state) {
		return state == TkGun.State.OVERHEAT
				|| TkGun.State.isAiming(state)
				|| state.isMortar();
	}

	public static boolean movementLocked(TkGunServer.PState st, long now) {
		if (st == null) {
			return false;
		}
		if (st.state == TkGun.State.OVERHEAT || st.state.isMortar()) {
			return true;
		}
		if (st.state == TkGun.State.AIM_SLIDE && now < st.slideFastFocusUntil) {
			// Preserve authored slide-to-focus forward glide inertia.
			return false;
		}
		if (st.state.isRolling() || st.state.isSliding()) {
			return false;
		}
		return st.deployed || TkGun.State.isAiming(st.state);
	}

	/** Only the ATK_3 active swing owns the player. Hold and hold-over stages allow movement. */
	public static void tickAtk3MovementLock(ServerPlayerEntity player, TkGunServer.PState st) {
		if (st.state != TkGun.State.MELEE || st.meleeCombo != 3
				|| st.meleeDashAttack || st.meleeReturning
				|| st.meleeAtk3MainEnded || st.meleeHoldOver
				|| st.meleeInputHeld) {
			return;
		}
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		Vec3d velocity = player.getVelocity();
		if (Math.abs(velocity.x) > 1.0E-7D || Math.abs(velocity.z) > 1.0E-7D) {
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
		}
	}

	// 缓慢效果只绑定退出专注和过热；专注期间的移动输入由 FocusMovementLockMixin 清零。

	/** 闪避键现在是不是被锁了（连锁闪避之后的冷却）。 */
	public static boolean dodgeLocked(TkGunServer.PState st, long now) {
		return now < st.dodgeLockUntil;
	}

	// ---------------------------------------------------------------- 每 tick 的规则落实

	/**
	 * Server-side authoritative movement damping for Overheat, Focus, and Mortar.
	 * Brakes low-speed horizontal movement without modifying GENERIC_MOVEMENT_SPEED
	 * (keeping vanilla FOV stable and Combat Roll's speed predicate unblocked),
	 * while leaving AIM_SLIDE inertia, Combat Roll dashes, and vertical gravity intact.
	 */
	public static void tickImmovable(ServerPlayerEntity player, TkGunServer.PState st, long now) {
		if (!movementLocked(st, now)) {
			return;
		}
		// 冲刺加成还在（`dashUntil` 未到）或水平速度达到翻滚检测阈值时，不压速度以免掐掉翻滚打断。
		if (now < st.dashUntil
				|| player.getVelocity().horizontalLength() > ROLL_DETECT_SPEED) {
			return;
		}
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		Vec3d v = player.getVelocity();
		Vec3d flat = new Vec3d(v.x, 0.0D, v.z);
		double len = flat.length();
		if (len > 0.02D) {
			Vec3d damped = flat.multiply(0.12D);
			player.setVelocity(damped.x, v.y, damped.z);
			player.velocityModified = true;
		} else if (len > 1.0E-4D && player.isOnGround()) {
			player.setVelocity(0.0D, v.y, 0.0D);
			player.velocityModified = true;
		}
	}

	/** Idempotent temporary attribute modifier helper; prevents duplicate-modifier crashes. */
	public static void syncTemporaryModifier(EntityAttributeInstance attr, Identifier id,
											 double value,
											 EntityAttributeModifier.Operation op,
											 boolean want) {
		if (attr == null) {
			return;
		}
		boolean has = attr.getModifier(id) != null;
		if (want && !has) {
			attr.addTemporaryModifier(new EntityAttributeModifier(id, value, op));
		} else if (!want && has) {
			attr.removeModifier(id);
		}
	}

	/** 是否处于闪避动作或闪避后的冲刺加速窗口内（免疫击退）。 */
	public static boolean isDodgeOrDashKnockbackImmune(TkGunServer.PState st, long now) {
		if (st == null) {
			return false;
		}
		return st.state.isDodgeMotion()
				|| st.state == TkGun.State.AIM_SLIDE
				|| st.state == TkGun.State.AIM_ROLL
				|| now < st.dashUntil
				|| now < st.speedBoostUntil
				|| now < st.armorDodgeBoostUntil
				|| st.kineticSwordDodgeBoost;
	}

	/** 翻滚后的"加速冲刺"：`dashUntil` 之前给移速加成，过了就摘掉；闪避冲刺期间同步免疫击退。 */
	public static boolean tickDash(PlayerEntity player, TkGunServer.PState st, long now) {
		// dashUntil still owns dodge timing. speedBoostUntil only extends the
		// movement modifier after a completed slide and must not revive roll,
		// aim-lock, fast-focus, or dodge-window semantics.
		boolean want = now < st.dashUntil || now < st.speedBoostUntil
				|| now < st.armorDodgeBoostUntil || st.kineticSwordDodgeBoost;
		// Broadcast only the authoritative dodge window. Keeping dashSyncActive
		// tied to speedBoostUntil would make clients retain aim locks after the
		// actual dash expired.
		boolean dashActive = now < st.dashUntil
				|| now < st.armorDodgeBoostUntil || st.kineticSwordDodgeBoost;
		boolean knockbackImmune = isDodgeOrDashKnockbackImmune(st, now);
		boolean syncChanged = dashActive != st.dashSyncActive;
		st.dashSyncActive = dashActive;
		syncTemporaryModifier(
				player.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED),
				DASH_MODIFIER, DASH_SPEED_BONUS,
				EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, want);
		syncTemporaryModifier(
				player.getAttributeInstance(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE),
				DODGE_DASH_KB_RESIST_MODIFIER, 1.0D,
				EntityAttributeModifier.Operation.ADD_VALUE, knockbackImmune);
		syncTemporaryModifier(
				player.getAttributeInstance(EntityAttributes.GENERIC_EXPLOSION_KNOCKBACK_RESISTANCE),
				DODGE_DASH_EXPLOSION_KB_RESIST_MODIFIER, 1.0D,
				EntityAttributeModifier.Operation.ADD_VALUE, knockbackImmune);
		return syncChanged;
	}

	public static int dashTicksFor(ServerPlayerEntity player) {
		return TkGunServer.isVeritasMainHand(player)
				? (int) Math.round(DASH_TICKS * VERITAS_DASH_DURATION_MULTIPLIER)
				: DASH_TICKS;
	}

	/** Applies the one-time two-second speed extension for a completed slide. */
	public static void extendSpeedBoostAfterSlide(ServerPlayerEntity player,
												 TkGunServer.PState st, long now) {
		if (st.slideBoostApplied) {
			return;
		}
		st.slideBoostApplied = true;
		long currentEnd = Math.max(now, Math.max(st.dashUntil, st.speedBoostUntil));
		st.speedBoostUntil = currentEnd + SLIDE_SPEED_BOOST_EXTENSION_TICKS;
		TkGun.LOGGER.info("[mechaniciancombat] 滑铲完成 -> 加速效果延长 {} tick（仅移速，原截止 {}）玩家={}",
				SLIDE_SPEED_BOOST_EXTENSION_TICKS, currentEnd, player.getName().getString());
	}

	/** 下线/收回枪时清干净（不然加速与免击退会留在身上）。 */
	public static void clearDash(PlayerEntity player) {
		syncTemporaryModifier(
				player.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED),
				DASH_MODIFIER, DASH_SPEED_BONUS,
				EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, false);
		syncTemporaryModifier(
				player.getAttributeInstance(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE),
				DODGE_DASH_KB_RESIST_MODIFIER, 1.0D,
				EntityAttributeModifier.Operation.ADD_VALUE, false);
		syncTemporaryModifier(
				player.getAttributeInstance(EntityAttributes.GENERIC_EXPLOSION_KNOCKBACK_RESISTANCE),
				DODGE_DASH_EXPLOSION_KB_RESIST_MODIFIER, 1.0D,
				EntityAttributeModifier.Operation.ADD_VALUE, false);
	}

	/**
	 * **持武器期间屏蔽原版跳跃**（空格路由至武器技能或自定义战斗跳跃）。
	 *
	 * <p>做法：将 {@code GENERIC_JUMP_STRENGTH} 通过 {@code ADD_MULTIPLIED_TOTAL -1.0} 归零，
	 * 客户端预测同步生效，无橡皮筋回拉。离线或死亡时由 {@link #clearNoJump} / {@link #clearAllModifiers} 清理。
	 */
	public static void tickNoJump(ServerPlayerEntity player, TkGunServer.PState st, long now) {
		syncTemporaryModifier(
				player.getAttributeInstance(EntityAttributes.GENERIC_JUMP_STRENGTH),
				NO_JUMP_MODIFIER, -1.0D,
				EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
				TkGun.holdingGun(player));
	}

	/** 下线/死亡时清掉“屏蔽跳跃”修饰符。 */
	public static void clearNoJump(PlayerEntity player) {
		syncTemporaryModifier(
				player.getAttributeInstance(EntityAttributes.GENERIC_JUMP_STRENGTH),
				NO_JUMP_MODIFIER, -1.0D,
				EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, false);
	}

	/** While carrying the gun and moving, raise step height from 0.6 to 1.0 block. */
	public static void tickGunStepHeight(ServerPlayerEntity player) {
		syncTemporaryModifier(
				player.getAttributeInstance(EntityAttributes.GENERIC_STEP_HEIGHT),
				GUN_STEP_MODIFIER, 0.5D,
				EntityAttributeModifier.Operation.ADD_VALUE,
				TkGun.holdingGun(player));
	}

	/** 下线/死亡时清掉持枪跨步修饰符。 */
	public static void clearGunStepHeight(PlayerEntity player) {
		syncTemporaryModifier(
				player.getAttributeInstance(EntityAttributes.GENERIC_STEP_HEIGHT),
				GUN_STEP_MODIFIER, 0.5D,
				EntityAttributeModifier.Operation.ADD_VALUE, false);
	}

	/** 一次性清除所有由状态机管理的属性修饰符（断线/死亡清理用）。 */
	public static void clearAllModifiers(PlayerEntity player) {
		clearDash(player);
		clearNoJump(player);
		clearGunStepHeight(player);
	}

	/**
	 * 一次闪避（翻滚或滑铲）**开始**时的公共处理：
	 * <ol>
	 *   <li>**连锁检测**：距上次闪避 ≤ {@link #DODGE_CHAIN_WINDOW} → 这次算连锁 → 之后
	 *       {@link #DODGE_LOCK_TICKS} tick 内闪避键失效（用户文本里的"闪避按键输入无效 __ 秒"）；</li>
	 *   <li>给 3 秒**加速冲刺**（用户："每次翻滚之后获得一个加速爆发冲刺的强化，速度更快"）。</li>
	 * </ol>
	 *
	 * @return true = 这次闪避要**忽略**（还在失效期里）
	 */
	public static boolean onDodgeStarted(ServerPlayerEntity player, TkGunServer.PState st, long now,
									 boolean roll) {
		if (TkGun.isBasicCombatWeapon(player)) {
			if (st.kineticSwordDodgeBoost) {
				TkGun.LOGGER.info(
						"[mechaniciancombat] Melee dodge boost active -> dodge denied player={}",
						player.getName().getString());
				return true;
			}
			st.lastDodgeAt = now;
			st.lastDodgeKind = 0;
			st.dashUntil = 0L;
			st.speedBoostUntil = 0L;
			st.slideBoostApplied = false;
			st.dodgeLockUntil = 0L;
			st.dodgeBlockUntil = 0L;
			st.fallbackRollReadyAt = 0L;
			if (st.rollRequestBackward) {
				st.kineticSwordDodgeBoost = false;
				st.conditionDodgeWeapon = "";
				st.meleeDodgeIdleSince = 0L;
				clearDash(player);
				player.setSprinting(false);
				TkGun.LOGGER.info(
						"[mechaniciancombat] Melee backward dodge -> displacement only, no sprint boost player={}",
						player.getName().getString());
				return false;
			}
			st.kineticSwordDodgeBoost = true;
			st.meleeDodgeIdleSince = 0L;
			st.conditionDodgeWeapon =
					TkGun.definition(player).id().toString();
			TkGun.LOGGER.info(
					"[mechaniciancombat] Melee dodge -> movement-bound +{}% speed player={}",
					(int) (DASH_SPEED_BONUS * 100),
					player.getName().getString());
			return false;
		}
		// ⚠️ 同一次翻滚会**两次**走到这里：combat_roll 的事件 + 我们"翻滚键包"那条路（2026-10-25 补的）。
		//    不加这道闸，第二次会被判成"连锁闪避"→ 反而给玩家套上 3 秒闪避锁（自己坑自己）。
		if (st.lastDodgeAt == now) {
			return false;                  // 这一 tick 已经结算过了：不算连锁，也不用重复给冲刺
		}
		if (dodgeLocked(st, now)) {
			TkGunTexts.say(player, String.format(TkGunTexts.DODGE_LOCKED, DODGE_LOCK_TICKS / 20), true);
			return true;
		}
		boolean chained = st.lastDodgeAt > 0 && now - st.lastDodgeAt <= DODGE_CHAIN_WINDOW;
		st.lastDodgeAt = now;
		st.speedBoostUntil = 0;
		st.slideBoostApplied = false;
		// **翻滚 / 滑铲交替循环**：1 = 刚翻滚（下次 Alt 走滑铲），2 = 刚滑铲（下次重新翻滚）。
		st.lastDodgeKind = roll ? 1 : 2;
		int dashTicks = dashTicksFor(player);
		st.dashUntil = now + dashTicks;
		if (chained) {
			st.dodgeLockUntil = now + DODGE_LOCK_TICKS;
			TkGun.LOGGER.info("[mechaniciancombat] 连锁闪避 -> 闪避键失效 {} tick 玩家={}", DODGE_LOCK_TICKS,
					player.getName().getString());
		}
		TkGun.LOGGER.info("[mechaniciancombat] 闪避（{}）-> 加速冲刺 {} tick（+{}% 移速）玩家={}",
				chained ? "连锁" : "单次", dashTicks,
				(int) (DASH_SPEED_BONUS * 100), player.getName().getString());
		return false;
	}

	private GunStateMachine() {
	}
}
