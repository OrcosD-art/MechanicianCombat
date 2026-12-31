package com.tk.gun.client.rig;

import com.tk.gun.TkGun;
import com.tk.gun.TkGunParticles;
import com.tk.gun.client.ThunderHammerParticleEvents;
import com.tk.gun.client.GunClientState;
import com.tk.gun.client.GunCamera;
import com.tk.gun.client.TkGunClient;
import com.tk.gun.client.WarBannerSkillClientState;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 用 GeckoLib 播 711 那套**作者原始**动画的玩家 rig（不再走 playeranimator）。
 *
 * <p>为什么换：playeranimator 只能做旋转 + bend，**不支持骨骼位移/缩放**，而作者这套动画
 * 大量依赖 position（下蹲 -8、架枪的位移）和 scale（枪口焰/速度线的显隐）——
 * 表现就是用户说的"玩家高度不变化、没有坐下架枪、关节不对"。GeckoLib 这些全支持，
 * 而且是拿 bbmodel 里作者原封不动的动画（骨名 = geo 骨名），不用做任何重定向。
 *
 * <p>动画名与 {@code assets/mechaniciancombat/animations/entity/bowgun_rig.animation.json} 里的键一一对应。
 */
public final class BowgunRig implements GeoReplacedEntity {
	/** 无操作后继续保留腰射上半身姿势的 tick 数（3 秒）。 */
	/** playerId → 最近一次持枪/移动/开火操作的 world tick。 */

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final AbstractClientPlayerEntity player;
	private double rigIntegratedTick = 0.0D;
	private double closeEffectIntegratedTick = 0.0D;

	public double rigIntegratedTick() {
		return fullBodyAnimationName != null
				? fullBodyIntegratedTick : rigIntegratedTick;
	}

	private double fullBodyIntegratedTick = 0.0D;
	private String activeLowerClip;
	private String defaultUpperClip;
	private String fullBodyAnimationName;
	private String lastFullBodyPlayed;
	private int pendingControllerTransition = 1;
	private int fullBodyTransitionTicks = 0;
	private int fullBodyResetSeq = 0;
	private int appliedFullBodyResetSeq = 0;

	/** Grounded locomotion clips that execute orthogonally on Layer 1 (lower) + Layer 2 (upper). */
	private static final Set<String> SPLIT_LOCOMOTION_BASES = Set.of(
			"idle", "idle-gallop",
			"walk_front", "walk_back", "walk_left", "walk_right", "run",
			"GS_walk_front", "GS_walk_back", "GS_walk_left", "GS_walk_right", "GS_run");

	public double closeEffectIntegratedTick() {
		return closeEffectIntegratedTick;
	}

	public BowgunRig(AbstractClientPlayerEntity player) {
		this.player = player;
	}

	public AbstractClientPlayerEntity player() {
		return player;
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
		// Layer 1 (lower): Permanent lower-body locomotion (body + leg_left + leg_right).
		// Evaluates frame intent once; split locomotion runs on Layer 1 + Layer 2,
		// while true full-body states hand off exclusively to Layer 3 (fullbody).
		registrar.add(new AnimationController<>(this, "rig", 1, this::pick) {
			private double lastRawTick = Double.NaN;
			private double integratedTick = 0.0D;

			@Override
			public AnimationController<BowgunRig> transitionLength(int transitionLength) {
				pendingControllerTransition = transitionLength;
				return super.transitionLength(transitionLength);
			}

			@Override
			protected double adjustTick(double tick) {
				if (this.shouldResetTick) {
					if (getAnimationState() != State.STOPPED) {
						this.tickOffset = tick;
					}
					this.shouldResetTick = false;
					this.lastRawTick = tick;
					this.integratedTick = 0.0D;
					rigIntegratedTick = 0.0D;
					return 0.0D;
				}
				double speed = Math.max(0.0D, getAnimationSpeed());
				if (Double.isNaN(this.lastRawTick) || tick < this.lastRawTick) {
					this.lastRawTick = tick;
					this.integratedTick = Math.max(0.0D, tick - this.tickOffset) * speed;
					rigIntegratedTick = this.integratedTick;
					return this.integratedTick;
				}
				double dt = tick - this.lastRawTick;
				this.lastRawTick = tick;
				this.integratedTick += dt * speed;
				rigIntegratedTick = this.integratedTick;
				return this.integratedTick;
			}
		}
				.setAnimationSpeedHandler(rig -> {
					double speed = lowerAnimationSpeed();
					if (fullBodyAnimationName == null) {
						logSwitch(currentAnimationName, speed);
					}
					return speed;
				})
				.setSoundKeyframeHandler(event -> { })
				.setCustomInstructionKeyframeHandler(event -> { })
				.setParticleKeyframeHandler(event -> { }));
		// Layer 2 (upper): Permanent upper-body pose layer (chest + head + arms + weapon).
		// Never STOPs during split locomotion (falls back to *_upper / idle_upper),
		// eliminating GeckoLib STOP bone-reset artifacts; yields cleanly only when
		// Layer 3 (fullbody) or Soul Anchor takes full-body ownership.
		registrar.add(new AnimationController<>(this, "upper", 1, this::pickUpper) {
			private double lastRawTick = Double.NaN;
			private double integratedTick = 0.0D;

			@Override
			protected double adjustTick(double tick) {
				if (this.shouldResetTick) {
					if (getAnimationState() != State.STOPPED) {
						this.tickOffset = tick;
					}
					this.shouldResetTick = false;
					this.lastRawTick = tick;
					this.integratedTick = 0.0D;
					return 0.0D;
				}
				double speed = Math.max(0.0D, getAnimationSpeed());
				if (Double.isNaN(this.lastRawTick) || tick < this.lastRawTick) {
					this.lastRawTick = tick;
					this.integratedTick = Math.max(0.0D, tick - this.tickOffset) * speed;
					return this.integratedTick;
				}
				double dt = tick - this.lastRawTick;
				this.lastRawTick = tick;
				this.integratedTick += dt * speed;
				return this.integratedTick;
			}
		}
				.setAnimationSpeedHandler(rig -> upperAnimationSpeed())
				.setSoundKeyframeHandler(this::onUpperSoundKeyframe)
				.setCustomInstructionKeyframeHandler(event -> { })
				.setParticleKeyframeHandler(this::onParticleKeyframe));
		// Layer 3 (fullbody): Registered AFTER lower + upper so full-body combat,
		// melee combos, focus/overheat, rolls, slides, and airborne jumps/falls
		// cleanly override the entire skeleton with unified hitstop & sound/FX clocks.
		registrar.add(new AnimationController<>(this, "fullbody", 1, this::pickFullBody) {
			private double lastRawTick = Double.NaN;
			private double integratedTick = 0.0D;

			@Override
			protected double adjustTick(double tick) {
				if (this.shouldResetTick) {
					if (getAnimationState() != State.STOPPED) {
						this.tickOffset = tick;
					}
					this.shouldResetTick = false;
					this.lastRawTick = tick;
					this.integratedTick = 0.0D;
					fullBodyIntegratedTick = 0.0D;
					return 0.0D;
				}
				double speed = Math.max(0.0D, getAnimationSpeed());
				if (Double.isNaN(this.lastRawTick) || tick < this.lastRawTick) {
					this.lastRawTick = tick;
					this.integratedTick = Math.max(0.0D, tick - this.tickOffset) * speed;
					fullBodyIntegratedTick = this.integratedTick;
					return this.integratedTick;
				}
				double dt = tick - this.lastRawTick;
				this.lastRawTick = tick;
				this.integratedTick += dt * speed;
				fullBodyIntegratedTick = this.integratedTick;
				return this.integratedTick;
			}
		}
				.setAnimationSpeedHandler(rig -> {
					double speed = animationSpeed();
					if (fullBodyAnimationName != null) {
						logSwitch(fullBodyAnimationName, speed);
					}
					return speed;
				})
				.setSoundKeyframeHandler(this::onSoundKeyframe)
				.setCustomInstructionKeyframeHandler(this::onCustomKeyframe)
				.setParticleKeyframeHandler(this::onParticleKeyframe));
		// New guns may only author deploy/stow clips for their own gun subtree. This
		// overlay keeps the gun at the correct terminal pose while inherited body,
		// locomotion and shooting animations continue to play.
		registrar.add(new AnimationController<>(this, "gun_pose", 0, this::pickGunPose)
				.setSoundKeyframeHandler(event -> { })
				.setCustomInstructionKeyframeHandler(event -> { })
				.setParticleKeyframeHandler(event -> { }));
		// ⚠️ 2026-10-17 **"hands" 控制器已删除**（用户："撤销关于双手 / 身体切分 + 多段旋转的效果"）。
		// 原因见 `pickUpper` 里的注释：那条控制器在换弹时会 STOP，把 `reload_upper` 的手臂动作复位掉。
		// **第三组：每根弹壳各一个控制器**（用户 2026-10-17："将资源文件夹中的 shells 组（原名 bone2）
		// 下所有动画单独渲染，否则会出现连射是弹壳动画未落地被下一个射击动画覆盖的问题"）。
		//
		// 为什么必须分开：作者的每发动画只写**同一根** `shell` 骨，抛壳全程 0.875 秒，而连射最快
		// 0.25 秒一发 —— 下一发一重播，"这一段没有通道的骨骼"就被拉回初始位，弹壳"啪"地回弹夹。
		// 现在每根弹壳（shell..shell7）**各自一个控制器**、各自播自己的 `shell_eject_<k>`：
		// 后注册的控制器按骨骼覆盖 rig 那条（所以主射击动画里那根 `shell` 通道不再说话），
		// 而 7 个控制器之间互不干扰 → 每根弹壳的抛出都能跑完自己那 0.875 秒。
		// 导出脚本（`derive_shell_animations`）已经给每根弹壳生成了 `shell_eject_<k>` / `shell_hold_<k>`。
		for (int i = 0; i < SHELL_COUNT; i++) {
			final int idx = i;
			registrar.add(new AnimationController<>(this, "shell" + (i + 1), 0,
					state -> pickShell(state, idx))
					// 弹壳只负责骨骼运动；音效与 timeline 仍由主射击动画处理。
					.setSoundKeyframeHandler(event -> { })
					.setCustomInstructionKeyframeHandler(event -> { })
					.setParticleKeyframeHandler(event -> { }));
		}
		// Close-combat effect planes use their own controller and effect clock.
		registrar.add(new AnimationController<BowgunRig>(this, "close_effects", 0,
				this::pickCloseCombatEffects) {
			private double lastRawTick = Double.NaN;
			private double integratedTick = 0.0D;

			@Override
			protected double adjustTick(double tick) {
				if (this.shouldResetTick) {
					if (getAnimationState() != State.STOPPED) {
						this.tickOffset = tick;
					}
					this.shouldResetTick = false;
					this.lastRawTick = tick;
					this.integratedTick = 0.0D;
					closeEffectIntegratedTick = 0.0D;
					return 0.0D;
				}
				double speed = Math.max(0.0D, getAnimationSpeed());
				if (Double.isNaN(this.lastRawTick) || tick < this.lastRawTick) {
					this.lastRawTick = tick;
					this.integratedTick = Math.max(0.0D, tick - this.tickOffset) * speed;
					closeEffectIntegratedTick = this.integratedTick;
					return this.integratedTick;
				}
				double dt = tick - this.lastRawTick;
				this.lastRawTick = tick;
				this.integratedTick += dt * speed;
				closeEffectIntegratedTick = this.integratedTick;
				return this.integratedTick;
			}
		}
				.setAnimationSpeedHandler(rig -> closeEffectAnimationSpeed())
				.setSoundKeyframeHandler(event -> { })
				.setCustomInstructionKeyframeHandler(event -> { })
				.setParticleKeyframeHandler(event -> { }));
		// The Soul Anchor clips only author the body parts they need.  Register
		// them last so their authored channels override locomotion while every
		// bone without a channel keeps the normal idle/walk/run pose.
		registrar.add(new AnimationController<>(this, "soul_anchor_skill", 0,
				this::pickSoulAnchorSkill)
				.setAnimationSpeedHandler(rig -> 1.0D)
				.setSoundKeyframeHandler(event -> { })
				.setCustomInstructionKeyframeHandler(event -> { })
				.setParticleKeyframeHandler(event -> { }));
	}

	private PlayState pickCloseCombatEffects(
			AnimationState<BowgunRig> state) {
		Entity effectEntity = entityOf(state);
		String active = upperName;
		if (active == null || active.isBlank()) {
			active = currentAnimationName;
		}
		if (active == null) {
			return PlayState.STOP;
		}
		if (effectEntity != null) {
			String previous = LAST_CLOSE_EFFECT_ANIMATION.put(
					effectEntity.getId(), active);
			if ((active.startsWith("ATK_")
					|| active.startsWith("close_effect_"))
					&& !active.equals(previous)) {
				com.tk.gun.client.SkillSparkParticle.clearForEntity(
						effectEntity.getId());
			}
		}
		if (active.endsWith("_upper")) {
			active = active.substring(0, active.length() - "_upper".length());
		}
		boolean veritasRollEffect = isRollClip(active)
				&& effectEntity instanceof net.minecraft.entity.player.PlayerEntity p
				&& TkGun.definition(p).id().equals(TkGun.id("veritas_et_justitia"));
		if (!veritasRollEffect
				&& !"ATK_1".equals(active) && !"ATK_2".equals(active)
				&& !"ATK_3".equals(active) && !"ATK_3-2".equals(active)
				&& !"ATK_run".equals(active) && !"ATK_run-1".equals(active)
				&& !"ATK_EX-Strike".equals(active)) {
			return PlayState.STOP;
		}
		return state.setAndContinue(rawFor("close_effect_" + active));
	}

	private static final Map<Integer, String> LAST_CLOSE_EFFECT_ANIMATION =
			new ConcurrentHashMap<>();

	/**
	 * Spawns the authored particle effect at the model's locator. The current source
	 * places `particles` on `Overheat` at 0.25 seconds.
	 */
	private void onParticleKeyframe(
			software.bernie.geckolib.animation.keyframe.event.ParticleKeyframeEvent<BowgunRig> event) {
		String effect = event.getKeyframeData().getEffect();
		if (effect == null || player == null || player.getWorld() == null) {
			return;
		}
		boolean stage34Impact = "thunder_big".equals(effect)
				&& TkGun.isThunderHammerSlamAnimation(currentAnimationName);
		if (!stage34Impact
				&& ("thunder".equals(effect) || "thunder_big".equals(effect))
				&& currentAnimationName != null
				&& currentAnimationName.startsWith("GH-EX_ATK")) {
			// The release clips still contain a locator hit-lightning keyframe.
			// Keep the hold clip's authored locator lightning, but suppress the
			// release duplicate because the server emits it at the hit position.
			return;
		}
		if (ThunderHammerParticleEvents.play(player, effect,
				event.getKeyframeData().getLocator())) {
			return;
		}
		if ("energy_converge".equals(effect)) {
			String locatorName = event.getKeyframeData().getLocator();
			String attachedLocator = locatorName == null ? "aim" : locatorName;
			net.minecraft.util.math.Vec3d locator = "aim".equals(attachedLocator)
					? BowgunRigRenderer.aimPosition(player.getId())
					: BowgunRigRenderer.locatorPosition(player.getId());
			if (locator != null) {
				if (!com.tk.gun.client.EnergyParticle.spawnAttached(
						player, locator, attachedLocator)) {
					player.getWorld().addParticle(TkGunParticles.ENERGY_CONVERGE,
							locator.x, locator.y, locator.z,
							0.0D, 0.0D, 0.0D);
				}
			}
			return;
		}
		if ("energy_xplo".equals(effect)) {
			String locatorName = event.getKeyframeData().getLocator();
			net.minecraft.util.math.Vec3d locator = "aim".equals(locatorName)
					? BowgunRigRenderer.aimPosition(player.getId())
					: BowgunRigRenderer.locatorPosition(player.getId());
			if (locator != null) {
				player.getWorld().addParticle(TkGunParticles.ENERGY_XPLO,
						locator.x, locator.y, locator.z, 0.0D, 0.0D, 0.0D);
			}
			return;
		}
		if ("skill_spark".equals(effect)) {
			String locatorName = event.getKeyframeData().getLocator();
			String attachedLocator = locatorName == null ? "aim" : locatorName;
			net.minecraft.util.math.Vec3d locator = "aim".equals(attachedLocator)
					? BowgunRigRenderer.aimPosition(player.getId())
					: BowgunRigRenderer.locatorPosition(player.getId());
			if (locator != null) {
				if (TkGun.definition(player).id().equals(
						TkGun.id("veritas_et_justitia"))) {
					com.tk.gun.client.KineticSwordSparkClientState.spawn(
							player, locator, attachedLocator);
				} else if (!com.tk.gun.client.SkillSparkParticle
						.spawnAttached(player, locator, attachedLocator,
								activeAnimation())) {
					TkGun.LOGGER.warn(
							"[mechaniciancombat] skill_spark attached factory unavailable");
				}
			}
			return;
		}
		if ("round_attack".equals(effect)) {
			net.minecraft.util.math.Vec3d locator =
					BowgunRigRenderer.e1Position(player.getId());
			if (locator == null) {
				locator = player.getPos().add(0.0D, 0.0625D, 0.0D);
			}
			com.tk.gun.client.RoundAttackClientState.spawn(
					player, locator, activeAnimation());
			return;
		}
		if ("cyclone".equals(effect)) {
			net.minecraft.util.math.Vec3d locator =
					BowgunRigRenderer.e1Position(player.getId());
			if (locator != null) {
				com.tk.gun.client.CycloneClientState.spawn(
						player, locator, activeAnimation());
			}
			return;
		}
		if ("thunder".equals(effect)) {
			String locatorName = event.getKeyframeData().getLocator();
			net.minecraft.util.math.Vec3d locator = "aim".equals(locatorName)
					? BowgunRigRenderer.aimPosition(player.getId())
					: BowgunRigRenderer.locatorPosition(player.getId());
			if (locator == null) {
				locator = player.getPos().add(0.0D, 1.0D, 0.0D)
						.add(player.getRotationVec(1.0F).multiply(1.5D));
			}
			player.getWorld().addParticle(TkGunParticles.THUNDER,
					locator.x, locator.y, locator.z, 0.0D, 0.0D, 0.0D);
			if (TkGun.definition(player).id()
					.equals(TkGun.id("veritas_et_justitia"))) {
				net.minecraft.util.math.Vec3d e1 =
						BowgunRigRenderer.e1Position(player.getId());
				if (e1 == null) {
					e1 = player.getPos().add(0.0D, 0.0625D, 0.0D);
				}
				com.tk.gun.client.CycloneClientState.spawn(
						player, e1, activeAnimation());
			}
			TkGun.LOGGER.info("[mechaniciancombat] Veritas thunder+cyclone particle -> {}（玩家 {}）",
					locatorName, player.getName().getString());
			return;
		}
		if ("thunder_big".equals(effect)) {
			// Anchor the final EX slam FX (thunder_big + round_attack + dust pillar)
			// directly to the player's ground landing position rather than the distant
			// weapon-tip locator bone.
			net.minecraft.util.math.Vec3d landingPos = player.getPos();
			ThunderHammerParticleEvents.emitVeritasExGroundImpact(player, landingPos);
			TkGun.LOGGER.info("[mechaniciancombat] Veritas EX ground impact (thunder_big+round_attack+dust) at player landing ({}, {}, {})（玩家 {}）",
					String.format(java.util.Locale.ROOT, "%.2f", landingPos.x),
					String.format(java.util.Locale.ROOT, "%.2f", landingPos.y),
					String.format(java.util.Locale.ROOT, "%.2f", landingPos.z),
					player.getName().getString());
			return;
		}
		if ("flash".equals(effect)) {
			String locatorName = event.getKeyframeData().getLocator();
			net.minecraft.util.math.Vec3d locator = "aim".equals(locatorName)
					? BowgunRigRenderer.aimPosition(player.getId())
					: BowgunRigRenderer.locatorPosition(player.getId());
			if (locator != null) {
				player.getWorld().addParticle(TkGunParticles.FLASH,
						locator.x, locator.y, locator.z,
						0.0D, 0.0D, 0.0D);
				TkGun.LOGGER.info("[mechaniciancombat] Veritas flash particle -> locator（玩家 {}）",
						player.getName().getString());
			}
			return;
		}
		if ("particles".equals(effect)) {
			net.minecraft.util.math.Vec3d locator =
					BowgunRigRenderer.locatorPosition(player.getId());
			if (locator != null) {
				boolean quietStorm = TkGun.definition(player).id()
						.equals(TkGun.id("abyssal_ancient_cannon"));
				if (quietStorm) {
					com.tk.gun.client.LocatorShriekBurst.start(player.getId(),
							com.tk.gun.client.LocatorShriekBurst.Source.GUN, locator);
				} else if (TkGun.definition(player).id()
						.equals(TkGun.id("veritas_et_justitia"))) {
					// Veritas overheat audio is emitted once by startOverheat.
					// Do not replay the old vent cue from this particle keyframe.
				} else {
					if (!com.tk.gun.client.HeatVentParticle.spawnAttached(player, locator)) {
						player.getWorld().addParticle(TkGunParticles.HEAT_VENT,
								locator.x, locator.y, locator.z, 0.0D, 0.02D, 0.0D);
					}
				}
				TkGun.LOGGER.info("[mechaniciancombat] 动画粒子关键帧 -> locator（玩家 {}）",
						player.getName().getString());
			}
		}
	}

	/**
	 * 素材里作者在动画上埋了音效关键帧（`Focus_shooting*` 的 0.0417s = `ding`、`roll` = `roll`、
	 * `sliding` 的 0.25s = `steam`）。GeckoLib 不注册 handler 就只打一句 WARN 什么都不放。
	 *
	 * <p>2026-10-16 素材 v4 起，这些关键帧在导出时被**改名成我们认识的音效名**
	 * （`tools/gen_geckolib_mech.py` 的 `postprocess_animations`，按作者配的 ogg 文件对）：
	 * `shot` / `shot2` / `mag` / `reload` / `reload2` / `empty` / `vent` / `bolt` / `roll` / `steam`。
	 *
	 * <p>这里按我们自己的时机安排（**避免和"服务端已经放过的音"重复**）：
	 * <ul>
	 *   <li>`shot` / `shot2` / `empty` —— **跳过**：每发的炮声由服务端在**出伤帧**放
	 *       （`TkGunServer.playShotSound()` 还要叠原版低频/金属层），客户端再放一遍就是双份。</li>
	 *   <li>`reload` / `reload2` / `mag` / `bolt` —— **跳过**：这几声全在服务端的状态机时机上放
	 *       （`TkGunServer.reload` / `ejectMag` / `boltAt`），服务端放**附近所有人都能听见**，
	 *       客户端放只有自己听得见 —— 两份一起响还会互相打架。</li>
	 *   <li>`roll` / `steam` —— 这俩服务端没放，照作者意图由客户端补上（滑铲/翻滚是纯动作表现）。</li>
	 *   <li>Quiet Storm deploy cues and the added reload cue forward their authored
	 *       names to the server so nearby players hear one broadcast copy.</li>
	 * </ul>
	 */
	private void onSoundKeyframe(
			software.bernie.geckolib.animation.keyframe.event.SoundKeyframeEvent<BowgunRig> event) {
		String key = event.getKeyframeData().getSound();
		if (key == null) {
			return;
		}
		// ⚠️ 只报**本地玩家自己**的关键帧：这套 rig 是所有手持弩炮的玩家共用的渲染器/控制器，
		// 别人的关键帧会被服务端当成"**我们**放了这一声"放到我们身上。别人那一声应该由**他们的客户端**
		// 报给服务端、服务端再广播给我们 —— 这正是本轮（关键帧音改走服务端）要的机制。
		if (player == null
				|| player != net.minecraft.client.MinecraftClient.getInstance().player) {
			return;
		}
		// ★ **专注那几段：照模型引用的音频放**（用户 2026-10-17："将专注相关的音效替换为…模型所引用的
		//   音频"），而且改**由服务端广播**（"…使旁观者也能听见"）——时间仍是作者埋的关键帧时间。
		if (reportFocusSoundKeyframe(key)) {
			return;
		}
		if (SERVER_TIMED_SOUND_KEYS.contains(key)) {
			return;
		}
		switch (key) {
				case "roll" -> {
					if (!"rolling_fast_ready".equals(currentAnimationName)) {
						TkGunClient.sendSoundKeyframe(key);
					}
				}
				case "steam" -> TkGunClient.sendSoundKeyframe(key);
			default -> {
				if (VERBOSE_DEMO) {
					TkGun.LOGGER.info("[mechaniciancombat] 动画音效关键帧 {}（服务端那边会放同名音，客户端不重复）", key);
				}
			}
		}
	}

	/** Normal melee clips run on the upper controller, so forward only their authored cues. */
	private void onUpperSoundKeyframe(
			software.bernie.geckolib.animation.keyframe.event.SoundKeyframeEvent<BowgunRig> event) {
		String key = event.getKeyframeData().getSound();
		if (key == null || upperName == null) {
			return;
		}
		String upperBase = upperName.endsWith("_upper")
				? upperName.substring(0, upperName.length() - "_upper".length())
				: upperName;
		if (SERVER_TIMED_SOUND_KEYS.contains(key)) {
			return;
		}
		if (!MELEE_SOUND_ANIMS.contains(upperBase)) {
			return;
		}
		// All close-combat clips are scheduled by the authoritative server
		// timeline so client animation-layer timing cannot drop their sounds.
	}

	private static final Set<String> MELEE_SOUND_ANIMS =
			Set.of("ATK_1", "ATK_2", "ATK_3", "ATK_3-2", "ATK_run-1",
					"ATK_EX-ready", "ATK_3-EX-ready", "ATK_EX_hold", "ATK_EX-Strike",
					"ATK_run_SP-Load", "roll_SP-Load", "ATK_1_SP-Load", "ATK_2_SP-Load",
					"ATK_3_SP-Load", "ATK_EX-Strike_SP-Load",
					"ATK_SP", "ATK_SP2");
	/** Played by the server timeline so split animation layers cannot drop them. */
	private static final Set<String> SERVER_TIMED_SOUND_KEYS =
			Set.of("tendril_clicks_4", "nearby_closest_2");
	/** Melee clips that must leave leg ownership to the locomotion controller. */
	private static final Set<String> MELEE_UPPER_ANIMS = Set.of(
			"ATK_1",
			"ATK_run_SP-Load", "roll_SP-Load", "ATK_1_SP-Load", "ATK_2_SP-Load",
			"ATK_3_SP-Load", "ATK_EX-Strike_SP-Load",
			"SP-Load_to_idle");
	private static final Set<String> MELEE_LOWER_BASES = Set.of(
			"ATK_2",
			"ATK_3", "ATK_3-2",
			"ATK_run-1",
			"ATK_EX-ready", "ATK_3-EX-ready", "ATK_EX_hold",
			"ATK_EX-Strike",
			"ATK_run_SP-Load", "roll_SP-Load", "ATK_1_SP-Load", "ATK_2_SP-Load",
			"ATK_3_SP-Load", "ATK_EX-Strike_SP-Load",
			"SP-Load_to_idle",
			"ATK_SP_windup", "ATK_SP2_chain", "ATK_SP_chain");

	/** **专注那几段**（"照模型引用的音频放"的动画名，见 {@link #reportFocusSoundKeyframe}）。 */
	private static final Set<String> FOCUS_SOUND_ANIMS = Set.of(
			"Focus_ready", "Focus_over",
			"Focus_shooting1", "Focus_shooting4", "Focus_shooting6", "Focus_shooting7",
			"Focus_shooting_extra",
			"Focus_over_shooting", "Overheat");

	/**
	 * **专注相关的音效 = 作者在模型里配的那几个音频**（用户 2026-10-17："将专注相关的音效替换为
	 * …模型所引用的音频"）。
	 *
	 * <p>做法是**信关键帧**：这几段动画在 bbmodel 里就配着音效关键帧（导出时按 `SOUND_NAMES` 换成
	 * 我们认的名字，见 `tools/gen_geckolib_mech.py#postprocess_animations`），GeckoLib 到点就叫这里 ——
	 * **时间就是作者埋的那个时间**，动画倍速（进专注 0.83x / 快档 2x / 滑铲抢枪 3x）会自动跟着缩放，
	 * 不用在 Java 里手写一堆偏移。
	 *
	 * <p>模型引用的全部（`Focus_*` / `Overheat`）：
	 * <pre>
	 * Focus_ready            0.25s   tendril_clicks_4
	 * fast_ready             0.0833s 栓声
	 * Focus_over             0.25s 换弹 + 0.375s 换弹2      ← 以前这里**一声都没有**
	 * Focus_shooting[2..7]   0.0417s 开火关键帧（**跳过**：服务端在出伤帧统一放枪击3）
	 * Focus_shooting7        0.1667s 空弹仓（专注弹匣最后一发的卸匣动作）
	 * Focus_over_shooting    0.0417s…2.5s 开火关键帧 ×10（跳过）+ 2.5833s 弹匣 + 3.0s 散热
	 * Overheat               0.4167s 散热
	 * </pre>
	 *
	 * <p>服务端那边对应的"原版 / 合成"音已经删掉（`startFocus` 的原版铁砧 + 压低音高的栓声、
	 * `startSlideBrace` 的栓声、`startOverheat` 的原版灭火声与那声即时 `vent`），所以不会打架。
	 * `shot2` 照旧跳过 —— 每发的炮声由服务端在**出伤帧**统一放。
	 *
	 * <p>**放音交给服务端**（用户 2026-10-17："将音频文件加入 mod 中使旁观者也能听见"）：这里只把
	 * 关键帧的**名字**报上去（{@link com.tk.gun.net.GunSoundPayload}），服务端查
	 * {@code TkGun#KEYFRAME_SOUNDS} 在玩家位置放 —— `ServerWorld#playSound` 会广播给范围内所有玩家，
	 * **自己也会收到那一份**，所以客户端这边不再本地补一声。音量/音高随表走（素材原样 1.0/1.0）。
	 *
	 * @return true = 这一声归这里管（调用方别再走下面的 switch）
	 */
	private boolean reportFocusSoundKeyframe(String key) {
		if (!FOCUS_SOUND_ANIMS.contains(currentAnimationName)) {
			return false;
		}
		if ("bolt".equals(key)
				&& ("Focus_ready".equals(currentAnimationName)
						|| "sliding_fast_ready".equals(currentAnimationName)
						|| "rolling_fast_ready".equals(currentAnimationName)
						|| "rolling_fast_ready_settle".equals(currentAnimationName))) {
			// All focus-deploy clips (AIM / AIM_FAST / AIM_SLIDE / AIM_ROLL) and
			// SLIDE_READY emit their deploy cue once from the authoritative server
			// timeline (st.aimSoundAt / startSlideReady), including Quiet Storm's
			// dedicated tendril cue. Never double-report the authored bolt keyframe.
			return true;
		}
		if ("shot".equals(key) || "shot2".equals(key)) {
			// Every shot sound is emitted once by the authoritative server at
			// the projectile release frame.
			return true;
		}
		if ("empty".equals(key)
				&& "Focus_shooting7".equals(currentAnimationName)
				&& player != null
				&& TkGun.definition(player).id()
						.equals(TkGun.id("veritas_et_justitia"))) {
			// startOverheat already broadcasts the dedicated Veritas empty-mag
			// cue; do not also play the generic authored keyframe.
			return true;
		}
		if ("vent".equals(key) && "Overheat".equals(currentAnimationName)
				&& player != null
				&& TkGun.definition(player).id()
						.equals(TkGun.id("veritas_et_justitia"))) {
			return true;
		}
		// 只认表里那几个名字（`TkGun#KEYFRAME_SOUNDS`，服务端用同一张表查）——`shot`/`shot2` 不在表里：
		// 那两声由服务端在**出伤帧**放，客户端不报。
		if (!TkGun.KEYFRAME_SOUNDS.containsKey(key)) {
			return false;
		}
		// **报给服务端去放**（用户 2026-10-17："将音频文件加入 mod 中使旁观者也能听见"）：
		// 时间仍是这里的关键帧时间，但 `ServerWorld#playSound` 会广播给范围内所有玩家 ——
		// **连自己也会收到那一份**，所以客户端这边不要再补一声（补了就是双份）。
		return reportServerSoundKeyframe(key);
	}

	private static boolean reportServerSoundKeyframe(String key) {
		if (!TkGun.KEYFRAME_SOUNDS.containsKey(key)) {
			return false;
		}
		TkGunClient.sendSoundKeyframe(key);
		return true;
	}

	/** 最近一次 pick 选的动画名 + 打日志用（验收"待机=idle / 部署快慢 / 开火"看客户端日志即可）。 */
	private String currentAnimationName = "-";
	private String previousAnimationName = "-";
	private double currentAnimationTick;
	/** Soul Anchor is an additive player-only layer, not the locomotion clip. */
	private String soulAnchorSkillName;
	private long baseAnchorRevision = -1L;

	/** 当前 rig 控制器在播哪一段（渲染器判"这段要不要跟随视角"要用）。 */
	public String currentAnimation() {
		return currentAnimationName;
	}

	public double currentAnimationTick() {
		return currentAnimationTick;
	}

	/** Animation layers affecting the current player's body in this GeckoLib render pass. */
	public java.util.Set<String> currentPlayerPoseAnimations() {
		java.util.Set<String> names = new java.util.LinkedHashSet<>();
		if (fullBodyAnimationName != null && !fullBodyAnimationName.isBlank()) {
			names.add(fullBodyAnimationName);
		} else {
			if (activeLowerClip != null && !activeLowerClip.isBlank()) {
				names.add(activeLowerClip);
			} else if (currentAnimationName != null && !currentAnimationName.isBlank()) {
				names.add(currentAnimationName);
			}
			if (upperName != null && !upperName.isBlank()) {
				names.add(upperName);
			}
		}
		if (soulAnchorSkillName != null && !soulAnchorSkillName.isBlank()) {
			names.add(soulAnchorSkillName);
		}
		return names;
	}

	public String currentUpperAnimation() {
		return fullBodyAnimationName != null ? null : upperName;
	}

	public String activeAnimation() {
		if (soulAnchorSkillName != null && !soulAnchorSkillName.isBlank()) {
			return soulAnchorSkillName;
		}
		if (fullBodyAnimationName != null && !fullBodyAnimationName.isBlank()) {
			return fullBodyAnimationName;
		}
		return upperName != null && !upperName.isBlank()
				? upperName : currentAnimationName;
	}

	private String lastLogged = "";
	/** 演示模式（`-Dmechaniciancombat.demo=1`）才打这类诊断日志。 */
	private static final boolean VERBOSE_DEMO =
			System.getProperty("mechaniciancombat.demo") != null || System.getProperty("mechaniciancombat.verbose") != null;

	private void logSwitch(String name, double speed) {
		if (VERBOSE_DEMO) {
			String line = name + "（倍速 " + speed + "）";
			if (!line.equals(lastLogged)) {
				lastLogged = line;
				TkGun.LOGGER.info("[mechaniciancombat] rig -> {}", line);
			}
			return;
		}
		if (!name.equals(lastLogged)) {
			lastLogged = name;
			TkGun.LOGGER.info("[mechaniciancombat] rig -> {}", name);
		}
	}

	private int kineticRunTransitionUntil = -1;
	private int kineticRunBackIdleUntil = -1;
	private int kineticBackIdleShotSeq = Integer.MIN_VALUE;
	private boolean kineticWasRunning;
	/** Authored Thunder Hammer idle_to_run length: 0.25 s = 5 client ticks. */
	private static final int THUNDER_HAMMER_RUN_ENTRY_TICKS = 5;
	private static final int THUNDER_HAMMER_GALLOP_ENTRY_TICKS = 5;
	private static final int THUNDER_HAMMER_GALLOP_EXIT_TICKS = 8;
	private static final int THUNDER_HAMMER_GALLOP_RUN_TICKS = 3;
	private int hammerGallopEnterUntil = -1;
	private int hammerGallopExitUntil = -1;
	private boolean hammerGallopWanted;
	private boolean hammerGallopFromRun;
	private boolean hammerGallopToRun;
	private int kineticRunStartTick = -1;
	private int kineticRunBackIdleCooldownUntil = -1;
	private int lastSkillJumpShotSeq = Integer.MIN_VALUE;
	private int lastKineticRunEntrySeq = Integer.MIN_VALUE;
	/** Blend window (ticks) when handing off from fast-focus deploy into Focus_hold. */
	private static final int FAST_FOCUS_TO_HOLD_BLEND_TICKS = 3;
	private int fastFocusHoldBlendUntil = -1;

	/**
	 * The Kinetic Sword leap and its landing recovery belong exclusively to
	 * the base controller. Clear any stale sprint-start/stop bridge, optionally
	 * preserving {@code kineticWasRunning} so landing from a boosted sprint jump
	 * into {@code GS_run} cannot replay {@code idle_to_run}.
	 */
	private void resetKineticRunAnimationBridges() {
		resetKineticRunAnimationBridges(false);
	}

	private void resetKineticRunAnimationBridges(boolean keepSprintPose) {
		kineticRunTransitionUntil = -1;
		kineticRunBackIdleUntil = -1;
		kineticWasRunning = keepSprintPose;
		hammerGallopEnterUntil = -1;
		hammerGallopExitUntil = -1;
		hammerGallopWanted = false;
		hammerGallopFromRun = false;
		hammerGallopToRun = false;
		kineticRunStartTick = keepSprintPose ? TkGunClient.ticks() - 3 : -1;
		kineticRunBackIdleCooldownUntil = -1;
	}

	private String thunderHammerGallopUpperAnimation() {
		int now = TkGunClient.ticks();
		if (now < hammerGallopEnterUntil) {
			return hammerGallopFromRun
					? "GS_run_to_idle-gallop"
					: "idle_to_idle-gallop";
		}
		if (now < hammerGallopExitUntil) {
			return hammerGallopToRun
					? "idle-gallop_to_run"
					: "idle-gallop_to_idle";
		}
		return null;
	}

	private static final int RECOVERY_TO_MOVE_BLEND_TICKS = 4;
	private static final int RECOVERY_EARLY_EXIT_TAIL_TICKS = 2;

	private static boolean isRecoveryAnimation(String name) {
		if (name == null || name.isEmpty()) {
			return false;
		}
		return name.endsWith("_back-idle")
				|| name.endsWith("_to_idle")
				|| name.endsWith("-to_idle")
				|| "Focus_over".equals(name)
				|| "Mortar_over".equals(name)
				|| "Overheat".equals(name)
				|| "fall_back-idle".equals(name)
				|| "run_fall_back-idle".equals(name);
	}

	private static boolean isMovingLocomotion(String name) {
		if (name == null || name.isEmpty()) {
			return false;
		}
		return name.startsWith("walk_")
				|| name.startsWith("GS_walk_")
				|| "run".equals(name)
				|| "GS_run".equals(name)
				|| "veritas_accelerated_run".equals(name)
				|| "idle-gallop".equals(name);
	}

	private static boolean isKineticSwordEulerWrapExit(String clip) {
		return "GS_ATK_2_back-idle".equals(clip)
				|| "GS_ATK_4_back-idle".equals(clip)
				|| "GS_ATK_6_back-idle".equals(clip)
				|| "run_fall_back-idle".equals(clip)
				|| "GS_run_back-idle".equals(clip)
				|| "idle_to_run".equals(clip)
				|| "run_fall_back-run".equals(clip);
	}

	private int locomotionTransitionTicks(String next) {
		if (next != null && next.equals(currentAnimationName)) {
			return 0;
		}
		if (isKineticSwordEulerWrapExit(currentAnimationName)) {
			return 0;
		}
		if ("fall_lower".equals(next) || "fall_lower".equals(currentAnimationName)) {
			return 2;
		}
		if (isMovingLocomotion(next) && isRecoveryAnimation(currentAnimationName)) {
			return RECOVERY_TO_MOVE_BLEND_TICKS;
		}
		return 1;
	}

	private static boolean canEarlyExitRecovery(GunClientState.Entry entry,
												Entity entity) {
		if (entry == null || !(entity instanceof net.minecraft.entity.player.PlayerEntity player)
				|| !player.isOnGround()) {
			return false;
		}
		if (entry.total <= 0
				|| entry.total - entry.elapsed > RECOVERY_EARLY_EXIT_TAIL_TICKS) {
			return false;
		}
		int id = player.getId();
		return TkGunClient.hasMovementInput(id) || TkGunClient.isMoving(id);
	}

	private static String defaultUpperForBase(String base) {
		if (base == null) {
			return "idle_upper";
		}
		if (base.startsWith("walk_")) {
			return "idle_upper";
		}
		return base + "_upper";
	}

	private void requestFullBodyReset() {
		fullBodyResetSeq++;
	}

	/**
	 * 3-Layer Orthogonal router:
	 * - Grounded locomotion bases & explicit {@code *_lower} clips run on Layer 1 ({@code rig})
	 *   paired with permanent Layer 2 ({@code upper}), while Layer 3 ({@code fullbody}) yields.
	 * - All true full-body combat/air/focus/roll/slide clips hand off exclusively to Layer 3.
	 */
	private PlayState play(AnimationState<BowgunRig> state, String name) {
		if (!name.equals(currentAnimationName)) {
			previousAnimationName = currentAnimationName;
		}
		currentAnimationName = name;
		if (SPLIT_LOCOMOTION_BASES.contains(name)) {
			fullBodyAnimationName = null;
			activeLowerClip = name + "_lower";
			defaultUpperClip = defaultUpperForBase(name);
			return state.setAndContinue(rawFor(activeLowerClip));
		}
		if (name.endsWith("_lower")) {
			fullBodyAnimationName = null;
			activeLowerClip = name;
			defaultUpperClip = "idle_upper";
			return state.setAndContinue(rawFor(name));
		}
		activeLowerClip = null;
		defaultUpperClip = null;
		fullBodyAnimationName = name;
		fullBodyTransitionTicks = pendingControllerTransition;
		return PlayState.STOP;
	}

	/** Layer 3 exclusive full-body controller (registered after Layer 1 lower + Layer 2 upper). */
	private PlayState pickFullBody(AnimationState<BowgunRig> state) {
		recoverStoppedController(state);
		String clip = fullBodyAnimationName;
		if (clip == null || clip.isBlank()) {
			lastFullBodyPlayed = null;
			return PlayState.STOP;
		}
		AnimationController<BowgunRig> controller = state.getController();
		boolean resetRequested = appliedFullBodyResetSeq != fullBodyResetSeq;
		boolean changed = !clip.equals(lastFullBodyPlayed);
		boolean waking = lastFullBodyPlayed == null
				|| controller.getAnimationState() == AnimationController.State.STOPPED;
		controller.transitionLength(waking ? 0 : fullBodyTransitionTicks);
		if (resetRequested) {
			appliedFullBodyResetSeq = fullBodyResetSeq;
			lastFullBodyPlayed = clip;
			controller.forceAnimationReset();
			return state.setAndContinue(RawAnimation.begin().thenPlayAndHold(clip));
		}
		if (changed) {
			lastFullBodyPlayed = clip;
		}
		return state.setAndContinue(rawFor(clip));
	}

	private PlayState pickKineticSword(AnimationState<BowgunRig> state,
			GunClientState.Entry entry) {
		currentAnimationTick = state.getAnimationTick();
		Entity entity = entityOf(state);
		if (!(entity instanceof net.minecraft.entity.player.PlayerEntity player)) {
			return play(state, "idle");
		}
		if (entry != null && entry.state == TkGun.State.FALL_ATTACK) {
			resetKineticRunAnimationBridges(entry.kineticSwordRunJump);
			state.getController().transitionLength(0);
			return play(state, entry.kineticSwordRunJump ? "GS_run_fall" : "GS_ATK_6_EX2");
		}
		if (entry != null && entry.state == TkGun.State.SKILL_JUMP) {
			resetKineticRunAnimationBridges(entry.kineticSwordRunJump);
			if (entry.shotSeq != lastSkillJumpShotSeq) {
				lastSkillJumpShotSeq = entry.shotSeq;
				requestFullBodyReset();
				state.getController().forceAnimationReset();
			}
			state.getController().transitionLength(0);
			return play(state, GunClientState.kineticSwordJumpAnimation(
					entity.getId(), entry.kineticSwordRunJump));
		}
		if (entry != null && entry.state == TkGun.State.MELEE) {
			if (entry.meleeReturning && canEarlyExitRecovery(entry, player)) {
				// Tail early-exit: player is already moving during the last 2 ticks
				// of recovery, so crossfade smoothly into walk/run instead of snapping.
				resetKineticRunAnimationBridges();
			} else {
				if (entry.meleeReturning) {
					resetKineticRunAnimationBridges();
				}
				boolean enteringBackIdle = false;
				int step = Math.max(1, Math.min(6, entry.shotIndex));
				String name = entry.meleeReturning
						? TkGun.kineticSwordBackIdleAnimation(
								step, entry.kineticSwordSpecial)
						: entry.kineticSwordAccelerationAttack
								? "GS_run_ATK"
								: entry.kineticSwordSpecial > 0
										? TkGun.kineticSwordSpecialAnimation(
												entry.kineticSwordSpecial)
										: "GS_ATK_" + step;
				if (entry.meleeReturning && name.endsWith("_back-idle")) {
					if (entry.shotSeq == kineticBackIdleShotSeq) {
						state.getController().transitionLength(0);
						return PlayState.CONTINUE;
					}
					kineticBackIdleShotSeq = entry.shotSeq;
					enteringBackIdle = true;
					TkGun.LOGGER.info(
							"[mechaniciancombat] kinetic sword back-idle begin {} seq={} player={}",
							name, entry.shotSeq, player.getName().getString());
				}
				entry.lastMeleeAnimation = name;
				// Every Kinetic Sword *_back-idle@0 matches its attack tail to 0.00 deg
				// in 3D space (some across a 360-deg Z branch); always use 0-tick handoff
				// to prevent 1-tick Euler unwind spins on GS_ATK_1/3/5_back-idle.
				state.getController().transitionLength(0);
				return play(state, name);
			}
		}
		if (entry != null && entry.state == TkGun.State.ROLL
				&& GunClientState.dashing(entity.getId())) {
			resetKineticRunAnimationBridges(true);
			if (entry.shotSeq != lastKineticRunEntrySeq) {
				lastKineticRunEntrySeq = entry.shotSeq;
				requestFullBodyReset();
				state.getController().forceAnimationReset();
			}
			state.getController().transitionLength(0);
			return play(state, "idle_to_run");
		}
		if (entry != null && entry.state == TkGun.State.IDLE
				&& player.isOnGround()
				&& TkGunClient.ticks() < entry.kineticSwordLandingIdleUntil) {
			GunClientState.meleeAirborneDescent(entity.getId(), 0.0D, true);
			boolean keepRunning = entry.kineticSwordLandingFromRunJump
					&& (TkGunClient.hasMovementInput(entity.getId())
							|| player.isSprinting()
							|| GunClientState.dashing(entity.getId()));
			boolean earlyExitLanding = !keepRunning
					&& entry.kineticSwordLandingIdleUntil - TkGunClient.ticks()
							<= RECOVERY_EARLY_EXIT_TAIL_TICKS
					&& (TkGunClient.hasMovementInput(entity.getId())
							|| TkGunClient.isMoving(entity.getId()));
			if (!earlyExitLanding) {
				resetKineticRunAnimationBridges(entry.kineticSwordLandingFromRunJump);
				state.getController().transitionLength(0);
				String landClip = keepRunning
						? "run_fall_back-run"
						: entry.kineticSwordLandingFromRunJump
								? "run_fall_back-idle" : "fall_back-idle";
				return play(state, landClip);
			}
			resetKineticRunAnimationBridges(entry.kineticSwordLandingFromRunJump);
		}
		if (player.isOnGround()) {
			GunClientState.meleeAirborneDescent(entity.getId(), 0.0D, true);
		}
		if (!player.isOnGround()) {
			boolean boostedAir = entry != null
					&& (entry.kineticSwordRunJump
							|| GunClientState.dashing(entity.getId()));
			resetKineticRunAnimationBridges(boostedAir);
			state.getController().transitionLength(0);
			return play(state,
					GunClientState.kineticSwordJumpAnimation(
							entity.getId(), boostedAir));
		}
		String walk = TkGunClient.walkAnimation(entity.getId());
		boolean hasInput = TkGunClient.hasMovementInput(entity.getId());
		boolean moving = TkGunClient.isMoving(entity.getId()) || hasInput;
		boolean sprintInput = player.isSprinting();
		boolean chainReady =
				com.tk.gun.client.SoulAnchorSkillClientState
						.ready(entity.getId());
		net.minecraft.client.MinecraftClient client =
				net.minecraft.client.MinecraftClient.getInstance();
		boolean localPlayer = entity == client.player;
		boolean dashActive = GunClientState.dashing(entity.getId());
		if (chainReady) {
			// While chain-ready, the authored four-way walk set owns the legs
			// unless boosted dash is active.
			sprintInput = false;
		}
		double speed = player.getVelocity().horizontalLength();
		double runSpeedThreshold = kineticWasRunning ? 0.18D : 0.25D;
		boolean dashForwardRun = chainReady
				&& dashActive
				&& "run".equals(walk);
		// For the local player, releasing movement keys immediately stops sprint
		// and prevents friction coasting from falling into GS_walk_front after
		// GS_run_back-idle has already returned the upper body to idle.
		boolean canLocomote = !localPlayer || hasInput;
		boolean running = (!chainReady || dashForwardRun)
				&& (canLocomote || dashForwardRun) && moving
				&& dashActive
				&& (walk != null && "run".equals(walk)
						|| sprintInput || speed >= runSpeedThreshold);
		int nowTicks = TkGunClient.ticks();
		if (running && !kineticWasRunning) {
			kineticRunStartTick = nowTicks;
			kineticRunTransitionUntil = -1;
			kineticRunBackIdleUntil = -1;
		}
		if (!running && kineticWasRunning) {
			kineticRunTransitionUntil = -1;
			if (kineticRunStartTick >= 0
					&& nowTicks - kineticRunStartTick >= 3
					&& nowTicks >= kineticRunBackIdleCooldownUntil) {
				kineticRunBackIdleUntil = nowTicks + 6;
				kineticRunBackIdleCooldownUntil = nowTicks + 8;
			}
			if (localPlayer && !hasInput) {
				TkGunClient.clearMovingHold(entity.getId());
			}
			kineticRunStartTick = -1;
		}
		kineticWasRunning = running;
		if (running) {
			state.getController().transitionLength(
					locomotionTransitionTicks("GS_run"));
			return play(state, "GS_run");
		}
		boolean allowWalk = localPlayer
				? hasInput
				: (nowTicks >= kineticRunBackIdleUntil || speed >= 0.14D);
		if (allowWalk && walk != null && walk.startsWith("walk_")) {
			String directional = "GS_" + walk;
			state.getController().transitionLength(
					locomotionTransitionTicks(directional));
			return play(state, directional);
		}
		state.getController().transitionLength(
				isKineticSwordEulerWrapExit(currentAnimationName) ? 0 : 1);
		return play(state, "idle");
	}

	private PlayState pickThunderHammer(AnimationState<BowgunRig> state,
			GunClientState.Entry entry) {
		currentAnimationTick = state.getAnimationTick();
		Entity entity = entityOf(state);
		if (!(entity instanceof net.minecraft.entity.player.PlayerEntity player)) {
			return play(state, "idle");
		}
		if (entry != null && entry.state == TkGun.State.MELEE) {
			boolean hammerReturning = entry.meleeReturning
					|| entry.thunderHammerExReturning;
			if (hammerReturning && canEarlyExitRecovery(entry, player)) {
				resetKineticRunAnimationBridges();
			} else {
				int step = Math.max(1, Math.min(4, entry.shotIndex));
				String name;
				if (entry.thunderHammerExReturning) {
					name = entry.thunderHammerExStage <= 2
							? "GH_ATK_1_back-idle"
							: "GS_ATK_EX_stage4_back-idle";
				} else if (entry.thunderHammerExHolding) {
					name = TkGun.thunderHammerExEntryAnimation(step);
				} else if (entry.thunderHammerExAttack) {
					name = TkGun.thunderHammerExAttackAnimation(
							entry.thunderHammerExStage);
				} else {
					name = entry.meleeReturning
							? "GH_ATK_" + step + "_back-idle"
							: "GH_ATK_" + step;
				}
				entry.lastMeleeAnimation = name;
				boolean fromFallAttack = "GH-EX_ATK_fall_slam".equals(name)
						&& ("fall-attack".equals(currentAnimationName)
								|| "GS_run_fall-attack".equals(currentAnimationName));
				state.getController().transitionLength(fromFallAttack ? 2 : 0);
				return play(state, name);
			}
		}
		if (entry != null && entry.state == TkGun.State.FALL_ATTACK) {
			resetKineticRunAnimationBridges(entry.kineticSwordRunJump);
			if (player.isOnGround()
					&& !GunClientState.isMeleeJumpThrusterActive(entity.getId())) {
				// 2-tick blend into GH-EX_ATK_fall_slam smooths the leg delta from
				// fall-attack / GS_run_fall-attack while keeping the matching upper pose.
				boolean fromFallAttack = "fall-attack".equals(currentAnimationName)
						|| "GS_run_fall-attack".equals(currentAnimationName);
				state.getController().transitionLength(fromFallAttack ? 2 : 0);
				return play(state, "GH-EX_ATK_fall_slam");
			}
			if (entry.shotSeq != lastSkillJumpShotSeq) {
				lastSkillJumpShotSeq = entry.shotSeq;
				requestFullBodyReset();
				state.getController().forceAnimationReset();
			}
			state.getController().transitionLength(0);
			return play(state,
					entry.kineticSwordRunJump
							? "GS_run_fall-attack" : "fall-attack");
		}
		if (entry != null && entry.state == TkGun.State.SKILL_JUMP) {
			resetKineticRunAnimationBridges(entry.kineticSwordRunJump);
			if (entry.shotSeq != lastSkillJumpShotSeq) {
				lastSkillJumpShotSeq = entry.shotSeq;
				requestFullBodyReset();
				state.getController().forceAnimationReset();
			}
			state.getController().transitionLength(0);
			return play(state,
					GunClientState.thunderHammerJumpAnimation(
							entity.getId(), entry.kineticSwordRunJump));
		}
		if (entry != null && entry.state == TkGun.State.IDLE
				&& player.isOnGround()
				&& TkGunClient.ticks()
						< entry.kineticSwordLandingIdleUntil) {
			GunClientState.meleeAirborneDescent(entity.getId(), 0.0D, true);
			boolean keepRunning = entry.kineticSwordLandingFromRunJump
					&& (TkGunClient.hasMovementInput(entity.getId())
							|| player.isSprinting()
							|| GunClientState.dashing(entity.getId()));
			boolean earlyExitLanding = !keepRunning
					&& entry.kineticSwordLandingIdleUntil - TkGunClient.ticks()
							<= RECOVERY_EARLY_EXIT_TAIL_TICKS
					&& (TkGunClient.hasMovementInput(entity.getId())
							|| TkGunClient.isMoving(entity.getId()));
			if (!earlyExitLanding) {
				resetKineticRunAnimationBridges(entry.kineticSwordLandingFromRunJump);
				state.getController().transitionLength(0);
				String landClip = keepRunning
						? "run_fall_back-run"
						: entry.kineticSwordLandingFromRunJump
								? "run_fall_back-idle" : "fall_back-idle";
				return play(state, landClip);
			}
			resetKineticRunAnimationBridges(entry.kineticSwordLandingFromRunJump);
		}
		if (player.isOnGround()) {
			GunClientState.meleeAirborneDescent(entity.getId(), 0.0D, true);
		}
		if (!player.isOnGround()) {
			boolean runJump = player.isSprinting()
					|| GunClientState.dashing(entity.getId())
					|| TkGunClient.hasMovementInput(entity.getId())
							&& player.getVelocity().horizontalLength() >= 0.2D;
			resetKineticRunAnimationBridges(runJump);
			boolean descending = GunClientState.meleeAirborneDescent(
					entity.getId(), player.getVelocity().y, false);
			String name = !descending
					? runJump ? "GS_run_jump" : "jump"
					: runJump ? "GS_run_fall" : "fall";
			state.getController().transitionLength(0);
			return play(state, name);
		}
		String walk = TkGunClient.walkAnimation(entity.getId());
		boolean hasInput = TkGunClient.hasMovementInput(entity.getId());
		boolean moving = TkGunClient.isMoving(entity.getId()) || hasInput;
		boolean sprintInput = player.isSprinting();
		boolean chainReady =
				com.tk.gun.client.SoulAnchorSkillClientState
						.ready(entity.getId());
		net.minecraft.client.MinecraftClient client =
				net.minecraft.client.MinecraftClient.getInstance();
		boolean localPlayer = entity == client.player;
		boolean dashActive = GunClientState.dashing(entity.getId());
		if (chainReady) {
			sprintInput = false;
		}
		double speed = player.getVelocity().horizontalLength();
		double hammerRunThreshold = kineticWasRunning ? 0.18D : 0.25D;
		boolean dashForwardRun = chainReady
				&& dashActive
				&& "run".equals(walk);
		boolean canLocomote = !localPlayer || hasInput;
		boolean running = (!chainReady || dashForwardRun)
				&& (canLocomote || dashForwardRun) && moving
				&& dashActive
				&& (sprintInput || "run".equals(walk)
						|| speed >= hammerRunThreshold);
		boolean wasRunningBefore = kineticWasRunning;
		boolean gallopWanted = !chainReady && !player.isSneaking()
				&& !running
				&& GunClientState.dashing(entity.getId());
		int nowTicks = TkGunClient.ticks();
		if (gallopWanted && !hammerGallopWanted) {
			hammerGallopEnterUntil = nowTicks
					+ (wasRunningBefore
							? THUNDER_HAMMER_GALLOP_RUN_TICKS
							: THUNDER_HAMMER_GALLOP_ENTRY_TICKS);
			hammerGallopFromRun = wasRunningBefore;
			hammerGallopExitUntil = -1;
		} else if (!gallopWanted && hammerGallopWanted) {
			hammerGallopExitUntil = nowTicks
					+ (running ? THUNDER_HAMMER_GALLOP_RUN_TICKS
							: THUNDER_HAMMER_GALLOP_EXIT_TICKS);
			hammerGallopToRun = running;
			hammerGallopEnterUntil = -1;
			if (running) {
				kineticRunTransitionUntil = hammerGallopExitUntil;
			}
		}
		hammerGallopWanted = gallopWanted;
		if (running && !kineticWasRunning) {
			kineticRunStartTick = nowTicks;
			kineticRunBackIdleUntil = -1;
			if (!(hammerGallopToRun
					&& nowTicks < hammerGallopExitUntil)) {
				kineticRunTransitionUntil = nowTicks
						+ THUNDER_HAMMER_RUN_ENTRY_TICKS;
			}
		}
		if (!running && kineticWasRunning) {
			kineticRunTransitionUntil = -1;
			if (kineticRunStartTick >= 0
					&& nowTicks - kineticRunStartTick >= 3
					&& nowTicks >= kineticRunBackIdleCooldownUntil) {
				kineticRunBackIdleUntil = nowTicks + 6;
				kineticRunBackIdleCooldownUntil = nowTicks + 8;
			}
			if (localPlayer && !hasInput) {
				TkGunClient.clearMovingHold(entity.getId());
			}
			kineticRunStartTick = -1;
		}
		kineticWasRunning = running;
		if (hammerGallopWanted) {
			if (TkGunClient.ticks() < hammerGallopEnterUntil) {
				// Keep GS_run as the lower/base source when entering gallop from
				// a run. It continuously writes body.x=-22.5 while the upper
				// bridge returns body.x to zero. Switching the base to idle here
				// removes that channel early and causes a hard body reset.
				state.getController().transitionLength(0);
				if (hammerGallopFromRun) {
					return play(state, "GS_run");
				}
				return play(state,
						walk != null && walk.startsWith("walk_")
								? "GS_" + walk : "idle");
			}
			state.getController().transitionLength(
					"idle-gallop".equals(currentAnimationName) ? 0 : 1);
			return play(state, "idle-gallop");
		}
		if (running) {
			if (TkGunClient.ticks() < hammerGallopExitUntil
					&& hammerGallopToRun) {
				// The bridge has no leg channels by design. Crossfade the base
				// controller so the legs do not snap from gallop to GS_run.
				state.getController().transitionLength(1);
				return play(state, "GS_run");
			}
			if (TkGunClient.ticks() < kineticRunTransitionUntil) {
				state.getController().transitionLength(0);
				return play(state, "idle_to_run");
			}
			state.getController().transitionLength(
					locomotionTransitionTicks("GS_run"));
			return play(state, "GS_run");
		}
		boolean allowWalk = localPlayer
				? hasInput
				: (nowTicks >= kineticRunBackIdleUntil || speed >= 0.14D);
		if (allowWalk && walk != null && walk.startsWith("walk_")) {
			String directional = "GS_" + walk;
			state.getController().transitionLength(
					locomotionTransitionTicks(directional));
			return play(state, directional);
		}
		if (TkGunClient.ticks() < hammerGallopExitUntil
				&& !hammerGallopToRun) {
			state.getController().transitionLength(0);
			return play(state, "idle");
		}
		if (TkGunClient.ticks() < kineticRunBackIdleUntil) {
			state.getController().transitionLength(0);
			return play(state, "GS_run_back-idle");
		}
		state.getController().transitionLength(
				isKineticSwordEulerWrapExit(currentAnimationName) ? 0 : 1);
		return play(state, "idle");
	}

	private PlayState pickCombatMelee(AnimationState<BowgunRig> state,
			GunClientState.Entry entry) {
		Entity entity = entityOf(state);
		if (entity instanceof net.minecraft.entity.player.PlayerEntity player
				&& TkGun.isThunderHammer(player)) {
			return pickThunderHammer(state, entry);
		}
		return pickKineticSword(state, entry);
	}

	/**
	 * 动画倍速：**部署**（Focus_ready）按状态变速 —— 普通右键慢（0.83 倍 ≈ 1.2s），
	 * 滑铲后/蹲着右键快（2 倍 ≈ 0.5s）；其余动画 1 倍。
	 * 倍速和 {@link com.tk.gun.TkGun#AIM_TICKS_NORMAL}/{@link com.tk.gun.TkGun#AIM_TICKS_FAST} 是同一套数。
	 *
	 * <p>每名玩家拥有独立的 rig，因此这里读取的是该 rig 创建时绑定的玩家，
	 * 不会在多人同屏时被其他玩家覆盖。
	 */
	private double animationSpeed() {
		if (player == null) {
			return 1.0D;
		}
		if (WarBannerSkillClientState.isActive(player.getId())) {
			return 1.0D;
		}
		if (currentAnimationName != null
				&& (currentAnimationName.startsWith("walk_")
						|| currentAnimationName.startsWith("GS_walk_")
						|| "GS_run".equals(currentAnimationName)
						|| "veritas_accelerated_run".equals(currentAnimationName))) {
			return TkGunClient.walkAnimationSpeed(player.getId());
		}
		double hitstopMult = TkGun.isHitstopEligibleMeleeAnimation(currentAnimationName)
				? com.tk.gun.client.MeleeImpactClientState
						.hitstopSpeedMultiplier(player, currentAnimationName)
				: 1.0D;
		if (hitstopMult < 1.0D) {
			return hitstopMult;
		}
		if (TkGun.isKineticSword(player)
				&& currentAnimationName != null
				&& currentAnimationName.startsWith("GS_ATK_")) {
			GunClientState.Entry sword = GunClientState.get(player.getId());
			if (sword != null && sword.kineticSwordAccelerationAttack) {
				return 1.0D * hitstopMult;
			}
			if (sword != null && sword.state == TkGun.State.MELEE
					&& !sword.meleeReturning
					&& sword.kineticSwordSpecial == TkGun.KINETIC_SWORD_SPECIAL_EX
					&& sword.kineticSwordExHit) {
				// GS_ATK_6_EX already accelerates to 1.25x on hit; do not stack
				// HITSTOP_SNAP_SPEED (1.15x) on top to 1.4375x.
				return TkGun.KINETIC_SWORD_EX_HIT_ANIM_SPEED;
			}
			if (sword != null && sword.state == TkGun.State.MELEE
					&& sword.kineticSwordSpecial <= 0
					&& sword.shotIndex >= 2 && sword.shotIndex <= 5) {
				int baseTicks = TkGun.KINETIC_SWORD_ATTACK_TICKS[
						sword.shotIndex - 1];
				return (baseTicks / (double) Math.max(1, sword.total))
						* hitstopMult;
			}
		}
		// 架枪三档（慢/快/滑铲抢枪）都写在 GunClientState.speedFor 里，和 TkGun.AIM_TICKS_* 一套数
		return GunClientState.speedFor(player.getId()) * hitstopMult;
	}

	private double lowerAnimationSpeed() {
		if (player == null || activeLowerClip == null) {
			return 1.0D;
		}
		if (WarBannerSkillClientState.isActive(player.getId())) {
			return 1.0D;
		}
		if (activeLowerClip.startsWith("walk_")
				|| activeLowerClip.startsWith("GS_walk_")
				|| "run_lower".equals(activeLowerClip)
				|| "GS_run_lower".equals(activeLowerClip)) {
			return TkGunClient.walkAnimationSpeed(player.getId());
		}
		if (activeLowerClip.endsWith("_lower")) {
			String base = activeLowerClip.substring(
					0, activeLowerClip.length() - "_lower".length());
			if (TkGun.isHitstopEligibleMeleeAnimation(base)) {
				return com.tk.gun.client.MeleeImpactClientState
						.hitstopSpeedMultiplier(player, base);
			}
		}
		return 1.0D;
	}

	private double upperAnimationSpeed() {
		if (player == null || upperName == null) {
			return 1.0D;
		}
		if (upperName.startsWith("GS_walk_")
				|| "GS_run_upper".equals(upperName)
				|| "run_upper".equals(upperName)) {
			return TkGunClient.walkAnimationSpeed(player.getId());
		}
		if (!TkGun.isHitstopEligibleMeleeAnimation(upperName)) {
			return 1.0D;
		}
		return com.tk.gun.client.MeleeImpactClientState
				.hitstopSpeedMultiplier(player, upperName);
	}

	private double closeEffectAnimationSpeed() {
		if (player == null) {
			return 1.0D;
		}
		String active = upperName != null && !upperName.isBlank()
				? upperName : currentAnimationName;
		if (!TkGun.isHitstopEligibleMeleeAnimation(active)) {
			return 1.0D;
		}
		return com.tk.gun.client.MeleeImpactClientState
				.hitstopSpeedMultiplier(player, active);
	}

	/**
	 * 作者还在射击动画里埋了 **timeline（自定义指令）关键帧**（`Focus_shooting*` 0.0417s 的 `script: "shoot"`）。
	 * 不注册 handler 时 GeckoLib 会打 `Custom Instruction Keyframe found ... but no keyframe handler registered`。
	 *
	 * <p>它标的就是**出伤帧**（0.04167s = 1 tick），但开火这件事**必须由服务端/客户端那条链路做**
	 * （枪口坐标是渲染时量的、伤害是服务端结算的），这里注册只是为了消警告 + 演示模式留一条证据行。
	 */
	private void onCustomKeyframe(
			software.bernie.geckolib.animation.keyframe.event.CustomInstructionKeyframeEvent<BowgunRig> event) {
		String script = event.getKeyframeData().getInstructions();
		if (VERBOSE_DEMO) {
			TkGun.LOGGER.info("[mechaniciancombat] 动画指令关键帧 -> {}（出膛时刻，实际开火由帧包/服务端管）", script);
		}
	}

	/**
	 * **上半身叠层**（第二条控制器）：**没进专注（架枪）时，只要举着枪（右键按住）就接管上半身**。
	 *
	 * <p>播作者的 `stand_shooting`：它只写 chest / head / arm_left / arm_right / gun / 枪口焰 /
	 * 弹壳 / 速度线 —— 腿和躯干一根都不碰（`body`/`leg_*` 完全没有通道），正好盖在"走路那条动画"上面。
	 *
	 * <p>两件事都用它（2026-10-15 用户："非架枪情况下长按右键就进入持枪行走的动画；按住右键再按左键
	 * 就播那个站立射击的动画、**只用它的上半身**，因为上下是分开的"）：
	 * <ol>
	 *   <li>**举枪（右键按住，没进专注）**：播一遍 `stand_shooting` 并**停在最后一帧** ——
	 *       那就是作者给的"端枪"上半身姿势，腿还在走 walk_*（= 持枪行走）；</li>
	 *   <li>**开火**：每发把它**从头重播**（枪口焰/后坐/弹壳都在里面），所以还是同一个动画。</li>
	 * </ol>
	 * 区别只在于"这一遍是不是真的开火"：不是开火那几帧里枪口焰/速度线/弹壳由渲染器压掉
	 * （见 {@code BowgunRigRenderer} 的 READY 处理），不然举枪那一下会"空放一发"。
	 *
	 * <p>每发都要"重来一遍"（后坐/枪口焰/弹壳）：服务端每一发都会重播一次 FIRE 状态，
	 * 这里跟 {@code e.elapsed <= 1} 对齐给一个新实例（同一份 RawAnimation 实例 GeckoLib 不会重播）。
	 */
	private PlayState pickUpper(AnimationState<BowgunRig> state) {
		recoverStoppedController(state);
		Entity entity = entityOf(state);
		// Yield cleanly whenever Layer 3 (fullbody) or Soul Anchor owns the full body.
		if (fullBodyAnimationName != null
				|| entity != null
						&& com.tk.gun.client.SoulAnchorSkillClientState
								.active(entity.getId())) {
			upperName = null;
			return PlayState.STOP;
		}
		if (entity instanceof net.minecraft.entity.player.PlayerEntity player
				&& WarBannerSkillClientState.isActive(entity.getId())
				&& TkGun.isBasicCombatWeapon(player)) {
			upperName = "GS_skill_flag";
			state.getController().transitionLength(0);
			return state.setAndContinue(rawFor("GS_skill_flag"));
		}
		if (entity instanceof net.minecraft.entity.player.PlayerEntity player
				&& TkGun.isMeleeWeapon(player)) {
			if (TkGun.isThunderHammer(player)) {
				String gallopTransition =
						thunderHammerGallopUpperAnimation();
				if (gallopTransition != null) {
					upperName = gallopTransition;
					state.getController().transitionLength(1);
					return state.setAndContinue(rawFor(gallopTransition));
				}
			} else {
				boolean running = kineticWasRunning;
				if (!running
						&& TkGunClient.ticks() < kineticRunBackIdleUntil) {
					upperName = "GS_run_back-idle";
					state.getController().transitionLength(0);
					return state.setAndContinue(rawFor("GS_run_back-idle"));
				}
			}
			// Permanent Layer 2 upper gait (never STOP while grounded!)
			String gaitUpper = defaultUpperClip != null ? defaultUpperClip : "idle_upper";
			boolean waking = upperName == null;
			boolean wrapExit = "GS_run_back-idle".equals(upperName);
			boolean changed = !gaitUpper.equals(upperName);
			upperName = gaitUpper;
			state.getController().transitionLength(!waking && !wrapExit && changed ? 1 : 0);
			return state.setAndContinue(rawFor(gaitUpper));
		}
		String name = entity == null ? null : upperAnimationFor(entity);
		String hipPoseName = entity == null ? null
				: pickHipAimPose(entity,
						GunClientState.get(entity.getId()));
		if (hipPoseName != null) {
			name = hipPoseName;
		}
		if (name == null && defaultUpperClip != null) {
			// Permanent Layer 2 upper pose (e.g. run_upper / idle_upper) — never STOP in split mode!
			name = defaultUpperClip;
		}
		// 诊断（用户 2026-10-17："蹲射结束 / 冲刺窗口 + 疾跑 + 装填时上半身换弹动作不完整"）：
		// 换弹还没结束时上层就离开 `reload_upper` = 动画被切断。正常这段里名字应该一直是它。
		if (entity != null && "reload_upper".equals(upperName) && !"reload_upper".equals(name)) {
			GunClientState.Entry now = GunClientState.get(entity.getId());
			if (now != null && now.state == TkGun.State.RELOAD) {
				TkGun.LOGGER.info("[mechaniciancombat] 换弹中途上层离开 reload_upper -> {}（elapsed={}/{}）玩家={}",
						name, now.elapsed, now.total, entity.getName().getString());
			}
		}
		if (name == null) {
			upperName = null;             // 收枪/进专注/站着不动：下一次要重新起手
			// ⚠️ 顺手把"上一次打过的 tag"也清掉：不然下一段叠层恰好和它同名时，那一行日志会被
			//    "变化才打"的条件吞掉 —— 2026-10-17 排查"换弹动画不完整"时就被这个坑过一次
			//    （日志里看不到 `upper -> reload_upper`，误以为叠层没起来）。
			lastLoggedUpper = "-";
			return PlayState.STOP;
		}
		// ⚠️ 2026-10-17 **切分已撤销**（用户："撤销关于双手 / 身体切分 + 多段旋转的效果"）：
		//    这里恢复成播作者整段 `stand_shooting` / `stand_shooting_hold`。
		//    撤销的直接原因：切分后多出来的 "hands" 控制器会在换弹等情况下 STOP，而它之前正在写
		//    `arm_left`/`arm_right`/`gun` —— 一 STOP，GeckoLib 就把这几根骨头复位，把 `reload_upper`
		//    的手臂动作当场取消掉（用户 2026-10-17 报的"idle 状态下装填动画未能生效"）。
		String play = name;
		GunClientState.Entry e = GunClientState.get(entity.getId());
		boolean firing = e != null && e.active() && e.state == TkGun.State.FIRE;
		boolean meleeing = e != null && e.active() && e.state == TkGun.State.MELEE;
		boolean equipping = e != null && e.active() && e.state == TkGun.State.EQUIP;
		// 打一行日志（变化时才打）：验收"举枪/开火时上半身叠 stand_shooting"看这一行
		String tag = play + (firing ? "(开火)" : "(保持)");
		if (!tag.equals(lastLoggedUpper)) {
			lastLoggedUpper = tag;
			TkGun.LOGGER.info("[mechaniciancombat] upper -> {}（腿在 walk_*/run/idle 上，上下分层）", tag);
		}
		if (e != null && GunClientState.meleeGraceActive(entity.getId())
				&& play.equals(e.lastMeleeAnimation)) {
			// Hold the exact attack pose across the client/server packet boundary.
			return PlayState.CONTINUE;
		}
		// 换段 / 开火那一发：给一份新实例从头播（GeckoLib 认"同一份 RawAnimation"就会不重播）
		// ⚠️ 2026-10-17：重播信号从"包刚到（elapsed <= 1）"改成**射击序号变化**（`shotSeq`）——
		// 点按快的时候两包挨在一起，旧判据会漏掉一次重播（用户报"点按过快射击动画丢失"）。
		boolean newShot = (firing || meleeing || equipping) && e != null
				&& e.shotSeq != lastUpperShotSeq;
		if (newShot) {
			lastUpperShotSeq = e.shotSeq;
		}
		boolean changed = !play.equals(upperName);
		if (changed) {
			// When waking up from PlayState.STOP (full-body clip on the main
			// controller such as sliding-idle, roll, veritas_accelerated_run,
			// or ATK_run), upper holds a stale/bind snapshot; hand off at 0 ticks
			// instead of crossfading arms and gun through the bind pose.
			boolean wakingFromStop = upperName == null;
			boolean reloadToIdleUpper = "reload_upper".equals(upperName)
					&& ("idle_upper".equals(play) || "run_upper".equals(play));
			boolean equipEntry = "equip_upper".equals(play);
			boolean equipToIdleUpper = "equip_upper".equals(upperName)
					&& "idle_upper".equals(play);
			boolean slideToIdleUpper = ("sliding-idle".equals(currentAnimationName)
					|| "sliding-idle".equals(previousAnimationName))
					&& "idle_upper".equals(play);
			// SP-Load_to_idle ends on Euler-equivalent angles to idle_upper, and
			// ATK_2/ATK_3-2 -> ATK_2_SP-Load crosses a 360 deg wrap; use 0-tick
			// handoff on exact pose boundaries to prevent Euler spin glitches.
			boolean meleeReturnToIdleUpper = upperName != null
					&& (upperName.endsWith("_to_idle") || upperName.endsWith("_to_idle_upper")
							|| "ATK_SP_chain".equals(upperName))
					&& "idle_upper".equals(play);
			boolean meleeSpLoadToIdleUpper = upperName != null
					&& upperName.endsWith("_SP-Load_upper")
					&& ("SP-Load_to_idle_upper".equals(play)
							|| "ATK_SP_windup".equals(play));
			boolean meleeSpChainUpper = ("ATK_SP_windup".equals(upperName)
							|| "ATK_SP2_chain".equals(upperName))
					&& ("ATK_SP2_chain".equals(play)
							|| "ATK_SP_chain".equals(play));
			boolean meleeEulerWrapTransition = (("ATK_2".equals(upperName)
					|| "ATK_3-2".equals(upperName))
					&& "ATK_2_SP-Load_upper".equals(play))
					|| ("ATK_3".equals(upperName) && "ATK_3_SP-Load_upper".equals(play))
					|| ("ATK_EX-Strike".equals(upperName)
							&& "ATK_EX-Strike_SP-Load_upper".equals(play))
					|| (("ATK_run".equals(currentAnimationName)
							|| "ATK_run".equals(previousAnimationName))
							&& "ATK_run_SP-Load_upper".equals(play))
					|| (("veritas_accelerated_run".equals(currentAnimationName)
							|| "veritas_accelerated_run".equals(previousAnimationName)
							|| isRollClip(currentAnimationName)
							|| isRollClip(previousAnimationName))
							&& "roll_SP-Load_upper".equals(play))
					|| ("ATK_3-2".equals(upperName) && "ATK_3".equals(play))
					|| (("ATK_run".equals(currentAnimationName)
							|| "ATK_run".equals(previousAnimationName))
							&& "ATK_run-1".equals(play))
					|| (("ATK_1_upper".equals(upperName)
							|| "ATK_run-1".equals(upperName))
							&& "ATK_2".equals(play))
					|| (("ATK_2".equals(upperName)
							|| "ATK_3-2".equals(upperName))
							&& "ATK_EX-ready".equals(play))
					|| ("ATK_3".equals(upperName)
							&& ("ATK_3-2".equals(play)
									|| "ATK_3-EX-ready".equals(play)))
					|| (("ATK_EX-ready".equals(upperName)
							|| "ATK_3-EX-ready".equals(upperName)
							|| "ATK_EX_hold".equals(upperName))
							&& ("ATK_3".equals(play)
									|| "ATK_EX-Strike".equals(play)))
					|| meleeSpLoadToIdleUpper
					|| meleeSpChainUpper;
			upperName = play;
			state.getController().transitionLength(
					(wakingFromStop || isHipAimTransition(play) || reloadToIdleUpper
							|| equipEntry || slideToIdleUpper
							|| meleeReturnToIdleUpper
							|| meleeEulerWrapTransition) ? 0
							: (equipToIdleUpper ? 2 : 1));
			return state.setAndContinue(RawAnimation.begin().thenPlayAndHold(play));
		}
		if (newShot) {
			upperName = play;
			if ("ATK_SP2_chain".equals(play)) {
				state.getController().transitionLength(0);
			} else if ("ATK_SP_chain".equals(play)) {
				// Late tap cancel inside ATK_SP_chain follow-through: smooth 2-tick blend back to ready pose.
				state.getController().transitionLength(2);
			}
			// ⚠️⚠️ 2026-10-17 **这一步不能省**：GeckoLib 4.8 的 `AnimationController#setAnimation`
			// 是**按 `RawAnimation.equals`（值比较）**判"还是不是同一段"的 —— 相等就直接 return，
			// **既不重播、也不复位时间轴**（javap 逐条核对过：`if (currentRawAnimation.equals(raw)) return;`）。
			// 后果：两次换弹之间上层没换过别的动画时，第二次的 `reload_upper` 被当成"同一段" →
			// 直接停在**上一轮的最后一帧**（那帧正是"侧身、枪端在胸前"的倾斜姿势）。
			// 用户 2026-10-17 的原话就是这么描述的："上半身仅倾向并停留在某一关键帧持续至换弹结束"。
			// Only replaying the same clip needs an explicit reset. Resetting a
			// different incoming clip snaps chest/body to bind and moves the gun
			// and backpack down for one frame.
			state.getController().forceAnimationReset();
			return state.setAndContinue(RawAnimation.begin().thenPlayAndHold(play));
		}
		return state.setAndContinue(rawFor(play));
	}

	private String pickHipAimPose(Entity entity, GunClientState.Entry entry) {
		if (!(entity instanceof net.minecraft.entity.player.PlayerEntity player)
				|| entry == null || TkGun.isMeleeWeapon(player)
				|| GunClientState.focusish(entity.getId())
				|| entry.state != TkGun.State.IDLE
						&& entry.state != TkGun.State.FIRE) {
			resetHipAimPose();
			return null;
		}

		long now = player.getWorld().getTime();
		boolean holding = holdingGunUp(entity);
		boolean firing = entry.active() && entry.state == TkGun.State.FIRE;

		if (hipAimPose == HipAimPose.LOWERING
				&& now - hipAimPoseStartedAt >= TkGun.HIP_AIM_LOWER_TICKS) {
			hipAimPose = HipAimPose.LOWERED;
		}
		if (hipAimPose == HipAimPose.RAISING
				&& now - hipAimPoseStartedAt >= TkGun.HIP_AIM_RAISE_TICKS) {
			hipAimPose = HipAimPose.READY;
		}
		if (hipAimPose == HipAimPose.RESUMING
				&& now - hipAimPoseStartedAt >= hipAimResumeTicks) {
			hipAimPose = HipAimPose.READY;
		}

		if (holding && !hipAimHeldLast) {
			if (hipAimPose == HipAimPose.LOWERING) {
				int elapsed = (int) Math.max(0L,
						now - hipAimPoseStartedAt);
				if (elapsed <= 0) {
					hipAimPose = HipAimPose.READY;
				} else {
					hipAimResumeTicks = Math.min(
							TkGun.HIP_AIM_LOWER_TICKS, elapsed);
					hipAimPose = HipAimPose.RESUMING;
					hipAimPoseStartedAt = now;
				}
			} else if (hipAimPose == HipAimPose.LOWERED) {
				hipAimPose = HipAimPose.RAISING;
				hipAimPoseStartedAt = now;
			}
		}
		if (!holding && !firing
				&& (hipAimPose == HipAimPose.RAISING
				|| hipAimPose == HipAimPose.READY
				|| hipAimPose == HipAimPose.RESUMING)) {
			hipAimPose = HipAimPose.LOWERING;
			hipAimPoseStartedAt = now;
		}
		hipAimHeldLast = holding;

		if (firing) {
			return null;
		}
		return switch (hipAimPose) {
			case RAISING -> "idle-to_stand_shooting";
			case READY -> "stand_shooting_hold";
			case RESUMING -> "stand_shooting_resume_"
					+ Math.max(1, Math.min(
							TkGun.HIP_AIM_LOWER_TICKS,
							hipAimResumeTicks));
			case LOWERING -> "stand_shooting_back-idle";
			case LOWERED -> null;
		};
	}

	public boolean hipAimFireReady() {
		return hipAimPose == HipAimPose.READY;
	}

	private void resetHipAimPose() {
		hipAimPose = HipAimPose.LOWERED;
		hipAimHeldLast = false;
		hipAimPoseStartedAt = 0L;
		hipAimResumeTicks = 0;
	}

	private static boolean isHipAimTransition(String animation) {
		return "idle-to_stand_shooting".equals(animation)
				|| "stand_shooting_hold".equals(animation)
				|| "stand_shooting_back-idle".equals(animation)
				|| animation != null
						&& animation.startsWith("stand_shooting_resume_");
	}

	/**
	 * Additive controller for the T1 Soul Anchor animation.  GeckoLib merges
	 * controllers by bone: channels present in these clips win, while bones the
	 * author intentionally omitted continue to be driven by the normal rig.
	 */
	private PlayState pickSoulAnchorSkill(AnimationState<BowgunRig> state) {
		Entity entity = entityOf(state);
		com.tk.gun.client.SoulAnchorSkillClientState.Entry soulAnchor =
				entity == null ? null
						: com.tk.gun.client.SoulAnchorSkillClientState
								.get(entity.getId());
		if (entity != null
				&& com.tk.gun.client.SoulAnchorSkillClientState
						.postSwordDragActive(entity.getId())) {
			if (!(entity instanceof net.minecraft.entity.player.PlayerEntity player)
					|| player.isOnGround()
					|| !TkGun.isBasicCombatWeapon(player)) {
				com.tk.gun.client.SoulAnchorSkillClientState
						.clearPostSwordDrag(entity.getId());
			} else {
				GunClientState.Entry gun = GunClientState.get(player.getId());
				boolean combatOwnsPose = gun != null
						&& gun.state != TkGun.State.IDLE
						&& gun.state != TkGun.State.RUN;
				if (combatOwnsPose) {
					com.tk.gun.client.SoulAnchorSkillClientState
							.clearPostSwordDrag(player.getId());
				} else {
					String name = TkGun.isThunderHammer(player)
							? "chain_drag_fall_hammer"
							: player.getVelocity().y > 0.01D
									? "chain_drag_sword"
									: "chain_drag_sword_fall";
					if (!name.equals(soulAnchorSkillName)) {
						soulAnchorSkillName = name;
						state.getController().transitionLength(0);
						state.getController().forceAnimationReset();
					}
					return state.setAndContinue(rawFor(name));
				}
			}
		}
		if (soulAnchor != null && !soulAnchor.swordSkill()
				&& com.tk.gun.client.SoulAnchorSkillClientState
						.playerDragging(entity == null ? -1 : entity.getId())) {
			// The base controller owns the full-body drag clip.
			soulAnchorSkillName = null;
			return PlayState.STOP;
		}
		if (soulAnchor != null && soulAnchor.gunHeld()
				&& soulAnchor.phase()
						== com.tk.gun.net.SoulAnchorSkillPayload.GUN_RECALL
				&& entity instanceof net.minecraft.entity.player.PlayerEntity player
				&& GunClientState.get(player.getId()) != null
				&& GunClientState.get(player.getId()).state
						== TkGun.State.MELEE) {
			// Melee has visual priority while the anchor recalls in the background.
			soulAnchorSkillName = null;
			return PlayState.STOP;
		}
		String name = soulAnchor == null ? null
				: com.tk.gun.client.SoulAnchorSkillClientState
						.animationName(entity.getId());
		if (name == null) {
			soulAnchorSkillName = null;
			return PlayState.STOP;
		}
		if (!name.equals(soulAnchorSkillName)) {
			soulAnchorSkillName = name;
			state.getController().transitionLength(0);
			state.getController().forceAnimationReset();
			return state.setAndContinue(rawFor(name));
		}
		return state.setAndContinue(rawFor(name));
	}

	private PlayState pickGunPose(AnimationState<BowgunRig> state) {
		recoverStoppedController(state);
		Entity entity = entityOf(state);
		if (entity != null
				&& com.tk.gun.client.SoulAnchorSkillClientState
						.active(entity.getId())) {
			return PlayState.STOP;
		}
		if (!(entity instanceof net.minecraft.entity.player.PlayerEntity player)) {
			return PlayState.STOP;
		}
		if (WarBannerSkillClientState.isActive(entity.getId())) {
			return PlayState.STOP;
		}
		net.minecraft.util.Identifier gunId = TkGun.definition(player).id();
		if (!gunId.equals(TkGun.id("bowgun"))
				&& !gunId.equals(TkGun.id("abyssal_ancient_cannon"))
				&& !gunId.equals(TkGun.id("veritas_et_justitia"))) {
			return PlayState.STOP;
		}
		GunClientState.Entry entry = GunClientState.get(entity.getId());
		if (entry == null) {
			return PlayState.STOP;
		}
		if (gunId.equals(TkGun.id("veritas_et_justitia"))) {
			if (entry.state == TkGun.State.MELEE
					|| GunClientState.meleeGraceActive(entity.getId())
					|| entry.state == TkGun.State.ROLL
					|| entry.state == TkGun.State.SLIDE
					|| entry.state == TkGun.State.SLIDE_READY
					|| entry.state == TkGun.State.SLIDE_TO_IDLE
					|| entry.state == TkGun.State.SLIDE_TO_RUN
					|| isVeritasAcceleratedRun(entity, entry)
					|| GunClientState.focusish(entity.getId())
					|| entry.state == TkGun.State.OVERHEAT
					|| entry.state == TkGun.State.OVER
					|| "run".equals(TkGunClient.walkAnimation(entity.getId()))) {
				return PlayState.STOP;
			}
			state.getController().transitionLength(
					entry.state == TkGun.State.RELOAD || entry.state == TkGun.State.FIRE ? 0 : 2);
			return state.setAndContinue(rawFor("gun"));
		}
		// Focus_shooting* and stand_shooting retain the BG261015 gun-root recoil.
		// open/close only carry the folding mechanisms below that root, so they
		// can remain active while the base fire animation plays.
		if (entry.state == TkGun.State.AIM_FAST
				|| entry.state == TkGun.State.AIM_SLIDE
				|| entry.state == TkGun.State.AIM_ROLL) {
			// Blend the gun folding sub-parts into the deployed pose during fast
			// focus instead of popping them open on the first AIM_HOLD frame.
			state.getController().transitionLength(4);
			return state.setAndContinue(rawFor("open"));
		}
		if (entry.state == TkGun.State.FIRE
				|| entry.state == TkGun.State.AIM_HOLD) {
			state.getController().transitionLength(
					entry.state == TkGun.State.AIM_HOLD ? 2 : 0);
			return state.setAndContinue(
					rawFor(entry.focus ? "open" : "close"));
		}
		if (!GunClientState.focusish(entity.getId())
				&& "run".equals(TkGunClient.walkAnimation(entity.getId()))) {
			// The run clip already animates the complete gun subtree with the
			// canonical Fortress gun keys. Applying the separate folded pose here
			// would override those keys and tilt the gun differently.
			return PlayState.STOP;
		}
		boolean nonFocusDodge = switch (entry.state) {
			case ROLL, ROLL_TO_IDLE, SLIDE, SLIDE_READY,
					SLIDE_TO_IDLE, SLIDE_TO_RUN -> true;
			default -> false;
		};
		if (!GunClientState.focusish(entity.getId())
				&& (entry.state == TkGun.State.IDLE || nonFocusDodge)) {
			// Non-focus locomotion and every dodge/recovery phase keep the
			// folded gun pose. Upper/body control remains independent.
			state.getController().transitionLength(2);
			return state.setAndContinue(rawFor("close"));
		}
		// Locomotion, fire, reload, draw and holster transitions keep their
		// inherited animation channels. Only focused hold uses the deployed tail.
		return PlayState.STOP;
	}

	/** upper 控制器当前在播哪一段（换段才给新实例）。 */
	private String upperName;
	private enum HipAimPose {
		LOWERED,
		RAISING,
		READY,
		LOWERING,
		RESUMING
	}
	private HipAimPose hipAimPose = HipAimPose.LOWERED;
	private boolean hipAimHeldLast;
	private long hipAimPoseStartedAt;
	private int hipAimResumeTicks;
	/** 本次装填用不用"只叠上半身"（**装填开始那一刻**定死，避免中途切换导致动画重播）。 */
	/** 上面这个值本轮装填定过没有（装填结束时清掉，下一次重新判定）。 */



	// ---------------------------------------------------------------- 弹壳（每根一个控制器）
	/** 弹壳骨的数量（`shell` + `shell2..shell7`）—— 和导出的 `shell_eject_<k>` 一一对应。 */
	private static final int SHELL_COUNT = 7;
	/** 每根弹壳"已经抛出"了吗（true = 播抛出/停在消失帧；false = 在弹夹里）。 */
	private final boolean[] shellEjected = new boolean[SHELL_COUNT];
	/** 每根弹壳上次响应过的**射击序号**（变了才重播抛出，和 rig 那条同一个信号源）。 */
	private final int[] shellSeenSeq = new int[SHELL_COUNT];

	{
		java.util.Arrays.fill(shellSeenSeq, -1);
	}

	/**
	 * **单根弹壳**该播什么（每根弹壳一个控制器，见 {@link #registerControllers}）。
	 *
	 * <p>规则（2026-10-17 用户："shells 组下所有动画单独渲染，否则连射时弹壳动画未落地就被下一发覆盖"）：
	 * <ol>
	 *   <li>这一发正好是这根弹壳（`shotIndex` 对应）→ 播 `shell_eject_<k>`，**给新实例从头播**
	 *       （序号变了才算新的一发，和 rig 那条同一个判据）；</li>
	 *   <li>装填中（`RELOAD`）→ 放回弹夹：播 `shell_hold_<k>`（单关键帧静姿）；</li>
	 *   <li>其它时候 → 保持当前段：抛出过的停在"消失帧"（scale 0，看不见），没抛过的停在静姿。
	 *       **绝不 STOP**（没有通道的骨骼会被 GeckoLib 拉回 geo 初始位，弹壳会当场弹回弹夹）。</li>
	 * </ol>
	 */
	private PlayState pickShell(AnimationState<BowgunRig> state, int idx) {
		int k = idx + 1;
		Entity entity = entityOf(state);
		GunClientState.Entry e = entity == null ? null : GunClientState.get(entity.getId());
		int seq = e == null ? -1 : e.shotSeq;
		// ① 装填 → 回弹夹（每根只切一次，靠 shellEjected 判重）
		if (e != null && e.active() && e.state == TkGun.State.RELOAD && shellEjected[idx]) {
			shellEjected[idx] = false;
			shellSeenSeq[idx] = seq;
			// ⚠️ 这里**不要**用 `play()`：`currentAnimationName` 是 rig 那条控制器私有的缓存，
			//    弹壳控制器也去写它会把 rig 的日志/`stillAndWasWalking` 判据污染（实测日志里
			//    `rig -> shell_hold_7` 就是这么来的）。
			return state.setAndContinue(rawFor("shell_hold_" + k));
		}
		// ② 这一发的弹壳 = 这根 → 从头播抛出
		boolean thisShot = e != null && e.active() && e.state == TkGun.State.FIRE
				&& Math.min(e.shotIndex, SHELL_COUNT) == k;
		if (thisShot && seq != shellSeenSeq[idx]) {
			shellSeenSeq[idx] = seq;
			shellEjected[idx] = true;
			String name = "shell_eject_" + k;
			return state.setAndContinue(
					software.bernie.geckolib.animation.RawAnimation.begin().thenPlayAndHold(name));
		}
		// ③ 保持（抛出过 → 停在消失帧；没抛出过 → 静姿）
		return state.setAndContinue(
				rawFor(shellEjected[idx] ? "shell_eject_" + k : "shell_hold_" + k));
	}
	/** 上一次处理过的**射击序号**（rig 那条控制器：变了就重播这一段射击动画）。 */
	private int lastShotSeq = -1;
	/** 同上，upper 控制器用（腰射时的 `stand_shooting`）。 */
	private int lastUpperShotSeq = -1;

	/**
	 * **上半身该叠哪一段**（返回 null = 不叠层，走全身动画）。
	 *
	 * <p>2026-10-16 用户把这套讲清楚了："换弹和那个持枪动作，这两个动作是只用他们的上半身，下半身继续用
	 * 那个四向走动 —— 他不可能每时刻装弹或者持枪的时候都是站立原地不动的" + "架枪打架按了右键就变回站立，
	 * 你没维持住蹲下状态"。所以规则改成：
	 *
	 * <table>
	 *   <tr><th>情形</th><th>上半身叠</th><th>腿</th></tr>
	 *   <tr><td>腰射（没进专注）举着枪</td><td>{@code stand_shooting_hold}（端枪**静姿**，不空放）</td><td>walk_xx / run</td></tr>
	 *   <tr><td>腰射开火</td><td>{@code stand_shooting}（整段重播：后坐/枪口焰/弹壳）</td><td>walk_xx / run</td></tr>
	 *   <tr><td>**架枪（专注）**</td><td>不叠层，使用完整 Focus 动画</td><td>—</td></tr>
	 *   <tr><td>架枪且**站着不动**</td><td>不叠层 —— 直接播作者整段（蹲姿最准）</td><td>—</td></tr>
	 *   <tr><td>换弹且**在移动**</td><td>{@code reload_upper}</td><td>walk_xx / run</td></tr>
	 *   <tr><td>换弹且站着不动</td><td>不叠层 —— 播作者整段 {@code reload}</td><td>—</td></tr>
	 * </table>
	 *
	 * <p>`*_upper` 是导出脚本（`derive_upper_variants`）从作者原动画里**去掉两条腿的通道**复制出来的
	 * （`body` 保留：架枪的"蹲下去"就是 `body.position.y = -8`，去掉就等于没维持蹲姿）。
	 */
	public static String upperAnimationFor(Entity entity) {
		if (!(entity instanceof net.minecraft.entity.player.PlayerEntity)) {
			return null;
		}
		if (TkGun.isMeleeWeapon((net.minecraft.entity.player.PlayerEntity) entity)) {
			return null;
		}
		if (com.tk.gun.client.SoulAnchorSkillClientState.active(entity.getId())) {
			// Soul Anchor clips run on their own overlay controller; do not let
			// upperLayerActive/bodyLocked zero out their authored body rotation.
			return null;
		}
		if (WarBannerSkillClientState.isActive(entity.getId())) {
			// skill_flag_gun contains the complete body, arm, leg and gun pose.
			// Let the main controller own every channel during the cast.
			return null;
		}
		GunClientState.Entry e = GunClientState.get(entity.getId());
		if (e == null) {
			return null;
		}
		if (e.state == TkGun.State.SKILL_JUMP) {
			return null;
		}
		if (e.airborneIdle || e.state.isMortar()) {
			return null;
		}
		boolean firing = e.active() && e.state == TkGun.State.FIRE;
		if (e.state == TkGun.State.MELEE) {
			boolean isDashMelee = !e.meleeReturning && e.shotIndex == 2
					&& e.total == TkGun.MELEE_DASH_TOTAL_TICKS;
			if (isDashMelee) {
				// ATK_run owns the complete dash attack and hard-stop on the main controller.
				e.lastMeleeAnimation = "ATK_run";
				return null;
			}
			if (!e.active()) {
				return e.lastMeleeAnimation == null ? "idle_upper" : e.lastMeleeAnimation;
			}
			String meleeAnimation;
			if (e.meleeReturning) {
				meleeAnimation = TkGun.meleeReturnAnimation(e.shotIndex);
			} else if (e.meleeHoldOver) {
				meleeAnimation = "ATK_EX-Strike";
			} else if (TkGun.isMeleeExReadyStep(e.shotIndex)
					&& e.elapsed >= TkGun.meleeExMainEndTick(e.shotIndex)) {
				meleeAnimation = "ATK_EX_hold";
			} else {
				meleeAnimation = TkGun.meleeAnimation(e.shotIndex);
			}
			if (MELEE_UPPER_ANIMS.contains(meleeAnimation)) {
				meleeAnimation += "_upper";
			}
			e.lastMeleeAnimation = meleeAnimation;
			return meleeAnimation;
		}
		if (GunClientState.meleeGraceActive(entity.getId())) {
			return e.lastMeleeAnimation;
		}
		// 翻滚回待机时如果人已经在移动，收势只占上半身；腿继续走 `*_lower`，不跟着
		// `roll_to_idle` 站定。静止时仍用作者的完整 `roll_to_idle`。
		// 如果已经直接进入疾跑/冲刺（run），roll 尾帧本身就与 run 首帧（body=27.5°, chest=22.5°）对齐，
		// 不再叠 roll_to_idle_upper，避免进入奔跑时多出一次前倾/直立再复位。
		if (e.active() && e.state == TkGun.State.ROLL_TO_IDLE
				&& TkGunClient.hasMovementInput(entity.getId())) {
			if (entity instanceof net.minecraft.entity.player.PlayerEntity player
					&& TkGun.definition(player).id().equals(
							TkGun.id("veritas_et_justitia"))) {
				return null;
			}
			String moveAnim = TkGunClient.walkAnimation(entity.getId());
			if ("run".equals(moveAnim)
					|| ((net.minecraft.entity.player.PlayerEntity) entity).isSprinting()) {
				return null;
			}
			// Keep the authored recovery on the upper body while the lower layer
			// switches immediately to walk_lower.
			return "roll_to_idle_upper";
		}
		// **腰射开火一旦起手，就播完整段**（用户 2026-10-18："瞄准腰射时松开右键射击动画
		// 会被强制结束"）。旧逻辑把 `holdingGunUp()` 当成 FIRE 层是否存在的条件；右键一松，
		// 这里返回 null → `pickUpper` 给 STOP，`stand_shooting` 当场被 GeckoLib 复位。
		// 同时第二次按住右键时，FIRE 状态还没结束、上层已被 STOP，下一次同名的
		// `stand_shooting` 又会被当成"新一段"从头播 —— 看起来就是重复播放上一次开火动画。
		// 因此 FIRE 不依赖右键是否仍按着，等状态自然结束再切 `stand_shooting_hold`/STOP。
		if (firing && !GunClientState.focusish(entity.getId())) {
			return "stand_shooting";
		}
		if (GunClientState.focusish(entity.getId())) {
			// **专注射击不叠层**：专注期间移动键在客户端就被屏蔽（`FocusMovementLockMixin`），
			// 人不会走，所以直接用作者的整段全身动画（`Focus_ready` / `Focus` / `Focus_shooting[2..7]`）最准。
			//
			// ⚠️ 2026-10-17：判断从"只看 focus 位"改成 `focusish`（focus 位 **或** 状态在 AIM* 里）——
			// 只看布尔时，只要那一包没到/语义对不上，`stand_shooting_hold`（端枪静姿）就会叠上来，
			// 用户看到的就是"专注动画被站立盖掉"。
			return null;
		}
		// **全身动作期间不许叠层**（2026-10-17 用户："在散热状态下按住瞄准（右键）会出现玩家站立的问题"）：
		// 过热 / 翻滚 / 滑铲（含收势）/ 退出过门 `Focus_over` / 检视 都是作者整段全身动画，
		// 只要按住右键，这里就会叠 `stand_shooting_hold`（端枪**站姿**），把过热动画的
		// 抬枪排汽整段盖掉 —— 表现正是"散热状态下按住右键，人就站起来了"。
		// 名单与 {@code pick()} 里那些"全身状态"一致；上半身叠层只对"走路 / 待机 / 腰射"这几种情况生效。
		if (e.active() && e.state.isFullBodyClip()) {
			return null;
		}
		// **换弹：用哪一套在"装填开始那一刻"定死，之后不再切换。**
		//
		// 这条规则被反馈改了三轮，取舍记在这儿：
		//   * 2026-10-16："站立瞄准时装弹动画未覆盖" → 换弹判断提到举枪静姿前面；
		//   * 2026-10-17 第一次："站立换弹时输入行走键会重新播放装填动画" —— 因为站着播**整段** `reload`、
		//     一走动切 `reload_upper`、站定又切回整段，切回时缓存实例**从头重播**；
		//   * 2026-10-17 第二次：统一成"永远只叠 `reload_upper`" → 站着/idle（含满弹匣）看到的是
		//     **只有上半身**的换弹，作者那段**全身** `reload`（含腿部站姿）再也不播 →
		//     用户报"idle 状态下满弹匣依旧不能播放换弹动画"。
		//
		// 现在：**装填刚开始那一瞬间**在动 → 只叠 `reload_upper`（腿继续走）；没在动 → **不叠层**，
		// `pick()` 会播作者整段 `reload`（腿也归那段）。之后起步/停下都不再换套 → 不会中途重播。
		// ⚠️ 这里**不看 `e.active()`**：客户端镜像的 `elapsed` 和状态包可能差一拍（`elapsed` 先到
		//    `total`，服务端那一 tick 还是 RELOAD）。之前用 `active()` 卡着，那一拍上层会掉到
		//    `stand_shooting_hold` —— 表现就是"换弹动画断在半截"。状态包一到就会改写 state，所以只认它。
		if (e.state == TkGun.State.RELOAD) {
			return "reload_upper";
		}
		if (e.active() && e.state == TkGun.State.EQUIP) {
			return "equip_upper";
		}
		boolean holding = holdingGunUp(entity);
		String moveAnim = TkGunClient.walkAnimation(entity.getId());
		// Keep the split upper/lower representation through a walk-to-idle
		// transition. Switching from idle_upper to full idle changes the same
		// yaw from chest=45/body=0 to body=45/chest=0; those pivots differ and
		// produced a small lateral pop in the chest and PlayerAnimator bridge.
		if (!holding && (moveAnim == null || moveAnim.startsWith("walk_"))) {
			return "idle_upper";
		}
		// 奔跑时让作者完整 run 的上半身动作播放，不被 stand_shooting_hold 覆盖。
		if ("run".equals(moveAnim) || ((net.minecraft.entity.player.PlayerEntity) entity).isSprinting()) {
			return null;
		}
		if (holding) {
			// 腰射：开火那一遍整段重播；只是举着枪 → 端枪静姿（别空放一发后坐）
			return firing ? "stand_shooting" : "stand_shooting_hold";
		}
		// Focus/full-body states above still use their authored complete clips.
		// Non-aiming locomotion deliberately keeps idle_upper for a stable split pose.
		return null;
	}

	public static boolean upperLayerActive(Entity entity) {
		return upperAnimationFor(entity) != null;
	}

	/** 这位玩家举着枪吗（本地玩家看右键有没有按；别的玩家看"他正在用这把枪"）。 */
	private static boolean holdingGunUp(Entity entity) {
		if (entity == net.minecraft.client.MinecraftClient.getInstance().player) {
			// **不可瞄准的状态（翻滚加速窗口）连"举枪静姿"也不叠**（用户 2026-10-17：不可右键瞄准的状态
			// 同步屏蔽右键输入）—— 否则右键还按着时上半身照样摆端枪姿势。
			return net.minecraft.client.MinecraftClient.getInstance().options.useKey.isPressed()
					&& net.minecraft.client.MinecraftClient.getInstance().currentScreen == null
					&& com.tk.gun.client.GunCamera.aimAllowed(
							net.minecraft.client.MinecraftClient.getInstance());
		}
		return entity instanceof net.minecraft.entity.LivingEntity living && living.isUsingItem();
	}

	/** {@link #pickUpper} 的"变化才打日志"用。 */
	private String lastLoggedUpper = "-";

	/**
	 * **腰射 / 行走射击**：正在开枪，而且**没进专注**（没架枪）。
	 *
	 * <p>这种时候腿交给走路/待机那条动画，上半身由 {@link #pickUpper} 叠 `stand_shooting`；
	 * 进了专注（架枪）就换成全身的 `Focus_shooting[2..7]`（抬着炮精瞄 + 仰角档），不叠层。
	 */
	public static boolean hipFire(Entity entity) {
		if (!(entity instanceof net.minecraft.entity.player.PlayerEntity)) {
			return false;
		}
		GunClientState.Entry e = GunClientState.get(entity.getId());
		return e != null && e.active() && e.state == TkGun.State.FIRE && !e.focus;
	}

	private static Entity entityOf(AnimationState<BowgunRig> state) {
		Object raw = state.getExtraData().get(DataTickets.ENTITY);
		return raw instanceof Entity entity ? entity : null;
	}

	// 2026-10-15 material v3: aim elevation is NOT picked by code any more --
	// the author removed the _22.5/_45 variants and drives the chest rotation with Molang
	// (chest.rotation.x = -query.body_x_rotation / 3, GeckoLib evaluates it).
	// The old "pick a tier + lift the chest bone" block was deleted here.

	/** 走路时该播哪一段（四方向走动 / 跑）；非专注普通离地切 fall_lower 防空中踏步；没在动就给待机。 */
	private static String walkOrIdle(Entity entity) {
		if (entity instanceof net.minecraft.entity.player.PlayerEntity p
				&& !TkGun.isMeleeWeapon(p)
				&& !GunClientState.focusish(entity.getId())
				&& com.tk.gun.GunAirborneRules.isOrdinaryAirborne(p)) {
			return "fall_lower";
		}
		String walk = TkGunClient.walkAnimation(entity.getId());
		if (walk != null) {
			return walk;
		}
		// **静止时：专注里播作者新加的 `Focus` 循环动画**（用户 2026-10-17："资源文件夹中添加了 Focus
		// 循环动画，此动画用来防止专注射击被 idle 等其他动画覆盖"）；其余情况才是待机。
		return GunClientState.focusish(entity.getId()) ? "Focus_hold" : "idle";
	}

	/**
	 * 同上，但只取**下半身版**（`idle_lower` / `run_lower` / `walk_front_lower`…）。
	 *
	 * <p>用户 2026-10-17："在奔跑状态下满弹匣装填动画未生效" —— 作者的位移动画都是全身的，
	 * 会把上半身叠层（换弹 / 端枪）的手臂、枪、胸一起盖掉。上半身叠层在场时腿这条只播 `*_lower`，
	 * 两条控制器各管各的骨头，叠层的动作必然可见。`*_lower` 由导出脚本 `derive_lower_variants()` 生成。
	 */
	private static String walkOrIdleLower(Entity entity) {
		if (entity instanceof net.minecraft.entity.player.PlayerEntity p
				&& !TkGun.isMeleeWeapon(p)
				&& com.tk.gun.GunAirborneRules.isOrdinaryAirborne(p)) {
			return "fall_lower";
		}
		String walk = TkGunClient.walkAnimation(entity.getId());
		return (walk == null ? "idle" : walk) + "_lower";
	}

	/**
	 * Supplies authored body/leg channels for ATK 2/3/4 while the upper
	 * controller plays the complete attack. Derived lower clips carry no
	 * sound, particle, or timeline events, so playing them here cannot
	 * duplicate the attack's authored feedback.
	 */
	private static String meleeLowerAnimation(GunClientState.Entry entry) {
		if (entry == null) {
			return "idle_lower";
		}
		String base;
		if (entry.state == TkGun.State.MELEE) {
			if (entry.meleeReturning) {
				base = TkGun.meleeReturnAnimation(entry.shotIndex);
			} else if (entry.meleeHoldOver) {
				base = "ATK_EX-Strike";
			} else if (TkGun.isMeleeExReadyStep(entry.shotIndex)
					&& entry.elapsed >= TkGun.meleeExMainEndTick(entry.shotIndex)) {
				// Keep authored EX-ready legs planted during ATK_EX_hold.
				base = TkGun.meleeAnimation(entry.shotIndex);
			} else {
				base = TkGun.meleeAnimation(entry.shotIndex);
			}
		} else {
			base = entry.lastMeleeAnimation;
		}
		if (base != null && base.endsWith("_upper")) {
			base = base.substring(0, base.length() - "_upper".length());
		}
		return base != null && MELEE_LOWER_BASES.contains(base)
				? base + "_lower" : "idle_lower";
	}

	/** 走路那几段（循环播放，静止时必须被 idle 顶掉）。 */
	private static final Set<String> WALK_ANIMS = Set.of(
			"walk_front", "walk_back", "walk_left", "walk_right", "run",
			"veritas_accelerated_run");

	private static boolean isVeritasFocusChange1WrapClip(String name) {
		if (name == null) {
			return false;
		}
		return "Focus_ready".equals(name)
				|| "sliding_fast_ready".equals(name)
				|| "rolling_fast_ready".equals(name)
				|| "rolling_fast_ready_settle".equals(name)
				|| "Focus_ready_quick".equals(name)
				|| "Focus_hold".equals(name)
				|| "Overheat".equals(name)
				|| name.startsWith("Focus_shooting")
				|| "Focus_over_shooting".equals(name);
	}

	private static boolean isVeritasAcceleratedRun(Entity entity, GunClientState.Entry entry) {
		if (entry == null || entry.focus || !GunClientState.dashing(entity.getId())
				|| !(entity instanceof net.minecraft.entity.player.PlayerEntity player)
				|| !TkGun.definition(player).id().equals(TkGun.id("veritas_et_justitia"))) {
			return false;
		}
		boolean movementState = entry.state == TkGun.State.IDLE
				|| entry.state == TkGun.State.RUN
				|| entry.state == TkGun.State.ROLL_TO_IDLE
				|| (entry.state == TkGun.State.ROLL && !entry.active());
		return movementState
				&& (TkGunClient.isMoving(entity.getId())
						|| TkGunClient.hasMovementInput(entity.getId()));
	}

	/**
	 * **"人已经停下、但当前还在播走路段"** 吗（用户 2026-10-16："静止时 idle 动画未能覆盖 walk 系列动画"）。
	 *
	 * <p>为什么需要它：走路段是 {@code loop} 动画，而 {@code pick()} 里有几条路径是
	 * {@code PlayState.CONTINUE}（"保持上一段"：打完一发的 AIM_HOLD、射击余韵…）—— 一旦上一段是走路，
	 * CONTINUE 就把它一直循环下去，表现就是"站着原地踏步"，idle 上不来。
	 *
	 * <p>排除项：正在播**一次性全身动作**（翻滚/滑铲/过热/换弹/进专注的过门/收枪）时不插手，
	 * 那些动作本来就该盖住腿。
	 */
	private boolean stillAndWasWalking(Entity entity, GunClientState.Entry e) {
		if (TkGunClient.isMoving(entity.getId())) {
			return false;
		}
		if (currentAnimationName == null || !WALK_ANIMS.contains(currentAnimationName)) {
			return false;
		}
		if (e != null && e.active()
				&& (e.state.isFullBodyClip() || e.state == TkGun.State.RELOAD
						|| e.state.isAimDeploy())) {
			return false;       // 一次性全身动作 / 过门动画：不插手
		}
		return true;
	}

	/** 按当前动作状态挑动画。CONTINUE = 什么都不动（保持上一段），STOP = 交回默认姿势。 */
	private PlayState pick(AnimationState<BowgunRig> state) {
		recoverStoppedController(state);
		Entity entity = entityOf(state);
		if (entity == null) {
			// 同上：宁可给个待机姿势也不要 STOP（STOP = 整模型弹回 geo 初始姿势）
			return play(state, "idle");
		}
		GunClientState.Entry e = GunClientState.get(entity.getId());
		if (com.tk.gun.client.SoulAnchorSkillClientState
				.gunSliding(entity.getId())
				|| com.tk.gun.client.SoulAnchorSkillClientState
						.gunSlidingToIdle(entity.getId())
				|| com.tk.gun.client.SoulAnchorSkillClientState
						.gunSlidingToRun(entity.getId())) {
			// Chain-slide owns both upper and lower body. Stop locomotion so a
			// residual run/walk controller cannot replace its authored legs.
			fullBodyAnimationName = null;
			activeLowerClip = null;
			defaultUpperClip = null;
			state.getController().transitionLength(0);
			return PlayState.STOP;
		}
		if (com.tk.gun.client.SoulAnchorSkillClientState
				.playerDragging(entity.getId())) {
			// Pulling owns the complete player pose. Driving this clip through
			// Layer 3 fullbody also neutralizes omitted bones cleanly.
			com.tk.gun.client.SoulAnchorSkillClientState.Entry soulAnchor =
					com.tk.gun.client.SoulAnchorSkillClientState
							.get(entity.getId());
			if (soulAnchor != null
					&& soulAnchor.revision() != baseAnchorRevision) {
				baseAnchorRevision = soulAnchor.revision();
				requestFullBodyReset();
				state.getController().forceAnimationReset();
			}
			if (soulAnchor != null && soulAnchor.swordSkill()) {
				return pickCombatMelee(state, e);
			}
			state.getController().transitionLength(0);
			return play(state,
					com.tk.gun.client.SoulAnchorSkillClientState
							.animationName(entity.getId()));
		}
		if (com.tk.gun.client.SoulAnchorSkillClientState
				.ready(entity.getId())) {
			if (entity instanceof net.minecraft.entity.player.PlayerEntity player
					&& TkGun.isMeleeWeapon(player)) {
				return pickCombatMelee(state, e);
			}
			String walk = TkGunClient.walkAnimation(entity.getId());
			return play(state, walk == null ? "idle" : walk);
		}
		if (WarBannerSkillClientState.isActive(entity.getId())) {
			if (entity instanceof net.minecraft.entity.player.PlayerEntity player
					&& TkGun.isBasicCombatWeapon(player)) {
				return pickCombatMelee(state, e);
			}
			state.getController().transitionLength(0);
			return play(state, "skill_flag_gun");
		}
		if (entity instanceof net.minecraft.entity.player.PlayerEntity player
				&& TkGun.isMeleeWeapon(player)) {
			return pickCombatMelee(state, e);
		}
		if (e != null && e.airborneIdle) {
			return play(state,
					entity instanceof net.minecraft.entity.player.PlayerEntity player
							&& player.getVelocity().y <= 0.01D
							? "fall" : "idle");
		}
		if (isVeritasAcceleratedRun(entity, e)) {
			// New Veritas roll / roll_loop ends on the exact veritas_accelerated_run
			// start pose, so hand off directly without crossfade pop.
			if (isRollClip(currentAnimationName)
					|| "roll_to_idle".equals(currentAnimationName)
					|| "sliding-run".equals(currentAnimationName)
					|| "sliding-idle".equals(currentAnimationName)) {
				state.getController().transitionLength(0);
			}
			return play(state, "veritas_accelerated_run");
		}
		if (e != null && e.state == TkGun.State.ROLL_TO_IDLE
				&& entity instanceof net.minecraft.entity.player.PlayerEntity player
				&& TkGun.definition(player).id().equals(
						TkGun.id("veritas_et_justitia"))) {
			// Veritas has no authored roll recovery transition.
			return play(state, "idle");
		}
		boolean isDashMelee = e != null && (e.active() || e.meleeAwaitUntil > 0)
				&& e.state == TkGun.State.MELEE && !e.meleeReturning
				&& e.shotIndex == 2
				&& e.total == TkGun.MELEE_DASH_TOTAL_TICKS;
		if (isDashMelee) {
			// Smooth 2-tick blend from roll / roll_loop early-cancel into ATK_run;
			// 0-tick when already in ATK_run; 1-tick from locomotion.
			state.getController().transitionLength(
					"ATK_run".equals(currentAnimationName) ? 0
							: (isRollClip(currentAnimationName) ? 2 : 1));
			e.lastMeleeAnimation = "ATK_run";
			return play(state, "ATK_run");
		}
		state.getController().transitionLength(1);
		// **上半身叠层模式**（腰射举枪 / 架枪走动 / 换弹走动）：这条控制器只负责腿，
		// 上身交给 `upper` 那条（GeckoLib 里后注册的控制器覆盖先注册的，按骨骼生效）——
		// 这样"架枪走路""边走边换弹"都是"上身保持姿势 + 腿在走"，见 upperAnimationFor 的表。
		if (upperLayerActive(entity)) {
			// Close-combat clips own the complete attack presentation. Keep the
			// lower controller on a stable lower-body base instead of selecting
			// walk_*/run_lower while the attack upper layer is active. This also
			// covers the short grace period after the server state changes.
			if (e != null && (e.state == TkGun.State.MELEE
					|| GunClientState.meleeGraceActive(entity.getId()))) {
				if (e.state == TkGun.State.MELEE && e.meleeReturning
						&& TkGunClient.isMoving(entity.getId())) {
					return play(state, walkOrIdleLower(entity));
				}
				String lowerMelee = meleeLowerAnimation(e);
				if ((("ATK_EX-ready_lower".equals(currentAnimationName)
						|| "ATK_3-EX-ready_lower".equals(currentAnimationName)
						|| "ATK_EX_hold_lower".equals(currentAnimationName))
						&& ("ATK_3_lower".equals(lowerMelee)
								|| "ATK_EX-Strike_lower".equals(lowerMelee)))
						|| (("idle_lower".equals(currentAnimationName)
								|| "ATK_run-1_lower".equals(currentAnimationName))
								&& "ATK_2_lower".equals(lowerMelee))
						|| (("ATK_2_lower".equals(currentAnimationName)
								|| "ATK_3-2_lower".equals(currentAnimationName))
								&& "ATK_EX-ready_lower".equals(lowerMelee))
						|| ("ATK_3_lower".equals(currentAnimationName)
								&& ("ATK_3-2_lower".equals(lowerMelee)
										|| "ATK_3-EX-ready_lower".equals(lowerMelee)))
						|| ("ATK_run".equals(currentAnimationName)
								&& ("ATK_run-1_lower".equals(lowerMelee)
										|| "ATK_run_SP-Load_lower".equals(lowerMelee)))
						|| (("veritas_accelerated_run".equals(currentAnimationName)
								|| isRollClip(currentAnimationName))
								&& "roll_SP-Load_lower".equals(lowerMelee))
						|| (("ATK_2_lower".equals(currentAnimationName)
								|| "ATK_3-2_lower".equals(currentAnimationName))
								&& "ATK_2_SP-Load_lower".equals(lowerMelee))
						|| ("ATK_3_lower".equals(currentAnimationName)
								&& "ATK_3_SP-Load_lower".equals(lowerMelee))
						|| ("ATK_EX-Strike_lower".equals(currentAnimationName)
								&& "ATK_EX-Strike_SP-Load_lower".equals(lowerMelee))
						|| (currentAnimationName != null
								&& currentAnimationName.endsWith("_SP-Load_lower")
								&& ("SP-Load_to_idle_lower".equals(lowerMelee)
										|| "ATK_SP_windup_lower".equals(lowerMelee)))
						|| (("ATK_SP_windup_lower".equals(currentAnimationName)
								|| "ATK_SP2_chain_lower".equals(currentAnimationName))
								&& ("ATK_SP2_chain_lower".equals(lowerMelee)
										|| "ATK_SP_chain_lower".equals(lowerMelee)))) {
					state.getController().transitionLength(0);
				}
				if (("ATK_SP2_chain_lower".equals(lowerMelee)
						|| "ATK_SP_chain_lower".equals(lowerMelee))
						&& lowerMelee.equals(currentAnimationName)
						&& e.shotSeq != lastShotSeq) {
					lastShotSeq = e.shotSeq;
					fullBodyAnimationName = null;
					activeLowerClip = lowerMelee;
					defaultUpperClip = "idle_upper";
					state.getController().transitionLength(
							"ATK_SP2_chain_lower".equals(lowerMelee) ? 0 : 2);
					state.getController().forceAnimationReset();
					return state.setAndContinue(
							RawAnimation.begin().thenPlayAndHold(lowerMelee));
				}
				if ("ATK_SP2_chain_lower".equals(lowerMelee)
						|| "ATK_SP_chain_lower".equals(lowerMelee)) {
					lastShotSeq = e.shotSeq;
				}
				return play(state, lowerMelee);
			}
			// **静止时 idle 必须盖掉走路段**（叠层模式下只用下半身 `idle_lower`，避免全身 `idle` 覆盖上身控制器）。
			if (stillAndWasWalking(entity, e)) {
				return play(state, walkOrIdleLower(entity));
			}
			// ⚠️ 2026-10-17（用户："在奔跑状态下满弹匣装填动画未生效"）：上半身叠层在场时，
			// 腿这条**只播 `*_lower`**（只含 `body` + 两条腿的派生版本）—— 作者的 `run/walk_*/idle`
			// 都是全身动画，会把叠层（换弹/端枪）的手臂、枪、胸一起盖掉；奔跑幅度大时尤其明显。
			// ⚠️ 2026-10-17（用户："在idle时装满弹匣弹并进行走时腿部动画失效"）：**换弹期间的腿单独定**，
			// 不能靠 `walkOrIdleLower()` 一句话敷衍 —— 站定换弹时那条会给出 `idle_lower`（普通站姿），
			// 作者整段 `reload` 的**腿部动作**（下蹲再起身，`leg_left` 转了 −67.5°）就丢了。
			//   * 在动（走 / 跑）→ `walk_*_lower` / `run_lower`：腿在走，上半身仍是 `reload_upper`；
			//   * 站定 → `reload_lower`：作者整段 `reload` 的下半身，该有的蹲姿在。
			// 起步 / 停下只是换这条下半身动画；`upper` 那条全程 `reload_upper`、不重播（见 pickUpper）。
			if (e != null && e.active() && e.state == TkGun.State.RELOAD) {
				return TkGunClient.isMoving(entity.getId())
						? play(state, walkOrIdleLower(entity))
						: play(state, "reload_lower");
			}
			if (e != null && e.active() && e.state == TkGun.State.EQUIP) {
				state.getController().transitionLength(0);
				return TkGunClient.isMoving(entity.getId())
						? play(state, walkOrIdleLower(entity))
						: play(state, "equip_lower");
			}
			String lowerNext = walkOrIdleLower(entity);
			if (("reload_lower".equals(currentAnimationName)
					|| "equip_lower".equals(currentAnimationName)
					|| "sliding-idle".equals(currentAnimationName)
					|| (currentAnimationName != null
							&& currentAnimationName.endsWith("_to_idle_lower")))
					&& "idle_lower".equals(lowerNext)) {
				state.getController().transitionLength(0);
			}
			return play(state, lowerNext);
		}
		if (e != null && e.active()) {
			switch (e.state) {
				case FIRE: {
					// **腰射 / 行走射击**（没进专注）：腿交给走路/待机那条动画（这条控制器只管全身，
					// 射击那部分不碰），上半身的 `stand_shooting` 由 pickUpper 那条控制器叠上去。
					// 用户 2026-10-15："不按技能的时候，长按右键就直接用行走射击的动画射击"。
					if (hipFire(entity)) {
						return play(state, walkOrIdle(entity));
					}
					// **专注里**（架着枪）：第 N 发播第 N 段（Focus_shooting / 2..7）。
					// 每发动画名称不同；重新装填后重复使用同一动画时，需要新的 RawAnimation 实例才能重播。
					// 给一个新实例。（抬枪角度由动画里的 Molang 自己算，见上面的注释。）
					String name = TkGun.shotAnimation(e.shotIndex, e.maxShotIndex);
					state.getController().transitionLength(0);
					// **靠服务端的射击序号重播**（2026-10-17）：序号一变就给一份新的 RawAnimation 实例，
					// GeckoLib 才会从头播。原来用"包刚到的那一两 tick（`e.elapsed <= 1`）"当信号，
					// 点按一快就会漏掉一次重播 —— 用户报的"点按过快射击动画丢失"。
					if (e.shotSeq != lastShotSeq) {
						lastShotSeq = e.shotSeq;
						fastFocusHoldBlendUntil = -1;
						requestFullBodyReset();
						return play(state, name);
					}
					return play(state, name);
				}
				case AIM:
					return play(state, "Focus_ready");
				case AIM_FAST:
				case AIM_SLIDE:
					// Restore the original quick-deploy clip for every gun.
					return play(state, "sliding_fast_ready");
				case AIM_ROLL: {
					boolean settle = e != null
							&& e.shotIndex == TkGun.AIM_ROLL_SETTLE_SHOT_INDEX;
					String rollFocusClip = settle
							? "rolling_fast_ready_settle" : "rolling_fast_ready";
					if (isVeritasFocusChange1WrapClip(currentAnimationName)
							|| isRollClip(currentAnimationName)) {
						// Avoid 360->0 Euler unwind on body.x (from roll) or Veritas change1 (from Focus).
						state.getController().transitionLength(0);
					}
					return play(state, rollFocusClip);
				}
				case AIM_HOLD: {
					// 打完一发的"保持"：**什么都不换**，停在上一段射击动画的最后一帧
					// （用户 2026-10-13："射击完保持尾针，别做成收枪动作"）。
					// ⚠️ 这里必须是 CONTINUE：换成 play(...) 会从头重播那段（= 又变成"举枪动作"），
					//    而 STOP 更糟（GeckoLib 会把整模型弹回 geo 初始姿势）。
					// Focus itself locks movement before the rig is sampled. Raw
					// WASD may still be pressed without producing motion, so using
					// it here would inject walk_front over the deployment tail.
					// **架枪保持 = 播 `Focus` 循环**（2026-10-17 用户给了这段循环动画，专门用来防
					// "专注姿势被 idle 之类顶掉"）。以前这里是 CONTINUE（保持上一发尾帧），
					// 状态包稍有偏差就会掉回 idle。
					// rolling_fast_ready ends at body.x = 360 deg (equivalent to Focus_hold 0 deg)
					// and converges seamlessly onto Focus_hold@0; hand off at 0 ticks so GeckoLib
					// never unwinds body.x backward by 360 deg. Keep 3-tick blend for sliding/mortar.
					if ("rolling_fast_ready".equals(currentAnimationName)
							|| "rolling_fast_ready_settle".equals(currentAnimationName)) {
						fastFocusHoldBlendUntil = -1;
					} else if ("sliding_fast_ready".equals(currentAnimationName)
							|| "Mortar_to_Focus".equals(currentAnimationName)) {
						fastFocusHoldBlendUntil =
								TkGunClient.ticks() + FAST_FOCUS_TO_HOLD_BLEND_TICKS;
					}
					boolean blendFastFocus =
							TkGunClient.ticks() < fastFocusHoldBlendUntil;
					state.getController().transitionLength(
							blendFastFocus ? FAST_FOCUS_TO_HOLD_BLEND_TICKS : 0);
					return e == null
							? play(state, "Focus_hold")
							: play(state, TkGun.focusHoldAnimation(e.shotIndex, e.maxShotIndex));
				}
				case SKILL_JUMP:
					state.getController().transitionLength(3);
					return play(state, GunClientState.skillJumpAnimation(entity.getId()));
				case FALL_ATTACK:
					state.getController().transitionLength(2);
					if (e != null && e.fallAttackTailPose) {
						return play(state, "fall_attack");
					}
					return play(state, "fall");
				case FALL_ATTACK_RECOVERY: {
					if (canEarlyExitRecovery(e, entity)) {
						String move = walkOrIdle(entity);
						if (isMovingLocomotion(move)) {
							state.getController().transitionLength(RECOVERY_TO_MOVE_BLEND_TICKS);
							return play(state, move);
						}
					}
					state.getController().transitionLength(2);
					return play(state, "fall_attack_over_to_idle");
				}
				case MORTAR_READY:
					state.getController().transitionLength(0);
					return play(state, "Mortar_ready");
				case FOCUS_TO_MORTAR:
					state.getController().transitionLength(2);
					return play(state, "Focus_to_Mortar");
				case MORTAR_TO_FOCUS:
					state.getController().transitionLength(0);
					return play(state, "Mortar_to_Focus");
				case MORTAR_HOLD:
					state.getController().transitionLength(0);
					return play(state, "Mortar_hold");
				case MORTAR_FIRE:
					state.getController().transitionLength(0);
					return play(state, "Mortar_fire");
				case MORTAR_OVER: {
					if (canEarlyExitRecovery(e, entity)) {
						String move = walkOrIdle(entity);
						if (isMovingLocomotion(move)) {
							state.getController().transitionLength(RECOVERY_TO_MOVE_BLEND_TICKS);
							return play(state, move);
						}
					}
					state.getController().transitionLength(0);
					return play(state, "Mortar_over");
				}
				case OVER: {
					if (canEarlyExitRecovery(e, entity)) {
						String move = walkOrIdle(entity);
						if (isMovingLocomotion(move)) {
							state.getController().transitionLength(RECOVERY_TO_MOVE_BLEND_TICKS);
							return play(state, move);
						}
					}
					// Focus_over starts from the crouched posture. A blended
					// transition from idle_lower briefly shows a standing pose.
					state.getController().transitionLength(0);
					return play(state, "Focus_over");
				}
				case RELOAD:
					// **腿那一半**（上身那半由 `upper` 控制器全程播 `reload_upper`，不重播）：
					//   * 站定/待机 → `reload_lower` = 作者整段 `reload` 的下半身（body + 两条腿），
					//     这样"整段换弹"的观感是完整的；
					//   * 走/跑起来 → 立刻换成 `walk_*_lower` / `run_lower`，腿不再被换弹按在原地
					//     （用户 2026-10-17："idle 时装满弹匣并进行走时腿部动画失效"）。
					return TkGunClient.isMoving(entity.getId())
							? play(state, walkOrIdleLower(entity))
							: play(state, "reload_lower");
				case OVERHEAT:
					// 2026-10-13 新素材：作者补了**专用过热动画** Overheat（2 秒，
					// 抬枪排汽 → 定格 → 放下）。这就是用户要的"出伤帧立刻触发 overheat 动画"。
					state.getController().transitionLength(0);
					return play(state, "Overheat");
				case INSPECT:
					// 过载连射那段（4 秒），只在 /mechaniciancombat state <p> inspect 里看到
					return play(state, TkGun.overShootingAnimation());
				case SLIDE:
					if ("veritas_accelerated_run".equals(currentAnimationName)
							|| isRollClip(currentAnimationName)
							|| isVeritasFocusChange1WrapClip(currentAnimationName)) {
						// Veritas sliding@0 aligns identically with veritas_accelerated_run
						// and roll end; 0-tick handoff prevents arms/gun crossfade smear
						// and 360->0 change1 Euler unwind when cancelling Focus.
						state.getController().transitionLength(0);
					}
					return play(state, "sliding");
				case SLIDE_READY:
					return play(state, "sliding_fast_ready");
				case SLIDE_TO_IDLE:
					state.getController().transitionLength(0);
					return play(state, "sliding-idle");
				case SLIDE_TO_RUN:
					state.getController().transitionLength(0);
					return play(state, "sliding-run");
				case ROLL: {
					boolean veritasRollLoop = e.shotIndex == TkGun.VERITAS_ROLL_LOOP_SHOT_INDEX
							&& entity instanceof net.minecraft.entity.player.PlayerEntity p
							&& TkGun.definition(p).id().equals(TkGun.id("veritas_et_justitia"));
					String rollClip = veritasRollLoop ? "roll_loop" : "roll";
					if (isVeritasFocusChange1WrapClip(currentAnimationName)) {
						// Avoid 360->0 change1 reverse spin when rolling out of Veritas Focus.
						state.getController().transitionLength(0);
					} else if (veritasRollLoop && "ATK_run".equals(currentAnimationName)) {
						// roll_loop@0 matches ATK_run end (0.2083 s slice); short 2-tick blend absorbs
						// the small delta when cancelling ATK_run at tick 8 (0.40 s).
						state.getController().transitionLength(2);
					} else if ("ATK_run".equals(currentAnimationName)
							|| (currentAnimationName != null
									&& (currentAnimationName.endsWith("_SP-Load_lower")
											|| "SP-Load_to_idle_lower".equals(currentAnimationName)
											|| currentAnimationName.startsWith("ATK_SP")))
							|| (upperName != null
									&& (upperName.endsWith("_SP-Load_upper")
											|| "SP-Load_to_idle_upper".equals(upperName)
											|| upperName.startsWith("ATK_SP")))) {
						state.getController().transitionLength(3);
					}
					return play(state, rollClip);
				}
				case ROLL_TO_IDLE: {
					String move = walkOrIdle(entity);
					if ("run".equals(move)
							&& TkGunClient.hasMovementInput(entity.getId())) {
						state.getController().transitionLength(0);
						return play(state, "run");
					}
					if (canEarlyExitRecovery(e, entity)) {
						if (isMovingLocomotion(move)) {
							state.getController().transitionLength(RECOVERY_TO_MOVE_BLEND_TICKS);
							return play(state, move);
						}
					}
					return play(state, "roll_to_idle");
				}
				case ROLL_TO_RUN:
					return play(state, "focus-roll-run");
				case MELEE: {
					if (e.meleeReturning && canEarlyExitRecovery(e, entity)) {
						String move = walkOrIdle(entity);
						if (isMovingLocomotion(move)) {
							state.getController().transitionLength(RECOVERY_TO_MOVE_BLEND_TICKS);
							return play(state, move);
						}
					}
					// Locomotion must not take over the legs mid-attack.
					return play(state, meleeLowerAnimation(e));
				}
				case IDLE: {
					// 待机 / 四方向走动 / 跑：全都看"有没有真在动、往哪个方向动"
					String target = walkOrIdle(entity);
					if (("sliding-run".equals(currentAnimationName)
							&& "run".equals(target))
							|| isVeritasFocusChange1WrapClip(currentAnimationName)) {
						state.getController().transitionLength(0);
					} else {
						state.getController().transitionLength(locomotionTransitionTicks(target));
					}
					return play(state, target);
				}
				default:
					break;
			}
		}
		if (entity instanceof net.minecraft.entity.player.PlayerEntity player) {
			String walk = TkGunClient.walkAnimation(entity.getId());
			if (walk != null) {
				state.getController().transitionLength(
						isVeritasFocusChange1WrapClip(currentAnimationName)
								? 0 : locomotionTransitionTicks(walk));
				return play(state, walk);
			}
		}
		if (GunClientState.holdingShotFire(entity.getId())) {
			if (stillAndWasWalking(entity, e)) {
				String target = walkOrIdle(entity);
				state.getController().transitionLength(
						isVeritasFocusChange1WrapClip(currentAnimationName)
								? 0 : locomotionTransitionTicks(target));
				return play(state, target);
			}
			return PlayState.CONTINUE;
		}
		String fallbackTarget = walkOrIdle(entity);
		state.getController().transitionLength(
				isVeritasFocusChange1WrapClip(currentAnimationName)
						? 0 : locomotionTransitionTicks(fallbackTarget));
		return play(state, fallbackTarget);
	}

	/**
	 * 作者在动画文件里标的循环语义：**只有 run 是 loop=true**，其余都是 hold_on_last_frame
	 * （播一次、停在最后一帧）。
	 *
	 * <p>⚠️ 别一律 thenLoop：Focus_ready 开头就是个"下蹲起势"，循环播就变成"一直在重复下蹲"，
	 * 而且所有姿势永远停在最开头几帧（看着像动作和枪都不对）——2026-10-12 用户实测。
	 * {@code RawAnimation} 也必须缓存：每帧 new 一个新的会被 GeckoLib 当成新动画从头播。
	 */
	/**
	 * 循环播放的那几段（= 作者在 bbmodel 里标 `loop` 的：待机 + 四方向走动 + 跑）。
	 * 其余全是"播一次、停在最后一帧"。
	 */
	private static final Set<String> LOOPING = new HashSet<>(Set.of(
			"idle", "run", "walk_front", "walk_back", "walk_left", "walk_right",
			"GS_walk_front", "GS_walk_back", "GS_walk_left", "GS_walk_right",
			"GS_run", "idle-gallop", "veritas_accelerated_run",
			"Focus_hold", "idle_upper", "ATK_EX_hold", "chain_ready2"));
	private static final Map<String, RawAnimation> RAW = new HashMap<>();

	private static RawAnimation rawFor(String name) {
		// ⚠️⚠️ 非循环动画必须用 **thenPlayAndHold**（GeckoLib 4.8 的实际方法名），绝不能是 thenPlay！
		// thenPlay = 播一次就结束 → GeckoLib 把控制器 **STOP** 掉；控制器一停，AnimationProcessor 里
		// "这一帧没有通道的骨骼重置回 initial snapshot" 就会把整模型拉回 geo 初始姿势 —— 表现就是
		// "连打完 / 动画自动结束后，枪卡在模型原位、fire1..6 / dash 特效平面 scale=1 全摊出来"。
		// 用户 2026-10-13 第三次报这个症状，根因就在这一行（上次只堵了 PlayState.STOP，没堵 thenPlay）。
		return RAW.computeIfAbsent(name, n -> isLooping(n)
				? RawAnimation.begin().thenLoop(n)
				: RawAnimation.begin().thenPlayAndHold(n));
	}

	/**
	 * GeckoLib keeps currentRawAnimation after STOP. Restoring the same clip
	 * (idle/idle_upper/close are common cases) otherwise hits setAnimation's
	 * equality fast path and leaves the controller STOPPED indefinitely.
	 */
	private void recoverStoppedController(AnimationState<BowgunRig> state) {
		AnimationController<BowgunRig> controller = state.getController();
		if (controller.getAnimationState() == AnimationController.State.STOPPED) {
			Entity entity = entityOf(state);
			GunClientState.Entry entry =
					entity == null ? null
							: GunClientState.get(entity.getId());
			if (entry != null && entry.state == TkGun.State.MELEE
					&& entry.meleeReturning
					&& currentAnimationName != null
					&& currentAnimationName.endsWith("_back-idle")) {
				// The one-shot recovery already completed. Let the caller switch
				// to idle instead of resetting and replaying the cached clip.
				return;
			}
			controller.forceAnimationReset();
		}
	}

	/**
	 * 这一段是不是**循环**播放。
	 *
	 * <p>除了作者标了 loop 的那几段，`*_lower`（下半身派生版，见导出脚本 `derive_lower_variants()`）
	 * 也必须循环 —— 它们就是 `idle/run/walk_*` 本人，只是去掉了上半身通道；
	 * 用 `thenPlayAndHold` 会让腿播一次就定住。
	 *
	 * <p>例外：`reload_lower`（作者整段 `reload` 的下半身）是**一次性**的 —— 源动画标
	 * `hold_on_last_frame`，循环播会让腿在装填窗口里反复"蹲下取弹"（末尾跳回第一帧）。
	 */
	private static boolean isLooping(String name) {
		if (name.endsWith("_lower")) {
			String base = name.substring(0, name.length() - "_lower".length());
			return LOOPING.contains(base);
		}
		if (name.endsWith("_upper")) {
			String base = name.substring(0, name.length() - "_upper".length());
			return LOOPING.contains(base);
		}
		return LOOPING.contains(name);
	}

	private static boolean isRollClip(String name) {
		return "roll".equals(name) || "roll_loop".equals(name);
	}

}
