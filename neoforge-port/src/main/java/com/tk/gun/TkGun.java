package com.tk.gun;

import com.tk.gun.api.FortressDestroyerGun;
import com.tk.gun.api.GunDefinition;
import com.tk.gun.api.GunRegistry;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** 常量、状态机状态、音效/资源 id —— 服务端与客户端共用。 */
public final class TkGun {
	public static final String MOD_ID = "mechaniciancombat";
	/**
	 * **构建标记**：每次交给你测试的 jar 都换一个。
	 *
	 * <p>为什么要它：进服日志里打出来，"是不是还在跑旧 jar / 客户端服务端是不是同一份"一眼就知道
	 * （2026-10-17 排查时吃过一次亏：所有版本的启动日志长得一模一样）。
	 */
	public static final String BUILD = "r1736-2026-12-31";
	/** Shared gain for backpack animation and target-mark feedback sounds. */
	public static final float BACKPACK_SOUND_VOLUME = 0.5F;
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	/**
	 * 动作状态。全部由服务端权威广播（客户端只做镜像），动画名见
	 * {@link com.tk.gun.client.GunClientState#animationName(int)} / {@code BowgunRig.pick()}。
	 *
	 * <p>待机、过热、专注射击、翻滚和滑铲均使用独立动画状态。
	 */
	public enum State {
		IDLE(0),        // 待机 / 移动表现由客户端决定
		AIM(1),         // 普通举枪        = Focus_ready
		RUN(2),         // 当前服务端不主动广播
		FIRE(3),        // 射击            = 前 3 发 extra，中段 Focus_shooting，末尾 6/7
		OVERHEAT(4),    // 过热            = Overheat
		INSPECT(5),     // 仅调试命令使用的检视动画
		SLIDE(6),       // 滑铲            = sliding
		ROLL(7),        // 翻滚            = roll（资源包里 combat_roll 那段也换成了这套素材）
		SLIDE_READY(8), // 滑铲收势        = sliding_ready，结束后回 IDLE/重新举枪
		AIM_FAST(9),    // 快速部署 = sliding_fast_ready
		AIM_SLIDE(10),  // 滑铲快速部署 = sliding_fast_ready
		/** 打完一枪且仍处于专注时，保持该射击动画的尾帧，不重播举枪动画。 */
		AIM_HOLD(11),
		/** 退出专注时播放 Focus_over，结束后回到 IDLE。 */
		OVER(12),
		/**
		 * **装填**：作者这次新给了真·换弹动画 `reload`（1.125 秒，`change3` 弹夹滑回去 + `case` 转轮），
		 * 所以不再拿 `Focus_ready` 顶（老素材没有换弹动画时的权宜之计）。
		 */
		RELOAD(13),
		/**
		 * **翻滚后的快速蹲射过门**：使用 rolling_fast_ready。
		 */
		AIM_ROLL(14),
		/** 翻滚结束、玩家没有继续移动：播作者的 `roll_to_idle` 过渡，再回 IDLE。 */
		ROLL_TO_IDLE(15),
		MELEE(16),
		/** Silent Storm accelerated jump; jump/fall animation follows vertical velocity. */
		SKILL_JUMP(17),
		/** Fortress Destroyer Gun mortar mode deploy (0.625 s). */
		MORTAR_READY(18),
		/** Fortress Destroyer Gun mortar stance awaiting single-shot fire or exit. */
		MORTAR_HOLD(19),
		/** Fortress Destroyer Gun mortar firing clip (0.375 s). */
		MORTAR_FIRE(20),
		/** Fortress Destroyer Gun mortar exit recovery (0.5 s). */
		MORTAR_OVER(21),
		/** Silent Storm's queued dive attack after the jump apex. */
		FALL_ATTACK(22),
		/** Authored fall_attack_over_to_idle recovery with movement locked. */
		FALL_ATTACK_RECOVERY(23),
		/** Focus-state roll resolved into movement: play the authored focus-roll-run clip. */
		ROLL_TO_RUN(24),
		/** Fortress Destroyer in-place kneel morph from Focus_hold to Mortar_hold (0.5 s). */
		FOCUS_TO_MORTAR(25),
		/** Fortress Destroyer in-place kneel morph from Mortar_hold to Focus_hold (0.5 s). */
		MORTAR_TO_FOCUS(26),
		/** 滑铲自然结束、玩家停步：播 `sliding-idle` 起立过渡，再回 IDLE。 */
		SLIDE_TO_IDLE(27),
		/** 滑铲自然结束、玩家保持移动：播 `sliding-run` 起立过渡，再进奔跑。 */
		SLIDE_TO_RUN(28),
		/** 切入重炮：播 `equip_upper` + `equip_lower`/移动下身（0.667 s，前 0.40 s 禁开火/瞄准/专注，全阶段可闪避打断）。 */
		EQUIP(29);

		private static final State[] BY_ID;

		static {
			int maxId = 0;
			for (State s : values()) {
				if (s.id > maxId) {
					maxId = s.id;
				}
			}
			BY_ID = new State[maxId + 1];
			for (State s : values()) {
				BY_ID[s.id] = s;
			}
		}

		public static boolean isAiming(State s) {
			return s != null && s.isAiming();
		}

		public boolean isAiming() {
			return this == AIM || this == AIM_FAST || this == AIM_ROLL
					|| this == AIM_SLIDE || this == AIM_HOLD
					|| this == MORTAR_TO_FOCUS;
		}

		/** Focus deployment transition animations (excludes AIM_HOLD). */
		public boolean isAimDeploy() {
			return this == AIM || this == AIM_FAST || this == AIM_ROLL
					|| this == AIM_SLIDE || this == MORTAR_TO_FOCUS;
		}

		public boolean isRolling() {
			return this == ROLL || this == ROLL_TO_IDLE || this == ROLL_TO_RUN;
		}

		public boolean isSliding() {
			return this == SLIDE || this == SLIDE_READY
					|| this == SLIDE_TO_IDLE || this == SLIDE_TO_RUN;
		}

		public boolean isDodgeMotion() {
			return isRolling() || isSliding();
		}

		public boolean isMortar() {
			return this == MORTAR_READY || this == MORTAR_HOLD
					|| this == MORTAR_FIRE || this == MORTAR_OVER
					|| this == FOCUS_TO_MORTAR;
		}

		/** Indefinite stance-hold states kept active until the server exits them. */
		public boolean isSustainedHold() {
			return this == AIM_HOLD || this == MORTAR_HOLD;
		}

		public boolean isFallAttack() {
			return this == FALL_ATTACK || this == FALL_ATTACK_RECOVERY;
		}

		public boolean isSkillAirborne() {
			return this == SKILL_JUMP || isFallAttack();
		}

		public boolean isInterruptibleByRoll() {
			return this == OVERHEAT || this == OVER;
		}

		/** Authored complete full-body clips that must not receive hip-aim upper overlays. */
		public boolean isFullBodyClip() {
			return isDodgeMotion() || isSkillAirborne() || isMortar()
					|| this == OVERHEAT || this == OVER || this == INSPECT;
		}

		public boolean blocksFire() {
			return isDodgeMotion() || isSkillAirborne()
					|| this == MORTAR_READY || this == FOCUS_TO_MORTAR
					|| this == MORTAR_FIRE || this == MORTAR_OVER
					|| this == OVERHEAT || this == RELOAD || this == OVER
					|| this == MELEE;
		}

		public boolean blocksReload() {
			return isDodgeMotion() || isSkillAirborne() || isMortar()
					|| this == MELEE;
		}

		/** States that lock right-click hip-aim input. */
		public boolean blocksAimInput() {
			return isDodgeMotion() || isSkillAirborne() || isMortar()
					|| this == OVERHEAT || this == OVER || this == INSPECT
					|| this == MELEE;
		}

		public boolean blocksDodgeUnconditionally() {
			return isAimDeploy() || isDodgeMotion() || isSkillAirborne()
					|| this == MORTAR_READY || this == FOCUS_TO_MORTAR
					|| this == MORTAR_FIRE || this == MORTAR_OVER;
		}

		public final byte id;

		State(int id) {
			this.id = (byte) id;
		}

		public static State byId(int id) {
			if (id >= 0 && id < BY_ID.length) {
				State found = BY_ID[id];
				if (found != null) {
					return found;
				}
			}
			return IDLE;
		}
	}

	// ---- 数值 ----
	/**
	 * 弹夹容量：破垒重炮 **10 发**（2026-10-18 用户调整）。
	 * 前 3 发使用 `Focus_shooting_extra`；第 4 发至倒数第 3 发按两段弹链阶段共用
	 * `Focus_shooting1` / `Focus_shooting4`，位移由渲染器按发数叠加。倒数第二发使用
	 * `Focus_shooting6`，最后一发使用 `Focus_shooting7` 把弹夹甩出。
	 */
	public static final int MAG_CAPACITY = 10;
	/** 蹲射（专注）弹匣容量。 */
	public static final int MAG_CAPACITY_FOCUS = 10;
	/** 非蹲射弹匣容量。 */
	public static final int MAG_CAPACITY_HIP = 6;
	/** 射击动画编号上限（前 3 发共用 extra，之后接 Focus_shooting/2..7）。 */
	public static final int SHOT_ANIM_MAX = 10;
	/**
	 * **出伤帧**：子弹真正打出去的时刻 = 开火动画里 `fire1` 的 scale 从 0 翻成 1 的那一针。
	 * 作者七段射击动画都标在 **0.0417s**（≈0.83 tick）→ 按键后 +1 tick 出膛。
	 * 重算：`python tools\muzzle_offset_new.py`（它会把出伤帧一起打出来）。
	 */
	public static final int ATTACK_FRAME_TICKS = 1;
	/** Default close-combat hit frame for ATK_EX-ready (0.50 s). */
	public static final int MELEE_HIT_TICK = 10;
	/** Updated ATK_1 damage marker at 0.25 s. */
	public static final int MELEE_ATK1_HIT_TICK =
			(int) Math.ceil(0.25D * 20.0D);
	/** Updated ATK_2 damage marker at 0.4583 s. */
	public static final int MELEE_ATK2_HIT_TICK =
			(int) Math.ceil(0.45833D * 20.0D);
	/** Updated ATK_3 damage marker at 0.5417 s. */
	public static final int MELEE_ATK3_HIT_TICK =
			(int) Math.ceil(0.54167D * 20.0D);
	/** Authored ATK_run-1 follow-up from dash attack is 0.5 s (damage at 0.125 s). */
	public static final int MELEE_ATK_RUN_1_TICKS =
			(int) Math.ceil(0.5D * 20.0D) + 1;
	public static final int MELEE_ATK_RUN_1_HIT_TICK =
			(int) Math.ceil(0.125D * 20.0D);
	/** Updated ATK_1 clip is 0.75 s; one extra tick renders its final key. */
	public static final int MELEE_ATK1_TICKS =
			(int) Math.ceil(0.75D * 20.0D) + 1;
	/** Updated ATK_2 clip is 0.75 s; one extra tick renders its final key. */
	public static final int MELEE_ATK2_TICKS =
			(int) Math.ceil(0.75D * 20.0D) + 1;
	/** Updated ATK_3 light finisher clip is 1.0 s; one extra tick renders its final key. */
	public static final int MELEE_ATK3_TICKS =
			(int) Math.ceil(1.0D * 20.0D) + 1;
	/** Authored ATK_3-2 loop clip is 0.875 s (damage at 0.4583 s). */
	public static final int MELEE_ATK3_2_TICKS =
			(int) Math.ceil(0.875D * 20.0D) + 1;
	public static final int MELEE_ATK3_2_HIT_TICK =
			(int) Math.ceil(0.45833D * 20.0D);
	/** ATK_EX-ready reaches the EX hold/strike pose at 0.75 s (tick 15). */
	public static final int MELEE_ATK3_MAIN_END_TICK =
			(int) Math.ceil(0.75D * 20.0D);
	/** ATK_3-EX-ready reaches the EX hold pose at 0.875 s (tick 18), damage at 0.625 s (tick 13). */
	public static final int MELEE_ATK3_EX_MAIN_END_TICK =
			(int) Math.ceil(0.875D * 20.0D);
	public static final int MELEE_ATK3_EX_HIT_TICK =
			(int) Math.ceil(0.625D * 20.0D);
	/** ATK_EX_hold full-charge marker ("full" timeline / skill_spark) at 0.5 s (10 ticks). */
	public static final int MELEE_EX_HOLD_FULL_TICKS =
			(int) Math.ceil(0.5D * 20.0D);
	/** Authored ATK_EX_hold loop window is 1.0 s (20 ticks). */
	public static final int MELEE_ATK3_HOLD_MAX_TICKS =
			(int) Math.ceil(1.0D * 20.0D);
	/** Sub-0.5 s EX charge release branches into a 4-block swept-hit ATK_3 lunge. */
	public static final double MELEE_ATK3_LUNGE_DISTANCE = 4.0D;
	public static final int MELEE_ATK3_LUNGE_MOVE_TICKS = 10;
	public static final int MELEE_ATK3_LUNGE_HIT_START_TICK = 2;
	public static final int MELEE_ATK3_LUNGE_HIT_END_TICK = 12;
	/** One additional rendered tick keeps the authored final pose. */
	public static final int MELEE_ATK3_HOLD_RENDER_TICKS =
			MELEE_ATK3_HOLD_MAX_TICKS + 1;
	/** Authored ATK_EX-Strike is 1.5 s; one extra tick renders its final key. */
	public static final int MELEE_HOLD_OVER_TICKS =
			(int) Math.ceil(1.5D * 20.0D) + 1;
	/** Standing Space hold duration (ticks) to enter ATK_EX-ready directly from IDLE. */
	public static final int VERITAS_STANDING_HOLD_TICKS = 4;
	/** Authored point-hit timelines inside ATK_EX-Strike (0.125 s initial slash, 0.875 s final slam). */
	public static final int[] MELEE_HOLD_OVER_HIT_TICKS = {3, 18};
	/** Swept-damage window during ATK_EX-Strike forward dash between the 0.125 s and 0.875 s hits. */
	public static final int MELEE_HOLD_OVER_SWEEP_START_TICK =
			MELEE_HOLD_OVER_HIT_TICKS[0] + 1;
	public static final int MELEE_HOLD_OVER_SWEEP_END_TICK =
			MELEE_HOLD_OVER_HIT_TICKS[MELEE_HOLD_OVER_HIT_TICKS.length - 1] - 1;
	/** Forward motion completes exactly on the final authored hit frame (0.875 s). */
	public static final double MELEE_HOLD_OVER_MOVE_DISTANCE = 6.0D;
	/** No momentum remains after the final hit. */
	public static final double MELEE_HOLD_OVER_INERTIA_DISTANCE = 0.0D;
	public static final double MELEE_HOLD_OVER_TOTAL_DISTANCE =
			MELEE_HOLD_OVER_MOVE_DISTANCE + MELEE_HOLD_OVER_INERTIA_DISTANCE;
	/** Timeline strike markers in ATK_EX-Strike: fade-in, peak window, fade-out. */
	public static final int MELEE_HOLD_OVER_STRIKE_FADE_START_TICK =
			0;
	public static final int MELEE_HOLD_OVER_STRIKE_START_TICK =
			(int) Math.ceil(0.375D * 20.0D);
	public static final int MELEE_HOLD_OVER_STRIKE_FADE_END_TICK =
			MELEE_HOLD_OVER_HIT_TICKS[MELEE_HOLD_OVER_HIT_TICKS.length - 1];
	/** Keep the authored smooth stop, but finish it before the third hit. */
	public static final int MELEE_HOLD_OVER_STRIKE_END_TICK =
			MELEE_HOLD_OVER_STRIKE_FADE_END_TICK - 5;
	public static final int MELEE_HOLD_OVER_MOTION_END_TICK =
			MELEE_HOLD_OVER_STRIKE_FADE_END_TICK;
	/** Fortress Destroyer Gun mortar mode defaults and authored clip timings. */
	public static final int MORTAR_AMMO_COST = 8;
	public static final double MORTAR_AIRBURST_HEIGHT = 10.0D;
	public static final double MORTAR_SCATTER_CONE_HALF_DEG = 22.5D;
	public static final float MORTAR_TURN_DEG_PER_TICK = 8.0F;
	public static final int MORTAR_READY_TICKS = (int) Math.ceil(0.625D * 20.0D);
	/** In-place kneel morph between Focus_hold and Mortar_hold (0.5 s = 10 ticks). */
	public static final int MORTAR_SWITCH_TICKS = (int) Math.ceil(0.5D * 20.0D);
	public static final int MORTAR_HOLD_TICKS = 600;
	public static final int MORTAR_FIRE_TICKS = (int) Math.ceil(0.375D * 20.0D);
	public static final int MORTAR_FIRE_SHOT_TICK = 1;
	public static final int MORTAR_OVER_TICKS = (int) Math.ceil(0.5D * 20.0D);
	public static final int[] MORTAR_READY_SOUND_TICKS = {0, 7, 8};
	public static final String[] MORTAR_READY_SOUND_KEYS = {
			"double_axe_swing01", "mag", "double_axe_swing01"
	};
	public static final int[] FOCUS_TO_MORTAR_SOUND_TICKS = {0, 4, 7};
	public static final String[] FOCUS_TO_MORTAR_SOUND_KEYS = {
			"double_axe_swing01", "mag", "double_axe_swing01"
	};
	public static final int[] MORTAR_FIRE_SOUND_TICKS = {1};
	public static final String[] MORTAR_FIRE_SOUND_KEYS = {"mortar_fire"};
	public static final int[] MORTAR_OVER_SOUND_TICKS = {5, 8};
	public static final String[] MORTAR_OVER_SOUND_KEYS = {"reload", "reload2"};
	/** Kinetic Sword authored damage commands, converted from seconds at 20 TPS. */
	public static final int[][] KINETIC_SWORD_DAMAGE_TICKS = {
			{8}, {4}, {4}, {4}, {4}, {3, 9}
	};
	/**
	 * Right-click branches begun from ATK1/2/3. Each clip starts from the next
	 * authored swing and carries through ATK5, floored to blade-sweep mid-frames
	 * so final-hit damage and 3-tick heavy hitstop land on the slash rather than tail settle.
	 */
	public static final int[][] KINETIC_SWORD_SPECIAL_DAMAGE_TICKS = {
			{3, 9, 13, 18},
			{4, 8, 13},
			{3, 8}
	};
	/** One extra tick keeps the authored final pose visible before recovery. */
	public static final int[] KINETIC_SWORD_ATTACK_TICKS = {
			15, 10, 10, 10, 10, 15
	};
	/** Final integer forward reach for ATK1-6, in blocks. */
	public static final int[] KINETIC_SWORD_ATTACK_RANGES = {
			3, 3, 3, 3, 3, 3
	};
	/** Shared square hitbox dimensions; only the ATK6 finisher expands. */
	public static final double KINETIC_SWORD_ATTACK_HALF_WIDTH = 1.5D;
	public static final double KINETIC_SWORD_ATTACK_HALF_HEIGHT = 1.0D;

	/**
	 * Resolves Kinetic Sword oriented-box attack pitch: first-person preserves
	 * full camera pitch, while third-person clamps downward pitch to 0 deg so
	 * the box never sinks into the ground when angling the camera down.
	 */
	public static float kineticSwordAttackPitch(float rawPitch, boolean firstPerson) {
		return firstPerson ? rawPitch : Math.min(0.0F, rawPitch);
	}
	public static final int KINETIC_SWORD_FINISHER_RANGE = 4;
	public static final double KINETIC_SWORD_FINISHER_HALF_WIDTH = 2.0D;
	/** Indexed by special start step - 2: ATK2-5, ATK3-5, ATK4-5. */
	public static final int[] KINETIC_SWORD_SPECIAL_ATTACK_TICKS = {
			23, 18, 13
	};
	/**
	 * The established ATK1 hand-off is 0.67 s. Shorter clips use the same
	 * proportional point in their authored timeline (roughly the last fifth).
	 */
	public static final int[] KINETIC_SWORD_SPECIAL_CUT_TICKS = {
			14, 9, 9, 9, 9, 14
	};
	/** Boost-consuming sprint attack using the authored GS_run_ATK clip (0.75 s = 15 ticks). */
	public static final int KINETIC_SWORD_RUN_ATTACK_TICKS =
			(int) Math.ceil(0.75D * 20.0D);
	/** Authored Kinetic Sword idle_to_run dash-slash entry (0.375 s = 8 ticks). */
	public static final int KINETIC_SWORD_IDLE_TO_RUN_TICKS =
			(int) Math.ceil(0.375D * 20.0D);
	/** Swept-sphere damage window for Kinetic Sword idle_to_run (0.25 s damage timeline..0.375 s). */
	public static final int KINETIC_SWORD_IDLE_TO_RUN_HIT_START_TICK =
			(int) Math.ceil(0.25D * 20.0D);
	public static final int KINETIC_SWORD_IDLE_TO_RUN_HIT_END_TICK =
			KINETIC_SWORD_IDLE_TO_RUN_TICKS;
	/** Authored GS_run_ATK damage commands at 0.1667 s and 0.5417 s. */
	public static final int[] KINETIC_SWORD_RUN_ATTACK_DAMAGE_TICKS = {
			(int) Math.ceil(0.16667D * 20.0D),
			(int) Math.ceil(0.54167D * 20.0D)
	};
	/** Both damage frames affect a six-block diameter centred on the player. */
	public static final double KINETIC_SWORD_RUN_ATTACK_RADIUS = 3.0D;
	/**
	 * The sprint attack keeps the captured run velocity and fades it smoothly.
	 * No fixed travel distance is imposed, so faster entries carry farther.
	 */
	public static final double KINETIC_SWORD_RUN_ATTACK_INERTIA_FRICTION = 0.93D;
	/** Faster handoff fade once GS_run_ATK enters recovery or ATK_2-5. */
	public static final double KINETIC_SWORD_RUN_ATTACK_HANDOFF_FRICTION = 0.88D;
	/** Server-velocity fallback when the entity reports zero while sprint input is active. */
	public static final double KINETIC_SWORD_RUN_ATTACK_FALLBACK_SPEED = 0.42D;
	public static final double KINETIC_SWORD_RUN_ATTACK_MAX_CARRY_SPEED = 0.78D;
	public static final double KINETIC_SWORD_RUN_ATTACK_MIN_SPEED = 0.035D;
	/** All six authored back-idle clips are 0.5 seconds. */
	public static final int KINETIC_SWORD_BACK_IDLE_TICKS = 10;
	public static final float KINETIC_SWORD_DAMAGE = 9.0F;
	/** Thunder Hammer authored damage commands, converted from seconds at 20 TPS. */
	public static final int[][] THUNDER_HAMMER_DAMAGE_TICKS = {
			{8}, {7}, {9}, {1, 9}
	};
	/** Authored clip duration in ticks. */
	public static final int[] THUNDER_HAMMER_ATTACK_TICKS = {
			15, 18, 15, 15
	};
	public static final int[] THUNDER_HAMMER_BACK_IDLE_TICKS = {
			10, 10, 10, 8
	};
	public static final int[] THUNDER_HAMMER_ATTACK_RANGES = {
			3, 3, 3, 3
	};
	public static final double[] THUNDER_HAMMER_ATTACK_DISTANCES = {
			1.0D, 0.0D, 4.0D, 0.0D
	};
	public static final double THUNDER_HAMMER_ATTACK_HALF_WIDTH = 1.5D;
	public static final double THUNDER_HAMMER_ATTACK_HALF_HEIGHT = 1.0D;
	/** Fixed friction used by server-driven hammer attack motion. */
	public static final double THUNDER_HAMMER_CONTROLLED_FRICTION = 0.91D;
	/** A 4-block diameter burst centred on each directly hit entity. */
	public static final double THUNDER_HAMMER_BURST_RADIUS = 2.0D;
	public static final double THUNDER_HAMMER_BURST_CHANCE = 0.5D;
	public static final double THUNDER_HAMMER_KILL_CHAIN_RADIUS = 9.0D;
	public static final float THUNDER_HAMMER_DAMAGE = 9.0F;
	/** Hitstop ticks applied on Thunder Hammer hits (+40% boosted heavy weight). */
	public static final int[] THUNDER_HAMMER_NORMAL_HITSTOP_TICKS = {
			3, 4, 3, 4
	};
	public static final int THUNDER_HAMMER_EX_STAGE12_HITSTOP_TICKS = 4;
	public static final int THUNDER_HAMMER_EX_STAGE3_HITSTOP_TICKS = 6;
	public static final int THUNDER_HAMMER_EX_STAGE4_HITSTOP_TICKS = 7;

	/** Hitstop ticks applied on Kinetic Sword and Veritas close-combat hits. */
	public static final int[] KINETIC_SWORD_NORMAL_HITSTOP_TICKS = {
			2, 3, 2, 3, 3, 3
	};
	public static final int KINETIC_SWORD_MULTI_LIGHT_HITSTOP_TICKS = 1;
	/** Non-final multi-hit light hitstop uses 0.35x slow-mo (1t) + 1.325x snap (2t) = 3.000t exact zero-drift lockstep. */
	public static final double KINETIC_SWORD_MULTI_LIGHT_HITSTOP_SPEED = 0.35D;
	public static final double KINETIC_SWORD_MULTI_LIGHT_SNAP_SPEED = 1.325D;
	public static final int KINETIC_SWORD_SPECIAL_HITSTOP_TICKS = 3;
	public static final int KINETIC_SWORD_EX_HITSTOP_TICKS = 4;
	public static final int VERITAS_NORMAL_HITSTOP_TICKS =
			THUNDER_HAMMER_NORMAL_HITSTOP_TICKS[0];
	public static final int VERITAS_HEAVY_HITSTOP_TICKS =
			THUNDER_HAMMER_NORMAL_HITSTOP_TICKS[1];
	/** Playback speed during active hitstop slow-motion (0.15x). */
	public static final double HITSTOP_SLOW_SPEED = 0.15D;
	/** Follow-through burst speed and duration immediately after hitstop release. */
	public static final double HITSTOP_SNAP_SPEED = 1.15D;
	public static final int HITSTOP_SNAP_TICKS = 2;

	public static int thunderHammerNormalHitstopTicks(int combo) {
		int idx = Math.max(0, Math.min(
				THUNDER_HAMMER_NORMAL_HITSTOP_TICKS.length - 1, combo - 1));
		return THUNDER_HAMMER_NORMAL_HITSTOP_TICKS[idx];
	}

	public static int kineticSwordNormalHitstopTicks(int combo) {
		int idx = Math.max(0, Math.min(
				KINETIC_SWORD_NORMAL_HITSTOP_TICKS.length - 1, combo - 1));
		return KINETIC_SWORD_NORMAL_HITSTOP_TICKS[idx];
	}

	public static int veritasMeleeHitstopTicks(int step, boolean holdOver) {
		if (holdOver) {
			return 0;
		}
		return switch (step) {
			case 1, 7 -> VERITAS_NORMAL_HITSTOP_TICKS;
			case 2, 3, 4, 5, 6 -> VERITAS_HEAVY_HITSTOP_TICKS;
			default -> VERITAS_NORMAL_HITSTOP_TICKS;
		};
	}
	/** Updated GH-EX stage markers: 0.5 s, 1.0 s and 1.5 s. */
	public static final int THUNDER_HAMMER_EX_STAGE2_TICK = 10;
	public static final int THUNDER_HAMMER_EX_STAGE3_TICK = 20;
	public static final int THUNDER_HAMMER_EX_STAGE4_TICK = 30;
	/** Hold through the complete two-second GH-EX clip before auto release. */
	public static final int THUNDER_HAMMER_EX_AUTO_RELEASE_TICKS = 40;
	/** Full-charge auto release adds this to the main launched target's damage. */
	public static final float THUNDER_HAMMER_EX_FULL_CHARGE_DAMAGE_BONUS = 10.0F;
	/**
	 * The authored hold clip is 2 s and freezes on its last frame. Keep the
	 * state window wide enough for the complete-clip auto release.
	 */
	public static final int THUNDER_HAMMER_EX_HOLD_TICKS = 100;
	/** Stage 1/2 starts damage at 0.1667 s; stage 3/4 triggers at tick 6 (matching its 0.0x full-freeze ~0.25 s impact pose). */
	public static final int THUNDER_HAMMER_EX_STAGE12_HIT_TICK = 4;
	public static final int THUNDER_HAMMER_EX_STAGE34_HIT_TICK = 6;
	/** Stage 5: derived fall-attack landing slam (skips 0.167s backswing; impacts at 0.125s = tick 3). */
	public static final int THUNDER_HAMMER_EX_STAGE_FALL_SLAM = 5;
	public static final int THUNDER_HAMMER_EX_FALL_SLAM_HIT_TICK = 3;
	/** Both released attacks keep the launch controller alive until travel completes. */
	public static final int THUNDER_HAMMER_EX_STAGE12_TICKS = 16;
	public static final int THUNDER_HAMMER_EX_STAGE34_TICKS = 17;
	public static final int THUNDER_HAMMER_EX_FALL_SLAM_TICKS = 12;
	public static final int THUNDER_HAMMER_EX_RETURN_TICKS = 10;
	public static final int THUNDER_HAMMER_EX_LAUNCH_TICKS = 12;
	public static final double THUNDER_HAMMER_EX_LAUNCH_DISTANCE = 20.0D;
	public static final double THUNDER_HAMMER_EX_STAGE1_LAUNCH_DISTANCE = 10.0D;
	public static final double THUNDER_HAMMER_EX_SWEEP_RADIUS = 2.0D;
	/** Stage 3/4 uses an oriented 6x6x6 volume in front of the player. */
	/** GH-EX stage 3/4 sphere radius matching RoundAttackRenderer's 8-block diameter. */
	public static final double THUNDER_HAMMER_EX_STAGE34_RADIUS = 4.0D;
	public static final double THUNDER_HAMMER_EX_STAGE34_FORWARD_OFFSET = 2.0D;
	public static final double THUNDER_HAMMER_EX_STAGE34_CENTER_Y_OFFSET = 0.5D;
	public static final float THUNDER_HAMMER_EX_STAGE12_DAMAGE = 40.0F;
	public static final float THUNDER_HAMMER_EX_STAGE1_DAMAGE = 20.0F;
	public static final float THUNDER_HAMMER_EX_STAGE3_DAMAGE = 40.0F;
	public static final float THUNDER_HAMMER_EX_STAGE4_DAMAGE = 60.0F;
	public static final float THUNDER_HAMMER_EX_SWEEP_DAMAGE = 40.0F;
	/** Stage 1 uses the vanilla item-cooldown overlay for its 3 second lockout. */
	public static final int THUNDER_HAMMER_EX_STAGE1_COOLDOWN_TICKS = 60;
	/** Shared melee attack yaw limit: 6 degrees/tick (120 degrees/second). */
	public static final float MELEE_ATTACK_TURN_DEG_PER_TICK = 6.0F;
	/** Per-tick yaw limit during unboosted / thruster-off melee fall-attack descent. */
	public static final float FALL_ATTACK_UNBOOSTED_TURN_DEG_PER_TICK = 6.0F;
	public static final float THUNDER_HAMMER_EX_AIM_TURN_DEG_PER_TICK =
			MELEE_ATTACK_TURN_DEG_PER_TICK;

	public static float turnTowardsYaw(float current, float target,
			float maxStepDegrees) {
		float delta = MathHelper.wrapDegrees(target - current);
		if (Math.abs(delta) <= maxStepDegrees) {
			return MathHelper.wrapDegrees(target);
		}
		return MathHelper.wrapDegrees(
				current + Math.copySign(maxStepDegrees, delta));
	}

	/** State interval for one authored ATK clip. */
	public static int kineticSwordAttackTicks(int combo) {
		return KINETIC_SWORD_ATTACK_TICKS[
				Math.max(0, Math.min(
						KINETIC_SWORD_ATTACK_TICKS.length - 1, combo - 1))];
	}

	public static int kineticSwordAttackRange(int combo) {
		return KINETIC_SWORD_ATTACK_RANGES[
				Math.max(0, Math.min(
						KINETIC_SWORD_ATTACK_RANGES.length - 1,
						combo - 1))];
	}

	public static int thunderHammerAttackTicks(int combo) {
		return THUNDER_HAMMER_ATTACK_TICKS[
				Math.max(0, Math.min(
						THUNDER_HAMMER_ATTACK_TICKS.length - 1,
						combo - 1))];
	}

	public static int thunderHammerBackIdleTicks(int combo) {
		return THUNDER_HAMMER_BACK_IDLE_TICKS[
				Math.max(0, Math.min(
						THUNDER_HAMMER_BACK_IDLE_TICKS.length - 1,
						combo - 1))];
	}

	public static int thunderHammerAttackRange(int combo) {
		return THUNDER_HAMMER_ATTACK_RANGES[
				Math.max(0, Math.min(
						THUNDER_HAMMER_ATTACK_RANGES.length - 1,
						combo - 1))];
	}

	public static double thunderHammerAttackDistance(int combo) {
		return THUNDER_HAMMER_ATTACK_DISTANCES[
				Math.max(0, Math.min(
						THUNDER_HAMMER_ATTACK_DISTANCES.length - 1,
						combo - 1))];
	}

	public static int thunderHammerExStage(int elapsedTicks) {
		if (elapsedTicks < THUNDER_HAMMER_EX_STAGE2_TICK) {
			return 1;
		}
		if (elapsedTicks < THUNDER_HAMMER_EX_STAGE3_TICK) {
			return 2;
		}
		if (elapsedTicks < THUNDER_HAMMER_EX_STAGE4_TICK) {
			return 3;
		}
		return 4;
	}

	public static float thunderHammerExMainDamage(int stage) {
		return switch (stage) {
			case 1 -> THUNDER_HAMMER_EX_STAGE1_DAMAGE;
			case 2 -> THUNDER_HAMMER_EX_STAGE12_DAMAGE;
			case 3 -> THUNDER_HAMMER_EX_STAGE3_DAMAGE;
			default -> THUNDER_HAMMER_EX_STAGE4_DAMAGE;
		};
	}

	public static String thunderHammerExAttackAnimation(int stage) {
		if (stage == THUNDER_HAMMER_EX_STAGE_FALL_SLAM) {
			return "GH-EX_ATK_fall_slam";
		}
		return stage <= 2
				? "GH-EX_ATK_stage1/2"
				: "GH-EX_ATK_stage3/4";
	}

	public static boolean isThunderHammerSlamAnimation(String name) {
		return "GH-EX_ATK_stage3/4".equals(name)
				|| "GH-EX_ATK_fall_slam".equals(name);
	}

	/** True for active Thunder Hammer grounded swing/EX clips eligible for impact hitstop (fall slam excluded). */
	public static boolean isThunderHammerAttackAnimation(String name) {
		if (name == null) {
			return false;
		}
		return "GH_ATK_1".equals(name)
				|| "GH_ATK_2".equals(name)
				|| "GH_ATK_3".equals(name)
				|| "GH_ATK_4".equals(name)
				|| "GH-EX_ATK_stage1/2".equals(name)
				|| "GH-EX_ATK_stage3/4".equals(name);
	}

	/** True for any active Thunder Hammer, Kinetic Sword, or Veritas melee attack clip eligible for hitstop/snap (fall slams excluded). */
	public static boolean isKineticSwordHitstopAnimation(String name) {
		if (name == null || name.isBlank()) {
			return false;
		}
		String base = name;
		if (base.startsWith("close_effect_")) {
			base = base.substring("close_effect_".length());
		}
		if (base.endsWith("_upper")) {
			base = base.substring(0, base.length() - "_upper".length());
		} else if (base.endsWith("_lower")) {
			base = base.substring(0, base.length() - "_lower".length());
		}
		if ("GS_run_ATK".equals(base)) {
			return true;
		}
		return base.startsWith("GS_ATK_") && !base.endsWith("_back-idle")
				&& !"GS_ATK_6_EX2".equals(base)
				&& !"GS_ATK_6_EX3".equals(base);
	}

	public static boolean isHitstopEligibleMeleeAnimation(String name) {
		if (name == null || name.isBlank()) {
			return false;
		}
		if (isKineticSwordHitstopAnimation(name)) {
			return true;
		}
		String base = name;
		if (base.startsWith("close_effect_")) {
			base = base.substring("close_effect_".length());
		}
		if (base.endsWith("_upper")) {
			base = base.substring(0, base.length() - "_upper".length());
		} else if (base.endsWith("_lower")) {
			base = base.substring(0, base.length() - "_lower".length());
		}
		if (isThunderHammerAttackAnimation(base)) {
			return true;
		}
		return "ATK_1".equals(base)
				|| "ATK_2".equals(base)
				|| "ATK_3".equals(base)
				|| "ATK_3-2".equals(base)
				|| "ATK_EX-ready".equals(base)
				|| "ATK_3-EX-ready".equals(base)
				|| "ATK_run-1".equals(base);
	}

	public static String thunderHammerExEntryAnimation(int combo) {
		int step = combo >= 1 && combo <= THUNDER_HAMMER_ATTACK_TICKS.length
				? combo : THUNDER_HAMMER_ATTACK_TICKS.length;
		return "GH_ATK_" + step + "-to-GH-EX";
	}

	/** Returns the next authored special start step, or 0 when unavailable. */
	public static int kineticSwordSpecialStart(int combo) {
		return combo >= 1 && combo <= 3 ? combo + 1 : 0;
	}

	public static int kineticSwordSpecialCutTick(int combo) {
		return KINETIC_SWORD_SPECIAL_CUT_TICKS[
				Math.max(0, Math.min(
						KINETIC_SWORD_SPECIAL_CUT_TICKS.length - 1,
						combo - 1))];
	}

	public static final int KINETIC_SWORD_SPECIAL_EX = 6;
	public static final int KINETIC_SWORD_SPECIAL_EX2 = 7;
	public static final int KINETIC_SWORD_SPECIAL_EX3 = 8;

	public static int kineticSwordSpecialTicks(int startStep) {
		if (startStep == KINETIC_SWORD_SPECIAL_EX) {
			return KINETIC_SWORD_EX_TICKS;
		}
		if (startStep == KINETIC_SWORD_SPECIAL_EX2) {
			return KINETIC_SWORD_EX2_TICKS;
		}
		if (startStep == KINETIC_SWORD_SPECIAL_EX3) {
			return KINETIC_SWORD_EX3_MAX_TICKS;
		}
		return KINETIC_SWORD_SPECIAL_ATTACK_TICKS[
				Math.max(0, Math.min(
						KINETIC_SWORD_SPECIAL_ATTACK_TICKS.length - 1,
						startStep - 2))];
	}

	public static int[] kineticSwordSpecialDamageTicks(int startStep) {
		if (startStep == KINETIC_SWORD_SPECIAL_EX) {
			return KINETIC_SWORD_EX_DAMAGE_TICKS;
		}
		if (startStep == KINETIC_SWORD_SPECIAL_EX2
				|| startStep == KINETIC_SWORD_SPECIAL_EX3) {
			return KINETIC_SWORD_EMPTY_DAMAGE_TICKS;
		}
		return KINETIC_SWORD_SPECIAL_DAMAGE_TICKS[
				Math.max(0, Math.min(
						KINETIC_SWORD_SPECIAL_DAMAGE_TICKS.length - 1,
						startStep - 2))];
	}

	public static String kineticSwordSpecialAnimation(int startStep) {
		if (startStep == KINETIC_SWORD_SPECIAL_EX) {
			return "GS_ATK_6_EX";
		}
		if (startStep == KINETIC_SWORD_SPECIAL_EX2) {
			return "GS_ATK_6_EX2";
		}
		if (startStep == KINETIC_SWORD_SPECIAL_EX3) {
			return "GS_ATK_6_EX3";
		}
		return "GS_ATK_" + startStep + "-5";
	}

	public static String kineticSwordBackIdleAnimation(int step, int special) {
		if (special == KINETIC_SWORD_SPECIAL_EX3) {
			return "GS_ATK_6_EX3_back-idle";
		}
		int clamped = Math.max(1, Math.min(6, step));
		return "GS_ATK_" + clamped + "_back-idle";
	}
	/** A click must stay down for at least 0.25 s to branch into ATK_3. */
	public static final int MELEE_LONG_PRESS_TICKS = 5;
	/**
	 * Authored reworked ATK_run is 0.5 s (11 ticks with final-pose tick): 8 ticks
	 * of controlled forward slide + 3 ticks of hard-stop fade. Damage sweeps
	 * deduplicated across ticks 3..8, aligned with the 0.1667 s damage timeline
	 * and slash VFX (0.1667..0.4167 s).
	 */
	public static final int MELEE_DASH_MOVE_TICKS = 8;
	public static final int MELEE_DASH_STUN_TICKS = 3;
	public static final int MELEE_DASH_HIT_START_TICK = 3;
	public static final int MELEE_DASH_HIT_END_TICK = 8;
	/** Reworked Veritas full roll (0.625 s = 13 ticks) swept blade-slash hit window (0.35 s..0.65 s). */
	public static final int VERITAS_ROLL_STATE_TICKS = 13;
	public static final int VERITAS_ROLL_HIT_START_TICK = 7;
	public static final int VERITAS_ROLL_HIT_END_TICK = 13;
	/** Veritas ATK_run -> roll loop variant sliced at 0.2083 s (~0.21 s; 0.4167 s = 9 ticks). */
	public static final int VERITAS_ROLL_LOOP_SHOT_INDEX = 1;
	public static final int VERITAS_ROLL_LOOP_STATE_TICKS = 9;
	public static final int VERITAS_ROLL_LOOP_HIT_START_TICK = 3;
	public static final int VERITAS_ROLL_LOOP_HIT_END_TICK = 9;
	/** Veritas ATK_run <-> roll loop cancel/queue timings and coyote ground grace. */
	public static final int VERITAS_DASH_DODGE_CANCEL_TICK = MELEE_DASH_MOVE_TICKS;
	public static final int VERITAS_ROLL_DASH_QUEUE_TICK = 8;
	/** Early full roll -> ATK_run branch near 0.5417 s upper-body match (tick 11 = 0.55 s). */
	public static final int VERITAS_ROLL_DASH_CANCEL_TICK = 11;
	public static final int VERITAS_ROLL_LOOP_DASH_QUEUE_TICK = 4;
	/** Early roll_loop -> ATK_run branch near 0.3333 s upper-body match (tick 7 = 0.35 s). */
	public static final int VERITAS_ROLL_LOOP_DASH_CANCEL_TICK = 7;
	public static final int VERITAS_LOOP_COYOTE_TICKS = 3;
	/** 0.25 s SP-Load_to_idle active clip plus one tick so its final keyframe is rendered. */
	public static final int MELEE_SP_LOAD_TO_IDLE_TICKS =
			(int) Math.ceil(0.25D * 20.0D) + 1;
	/** 0.75 s SP-Load recovery (unified across all 6 *_SP-Load clips) plus one final-pose tick. */
	public static final int MELEE_SP_LOAD_SHORT_TICKS =
			(int) Math.ceil(0.75D * 20.0D) + 1;
	/** 0.75 s SP-Load recovery (ATK_run / ATK_3 / ATK_EX-Strike / roll_SP-Load) plus one final-pose tick. */
	public static final int MELEE_SP_LOAD_LONG_TICKS =
			(int) Math.ceil(0.75D * 20.0D) + 1;
	public static final int MELEE_DASH_RETURN_TICKS = MELEE_SP_LOAD_LONG_TICKS;
	public static final int MELEE_HOLDOVER_RETURN_TICKS = MELEE_SP_LOAD_LONG_TICKS;
	/** Dedicated melee return shotIndex for ATK_run_SP-Load. */
	public static final int MELEE_DASH_RETURN_SHOT_INDEX = 8;
	/** Dedicated melee return shotIndex for SP-Load_to_idle stage 2 recovery. */
	public static final int MELEE_SP_LOAD_TO_IDLE_SHOT_INDEX = 9;
	/** Dedicated melee return shotIndex for roll_SP-Load when Veritas roll acceleration stops. */
	public static final int MELEE_ROLL_SP_LOAD_SHOT_INDEX = 11;
	/** Consecutive standstill ticks required to end Veritas roll dash early into roll_SP-Load. */
	public static final int VERITAS_ROLL_DASH_STOP_TICKS = 3;
	/**
	 * Veritas SP muzzle-blast melee steps:
	 *   8  = ATK_SP_windup (0..0.3333 s raise to ready pose; 0.000 seam into chain clips)
	 *   11 = ATK_SP2_chain (0.3333..0.75 s fire @ 0.0417 s + brace loop for next shot)
	 *   12 = ATK_SP_chain  (0.3333..1.25 s fire @ 0.0417 s + full authored ATK_SP follow-through to idle)
	 */
	public static final int MELEE_STEP_ATK_SP_WINDUP = 8;
	public static final int MELEE_STEP_ATK_SP2_CHAIN = 11;
	public static final int MELEE_STEP_ATK_SP_CHAIN = 12;
	public static final int MELEE_STEP_MAX = 12;
	/** Exact 0.3333 s (7 ticks) windup with no extra hold tick so chain transition is seamless. */
	public static final int MELEE_ATK_SP_WINDUP_TICKS =
			(int) Math.ceil(0.33333D * 20.0D);
	public static final int MELEE_ATK_SP2_CHAIN_TICKS =
			(int) Math.ceil(0.41667D * 20.0D) + 1;
	public static final int MELEE_ATK_SP_CHAIN_TICKS =
			(int) Math.ceil(0.91667D * 20.0D) + 1;
	/** Chain fire trigger aligned with fire1 muzzle flash at 0.0417 s (tick 1) after 0.3333 s entry. */
	public static final int MELEE_ATK_SP_CHAIN_FIRE_TICK =
			(int) Math.ceil(0.04167D * 20.0D);
	/** Late tap follow-up window on ATK_SP_chain: 0.20 s after fire tick (ticks 1..5). */
	public static final int MELEE_ATK_SP_CANCEL_WINDOW_TICKS =
			MELEE_ATK_SP_CHAIN_FIRE_TICK + 4;
	/** Spherical 4x4 muzzle blast (diameter 4 blocks = radius 2.0 blocks). */
	public static final double VERITAS_SP_BLAST_RADIUS = 2.0D;
	/** Maximum number of SP shots fired in one Veritas SP chain sequence. */
	public static final int VERITAS_SP_MAX_SHOTS = 3;
	/** Backward recoil per Veritas SP shot (1.0 block smoothly over 4 ticks). */
	public static final double VERITAS_SP_RECOIL_DISTANCE = 1.0D;
	public static final int VERITAS_SP_RECOIL_TICKS = 4;
	/** Forward lunge per standard Veritas melee attack from hit frame to clip tail (1.0 block). */
	public static final double VERITAS_MELEE_LUNGE_DISTANCE = 1.0D;
	/** Closed-loop melee lunge anti-crowding parameters (blocks). */
	public static final double MELEE_LUNGE_PROBE_RANGE = 3.2D;
	public static final double MELEE_LUNGE_CORRIDOR_PADDING = 0.25D;
	public static final double MELEE_LUNGE_STOP_GAP = 1.0D;
	public static final double MELEE_LUNGE_BRAKE_GAP = 1.65D;
	/** Post-hit remaining lunge attenuation while target remains within close range. */
	public static final double MELEE_LUNGE_HIT_CAP_MAX_GAP = 2.10D;
	public static final double MELEE_LUNGE_HIT_REMAINING_SCALE = 0.25D;
	/** Veritas SP projectile-mode ammo overrides. */
	public static final float VERITAS_SP_PLASMA_DAMAGE_MULTIPLIER = 4.0F;
	public static final int VERITAS_SP_BOLT_SCATTER_COUNT = 4;
	public static final float VERITAS_SP_BOLT_DAMAGE_MULTIPLIER = 2.0F;
	public static final int VERITAS_SP_ROSE_QUARTZ_SCATTER_COUNT = 6;
	public static final float VERITAS_SP_ROSE_QUARTZ_DAMAGE_MULTIPLIER = 4.0F;
	/** Forward-kinematic muzzle locator offset at ATK_SP 0.2083 s fire pose (blocks). */
	public static final double VERITAS_SP_MUZZLE_FORWARD = 3.1833D;
	public static final double VERITAS_SP_MUZZLE_RIGHT = 0.2806D;
	public static final double VERITAS_SP_MUZZLE_UP = 0.9722D;
	public static final int MELEE_DASH_TOTAL_TICKS =
			MELEE_DASH_MOVE_TICKS + MELEE_DASH_STUN_TICKS;
	public static final double MELEE_DASH_DISTANCE = 4.6D;
	public static final double MELEE_RANGE = 4.0D;
	public static final double MELEE_LATERAL_RADIUS = 3.0D;
	/** Better Combat diamond axe attack damage. */
	public static final float DIAMOND_AXE_DAMAGE = 9.0F;
	/** Silent Storm launch arc: six blocks upward and roughly twelve forward. */
	public static final double SKILL_JUMP_HORIZONTAL_SPEED = 1.31D;
	/** Equipping the jump thruster doubles Silent Storm's horizontal launch distance. */
	public static final double SKILL_JUMP_THRUSTER_DISTANCE_MULTIPLIER = 2.0D;
	public static final double SKILL_JUMP_VERTICAL_SPEED = 1.11D;
	/** Silent Storm takeoff forgiveness: 2-tick coyote time & 4-tick pre-landing buffer. */
	public static final int SKILL_JUMP_COYOTE_TICKS = 2;
	public static final int SKILL_JUMP_BUFFER_TICKS = 4;
	/** Safety lifetime; normal landing ends the state earlier. */
	public static final int SKILL_JUMP_MAX_TICKS = 40;
	/** Backpack-assisted apex hover: 2.5 seconds, triggered by pre-inputting Dodge. */
	public static final int SKILL_JUMP_HOVER_TICKS = 50;
	/** Extended safety lifetime while the jump backpack may own the apex hover. */
	public static final int SKILL_JUMP_THRUSTER_MAX_TICKS = 200;
	/** Kinetic Sword vertical leap, tuned against vanilla air drag for 4 high. */
	public static final double KINETIC_SWORD_JUMP_VERTICAL_SPEED = 0.8032D;
	/** Melee jump feel tuning: 2-tick coyote time, 4-tick pre-landing jump buffer, 30% air micro-steering, smooth short-hop cut. */
	public static final int BASIC_COMBAT_JUMP_COYOTE_TICKS = 2;
	public static final int BASIC_COMBAT_JUMP_BUFFER_TICKS = 4;
	public static final float BASIC_COMBAT_JUMP_AIR_CONTROL = 0.30F;
	public static final double BASIC_COMBAT_JUMP_RELEASE_VY_MULTIPLIER = 0.42D;
	/** The authored damage frame also starts the EX jump on tick 3. */
	public static final int KINETIC_SWORD_EX_TAKEOFF_TICK =
			(int) Math.ceil(0.125D * 20.0D);
	/** GS_ATK_6_EX reaches its authored top marker on tick 13. */
	public static final int KINETIC_SWORD_EX_TOP_TICK =
			(int) Math.ceil(0.625D * 20.0D);
	/** Playback speed multiplier for GS_ATK_6_EX after dealing damage (+25%). */
	public static final double KINETIC_SWORD_EX_HIT_ANIM_SPEED = 1.25D;
	/** Effective GS_ATK_6_EX end tick at 1.25x speed (20 / 1.25 = 16 ticks). */
	public static final int KINETIC_SWORD_EX_HIT_ANIM_TICKS = 16;
	/** Safety lifetime while the EX tail pose waits for a real collision. */
	public static final int KINETIC_SWORD_EX_TICKS = 60;
	/** Authored GS_ATK_6_EX2 zero-gravity windup (0.25 s = 5 ticks). */
	public static final int KINETIC_SWORD_EX2_TICKS = 5;
	/** Authored GS_ATK_6_EX3 slam duration (0.375 s = 8 ticks). */
	public static final int KINETIC_SWORD_EX3_TICKS = 8;
	/** Authored GS_ATK_6_EX3 ground-impact blade keyframe (0.2917 s = tick 6). */
	public static final int KINETIC_SWORD_EX3_IMPACT_TICK = 6;
	/** Safety cap if GS_ATK_6_EX3 is triggered over a deep drop. */
	public static final int KINETIC_SWORD_EX3_MAX_TICKS = 80;
	/** Authored GS_ATK_6_EX3_back-idle recovery (0.5 s = 10 ticks). */
	public static final int KINETIC_SWORD_EX3_BACK_IDLE_TICKS = 10;
	public static final float KINETIC_SWORD_EX3_DAMAGE = 20.0F;
	/** Calibrated for a 6.0-block vertical launch against LivingEntity gravity/drag. */
	public static final double KINETIC_SWORD_EX3_LAUNCH_VERTICAL_SPEED = 1.007461D;
	public static final double KINETIC_SWORD_EX3_INITIAL_FALL_SPEED = 0.85D;
	public static final double KINETIC_SWORD_EX3_FALL_ACCEL = 0.35D;
	public static final double KINETIC_SWORD_EX3_MAX_FALL_SPEED = 2.4D;
	/** Calibrated for the 10-tick ascent from tick 3 through the top at tick 13. */
	public static final double KINETIC_SWORD_EX_INITIAL_VERTICAL_SPEED = 0.56249D;
	public static final double KINETIC_SWORD_EX_GRAVITY_MULTIPLIER = -0.35907D;
	/** Extended ascent after EX6 deals damage: rises smoothly through tick 16. */
	public static final double KINETIC_SWORD_EX_MULTI_PULL_GRAVITY_MULTIPLIER = -0.57449D;
	public static final double KINETIC_SWORD_EX_RADIUS = 9.0D;
	private static final int[] KINETIC_SWORD_EX_DAMAGE_TICKS = {3};
	private static final int[] KINETIC_SWORD_EMPTY_DAMAGE_TICKS = {};
	/** Sprint leap preserves its long horizontal arc with a 2-block apex. */
	public static final double KINETIC_SWORD_RUN_JUMP_HORIZONTAL_SPEED = 1.4267D;
	public static final double KINETIC_SWORD_RUN_JUMP_VERTICAL_SPEED = 0.544852D;
	/** Per-tick horizontal fade during a Kinetic Sword descent. */
	public static final double KINETIC_SWORD_JUMP_FALL_FADE = 0.78D;
	/** Normal landing occurs in about 21 ticks; keep a short safety bound. */
	public static final int KINETIC_SWORD_JUMP_MAX_TICKS = 30;
	/** Continuous Space hold ticks during melee SKILL_JUMP before backpack thruster ignites. */
	public static final int MELEE_THRUSTER_HOLD_IGNITE_TICKS = 5;
	/** Overdrive energy drain multiplier (5x) for melee vertical/boosted jump thruster climbs. */
	public static final int MELEE_THRUSTER_ENERGY_DRAIN_MULTIPLIER = 5;
	/** Boosted melee jump thruster: constant forward burst speed + pitch-controlled climb/dive. */
	public static final double MELEE_THRUSTER_GLIDE_GRAVITY_REDUCTION = 0.40D;
	public static final double MELEE_THRUSTER_GLIDE_BOOT_GRAVITY_REDUCTION = 0.60D;
	public static final double MELEE_THRUSTER_GLIDE_BURST_SPEED = 0.92D;
	public static final double MELEE_THRUSTER_GLIDE_BASE_SPEED = 0.44D;
	public static final double MELEE_THRUSTER_GLIDE_DECAY_RATE = 0.18D;
	public static final double MELEE_THRUSTER_BOOSTED_CLIMB_VY = 0.28D;
	/** Thunder Hammer pitch-controlled boosted flight vertical speed targets (up / level / dive). */
	public static final double THUNDER_HAMMER_FALL_PITCH_CLIMB_VY = 0.25D;
	public static final double THUNDER_HAMMER_FALL_PITCH_LEVEL_VY = 0.04D;
	public static final double THUNDER_HAMMER_FALL_PITCH_DIVE_VY = -0.45D;
	/** Decaying horizontal carry preserved through lookahead pre-trigger into slam impact. */
	public static final double THUNDER_HAMMER_FALL_SLAM_CARRY_FACTOR = 0.55D;
	public static final double THUNDER_HAMMER_FALL_SLAM_CARRY_MAX = 0.55D;
	/** Max velocity-vector lookahead ray length & ground wait ticks to avoid mid-air shockwaves. */
	public static final double THUNDER_HAMMER_FALL_LOOKAHEAD_MAX_RAY = 4.5D;
	public static final int THUNDER_HAMMER_FALL_SLAM_GROUND_WAIT_TICKS = 2;
	/** Heavy fall-slam scale threshold for graded 2..3 tick hitstop and thunder spark burst. */
	public static final float THUNDER_HAMMER_FALL_HEAVY_HITSTOP_SCALE = 1.25F;
	/** Fraction of backpack jump energy spent when cancelling fall-attack mid-air via Dodge. */
	public static final double THUNDER_HAMMER_FALL_CANCEL_ENERGY_FRACTION = 0.15D;
	/** Normal melee jump thruster vertical ascent: constant non-decaying upward rise + walk-speed horizontal cap. */
	public static final double MELEE_THRUSTER_VERTICAL_BURST_RISE = 0.56D;
	public static final double MELEE_THRUSTER_VERTICAL_BASE_RISE = 0.24D;
	public static final double MELEE_THRUSTER_VERTICAL_DECAY_RATE = 0.22D;
	public static final double MELEE_THRUSTER_VERTICAL_WALK_SPEED = 0.215D;
	/** Hold ticks (0.1 s) before right-click fall-attack ignites 8x overdrive thrust. */
	public static final int BASIC_COMBAT_FALL_ATTACK_THRUST_HOLD_TICKS = 2;
	/** Authored fall-attack / GS_run_fall-attack windup length (0.25 s = 5 ticks) with slow descent. */
	public static final int BASIC_COMBAT_FALL_ATTACK_WINDUP_TICKS = 5;
	public static final double BASIC_COMBAT_FALL_ATTACK_SLOW_DESCENT_VY = -0.08D;
	/** Crisp downward velocity kick applied once windup/overdrive releases into plunge. */
	public static final double BASIC_COMBAT_FALL_ATTACK_PLUNGE_VY = -0.45D;
	/** Ground lookahead pre-trigger window (matches 0.125s = 2.5 tick slam strike). */
	public static final double THUNDER_HAMMER_FALL_LOOKAHEAD_ETA_TICKS = 2.5D;
	public static final double THUNDER_HAMMER_FALL_LOOKAHEAD_MAX_DIST = 2.6D;
	public static final int BASIC_COMBAT_FALL_ATTACK_MAX_TICKS = 200;
	/** Vanilla 1.21.1 Mace smash vertical drop threshold (blocks). */
	public static final double BASIC_COMBAT_FALL_ATTACK_MIN_FALL_HEIGHT = 1.5D;
	/** Light radial push for hammer fall-attack landing (no 20-block strong knockback). */
	public static final double THUNDER_HAMMER_FALL_ATTACK_RADIAL_KNOCKBACK = 0.25D;

	/**
	 * Vanilla 1.21.1 Mace vertical fall-damage curve aligned onto Thunder Hammer base damage:
	 * +4/block for 0..3, +2/block for 3..8, +1/block beyond 8 (triggered when fallHeight > 1.5).
	 */
	public static float thunderHammerVerticalFallDamage(double fallHeight) {
		if (fallHeight <= BASIC_COMBAT_FALL_ATTACK_MIN_FALL_HEIGHT) {
			return THUNDER_HAMMER_DAMAGE;
		}
		double bonus;
		if (fallHeight <= 3.0D) {
			bonus = 4.0D * fallHeight;
		} else if (fallHeight <= 8.0D) {
			bonus = 12.0D + 2.0D * (fallHeight - 3.0D);
		} else {
			bonus = 22.0D + (fallHeight - 8.0D);
		}
		return (float) (THUNDER_HAMMER_DAMAGE + bonus);
	}

	/**
	 * Horizontal distance-scaled landing damage for boosted sprint-jump fall attacks:
	 * +2.0/block for 3..12, +1.0/block for 12..28, +0.5/block beyond 28.
	 */
	public static float thunderHammerHorizontalFallDamage(double horizontalDistance) {
		double d = Math.max(0.0D, horizontalDistance);
		double bonus;
		if (d <= 3.0D) {
			bonus = 0.0D;
		} else if (d <= 12.0D) {
			bonus = 2.0D * (d - 3.0D);
		} else if (d <= 28.0D) {
			bonus = 18.0D + (d - 12.0D);
		} else {
			bonus = 34.0D + 0.5D * (d - 28.0D);
		}
		return (float) (THUNDER_HAMMER_DAMAGE + bonus);
	}
	/**
	 * Maps player camera pitch (degrees: -90 up, 0 level, +90 down) to target
	 * vertical velocity during boosted Thunder Hammer thruster flight.
	 */
	public static double thunderHammerBoostedFallTargetVy(float pitchDeg) {
		if (pitchDeg <= -30.0F) {
			return THUNDER_HAMMER_FALL_PITCH_CLIMB_VY;
		}
		if (pitchDeg <= 0.0F) {
			double t = (pitchDeg + 30.0D) / 30.0D;
			return THUNDER_HAMMER_FALL_PITCH_CLIMB_VY
					+ (THUNDER_HAMMER_FALL_PITCH_LEVEL_VY - THUNDER_HAMMER_FALL_PITCH_CLIMB_VY) * t;
		}
		if (pitchDeg < 45.0F) {
			double t = pitchDeg / 45.0D;
			return THUNDER_HAMMER_FALL_PITCH_LEVEL_VY
					+ (THUNDER_HAMMER_FALL_PITCH_DIVE_VY - THUNDER_HAMMER_FALL_PITCH_LEVEL_VY) * t;
		}
		return THUNDER_HAMMER_FALL_PITCH_DIVE_VY;
	}

	/**
	 * Hybrid fall-attack damage combining vertical drop height with both straight
	 * horizontal displacement and accumulated flight path length (so banking or
	 * looping back to dive onto a target still rewards thruster travel).
	 */
	public static float thunderHammerCombinedFallDamage(boolean runJump,
			double fallHeight, double straightHorizontal, double pathDistance) {
		double effectiveHorizontal = Math.max(
				Math.max(0.0D, straightHorizontal),
				Math.max(0.0D, pathDistance) * 0.85D);
		float verticalDamage = thunderHammerVerticalFallDamage(fallHeight);
		float horizontalDamage = thunderHammerHorizontalFallDamage(effectiveHorizontal);
		float primary = Math.max(verticalDamage, horizontalDamage);
		float secondaryBonus = runJump
				? 0.35F * Math.max(0.0F,
						Math.min(verticalDamage, horizontalDamage) - THUNDER_HAMMER_DAMAGE)
				: 0.0F;
		return primary + secondaryBonus;
	}

	/** Jump thruster extends the gun slide to 10 blocks and doubles its duration. */
	public static final double SLIDE_THRUSTER_DISTANCE = 10.0D;
	public static final double SLIDE_THRUSTER_DISTANCE_MULTIPLIER =
			SLIDE_THRUSTER_DISTANCE / 6.0D;
	public static final int SLIDE_THRUSTER_DURATION_MULTIPLIER = 2;
	/** Jump backpack: smooth inertial thruster physics and smart trigger tuning. */
	public static final int JUMP_BACKPACK_READY_TICKS = 3;
	public static final int JUMP_BACKPACK_START_BOOST_TICKS = 5;
	public static final double JUMP_BACKPACK_START_SPEED_MULTIPLIER = 1.25D;
	public static final int JUMP_BACKPACK_CLOSE_TICKS = 8;
	/**
	 * Jump backpack energy bar: 68 px total width split into 34 cells of 2 px each
	 * so HUD drain/recovery animates smoothly in exact 2 px steps while keeping
	 * the original ~3.5 s burn / ~7 s ground recovery / ~14 s fall recovery cadence.
	 */
	public static final int JUMP_BACKPACK_ENERGY_MAX_PIXELS = 68;
	public static final int JUMP_BACKPACK_ENERGY_STEP_PIXELS = 2;
	public static final int JUMP_BACKPACK_ENERGY_DRAIN_TICKS = 2;
	public static final int JUMP_BACKPACK_ENERGY_FALL_RECOVERY_TICKS = 8;
	public static final int JUMP_BACKPACK_ENERGY_GROUND_RECOVERY_TICKS = 4;
	public static final int JUMP_BACKPACK_ENERGY_EMPTY_RECOVERY_TICKS = 2;
	public static final int JUMP_BACKPACK_LOW_ENERGY_PIXELS = 17;
	public static final double JUMP_BACKPACK_BOOST_RISE = 0.16D;
	public static final double JUMP_BACKPACK_IGNITE_IMPULSE_Y = 0.26D;
	public static final double JUMP_BACKPACK_HORIZONTAL_SPEED = 0.75D;
	public static final double JUMP_BACKPACK_HORIZONTAL_ACCEL = 0.30D;
	public static final double JUMP_BACKPACK_VERTICAL_ACCEL_UP = 0.38D;
	public static final double JUMP_BACKPACK_VERTICAL_ACCEL_DOWN = 0.28D;
	public static final double JUMP_BACKPACK_SOFT_CEILING_BAND = 1.8D;
	public static final double JUMP_BACKPACK_HOVER_DRAG = 0.86D;
	public static final double JUMP_BACKPACK_HOVER_STOP_SPEED = 0.025D;
	public static final double JUMP_BACKPACK_HOVER_DESCENT_SPEED = 0.04D;
	public static final double JUMP_BACKPACK_MAX_HEIGHT = 6.0D;
	/** Accelerating dive speed curve (blocks per tick). */
	public static final double SKILL_FALL_DIVE_SPEED_MIN = 1.4D;
	public static final double SKILL_FALL_DIVE_SPEED_MAX = 2.0D;
	public static final double SKILL_FALL_DIVE_ACCEL_PER_TICK = 0.12D;
	/** Safety lifetime for the airborne dive state. */
	public static final int SKILL_FALL_ATTACK_MAX_TICKS = 200;
	/** Authored fall_attack clip (0.5 s) compressed to 0.38 s, then holds tail pose through 1.0 s slide. */
	public static final double SKILL_FALL_LANDING_ANIM_SPEED = 0.5D / 0.38D;
	public static final int SKILL_FALL_LANDING_SLIDE_TICKS = 20;
	public static final double SKILL_FALL_LANDING_SLIDE_SPEED_MIN = 0.65D;
	public static final double SKILL_FALL_LANDING_SLIDE_SPEED_MAX = 0.95D;
	public static final double SKILL_FALL_LANDING_SLIDE_THRUSTER_SPEED_MAX = 1.15D;
	public static final double SKILL_FALL_LANDING_SLIDE_DECAY_POWER = 1.85D;
	/** Front-path shoulder-bump push during the first 12 ticks of the landing slide. */
	public static final int SKILL_FALL_SLIDE_PUSH_TICKS = 12;
	public static final double SKILL_FALL_SLIDE_PUSH_RADIUS = 1.4D;
	public static final double SKILL_FALL_SLIDE_PUSH_STRENGTH = 0.75D;
	public static final float SKILL_FALL_SLIDE_PUSH_DAMAGE = 3.0F;
	/** Earliest tick within fall_attack touchdown (0.25 s = 5 ticks) where dodge may cancel the slide. */
	public static final int SKILL_FALL_DODGE_CANCEL_TICK = 5;
	/** Tick within fall_attack slide (0.38 s ≈ 8 ticks) where body reaches tail pose (y=-8) and hands off to AIM_SLIDE / back-brake cancel. */
	public static final int SKILL_FALL_QUICK_FOCUS_TRANSITION_TICK = 8;
	/** Authored fall_attack_over_to_idle is 0.5 s; one extra tick holds its final key. */
	public static final int SKILL_FALL_RECOVERY_TICKS =
			(int) Math.ceil(0.5D * 20.0D) + 1;
	public static final double SKILL_FALL_EXPLOSION_RADIUS = 6.0D;
	public static final double SKILL_FALL_INNER_RADIUS = 3.0D;
	public static final float SKILL_FALL_OUTER_FLOOR = 0.45F;
	public static final float SKILL_FALL_EXPLOSION_DAMAGE = 20.0F;
	public static final double SKILL_FALL_HIGH_DROP_THRESHOLD = 8.0D;
	public static final float SKILL_FALL_BOOST_DAMAGE_MULTIPLIER = 1.25F;
	public static final double SKILL_FALL_BOOST_RADIUS_BONUS = 1.5D;
	public static final int SKILL_FALL_SLOWNESS_TICKS = 40;
	public static final int SKILL_FALL_QUICK_FOCUS_TICKS = 15;

	public static boolean isMeleeExReadyStep(int step) {
		return step == 4 || step == 6;
	}

	public static boolean isVeritasSpStep(int step) {
		return step == MELEE_STEP_ATK_SP_WINDUP
				|| step == MELEE_STEP_ATK_SP2_CHAIN
				|| step == MELEE_STEP_ATK_SP_CHAIN;
	}

	public static boolean isVeritasSpWindupStep(int step) {
		return step == MELEE_STEP_ATK_SP_WINDUP;
	}

	public static boolean isVeritasSpReadyEndStep(int step) {
		return step == MELEE_STEP_ATK_SP2_CHAIN;
	}

	public static boolean isVeritasSpIdleEndStep(int step) {
		return step == MELEE_STEP_ATK_SP_CHAIN;
	}

	public static int meleeExMainEndTick(int step) {
		return step == 6 ? MELEE_ATK3_EX_MAIN_END_TICK : MELEE_ATK3_MAIN_END_TICK;
	}

	public static String meleeAnimation(int step) {
		return switch (Math.max(1, Math.min(MELEE_STEP_MAX, step))) {
			case 1 -> "ATK_1";
			case 2 -> "ATK_2";
			case 3 -> "ATK_3";
			case 4 -> "ATK_EX-ready";
			case 5 -> "ATK_3-2";
			case 6 -> "ATK_3-EX-ready";
			case 7 -> "ATK_run-1";
			case MELEE_STEP_ATK_SP_WINDUP -> "ATK_SP_windup";
			case MELEE_STEP_ATK_SP2_CHAIN -> "ATK_SP2_chain";
			default -> "ATK_SP_chain";
		};
	}

	public static String meleeReturnAnimation(int step) {
		return switch (Math.max(1, Math.min(MELEE_ROLL_SP_LOAD_SHOT_INDEX, step))) {
			case 1, 7 -> "ATK_1_SP-Load";
			case 2, 5 -> "ATK_2_SP-Load";
			case 3 -> "ATK_3_SP-Load";
			case MELEE_DASH_RETURN_SHOT_INDEX -> "ATK_run_SP-Load";
			case MELEE_SP_LOAD_TO_IDLE_SHOT_INDEX -> "SP-Load_to_idle";
			case MELEE_ROLL_SP_LOAD_SHOT_INDEX -> "roll_SP-Load";
			default -> "ATK_EX-Strike_SP-Load";
		};
	}

	public static int meleeReturnTicks(int step) {
		return switch (Math.max(1, Math.min(MELEE_ROLL_SP_LOAD_SHOT_INDEX, step))) {
			case 1, 2, 5, 7 -> MELEE_SP_LOAD_SHORT_TICKS;
			case MELEE_SP_LOAD_TO_IDLE_SHOT_INDEX -> MELEE_SP_LOAD_TO_IDLE_TICKS;
			default -> MELEE_SP_LOAD_LONG_TICKS;
		};
	}

	public static int meleeTicks(int step) {
		return switch (step) {
			case 1 -> MELEE_ATK1_TICKS;
			case 2 -> MELEE_ATK2_TICKS;
			case 3 -> MELEE_ATK3_TICKS;
			case 4 -> MELEE_ATK3_MAIN_END_TICK + MELEE_ATK3_HOLD_RENDER_TICKS;
			case 5 -> MELEE_ATK3_2_TICKS;
			case 6 -> MELEE_ATK3_EX_MAIN_END_TICK + MELEE_ATK3_HOLD_RENDER_TICKS;
			case 7 -> MELEE_ATK_RUN_1_TICKS;
			case MELEE_STEP_ATK_SP_WINDUP -> MELEE_ATK_SP_WINDUP_TICKS;
			case MELEE_STEP_ATK_SP2_CHAIN -> MELEE_ATK_SP2_CHAIN_TICKS;
			case MELEE_STEP_ATK_SP_CHAIN -> MELEE_ATK_SP_CHAIN_TICKS;
			default -> 20;
		};
	}

	public static int meleeHitTick(int step) {
		return switch (step) {
			case 1 -> MELEE_ATK1_HIT_TICK;
			case 2 -> MELEE_ATK2_HIT_TICK;
			case 3 -> MELEE_ATK3_HIT_TICK;
			case 5 -> MELEE_ATK3_2_HIT_TICK;
			case 6 -> MELEE_ATK3_EX_HIT_TICK;
			case 7 -> MELEE_ATK_RUN_1_HIT_TICK;
			case MELEE_STEP_ATK_SP_WINDUP -> -1;
			case MELEE_STEP_ATK_SP2_CHAIN, MELEE_STEP_ATK_SP_CHAIN -> MELEE_ATK_SP_CHAIN_FIRE_TICK;
			default -> MELEE_HIT_TICK;
		};
	}
	/**
	 * 连发节奏：两发之间隔几 tick（每发都把该发动画从头播一遍 → 后坐/枪口焰/弹壳跟着重播）。
	 * 20 tick = 1.0s 一发；这是所有枪械共用的基础间隔。
	 */
	public static final int SHOT_CYCLE_TICKS = 20;
	/** 调试命令和队列的硬上限；正常专注每轮只允许预输入 1 发，腰射不接受预输入。 */
	public static final int SHOT_QUEUE_MAX = 9;

	/** 当前射击模式的弹匣容量。 */
	public static int magazineCapacity(boolean focus) {
		return magazineCapacity(FortressDestroyerGun.DEFINITION, focus);
	}

	public static int magazineCapacity(ItemStack gun, boolean focus) {
		return magazineCapacity(definition(gun), focus);
	}

	public static int magazineCapacity(PlayerEntity player, boolean focus) {
		return magazineCapacity(definition(player), focus);
	}

	public static int magazineCapacity(GunDefinition definition, boolean focus) {
		GunDefinition resolved = definition == null ? FortressDestroyerGun.DEFINITION : definition;
		return focus ? resolved.focusMagazineCapacity() : resolved.hipMagazineCapacity();
	}
	/**
	 * Focus_shooting 长 1.208s（≈24.2 tick）→ 状态给 **30 tick**：比动画长一截，
	 * 这样动画播完停在尾帧的这段时间里状态还是 FIRE（客户端不会掉进兜底），
	 * 服务端随后的 AIM_HOLD 到了就直接 CONTINUE 保持在尾针上（用户 2026-10-13 的要求）。
	 */
	public static final int FIRE_TICKS = 30;
	/**
	 * **过热动作（`Overheat` 动画）本身的时长** —— 用户 2026-10-17："修改过热动画当前该动作的持续时间"。
	 *
	 * <p>作者那段 `Overheat` 实测 **1.5s**（`animation_length = 1.5` = 30 tick）。
	 * 过热状态、缓慢效果和禁止开火/装填/瞄准的散热锁统一使用该时长，
	 * 动画到达尾帧时同步结束，不再保留额外锁定。
	 */
	public static final int OVERHEAT_ANIM_TICKS = 30;
	/** 完整过热效果窗口：与 Overheat 动画同 tick 结束。 */
	public static final int OVERHEAT_TICKS = OVERHEAT_ANIM_TICKS;
	/** 检视动画时长，仅用于调试命令。 */
	public static final int INSPECT_TICKS = 80;
	/**
	 * 部署（架枪）时长：普通右键慢、滑铲/蹲着右键快、滑铲里抢架枪最快。见 {@link TkGunServer#startAim}。
	 *
	 * <p>快速部署统一保留原有 0.5 秒作者动画。
	 */
	public static final int AIM_TICKS_NORMAL = 24;    // 1.2s（Focus_ready 0.83 倍速）
	public static final int AIM_TICKS_FAST = 10;      // 0.5s sliding_fast_ready clip
	/** Hip-fire raise action: 0.16667 seconds at 20 TPS. */
	public static final int HIP_AIM_RAISE_TICKS = 4;
	/** Hip-fire return action: 0.25 seconds at 20 TPS. */
	public static final int HIP_AIM_LOWER_TICKS = 5;
	/** Fast deployment uses the authored sliding_fast_ready clip. */
	public static final int AIM_TICKS_SLIDE = 10;
	/** Full reworked rolling_fast_ready (0.75 s = 15 ticks: complete 360 flip + crouch deploy). */
	public static final int AIM_TICKS_ROLL = 15;
	/** Mid-roll Z-cancel settle slice (0.3333..0.75 s = 0.4167 s -> 9 ticks, body.x normalized 0). */
	public static final int AIM_TICKS_ROLL_SETTLE = 9;
	/** ShotIndex marker on AIM_ROLL for the mid-roll settle slice (1 = full 0.75 s, 2 = settle 0.417 s). */
	public static final int AIM_ROLL_SETTLE_SHOT_INDEX = 2;
	/** Combo-key grace ticks when Dodge arrives slightly before Z while starting from Focus. */
	public static final int AIM_ROLL_COMBO_GRACE_TICKS = 2;
	/** Client Focus-state Dodge hold window to detect Z for Dodge+Z rolling_fast_ready combo (0.10 s). */
	public static final int FOCUS_ROLL_COMBO_DETECT_TICKS = 2;
	/** Controlled smooth-stop roll glide for full rolling_fast_ready (9 ticks = 0.45 s: flip + settle). */
	public static final int AIM_ROLL_MOVE_TICKS = 9;
	public static final double AIM_ROLL_DISTANCE_FORWARD = 3.6D;
	public static final double AIM_ROLL_DISTANCE_SIDE = 4.2D;
	/**
	 * **主动装填**：播放作者的 `reload` 动画。空闲弹匣不会自动装填。
	 *
	 * <p>⚠️ 2026-10-14 新素材才有 `reload`（老素材是拿 `Focus_ready` 的头半段顶的，
	 * 那段 `change3` 从 x=-6/scale(0,1,1) 滑到 x=-1/scale(1,1,1) 正好是"插弹夹"）。
	 */
	public static final int RELOAD_TICKS = 34;
	/** Authored Veritas et Justitia close-combat reload clip length (1.5 s = 30 ticks). */
	public static final int VERITAS_RELOAD_TICKS = (int) Math.ceil(1.5D * 20.0D);

	public static int reloadTicks(PlayerEntity player) {
		return player != null && holdingGun(player)
				&& definition(player).id().equals(id("veritas_et_justitia"))
				? VERITAS_RELOAD_TICKS : RELOAD_TICKS;
	}
	public static final int SLIDE_TICKS = 16;         // 滑铲时长（越短越"唰"）
	/**
	 * 滑铲滑多远（格）+ 滑多久。用户 2026-10-12 二次要求："不够快也不够远"。
	 * 24 tick 拉到 16 tick，当前普通滑铲为 6 格；推进滑铲为 10 格。
	 * 位移按"离起点距离"封顶，所以按不按前进键都一样远（日志会打实测值）。
	 */
	public static final double SLIDE_DISTANCE = 6.0D;
	/** Maximum forward distance retained after cancelling a slide into focus. */
	public static final double SLIDE_FAST_FOCUS_MAX_DISTANCE = 2.0D;
	/**
	 * 滑铲收势长度。收势结束后回到 IDLE；若服务端仍标记为专注，则重新进入快速举枪。
	 */
	public static final int SLIDE_READY_TICKS = 14;
	/** Authored sliding-idle / sliding-run recovery clip duration (0.125 s = 2.5 ticks -> 3 ticks). */
	public static final int SLIDE_TO_IDLE_TICKS = 3;
	public static final int SLIDE_TO_RUN_TICKS = 3;
	/** Heavy cannon equip clip length (0.6667 s = 14 ticks), 0.40 s draw windup lock, and 0.40 s shoulder-settle cue tick. */
	public static final int EQUIP_TICKS = 14;
	public static final int EQUIP_FIRE_LOCK_TICKS = 8;
	public static final int EQUIP_SETTLE_SOUND_TICK = 8;
	public static final int BOLT_TICKS = 8;           // 拉栓(栓声)时长
	/** 专注连射窗口：两发间隔不超过该 tick 数时继续累积射速与伤害递增。 */
	public static final int COMBO_WINDOW = 60;
	/** 专注模式每发增加的热量。 */
	public static final float HEAT_PER_SHOT = 10.0F;
	public static final float HEAT_MAX = 100.0F;
	/** 非专注状态下每 tick 自然散热量；专注期间不自然冷却。 */
	public static final float HEAT_COOL = 0.25F;
	/**
	 * ⚠️ 2026-10-14 用户："弹速也不够快，应该是**瞬间就到**，然后在目标地点产生爆炸，枪炮/机炮那种感觉"。
	 * 所以从这里开始**没有飞行弹丸了**：开火 = 从枪口沿枪管方向打一条**射线**（hitscan），
	 * 立刻在命中点结算伤害 + 爆炸。{@link #HITSCAN_RANGE} 是射线的最大长度（格）。
	 */
	public static final double HITSCAN_RANGE = 96.0D;
	// 2026-10-17：`IMPACT_EXPLOSION_POWER`（命中点的小型非破坏爆炸）**已删除** —— 用户要求命中处
	// 不要 minecraft 原版爆炸特效/音效（`createExplosion` 会自动放原版爆炸云 + 爆炸声）。
	// 现在命中 = hitscan 直伤 + 击退 + 素材粒子（`energy_xplo` 等）+ 素材 `imp1` 命中声。
	public static final float BULLET_DAMAGE = 9.6F;

	// ---- 专注（架枪）状态 ----
	/**
	 * **退出专注的过门时长**（tick）：播作者的 `Focus_over`（1.0 秒，把炮从肩上放下来）——
	 * 用户 2026-10-16："按下进入专注模式，再次输入则退出并使用 Focus_over 动画"。
	 * 这段里状态是 {@link State#OVER}，播完 {@code tickAll} 就回 {@link State#IDLE}。
	 */
	/** Veritas Focus_over is 1.625 s; one extra tick renders its final key. */
	public static final int FOCUS_EXIT_TICKS =
			(int) Math.ceil(1.625D * 20.0D) + 1;
	/** Fortress Destroyer and Silent Storm Focus_over is 1.0 s. */
	public static final int FOCUS_EXIT_TICKS_SHORT =
			(int) Math.ceil(1.0D * 20.0D) + 1;
	/**
	 * **"缓慢"效果的放大器** —— 现在只绑两件事（用户 2026-10-17：
	 * "将缓慢效果绑定退出专注状态以及过热两种状态"）：
	 * <ol>
	 *   <li>**退出专注**（按 Z 解除 → 播 `Focus_over` 的那段时间）；</li>
	 *   <li>**过热**（包括"专注里打出最后一颗 → 进过热"）。</li>
	 * </ol>
	 * 专注**期间**因为输入被屏蔽，人本来就动不了，所以不再有"移动触发缓慢"这回事
	 * （2026-10-17 用户："清除关于专注状态下移动时给予缓慢的相关内容"）。
	 *
	 * <p>放大器 = 5：原版 HUD 显示的等级是"放大器+1"，所以 5 显示出来是**缓慢 6**。
	 *
	 * <p>⚠️ **为什么不是 10**（2026-10-17 反编译 combat_roll 查出来的硬冲突）：缓慢每级 −15% 乘算，
	 * 放大器 9（−150%）会把 `GENERIC_MOVEMENT_SPEED` 的最终值**压成负数**；而 combat_roll 的
	 * `RollManager#isRollAvailable(...)` 里明确有一条 `getAttributeValue(GENERIC_MOVEMENT_SPEED) > 0`
	 * —— 于是"缓慢 10"期间它会直接判定"你动不了"，**拒绝翻滚**（用户报的"翻滚未生效"就是这个原因）。
	 * 放大器 5（−90%）刚好留 10% 余量：人几乎走不动，但属性仍是正数、翻滚照常可用。
	 * 想更强就只能牺牲"翻滚能挣脱"这条 —— 两个要求在这个数值上互斥，取舍点就是这个常数。
	 */
	public static final int SLOW_ON_EXIT_AMPLIFIER = 5;
	/** 退出专注时的缓慢时长与当前枪械的 Focus_over 动画一致。 */
	public static int focusExitTicks(PlayerEntity player) {
		return definition(player).id()
				.equals(TkGun.id("veritas_et_justitia"))
						? FOCUS_EXIT_TICKS : FOCUS_EXIT_TICKS_SHORT;
	}
	/**
	 * **翻滚键自触发时的冲刺速度**（格/tick）：只在"combat_roll 这次没把玩家带走"时兜底用
	 * （见 `TkGunServer` 的 `GunRollPayload` 接收器）——过热期间它的翻滚常常起不来，
	 * 用户 2026-10-17 要求"检测到翻滚键 → 先清缓慢 → 瞬间触发翻滚"。
	 * 0.75 格/tick 约等于一次短冲刺（疾跑 0.28），摩擦会在几 tick 内把它收住。
	 */
	public static final double ROLL_DASH_SPEED = 0.75D;
	/** Extra launch speed for lateral rolls; forward/back rolls stay unchanged. */
	public static final double ROLL_SIDE_SPEED_MULTIPLIER = 1.5D;
	/** Heavy-cannon sprint-stop inertia: minimum accelerated sprint speed (blocks/tick) to trigger skid. */
	public static final double HEAVY_SPRINT_INERTIA_MIN_TRIGGER_SPEED = 0.24D;
	/** Initial brake speed relative to last accelerated sprint step. */
	public static final double HEAVY_SPRINT_INERTIA_START_SCALE = 0.80D;
	public static final double HEAVY_SPRINT_INERTIA_MIN_START_SPEED = 0.20D;
	public static final double HEAVY_SPRINT_INERTIA_MAX_SPEED = 0.36D;
	/** Exponential per-tick ground skid retention (~1.38 blocks over 10 ticks from 0.415 b/t). */
	public static final double HEAVY_SPRINT_INERTIA_DECAY = 0.78D;
	public static final double HEAVY_SPRINT_INERTIA_MIN_SPEED = 0.03D;
	public static final int HEAVY_SPRINT_INERTIA_MAX_TICKS = 11;
	/** Speed threshold to smoothly hand off to heavy-cannon walking when boost expires mid-run. */
	public static final double HEAVY_SPRINT_INERTIA_WALK_HANDOFF_SPEED = 0.165D;
	/** Approximate vanilla walk acceleration added inside travel() while holding WASD. */
	public static final double HEAVY_SPRINT_INERTIA_WALK_ACCEL_OFFSET = 0.075D;
	/** Minimum inertia speed that still kicks up leg friction smoke/dust particles. */
	public static final double HEAVY_SPRINT_INERTIA_DUST_MIN_SPEED = 0.055D;
	/**
	 * **专注里的递增曲线**（2026-10-15 用户："进入架枪状态之后，连续射击射速会越来越快、
	 * 伤害也会越来越高，然后就会过热"）。
	 *
	 * <p>每打一发 `ramp` +1（同一梭里连续打才算，停 {@link #COMBO_WINDOW} 就归零），
	 * 射速 = {@link #SHOT_CYCLE_TICKS} 按 ramp 递减到 {@link #FOCUS_CYCLE_MIN}，
	 * 伤害 = {@link #FOCUS_DAMAGE_START} + ramp × {@link #FOCUS_DAMAGE_STEP}，封顶
	 * {@link #FOCUS_DAMAGE_MAX}。**只有专注里才涨热**（腰射永远不过热，见 TkGunServer）。
	 */
	public static final int FOCUS_CYCLE_MIN = 5;
	/**
	 * **专注连射的递减步长**：每打一发，下一发的间隔减少 **0.25 秒**（= 5 tick），
	 * 减到 {@link #FOCUS_CYCLE_MIN}（0.25 秒）为止。
	 *
	 * <p>用户 2026-10-16："专注射击期间…可以按住左键全自动射击，每次射击间隔减少 0.25 秒"。
	 * 节奏 = {@code max(FOCUS_CYCLE_MIN, SHOT_CYCLE_TICKS - ramp × FOCUS_CYCLE_STEP)}：
	 * 第 1 发 20 tick（1.0s）→ 第 2 发 15 tick（0.75s）→ 第 3 发 10 tick（0.5s）
	 * → 第 4 发起 5 tick（0.25s）封顶。
	 */
	public static final int FOCUS_CYCLE_STEP = 5;
	public static final float FOCUS_DAMAGE_START = 1.0F;
	public static final float FOCUS_DAMAGE_STEP = 0.12F;
	public static final float FOCUS_DAMAGE_MAX = 2.0F;
	/**
	 * **子弹（看得见的弹丸）**：2026-10-15 用户给了 `粒子/bullet.png` ——"用这个去代表那个弹丸"。
	 * 伤害依旧是 hitscan（瞬时、服务端权威），这个实体只是**画面上飞出去的那颗子弹**
	 * （贴图 48x144 = 3 帧 48x48 循环），飞到头/撞到东西就消失。
	 */
	/** 速度：2.5 格/tick（50 格/秒）—— 看得见一道飞过去，又不至于"贴脸打看不见子弹"。 */
	public static final double BULLET_SPEED = 2.5D;
	public static final int BULLET_MAX_TICKS = 60;
	/** 最短存活 tick：打超近的目标时也要在大半个 tick 里露个面（不然等于没有子弹模型）。 */
	public static final int BULLET_MIN_TICKS = 2;
	/** 电浆弹（原霰弹/热流弹）：基础伤害 6，单枚扁平宽幅电浆波，射程 12 格，击中施加电浆燃烧；
	 *  普通目标 0.5x→1.0x（3→6），命中电浆燃烧目标直接从 1.0x（6）起步并在后程递增至最大伤害 3.0x（18），均向上取整。 */
	public static final float PLASMA_BASE_DAMAGE = 6.0F;
	public static final float PLASMA_BURNING_MAX_MULTIPLIER = 3.0F;
	public static final double GRAPESHOT_RANGE = 12.0D;
	/** 热流弹匀速飞行速度（1.5 格/tick = 30 格/秒，12 格射程固定 8 tick / 0.40 秒）。 */
	public static final double GRAPESHOT_SPEED = 1.5D;
	public static final double GRAPESHOT_SPEED_DECAY_PER_BLOCK = 1.0D;
	public static final int GRAPESHOT_FLIGHT_TICKS = grapeshotTravelTicks(GRAPESHOT_RANGE);
	/** 热流弹.bbmodel 半宽（14.5 px / 16 = 0.90625 格），向两侧各延伸 2 格形成扁平伤害区。 */
	public static final double GRAPESHOT_MODEL_HALF_WIDTH = 14.5D / 16.0D;
	public static final double GRAPESHOT_SIDE_EXTENSION = 2.0D;
	public static final double GRAPESHOT_FLAT_HALF_WIDTH =
			GRAPESHOT_MODEL_HALF_WIDTH + GRAPESHOT_SIDE_EXTENSION;
	/** 扁平伤害区域半厚（配合实体 AABB 投影，形成贴合模型的扁状热流切片）。 */
	public static final double GRAPESHOT_FLAT_HALF_HEIGHT = 0.35D;
	/** 伤害随飞行距离递增：近端 0.5x → 远端 1.0x（与原 1.0x → 0.5x 递减互为反转）。 */
	public static final float GRAPESHOT_MIN_DAMAGE_MULTIPLIER = 0.5F;
	/** 飞行进度超过 65% 进入尾段透明淡出，到达射程末端完全消失。 */
	public static final float GRAPESHOT_FADE_START_PROGRESS = 0.65F;
	public static final float GRAPESHOT_FOCUS_CYCLE_MULTIPLIER = 0.8F;
	/** 80% of the fixed hip-fire cadence, rounded to a whole server tick. */
	public static final int GRAPESHOT_FOCUS_CYCLE_TICKS =
			Math.max(1, Math.round(SHOT_CYCLE_TICKS * GRAPESHOT_FOCUS_CYCLE_MULTIPLIER));
	public static final double ROSE_QUARTZ_SPEED = 1.5D;
	public static final double ROSE_QUARTZ_GUIDANCE_RADIUS = 10.0D;
	public static final int ROSE_QUARTZ_LOCK_CONFIRM_TICKS = 3;
	public static final float ROSE_QUARTZ_MAX_TURN_DEG_PER_TICK = 25.0F;
	public static final float ROSE_QUARTZ_DAMAGE = 5.0F;

	/** Grapeshot keeps the shotgun's ramp while applying its 80% cadence modifier. */
	public static int grapeshotFocusCycleTicks(GunDefinition definition, int ramp) {
		return Math.max(1, Math.round(
				definition.focusCycleTicks(ramp) * GRAPESHOT_FOCUS_CYCLE_MULTIPLIER));
	}

	/** Starts at the shotgun's 80% cadence, then shortens with each consecutive focus shot. */
	public static int roseQuartzFocusCycleTicks(int ramp) {
		int normalCycle = Math.max(FOCUS_CYCLE_MIN,
				SHOT_CYCLE_TICKS - Math.max(0, ramp) * FOCUS_CYCLE_STEP);
		return Math.max(1, Math.round(normalCycle * GRAPESHOT_FOCUS_CYCLE_MULTIPLIER));
	}

	/** Uses smooth distance-based decay for flight and delayed damage timing. */
	public static int grapeshotTravelTicks(double distance) {
		double remaining = Math.max(0.0D, distance);
		double speed = GRAPESHOT_SPEED;
		double travelled = 0.0D;
		int ticks = 0;
		while (remaining > 1.0E-6D && ticks < BULLET_MAX_TICKS) {
			double step = Math.min(speed, remaining);
			remaining -= step;
			travelled += step;
			ticks++;
			speed = GRAPESHOT_SPEED * Math.pow(GRAPESHOT_SPEED_DECAY_PER_BLOCK, travelled);
		}
		return Math.max(1, ticks);
	}

	// ---- 枪口（子弹出来的地方）----
	// 模型里作者放了 locator 骨骼当枪口挂点（parent = gun，pivot = 模型坐标 0,10,-37）。
	// 下面三个数 = 按 GeckoLib 的骨骼变换链（`RenderUtil.prepMatrixForBone`）在
	// **七段射击动画的出伤帧**（t=0.0417s，七段完全一致）算出来的：
	//   前 2.675 格 / 模型 +x 方向 -0.250 格 / 高 0.601 格（都以脚底 y=0 为基准）。
	// 同一时刻枪管方向 ≈ 水平正前（上=-0.045，pitch -2.6°，当 0 处理）。
	// 模型 -z = 玩家面朝方向；模型 +x 在世界里 = (-cos yaw, 0, -sin yaw)。重算：tools\muzzle_offset_new.py
	// 2026-10-16 v4 素材重算（七段射击动画在出伤帧一致）：2.675/-0.250/0.601 → 2.733/-0.276/0.603。
	// （只影响"客户端没量到枪口"时的服务端兜底 —— 正常路径用的是客户端渲染时量的真实枪口；
	//   顺带记录：`Focus_shooting6` 那段的枪口偏到 X_hat=+0.335，是作者改动画时挪过，属素材侧差异。）
	public static final double MUZZLE_FORWARD = 2.733D;
	public static final double MUZZLE_SIDE = -0.276D;
	public static final double MUZZLE_HEIGHT = 0.603D;


	/**
	 * 第 shotIndex 发该播的动画名（1..10）。
	 * 1..3 -> Focus_shooting_extra；4..N-4 -> Focus_shooting1；N-3..N-2 -> Focus_shooting4；
	 * 倒数第二发 -> Focus_shooting6；最后一发 -> Focus_shooting7。
	 */
	public static String shotAnimation(int shotIndex) {
		return shotAnimation(shotIndex, SHOT_ANIM_MAX);
	}

	public static String shotAnimation(int shotIndex, int maxShotIndex) {
		int n = Math.max(1, Math.min(maxShotIndex, shotIndex));
		if (n <= 3) {
			return "Focus_shooting_extra";
		}
		if (n <= Math.max(3, maxShotIndex - 4)) {
			return "Focus_shooting1";
		}
		if (mergedFocusShot(n, maxShotIndex)) {
			return "Focus_shooting4";
		}
		return n < maxShotIndex ? "Focus_shooting6" : "Focus_shooting7";
	}

	/** Shots whose chain-phase animation is shared; offsets are applied at render time. */
	public static boolean mergedFocusShot(int shotIndex, int maxShotIndex) {
		return shotIndex > 3 && shotIndex < maxShotIndex - 1;
	}

	/** Holds the authored last frame after shots 4+, or Focus_hold during shots 1-3. */
	public static String focusHoldAnimation(int shotIndex) {
		return focusHoldAnimation(shotIndex, SHOT_ANIM_MAX);
	}

	public static String focusHoldAnimation(int shotIndex, int maxShotIndex) {
		return shotIndex <= 3 ? "Focus_hold" : shotAnimation(shotIndex, maxShotIndex);
	}

	/**
	 * 过载连射那段（只在 `/mechaniciancombat state <玩家> inspect` 调试里看）。
	 *
	 * <p>⚠️ 2026-10-15 素材 v3 把 `_22.5` / `_45` 仰角变体**全删了** —— 作者改成在动画里写
	 * Molang：`chest.rotation.x = -query.body_x_rotation / 3`（GeckoLib 支持 `query.body_x_rotation`，
	 * 会自己算）。所以动画名后面再也没有后缀，抬枪角度由素材自己决定。
	 */
	public static String overShootingAnimation() {
		return "Focus_over_shooting";
	}

	// ---- id ----
	private static final int ID_CACHE_MAX_SIZE = 2048;
	private static final ConcurrentHashMap<String, Identifier> ID_CACHE =
			new ConcurrentHashMap<>(256);

	public static Identifier id(String path) {
		Identifier cached = ID_CACHE.get(path);
		if (cached != null) {
			return cached;
		}
		Identifier created = Identifier.of(MOD_ID, path);
		if (ID_CACHE.size() < ID_CACHE_MAX_SIZE) {
			ID_CACHE.putIfAbsent(path, created);
		}
		return created;
	}

	/**
	 * The Warden profession treats the backpack core as the intrinsic energy
	 * source of a full suit. This is derived equipment state, not an item.
	 */
	public static void ensureWardenEnergyCore(
			net.minecraft.server.network.ServerPlayerEntity player) {
		if (player == null) {
			return;
		}
		com.tk.gun.item.BackpackPlatform.ensureDataCurrent(player);
		net.minecraft.item.ItemStack suit =
				player.getEquippedStack(
						net.minecraft.entity.EquipmentSlot.HEAD);
		if (!(suit.getItem()
				instanceof com.tk.gun.item.MechanicianUndersuitItem)
				|| !com.tk.gun.item.SuitProfessionRegistry
						.resolve(suit).intrinsicBackpackCore()) {
			return;
		}
		if (!com.tk.gun.item.BackpackUpgradeData.hasCore(suit)) {
			com.tk.gun.item.BackpackUpgradeData.setCore(suit, true);
			com.tk.gun.item.BackpackUpgradeData.setCoreSlot(suit, 0);
			com.tk.gun.item.BackpackPlatform.markSuitChanged(player);
		}
	}

	/** 开火声：素材 `枪击3.ogg`，服务端在每一发的出伤帧统一播放。 */
	public static final Identifier SND_SHOT3 = id("gunshot3");
	/** 切割弹专属开火声：素材 `枪击2.ogg`。 */
	public static final Identifier SND_SHOT2 = id("gunshot2");
	public static final Identifier SND_GRAPESHOT_FIRE = id("grapeshot_fire");
	public static final Identifier SND_GRAPESHOT_HIT = id("grapeshot_hit");
	public static final Identifier SND_CROSSBOW_FIRE = id("crossbow_fire");
	public static final Identifier SND_BOLT = id("bolt");         // 栓声.ogg
	/** Quiet Storm deploy cues authored in the updated rig. */
	public static final Identifier SND_TENDRIL_CLICKS4 = id("tendril_clicks_4");
	/** Extra reload cue at 0.17s in the updated rig. */
	public static final Identifier SND_NEARBY_CLOSEST2 = id("nearby_closest_2");
	public static final Identifier SND_DRY = id("dryfire");         // 原版空仓提示音
	/** Quiet Storm-only empty-chamber cue. */
	public static final Identifier SND_HEARTBEAT2 = id("heartbeat_2");
	public static final Identifier SND_VENT = id("vent");         // 散热.ogg
	public static final Identifier SND_ROLL = id("roll");         // 翻滚.ogg
	/** `弹匣.ogg`（v4 新给的：弹夹甩出/换弹时"啪"的一下）。 */
	public static final Identifier SND_MAG = id("mag");
	/** `换弹.ogg` / `换弹2.ogg`（v4 新给的两段换弹声）。 */
	public static final Identifier SND_RELOAD = id("reload1");
	public static final Identifier SND_RELOAD2 = id("reload2");
	/**
	 * `imp1.ogg` —— **弹头命中点**那一声（用户 2026-10-17："删除弹头击中后的 minecraft 原版爆炸特效及其
	 * 音效，并将声音替换为…sound 中的 imp1"）。
	 *
	 * <p>文件在 `assets/mechaniciancombat/sounds/imp1.ogg`（与素材原文件逐字节相同）、`sounds.json` 里注册成
	 * `mechaniciancombat:imp1`，**由服务端在命中点放** → 分发出去之后附近所有人都听得见。
	 */
	public static final Identifier SND_IMPACT = id("imp1");
	/** Veritas close-combat impact from the supplied hit.mp3. */
	public static final Identifier SND_MELEE_HIT = id("hit");
	public static final Identifier SND_CUTTING1 = id("cutting1");
	public static final Identifier SND_EXPLOSION1 = id("explosion1");
	public static final Identifier SND_ROSE_QUARTZ_HIT = id("rose_quartz_hit");
	/** 幽匿弹开火：素材 `音爆开火.ogg`。 */
	public static final Identifier SND_SONIC_SHOT = id("sonic_shot");
	/** 幽匿弹音爆粒子：素材 `音爆1.ogg`（坚守者 sonic_boom1 原始音效）。 */
	public static final Identifier SND_SONIC_BOOM = id("sonic_boom");
	/** Veritas heat vent: source asset `剑_过热.ogg`. */
	public static final Identifier SND_SWORD_HEAT = id("sword_heat");
	/** ATK_2 authored broadsword swing (`阔剑挥砍.ogg`). */
	public static final Identifier SND_CLAYMORE_SWING = id("claymore_swing");
	/** ATK_1 authored glaive slash (`glaive_slash-02.ogg`). */
	public static final Identifier SND_GLAIVE_SLASH2 = id("glaive_slash2");
	/** ATK_2/ATK_3 authored double-axe swing (`double_axe_swing-01.ogg`). */
	public static final Identifier SND_DOUBLE_AXE_SWING1 = id("double_axe_swing1");
	/** ATK_run authored slash (`slash.ogg`). */
	public static final Identifier SND_SLASH = id("slash");
	public static final Identifier SND_CURRENT = id("current");
	/** ATK_4 authored anchor slam (`anchor_slam-01.ogg`). */
	public static final Identifier SND_ANCHOR_SLAM1 = id("anchor_slam1");
	/** ATK_3_hold authored mace air swing (`smash_air1.ogg`). */
	public static final Identifier SND_SMASH_AIR1 = id("smash_air1");
	public static final Identifier SND_SMASH_AIR2 = id("smash_air2");
	public static final Identifier SND_SMASH_AIR3 = id("smash_air3");
	/** ATK_3 authored mace ground impact (`smash_ground1.ogg`). */
	public static final Identifier SND_SMASH_GROUND1 = id("smash_ground1");
	public static final Identifier SND_SMASH_GROUND_HEAVY = id("smash_ground_heavy");
	/** Updated fortress hit impact (`smash_ground4.ogg`). */
	public static final Identifier SND_SMASH_GROUND4 = id("smash_ground4");
	/** Authored thunder-hammer entity hit cue (`hammer_hit.ogg`). */
	public static final Identifier SND_HAMMER_HIT = id("hammer_hit");
	/** ATK_hold_over authored mace ground impact (`smash_ground3.ogg`). */
	public static final Identifier SND_SMASH_GROUND3 = id("smash_ground3");
	/** Updated Veritas close-combat impact cue (`smash_ground2.ogg`). */
	public static final Identifier SND_SMASH_GROUND2 = id("smash_ground2");
	/** Updated Veritas close-combat spark cue (`skill_spark.ogg`). */
	public static final Identifier SND_SKILL_SPARK = id("skill_spark");
	/** Kinetic Sword EX2 trigger cue (`breeze_idle_air4.ogg`). */
	public static final Identifier SND_BREEZE_IDLE_AIR4 = id("breeze_idle_air4");
	/** Kinetic Sword EX3 landing cue (`breeze_wind_burst2.ogg`). */
	public static final Identifier SND_BREEZE_WIND_BURST2 = id("breeze_wind_burst2");
	/** Kinetic Sword authored overhead slash cue. */
	public static final Identifier SND_GREAT_SWORD_SLASH = id("great_sword_slash");
	/** Updated ATK_3 0.375 s airflow cue, packaged as mono OGG. */
	public static final Identifier SND_MAGIC_WIND1 = id("magic_wind_1");
	/** Updated Veritas ATK_3_hold charge cue (`近战蓄力1.mp3`). */
	public static final Identifier SND_VERITAS_MELEE_CHARGE =
			id("veritas_melee_charge");
	/** Veritas focus magazine depletion cue (`枢德蹲射空仓.mp3`). */
	public static final Identifier SND_VERITAS_FOCUS_EMPTY =
			id("veritas_focus_empty");
	/** Mechanical missile-bay cold-launch cue (`机械声2.mp3`). */
	public static final Identifier SND_MISSILE_COLD_LAUNCH =
			id("missile_cold_launch");
	public static final Identifier SND_HUNTER_MECH3 =
			id("hunter_mech3");
	public static final Identifier SND_HUNTER_MECH4 =
			id("hunter_mech4");
	public static final Identifier SND_HUNTER_BOLT =
			id("hunter_bolt");
	public static final Identifier SND_HUNTER_BOLT3 =
			id("hunter_bolt3");
	public static final Identifier SND_HELMET_STEAM_HISS =
			id("helmet_steam_hiss");
	/** Armor dressing station charge cue authored by the updated station model. */
	public static final Identifier SND_ARMOR_DRESSING_CHARGE =
			id("armor_dressing_charge");
	/** Authored armor-station bolt cue (`栓_2.mp3`). */
	public static final Identifier SND_ARMOR_DRESSING_BOLT =
			id("armor_dressing_bolt");
	public static final Identifier SND_HELMET_MECH5 =
			id("helmet_mech5");
	public static final Identifier SND_HELMET_MECH3 =
			id("helmet_mech3");
	public static final Identifier SND_HELMET_MECH2 =
			id("helmet_mech2");
	public static final Identifier SND_HUNTER_TURRET_FIRE =
			id("hunter_turret_fire");
	/** Soul Anchor throw cue authored at 0.1667s in chain_skill.bbmodel. */
	public static final Identifier SND_CHAIN = id("chain");
	/** Backpack target acquisition cue. */
	public static final Identifier SND_BACKPACK_LOCK_ON = id("backpack_lock_on");
	/** Strider jump thruster ignition, synthesized loop, and flameout sounds. */
	public static final Identifier SND_THRUSTER_ACTIVATED = id("thruster_activated");
	public static final Identifier SND_THRUSTER_LOOP = id("thruster_loop");
	public static final Identifier SND_THRUSTER_OVER = id("thruster_over");
	/** 熔铁弩矢（三叉戟式弹药）开火声：素材 `枪击.ogg`。 */
	public static final Identifier SND_GUNSHOT = id("gunshot");
	/** Per-ammo heavy cannon launch sounds from `炮/sound/重炮`. */
	public static final Identifier SND_BOLT_FIRE = id("bolt_fire");
	public static final Identifier SND_CUTTING_BOLT_FIRE =
			id("cutting_bolt_fire");
	public static final Identifier SND_SCULK_BOLT_FIRE =
			id("sculk_bolt_fire");
	public static final Identifier SND_EXPLOSIVE_BOLT_FIRE =
			id("explosive_bolt_fire");
	public static final Identifier SND_ROSE_QUARTZ_BOLT_FIRE =
			id("rose_quartz_bolt_fire");
	public static final Identifier SND_ARMOR_PIERCING_BOLT_FIRE =
			id("armor_piercing_bolt_fire");
	public static final Identifier SND_MORTAR_FIRE =
			id("mortar_fire");

	/**
	 * **动画音效关键帧**里会出现的那几个名字 → 真音效（名字是导出脚本
	 * `tools/gen_geckolib_mech.py#SOUND_NAMES` 按作者在 bbmodel 里配的 ogg 起的）。
	 *
	 * <p>客户端只把这个**名字**报给服务端（{@link com.tk.gun.net.GunSoundPayload}），服务端查这张表去放 ——
	 * 这样附近所有人都听得见（用户 2026-10-17："将音频文件加入 mod 中使旁观者也能听见"）。
	 *
	 * <p>`shot` / `shot2` 等开火关键帧**不在**表里：每发的炮声由服务端在**出伤帧**放
	 * （`TkGunServer#playShotSound`），
	 * 客户端不重复报。`steam`（滑铲摩擦）当年借的是散热音，音量音高沿用当时那套。
	 */
	public record KeyframeSound(Identifier id, float volume, float pitch) {
	}

	public static final Map<String, KeyframeSound> KEYFRAME_SOUNDS = Map.ofEntries(
			Map.entry("bolt", new KeyframeSound(SND_BOLT, 1.0F, 1.0F)),       // 栓声.ogg
			Map.entry("reload", new KeyframeSound(SND_RELOAD, 1.0F, 1.0F)),   // 换弹.ogg
			Map.entry("gunshot3", new KeyframeSound(SND_SHOT3, 1.4F, 1.0F)),  // 枪击3.ogg
			Map.entry("reload2", new KeyframeSound(SND_RELOAD2, 1.0F, 1.0F)), // 换弹2.ogg
			Map.entry("vent", new KeyframeSound(SND_VENT, 1.0F, 1.0F)),       // 散热.ogg
			Map.entry("mag", new KeyframeSound(SND_MAG, 1.0F, 1.0F)),         // 弹匣.ogg
			Map.entry("empty", new KeyframeSound(SND_DRY, 1.0F, 1.0F)),
			Map.entry("roll", new KeyframeSound(SND_ROLL, 0.9F, 1.0F)),       // 翻滚.ogg
			Map.entry("steam", new KeyframeSound(SND_VENT, 0.6F, 1.2F)),      // 滑铲摩擦
			Map.entry("glaive_slash02",
					new KeyframeSound(SND_GLAIVE_SLASH2, 1.0F, 1.0F)),
			Map.entry("double_axe_swing01",
					new KeyframeSound(SND_DOUBLE_AXE_SWING1, 1.0F, 1.0F)),
			Map.entry("slash", new KeyframeSound(SND_SLASH, 1.0F, 1.0F)),
			Map.entry("current",
					new KeyframeSound(SND_CURRENT, 1.0F, 1.0F)),
			Map.entry("claymore_swing",
					new KeyframeSound(SND_CLAYMORE_SWING, 1.0F, 1.0F)),
			Map.entry("steamhiss03.mp3",
					new KeyframeSound(SND_HELMET_STEAM_HISS, 1.0F, 1.0F)),
			Map.entry("2", new KeyframeSound(SND_RELOAD2, 1.0F, 1.0F)),
			Map.entry("4.mp3",
					new KeyframeSound(SND_HUNTER_MECH4, 1.0F, 1.0F)),
			Map.entry("_2.mp3",
					new KeyframeSound(SND_ARMOR_DRESSING_BOLT, 1.0F, 1.0F)),
			Map.entry("_3.mp3",
					new KeyframeSound(SND_HUNTER_BOLT3, 1.0F, 1.0F)),
			Map.entry("charge.mp3",
					new KeyframeSound(SND_ARMOR_DRESSING_CHARGE, 1.0F, 1.0F)),
			Map.entry("imp1", new KeyframeSound(SND_IMPACT, 1.0F, 1.0F)),
			Map.entry("1", new KeyframeSound(SND_SMASH_AIR1, 1.0F, 1.0F)),
			Map.entry("1.mp3",
					new KeyframeSound(SND_VERITAS_MELEE_CHARGE, 1.0F, 1.0F)),
			Map.entry("3.mp3",
					new KeyframeSound(SND_HUNTER_MECH3, 1.0F, 1.0F)),
			Map.entry(".mp3",
					new KeyframeSound(SND_VERITAS_FOCUS_EMPTY, 1.0F, 1.0F)),
			Map.entry("veritas_focus_empty",
					new KeyframeSound(SND_VERITAS_FOCUS_EMPTY, 1.0F, 1.0F)),
			Map.entry("anchor_slam01",
					new KeyframeSound(SND_ANCHOR_SLAM1, 1.0F, 1.0F)),
			Map.entry("smash_air1",
					new KeyframeSound(SND_SMASH_AIR1, 1.0F, 1.0F)),
			Map.entry("smash_air2",
					new KeyframeSound(SND_SMASH_AIR2, 1.0F, 1.0F)),
			Map.entry("smash_air3",
					new KeyframeSound(SND_SMASH_AIR3, 1.0F, 1.0F)),
			Map.entry("smash_ground1",
					new KeyframeSound(SND_SMASH_GROUND1, 1.0F, 1.0F)),
			Map.entry("smash_ground3",
					new KeyframeSound(SND_SMASH_GROUND3, 1.0F, 1.0F)),
			Map.entry("smash_ground2",
					new KeyframeSound(SND_SMASH_GROUND2, 1.0F, 1.0F)),
			Map.entry("skill_spark",
					new KeyframeSound(SND_SKILL_SPARK, 2.0F, 1.0F)),
			Map.entry("great_sword_slash",
					new KeyframeSound(SND_GREAT_SWORD_SLASH, 1.0F, 1.0F)),
			Map.entry("magic_wind_1.mp3",
					new KeyframeSound(SND_MAGIC_WIND1, 1.0F, 1.0F)),
			Map.entry("smash_ground_heavy",
					new KeyframeSound(SND_SMASH_GROUND_HEAVY, 1.0F, 1.0F)),
			Map.entry("smash_ground4",
					new KeyframeSound(SND_SMASH_GROUND4, 1.0F, 1.0F)),
			Map.entry("explosion1",
					new KeyframeSound(SND_EXPLOSION1, 1.0F, 1.0F)),
			Map.entry("mortar_fire",
					new KeyframeSound(SND_MORTAR_FIRE, 1.4F, 1.0F)));

	/** 一个玩家**同一个 tick 里**最多让服务端放几声关键帧音（防改包刷屏；正常最多 2 声）。 */
	public static final int KEYFRAME_SOUNDS_PER_TICK = 6;

	// ---- 物品判定：注册的物品本体（服务端/客户端都认）----
	private static volatile java.util.function.Predicate<PlayerEntity> clientHeavyGunResolver =
			player -> false;
	private static volatile java.util.function.Predicate<PlayerEntity> serverHeavyGunResolver =
			player -> false;

	public static void setClientHeavyGunResolver(
			java.util.function.Predicate<PlayerEntity> resolver) {
		clientHeavyGunResolver = resolver != null ? resolver : player -> false;
	}

	public static void setServerHeavyGunResolver(
			java.util.function.Predicate<PlayerEntity> resolver) {
		serverHeavyGunResolver = resolver != null ? resolver : player -> false;
	}

	public static boolean isGun(ItemStack stack) {
		return !stack.isEmpty() && stack.getItem() instanceof com.tk.gun.item.BowgunItem;
	}

	/** True only for the 3 heavy cannons (Fortress / Silent Storm / Veritas) stored in offhand. */
	public static boolean isHeavyCannon(ItemStack stack) {
		return isGun(stack) && !isMeleeWeapon(stack);
	}

	/** True when the player has a heavy cannon in the offhand slot and the gun stance is active. */
	public static boolean isHeavyGunActive(PlayerEntity player) {
		if (player == null || !isHeavyCannon(player.getOffHandStack())) {
			return false;
		}
		return player.getWorld().isClient
				? clientHeavyGunResolver.test(player)
				: serverHeavyGunResolver.test(player);
	}

	/** Returns the currently active weapon stack (offhand heavy cannon when active, else mainhand melee). */
	public static ItemStack activeWeaponStack(PlayerEntity player) {
		if (player == null) {
			return ItemStack.EMPTY;
		}
		if (isHeavyGunActive(player)) {
			return player.getOffHandStack();
		}
		ItemStack main = player.getMainHandStack();
		return isMeleeWeapon(main) ? main : ItemStack.EMPTY;
	}

	/** True when the player is holding right-click aim on their active weapon hand. */
	public static boolean isUsingActiveGun(PlayerEntity player) {
		if (player == null || !player.isUsingItem()) {
			return false;
		}
		if (isHeavyGunActive(player)) {
			return player.getActiveHand() == net.minecraft.util.Hand.OFF_HAND;
		}
		return isMeleeWeapon(player.getMainHandStack())
				&& player.getActiveHand() == net.minecraft.util.Hand.MAIN_HAND;
	}

	public static boolean isKineticSword(ItemStack stack) {
		GunDefinition definition = GunRegistry.get(stack);
		return definition != null
				&& definition.id().equals(id("kinetic_sword"));
	}

	public static boolean isKineticSword(PlayerEntity player) {
		return player != null && !isHeavyGunActive(player)
				&& isKineticSword(player.getMainHandStack());
	}

	public static boolean isThunderHammer(ItemStack stack) {
		GunDefinition definition = GunRegistry.get(stack);
		return definition != null
				&& definition.id().equals(id("thunder_hammer"));
	}

	public static boolean isThunderHammer(PlayerEntity player) {
		return player != null && !isHeavyGunActive(player)
				&& isThunderHammer(player.getMainHandStack());
	}

	public static boolean isBasicCombatWeapon(PlayerEntity player) {
		return isKineticSword(player) || isThunderHammer(player);
	}

	public static boolean isMeleeWeapon(ItemStack stack) {
		GunDefinition definition = GunRegistry.get(stack);
		return definition != null && definition.meleeOnly();
	}

	public static boolean isMeleeWeapon(PlayerEntity player) {
		return player != null && !isHeavyGunActive(player)
				&& isMeleeWeapon(player.getMainHandStack());
	}

	public static boolean supportsManualMelee(ItemStack stack) {
		GunDefinition definition = GunRegistry.get(stack);
		return definition != null && (definition.meleeOnly()
				|| definition.id().equals(id("veritas_et_justitia")));
	}

	public static GunDefinition definition(ItemStack stack) {
		GunDefinition definition = GunRegistry.get(stack);
		return definition == null ? FortressDestroyerGun.DEFINITION : definition;
	}

	public static GunDefinition definition(PlayerEntity player) {
		if (player == null) {
			return FortressDestroyerGun.DEFINITION;
		}
		if (isHeavyGunActive(player)) {
			return definition(player.getOffHandStack());
		}
		if (isMeleeWeapon(player.getMainHandStack())) {
			return definition(player.getMainHandStack());
		}
		if (isHeavyCannon(player.getOffHandStack())) {
			return definition(player.getOffHandStack());
		}
		return definition(player.getMainHandStack());
	}

	public static boolean holdingGun(PlayerEntity player) {
		return player != null
				&& (isHeavyGunActive(player)
						|| isMeleeWeapon(player.getMainHandStack()));
	}

	private TkGun() {
	}
}
