package com.tk.gun;

import com.tk.gun.api.FortressDestroyerGun;
import com.tk.gun.api.AbyssalAncientCannonGun;
import com.tk.gun.api.GunDefinition;
import com.tk.gun.api.GunRegistry;
import com.tk.gun.api.VeritasEtJustitiaGun;
import com.tk.gun.entity.WarBannerEntity;
import com.tk.gun.item.BowgunItem;
import com.tk.gun.mixin.ItemCooldownManagerAccessor;
import com.tk.gun.net.GunFirePayload;
import com.tk.gun.net.GunStatePayload;
import com.tk.gun.projectile.ProjectileHitResolver;
import com.tk.gun.projectile.ProjectileLifecycle;
import com.tk.gun.projectile.ProjectileShotProfile;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.projectile.TridentEntity;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.LightBlock;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.TridentItem;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.joml.Vector3f;

/** 服务端：物品注册 + 权威状态机（开火/过热/拉栓/滑铲/翻滚广播）。 */
public class TkGunServer implements ModInitializer {
	public static Item BOWGUN;
	public static Item ABYSSAL_ANCIENT_CANNON;
	public static Item VERITAS_ET_JUSTITIA;
	public static Item KINETIC_SWORD;
	public static Item THUNDER_HAMMER;
	public static Item BOLT;
	public static Item HUNTER_SPEAR;
	public static net.minecraft.block.Block ARMOR_DRESSING_STATION;
	public static net.minecraft.item.BlockItem ARMOR_DRESSING_STATION_ITEM;
	public static net.minecraft.block.entity.BlockEntityType<
			com.tk.gun.block.ArmorDressingStationBlockEntity>
			ARMOR_DRESSING_STATION_BLOCK_ENTITY;
	public static net.minecraft.block.Block ARCANE_ALLOY_BLOCK;
	public static net.minecraft.item.BlockItem ARCANE_ALLOY_BLOCK_ITEM;
	public static com.tk.gun.item.CombatBackpackItem COMBAT_BACKPACK;
	public static java.util.List<com.tk.gun.item.CombatBackpackItem> COMBAT_BACKPACKS;
	public static Item BACKPACK_CORE;
	public static Item PORTABLE_LAUNCHER;
	public static Item AUTO_PORTABLE_LAUNCHER;
	public static Item SUMMON_ANTENNA;
	public static Item GOLEM_DISPATCH_CAPSULE;
	public static Item FORTRESS_DISPATCH_CAPSULE;
	public static Item JUMP_BACKPACK_THRUSTER;
	public static Item MISSILE_BOX;
	public static Item WAR_BANNER;
	public static Item WAR_BANNER_FPA_MODEL;
	public static Item BACKPACK_COOLDOWN_RESET;
	public static Item MECHANICIAN_UNDERSUIT;
	public static Item BINDER_UNDERSUIT;
	public static Item STRIDER_UNDERSUIT;
	public static Item GUNNER_UNDERSUIT;
	public static Item HERALD_UNDERSUIT;
	public static Item MECHANICIAN_CHESTPLATE;
	public static Item MECHANICIAN_LEGGINGS;
	public static Item MECHANICIAN_BOOTS;
	public static Item PAULDRON_LEFT;
	public static Item UNDYING_TOTEM_PART;
	public static Item SOUL_CHAIN;
	public static Item SOUL_ANCHOR_PART;
	public static Item BOOT_THRUSTER_PART;
	public static Item INFUSED_LEATHER;
	public static Item ROSE_ALLOY_CYCLE_BATTERY;
	public static Item ROSE_QUARTZ_SOLUTION;
	public static Item ARCANE_ALLOY;
	/** 只用来给创造模式标签当图标的物品（`视觉/创造模式标签.png`）。 */
	public static Item TAB_ICON;
	/** 素材 `子弹` 文件夹里的 5 种子弹（顺序：切割/幽匿/爆破/玫瑰石英/破甲）。 */
	public static java.util.List<Item> BULLET_ITEMS;
	/**
	 * 翻滚结束后仍认作"快速蹲射意图"的宽限（tick）。
	 *
	 * <p>翻滚只有 {@link CombatRollHook#ROLL_DURATION} tick，而 Z 包要跨线程排队；
	 * 没有这段宽限时，输入晚到一拍就会看到 ROLL 已被收成 IDLE，从而降级成普通举枪。
	 * 这是玩法窗口，和 `roll` 动画长度无关。
	 */
	private static final int ROLL_FAST_FOCUS_GRACE_TICKS = 6;
	/**
	 * 翻滚键与专注键的组合输入缓冲：翻滚键之后这段时间内到的 Z（或带组合标记的 Z）
	 * 先缓存，等 ROLL 真正开始再兑现成 0.38s 快速蹲射。
	 */
	private static final int DODGE_COMBO_BUFFER_TICKS = 10;
	/** 翻滚 / 滑铲结束后继续屏蔽右键瞄准的时间（1 秒 = 20 tick）。 */
	public static final int AIM_LOCK_AFTER_DODGE_TICKS = 20;
	/** One-charge fallback cooldown used only when Combat Roll is absent. */
	private static final int FALLBACK_ROLL_COOLDOWN_TICKS = 80;
	/** Full-suit dodge cooldown starts after acceleration is interrupted. */
	public static final int ARMOR_DODGE_COOLDOWN_TICKS = 10;
	/** Deflect incoming projectiles early enough for the visual turn to clear the player. */
	private static final double KINETIC_SWORD_PROJECTILE_DEFLECT_RADIUS = 4.5D;
	/** A projectile must pass within this radius on its next movement tick. */
	private static final double KINETIC_SWORD_PROJECTILE_DANGER_RADIUS_SQ =
			2.25D;
	/** EX6 attraction annulus: outside 3x3, inside 9x9. */
	private static final double KINETIC_SWORD_EX_PULL_INNER_HALF_SIZE = 1.5D;
	private static final double KINETIC_SWORD_EX_PULL_OUTER_HALF_SIZE = 4.5D;
	/** Final center distance is just outside the player's 3x3 circular footprint. */
	private static final double KINETIC_SWORD_EX_PULL_RING_RADIUS = 1.55D;
	private static final int KINETIC_SWORD_EX_PULL_TICKS = 10;
	private static final int KINETIC_SWORD_EX_CAST_FX_TICKS = 9;
	private static final float KINETIC_SWORD_EX_DUST_DARK_R = 77.0F / 255.0F;
	private static final float KINETIC_SWORD_EX_DUST_DARK_G = 190.0F / 255.0F;
	private static final float KINETIC_SWORD_EX_DUST_DARK_B = 190.0F / 255.0F;
	private static final float KINETIC_SWORD_EX_DUST_MID_R = 125.0F / 255.0F;
	private static final float KINETIC_SWORD_EX_DUST_MID_G = 215.0F / 255.0F;
	private static final float KINETIC_SWORD_EX_DUST_MID_B = 190.0F / 255.0F;
	private static final float KINETIC_SWORD_EX_DUST_LIGHT_R = 216.0F / 255.0F;
	private static final float KINETIC_SWORD_EX_DUST_LIGHT_G = 237.0F / 255.0F;
	private static final float KINETIC_SWORD_EX_DUST_LIGHT_B = 237.0F / 255.0F;
	/** Backpack firework cycle: 1s CD + 3s cooldown + 1s ready. */
	private static final int BACKPACK_FIREWORK_COOLDOWN_TICKS = 100;
	private static final double BACKPACK_TARGET_RADIUS = 20.0D;
	private static final int BACKPACK_TARGET_WINDOW_TICKS = 160;
	private static final int BACKPACK_MAX_CHARGES = 3;
	private static final int BACKPACK_CHARGE_INTERVAL_TICKS = 40;
	private static final int AUTO_BACKPACK_MAX_CHARGES = 10;
	private static final int AUTO_BACKPACK_ATTACK_INTERVAL_TICKS = 20;
	private static final int AUTO_BACKPACK_CHARGE_INTERVAL_TICKS = 20;
	private static final int AUTO_BACKPACK_COOLDOWN_TICKS = 200;
	private static final double AUTO_BACKPACK_TARGET_RADIUS = 30.0D;
	private static final int SUMMON_ANTENNA_READY_TICKS = 20;
	private static final int SUMMON_ANTENNA_CAST_TICKS = 60;
	private static final int SUMMON_ANTENNA_COOLDOWN_TICKS = 1200;
	private static final int SUMMON_ANTENNA_ALIVE_COOLDOWN_TICKS = 300;
	private static final int SUMMON_ANTENNA_FORTRESS_COOLDOWN_TICKS = 400;
	private static final double SUMMON_ANTENNA_TARGET_RADIUS = 20.0D;
	private static final double SUMMON_ANTENNA_FALLBACK_RANGE = 8.0D;
	private static final int MISSILE_BOX_MAX_TARGETS = 9;
	private static final int MISSILE_BOX_MARK_INTERVAL_TICKS = 1;
	private static final int MISSILE_BOX_SHOT_INTERVAL_TICKS = 2;
	/** 导弹单枚独立冷却时长：0.5 秒（10 tick）。 */
	private static final int MISSILE_BOX_RECHARGE_TICKS = 10;
	/** 齐射结束后舱门闭合动画窗口（不阻止剩余已就绪导弹再次锁定）。 */
	private static final int MISSILE_BOX_POD_CLOSE_TICKS = 10;
	private static final double MISSILE_BOX_TARGET_RADIUS = 32.0D;
	private static final double MISSILE_BOX_TURN_RADIANS =
			Math.toRadians(12.0D);
	private static final double BACKPACK_TURRET_TURN_RADIANS =
			Math.toRadians(6.0D);
	private static final double MISSILE_BOX_COLD_INIT_SPEED = 0.40D;
	private static final double MISSILE_BOX_COLD_DRAG = 0.80D;
	private static final double MISSILE_BOX_COLD_GRAVITY = 0.015D;
	private static final int MISSILE_BOX_COLD_IGNITE_TICKS = 8;
	private static final double MISSILE_BOX_IGNITE_START_SPEED = 0.52D;
	private static final double MISSILE_BOX_IGNITED_SPEED = 1.65D;
	private static final int MISSILE_BOX_COLD_MAX_TICKS = 16;
	private static final int MISSILE_BOX_ASCENT_TICKS = 5;
	private static final int MISSILE_BOX_MAX_ASCENT_TICKS = 10;
	private static final double MISSILE_BOX_ASCENT_HEIGHT = 2.6D;
	private static final double MISSILE_BOX_ASCENT_HORIZONTAL = 0.45D;
	private static final int[] MISSILE_PORT_SEQUENCE = {0, 3, 1, 4, 2, 5};
	private static final int WAR_BANNER_SKILL_TICKS = 23;
	private static final int HUNTER_SPEAR_SKILL_TICKS = 23;
	private static final int MAX_HUNTER_TURRETS = 3;
	private static final int[] HUNTER_SPEAR_SOUND_TICKS = {0, 1, 3, 15, 18};
	private static final int WAR_BANNER_COOLDOWN_TICKS = 20 * 60;
	private static final int WAR_BANNER_KNOCKBACK_TICKS = 10;
	private static final double WAR_BANNER_KNOCKBACK_DISTANCE = 5.0D;
	private static final double WAR_BANNER_IMPACT_RADIUS = 8.0D;
	private static final int[] WAR_BANNER_SOUND_TICKS = {1, 3, 17, 18};
	private static final String[] WAR_BANNER_SOUND_KEYS = {
			"skill_spark", "double_axe_swing01",
			"smash_air2", "double_axe_swing01"
	};
	private static final Map<UUID, BackpackCharge> BACKPACK_STATES = new HashMap<>();
	private static final Map<UUID, Long> BACKPACK_PROJECTILES = new HashMap<>();
	private static final Map<UUID, MissileTracker> MISSILE_TRACKERS = new HashMap<>();
	private static final Map<UUID, PortableProjectileTracker>
			PORTABLE_PROJECTILE_TRACKERS = new HashMap<>();
	private static final Map<UUID, UUID> WAR_BANNERS = new HashMap<>();
	private static final Map<UUID, Integer> WAR_BANNER_DAMAGE_COUNTS =
			new HashMap<>();
	private static final Map<UUID, WarBannerLight> WAR_BANNER_LIGHTS =
			new HashMap<>();
	private static final Map<UUID, BannerKnockback> WAR_BANNER_KNOCKBACKS =
			new HashMap<>();
	private static final Map<UUID, WarBannerAnchor> WAR_BANNER_ANCHORS =
			new HashMap<>();
	private static final Map<UUID, HunterSpearAnchor> HUNTER_SPEAR_ANCHORS =
			new HashMap<>();
	private static final Map<UUID, Set<UUID>> HUNTER_TURRETS =
			new HashMap<>();
	private static final Identifier WAR_BANNER_CAST_SLOW =
			TkGun.id("war_banner_cast_slow");
	private static final Identifier WAR_BANNER_CAST_NO_JUMP =
			TkGun.id("war_banner_cast_no_jump");
	private static final Identifier HUNTER_SPEAR_DEPLOY_SLOW =
			TkGun.id("hunter_spear_deploy_slow");
	private static final Identifier KINETIC_SWORD_EX_GRAVITY =
			TkGun.id("kinetic_sword_ex_gravity");
	private static final int BACKPACK_PROJECTILE_TRACK_TICKS = 1200;

	private record WarBannerLight(ServerWorld world, BlockPos pos,
			BlockState previous, BlockState placed) {
	}

	private record WarBannerAnchor(double x, double y, double z,
			float cameraYaw, long updatedAt) {
	}

	private record BannerTotemCandidate(ServerPlayerEntity owner,
			double ownerDistanceSquared) {
	}

	private record HunterSpearAnchor(double x, double y, double z,
			float yaw, long updatedAt) {
	}

	private static final class BannerKnockback {
		final UUID targetUuid;
		final Vec3d direction;
		int remainingTicks;

		private BannerKnockback(UUID targetUuid, Vec3d direction,
				int remainingTicks) {
			this.targetUuid = targetUuid;
			this.direction = direction;
			this.remainingTicks = remainingTicks;
		}
	}

	private static final class BackpackCharge {
		int charges;
		long nextChargeAt;
		int targetEntityId = -1;
		UUID targetUuid;
		long targetUntil;
		long cooldownUntil;
		long lastSyncAt = -1L;
		com.tk.gun.item.BackpackUpgradeData.LauncherType launcherType =
				com.tk.gun.item.BackpackUpgradeData.LauncherType.NONE;
		boolean autoActive;
		boolean autoHoldAim;
		long nextAutoAttackAt;
		int autoShotsOnTarget;
		double frontOffsetX;
		double frontOffsetY;
		double frontOffsetZ;
		float frontOffsetYaw;
		double aimCameraX;
		double aimCameraY;
		double aimCameraZ;
		double aimYaw;
		double aimPitch;
		double aimHalfHorizontalTan = 1.0D;
		double aimHalfVerticalTan = 0.75D;
		long aimUpdatedAt = -1L;
		int attackMarkEntityId = -1;
		UUID attackMarkUuid;
		long attackMarkUntil;
		long lastAutoFireAt;
		boolean hasAutoSpawnOffset;
		long autoSpawnOffsetUpdatedAt = -1L;
		long summonReadyUntil;
		long summonCastUntil;
		long summonPreviewGraceUntil;
		long summonMarkHoldUntil;
		long heraldGolemCooldownUntil;
		long heraldFortressCooldownUntil;
		String heraldPendingSummonId = "";
		net.minecraft.registry.RegistryKey<net.minecraft.world.World> summonDimension;
		double summonX;
		double summonY;
		double summonZ;
		long jumpStartedAt;
		long jumpReadyUntil;
		long jumpCloseUntil;
		int jumpEnergyPixels = TkGun.JUMP_BACKPACK_ENERGY_MAX_PIXELS;
		boolean jumpEnergyLocked;
		long nextJumpEnergyUseAt;
		long nextJumpEnergyRecoveryAt;
		double jumpEnergyDrainDebt;
		boolean specialThrustActive;
		long specialThrustUntil;
		double jumpOriginY;
		double jumpStartX;
		double jumpStartZ;
		double jumpMaxY;
		int jumpThrustTicksUsed;
		long jumpLastGroundAt;
		boolean jumpReadyChecked;
		boolean jumpAirborne;
		boolean jumpKeyHeld;
		double jumpMoveX;
		double jumpMoveZ;
		boolean jumpHovering;
		boolean jumpSneakCancelled;
		boolean jumpThrustSoundPlayed;
		long lastJumpThrustSoundAt;
		long lastJumpThrustOverSoundAt;
		boolean missileBoxInstalled;
		boolean missileAiming;
		boolean missileFiring;
		long missileNextMarkAt;
		long missileCooldownUntil;
		long missileNextRechargeAt;
		long missileNextShotAt;
		int missileShotIndex;
		final java.util.List<UUID> missileTargets = new java.util.ArrayList<>();
		final java.util.List<UUID> missileMarkedTargets =
				new java.util.ArrayList<>();
		final double[] missilePorts = new double[18];
		double missilePortsOriginX;
		double missilePortsOriginY;
		double missilePortsOriginZ;
		double missileHalfHorizontalTan;
		double missileHalfVerticalTan;
	}

	private static final class MissileTracker
			implements ProjectileLifecycle.Tracker {
		final ServerWorld world;
		final UUID projectileUuid;
		int targetEntityId;
		final UUID ownerUuid;
		final long expiresAt;
		final Vec3d coldOrigin;
		final Vec3d coldDirection;
		Vec3d coldVelocity;
		final int sequence;
		final long launchedAt;
		boolean tracking;
		long ignitedAt = -1L;
		double ignitionY;
		boolean descending;

		private MissileTracker(ServerWorld world, UUID projectileUuid,
							   int targetEntityId, UUID ownerUuid, long expiresAt,
							   Vec3d coldOrigin, Vec3d coldDirection,
							   Vec3d coldVelocity, int sequence,
							   long launchedAt) {
			this.world = world;
			this.projectileUuid = projectileUuid;
			this.targetEntityId = targetEntityId;
			this.ownerUuid = ownerUuid;
			this.expiresAt = expiresAt;
			this.coldOrigin = coldOrigin;
			this.coldDirection = coldDirection;
			this.coldVelocity = coldVelocity;
			this.sequence = sequence;
			this.launchedAt = launchedAt;
		}

		@Override
		public ServerWorld world() {
			return world;
		}

		@Override
		public UUID projectileUuid() {
			return projectileUuid;
		}

		@Override
		public long expiresAt() {
			return expiresAt;
		}
	}

	private static final class PortableProjectileTracker
			implements ProjectileLifecycle.Tracker {
		final ServerWorld world;
		final UUID projectileUuid;
		final int targetEntityId;
		final long expiresAt;

		private PortableProjectileTracker(ServerWorld world,
				UUID projectileUuid, int targetEntityId, long expiresAt) {
			this.world = world;
			this.projectileUuid = projectileUuid;
			this.targetEntityId = targetEntityId;
			this.expiresAt = expiresAt;
		}

		@Override
		public ServerWorld world() {
			return world;
		}

		@Override
		public UUID projectileUuid() {
			return projectileUuid;
		}

		@Override
		public long expiresAt() {
			return expiresAt;
		}
	}

	/** 每玩家运行时状态 */
	public static final class PState {
		public float heat;
		public long overheatUntil;   // 世界 tick
		public long boltAt;          // 该 tick 播拉栓音
		public long lastFireTick = -1;
		public long stateUntil;
		public long stateStarted;
		public TkGun.State state = TkGun.State.IDLE;
		/** The current airborne session must not trigger idle/landing roll. */
		public boolean airborneDisqualified;
		/** Authoritative normal-airborne animation override (fall distance greater than one block). */
		public boolean airborneIdle;
		/** The landing has met the vanilla raw fall-damage condition. */
		public boolean landingRollArmed;
		/** War Banner deployment animation and sound synchronization. */
		public long battleBannerCastStarted;
		public long battleBannerCastUntil;
		/** Whether this cast uses the movement-locking gun-held variant. */
		public boolean battleBannerGunHeld;
		/** Player body yaw captured when deployment starts, independent of the camera. */
		public float battleBannerCastYaw;
		public int battleBannerSoundMask;
		public String lastKeyframeSound;
		public long lastKeyframeSoundTick = Long.MIN_VALUE;
		/** Hunter spear turret deployment synchronization. */
		public long hunterSpearDeployStarted;
		public long hunterSpearDeployUntil;
		public float hunterSpearDeployYaw;
		public int hunterSpearSoundMask;
		/** Silent Storm skill launch bookkeeping. */
		public long skillJumpStartedAt;
		public boolean skillJumpAirborne;
		public boolean skillJumpFalling;
		public boolean skillJumpResumeSprint;
		public boolean basicCombatJumpHeld;
		/** Raw spacebar state for melee hold-to-bunnyhop and jump buffering. */
		public boolean basicCombatJumpKeyHeld;
		/** Last grounded tick outside SKILL_JUMP for 2-tick coyote time. */
		public long basicCombatLastGroundedAt;
		/** Buffered jump press deadline (4 ticks before landing). */
		public long basicCombatJumpBufferUntil;
		public boolean skillJumpHovering;
		public boolean skillJumpHoverConsumed;
		public boolean skillJumpThrusterFlight;
		public long skillJumpThrusterStartedAt;
		public double skillJumpOriginX;
		public double skillJumpOriginZ;
		public double skillJumpOriginY;
		public double skillJumpPeakY;
		public boolean basicCombatFallAttackQueued;
		public boolean basicCombatFallAttackActive;
		public boolean basicCombatFallAttackRunJump;
		public boolean basicCombatFallAttackHeld;
		public boolean basicCombatFallAttackThrusting;
		public boolean basicCombatFallAttackThrustLocked;
		public boolean basicCombatFallAttackPlungeKicked;
		public double basicCombatFallAttackOriginX;
		public double basicCombatFallAttackOriginZ;
		public double basicCombatFallAttackPeakY;
		public double basicCombatFallAttackPathDist;
		public double basicCombatFallAttackLastX;
		public double basicCombatFallAttackLastZ;
		public long skillJumpHoverUntil;
		/** Silent Storm coyote time and pre-landing jump buffer. */
		public long silentStormLastGroundedAt;
		public long silentStormJumpBufferUntil;
		/** One queued Space input consumed at the jump apex / during hover. */
		public boolean skillFallAttackQueued;
		public boolean skillFallDiveStarted;
		public boolean skillFallImpactDone;
		public boolean skillFallHeatEffectStarted;
		public boolean skillFallExtendedDetection;
		public boolean skillFallTailPose;
		public long skillFallSlowUntil;
		public double skillFallStartY;
		public int skillFallDiveTicks;
		public Vec3d skillFallAimGround;
		/** Ground-impact forward inertia slide after Silent Storm fall_attack touchdown. */
		public boolean skillFallSliding;
		public long skillFallSlideStartedAt;
		public double skillFallSlideDirX;
		public double skillFallSlideDirZ;
		public double skillFallSlideInitialSpeed;
		/** Entities already shoulder-bumped during the current landing slide. */
		public final java.util.Set<UUID> skillFallSlidePushed = new java.util.HashSet<>();
		/** Held/pre-input Dodge key captured during FALL_ATTACK to cancel touchdown slide at 0.25 s (tick 5). */
		public boolean fallAttackDodgeQueued;
		public double fallAttackDodgeDirX;
		public double fallAttackDodgeDirZ;
		public boolean fallAttackDodgeBackward;
		/** Pre-input Z during FALL_ATTACK to immediately quick-deploy once the slide settles. */
		public boolean fallAttackQuickFocusQueued;
		/** Fast-deploy focus window granted after landing a Silent Storm fall attack. */
		public long fallAttackQuickFocusUntil;
		/**
		 * **翻滚后的快速蹲射宽限窗**（截止 tick）。
		 *
		 * <p>这是玩法意图，不是动画状态：翻滚刚结束的那一两拍里，服务端可能已经把
		 * {@link TkGun.State#ROLL} 收成 IDLE，随后才处理到 Z 包。若只看
		 * `state == ROLL`，这次快速蹲射就会被当成普通举枪甚至直接丢掉。
		 * 因此在每次翻滚开始时开一个短窗，窗口内按 Z 仍进入
		 * {@link TkGun.State#AIM_ROLL}（播 `rolling_fast_ready`）。宽限长度
		 * 基于资源 `roll` 换算出的 {@link CombatRollHook#ROLL_DURATION}。
		 */
		public long rollFocusUntil;
		/** 翻滚期间已经预输入 Z，等 {@link #rollFocusAt} 到点再执行快速蹲射。 */
		public boolean rollFocusRequested;
		/** 本次翻滚允许快速蹲射的绝对 tick（翻滚开始 + 0.38s 对应的 tick）。 */
		public long rollFocusAt;
		/** The current roll was accepted while the player was already in focus. */
		public boolean rollStartedFromFocus;
		/** Quick focus may consume the current roll only when it began in focus. */
		public boolean rollQuickFocusEligible;
		/** GunRollPayload 已结算闪避，短暂等待 Combat Roll 的物理翻滚事件。 */
		public boolean rollFallbackPending;
		public long rollFallbackAt;
		/** A focus-state roll was accepted by the key packet before the Combat Roll event arrived. */
		public boolean rollInputAccepted;
		/** 快速专注刚进入时吸收同一按 Z 产生的迟到重复包。 */
		public long quickFocusGuardUntil;
		/** 已经收到组合专注意图，但 ROLL 状态还没开始：等 broadcastRoll 再转成 rollFocusRequested。 */
		public boolean dodgeFocusQueued;
		public long dodgeFocusQueuedAt;
		/** 最近一次由滑铲进入 fast ready 的 tick，用于屏蔽同一个 Z 输入的重复包。 */
		public long lastSlideFastFocusAt;
		/** Sticky movement intent observed at any point during the active roll. */
		public boolean rollMoveIntent;
		/** Last resolved horizontal roll direction (used by full AIM_ROLL controlled glide). */
		public double lastRollDirX;
		public double lastRollDirZ;
		/** Controlled smooth-stop roll glide across the flip+touchdown phase of full AIM_ROLL. */
		public boolean aimRollGlideActive;
		public double aimRollGlideDirX;
		public double aimRollGlideDirZ;
		public double aimRollGlideFromX;
		public double aimRollGlideFromZ;
		public double aimRollGlideTargetDistance;
		/** Decaying forward drift carried through the sliding_fast_ready transition. */
		public long slideFastFocusStart;
		public long slideFastFocusUntil;
		public double slideFastFocusDirX;
		public double slideFastFocusDirZ;
		public double slideFastFocusStartSpeed;
		public int slideFastFocusFadeTicks;
		public double slideFastFocusTraveled;
		public double slideFastFocusLastX;
		public double slideFastFocusLastZ;
		public long slideUntil;
		public double slideCurrentSpeed;
		/**
		 * 翻滚 / 滑铲结束后继续屏蔽**右键瞄准输入**的截止 tick。
		 *
		 * <p>只影响右键举枪：不会复用 `dodgeBlockUntil`（那一条是 Alt 闪避冷却），
		 * 也不会阻止 Z 技能进入专注。行动状态本身由 {@link #aimInputLocked} 一并覆盖。
		 */
		public long aimLockUntil;
		/** 这段时间内右键 = 快速部署（滑铲/收势后短时间内有效） */
		public long fastAimUntil;
		/** Hip-fire raise/return transition timestamps. */
		public boolean hipAimUsingLast;
		public long hipAimReadyAt;
		public long hipAimLowerStartedAt;
		public long hipAimLowerUntil;
		/** 专注模式标记。按 Z 切换；开火后用于恢复架枪姿势，退出时播放 Focus_over。 */
		public boolean deployed;
		/** 滑铲方向（起铲时定下来） */
		public double slideDirX;
		public double slideDirZ;
		public boolean slideMeasuring;
		public double slideFromX;
		public double slideFromZ;
		public double slideDistanceMultiplier = 1.0D;
		public int slideDurationTicks = TkGun.SLIDE_TICKS;
		public int slideElapsedTicks;
		public long slideLastProcessedTick = -1L;
		public long shootStartTick;
		public boolean probeShot;
		/** 等待播放和出膛的射击队列；每项记录对应的弹匣发次与弹药。 */
		public final java.util.ArrayDeque<Pending> shotQueue = new java.util.ArrayDeque<>();
		public boolean shotAnimating;
		public long shotReleaseAt;
		public long shotCycleAt;
		public int shotSeq;
		/** 上一 tick 的水平位置快照。 */
		public double lastX = Double.NaN;
		public double lastZ;
		/** 连射计数与窗口截止；用于状态诊断，不决定过热时机。 */
		public int combo;
		public long comboWindowUntil;
		/** 腰射弹匣已经打出去的子弹数；容量固定为 6 发。 */
		public int mag;
		/** 当前蹲射会话已经发射的数量；与腰射弹匣完全分离。 */
		public int focusShots;
		/** 当前/最近这一发是弹夹里第几发（1..10）：广播给客户端挑动画。 */
		public int shotIndex = 1;
		/** 最近一次扣扳机的 tick，用于射击节流和诊断。 */
		public long lastShotAt;
		/**
		 * **专注里的"越打越快/越打越疼"计数**（2026-10-15 用户："进入架枪状态之后连续射击，
		 * 射速会越来越快、伤害也会越来越高，然后就会过热"）。
		 *
		 * <p>连着打（间隔 ≤ {@link TkGun#COMBO_WINDOW}）就 +1；射出后每发按它算射速/伤害：
		 * 射速 = {@code SHOT_CYCLE_TICKS - ramp}（下限 {@link TkGun#FOCUS_CYCLE_MIN}），
		 * 伤害 = {@link TkGun#FOCUS_DAMAGE_START} + (ramp-1) × {@link TkGun#FOCUS_DAMAGE_STEP}
		 * （封顶 {@link TkGun#FOCUS_DAMAGE_MAX}）。专注弹匣最后一发触发过热。
		 * **腰射不参与**（腰射不涨热、不过热）。
		 */
		public int focusRamp;
		public long focusWindowUntil;
		/** 下一发隔几 tick（专注里随 {@link #focusRamp} 变快）。 */
		public int shotCycle = TkGun.SHOT_CYCLE_TICKS;
		/** 装填窗口的截止 tick（这一段时间里不能开火，HUD 显示"装填"）。 */
		public long reloadUntil;
		/** 换弹第二声（弹夹到位）的 tick —— v4 素材 `换弹2.ogg`，动画里埋在 0.833s 处。 */
		public long reloadClickAt;
		// —— 闪避/冲刺（`GunStateMachine` 用；规则表也在那边）——
		/** 上次闪避（翻滚/滑铲）开始的 tick：判"连锁闪避"。 */
		public long lastDodgeAt;
		/** 连锁闪避之后闪避键失效的截止 tick。 */
		public long dodgeLockUntil;
		/** 加速冲刺的截止 tick（每次闪避给 3 秒）。 */
		public long dashUntil;
		/** Speed-only tail after a completed slide; never controls dodge inputs or aim locks. */
		public long speedBoostUntil;
		/** Kinetic Sword acceleration persists while moving and ends on attack/standstill. */
		public boolean kineticSwordDodgeBoost;
		/** Weapon that owned the condition-driven melee dodge boost. */
		public String conditionDodgeWeapon = "";
		/** Stationary time before a hammer's gallop reward expires. */
		public long meleeDodgeIdleSince;
		/** Sprint leap selects the authored GS_run_jump/GS_run_fall pair. */
		public boolean kineticSwordRunJump;
		public boolean kineticSwordMoveInput;
		public boolean kineticSwordBackwardInput;
		public boolean kineticSwordForwardInput;
		public boolean basicCombatFirstPerson;
		/** Last dash-active value sent to clients; used to broadcast the expiry. */
		public boolean dashSyncActive;
		/** Server-side mirror of heavy-cannon sprint-stop inertia (for Veritas roll_SP-Load timing & remote dust). */
		public boolean heavySprintLastActive;
		public double heavySprintLastDirX;
		public double heavySprintLastDirZ;
		public double heavySprintLastSpeed;
		public long heavySprintBrakeUntil;
		public int heavySprintBrakeElapsed;
		public double heavySprintBrakeDirX;
		public double heavySprintBrakeDirZ;
		/** Native fallback roll cooldown used only without Combat Roll. */
		public long fallbackRollReadyAt;
		/** Full-suit, non-gun dodge cooldown; starts after the acceleration reward. */
		public boolean armorDodgeBoostActive;
		public long armorDodgeCooldownUntil;
		public long lastArmorDodgeAt;
		public String armorDodgeDimension = "";
		/** Client-provided horizontal roll direction captured on the Alt press frame. */
		public double rollRequestX;
		public double rollRequestZ;
		/** Raw back-key intent captured on the dodge press frame. */
		public boolean rollRequestBackward;
		// —— 客户端量出来的枪口/朝向（GunFirePayload 带过来，出伤帧用；用完即清） ——
		public double fireMx;
		public double fireMy;
		public double fireMz;
		public double fireDx;
		public double fireDy;
		public double fireDz;
		public boolean fireMuzzleOk;
		/** 上一 tick 是否持枪：重新持枪时广播一次权威弹匣状态。 */
		public boolean heldGunLastTick;
		/** Whether the heavy-cannon equip settle cue (0.208 s) has already played. */
		public boolean equipSoundPlayed;
		// —— 动画音效关键帧（GunSoundPayload 报过来、服务端广播给附近所有人）的每 tick 额度桶 ——
		public long soundTick;
		public int soundCount;
		/** Server-authored deploy cue tick (0 = none). */
		public long aimSoundAt;
		/** Added reload cue at 0.17s (0 = none). */
		public long reloadAuxSoundAt;
		/**
		 * **翻滚 / 滑铲交替循环**里上一次是哪个：0 = 都没做过、1 = 刚翻滚、2 = 刚滑铲
		 * （用户 2026-10-17："翻滚后下一次翻滚再按 Alt 设为滑铲，翻滚与滑铲循环进行"）。
		 */
		public int lastDodgeKind;
		/** 循环一次（翻滚 + 滑铲）之后**两个都不许用**的截止 tick（1 秒）。 */
		public long dodgeBlockUntil;
		/** Ammo type loaded by the last hip-fire reload. */
		public boolean magExplosive;
		public String magAmmo = "";
		/** 腰射弹夹里那一发的模板（保留附魔；三叉戟式弹药发射时用）。 */
		public ItemStack magAmmoStack = ItemStack.EMPTY;
		/** 已写回枪械 NBT 的弹匣状态，避免每 tick 重复写入。 */
		public int lastSavedMag = -1;
		public String lastSavedAmmo = null;
		/** 最近一次手持的枪械栈，切走后仍可把未开火/弹匣状态写回。 */
		public ItemStack lastHeldGun = ItemStack.EMPTY;
		/** 当前手持枪械的弹匣是否已经从未 NBT 载入（防止默认 0/空覆盖存档）。 */
		public boolean magLoaded;
		/** Current Veritas close-combat step (1..4). */
		public int meleeCombo;
		public boolean meleeHitDone;
		public boolean meleeQueued;
		public boolean meleeInputHeld;
		public long meleeInputPressedAt;
		/** Server tick when Veritas Space was pressed in IDLE (distinguishes tap ATK_1 vs hold ATK_EX-ready). */
		public long veritasStandingPressAt;
		/** Fortress Destroyer Gun mortar mode state. */
		public boolean heavyGunActive;
		public boolean mortarShotFired;
		public Vec3d mortarPendingOrigin;
		public Vec3d mortarPendingVelocity;
		public Vec3d mortarPendingTarget;
		public String mortarPendingAmmoId = "";
		public ItemStack mortarPendingAmmoStack = ItemStack.EMPTY;
		public int mortarSoundMask;
		public boolean meleeAtk3MainEnded;
		/** Sub-0.5s EX charge release: ATK_3 carries a 4-block forward lunge with swept hit. */
		public boolean meleeAtk3Lunge;
		public boolean meleeAtk4Empowered;
		public boolean meleeHoldOver;
		public int meleeHoldOverHits;
		public final Set<String> meleePlayedSoundCues = new HashSet<>();
		public double meleeHoldOverDirX;
		public double meleeHoldOverDirZ;
		public boolean meleeDashAttack;
		public boolean meleeReturning;
		/** Stage 1 of two-stage Veritas recovery (*_SP-Load) before SP-Load_to_idle. */
		public boolean meleeSpLoadPhase;
		/** Space key held state for Veritas SP muzzle-blast chaining. */
		public boolean veritasSpJumpHeld;
		/** Queued Space pre-input during *_SP-Load or ATK_SP/ATK_SP2. */
		public boolean veritasSpQueued;
		/** Number of SP shots fired in the current Veritas SP sequence (max 3). */
		public int veritasSpShotsFired;
		/** Active 1-block backward recoil slide driven by each SP shot. */
		public boolean veritasSpRecoilActive;
		public long veritasSpRecoilStartedAt;
		public double veritasSpRecoilFromX;
		public double veritasSpRecoilFromZ;
		public double veritasSpRecoilDirX;
		public double veritasSpRecoilDirZ;
		/** Active 1-block forward lunge from hit frame to tail on standard Veritas melee steps. */
		public boolean veritasMeleeLungeActive;
		/** True once the current melee swing has landed damage on at least one target. */
		public boolean meleeLungeHitLanded;
		public long veritasMeleeLungeStartedAt;
		public int veritasMeleeLungeTicks;
		public double veritasMeleeLungeFromX;
		public double veritasMeleeLungeFromZ;
		public double veritasMeleeLungeDirX;
		public double veritasMeleeLungeDirZ;
		/** Authoritative yaw anchor for the shared 6 degrees/tick melee limit. */
		public float meleeTurnYaw;
		/** This recovery follows a dash attack (plays ATK_run_to_idle). */
		public boolean meleeDashReturn;
		/** Dash recovery should hand off to run instead of the idle upper pose. */
		public boolean meleeReturnToRun;
		public boolean meleeDashResumeSprint;
		public double meleeDashDirX;
		public double meleeDashDirZ;
		public float meleeDashAimYaw;
		public double meleeDashFromX;
		public double meleeDashFromZ;
		/** Actual forward speed captured when the dash transitions to hard-stop. */
		public double meleeDashStunSpeed;
		/** Last sampled player position used for the hard-stop swept hitbox. */
		public double meleeDashStunFromX;
		public double meleeDashStunFromZ;
		/** One hard-stop collision per entity, even when the swept box contains it for several ticks. */
		public final Set<UUID> meleeDashStunHits = new HashSet<>();
		/** Veritas roll <-> ATK_run loop pre-input buffers and coyote ground tick. */
		public boolean veritasRollDashQueued;
		/** Current ROLL entered from ATK_run loop at ~0.21 s (plays roll_loop, 9 ticks). */
		public boolean veritasRollLoop;
		/** Active roll-originated acceleration window eligible for roll_SP-Load on stop/expiry. */
		public boolean veritasRollDashActive;
		/** Consecutive standstill ticks during Veritas roll acceleration. */
		public int veritasRollDashStillTicks;
		public boolean veritasDashDodgeQueued;
		public double veritasDashDodgeDirX;
		public double veritasDashDodgeDirZ;
		public boolean veritasDashDodgeBackward;
		public long veritasLastGroundedAt;
		/** Kinetic Sword authored attack state separate from Veritas close combat. */
		public boolean kineticSwordAttack;
		public boolean kineticSwordReturn;
		public boolean kineticSwordQueued;
		public boolean kineticSwordDraft;
		public boolean kineticSwordAccelerationAttack;
		/** Active authored special chain start step (2, 3, or 4; 0 = normal). */
		public int kineticSwordSpecial;
		/** Right-click branch waiting for the authored fast-entry tick. */
		public int kineticSwordSpecialQueued;
		public double kineticSwordSpecialEffectX;
		public double kineticSwordSpecialEffectY;
		public double kineticSwordSpecialEffectZ;
		public double kineticSwordAccelerationInitialSpeed;
		/** GS_run_ATK momentum carried through recovery or ATK_2-5. */
		public boolean kineticSwordRunAttackInertiaActive;
		public double kineticSwordRunAttackInertiaSpeed;
		public boolean kineticSwordExLanded;
		public boolean kineticSwordExLaunched;
		public boolean kineticSwordExApexReached;
		public boolean kineticSwordExHitDealt;
		/** True when GS_ATK_6_EX is chained from GS_run_ATK (base jump arc only, no hit ascent boost or EX2/EX3). */
		public boolean kineticSwordExNoAscentBoost;
		public boolean kineticSwordEx3ImpactDone;
		public double kineticSwordExAnchorX;
		public double kineticSwordExAnchorY;
		public double kineticSwordExAnchorZ;
		public final List<KineticSwordExPull> kineticSwordExPulls =
				new ArrayList<>();
		/** Buffered Kinetic Sword left click while a dodge transition still owns the state. */
		public long kineticSwordSprintAttackQueuedUntil;
		public int kineticSwordHitIndex;
		public double kineticSwordMoveDirX;
		public double kineticSwordMoveDirZ;
		public double kineticSwordMoveDistance;
		public int kineticSwordMoveStartTick;
		public int kineticSwordMoveEndTick;
		public double kineticSwordMoveLastX;
		public double kineticSwordMoveLastZ;
		public double kineticSwordMoveTraveled;
		/** Thunder Hammer owns a standalone four-step basic attack state. */
		public boolean thunderHammerAttack;
		public boolean thunderHammerReturn;
		public boolean thunderHammerQueued;
		public boolean thunderHammerExHeld;
		public boolean thunderHammerExQueued;
		public boolean thunderHammerExHolding;
		public boolean thunderHammerExAttack;
		public boolean thunderHammerExReturning;
		public boolean thunderHammerExImpactStarted;
		public boolean thunderHammerExPendingSlamFeedback;
		public float thunderHammerExPendingSlamScale;
		public boolean thunderHammerExFullChargeRelease;
		public boolean thunderHammerExAimValid;
		public float thunderHammerExAimYaw;
		public int thunderHammerExStage;
		public boolean thunderHammerFallAttackNoStrongKnockback;
		public float thunderHammerFallAttackDamage;
		public float thunderHammerFallAttackSlamScale = 1.15F;
		public int thunderHammerHitIndex;
		/** Universal lockstep hitstop ticks pausing server melee timers alongside client 0x freeze. */
		public int meleeHitstopTicks;
		/** Per-slash deduplication bitmask preventing multi-target/multi-tick hitstop stacking within the same hit slot. */
		public int meleeHitstopClaimedMask;
		public double thunderHammerMoveDirX;
		public double thunderHammerMoveDirZ;
		public double thunderHammerMoveDistance;
		public double thunderHammerMoveLastX;
		public double thunderHammerMoveLastZ;
		public double thunderHammerMoveTraveled;
		public double thunderHammerCarryVx;
		public double thunderHammerCarryVz;
		public final Set<UUID> thunderHammerExSweepHits =
				new HashSet<>();
		public final List<ThunderHammerLaunch> thunderHammerExLaunches =
				new ArrayList<>();
		public long lastMeleeAt;
		public boolean betterCombatAttackDisabled;
		/** Last gun family; switching to a different registered definition resets focus-only state. */
		public Identifier gunDefinitionId;
	}

	private static final class EntityGravityLock {
		final boolean originalNoGravity;
		final Set<Object> holders = java.util.Collections.newSetFromMap(
				new java.util.IdentityHashMap<>());

		EntityGravityLock(boolean originalNoGravity) {
			this.originalNoGravity = originalNoGravity;
		}
	}

	private static final Map<UUID, EntityGravityLock> TARGET_GRAVITY_LOCKS =
			new HashMap<>();

	private static void acquireTargetGravityLock(Entity target, Object holder) {
		if (target == null || holder == null) {
			return;
		}
		EntityGravityLock lock = TARGET_GRAVITY_LOCKS.computeIfAbsent(
				target.getUuid(),
				id -> new EntityGravityLock(target.hasNoGravity()));
		lock.holders.add(holder);
		target.setNoGravity(true);
	}

	private static void releaseTargetGravityLock(Entity target, Object holder) {
		if (target == null || holder == null) {
			return;
		}
		EntityGravityLock lock = TARGET_GRAVITY_LOCKS.get(target.getUuid());
		if (lock == null) {
			return;
		}
		lock.holders.remove(holder);
		if (lock.holders.isEmpty()) {
			TARGET_GRAVITY_LOCKS.remove(target.getUuid());
			if (!target.isRemoved()) {
				target.setNoGravity(lock.originalNoGravity);
			}
		}
	}

	private static final class ThunderHammerLaunch {
		private final LivingEntity entity;
		private final UUID entityId;
		private final int stage;
		private final float mainDamage;
		private final Vec3d start;
		private final Vec3d end;
		private final boolean previousNoGravity;
		private int elapsed;

		private ThunderHammerLaunch(LivingEntity entity, int stage,
				float mainDamage, Vec3d start, Vec3d end,
				boolean previousNoGravity) {
			this.entity = entity;
			this.entityId = entity.getUuid();
			this.stage = stage;
			this.mainDamage = mainDamage;
			this.start = start;
			this.end = end;
			this.previousNoGravity = previousNoGravity;
		}
	}

	private static final class KineticSwordExPull {
		private final Entity entity;
		private final UUID entityId;
		private final double targetAngle;
		private final double targetRadius;
		private final boolean previousNoGravity;
		private int elapsed;

		private KineticSwordExPull(Entity entity, double targetAngle,
				double targetRadius,
				boolean previousNoGravity) {
			this.entity = entity;
			this.entityId = entity.getUuid();
			this.targetAngle = targetAngle;
			this.targetRadius = targetRadius;
			this.previousNoGravity = previousNoGravity;
		}
	}

	/**
	 * 连发队列中的一发子弹（{@code shotIndex} = 当前弹匣中的第几发）。
	 */
	public static final class Pending {
		public final int shotIndex;
		public final String ammo;
		public final ItemStack ammoStack;
		public final boolean focus;

		private Pending(int shotIndex, String ammo, ItemStack ammoStack, boolean focus) {
			this.shotIndex = shotIndex;
			this.ammo = ammo == null ? "" : ammo;
			this.ammoStack = ammoStack == null ? ItemStack.EMPTY : ammoStack;
			this.focus = focus;
		}

		public static Pending shot(int shotIndex, String ammo) {
			return new Pending(shotIndex, ammo, ItemStack.EMPTY, false);
		}

		public static Pending shot(int shotIndex, String ammo, ItemStack ammoStack) {
			return new Pending(shotIndex, ammo, ammoStack, false);
		}

		public static Pending shot(int shotIndex, String ammo, ItemStack ammoStack, boolean focus) {
			return new Pending(shotIndex, ammo, ammoStack, focus);
		}
	}

	private static final Map<UUID, PState> STATES = new HashMap<>();

	public static PState state(ServerPlayerEntity player) {
		return STATES.computeIfAbsent(player.getUuid(), k -> new PState());
	}

	/**
	 * GH-EX charge grants a true 50% incoming-damage cut. The hold flag is
	 * cleared before any released stage starts.
	 */
	public static float applyThunderHammerExChargeDamageReduction(
			ServerPlayerEntity player, float amount) {
		if (amount <= 0.0F || !Float.isFinite(amount)
				|| !TkGun.isThunderHammer(player)) {
			return amount;
		}
		PState st = state(player);
		if (st.state != TkGun.State.MELEE
				|| !st.thunderHammerExHolding || st.thunderHammerExAttack
				|| st.thunderHammerExReturning) {
			return amount;
		}
		return amount * 0.5F;
	}

	/** True only for the authored 2-5, 3-5 and 4-5 sword derivations. */
	public static boolean isKineticSwordProjectileDeflectionActive(
			ServerPlayerEntity player) {
		if (!player.isAlive() || !TkGun.isKineticSword(player)) {
			return false;
		}
		PState st = state(player);
		return st.state == TkGun.State.MELEE && st.kineticSwordAttack
				&& !st.kineticSwordReturn
				&& st.kineticSwordSpecial > 0
				&& st.kineticSwordSpecial < TkGun.KINETIC_SWORD_SPECIAL_EX;
	}

	/**
	 * Server-side collision guard used by the projectile mixin. The scanner
	 * supplies the visible deflection; this closes the high-speed one-tick gap.
	 */
	public static boolean shouldProjectileIgnoreSwordSpecialPlayer(
			ServerPlayerEntity player, ProjectileEntity projectile) {
		return projectile.getOwner() != player
				&& isKineticSwordProjectileDeflectionActive(player);
	}

	/**
	 * 右键瞄准输入现在是否被权威锁定。
	 *
	 * <p>覆盖范围：整段翻滚 / 翻滚过渡 / 滑铲 / 滑铲收势，以及它们结束后
	 * {@link #AIM_LOCK_AFTER_DODGE_TICKS} tick。锁定期间 {@code BowgunItem#use} 直接失败，
	 * 服务端也会主动停止已经开始的“使用物品”，因此不会再进入举枪减速、镜头缩放或准星状态。
	 */
	public static boolean aimInputLocked(ServerPlayerEntity player) {
		PState st = state(player);
		long now = player.getWorld().getTime();
		return GunStateMachine.blocksAimInput(st.state)
				|| isEquipWindupLocked(st, now)
				|| now < st.aimLockUntil || now < st.dashUntil
				|| now < st.overheatUntil;
	}

	private static boolean isEquipWindupLocked(PState st, long now) {
		return st != null && st.state == TkGun.State.EQUIP
				&& now - st.stateStarted < TkGun.EQUIP_FIRE_LOCK_TICKS;
	}

	private static void startEquip(MinecraftServer server,
			ServerPlayerEntity player, PState st, long now) {
		if (server == null || player == null || !player.isAlive()
				|| !TkGun.isHeavyCannon(
						com.tk.gun.item.GunAmmoData.heldGun(player))
				|| com.tk.gun.block.ArmorDressingStationService.isMounted(player)
				|| SoulAnchorSkillService.isActive(player)
				|| now < st.battleBannerCastUntil
				|| now < st.hunterSpearDeployUntil) {
			return;
		}
		st.equipSoundPlayed = false;
		st.shotSeq++;
		setState(server, player, TkGun.State.EQUIP, TkGun.EQUIP_TICKS);
		TkGun.LOGGER.info("[mechaniciancombat] 重炮切入 equip（{} tick，前 {} tick 禁开火/瞄准）gun={} 玩家={}",
				TkGun.EQUIP_TICKS, TkGun.EQUIP_FIRE_LOCK_TICKS,
				st.gunDefinitionId, player.getName().getString());
	}

	// ---------------------------------------------------------------- 曳光弹
	/**
	 * 在飞的弹丸 + **出膛时定下的速度**。
	 *
	 * <p>为什么要存速度：MC 的箭类弹丸（{@code PersistentProjectileEntity}）在自己 tick 里
	 * **无条件**加 `getGravity()`、还会乘空气阻力 `0.99` —— `setNoGravity(true)` 对它不管用。
	 * 用户要的是"打个直线、弹速快、一道曳光飞过去"，所以这里每 tick 把速度**掰回出膛值**
	 * （阻力也没了 → 全程 5 格/tick 直线；伤害 = 速度×damage 也保持恒定）。
	 */
	private record Bolt(net.minecraft.entity.projectile.PersistentProjectileEntity projectile, Vec3d velocity) {
	}

	private static final List<Bolt> BOLTS = new ArrayList<>();

	/**
	 * 弩矢弹丸的**实体类型**：mechaniciancombat:bolt_projectile。
	 * ⚠️ 用户 2026-10-12 反复强调："不要用弓箭当弹药" —— 之前复用 minecraft:arrow，
	 * 实体类型/死亡信息/掉落全是箭；现在用自己的类型（见 BoltProjectileEntity）。
	 */
	public static EntityType<com.tk.gun.entity.BoltProjectileEntity> BOLT_ENTITY;
	/**
	 * **子弹**（`mechaniciancombat:bullet`）的实体类型：只是画面上飞出去的那颗（贴图 = 素材 `粒子/bullet.png`）。
	 * 伤害不走它 —— 见 {@link #fireOnce} 与 {@link com.tk.gun.entity.BulletEntity}。
	 */
	public static EntityType<com.tk.gun.entity.BulletEntity> BULLET_ENTITY;
	/** 熔铁矢专用三叉戟实体（资源模型渲染，独立于原版 minecraft:trident）。 */
	public static EntityType<com.tk.gun.entity.MoltenTridentEntity> MOLTEN_TRIDENT_ENTITY;
	public static EntityType<com.tk.gun.entity.HunterTurretEntity>
			HUNTER_TURRET_ENTITY;
	public static EntityType<com.tk.gun.entity.HunterSpearReturnEntity>
			HUNTER_SPEAR_RETURN_ENTITY;
	public static EntityType<com.tk.gun.entity.SteelArrowImpactEntity>
			STEEL_ARROW_IMPACT_ENTITY;
	public static EntityType<com.tk.gun.entity.ArmorDressingPerformerEntity>
			ARMOR_DRESSING_PERFORMER_ENTITY;
	public static EntityType<com.tk.gun.entity.MoltenGolemEntity> MOLTEN_GOLEM;
	public static EntityType<com.tk.gun.entity.FortressDropPodEntity> FORTRESS_DROP_POD;
	public static EntityType<com.tk.gun.entity.WarBannerEntity> WAR_BANNER_ENTITY;
	public static EntityType<com.tk.gun.entity.SoulAnchorEntity>
			SOUL_ANCHOR_ENTITY;
	public static Item ENTITY_REMOVAL_TOOL;
	public static Item SOUL_ANCHOR_FPA_MODEL;
	public static Item SOUL_ANCHOR_PROJECTILE_MODEL;
	public static Item KINETIC_SWORD_FPA_MODEL;
	public static Item THUNDER_HAMMER_FPA_MODEL;
	public static Item HUNTER_ANCHOR_FPA_MODEL;
	public static Item PORTABLE_TURRET_FPA_MODEL;
	public static Item AUTO_TURRET_FPA_MODEL;
	/** 下一次开火时把弹丸位置反解成"枪口偏移"打进日志（`/mechaniciancombat probe`，自检用）。 */
	public static boolean PROBE_NEXT_SHOT = false;

	/**
	 * 枪口位置 = 模型里作者放的 `locator` 骨骼（parent = gun，pivot 模型坐标 0,10,-37）在
	 * **出伤帧**的位置。三个偏移常数（{@link TkGun#MUZZLE_FORWARD} 等）由
	 * `python tools\muzzle_offset_new.py` 从 geo + 动画按 GeckoLib 的变换链算出来，
	 * 七段射击动画在出伤帧完全一致。
	 *
	 * <p>朝向用**视角 yaw**：GeckoLib 的 GeoReplacedEntityRenderer 拿到的是渲染器传进来的
	 * entity yaw（= 玩家的视角 yaw，不像原版 PlayerEntityRenderer 那样换成 bodyYaw），
	 * 所以屏幕上整个 rig 就是按这个 yaw 摆的 —— 弹道用它才和"画面上那把枪"对得上。
	 */
	private static Vec3d muzzlePos(ServerPlayerEntity player) {
		double yaw = Math.toRadians(player.getYaw());
		double fx = -Math.sin(yaw);
		double fz = Math.cos(yaw);
		double xx = -Math.cos(yaw);
		double xz = -Math.sin(yaw);
		return new Vec3d(
				player.getX() + fx * TkGun.MUZZLE_FORWARD + xx * TkGun.MUZZLE_SIDE,
				player.getY() + TkGun.MUZZLE_HEIGHT,
				player.getZ() + fz * TkGun.MUZZLE_FORWARD + xz * TkGun.MUZZLE_SIDE);
	}

	/**
	 * 子弹方向 = **枪管轴向**（水平的面朝方向），不看玩家视角俯仰。
	 * 用户 2026-10-13 原话："子弹射出点是 locator，沿着枪管方向射出，不必看玩家视角"。
	 * （模型里枪管方向在出伤帧 ≈ 水平正前，俯仰只有 -2.6°，当 0 处理。）
	 */
	private static Vec3d muzzleDir(ServerPlayerEntity player) {
		double yaw = Math.toRadians(player.getYaw());
		return new Vec3d(-Math.sin(yaw), 0.0D, Math.cos(yaw));
	}

	private static double round3(double v) {
		return Math.round(v * 1000.0) / 1000.0;
	}

	private static void tickBolts() {
		if (BOLTS.isEmpty()) {
			return;
		}
		Iterator<Bolt> it = BOLTS.iterator();
		while (it.hasNext()) {
			Bolt bolt = it.next();
			net.minecraft.entity.projectile.PersistentProjectileEntity arrow = bolt.projectile();
			if (arrow.isAlive()) {
				// 每 tick 把速度掰回出膛值：箭类弹丸自己会加 getGravity() 并乘 0.99 阻力，
				// setNoGravity(true) 对它无效 —— 掰回去才是"弹速快 + 一直直线"。
				arrow.setVelocity(bolt.velocity().x, bolt.velocity().y, bolt.velocity().z);
				arrow.velocityModified = true;
			}
			if (!(arrow.getWorld() instanceof ServerWorld world)) {
				it.remove();
				continue;
			}
			// 命中判定：死了（打中实体 / 打中方块后自毁）**或者**速度被弹丸自己清零了
			// （箭类弹丸打中方块会"插住"并把速度置 0；我们每 tick 掰速度是在这之后，
			//  所以这里看到速度≈0 就说明它刚插进方块里 → 一样算命中）。
			boolean stuck = arrow.getVelocity().lengthSquared() < 0.02D;
			if (!arrow.isAlive() || stuck) {
				double hx = arrow.getX(), hy = arrow.getY(), hz = arrow.getZ();
				// **命中特效**（用户："打中方块/敌人都有粒子特效"）：
				// 素材 粒子.zip 的 energy_xplo（6 帧翻页）+ 一簇火焰/烟/火花
				broadcastProjectileImpactFx(world, null,
						new Vec3d(hx, hy, hz),
						com.tk.gun.net.ProjectileImpactFxPayload.Kind
								.ENERGY_XPLO);
				// ⚠️ 2026-10-17 用户："删除弹头击中后的 minecraft 原版爆炸特效及其音效" —— 原版
				// `ParticleTypes.EXPLOSION` 那团灰白爆炸云已删；素材自己的 `energy_xplo` + 火/烟/火花留着。
				world.spawnParticles(ParticleTypes.FLAME, hx, hy, hz, 14, 0.16, 0.16, 0.16, 0.08);
				world.spawnParticles(ParticleTypes.SMALL_FLAME, hx, hy, hz, 12, 0.2, 0.2, 0.2, 0.06);
				world.spawnParticles(ParticleTypes.CRIT, hx, hy, hz, 16, 0.2, 0.2, 0.2, 0.25);
				world.spawnParticles(ParticleTypes.ELECTRIC_SPARK, hx, hy, hz, 12, 0.18, 0.18, 0.18, 0.15);
				world.spawnParticles(ParticleTypes.SMOKE, hx, hy, hz, 10, 0.18, 0.18, 0.18, 0.05);
				// 命中声不在这里放：`fireOnce` 已经在命中点放了素材 `imp1`（服务端），这里再放就是两声。
				TkGun.LOGGER.info("[mechaniciancombat] 命中爆裂粒子已放（energy_xplo+FLAME+SMALL_FLAME+CRIT+"
						+ "ELECTRIC_SPARK+SMOKE，{} 个）位置=({}, {}, {})",
						1 + 14 + 12 + 16 + 12 + 10, round3(hx), round3(hy), round3(hz));
				if (stuck && arrow.isAlive()) {
					arrow.discard();          // 插住的弹丸实体清掉，别留一地看不见的箭
				}
				it.remove();
				continue;
			}
			Vec3d v = arrow.getVelocity();
			Vec3d pos = arrow.getPos();
			double len = v.length();
			if (len < 0.08D) {
				it.remove();     // 停了/卡住了，别在原地拖尾
				continue;
			}
			Vec3d back = pos.subtract(v);
			int steps = Math.max(1, (int) Math.ceil(len / 0.45D));
			for (int i = 0; i < steps; i++) {
				double f = i / (double) steps;
				double x = back.x + (pos.x - back.x) * f;
				double y = back.y + (pos.y - back.y) * f;
				double z = back.z + (pos.z - back.z) * f;
				world.spawnParticles(ParticleTypes.FLAME, x, y, z, 1, 0.01, 0.01, 0.01, 0.0);
				if ((i & 1) == 0) {
					world.spawnParticles(ParticleTypes.SMOKE, x, y, z, 1, 0.01, 0.01, 0.01, 0.0);
				}
			}
		}
	}

	/**
	 * 所有背包变体共用同一个物品类、模型、动画和能力状态；只有贴图资源名不同。
	 */
	private static com.tk.gun.item.CombatBackpackItem registerCombatBackpack(
			String id, String textureName) {
		com.tk.gun.item.CombatBackpackItem item =
				com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM, TkGun.id(id),
						new com.tk.gun.item.CombatBackpackItem(
								new Item.Settings().maxCount(1), textureName));
		io.wispforest.accessories.api.AccessoriesAPI.registerAccessory(item, item);
		COMBAT_BACKPACKS.add(item);
		return item;
	}

	private static void registerArmorItems() {
		MECHANICIAN_UNDERSUIT = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM, TkGun.id("mechanician_undersuit"),
				new com.tk.gun.item.MechanicianUndersuitItem(
						com.tk.gun.item.MechanicianUndersuitItem
								.createSettings()));
		BINDER_UNDERSUIT = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM, TkGun.id("binder_undersuit"),
				new com.tk.gun.item.MechanicianUndersuitItem(
						com.tk.gun.item.MechanicianUndersuitItem
								.createSettings(),
						com.tk.gun.item.SuitProfessionRegistry.BINDER_ID));
		STRIDER_UNDERSUIT = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM, TkGun.id("strider_undersuit"),
				new com.tk.gun.item.MechanicianUndersuitItem(
						com.tk.gun.item.MechanicianUndersuitItem
								.createSettings(),
						com.tk.gun.item.SuitProfessionRegistry.STRIDER_ID));
		GUNNER_UNDERSUIT = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM, TkGun.id("gunner_undersuit"),
				new com.tk.gun.item.MechanicianUndersuitItem(
						com.tk.gun.item.MechanicianUndersuitItem
								.createSettings(),
						com.tk.gun.item.SuitProfessionRegistry.GUNNER_ID));
		HERALD_UNDERSUIT = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM, TkGun.id("herald_undersuit"),
				new com.tk.gun.item.MechanicianUndersuitItem(
						com.tk.gun.item.MechanicianUndersuitItem
								.createSettings(),
						com.tk.gun.item.SuitProfessionRegistry.HERALD_ID));
		MECHANICIAN_CHESTPLATE = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM, TkGun.id("mechanician_chestplate"),
				new com.tk.gun.item.MechanicianArmorItem(
						com.tk.gun.item.MechanicianArmorPiece.CHESTPLATE,
						net.minecraft.item.ArmorItem.Type.CHESTPLATE,
						new Item.Settings()));
		MECHANICIAN_LEGGINGS = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM, TkGun.id("mechanician_leggings"),
				new com.tk.gun.item.MechanicianArmorItem(
						com.tk.gun.item.MechanicianArmorPiece.LEGGINGS,
						net.minecraft.item.ArmorItem.Type.LEGGINGS,
						new Item.Settings()));
		MECHANICIAN_BOOTS = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM, TkGun.id("mechanician_boots"),
				new com.tk.gun.item.MechanicianArmorItem(
						com.tk.gun.item.MechanicianArmorPiece.BOOTS,
						net.minecraft.item.ArmorItem.Type.BOOTS,
						new Item.Settings()));
			UNDYING_TOTEM_PART = com.tk.gun.neoforge.RegistryBridge.register(
					Registries.ITEM, TkGun.id("undying_totem"),
					new com.tk.gun.item.ArmorPartItem(
							com.tk.gun.item.ArmorPartItem.Kind.C1,
							new Item.Settings()));
			PAULDRON_LEFT = com.tk.gun.neoforge.RegistryBridge.register(
					Registries.ITEM, TkGun.id("pauldorn_left"),
					new com.tk.gun.item.ArmorPartItem(
							com.tk.gun.item.ArmorPartItem.Kind.C2,
							new Item.Settings()));
			SOUL_CHAIN = com.tk.gun.neoforge.RegistryBridge.register(
					Registries.ITEM, TkGun.id("soul_chain"),
					new com.tk.gun.item.ArmorPartItem(
							com.tk.gun.item.ArmorPartItem.Kind.C3,
							new Item.Settings()));
			SOUL_ANCHOR_PART = com.tk.gun.neoforge.RegistryBridge.register(
					Registries.ITEM, TkGun.id("soul_anchor"),
					new com.tk.gun.item.ArmorPartItem(
							com.tk.gun.item.ArmorPartItem.Kind.T1,
							new Item.Settings()));
			BOOT_THRUSTER_PART = com.tk.gun.neoforge.RegistryBridge.register(
					Registries.ITEM, TkGun.id("boot_thruster"),
					new com.tk.gun.item.ArmorPartItem(
							com.tk.gun.item.ArmorPartItem.Kind.F1,
							new Item.Settings()));
	}

	/**
	 * Vanilla armor slots and commands can bypass {@link Item#use}. Enforce the
	 * dependency authoritatively on the server, including removing the outer
	 * pieces if the undersuit is removed by any other mod.
	 */
	private static void enforceArmorRequirement(MinecraftServer server) {
		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			migrateUndersuitAccessory(player);
			boolean hasUndersuit = com.tk.gun.item.MechanicianUndersuitItem
					.isEquipped(player);
			boolean fullLegacySet = com.tk.gun.item.MechanicianUndersuitItem
					.isWearingOuterSet(player);
			ItemStack head = player.getEquippedStack(
					net.minecraft.entity.EquipmentSlot.HEAD);
			if (com.tk.gun.item.ArmorUpgradeData.isStationLocked(head)) {
				com.tk.gun.item.ArmorUpgradeData.setStationLocked(
						head, false);
			}
			if (hasUndersuit && fullLegacySet) {
				for (net.minecraft.entity.EquipmentSlot slot :
						new net.minecraft.entity.EquipmentSlot[]{
								net.minecraft.entity.EquipmentSlot.CHEST,
								net.minecraft.entity.EquipmentSlot.LEGS,
								net.minecraft.entity.EquipmentSlot.FEET}) {
					com.tk.gun.item.ArmorUpgradeData.setStationLocked(
							player.getEquippedStack(slot), true);
				}
			}
			for (net.minecraft.entity.EquipmentSlot slot :
					new net.minecraft.entity.EquipmentSlot[]{
							net.minecraft.entity.EquipmentSlot.HEAD,
							net.minecraft.entity.EquipmentSlot.CHEST,
							net.minecraft.entity.EquipmentSlot.LEGS,
							net.minecraft.entity.EquipmentSlot.FEET}) {
				ItemStack equipped = player.getEquippedStack(slot);
				if (!(equipped.getItem()
						instanceof com.tk.gun.item.MechanicianArmorItem)) {
					continue;
				}
				if (hasUndersuit) {
					if (fullLegacySet) {
						com.tk.gun.item.ArmorUpgradeData
								.setStationLocked(equipped, true);
					}
					continue;
				}
				ItemStack removed = equipped.copy();
				com.tk.gun.ArmorEquipmentTransaction.begin(player);
				try {
					player.equipStack(slot, ItemStack.EMPTY);
				} finally {
					com.tk.gun.ArmorEquipmentTransaction.end(player);
				}
				if (!player.getInventory().insertStack(removed)) {
					player.dropItem(removed, false);
				}
				player.sendMessage(net.minecraft.text.Text.translatable(
						"message.mechaniciancombat.requires_undersuit"),
						true);
			}
		}
	}

	private static void migrateUndersuitAccessory(ServerPlayerEntity player) {
		if (com.tk.gun.item.MechanicianUndersuitItem.isEquipped(player)) {
			return;
		}
		io.wispforest.accessories.api.AccessoriesCapability
				.getOptionally(player)
				.flatMap(capability -> java.util.Optional.ofNullable(
						capability.getFirstEquipped(
								stack -> stack.getItem()
										instanceof com.tk.gun.item
												.MechanicianUndersuitItem)))
				.ifPresent(entry -> {
					ItemStack undersuit = entry.stack().copy();
					if (!entry.reference().setStack(ItemStack.EMPTY)) {
						return;
					}
					ItemStack previous = player.getEquippedStack(
							net.minecraft.entity.EquipmentSlot.HEAD);
					com.tk.gun.ArmorEquipmentTransaction.begin(player);
					try {
						player.equipStack(
								net.minecraft.entity.EquipmentSlot.HEAD,
								undersuit);
					} finally {
						com.tk.gun.ArmorEquipmentTransaction.end(player);
					}
					if (!previous.isEmpty()
							&& !player.getInventory().insertStack(previous)) {
						player.dropItem(previous, false);
					}
				});
	}

	@Override
	public void onInitialize() {
		registerArmorItems();
		ArmorAbilities.register();
		ArmorDamageReduction.register();
		MeleeImpactService.register();
		HitstopTargetService.register();
		TkGun.setServerHeavyGunResolver(TkGunServer::isHeavyGunActive);
		SoulAnchorSkillService.register();
		SoulAnchorMarks.register();
		PlasmaBurnService.register();
		ArmorHelmetController.register();
		SoulChainAbility.register();
		ServerLivingEntityEvents.AFTER_DAMAGE.register(
				TkGunServer::afterWarBannerOwnerDamage);
		ServerLivingEntityEvents.AFTER_DAMAGE.register(
				TkGunServer::afterGunnerOwnerDamage);
		ServerLivingEntityEvents.AFTER_DEATH.register(
				TkGunServer::afterHeraldGolemDeath);
		ServerTickEvents.END_SERVER_TICK.register(
				server -> enforceArmorRequirement(server));
		ServerTickEvents.END_SERVER_TICK.register(
				com.tk.gun.block.ArmorDressingStationService::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(
				com.tk.gun.item.MechanicianBrewingRecipes::reload);
		ServerLifecycleEvents.SERVER_STOPPING.register(
				server -> {
					FloatingTridentService.despawnAll();
					cleanupAllServerStateOnStop();
					com.tk.gun.ArmorHelmetController.clearServerState();
					com.tk.gun.block.ArmorDressingStationService
							.clearServerState();
				});
		ServerPlayConnectionEvents.DISCONNECT.register(
				(handler, server) -> {
					ServerPlayerEntity disconnected = handler.getPlayer();
					com.tk.gun.item.BackpackPlatform
							.onPlayerDisconnect(disconnected.getUuid());
					cleanupWarBannerForPlayer(disconnected);
					cleanupHunterSpearForPlayer(disconnected);
					clearBackpackState(disconnected);
					cleanupPlayerStateOnDisconnect(disconnected);
					com.tk.gun.block.ArmorDressingStationService
							.cancelForPlayer(disconnected);
				});
		ServerPlayConnectionEvents.JOIN.register(
				(handler, sender, server) -> {
					com.tk.gun.item.BackpackPlatform
							.onPlayerJoin(handler.getPlayer());
					syncHeraldState(handler.getPlayer());
				});
		com.tk.gun.neoforge.PlatformCompat.registerServerLifecycleHooks();
		// 持枪左键只用来开火，不进入方块破坏流程（类似拿着剑时原版不会挖方块）。
		PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) ->
				!TkGun.holdingGun(player));
		AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) ->
				TkGun.holdingGun(player)
						|| (HUNTER_SPEAR != null
						&& player.getStackInHand(hand).isOf(HUNTER_SPEAR))
						? ActionResult.FAIL : ActionResult.PASS);
		TkGunParticles.register();
		com.tk.gun.neoforge.RegistryBridge.register(
				Registries.SCREEN_HANDLER,
				TkGun.id("backpack_modification_table"),
				com.tk.gun.screen.BackpackModificationTableScreenHandler.TYPE);
		com.tk.gun.neoforge.RegistryBridge.register(
				Registries.SCREEN_HANDLER,
				TkGun.id("armor_modification_table"),
				com.tk.gun.screen.ArmorModificationTableScreenHandler.TYPE);
		com.tk.gun.neoforge.RegistryBridge.register(
				Registries.SCREEN_HANDLER,
				TkGun.id("equipment_modification"),
				com.tk.gun.screen.EquipmentModificationScreenHandler.TYPE);
		ARMOR_DRESSING_STATION = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.BLOCK,
				TkGun.id("armor_dressing_station"),
				new com.tk.gun.block.ArmorDressingStationBlock(
						net.minecraft.block.AbstractBlock.Settings.create()
								.mapColor(net.minecraft.block.MapColor.STONE_GRAY)
								.strength(3.5F)
								.requiresTool()
								.nonOpaque()
								.sounds(net.minecraft.sound.BlockSoundGroup.STONE)));
		ARMOR_DRESSING_STATION_ITEM = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM,
				TkGun.id("armor_dressing_station"),
				new net.minecraft.item.BlockItem(
						ARMOR_DRESSING_STATION, new Item.Settings()));
		ARMOR_DRESSING_STATION_BLOCK_ENTITY = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.BLOCK_ENTITY_TYPE,
				TkGun.id("armor_dressing_station"),
				net.fabricmc.fabric.api.object.builder.v1.block.entity
						.FabricBlockEntityTypeBuilder.create(
								com.tk.gun.block.ArmorDressingStationBlockEntity::new,
								ARMOR_DRESSING_STATION)
						.build());
		com.tk.gun.block.ArmorDressingStationBlockEntity.TYPE =
				ARMOR_DRESSING_STATION_BLOCK_ENTITY;
		ARCANE_ALLOY_BLOCK = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.BLOCK,
				TkGun.id("arcane_alloy_block"),
				new net.minecraft.block.Block(
						net.minecraft.block.AbstractBlock.Settings.create()
								.mapColor(net.minecraft.block.MapColor.BLACK)
								.strength(50.0F, 1200.0F)
								.requiresTool()
								.sounds(net.minecraft.sound.BlockSoundGroup.NETHERITE)));
		ARCANE_ALLOY_BLOCK_ITEM = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM,
				TkGun.id("arcane_alloy_block"),
				new net.minecraft.item.BlockItem(
						ARCANE_ALLOY_BLOCK,
						new Item.Settings().fireproof()));
		BACKPACK_CORE = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM,
				TkGun.id("backpack_core"),
				new com.tk.gun.item.BackpackPartItem(
						com.tk.gun.item.BackpackPartItem.Kind.CORE,
						new Item.Settings().maxCount(1)));
		PORTABLE_LAUNCHER = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM,
				TkGun.id("portable_launcher"),
				new com.tk.gun.item.BackpackPartItem(
						com.tk.gun.item.BackpackPartItem.Kind.LAUNCHER,
						new Item.Settings().maxCount(1)));
		AUTO_PORTABLE_LAUNCHER = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM,
				TkGun.id("auto_portable_launcher"),
				new com.tk.gun.item.BackpackPartItem(
						com.tk.gun.item.BackpackPartItem.Kind.AUTO_LAUNCHER,
						new Item.Settings().maxCount(1)));
		SUMMON_ANTENNA = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM,
				TkGun.id("summon_antenna"),
				new com.tk.gun.item.BackpackPartItem(
						com.tk.gun.item.BackpackPartItem.Kind.SUMMON_ANTENNA,
						new Item.Settings().maxCount(1)));
		GOLEM_DISPATCH_CAPSULE = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM,
				TkGun.id("golem_dispatch_capsule"),
				new com.tk.gun.item.BackpackPartItem(
						com.tk.gun.item.BackpackPartItem.Kind.GOLEM_CAPSULE,
						new Item.Settings().maxCount(1)));
		FORTRESS_DISPATCH_CAPSULE = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM,
				TkGun.id("fortress_dispatch_capsule"),
				new com.tk.gun.item.BackpackPartItem(
						com.tk.gun.item.BackpackPartItem.Kind.FORTRESS_CAPSULE,
						new Item.Settings().maxCount(1)));
		JUMP_BACKPACK_THRUSTER = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ITEM,
				TkGun.id("jump_backpack_thruster"),
				new com.tk.gun.item.BackpackPartItem(
						com.tk.gun.item.BackpackPartItem.Kind.JUMP_THRUSTER,
						new Item.Settings().maxCount(1)));
			MISSILE_BOX = com.tk.gun.neoforge.RegistryBridge.register(
					Registries.ITEM,
					TkGun.id("missile_box"),
					new com.tk.gun.item.BackpackPartItem(
							com.tk.gun.item.BackpackPartItem.Kind.MISSILE_BOX,
							new Item.Settings().maxCount(1)));
			WAR_BANNER = com.tk.gun.neoforge.RegistryBridge.register(
					Registries.ITEM,
					TkGun.id("war_banner"),
					new com.tk.gun.item.BackpackPartItem(
							com.tk.gun.item.BackpackPartItem.Kind.BATTLE_BANNER,
							new Item.Settings().maxCount(1)));
			WAR_BANNER_FPA_MODEL = com.tk.gun.neoforge.RegistryBridge.register(
					Registries.ITEM,
					TkGun.id("war_banner_fpa_model"),
					new com.tk.gun.item.WarBannerFpaItem(
							new Item.Settings().maxCount(1)));
		BACKPACK_COOLDOWN_RESET =
				com.tk.gun.neoforge.RegistryBridge.register(
						Registries.ITEM,
						TkGun.id("backpack_cooldown_reset"),
						new com.tk.gun.item
								.BackpackCooldownResetItem(
								new Item.Settings().maxCount(1)
										.component(net.minecraft.component
												.DataComponentTypes
												.ENCHANTMENT_GLINT_OVERRIDE,
												true)));
		BOWGUN = GunRegistry.register(
				FortressDestroyerGun.DEFINITION,
				new Item.Settings().maxCount(1));
		ABYSSAL_ANCIENT_CANNON = GunRegistry.register(
				AbyssalAncientCannonGun.DEFINITION,
				new Item.Settings().maxCount(1));
		VERITAS_ET_JUSTITIA = GunRegistry.register(
				VeritasEtJustitiaGun.DEFINITION,
				new Item.Settings().maxCount(1));
		KINETIC_SWORD = GunRegistry.register(
				com.tk.gun.api.KineticSwordGun.DEFINITION,
				new Item.Settings().maxCount(1));
		THUNDER_HAMMER = GunRegistry.register(
				com.tk.gun.api.ThunderHammerGun.DEFINITION,
				new Item.Settings().maxCount(1));
		BOLT = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM, TkGun.id("bolt"),
				new com.tk.gun.item.MoltenTridentItem(new Item.Settings().maxCount(64)
						.attributeModifiers(net.minecraft.component.type.AttributeModifiersComponent.builder()
								.add(EntityAttributes.GENERIC_ATTACK_DAMAGE,
										new net.minecraft.entity.attribute.EntityAttributeModifier(
												Item.BASE_ATTACK_DAMAGE_MODIFIER_ID, 9.6D,
												net.minecraft.entity.attribute.EntityAttributeModifier.Operation.ADD_VALUE),
										net.minecraft.component.type.AttributeModifierSlot.MAINHAND)
								.add(EntityAttributes.GENERIC_ATTACK_SPEED,
										new net.minecraft.entity.attribute.EntityAttributeModifier(
												Item.BASE_ATTACK_SPEED_MODIFIER_ID, -2.9D,
												net.minecraft.entity.attribute.EntityAttributeModifier.Operation.ADD_VALUE),
										net.minecraft.component.type.AttributeModifierSlot.MAINHAND)
								.build())
						.component(net.minecraft.component.DataComponentTypes.TOOL,
								net.minecraft.item.TridentItem.createToolComponent())));
		HUNTER_SPEAR = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM,
				TkGun.id("mechanician_hunter_spear"),
				new com.tk.gun.item.MechanicianHunterSpearItem(
						new Item.Settings().maxCount(3)));
		COMBAT_BACKPACKS = new java.util.ArrayList<>();
		COMBAT_BACKPACK = registerCombatBackpack("combat_backpack", "combat_backpack");
		// **创造模式标签「机械师」的图标**（用户 2026-10-17）：图标只能用 ItemStack 渲染，所以拿
		// `视觉/创造模式标签.png` 做成一个只用来当图标的物品（不进标签本身）。
		TAB_ICON = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM, TkGun.id("tab_icon"),
				new Item(new Item.Settings()));
		MOLTEN_GOLEM = com.tk.gun.neoforge.RegistryBridge.register(Registries.ENTITY_TYPE, TkGun.id("molten_golem"),
				EntityType.Builder.<com.tk.gun.entity.MoltenGolemEntity>create(
								com.tk.gun.entity.MoltenGolemEntity::new, SpawnGroup.MISC)
						.dimensions(1.4F, 2.7F)
						.eyeHeight(2.35F)
						.build("molten_golem"));
		FORTRESS_DROP_POD = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ENTITY_TYPE,
				TkGun.id("fortress_drop_pod"),
				EntityType.Builder.<com.tk.gun.entity.FortressDropPodEntity>create(
								com.tk.gun.entity.FortressDropPodEntity::new, SpawnGroup.MISC)
						.dimensions(1.8F, 2.2F)
						.build("fortress_drop_pod"));
		com.tk.gun.neoforge.PlatformCompat.registerDefaultAttributes(
				MOLTEN_GOLEM,
				() -> net.minecraft.entity.passive.IronGolemEntity
						.createIronGolemAttributes()
						.add(EntityAttributes.GENERIC_MAX_HEALTH, 400.0D));
		ENTITY_REMOVAL_TOOL =
				com.tk.gun.neoforge.RegistryBridge.register(
						Registries.ITEM,
						TkGun.id("entity_removal_tool"),
						new com.tk.gun.item.EntityRemovalToolItem(
								new Item.Settings().maxCount(1)
										.component(net.minecraft.component
												.DataComponentTypes
												.ENCHANTMENT_GLINT_OVERRIDE,
												true)));
		SOUL_ANCHOR_FPA_MODEL = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM,
				TkGun.id("soul_anchor_fpa_model"),
				new com.tk.gun.item.SoulAnchorFpaItem(
						new Item.Settings().maxCount(1)));
		KINETIC_SWORD_FPA_MODEL = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM,
				TkGun.id("kinetic_sword_fpa_model"),
				new com.tk.gun.item.KineticSwordFpaItem(
						new Item.Settings().maxCount(1)));
		THUNDER_HAMMER_FPA_MODEL = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM,
				TkGun.id("thunder_hammer_fpa_model"),
				new com.tk.gun.item.ThunderHammerFpaItem(
						new Item.Settings().maxCount(1)));
		HUNTER_ANCHOR_FPA_MODEL = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM,
				TkGun.id("hunter_anchor_fpa_model"),
				new com.tk.gun.item.CombatPropFpaItem(
						new Item.Settings().maxCount(1)));
		PORTABLE_TURRET_FPA_MODEL = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM,
				TkGun.id("portable_turret_fpa_model"),
				new com.tk.gun.item.CombatPropFpaItem(
						new Item.Settings().maxCount(1)));
		AUTO_TURRET_FPA_MODEL = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM,
				TkGun.id("auto_turret_fpa_model"),
				new com.tk.gun.item.CombatPropFpaItem(
						new Item.Settings().maxCount(1)));
		SOUL_ANCHOR_PROJECTILE_MODEL = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM,
				TkGun.id("soul_anchor_projectile_model"),
				new Item(new Item.Settings()));
		SOUL_ANCHOR_ENTITY = com.tk.gun.neoforge.RegistryBridge.register(Registries.ENTITY_TYPE,
				TkGun.id("soul_anchor_projectile"),
				EntityType.Builder
						.<com.tk.gun.entity.SoulAnchorEntity>create(
								com.tk.gun.entity.SoulAnchorEntity::new,
								SpawnGroup.MISC)
						.dimensions(1.5F, 1.5F)
						.disableSaving()
						.build("soul_anchor_projectile"));
		INFUSED_LEATHER = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM,
				TkGun.id("infused_leather"), new Item(new Item.Settings()));
		ROSE_ALLOY_CYCLE_BATTERY = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM,
				TkGun.id("rose_alloy_cycle_battery"),
				new Item(new Item.Settings().maxCount(16)));
		ROSE_QUARTZ_SOLUTION = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM,
				TkGun.id("rose_quartz_solution"),
				new Item(new Item.Settings().maxCount(16)));
		ARCANE_ALLOY = com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM,
				TkGun.id("arcane_alloy"), new Item(new Item.Settings()));
		// **素材 `子弹` 文件夹里的 5 种子弹**（用户 2026-10-17："将…子弹文件夹中的子弹进行注册"）：
		// 共用一张 16×16 图集（`textures/item/bullets.png`），各自一个 Java 方块模型
		// （`models/item/<id>.json`，UV 用像素坐标）。原本的 `mechaniciancombat:bolt`（红头）模型已改成**爆破弹**。
		BULLET_ITEMS = new java.util.ArrayList<>();
		for (String id : new String[]{"cutting_bolt", "sculk_bolt", "explosive_bolt",
				"rose_quartz_bolt", "armor_piercing_bolt"}) {
			BULLET_ITEMS.add(com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM, TkGun.id(id),
					new com.tk.gun.item.BoltItem(new Item.Settings())));
		}
		// **创造模式标签「机械师」**：枪 + 子弹放进去（用户 2026-10-17）。
		com.tk.gun.neoforge.RegistryBridge.register(Registries.ITEM_GROUP, TkGun.id("main"),
				net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup.builder()
						.displayName(net.minecraft.text.Text.translatable("itemGroup.mechaniciancombat"))
						.icon(() -> new ItemStack(TAB_ICON))
						.entries((context, entries) -> {
								entries.add(ARMOR_DRESSING_STATION_ITEM);
							entries.add(ARCANE_ALLOY_BLOCK_ITEM);
							for (Item gun : GunRegistry.items()) {
								entries.add(gun);
							}
							entries.add(BOLT);
							entries.add(HUNTER_SPEAR);
							entries.add(BACKPACK_CORE);
							if (com.tk.gun.LocalTestTools.enabled()
									&& BACKPACK_COOLDOWN_RESET != null) {
								entries.add(BACKPACK_COOLDOWN_RESET);
							}
							entries.add(MECHANICIAN_UNDERSUIT);
							entries.add(BINDER_UNDERSUIT);
							entries.add(STRIDER_UNDERSUIT);
							entries.add(GUNNER_UNDERSUIT);
							entries.add(HERALD_UNDERSUIT);
							entries.add(MECHANICIAN_CHESTPLATE);
							entries.add(MECHANICIAN_LEGGINGS);
							entries.add(MECHANICIAN_BOOTS);
							if (com.tk.gun.LocalTestTools.enabled()
									&& ENTITY_REMOVAL_TOOL != null) {
								entries.add(ENTITY_REMOVAL_TOOL);
							}
							entries.add(INFUSED_LEATHER);
							entries.add(ROSE_ALLOY_CYCLE_BATTERY);
							entries.add(ROSE_QUARTZ_SOLUTION);
							entries.add(ARCANE_ALLOY);
							for (Item bullet : BULLET_ITEMS) {
								entries.add(bullet);
							}
						})
						.build());
		com.tk.gun.neoforge.RegistryBridge.register(Registries.SCREEN_HANDLER, TkGun.id("ammo_storage"),
				com.tk.gun.screen.AmmoStorageScreenHandler.TYPE);
		com.tk.gun.neoforge.RegistryBridge.register(
				Registries.SCREEN_HANDLER,
				TkGun.id("recipe_editor"),
				com.tk.gun.screen.RecipeEditorScreenHandler.TYPE);
		BOLT_ENTITY = com.tk.gun.neoforge.RegistryBridge.register(Registries.ENTITY_TYPE, TkGun.id("bolt_projectile"),
				EntityType.Builder.<com.tk.gun.entity.BoltProjectileEntity>create(
								com.tk.gun.entity.BoltProjectileEntity::new, SpawnGroup.MISC)
						.dimensions(0.25F, 0.25F)
						.build("bolt_projectile"));
		BULLET_ENTITY = com.tk.gun.neoforge.RegistryBridge.register(Registries.ENTITY_TYPE, TkGun.id("bullet"),
				EntityType.Builder.<com.tk.gun.entity.BulletEntity>create(
								com.tk.gun.entity.BulletEntity::new, SpawnGroup.MISC)
						.dimensions(0.25F, 0.25F)
						.build("bullet"));
		MOLTEN_TRIDENT_ENTITY = com.tk.gun.neoforge.RegistryBridge.register(Registries.ENTITY_TYPE, TkGun.id("molten_trident"),
				EntityType.Builder.<com.tk.gun.entity.MoltenTridentEntity>create(
								com.tk.gun.entity.MoltenTridentEntity::new, SpawnGroup.MISC)
						.dimensions(0.5F, 0.5F)
						.build("molten_trident"));
		WAR_BANNER_ENTITY = com.tk.gun.neoforge.RegistryBridge.register(Registries.ENTITY_TYPE,
				TkGun.id("war_banner"),
				EntityType.Builder.<com.tk.gun.entity.WarBannerEntity>create(
								com.tk.gun.entity.WarBannerEntity::new, SpawnGroup.MISC)
						.dimensions(1.0F, 3.0F)
						.eyeHeight(2.0F)
						.disableSaving()
						.build("war_banner"));
		HUNTER_TURRET_ENTITY = com.tk.gun.neoforge.RegistryBridge.register(Registries.ENTITY_TYPE,
				TkGun.id("hunter_turret"),
				EntityType.Builder.<com.tk.gun.entity.HunterTurretEntity>create(
								com.tk.gun.entity.HunterTurretEntity::new,
								SpawnGroup.MISC)
						.dimensions(1.5F, 1.8F)
						.eyeHeight(1.0F)
						.build("hunter_turret"));
		HUNTER_SPEAR_RETURN_ENTITY = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ENTITY_TYPE, TkGun.id("hunter_spear_return"),
				EntityType.Builder
						.<com.tk.gun.entity.HunterSpearReturnEntity>create(
								com.tk.gun.entity.HunterSpearReturnEntity::new,
								SpawnGroup.MISC)
						.dimensions(0.5F, 0.5F)
						.build("hunter_spear_return"));
		STEEL_ARROW_IMPACT_ENTITY = com.tk.gun.neoforge.RegistryBridge.register(
				Registries.ENTITY_TYPE, TkGun.id("steel_arrow_impact"),
				EntityType.Builder
						.<com.tk.gun.entity.SteelArrowImpactEntity>create(
								com.tk.gun.entity.SteelArrowImpactEntity::new,
								SpawnGroup.MISC)
						.dimensions(2.0F, 2.0F)
						.disableSaving()
						.build("steel_arrow_impact"));
		ARMOR_DRESSING_PERFORMER_ENTITY =
				com.tk.gun.neoforge.RegistryBridge.register(
						Registries.ENTITY_TYPE,
						TkGun.id("armor_dressing_performer"),
						EntityType.Builder
								.<com.tk.gun.entity
										.ArmorDressingPerformerEntity>create(
										com.tk.gun.entity
												.ArmorDressingPerformerEntity::new,
										SpawnGroup.MISC)
								.dimensions(3.0F, 4.0F)
								.disableSaving()
								.build("armor_dressing_performer"));
		PayloadTypeRegistry.playS2C().register(GunStatePayload.ID, GunStatePayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.ArmorAbilityPayload.ID,
				com.tk.gun.net.ArmorAbilityPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.SoulChainPayload.ID,
				com.tk.gun.net.SoulChainPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.SoulAnchorSkillPayload.ID,
				com.tk.gun.net.SoulAnchorSkillPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.SoulAnchorStatusPayload.ID,
				com.tk.gun.net.SoulAnchorStatusPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.MeleeImpactPayload.ID,
				com.tk.gun.net.MeleeImpactPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.ProjectileImpactFxPayload.ID,
				com.tk.gun.net.ProjectileImpactFxPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.CameraShakePayload.ID,
				com.tk.gun.net.CameraShakePayload.CODEC);
		PayloadTypeRegistry.playS2C().register(com.tk.gun.net.GunHitMarkerPayload.ID,
				com.tk.gun.net.GunHitMarkerPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(com.tk.gun.net.GunDemoPayload.ID,
				com.tk.gun.net.GunDemoPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.CombatBackpackFireResultPayload.ID,
				com.tk.gun.net.CombatBackpackFireResultPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.CombatBackpackStatusPayload.ID,
				com.tk.gun.net.CombatBackpackStatusPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.CombatBackpackParticlePayload.ID,
				com.tk.gun.net.CombatBackpackParticlePayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.BackpackPlatformStatePayload.ID,
				com.tk.gun.net.BackpackPlatformStatePayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.ExLaunchConvergePayload.ID,
				com.tk.gun.net.ExLaunchConvergePayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.GunLocatorVentPayload.ID,
				com.tk.gun.net.GunLocatorVentPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.WarBannerSkillPayload.ID,
				com.tk.gun.net.WarBannerSkillPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.HunterSpearSkillPayload.ID,
				com.tk.gun.net.HunterSpearSkillPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.ArmorDressingStatePayload.ID,
				com.tk.gun.net.ArmorDressingStatePayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.ArmorDressingMountPayload.ID,
				com.tk.gun.net.ArmorDressingMountPayload.CODEC);
		PayloadTypeRegistry.playS2C().register(
				com.tk.gun.net.HeraldStatusPayload.ID,
				com.tk.gun.net.HeraldStatusPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.ArmorDressingDismountPayload.ID,
				com.tk.gun.net.ArmorDressingDismountPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.ArmorDressingDismountPayload.ID,
				(payload, context) -> context.server().execute(() ->
						com.tk.gun.block.ArmorDressingStationService
								.dismount(context.player())));
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.ArmorDressingInteractPayload.ID,
				com.tk.gun.net.ArmorDressingInteractPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.EquipmentTreeActionPayload.ID,
				com.tk.gun.net.EquipmentTreeActionPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.ArmorDressingUnequipPayload.ID,
				com.tk.gun.net.ArmorDressingUnequipPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.BackpackPlatformTogglePayload.ID,
				com.tk.gun.net.BackpackPlatformTogglePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.ArmorDressingInteractPayload.ID,
				(payload, context) -> context.server().execute(() ->
						com.tk.gun.block.ArmorDressingStationBlock
								.interactExtended(context.player(),
										payload.stationPos(), payload.page())));
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.EquipmentTreeActionPayload.ID,
				(payload, context) -> context.server().execute(() -> {
					if (context.player().currentScreenHandler
							instanceof com.tk.gun.screen
									.EquipmentModificationScreenHandler equipment) {
						equipment.handleNode(context.player(), payload.nodeId());
					}
				}));
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.ArmorDressingUnequipPayload.ID,
				(payload, context) -> context.server().execute(() -> {
					BlockPos actualPos = payload.stationPos();
					if (context.player().currentScreenHandler
							instanceof com.tk.gun.screen
									.ArmorModificationTableScreenHandler armor) {
						actualPos = armor.pos();
					} else if (context.player().currentScreenHandler
							instanceof com.tk.gun.screen
									.EquipmentModificationScreenHandler equipment) {
						actualPos = equipment.pos();
					}
					boolean unequipped =
							com.tk.gun.block.ArmorDressingStationService
									.unequipAtStation(context.player(),
											actualPos);
					TkGun.LOGGER.info(
							"[mechaniciancombat] armor station unequip player={} pos={} success={}",
							context.player().getGameProfile().getName(),
							actualPos, unequipped);
				}));
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.BackpackPlatformTogglePayload.ID,
				(payload, context) -> context.server().execute(() -> {
					ServerPlayerEntity player = context.player();
					BlockPos actualPos = payload.stationPos();
					if (player.currentScreenHandler
							instanceof com.tk.gun.screen
									.EquipmentModificationScreenHandler equipment) {
						actualPos = equipment.pos();
					} else if (player.currentScreenHandler
							instanceof com.tk.gun.screen
									.ArmorModificationTableScreenHandler armor) {
						actualPos = armor.pos();
					}
					if (!com.tk.gun.item.BackpackPlatform
							.canToggleAtStation(player, actualPos)) {
						return;
					}
					if (com.tk.gun.item.BackpackPlatform.setVisible(
							player, payload.visible())) {
						com.tk.gun.item.BackpackPlatform
								.broadcastState(player);
						player.playerScreenHandler.sendContentUpdates();
						player.playerScreenHandler.syncState();
						if (player.currentScreenHandler
								instanceof com.tk.gun.screen
										.EquipmentModificationScreenHandler equipment) {
							equipment.sendContentUpdates();
							equipment.syncState();
						}
					}
				}));
		PayloadTypeRegistry.playC2S().register(GunFirePayload.ID, GunFirePayload.CODEC);
		PayloadTypeRegistry.playC2S().register(com.tk.gun.net.GunJumpPayload.ID,
				com.tk.gun.net.GunJumpPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.KineticSwordMovementPayload.ID,
				com.tk.gun.net.KineticSwordMovementPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.JumpBackpackPayload.ID,
				com.tk.gun.net.JumpBackpackPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.GunFallAttackPayload.ID,
				com.tk.gun.net.GunFallAttackPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(GunFirePayload.ID, (payload, context) ->
				context.server().execute(() -> {
					ServerPlayerEntity p = context.player();
					if (TkGun.holdingGun(p)) {
						// 客户端量的枪口/朝向（渲染 locator 骨骼拿到的那个点）：合理性校验一次再用
						PState st = state(p);
						if (st.state.isMortar()) {
							handleMortarFire(p, st, payload);
							return;
						}
						Vec3d dir = new Vec3d(payload.dx(), payload.dy(), payload.dz());
						Vec3d barrel = new Vec3d(payload.barrelDx(),
								payload.barrelDy(), payload.barrelDz());
						Vec3d pos = new Vec3d(payload.x(), payload.y(), payload.z());
						double dist = pos.distanceTo(p.getPos());
						if (dir.lengthSquared() > 1.0E-6D
								&& barrel.lengthSquared() > 1.0E-6D
								&& dist <= 6.0D) {
							st.fireMx = pos.x;
							st.fireMy = pos.y;
							st.fireMz = pos.z;
							st.fireDx = dir.x;
							st.fireDy = dir.y;
							st.fireDz = dir.z;
							st.fireMuzzleOk = true;
						} else {
							st.fireMuzzleOk = false;
							TkGun.LOGGER.warn("[mechaniciancombat] 客户端报的枪口不合理（离玩家 {} 格），这一发退回服务端计算",
									round3(dist));
						}
						tryFire(p, false);
					}
				}));
		ServerPlayNetworking.registerGlobalReceiver(com.tk.gun.net.GunJumpPayload.ID,
				(payload, context) -> context.server().execute(() ->
						handleGunJumpInput(context.player(),
								payload.held())));
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.KineticSwordMovementPayload.ID,
				(payload, context) -> context.server().execute(() -> {
					PState st = state(context.player());
					st.kineticSwordMoveInput = payload.moving();
					st.kineticSwordBackwardInput = payload.backward();
					st.kineticSwordForwardInput = payload.forward();
					st.basicCombatFirstPerson = payload.firstPerson();
				}));
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.JumpBackpackPayload.ID,
				(payload, context) -> context.server().execute(() ->
						handleJumpBackpackInput(context.player(),
								payload.pressed(), payload.directionX(),
								payload.directionZ(), payload.cancel())));
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.GunFallAttackPayload.ID,
				(payload, context) -> context.server().execute(() ->
						handleSilentStormFallInput(context.player())));
		// —— Z 键（按住 = 专注）/ F 键（装填）（2026-10-17 改）——
		PayloadTypeRegistry.playC2S().register(com.tk.gun.net.GunFocusPayload.ID,
				com.tk.gun.net.GunFocusPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(com.tk.gun.net.GunReloadPayload.ID,
				com.tk.gun.net.GunReloadPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(com.tk.gun.net.HeavyGunTogglePayload.ID,
				com.tk.gun.net.HeavyGunTogglePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.HeavyGunTogglePayload.ID,
				(payload, context) -> context.server().execute(() ->
						handleHeavyGunToggle(context.player(),
								payload.active(), payload.hotbarSlot())));
		PayloadTypeRegistry.playC2S().register(com.tk.gun.net.GunMeleePayload.ID,
				com.tk.gun.net.GunMeleePayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.SoulAnchorInputPayload.ID,
				com.tk.gun.net.SoulAnchorInputPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(com.tk.gun.net.GunMeleePayload.ID,
				(payload, context) -> context.server().execute(() ->
						handleMeleeInput(context.player(), payload.pressed(),
								payload.movingForward(), payload.special(),
								payload.effectX(), payload.effectY(),
								payload.effectZ())));
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.SoulAnchorInputPayload.ID,
				(payload, context) -> context.server().execute(() -> {
					if (payload.cancel()) {
						SoulAnchorSkillService.cancel(context.player());
					} else if (payload.aimUpdate()) {
						SoulAnchorSkillService.updateAimCamera(
								context.player(), payload);
					} else if (payload.held()) {
						SoulAnchorSkillService.press(
								context.player(), payload);
					} else {
						SoulAnchorSkillService.release(
								context.player(), payload);
					}
				}));
		ServerPlayNetworking.registerGlobalReceiver(com.tk.gun.net.GunFocusPayload.ID, (payload, context) ->
				context.server().execute(() -> {
					ServerPlayerEntity p = context.player();
					if (!TkGun.holdingGun(p) || TkGun.isMeleeWeapon(p)) {
						return;
					}
					if (SoulAnchorSkillService.isActive(p)) {
						return;
					}
					PState st = state(p);
					long now = p.getWorld().getTime();
					// **闪避键 + Z 同时按**：翻滚与滑铲共用同一个“组合专注”缓冲。
				// 如果 Z 先到，直接 startFocus 会先进普通 Focus_ready，随后翻滚/滑铲键又因为
				// “蹲射准备中”被拒。带组合标记 / 刚收到闪避键时先缓存，等真正的 ROLL 或 SLIDE 开始再兑现。
					if (holdingSilentStorm(p)
							&& st.state == TkGun.State.FALL_ATTACK) {
						if (st.skillFallSliding
								&& now - st.skillFallSlideStartedAt
										>= TkGun.SKILL_FALL_QUICK_FOCUS_TRANSITION_TICK) {
							transitionFallSlideToQuickFocus(p, st, now);
							return;
						}
						st.fallAttackQuickFocusQueued = !st.fallAttackQuickFocusQueued;
						playSound(p, TkGun.SND_HELMET_MECH3, 0.50F,
								st.fallAttackQuickFocusQueued ? 1.45F : 0.95F);
						TkGun.LOGGER.info("[mechaniciancombat] Silent Storm fall_attack Z pre-input -> queued={} player={}",
								st.fallAttackQuickFocusQueued, p.getName().getString());
						return;
					}
					if (st.state == TkGun.State.MORTAR_HOLD && holdingBowgun(p)) {
						startMortarOver(p, st);
						return;
					}
					if (st.state.isMortar()) {
						return;
					}
					boolean comboIntent = payload.dodgeCombo()
							|| st.state == TkGun.State.ROLL
							|| st.state == TkGun.State.SLIDE
							|| st.state == TkGun.State.SLIDE_READY;
					// 同一次组合输入可能已经在这一 tick 由 rollFocusRequested 兑现了；
					// 晚到的重复 Z 包不要再排队，否则缓冲过期会把已经开始的快速专注又 toggle 掉。
					if ((st.state == TkGun.State.AIM_ROLL || st.state == TkGun.State.AIM_SLIDE)
							&& (comboIntent || now < st.quickFocusGuardUntil)) {
						return;
					}
					// 动作已经真正开始：直接走 startFocus 已有的 ROLL/SLIDE 分支。
					if (comboIntent && (st.state == TkGun.State.ROLL
							|| st.state == TkGun.State.SLIDE
							|| st.state == TkGun.State.SLIDE_READY)) {
						st.dodgeFocusQueued = false;
						st.dodgeFocusQueuedAt = 0;
						startFocus(p);
						return;
					}
					// 动作还没开始（包顺序不定）：先存一个通用闪避专注意图，
					// 由第一个真正开始的 ROLL / SLIDE 消费，避免两种组合互相冲突。
					if (comboIntent) {
						st.dodgeFocusQueued = true;
						st.dodgeFocusQueuedAt = now;
						TkGun.LOGGER.info("[mechaniciancombat] Z+闪避组合输入先缓存（当前 {}，等 ROLL/SLIDE 开始）玩家={}",
								st.state, p.getName().getString());
						return;
					}
					// **Z = 切换专注**（用户 2026-10-17："将 z 的长按专注回调为切换"）：
					// 已专注 → 解除（播 `Focus_over`）；否则 → 进入（播 `Focus_ready`）。
					// `startFocus` 内部就是这两个分支（部署中会转成 stopFocus）。
					boolean entering = !st.deployed;
					startFocus(p);
					TkGun.LOGGER.info("[mechaniciancombat] Z -> {} 玩家={}",
							entering ? "进入专注" : "解除专注（Focus_over）", p.getName().getString());
				}));
		ServerPlayNetworking.registerGlobalReceiver(com.tk.gun.net.GunReloadPayload.ID, (payload, context) ->
				context.server().execute(() -> {
					ServerPlayerEntity p = context.player();
					if (!TkGun.holdingGun(p) || TkGun.isMeleeWeapon(p)) {
						return;
					}
					PState st = state(p);
					long now = p.getWorld().getTime();
					if (!GunStateMachine.canReload(st.state)) {
						return;
					}
					if (now < st.reloadUntil) {
						return;                       // 正在装填
					}
					// **过热期间屏蔽装填**（用户 2026-10-17）：这里拦的是**整个散热窗口**
					// （`overheatUntil` 到期前，含过热动画播完之后还在散热的那段）——客户端只看得见
					// `OVERHEAT` 状态那一段，所以权威判定放在服务端。
					// **过热里"翻滚后冲刺窗口"内允许立刻装弹**（用户 2026-10-17："过热状态翻滚后的加速期间
					// 允许无视过热立即装弹"）：`now < st.dashUntil` 就放行；其它时间照旧拦。
					if (now < st.overheatUntil && now >= st.dashUntil) {
						playSound(p, TkGun.SND_VENT, 0.7F, 1.1F);
						TkGunTexts.say(p, TkGunTexts.OVERHEAT_NO_RELOAD, true);
						TkGun.LOGGER.info("[mechaniciancombat] F 被拒（过热中，还剩 {} tick）玩家={}",
								st.overheatUntil - now, p.getName().getString());
						return;
					}
					TkGun.LOGGER.info("[mechaniciancombat] F -> 手动装填（当前弹夹 {}/{}）玩家={}",
							activeMag(st), TkGun.magazineCapacity(p, st.deployed),
							p.getName().getString());
					reload(p);
				}));
		// —— 翻滚键（combat_roll 的）：见 GunRollPayload 的注释 ——
		PayloadTypeRegistry.playC2S().register(com.tk.gun.net.GunRollPayload.ID,
				com.tk.gun.net.GunRollPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(com.tk.gun.net.GunRollPayload.ID, (payload, context) ->
				context.server().execute(() -> {
					ServerPlayerEntity p = context.player();
					PState st = state(p);
					if (SoulAnchorSkillService.isActive(p)) {
						return;
					}
					if (payload.stopArmorDodge()) {
						stopArmorDodge(p, st,
								p.getWorld().getTime(), "manual");
						return;
					}
					if (!TkGun.holdingGun(p)) {
						if (com.tk.gun.item.MechanicianUndersuitItem
								.canUseArmorDodge(p)) {
							handleArmorDodgeRequest(p, st,
									payload.directionX(), payload.directionZ());
						}
						return;
					}
					st.rollRequestX = payload.directionX();
					st.rollRequestZ = payload.directionZ();
					st.rollRequestBackward = payload.backward();
					boolean startingFromFocus = st.deployed;
					boolean conditionDrivenDodge =
							TkGun.isBasicCombatWeapon(p);
					long rollNow = p.getWorld().getTime();
					if (st.rollFallbackPending) {
						return;
					}
					if (TkGun.isThunderHammer(p)
							&& st.state == TkGun.State.FALL_ATTACK
							&& st.basicCombatFallAttackActive
							&& !p.isOnGround()) {
						cancelThunderHammerFallAttackMidair(p, st, rollNow,
								payload.directionX(), payload.directionZ());
						return;
					}
					if (conditionDrivenDodge
							&& st.kineticSwordDodgeBoost) {
						TkGun.LOGGER.info(
								"[mechaniciancombat] Melee dodge boost toggled off player={}",
								p.getName().getString());
						stopKineticSwordDodgeBoost(p, st,
								"dodge key toggle");
						st.rollRequestX = 0.0D;
						st.rollRequestZ = 0.0D;
						return;
					}
					if (holdingSilentStorm(p)
							&& st.state == TkGun.State.SKILL_JUMP) {
						// Apex thruster hover removed; ignore Dodge during SKILL_JUMP ascent.
						return;
					}
					if (holdingSilentStorm(p)
							&& st.state == TkGun.State.FALL_ATTACK) {
						if (!st.skillFallSliding
								|| rollNow - st.skillFallSlideStartedAt
										< TkGun.SKILL_FALL_DODGE_CANCEL_TICK) {
							st.fallAttackDodgeQueued = true;
							st.fallAttackDodgeDirX = payload.directionX();
							st.fallAttackDodgeDirZ = payload.directionZ();
							st.fallAttackDodgeBackward = payload.backward();
							TkGun.LOGGER.info("[mechaniciancombat] Silent Storm fall_attack dodge pre-input queued player={}",
									p.getName().getString());
							return;
						}
						cancelFallSlideToIdle(p, st, false, false);
					}
					boolean veritasMeleeRecovery = isVeritasMainHand(p)
							&& st.state == TkGun.State.MELEE
							&& (st.meleeReturning
									|| TkGun.isVeritasSpStep(st.meleeCombo));
					if (isVeritasMainHand(p)
							&& st.state == TkGun.State.MELEE
							&& (st.meleeDashAttack || veritasMeleeRecovery)) {
						if (st.meleeDashAttack
								&& rollNow - st.stateStarted
										< TkGun.VERITAS_DASH_DODGE_CANCEL_TICK) {
							st.veritasDashDodgeQueued = true;
							st.veritasDashDodgeDirX = payload.directionX();
							st.veritasDashDodgeDirZ = payload.directionZ();
							st.veritasDashDodgeBackward = payload.backward();
							TkGun.LOGGER.info("[mechaniciancombat] Veritas ATK_run dodge pre-input queued player={}",
									p.getName().getString());
							return;
						}
						executeVeritasDashCancelRoll(p, st, rollNow,
								payload.directionX(), payload.directionZ(),
								payload.backward());
						return;
					}
					boolean kineticSwordNormalCancel =
							isKineticSwordNormalAtk1To5(p, st);
					if (GunStateMachine.blocksDodge(st.state,
							veritasMeleeRecovery || kineticSwordNormalCancel,
							rollNow - st.stateStarted)) {
						TkGun.LOGGER.info("[mechaniciancombat] 当前状态 {} 不允许翻滚/滑铲，忽略 Alt 玩家={}",
								st.state, p.getName().getString());
						return;
					}
					if (kineticSwordNormalCancel) {
						clearKineticSwordMeleeForDodgeCancel(st);
						TkGun.LOGGER.info("[mechaniciancombat] 逐岚之罡常态 ATK_1..5 被闪避打断 -> 衔接闪避/冲刺起手 玩家={}",
								p.getName().getString());
					}
					if (st.state.isMortar()) {
						refundPendingMortarAmmo(p, st);
						com.tk.gun.state.PlayerStateLifecycle.resetMortarState(st);
					}
					if (st.dodgeFocusQueued
							&& rollNow > st.dodgeFocusQueuedAt + DODGE_COMBO_BUFFER_TICKS) {
						st.dodgeFocusQueued = false;
						st.dodgeFocusQueuedAt = 0;
					}
					if (!conditionDrivenDodge
							&& st.state == TkGun.State.AIM_HOLD) {
						st.lastDodgeKind = 0;
					}
					// **蹲射时闪避必定是翻滚**（用户 2026-10-17）：`deployed`（架枪/蹲射）里不走滑铲分支，
					// 一律交给下面的翻滚流程。
					boolean forceRoll = st.deployed;
					// **2026-10-17 用户**："翻滚后下一次翻滚再按 Alt 设为滑铲，翻滚与滑铲循环进行，
					// 循环一次后屏蔽 1 秒，翻滚与滑铲皆不可进行"。
					if (!conditionDrivenDodge
							&& rollNow < st.dodgeBlockUntil) {
						return;
					}
					if (!conditionDrivenDodge
							&& st.lastDodgeKind == 1
							&& !forceRoll && rollNow < st.dashUntil) {
						startModSlide(p, st, rollNow);
						st.lastDodgeKind = 0;
						return;
					}
					if (!conditionDrivenDodge
							&& st.lastDodgeKind == 1) {
						st.lastDodgeKind = 0;
						TkGun.LOGGER.info("[mechaniciancombat] roll dash window expired -> reset dodge cycle, this Alt starts a new roll player={}",
								p.getName().getString());
					}
					// The native roll cooldown gates a new roll, not the slide that belongs
					// to the previous roll's dash window. Mod sprint-dodge always uses the
					// mod-native roll path so no separate roll key is required.
					boolean useModNativeRoll = !CombatRollHook.isInstalled()
							|| com.tk.gun.item.MechanicianUndersuitItem
									.isWearingFullSet(p)
							|| TkGun.holdingGun(p);
					if (useModNativeRoll
							&& rollNow < st.fallbackRollReadyAt
							&& !veritasMeleeRecovery
							&& !conditionDrivenDodge) {
						TkGun.LOGGER.info("[mechaniciancombat] 内置翻滚冷却中，拒绝闪避（剩余 {} tick）玩家={}",
								st.fallbackRollReadyAt - rollNow, p.getName().getString());
						rebroadcast(p);
						return;
					}
					// 只有"过热 / 退出过门（Focus_over）"这两段需要我们插手：
					// **回到 idle 并立刻让翻滚接管** = 打断动画 + 清掉缓慢（缓慢会把移速属性压小，
					// combat_roll 判定 `GENERIC_MOVEMENT_SPEED > 0` 才允许翻滚）+ 状态切成 ROLL。
					if (st.state.isInterruptibleByRoll()) {
						st.rollStartedFromFocus = startingFromFocus;
						interruptForRoll(p, st, "翻滚按键");
					}
					// **和普通翻滚同一套奖励**（用户 2026-10-17："专注状态下进行翻滚…给予相同效果"）：
					// 3 秒 +30% 加速冲刺。走这条路的多半是"combat_roll 因为移速被压住而没滚成"的情况，
					// 以前只补了冲刺位移、没有这份加成。连锁闪避冷却里 `onDodgeStarted` 会拒绝（返回 true）。
					if (GunStateMachine.onDodgeStarted(p, st, p.getWorld().getTime(), true)) {
						st.rollStartedFromFocus = false;
						return;
					}
					st.rollInputAccepted = true;
					st.rollStartedFromFocus = startingFromFocus;
					clearPendingShots(p, st, "翻滚离开专注");
					// 翻滚 = 离开专注（和翻滚事件那条路一致）：不然人会带着"专注里被屏蔽的输入"原地晃，
					// 而且模型还停在 Focus 循环上、看不到翻滚动作。
					st.deployed = false;
					st.focusShots = 0;
					st.focusRamp = 0;
					if (useModNativeRoll) {
						startFallbackRoll(p, st, rollNow);
						return;
					}
					// Combat Roll 事件可能比 GunRollPayload 晚 1～2 tick 到达。先等待事件；
					// 只有确认玩家仍未被物理翻滚带走时才执行兜底，避免双重初速和方向覆盖。
					if (p.getVelocity().horizontalLength() < 0.15D) {
						st.rollFallbackPending = true;
						st.rollFallbackAt = rollNow + 2;
					}
				}));
		// —— 动画音效关键帧：客户端"到点了"，服务端**放给附近所有人** ——
		// 用户 2026-10-17："将音频文件加入 mod 中使旁观者也能听见"。这件事两边各出一半：关键帧的**时间**
		// 只有客户端知道（GeckoLib 按动画时间回调，倍速也会自动跟着缩放），而**让附近所有人都听见**只有
		// 服务端做得到（`ServerWorld#playSound` 广播给范围内所有玩家，连发的人自己也会收到那一份）。
		// ⚠️ 这个 id 只能注册一次（第二十六轮那次启动崩溃就是同一个 id 注册了两遍）。
		PayloadTypeRegistry.playC2S().register(com.tk.gun.net.GunSoundPayload.ID,
				com.tk.gun.net.GunSoundPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(com.tk.gun.net.CombatBackpackFirePayload.ID,
				com.tk.gun.net.CombatBackpackFirePayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.MissileBoxPayload.ID,
				com.tk.gun.net.MissileBoxPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.CombatBackpackViewPayload.ID,
				com.tk.gun.net.CombatBackpackViewPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.WarBannerAnchorPayload.ID,
				com.tk.gun.net.WarBannerAnchorPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.HunterSpearAnchorPayload.ID,
				com.tk.gun.net.HunterSpearAnchorPayload.CODEC);
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.HeraldSummonSelectPayload.ID,
				com.tk.gun.net.HeraldSummonSelectPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(com.tk.gun.net.GunSoundPayload.ID, (payload, context) ->
				context.server().execute(() -> {
					ServerPlayerEntity p = context.player();
					TkGun.KeyframeSound kf = TkGun.KEYFRAME_SOUNDS.get(payload.sound());
					if (kf == null || !TkGun.holdingGun(p)) {
						return;             // 不认识的名字 / 手里不是破垒重炮：忽略（别让改包的拿它当点唱机）
					}
					long now = p.getWorld().getTime();
					PState st = state(p);
					// GeckoLib may dispatch the same authored Focus_ready cue from
					// more than one render/controller pass. Only de-duplicate the
					// deploy bolt here; other identical cues may be intentional.
					if ("bolt".equals(payload.sound())
							&& payload.sound().equals(st.lastKeyframeSound)
							&& now - st.lastKeyframeSoundTick <= 2L) {
						return;
					}
					st.lastKeyframeSound = payload.sound();
					st.lastKeyframeSoundTick = now;
					if (st.state == TkGun.State.MELEE
							&& switch (payload.sound()) {
								case "glaive_slash02", "double_axe_swing01",
										"anchor_slam01", "imp1", "1",
										"claymore_swing", "slash",
										"skill_spark", "magic_wind_1.mp3",
										"great_sword_slash", "smash_ground2",
										"_3.mp3" -> true;
								default -> false;
							}) {
						return;
					}
					if (st.soundTick != now) {           // 每 tick 限制关键帧音效数量，避免重复触发刷屏
						st.soundTick = now;
						st.soundCount = 0;
					}
					if (++st.soundCount > TkGun.KEYFRAME_SOUNDS_PER_TICK) {
						return;
					}
					if ("vent".equals(payload.sound())) {
						Identifier gunId = TkGun.definition(p).id();
						if (gunId.equals(TkGun.id("abyssal_ancient_cannon"))) {
							p.getServerWorld().playSound(null, p.getBlockPos(),
									net.minecraft.sound.SoundEvents.BLOCK_SCULK_SHRIEKER_SHRIEK,
									net.minecraft.sound.SoundCategory.BLOCKS, 2.0F,
									0.6F + p.getRandom().nextFloat() * 0.4F);
							return;
						}
						if (gunId.equals(TkGun.id("veritas_et_justitia"))) {
							playSound(p, TkGun.SND_SWORD_HEAT, kf.volume(), kf.pitch());
							return;
						}
					}
					Identifier soundId = "empty".equals(payload.sound())
							&& isQuietStorm(p) ? TkGun.SND_HEARTBEAT2 : kf.id();
					playSound(p, soundId, kf.volume(), kf.pitch());
				}));
		ServerPlayNetworking.registerGlobalReceiver(com.tk.gun.net.CombatBackpackFirePayload.ID,
				(payload, context) -> context.server().execute(() ->
						handleBackpackAction(context.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.MissileBoxPayload.ID,
				(payload, context) -> context.server().execute(() ->
						handleMissileBoxAction(context.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.CombatBackpackViewPayload.ID,
				(payload, context) -> context.server().execute(() ->
						handleBackpackView(context.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.WarBannerAnchorPayload.ID,
				(payload, context) -> context.server().execute(() ->
						handleWarBannerAnchor(context.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.HunterSpearAnchorPayload.ID,
				(payload, context) -> context.server().execute(() ->
						handleHunterSpearAnchor(context.player(), payload)));
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.HeraldSummonSelectPayload.ID,
				(payload, context) -> context.server().execute(() ->
						handleHeraldSummonSelect(
								context.player(), payload.summonId())));
		PayloadTypeRegistry.playC2S().register(com.tk.gun.net.OpenAmmoStoragePayload.ID,
				com.tk.gun.net.OpenAmmoStoragePayload.CODEC);
		PayloadTypeRegistry.playC2S().register(com.tk.gun.net.SwitchAmmoPayload.ID,
				com.tk.gun.net.SwitchAmmoPayload.CODEC);
		// Always register the payload channel on both client and server so
		// NeoForge multiplayer handshakes succeed even when only one side has
		// LocalTestTools enabled; gate actual handling at runtime instead.
		PayloadTypeRegistry.playC2S().register(
				com.tk.gun.net.RecipeEditorActionPayload.ID,
				com.tk.gun.net.RecipeEditorActionPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(
				com.tk.gun.net.RecipeEditorActionPayload.ID,
				(payload, context) -> context.server().execute(() -> {
					if (!com.tk.gun.LocalTestTools.enabled()) {
						return;
					}
					if (context.player().currentScreenHandler
							instanceof com.tk.gun.screen
									.RecipeEditorScreenHandler editor) {
						editor.handleAction(context.player(), payload);
					}
				}));
		ServerPlayNetworking.registerGlobalReceiver(com.tk.gun.net.OpenAmmoStoragePayload.ID,
				(payload, context) -> context.server().execute(() -> {
					ServerPlayerEntity p = context.player();
					if (!TkGun.holdingGun(p) || TkGun.isMeleeWeapon(p)) {
						TkGun.LOGGER.info(
								"[mechaniciancombat] 弹药环打开被拒：holdingGun={} melee={} 玩家={}",
								TkGun.holdingGun(p), TkGun.isMeleeWeapon(p),
								p.getName().getString());
						return;
					}
					var result = p.openHandledScreen(
							com.tk.gun.screen.AmmoStorageScreenHandler.createFactory());
					TkGun.LOGGER.info(
							"[mechaniciancombat] 弹药环菜单已请求：sync={} 玩家={}",
							result.isPresent() ? result.getAsInt() : -1,
							p.getName().getString());
				}));
		ServerPlayNetworking.registerGlobalReceiver(com.tk.gun.net.SwitchAmmoPayload.ID,
				(payload, context) -> context.server().execute(() -> {
					ServerPlayerEntity p = context.player();
					if (!TkGun.holdingGun(p) || TkGun.isMeleeWeapon(p)) {
						return;
					}
					ItemStack gun = com.tk.gun.item.GunAmmoData.heldGun(p);
					int before = gun.isEmpty() ? -1 : com.tk.gun.item.GunAmmoData.selected(gun);
					PState st = state(p);
					if (payload.selectSlot() >= 0) {
						int targetSlot = Math.floorMod(payload.selectSlot(),
								com.tk.gun.item.GunAmmoData.SIZE);
						var items = com.tk.gun.item.GunAmmoData.read(
								gun, p.getWorld().getRegistryManager());
						ItemStack chosen = items.get(targetSlot);
						if (chosen.isEmpty() || !com.tk.gun.item.AmmoItems.isAmmo(chosen)) {
							return;
						}
						com.tk.gun.item.GunAmmoData.selectSlot(p, targetSlot);
						int after = com.tk.gun.item.GunAmmoData.selected(gun);
						if (before != after
								&& (!st.shotQueue.isEmpty() || st.shotAnimating || st.boltAt > 0)) {
							clearPendingShots(p, st, "轮盘切换弹种");
						}
						if (!st.deployed) {
							long now = p.getWorld().getTime();
							if (GunStateMachine.canReload(st.state)
									&& now >= st.reloadUntil
									&& (now >= st.overheatUntil || now < st.dashUntil)) {
								reload(p);
							}
						} else {
							rebroadcast(p);
						}
						return;
					}
					com.tk.gun.item.GunAmmoData.cycle(p, payload.direction());
					int after = gun.isEmpty() ? -1 : com.tk.gun.item.GunAmmoData.selected(gun);
					if (before != after
							&& (!st.shotQueue.isEmpty() || st.shotAnimating || st.boltAt > 0)) {
						clearPendingShots(p, st, "切换弹种");
					}
				}));
		TkGun.LOGGER.info("[mechaniciancombat] 数据包注册完成：C2S = fire / focus_held / reload_key / roll_key / sound_key（都在服务端执行）");
		ServerTickEvents.END_SERVER_TICK.register(TkGunServer::tickAll);
		TkGunCommand.register();
		if (CombatRollHook.isInstalled()) {
			CombatRollHook.register();
		}
		// 动画段数**从资源里数**（别再写死：v1 是 15 段、v2 是 38 段、v3/v4 都是 22 段 —— 硬编码的数字
		// 每次换素材都会过期，2026-10-16 就是这么发现上一行还写着 38 的）。
		TkGun.LOGGER.info("[mechaniciancombat] 服务端就绪: 物品={} 玩家/枪动画={}（GeckoLib rig，{} 段）构建={}",
				TkGun.id("bowgun"), "mechaniciancombat:animations/entity/bowgun_rig.animation.json",
				animationCount(), TkGun.BUILD);
		TkGun.LOGGER.info("[mechaniciancombat] 声音资源自检: {}（sounds.json 每条都要有对应 ogg；"
				+ "分发出去之后所有声音才生效）", soundAssetCheck());
	}

	/**
	 * **声音资源自检**：`sounds.json` 里每一条的 `name` 都要能在包里找到对应的 `sounds/<path>.ogg`。
	 *
	 * <p>用户 2026-10-17："要求此 mod 在分发后所有声音都生效" —— 声音全在 mod 自己的 jar 里
	 * （`assets/mechaniciancombat/sounds/*.ogg` + `sounds.json`），**而且全部由服务端播**
	 * （`TkGunServer.playSound` / 命中声 / 动画关键帧那条 `GunSoundPayload`），所以打包分发后
	 * 单机、局域网、专用服、整合包里的旁观者都听得见。这里只是启动时把"有没有漏文件"打出来。
	 */
	private static String soundAssetCheck() {
		String base = "assets/mechaniciancombat/";
		java.util.List<String> missing = new java.util.ArrayList<>();
		java.util.List<String> invalid = new java.util.ArrayList<>();
		int total = 0;
		try (java.io.InputStream in = TkGunServer.class.getClassLoader()
				.getResourceAsStream(base + "sounds.json")) {
			if (in == null) {
				return "sounds.json 缺失";
			}
			String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
			com.google.gson.JsonObject doc = com.google.gson.JsonParser.parseString(text).getAsJsonObject();
			for (String event : doc.keySet()) {
				com.google.gson.JsonObject entry = doc.getAsJsonObject(event);
				for (com.google.gson.JsonElement el : entry.getAsJsonArray("sounds")) {
					String name = el.getAsJsonObject().get("name").getAsString();
					String path = base + "sounds/" + name.substring(name.indexOf(':') + 1) + ".ogg";
					total++;
					java.net.URL resource =
							TkGunServer.class.getClassLoader().getResource(path);
					if (resource == null) {
						missing.add(event + " -> " + path);
						continue;
					}
					try (java.io.InputStream audio = resource.openStream()) {
						byte[] header = audio.readNBytes(4);
						if (header.length != 4 || header[0] != 'O'
								|| header[1] != 'g' || header[2] != 'g'
								|| header[3] != 'S') {
							invalid.add(event + " -> " + path);
						}
					}
				}
			}
		} catch (Throwable t) {
			return "自检失败: " + t;
		}
		if (!missing.isEmpty() || !invalid.isEmpty()) {
			return "异常 缺=" + missing + " 非Ogg=" + invalid;
		}
		return total + "/" + total + " OK（OggS 文件头有效）";
	}

	/** 数一遍 rig 动画文件里有几段（读不到就返回 "?"，不影响启动）。 */
	private static String animationCount() {
		String path = "assets/mechaniciancombat/animations/entity/bowgun_rig.animation.json";
		try (java.io.InputStream in = TkGunServer.class.getClassLoader().getResourceAsStream(path)) {
			if (in == null) {
				return "?";
			}
			String text = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
			com.google.gson.JsonObject doc = com.google.gson.JsonParser
					.parseString(text).getAsJsonObject().getAsJsonObject("animations");
			return String.valueOf(doc.size());
		} catch (Throwable t) {
			TkGun.LOGGER.warn("[mechaniciancombat] 数动画段数失败: {}", t.toString());
			return "?";
		}
	}

	public static boolean isHeavyGunActive(PlayerEntity player) {
		if (!(player instanceof ServerPlayerEntity serverPlayer)) {
			return false;
		}
		PState st = STATES.get(serverPlayer.getUuid());
		return st != null && st.heavyGunActive
				&& TkGun.isHeavyCannon(serverPlayer.getOffHandStack());
	}

	private static boolean isHeavyGunStowLocked(ServerPlayerEntity player,
												PState st, long now) {
		return st.deployed
				|| st.state.isAiming()
				|| st.state.isMortar()
				|| st.state == TkGun.State.OVERHEAT
				|| st.state == TkGun.State.OVER
				|| st.state == TkGun.State.RELOAD
				|| now < st.reloadUntil
				|| st.state == TkGun.State.FIRE
				|| !st.shotQueue.isEmpty()
				|| st.shotAnimating
				|| st.state == TkGun.State.MELEE
				|| isDodgeActionState(st.state)
				|| st.state.isSkillAirborne();
	}

	/** Activates the offhand heavy cannon stance (used by F key and drop pod retrieval). */
	public static void activateOffhandHeavyGun(ServerPlayerEntity player) {
		handleHeavyGunToggle(player, true, -1);
	}

	private static void handleHeavyGunToggle(ServerPlayerEntity player,
											 boolean wantActive,
											 int hotbarSlot) {
		if (player == null || player.getServer() == null || !player.isAlive()) {
			return;
		}
		PState st = state(player);
		long now = player.getWorld().getTime();
		if (wantActive) {
			if (!TkGun.isHeavyCannon(player.getOffHandStack())) {
				if (st.heavyGunActive) {
					st.heavyGunActive = false;
					rebroadcast(player);
				}
				return;
			}
			if (st.heavyGunActive) {
				rebroadcast(player);
				return;
			}
			if (SoulAnchorSkillService.isActive(player)
					|| now < st.battleBannerCastUntil
					|| now < st.hunterSpearDeployUntil
					|| st.state == TkGun.State.MELEE
					|| isDodgeActionState(st.state)
					|| st.state.isSkillAirborne()
					|| st.state == TkGun.State.OVERHEAT
					|| st.state == TkGun.State.OVER
					|| st.state == TkGun.State.RELOAD
					|| com.tk.gun.block.ArmorDressingStationService
							.isMounted(player)) {
				rebroadcast(player);
				return;
			}
			player.stopUsingItem();
			st.heavyGunActive = true;
			st.magLoaded = false;
			ItemStack offhandGun = player.getOffHandStack();
			st.gunDefinitionId = TkGun.definition(offhandGun).id();
			st.lastHeldGun = offhandGun;
			loadMagazineFromGun(player, st);
			st.magLoaded = true;
			startEquip(player.getServer(), player, st, now);
			if (st.state != TkGun.State.EQUIP) {
				st.shotSeq++;
				broadcast(player.getServer(), player, TkGun.State.IDLE, 0, st.heat);
			}
			TkGun.LOGGER.info("[mechaniciancombat] 副手重炮激活持枪 gun={} 玩家={}",
					st.gunDefinitionId, player.getName().getString());
			return;
		}
		if (!st.heavyGunActive) {
			return;
		}
		if (isHeavyGunStowLocked(player, st, now)) {
			rebroadcast(player);
			return;
		}
		if (st.magLoaded && !st.deployed) {
			persistHipMagazine(player, st, true);
		}
		player.stopUsingItem();
		st.heavyGunActive = false;
		st.magLoaded = false;
		st.gunDefinitionId = null;
		st.equipSoundPlayed = false;
		st.state = TkGun.State.IDLE;
		st.stateUntil = 0L;
		st.shotSeq++;
		broadcast(player.getServer(), player, TkGun.State.IDLE, 0, st.heat);
		TkGun.LOGGER.info("[mechaniciancombat] 副手重炮收起 -> hotbar={} 玩家={}",
				hotbarSlot, player.getName().getString());
	}

	// ---------------------------------------------------------------- 广播
	private static void removeGunFromOffhand(ServerPlayerEntity player) {
		// 仅拦截纯近战武器（动能剑/雷霆重锤）进入副手；三把重炮允许驻留副手槽。
		net.minecraft.entity.player.PlayerInventory inventory = player.getInventory();
		ItemStack offhand = inventory.getStack(net.minecraft.entity.player.PlayerInventory.OFF_HAND_SLOT);
		if (!TkGun.isMeleeWeapon(offhand)) {
			return;
		}

		ItemStack gun = inventory.removeStack(net.minecraft.entity.player.PlayerInventory.OFF_HAND_SLOT);
		if (inventory.getMainHandStack().isEmpty()) {
			inventory.setStack(inventory.selectedSlot, gun);
		} else {
			inventory.offerOrDrop(gun);
		}
		inventory.markDirty();
		player.playerScreenHandler.syncState();
		if (player.currentScreenHandler != player.playerScreenHandler) {
			player.currentScreenHandler.syncState();
		}
		TkGun.LOGGER.warn("[mechaniciancombat] blocked gun in offhand; moved to main hand or inventory, player={}",
				player.getName().getString());
	}

	private static void broadcast(MinecraftServer server, ServerPlayerEntity actor, TkGun.State state,
								  int ticks, float heat) {
		broadcast(server, actor, state, ticks, heat, state(actor).shotIndex);
	}

	private static void broadcast(MinecraftServer server, ServerPlayerEntity actor, TkGun.State state,
								  int ticks, float heat, int shotIndex) {
		PState st = state(actor);
		long now = actor.getWorld().getTime();
		int aimLockTicks = (int) Math.max(0, st.aimLockUntil - now);
		long dashEnd = st.dashUntil;
		int dashTicks = (int) Math.max(0, dashEnd - now);
		int heatLockTicks = (int) Math.max(0, st.overheatUntil - now);
		int armorCooldownTicks = (int) Math.max(0,
				st.armorDodgeCooldownUntil - now);
		boolean useModNativeRoll = !CombatRollHook.isInstalled()
				|| com.tk.gun.item.MechanicianUndersuitItem
						.isWearingFullSet(actor)
				|| TkGun.holdingGun(actor);
		int rollCooldownTicks = !TkGun.holdingGun(actor)
				&& armorCooldownTicks > 0
				? armorCooldownTicks
				: useModNativeRoll
						? (int) Math.max(0, st.fallbackRollReadyAt - now)
						: 0;
		boolean kineticSwordBoost = st.kineticSwordDodgeBoost;
		boolean kineticSwordDraft = st.kineticSwordDraft;
		boolean kineticSwordAccelerationAttack =
				st.kineticSwordAccelerationAttack;
		boolean kineticSwordRunJump = st.kineticSwordRunJump;
		int kineticSwordSpecial = st.kineticSwordSpecial;
		// "在装填窗口里吗" 跟着状态一起发：HUD 靠它显示"装填"，模型那边靠它知道弹夹正在插回去
		GunStatePayload payload = new GunStatePayload(actor.getId(), state.id, ticks, (int) heat, shotIndex,
				activeMag(st), now < st.reloadUntil,
				st.deployed && TkGun.holdingGun(actor), st.shotSeq,
				now < dashEnd || st.armorDodgeBoostActive || kineticSwordBoost,
				st.armorDodgeBoostActive, dashTicks, aimLockTicks,
				heatLockTicks, st.magAmmo,
				rollCooldownTicks,
				TkGun.magazineCapacity(actor, false),
				TkGun.magazineCapacity(actor, true),
				TkGun.definition(actor).maxShotIndex(),
				st.airborneIdle, st.meleeDashAttack, st.meleeReturning,
				st.meleeDashReturn, st.meleeReturnToRun, st.meleeHoldOver,
				st.skillJumpHovering, st.skillFallTailPose,
				kineticSwordBoost, kineticSwordDraft,
				kineticSwordAccelerationAttack, kineticSwordRunJump,
				kineticSwordSpecial, st.kineticSwordExLanded,
				st.kineticSwordExHitDealt,
				st.thunderHammerExHolding, st.thunderHammerExAttack,
				st.thunderHammerExReturning, st.thunderHammerExStage,
				st.heavyGunActive && TkGun.isHeavyCannon(actor.getOffHandStack()));
		sendToNearbyViewers(actor, actor.getPos(), payload);
	}

	public static int activeMag(PState st) {
		return st.deployed ? st.focusShots : st.mag;
	}

	public static int applyAirborneLandingDamageReduction(ServerPlayerEntity player, int rawDamage) {
		PState st = state(player);
		if (rawDamage <= 0 || st.airborneDisqualified || !player.isAlive()
				|| !TkGun.holdingGun(player) || isAirborneActionState(st.state)) {
			return rawDamage;
		}
		st.landingRollArmed = true;
		return Math.max(0, rawDamage / 2);
	}

	private static void setState(MinecraftServer server, ServerPlayerEntity player, TkGun.State state, int ticks) {
		PState st = state(player);
		long stateNow = player.getWorld().getTime();
		// **翻滚期间不许别的状态顶掉它**（用户 2026-10-17："解决翻滚状态时会被其他动作打断并影响该动画的问题"）。
		// 之前按 Z（进专注）或 F（装填）会直接把 ROLL 换成 AIM_FAST / RELOAD，rig 当场切走，翻滚动画只播一半。
		// 只放行两种：① 又是 ROLL（再滚一次刷新时长）；② ROLL 已经到点（`stateUntil` 过了）——
		// 状态机自己的收尾（IDLE / 翻滚后接快速架枪）都走这一条。
		// 2026-10-17 用户："滑铲会打断翻滚动画，调整为只有完成翻滚后才能够进行滑铲" ——
		// 恢复成"翻滚没播完不许换状态"（SLIDE 也不再放行）；滑铲的入口在下面自己判"翻滚已结束"。
		if (st.state == TkGun.State.ROLL && state != TkGun.State.ROLL && stateNow < st.stateUntil) {
			TkGun.LOGGER.info("[mechaniciancombat] 翻滚中 -> 忽略状态切换 {}（翻滚还剩 {} tick，先让动画播完）玩家={}",
					state, st.stateUntil - stateNow, player.getName().getString());
			return;
		}
		// 状态机每一次切换都打一行：自动化验证时不用猜——直接从服务端日志就能读出
		// "何时进了 Focus_ready / Focus_shooting / Focus_over_shooting / sliding / sliding_ready"。
		if (st.state != state) {
			TkGun.LOGGER.info("[mechaniciancombat] 状态 {} -> {} ({} ticks) 玩家={}",
					st.state, state, ticks, player.getName().getString());
		}
		st.meleeHitstopTicks = 0;
		st.meleeHitstopClaimedMask = 0;
		if (st.state == TkGun.State.MELEE
				&& st.kineticSwordSpecial >= TkGun.KINETIC_SWORD_SPECIAL_EX
				&& state != TkGun.State.MELEE) {
			// Any external state replacement must not leave the EX owner
			// gravity-disabled after leaving the authored airborne clip.
			player.setNoGravity(false);
			st.kineticSwordAttack = false;
			st.kineticSwordSpecial = 0;
			st.kineticSwordSpecialQueued = 0;
			st.kineticSwordExLanded = false;
			st.kineticSwordExLaunched = false;
			st.kineticSwordExApexReached = false;
			st.kineticSwordExHitDealt = false;
			st.kineticSwordExNoAscentBoost = false;
			st.kineticSwordEx3ImpactDone = false;
			clearKineticSwordExPulls(st);
			removeKineticSwordExGravity(player);
		}
		final boolean entering = st.state != state;
		st.state = state;
		if (state != TkGun.State.ROLL) {
			st.veritasRollLoop = false;
		}
		st.stateStarted = player.getWorld().getTime();
		st.stateUntil = ticks <= 0 ? 0 : st.stateStarted + ticks;
		if (state != TkGun.State.MELEE) {
			clearKineticSwordRunAttackInertia(st);
		}
		if (entering && ((state == TkGun.State.MELEE && !st.meleeReturning)
				|| (state.isMortar() && state != TkGun.State.MORTAR_OVER))) {
			st.meleeTurnYaw = player.getYaw();
		}
		if (entering && (state == TkGun.State.AIM || state == TkGun.State.AIM_FAST
				|| state == TkGun.State.AIM_ROLL || state == TkGun.State.AIM_SLIDE)) {
			int soundOffset = state == TkGun.State.AIM ? 6
					: (state == TkGun.State.AIM_FAST ? 2
							: (state == TkGun.State.AIM_ROLL
									&& st.shotIndex != TkGun.AIM_ROLL_SETTLE_SHOT_INDEX
									? CombatRollHook.ROLL_FAST_FOCUS_TICKS : 1));
			st.aimSoundAt = st.stateStarted + soundOffset;
		}
		if (state.isMortar()) {
			st.mortarSoundMask = 0;
			playMortarSounds(player, st, 0L);
		}
		broadcast(server, player, state, ticks, st.heat);
	}

	/**
	 * 把**当前状态原样再播一包**（动画不会重头播：客户端用的是同一份 RawAnimation 实例）。
	 *
	 * <p>用途：包里的字段变了、但状态没变的时候 —— 比如强化状态到点/中途收枪，
	 * `over` 位要立刻告诉客户端（否则得等 5 秒心跳，那期间扣扳机客户端还会按"连射"发包）。
	 */
	public static void rebroadcast(ServerPlayerEntity player) {
		MinecraftServer server = player.getServer();
		if (server == null) {
			return;
		}
		PState st = state(player);
		int left = st.stateUntil > 0
				? (int) Math.max(0, st.stateUntil - player.getWorld().getTime()) : 0;
		broadcast(server, player, st.state, left, st.heat, st.shotIndex);
	}

	public static void playSound(ServerPlayerEntity player, Identifier id, float volume, float pitch) {
		player.getServerWorld().playSound(null, player.getBlockPos(),
				SoundEvent.of(id), SoundCategory.PLAYERS, volume, pitch);
	}

	private record HitConfirmStamp(Identifier soundId, long worldTick) {
	}

	private static final Map<UUID, HitConfirmStamp> LAST_HIT_CONFIRM =
			new java.util.concurrent.ConcurrentHashMap<>();

	/**
	 * Sends a non-positional hit-confirmation sound (and optional reticle flash)
	 * directly to the attacking player so hits on distant targets are always
	 * clearly audible regardless of range. Coalesces duplicate sounds per tick.
	 */
	public static void sendHitConfirmation(ServerPlayerEntity player,
										   boolean showReticle,
										   Identifier soundId,
										   float volume,
										   float pitch) {
		if (player == null || player.getServerWorld() == null) {
			return;
		}
		Identifier effectiveSound = soundId;
		if (effectiveSound != null) {
			long now = player.getServerWorld().getTime();
			HitConfirmStamp previous = LAST_HIT_CONFIRM.get(player.getUuid());
			if (previous != null && previous.worldTick() == now
					&& effectiveSound.equals(previous.soundId())) {
				effectiveSound = null;
			} else {
				LAST_HIT_CONFIRM.put(player.getUuid(),
						new HitConfirmStamp(effectiveSound, now));
			}
		}
		if (!showReticle && effectiveSound == null) {
			return;
		}
		ServerPlayNetworking.send(player, new com.tk.gun.net.GunHitMarkerPayload(
				showReticle, effectiveSound, volume, pitch));
	}

	private static boolean isQuietStorm(ServerPlayerEntity player) {
		return TkGun.definition(player).id()
				.equals(TkGun.id("abyssal_ancient_cannon"));
	}

	private static Identifier emptySound(ServerPlayerEntity player) {
		return isQuietStorm(player) ? TkGun.SND_HEARTBEAT2 : TkGun.SND_DRY;
	}

	private static void handleBackpackAction(ServerPlayerEntity player,
			com.tk.gun.net.CombatBackpackFirePayload payload) {
		long now = player.getWorld().getTime();
		if (!com.tk.gun.item.BackpackUpgradeData.canUseLauncher(
				com.tk.gun.item.BackpackPlatform.stack(player))) {
			clearBackpackState(player);
			sendBackpackFireResult(player);
			return;
		}
		BackpackCharge state = backpackState(player, now);
		if (state(player).state.isMortar()) {
			syncBackpackStatus(player, state, now);
			sendBackpackFireResult(player);
			return;
		}
		updateBackpackAim(player, state,
				payload.cameraX(), payload.cameraY(), payload.cameraZ(),
				payload.cameraYaw(), payload.cameraPitch(),
				payload.halfHorizontalTan(), payload.halfVerticalTan(), now);
		if (state.launcherType
				== com.tk.gun.item.BackpackUpgradeData.LauncherType.BATTLE_BANNER) {
			handleWarBannerAction(player, state, now);
			return;
		}
		if (state.launcherType
				== com.tk.gun.item.BackpackUpgradeData.LauncherType.JUMP_THRUSTER) {
			syncBackpackStatus(player, state, now);
			sendBackpackFireResult(player);
			return;
		}
		if (state.launcherType
				== com.tk.gun.item.BackpackUpgradeData.LauncherType.AUTO) {
			toggleAutoBackpack(player, state, payload, now);
			return;
		}
		if (now < state.cooldownUntil) {
			syncBackpackStatus(player, state, now);
			sendBackpackFireResult(player);
			return;
		}
		if (state.launcherType
				== com.tk.gun.item.BackpackUpgradeData.LauncherType.SUMMON_ANTENNA) {
			handleSummonAntennaAction(player, state, payload, now);
			return;
		}
		if (com.tk.gun.item.BackpackLauncherRules.isTridentLike(
				com.tk.gun.item.BackpackAmmoData.stored(player))) {
			if (state.charges <= 0) {
				syncBackpackStatus(player, state, now);
				sendBackpackFireResult(player);
			} else {
				clearBackpackMarker(player, state, now);
				launchBackpackProjectile(player, payload, null, state);
			}
			return;
		}
		LivingEntity target = activeBackpackTarget(player, state, now);
		if (target == null) {
			markBackpackTarget(player, state, payload);
		} else if (state.charges <= 0) {
			syncBackpackStatus(player, state, now);
			sendBackpackFireResult(player);
		} else {
			launchBackpackProjectile(player, payload, target, state);
		}
	}

	private static void handleWarBannerAction(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		PState skillState = state(player);
		if (hasActiveWarBanner(player)) {
			dismissWarBanner(player);
			syncBackpackStatus(player, state, now);
			return;
		}
		boolean kineticSwordAttacking = TkGun.isKineticSword(player)
				&& skillState.state == TkGun.State.MELEE;
		boolean castStateAllowed = !TkGun.holdingGun(player)
				|| (skillState.state == TkGun.State.IDLE
						&& !skillState.deployed
						&& !skillState.airborneIdle
						&& !player.isUsingItem()
						&& !player.isSneaking());
		if (!player.isOnGround() || kineticSwordAttacking
				|| !castStateAllowed
				|| SoulAnchorSkillService.isActive(player)
				|| now < skillState.battleBannerCastUntil
				|| player.getItemCooldownManager().isCoolingDown(WAR_BANNER)) {
			syncBackpackStatus(player, state, now);
			return;
		}
		skillState.battleBannerCastStarted = now;
		skillState.battleBannerCastUntil = now + WAR_BANNER_SKILL_TICKS;
		skillState.battleBannerGunHeld = TkGun.holdingGun(player);
		skillState.battleBannerCastYaw = player.getYaw();
		skillState.battleBannerSoundMask = 0;
		WAR_BANNER_ANCHORS.remove(player.getUuid());
		if (skillState.battleBannerGunHeld) {
			GunStateMachine.clearDash(player);
			skillState.dashUntil = 0L;
			skillState.speedBoostUntil = 0L;
			skillState.dashSyncActive = false;
			player.setSprinting(false);
			applyWarBannerCastMovement(player, true);
		}
		com.tk.gun.net.WarBannerSkillPayload payload =
				new com.tk.gun.net.WarBannerSkillPayload(
						player.getId(), now, WAR_BANNER_SKILL_TICKS,
						TkGun.holdingGun(player));
		sendToNearbyViewers(player, player.getPos(), payload);
		syncBackpackStatus(player, state, now);
	}

	public static boolean deployHunterTurret(ServerPlayerEntity player,
			ItemStack stack) {
		if (player == null || stack == null || stack.isEmpty()
				|| HUNTER_SPEAR == null || !stack.isOf(HUNTER_SPEAR)
				|| !player.isAlive() || player.isSpectator()
				|| !player.isOnGround()) {
			return false;
		}
		PState st = state(player);
		long now = player.getWorld().getTime();
		if (now < st.hunterSpearDeployUntil
				|| now < st.battleBannerCastUntil
				|| st.state.isMortar()
				|| st.deployed
				|| activeHunterTurretCount(player)
						>= MAX_HUNTER_TURRETS) {
			return false;
		}
		st.hunterSpearDeployStarted = now;
		st.hunterSpearDeployUntil = now + HUNTER_SPEAR_SKILL_TICKS;
		st.hunterSpearDeployYaw = player.getYaw();
		st.hunterSpearSoundMask = 0;
		HUNTER_SPEAR_ANCHORS.remove(player.getUuid());
		applyHunterSpearDeploySlow(player, true);
		playHunterSpearDeploySound(player, 0);
		st.hunterSpearSoundMask |= 1;
		com.tk.gun.net.HunterSpearSkillPayload payload =
				new com.tk.gun.net.HunterSpearSkillPayload(
						player.getId(), now, HUNTER_SPEAR_SKILL_TICKS);
		sendToNearbyViewers(player, player.getPos(), payload);
		TkGun.LOGGER.info(
				"[mechaniciancombat] hunter spear deployment started player={} yaw={}",
				player.getName().getString(), player.getYaw());
		return true;
	}

	private static void tickHunterSpearDeploy(ServerPlayerEntity player,
			PState st, long now) {
		if (st.hunterSpearDeployStarted <= 0L) {
			return;
		}
		applyHunterSpearDeploySlow(player, true);
		int elapsed = (int) (now - st.hunterSpearDeployStarted);
		for (int i = 0; i < HUNTER_SPEAR_SOUND_TICKS.length; i++) {
			int bit = 1 << i;
			if ((st.hunterSpearSoundMask & bit) == 0
					&& elapsed >= HUNTER_SPEAR_SOUND_TICKS[i]) {
				st.hunterSpearSoundMask |= bit;
				playHunterSpearDeploySound(player, i);
			}
		}
		if (now < st.hunterSpearDeployUntil) {
			return;
		}
		float yaw = st.hunterSpearDeployYaw;
		st.hunterSpearDeployStarted = 0L;
		st.hunterSpearDeployUntil = 0L;
		st.hunterSpearDeployYaw = 0.0F;
		st.hunterSpearSoundMask = 0;
		applyHunterSpearDeploySlow(player, false);
		if (!(player.getWorld() instanceof ServerWorld world)) {
			return;
		}
		HunterSpearAnchor anchor =
				HUNTER_SPEAR_ANCHORS.remove(player.getUuid());
		boolean anchorValid = anchor != null
				&& now - anchor.updatedAt() <= 5L;
		Vec3d requested = anchorValid
				? new Vec3d(anchor.x(), anchor.y(), anchor.z())
				: player.getPos().add(
						player.getRotationVec(1.0F).multiply(2.0D));
		Vec3d ground = projectWarBannerLocatorToGround(
				player, world, requested);
		com.tk.gun.entity.HunterTurretEntity turret =
				new com.tk.gun.entity.HunterTurretEntity(
						HUNTER_TURRET_ENTITY, world);
		turret.setOwnerUuid(player.getUuid());
		turret.refreshPositionAndAngles(
				ground.x, ground.y, ground.z, 0.0F, 0.0F);
		if (world.spawnEntity(turret)) {
			hunterTurretIds(player.getUuid()).add(turret.getUuid());
			TkGun.LOGGER.info(
					"[mechaniciancombat] hunter turret spawned at {} owner={}",
					ground, player.getName().getString());
		} else {
			giveOrDropHunterSpear(player, ground);
		}
	}

	private static void handleHunterSpearAnchor(ServerPlayerEntity player,
			com.tk.gun.net.HunterSpearAnchorPayload payload) {
		long now = player.getWorld().getTime();
		PState st = state(player);
		if (st.hunterSpearDeployStarted <= 0L
				|| now >= st.hunterSpearDeployUntil
				|| !Double.isFinite(payload.x())
				|| !Double.isFinite(payload.y())
				|| !Double.isFinite(payload.z())
				|| !Float.isFinite(payload.yaw())) {
			return;
		}
		Vec3d marker = new Vec3d(payload.x(), payload.y(), payload.z());
		if (marker.squaredDistanceTo(player.getPos()) > 36.0D) {
			return;
		}
		HUNTER_SPEAR_ANCHORS.put(player.getUuid(),
				new HunterSpearAnchor(marker.x, marker.y, marker.z,
						payload.yaw(), now));
	}

	private static Set<UUID> hunterTurretIds(UUID ownerUuid) {
		return HUNTER_TURRETS.computeIfAbsent(
				ownerUuid, ignored -> new HashSet<>());
	}

	private static int activeHunterTurretCount(
			ServerPlayerEntity player) {
		Set<UUID> ids = hunterTurretIds(player.getUuid());
		for (UUID entityId : new ArrayList<>(ids)) {
			Entity entity = player.getServerWorld().getEntity(entityId);
			if (!(entity
					instanceof com.tk.gun.entity.HunterTurretEntity turret)
					|| !turret.isAlive()) {
				ids.remove(entityId);
				continue;
			}
			if (player.squaredDistanceTo(turret) > 225.0D) {
				ids.remove(entityId);
				turret.finishAndReturn("owner left range");
			}
		}
		for (Entity entity : player.getServerWorld().iterateEntities()) {
			if (entity instanceof com.tk.gun.entity.HunterTurretEntity turret
					&& player.getUuid().equals(turret.getOwnerUuid())
					&& turret.isAlive()) {
				ids.add(turret.getUuid());
			}
		}
		if (ids.isEmpty()) {
			HUNTER_TURRETS.remove(player.getUuid());
		}
		return ids.size();
	}

	public static void onHunterTurretFinished(
			com.tk.gun.entity.HunterTurretEntity turret) {
		if (!(turret.getWorld() instanceof ServerWorld world)
				|| turret.getOwnerUuid() == null) {
			return;
		}
		Set<UUID> ownerTurrets =
				HUNTER_TURRETS.get(turret.getOwnerUuid());
		if (ownerTurrets != null) {
			ownerTurrets.remove(turret.getUuid());
			if (ownerTurrets.isEmpty()) {
				HUNTER_TURRETS.remove(turret.getOwnerUuid());
			}
		}
		ServerPlayerEntity owner = world.getServer().getPlayerManager()
				.getPlayer(turret.getOwnerUuid());
		Vec3d origin = turret.getPos().add(0.0D, 1.0D, 0.0D);
		if (owner == null) {
			if (HUNTER_SPEAR != null) {
				world.spawnEntity(new ItemEntity(
						world, origin.x, origin.y, origin.z,
						new ItemStack(HUNTER_SPEAR)));
			}
			return;
		}
		ItemStack spear = new ItemStack(HUNTER_SPEAR);
		com.tk.gun.entity.HunterSpearReturnEntity returning =
				new com.tk.gun.entity.HunterSpearReturnEntity(
						HUNTER_SPEAR_RETURN_ENTITY, world, owner, spear);
		returning.refreshPositionAndAngles(
				origin.x, origin.y, origin.z, 0.0F, 0.0F);
		Vec3d direction = owner.getEyePos().subtract(origin);
		if (direction.lengthSquared() > 1.0E-6D) {
			returning.setVelocity(direction.normalize().multiply(1.5D));
		}
		world.spawnEntity(returning);
		world.playSound(null, turret.getBlockPos(),
				SoundEvents.ITEM_TRIDENT_RETURN, SoundCategory.PLAYERS,
				1.0F, 1.0F);
	}

	private static void cleanupHunterSpearForPlayer(
			ServerPlayerEntity player) {
		HUNTER_SPEAR_ANCHORS.remove(player.getUuid());
		applyHunterSpearDeploySlow(player, false);
		PState st = STATES.get(player.getUuid());
		if (st != null) {
			if (st.hunterSpearDeployStarted > 0L && HUNTER_SPEAR != null) {
				player.dropItem(new ItemStack(HUNTER_SPEAR), false);
			}
			st.hunterSpearDeployStarted = 0L;
			st.hunterSpearDeployUntil = 0L;
			st.hunterSpearDeployYaw = 0.0F;
			st.hunterSpearSoundMask = 0;
		}
		// Leave an already deployed turret in the saved world. Its owner UUID is
		// stored on the entity, and HUNTER_TURRETS is only an in-memory lookup.
		// Removing it here caused the turret to be discarded before the world
		// could save it when the player quit and rejoined.
	}

	private static void playHunterSpearDeploySound(
			ServerPlayerEntity player, int index) {
		switch (index) {
			case 0, 4 -> playMeleeSound(
					player, "double_axe_swing01", 1.0F, 1.0F);
			case 1 -> playSound(player, TkGun.SND_SKILL_SPARK, 1.0F, 1.0F);
			case 2 -> playSound(player, TkGun.SND_HUNTER_MECH3, 1.0F, 1.0F);
			case 3 -> playSound(
					player, TkGun.SND_VERITAS_FOCUS_EMPTY, 0.7F, 1.0F);
			default -> {
			}
		}
	}

	private static void giveOrDropHunterSpear(ServerPlayerEntity player,
			Vec3d position) {
		if (HUNTER_SPEAR == null) {
			return;
		}
		ItemStack spear = new ItemStack(HUNTER_SPEAR);
		if (!player.getInventory().insertStack(spear)) {
			player.dropItem(spear, false);
		}
	}

	private static void applyHunterSpearDeploySlow(
			ServerPlayerEntity player, boolean active) {
		EntityAttributeInstance speed =
				player.getAttributeInstance(
						EntityAttributes.GENERIC_MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		boolean present =
				speed.getModifier(HUNTER_SPEAR_DEPLOY_SLOW) != null;
		if (active && !present) {
			speed.addTemporaryModifier(new EntityAttributeModifier(
					HUNTER_SPEAR_DEPLOY_SLOW, -0.5D,
					EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else if (!active && present) {
			speed.removeModifier(HUNTER_SPEAR_DEPLOY_SLOW);
		}
	}

	private static void tickWarBannerCast(ServerPlayerEntity player,
			PState st, long now) {
		if (st.battleBannerCastStarted <= 0L) {
			return;
		}
		int elapsed = (int) (now - st.battleBannerCastStarted);
		if (st.battleBannerGunHeld) {
			applyWarBannerCastMovement(player, true);
			player.setSprinting(false);
		}
		for (int index = 0; index < WAR_BANNER_SOUND_TICKS.length; index++) {
			int bit = 1 << index;
			if ((st.battleBannerSoundMask & bit) != 0
					|| elapsed < WAR_BANNER_SOUND_TICKS[index]) {
				continue;
			}
			st.battleBannerSoundMask |= bit;
			String key = WAR_BANNER_SOUND_KEYS[index];
			if (playMeleeSound(player, key, 1.0F, 1.0F)) {
				TkGun.LOGGER.info(
						"[mechaniciancombat] War Banner cast sound {} at {} tick player={}",
						key, elapsed, player.getName().getString());
			}
		}
		if (now < st.battleBannerCastUntil) {
			return;
		}
		st.battleBannerCastStarted = 0L;
		st.battleBannerCastUntil = 0L;
		st.battleBannerGunHeld = false;
		st.battleBannerSoundMask = 0;
		float bannerFacingYaw = st.battleBannerCastYaw;
		st.battleBannerCastYaw = 0.0F;
		applyWarBannerCastMovement(player, false);
		if (!(player.getWorld() instanceof ServerWorld world)) {
			return;
		}
		BackpackCharge backpack = backpackState(player, now);
		WarBannerAnchor anchor = WAR_BANNER_ANCHORS.remove(player.getUuid());
		boolean anchorValid = anchor != null
				&& now - anchor.updatedAt() <= 5L;
		float cameraYaw = anchorValid
				? anchor.cameraYaw()
				: backpack.aimUpdatedAt >= 0L
						&& now - backpack.aimUpdatedAt <= 4L
						? (float) backpack.aimYaw : player.getYaw();
		Vec3d locator = anchorValid
				? projectWarBannerLocatorToGround(player, world,
						new Vec3d(anchor.x(), anchor.y(), anchor.z()))
				: warBannerGroundLocatorPosition(player, world, cameraYaw);
		WarBannerEntity banner = new WarBannerEntity(WAR_BANNER_ENTITY, world);
		banner.setOwnerUuid(player.getUuid());
		Vec3d spawn = locator.subtract(
				0.0D, WarBannerEntity.LOCATOR_HEIGHT, 0.0D);
		float bannerYaw = yawFacingFromNorthSide(
				Vec3d.fromPolar(0.0F, bannerFacingYaw));
		banner.refreshPositionAndAngles(spawn.x, spawn.y, spawn.z,
				bannerYaw, 0.0F);
		banner.setVisualYaw(bannerYaw);
		if (world.spawnEntity(banner)) {
			WAR_BANNERS.put(player.getUuid(), banner.getUuid());
			placeWarBannerLight(world, banner.getUuid(), locator);
			damageWarBannerArrival(player, world, locator);
			TkGun.LOGGER.info(
					"[mechaniciancombat] War Banner spawned at {} locator={} yaw={} player={}",
					spawn, locator, bannerYaw,
					player.getName().getString());
		}
	}

	private static float yawFacingFromNorthSide(Vec3d desiredNorth) {
		// 战旗模型 P2: locator=(0,0,0), N_side=(0,0,-8). The renderer's
		// standard 180-degree entity transform maps that local -Z to world forward.
		return (float) Math.toDegrees(Math.atan2(
				-desiredNorth.x, desiredNorth.z));
	}

	private static void applyWarBannerCastMovement(
			ServerPlayerEntity player, boolean active) {
		EntityAttributeInstance speed =
				player.getAttributeInstance(EntityAttributes.GENERIC_MOVEMENT_SPEED);
		if (speed != null
				&& speed.getModifier(WAR_BANNER_CAST_SLOW) != null) {
			// Remove the previous movement-slow implementation. Stopping the
			// player is handled below; movement speed must keep driving vanilla
			// FOV normally so the explicit banner pull-out is the only zoom.
			speed.removeModifier(WAR_BANNER_CAST_SLOW);
		}
		EntityAttributeInstance jump =
				player.getAttributeInstance(EntityAttributes.GENERIC_JUMP_STRENGTH);
		if (jump != null) {
			boolean has = jump.getModifier(WAR_BANNER_CAST_NO_JUMP) != null;
			if (active && !has) {
				jump.addTemporaryModifier(new EntityAttributeModifier(
						WAR_BANNER_CAST_NO_JUMP, -1.0D,
						EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			} else if (!active && has) {
				jump.removeModifier(WAR_BANNER_CAST_NO_JUMP);
			}
		}
		if (active) {
			player.setSprinting(false);
			player.forwardSpeed = 0.0F;
			player.sidewaysSpeed = 0.0F;
			Vec3d velocity = player.getVelocity();
			player.setVelocity(0.0D, velocity.y, 0.0D);
		}
	}

	private static void damageWarBannerArrival(ServerPlayerEntity owner,
			ServerWorld world, Vec3d center) {
		for (LivingEntity target : world.getEntitiesByClass(
				LivingEntity.class,
				new net.minecraft.util.math.Box(
						center.x - WAR_BANNER_IMPACT_RADIUS,
						center.y - WAR_BANNER_IMPACT_RADIUS,
						center.z - WAR_BANNER_IMPACT_RADIUS,
						center.x + WAR_BANNER_IMPACT_RADIUS,
						center.y + WAR_BANNER_IMPACT_RADIUS,
						center.z + WAR_BANNER_IMPACT_RADIUS),
				thisTarget -> thisTarget.isAlive() && !thisTarget.isSpectator())) {
			if (target == owner || isWarBannerFriendly(target, owner)
					|| target.getBoundingBox().getCenter().squaredDistanceTo(center)
							> WAR_BANNER_IMPACT_RADIUS * WAR_BANNER_IMPACT_RADIUS) {
				continue;
			}
			target.damage(owner.getDamageSources().playerAttack(owner), 5.0F);
			if (target instanceof ServerPlayerEntity targetPlayer
					&& isDodgeOrDashKnockbackImmune(targetPlayer)) {
				continue;
			}
			Vec3d away = target.getPos().subtract(center);
			Vec3d horizontal = new Vec3d(away.x, 0.0D, away.z);
			if (horizontal.lengthSquared() < 1.0E-6D) {
				horizontal = Vec3d.fromPolar(0.0F, owner.getYaw());
			}
			Vec3d direction = horizontal.normalize();
			double perTick = WAR_BANNER_KNOCKBACK_DISTANCE
					/ WAR_BANNER_KNOCKBACK_TICKS;
			target.setVelocity(
					direction.x * perTick, 0.0D, direction.z * perTick);
			target.velocityModified = true;
			WAR_BANNER_KNOCKBACKS.put(target.getUuid(),
					new BannerKnockback(target.getUuid(), direction,
							WAR_BANNER_KNOCKBACK_TICKS - 1));
		}
	}

	public static boolean isDodgeOrDashKnockbackImmune(ServerPlayerEntity player) {
		if (player == null || !player.isAlive() || player.getWorld() == null) {
			return false;
		}
		PState st = STATES.get(player.getUuid());
		return GunStateMachine.isDodgeOrDashKnockbackImmune(
				st, player.getWorld().getTime());
	}

	private static boolean isWarBannerFriendly(
			LivingEntity target, ServerPlayerEntity owner) {
		if (CombatTargeting.isFriendlyTo(target, owner)) {
			return true;
		}
		if (target instanceof TameableEntity pet
				&& owner.getUuid().equals(pet.getOwnerUuid())) {
			return true;
		}
		return target instanceof com.tk.gun.entity.MoltenGolemEntity golem
				&& golem.isOwner(owner);
	}

	private static void tickWarBannerKnockbacks(MinecraftServer server) {
		Iterator<Map.Entry<UUID, BannerKnockback>> iterator =
				WAR_BANNER_KNOCKBACKS.entrySet().iterator();
		while (iterator.hasNext()) {
			BannerKnockback knockback = iterator.next().getValue();
			Entity entity = null;
			for (ServerWorld world : server.getWorlds()) {
				entity = world.getEntity(knockback.targetUuid);
				if (entity != null) {
					break;
				}
			}
			if (!(entity instanceof LivingEntity living)
					|| !living.isAlive() || knockback.remainingTicks <= 0) {
				iterator.remove();
				continue;
			}
			double perTick = WAR_BANNER_KNOCKBACK_DISTANCE
					/ WAR_BANNER_KNOCKBACK_TICKS;
			living.setVelocity(knockback.direction.x * perTick, 0.0D,
					knockback.direction.z * perTick);
			living.velocityModified = true;
			knockback.remainingTicks--;
		}
	}

	private static Vec3d warBannerGroundLocatorPosition(
			ServerPlayerEntity player, ServerWorld world, float cameraYaw) {
		double yaw = Math.toRadians(cameraYaw);
		Vec3d forward = new Vec3d(-Math.sin(yaw), 0.0D, Math.cos(yaw));
		Vec3d right = new Vec3d(-Math.cos(yaw), 0.0D, -Math.sin(yaw));
		// Tail-frame locator from the updated body -> flag hierarchy:
		// right=0.278125, forward=0.993125, height=0.893125 blocks.
		Vec3d handLocator = player.getPos()
				.add(right.multiply(0.278125D))
				.add(forward.multiply(0.993125D))
				.add(0.0D, 0.893125D, 0.0D);
		return projectWarBannerLocatorToGround(player, world, handLocator);
	}

	private static Vec3d projectWarBannerLocatorToGround(
			ServerPlayerEntity player, ServerWorld world, Vec3d locator) {
		int blockX = net.minecraft.util.math.MathHelper.floor(locator.x);
		int blockZ = net.minecraft.util.math.MathHelper.floor(locator.z);
		int startY = net.minecraft.util.math.MathHelper.floor(
				player.getY() + 1.0D);
		int endY = net.minecraft.util.math.MathHelper.floor(Math.min(
				player.getY(), locator.y) - 6.0D);
		double groundY = player.getY();
		for (int blockY = startY; blockY >= endY; blockY--) {
			BlockPos pos = new BlockPos(blockX, blockY, blockZ);
			BlockState state = world.getBlockState(pos);
			var shape = state.getCollisionShape(world, pos);
			if (shape.isEmpty()) {
				continue;
			}
			groundY = pos.getY()
					+ shape.getMax(net.minecraft.util.math.Direction.Axis.Y);
			break;
		}
		return new Vec3d(locator.x, groundY, locator.z);
	}

	private static void handleWarBannerAnchor(ServerPlayerEntity player,
			com.tk.gun.net.WarBannerAnchorPayload payload) {
		long now = player.getWorld().getTime();
		PState st = state(player);
		if (st.battleBannerCastStarted <= 0L
				|| now >= st.battleBannerCastUntil
				|| !Double.isFinite(payload.x())
				|| !Double.isFinite(payload.y())
				|| !Double.isFinite(payload.z())
				|| !Float.isFinite(payload.cameraYaw())) {
			return;
		}
		Vec3d locator = new Vec3d(payload.x(), payload.y(), payload.z());
		if (locator.squaredDistanceTo(player.getPos()) > 16.0D) {
			return;
		}
		WAR_BANNER_ANCHORS.put(player.getUuid(),
				new WarBannerAnchor(payload.x(), payload.y(), payload.z(),
						payload.cameraYaw(), now));
	}

	private static boolean hasActiveWarBanner(ServerPlayerEntity player) {
		UUID entityUuid = WAR_BANNERS.get(player.getUuid());
		if (entityUuid == null) {
			return false;
		}
		Entity banner = player.getServerWorld().getEntity(entityUuid);
		if (banner instanceof WarBannerEntity && banner.isAlive()) {
			return true;
		}
		WAR_BANNERS.remove(player.getUuid());
		return false;
	}

	/**
	 * Last-resort banner totem. Vanilla hands are resolved before this is
	 * called, and the chest Guardian Totem settles earlier in ALLOW_DEATH.
	 * Overlapping banners are sorted by their owner's distance to the fallen
	 * player, as required by the aura priority rule.
	 */
	public static boolean tryUseBannerTotem(ServerPlayerEntity fallen,
			DamageSource source) {
		if (source.isIn(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		MinecraftServer server = fallen.getServer();
		if (server == null) {
			return false;
		}
		Vec3d deathPosition = fallen.getPos();
		List<BannerTotemCandidate> candidates = new ArrayList<>();
		for (Map.Entry<UUID, UUID> entry : WAR_BANNERS.entrySet()) {
			ServerPlayerEntity owner = server.getPlayerManager()
					.getPlayer(entry.getKey());
			if (owner == null
					|| owner.getServerWorld() != fallen.getServerWorld()
					|| !com.tk.gun.item.BackpackLauncherRules
							.isBattleBannerInstalled(owner)
					|| !com.tk.gun.item.ArmorUpgradeData.hasWardenSkill(
							owner,
							com.tk.gun.item.ArmorUpgradeData.WardenSkill.IMMORTAL_LEGION)) {
				continue;
			}
			Entity entity = owner.getServerWorld().getEntity(entry.getValue());
			if (!(entity instanceof WarBannerEntity banner)
					|| !banner.isAlive()) {
				continue;
			}
			Vec3d center = new Vec3d(
					banner.getX(), banner.getY()
							+ WarBannerEntity.LOCATOR_HEIGHT,
					banner.getZ());
			if (fallen.getPos().squaredDistanceTo(center)
					> WarBannerEntity.AURA_RADIUS
							* WarBannerEntity.AURA_RADIUS) {
				continue;
			}
			ItemStack stored =
					com.tk.gun.item.BackpackAmmoData.stored(owner);
			if (stored.isEmpty() || !stored.isOf(Items.TOTEM_OF_UNDYING)) {
				continue;
			}
			candidates.add(new BannerTotemCandidate(
					owner, deathPosition.squaredDistanceTo(owner.getPos())));
		}
		candidates.sort(java.util.Comparator.comparingDouble(
				BannerTotemCandidate::ownerDistanceSquared));
		for (BannerTotemCandidate candidate : candidates) {
			if (!com.tk.gun.item.BackpackAmmoData.consumeOne(
					candidate.owner())) {
				continue;
			}
			ServerPlayerEntity owner = candidate.owner();
			fallen.setHealth(1.0F);
			fallen.clearStatusEffects();
			fallen.addStatusEffect(new StatusEffectInstance(
					StatusEffects.ABSORPTION, 100, 1));
			fallen.addStatusEffect(new StatusEffectInstance(
					StatusEffects.REGENERATION, 900, 1));
			fallen.addStatusEffect(new StatusEffectInstance(
					StatusEffects.FIRE_RESISTANCE, 800, 0));
			ServerWorld world = fallen.getServerWorld();
			world.sendEntityStatus(fallen, (byte) 35);
			world.playSound(null, fallen.getX(), fallen.getY(),
					fallen.getZ(), SoundEvents.ITEM_TOTEM_USE,
					SoundCategory.PLAYERS, 1.0F, 1.0F);
			fallen.sendMessage(net.minecraft.text.Text.translatable(
					"message.mechaniciancombat.banner_totem_saved",
					owner.getName()), true);
			TkGun.LOGGER.info(
					"[mechaniciancombat] 战旗复活图腾触发 持有者={} 死亡玩家={}",
					owner.getName().getString(),
					fallen.getName().getString());
			return true;
		}
		return false;
	}

	private static void dismissWarBanner(ServerPlayerEntity player) {
		UUID entityUuid = WAR_BANNERS.remove(player.getUuid());
		WAR_BANNER_DAMAGE_COUNTS.remove(player.getUuid());
		if (entityUuid != null
				&& player.getServerWorld().getEntity(entityUuid)
						instanceof WarBannerEntity banner) {
			removeWarBannerLight(banner.getUuid());
			banner.discard();
		}
		player.getItemCooldownManager().set(
				WAR_BANNER, WAR_BANNER_COOLDOWN_TICKS);
	}

	private static void afterWarBannerOwnerDamage(LivingEntity target,
			DamageSource source, float baseDamage, float damageTaken,
			boolean blocked) {
		if (blocked || damageTaken <= 0.0F
				|| !(source.getAttacker() instanceof ServerPlayerEntity player)
				|| target == player) {
			return;
		}
		UUID bannerUuid = WAR_BANNERS.get(player.getUuid());
		Entity entity = bannerUuid == null ? null
				: player.getServerWorld().getEntity(bannerUuid);
		if (!(entity instanceof WarBannerEntity banner)
				|| !banner.isAlive() || !banner.isOwnerAuraActive()
				|| !com.tk.gun.item.ArmorUpgradeData.hasWardenSkill(
						player,
						com.tk.gun.item.ArmorUpgradeData.WardenSkill.CHARGED_BANNER)) {
			WAR_BANNER_DAMAGE_COUNTS.remove(player.getUuid());
			return;
		}
		int count = WAR_BANNER_DAMAGE_COUNTS.getOrDefault(
				player.getUuid(), 0) + 1;
		if (count < 2) {
			WAR_BANNER_DAMAGE_COUNTS.put(player.getUuid(), count);
			return;
		}
		WAR_BANNER_DAMAGE_COUNTS.put(player.getUuid(), 0);
		float absorption = player.getAbsorptionAmount();
		if (absorption >= 8.0F) {
			return;
		}
		float desired = Math.min(8.0F, absorption + 1.0F);
		int duration = Math.max(1, banner.remainingLifetimeTicks());
		StatusEffectInstance existing =
				player.getStatusEffect(StatusEffects.ABSORPTION);
		int requiredAmplifier = desired > 4.0F ? 1 : 0;
		if (existing == null || existing.getAmplifier() < requiredAmplifier) {
			player.addStatusEffect(new StatusEffectInstance(
					StatusEffects.ABSORPTION,
					duration,
					requiredAmplifier, true, false, true));
		}
		player.setAbsorptionAmount(desired);
	}

	public static void onWarBannerExpired(WarBannerEntity banner) {
		UUID ownerUuid = banner.getOwnerUuid();
		if (ownerUuid == null || !(banner.getWorld() instanceof ServerWorld world)) {
			return;
		}
		removeWarBannerLight(banner.getUuid());
		WAR_BANNER_DAMAGE_COUNTS.remove(ownerUuid);
		UUID current = WAR_BANNERS.get(ownerUuid);
		if (current != null && current.equals(banner.getUuid())) {
			WAR_BANNERS.remove(ownerUuid);
		}
		ServerPlayerEntity owner = world.getServer().getPlayerManager()
				.getPlayer(ownerUuid);
		if (owner != null) {
			owner.getItemCooldownManager().set(
					WAR_BANNER, WAR_BANNER_COOLDOWN_TICKS);
			long now = owner.getWorld().getTime();
			syncBackpackStatus(owner, backpackState(owner, now), now);
		}
	}

	public static void clearWarBannerForPlayer(ServerPlayerEntity player) {
		if (player != null) {
			cleanupWarBannerForPlayer(player);
		}
	}

	private static void cleanupWarBannerForPlayer(ServerPlayerEntity player) {
		UUID bannerUuid = WAR_BANNERS.remove(player.getUuid());
		WAR_BANNER_DAMAGE_COUNTS.remove(player.getUuid());
		if (bannerUuid != null
				&& player.getServerWorld().getEntity(bannerUuid)
				instanceof WarBannerEntity banner) {
			removeWarBannerLight(banner.getUuid());
			banner.discard();
		}
		WAR_BANNER_ANCHORS.remove(player.getUuid());
		PState st = STATES.get(player.getUuid());
		if (st != null) {
			st.battleBannerCastStarted = 0L;
			st.battleBannerCastUntil = 0L;
			st.battleBannerGunHeld = false;
			st.battleBannerCastYaw = 0.0F;
			st.battleBannerSoundMask = 0;
		}
		applyWarBannerCastMovement(player, false);
	}

	private static void placeWarBannerLight(ServerWorld world, UUID bannerUuid,
			Vec3d locator) {
		BlockPos origin = BlockPos.ofFloored(
				locator.x, locator.y + 0.5D, locator.z);
		for (int offset = 0; offset < 3; offset++) {
			BlockPos pos = origin.up(offset);
			BlockState previous = world.getBlockState(pos);
			if (!previous.isAir() && !previous.isReplaceable()) {
				continue;
			}
			BlockState light = Blocks.LIGHT.getDefaultState()
					.with(LightBlock.LEVEL_15, 15);
			if (world.setBlockState(pos, light, Block.NOTIFY_ALL)) {
				WAR_BANNER_LIGHTS.put(bannerUuid,
						new WarBannerLight(world, pos, previous, light));
			}
			return;
		}
	}

	private static void tickWarBannerLights(MinecraftServer server) {
		Iterator<Map.Entry<UUID, WarBannerLight>> iterator =
				WAR_BANNER_LIGHTS.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<UUID, WarBannerLight> entry = iterator.next();
			WarBannerLight light = entry.getValue();
			if (light.world().getEntity(entry.getKey())
					instanceof WarBannerEntity banner
					&& banner.isAlive()) {
				continue;
			}
			restoreWarBannerLight(light);
			iterator.remove();
		}
	}

	private static void removeWarBannerLight(UUID bannerUuid) {
		WarBannerLight light = WAR_BANNER_LIGHTS.remove(bannerUuid);
		if (light != null) {
			restoreWarBannerLight(light);
		}
	}

	private static void restoreWarBannerLight(WarBannerLight light) {
		if (light.world().getBlockState(light.pos()).equals(light.placed())) {
			light.world().setBlockState(
					light.pos(), light.previous(), Block.NOTIFY_ALL);
		}
	}

	private static void removeAllWarBannerLights() {
		for (WarBannerLight light : WAR_BANNER_LIGHTS.values()) {
			restoreWarBannerLight(light);
		}
		WAR_BANNER_LIGHTS.clear();
	}

	private static int missileBoxMaxTargets(ServerPlayerEntity player) {
		int capacity = com.tk.gun.item.ArmorUpgradeData
				.striderMissileCapacity(player);
		return Math.max(0, Math.min(MISSILE_BOX_MAX_TARGETS, capacity));
	}

	private static int missileBoxRechargeTicks(ServerPlayerEntity player) {
		return Math.max(1, com.tk.gun.item.ArmorUpgradeData
				.striderMissileRechargeTicks(player));
	}

	public static void syncMissileBoxCap(ServerPlayerEntity player,
			boolean refillIfReady) {
		if (player == null) {
			return;
		}
		long now = player.getWorld().getTime();
		ItemStack backpack = com.tk.gun.item.BackpackPlatform.stack(player);
		if (!com.tk.gun.item.BackpackUpgradeData.canUseMissileBox(backpack)) {
			clearMissileState(player);
			BackpackCharge state = BACKPACK_STATES.get(player.getUuid());
			if (state != null) {
				syncBackpackStatus(player, state, now);
			}
			return;
		}
		BackpackCharge state = backpackState(player, now);
		int cap = missileBoxMaxTargets(player);
		state.missileBoxInstalled = true;
		if (refillIfReady && !state.missileAiming && !state.missileFiring) {
			state.charges = cap;
			state.missileNextRechargeAt = 0L;
		} else if (state.charges > cap) {
			state.charges = cap;
			state.missileNextRechargeAt = 0L;
		}
		syncBackpackStatus(player, state, now);
	}

	public static void clearJumpFlightForPlayer(ServerPlayerEntity player) {
		if (player == null) {
			return;
		}
		BackpackCharge state = BACKPACK_STATES.get(player.getUuid());
		if (state == null) {
			return;
		}
		if (state.jumpAirborne) {
			state.jumpAirborne = false;
			state.jumpKeyHeld = false;
			state.jumpHovering = false;
			state.jumpSneakCancelled = false;
			state.jumpMoveX = 0.0D;
			state.jumpMoveZ = 0.0D;
			player.setNoGravity(false);
		}
		long now = player.getWorld().getTime();
		syncBackpackStatus(player, state, now);
	}

	private static void handleMissileBoxAction(ServerPlayerEntity player,
			com.tk.gun.net.MissileBoxPayload payload) {
		ItemStack backpack = com.tk.gun.item.BackpackPlatform.stack(player);
		if (!com.tk.gun.item.BackpackUpgradeData.canUseMissileBox(backpack)) {
			clearMissileState(player);
			return;
		}
		long now = player.getWorld().getTime();
		BackpackCharge state = backpackState(player, now);
		int maxTargets = missileBoxMaxTargets(player);
		int rechargeTicks = missileBoxRechargeTicks(player);
		if (!state.missileBoxInstalled) {
			state.missileBoxInstalled = true;
			state.charges = maxTargets;
			state.missileNextRechargeAt = 0L;
		} else if (state.charges > maxTargets) {
			state.charges = maxTargets;
		}
		updateMissileAim(state, payload, now);
		if (!payload.release()) {
			if (!state.missileAiming && !state.missileFiring) {
				if (state.charges <= 0
						|| !com.tk.gun.item.BackpackAmmoData.stored(player)
								.isOf(Items.FIREWORK_ROCKET)) {
					syncBackpackStatus(player, state, now);
					return;
				}
				clearMissileTargets(player, state);
				state.missileCooldownUntil = 0L;
				state.missileNextRechargeAt = 0L;
				state.missileAiming = true;
				state.missileNextMarkAt = now;
			}
			syncBackpackStatus(player, state, now);
			return;
		}
		if (!state.missileAiming) {
			return;
		}
		state.missileAiming = false;
		copyMissilePorts(state, payload.ports());
		state.missilePortsOriginX = player.getX();
		state.missilePortsOriginY = player.getY();
		state.missilePortsOriginZ = player.getZ();
		state.missileFiring = !state.missileTargets.isEmpty();
		state.missileNextShotAt = now;
		state.missileShotIndex = 0;
		if (!state.missileFiring && state.charges < maxTargets
				&& state.missileNextRechargeAt <= 0L) {
			state.missileNextRechargeAt = now + rechargeTicks;
		}
		syncBackpackStatus(player, state, now);
	}

	private static void updateMissileAim(BackpackCharge state,
			com.tk.gun.net.MissileBoxPayload payload, long now) {
		if (!Double.isFinite(payload.cameraX()) || !Double.isFinite(payload.cameraY())
				|| !Double.isFinite(payload.cameraZ())
				|| !Double.isFinite(payload.cameraYaw())
				|| !Double.isFinite(payload.cameraPitch())) {
			return;
		}
		state.aimCameraX = payload.cameraX();
		state.aimCameraY = payload.cameraY();
		state.aimCameraZ = payload.cameraZ();
		state.aimYaw = payload.cameraYaw();
		state.aimPitch = payload.cameraPitch();
		state.missileHalfHorizontalTan = Math.max(0.02D,
				Math.min(4.0D, payload.halfHorizontalTan()));
		state.missileHalfVerticalTan = Math.max(0.02D,
				Math.min(4.0D, payload.halfVerticalTan()));
		state.aimUpdatedAt = now;
	}

	private static void copyMissilePorts(BackpackCharge state, double[] ports) {
		if (ports == null || ports.length < state.missilePorts.length) {
			return;
		}
		System.arraycopy(ports, 0, state.missilePorts, 0,
				state.missilePorts.length);
	}

	private static void tickMissileBox(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		ItemStack backpack = com.tk.gun.item.BackpackPlatform.stack(player);
		if (!com.tk.gun.item.BackpackUpgradeData.canUseMissileBox(backpack)) {
			clearMissileState(player);
			return;
		}
		int maxTargets = missileBoxMaxTargets(player);
		int rechargeTicks = missileBoxRechargeTicks(player);
		if (!state.missileBoxInstalled) {
			state.missileBoxInstalled = true;
			state.charges = maxTargets;
			state.missileNextRechargeAt = 0L;
		} else if (state.charges > maxTargets) {
			state.charges = maxTargets;
			state.missileNextRechargeAt = 0L;
		}
		if (state.missileCooldownUntil > 0 && now >= state.missileCooldownUntil) {
			state.missileCooldownUntil = 0;
			if (!state.missileAiming && !state.missileFiring) {
				state.missileTargets.clear();
				state.missileMarkedTargets.clear();
			}
		}
		if (!state.missileAiming && !state.missileFiring) {
			if (state.charges < maxTargets) {
				if (state.missileNextRechargeAt <= 0L) {
					state.missileNextRechargeAt = now + rechargeTicks;
				} else if (now >= state.missileNextRechargeAt) {
					state.charges++;
					state.missileNextRechargeAt = state.charges < maxTargets
							? now + rechargeTicks : 0L;
				}
			} else {
				state.missileNextRechargeAt = 0L;
			}
		}
		if (pruneMissileMarks(player, state)) {
			syncBackpackStatus(player, state, now);
		}
		if (state.missileAiming) {
			ItemStack ammo = com.tk.gun.item.BackpackAmmoData.stored(player);
			if (state.charges <= 0 || !ammo.isOf(Items.FIREWORK_ROCKET)) {
				clearMissileTargets(player, state);
				state.missileAiming = false;
				return;
			}
			int limit = Math.min(state.charges,
					Math.min(maxTargets, ammo.getCount()));
			if (now >= state.missileNextMarkAt
					&& state.missileTargets.size() < limit) {
				LivingEntity target = nextMissileTarget(player, state);
				if (target != null) {
					state.missileTargets.add(target.getUuid());
					state.missileMarkedTargets.add(target.getUuid());
					playSound(player, TkGun.SND_BACKPACK_LOCK_ON,
							0.8F, 1.0F);
					syncBackpackStatus(player, state, now);
				}
				state.missileNextMarkAt = now
						+ MISSILE_BOX_MARK_INTERVAL_TICKS;
			}
			return;
		}
		if (!state.missileFiring || now < state.missileNextShotAt) {
			return;
		}
		if (state.missileShotIndex >= state.missileTargets.size()) {
			finishMissileVolley(player, state, now);
			return;
		}
		UUID targetId = state.missileTargets.get(state.missileShotIndex);
		int sequence = state.missileShotIndex++;
		Entity targetEntity = player.getServerWorld().getEntity(targetId);
		LivingEntity target = targetEntity instanceof LivingEntity living
				&& isAvailableMissileTarget(living) ? living : null;
		if (target == null && com.tk.gun.item.ArmorUpgradeData
				.hasStriderMissileRetarget(player)) {
			target = findMissileRetargetInOwnerRange(player, player.getPos());
		}
		if (target == null) {
			state.missileNextShotAt = now;
			return;
		}
		if (!fireMissileAt(player, state, target, sequence, now)) {
			finishMissileVolley(player, state, now);
			return;
		}
		if (state.missileShotIndex >= state.missileTargets.size()) {
			finishMissileVolley(player, state, now);
		} else {
			state.missileNextShotAt = now + MISSILE_BOX_SHOT_INTERVAL_TICKS;
			syncBackpackStatus(player, state, now);
		}
	}

	private static LivingEntity nextMissileTarget(ServerPlayerEntity player,
			BackpackCharge state) {
		ServerWorld world = player.getServerWorld();
		Vec3d camera = new Vec3d(
				state.aimCameraX, state.aimCameraY, state.aimCameraZ);
		Vec3d forward = Vec3d.fromPolar(
				(float) state.aimPitch, (float) state.aimYaw).normalize();
		double yaw = Math.toRadians(state.aimYaw);
		Vec3d right = new Vec3d(Math.cos(yaw), 0.0D, -Math.sin(yaw));
		Vec3d up = right.crossProduct(forward).normalize();
		LivingEntity nearest = null;
		double nearestDistance = Double.MAX_VALUE;
		for (LivingEntity candidate : world.getEntitiesByClass(
				LivingEntity.class,
				player.getBoundingBox().expand(MISSILE_BOX_TARGET_RADIUS),
				entity -> entity != player && entity.isAlive()
						&& !entity.isSpectator() && entity.canHit()
						&& CombatTargeting.isTargetable(entity)
						&& !state.missileTargets.contains(entity.getUuid()))) {
			Vec3d center = candidate.getBoundingBox().getCenter();
			if (player.squaredDistanceTo(center)
					> MISSILE_BOX_TARGET_RADIUS * MISSILE_BOX_TARGET_RADIUS) {
				continue;
			}
			Vec3d offset = center.subtract(camera);
			double distance = offset.lengthSquared();
			if (distance >= nearestDistance) {
				continue;
			}
			double depth = offset.dotProduct(forward);
			if (depth <= 0.0D
					|| Math.abs(offset.dotProduct(right))
							> depth * state.missileHalfHorizontalTan
					|| Math.abs(offset.dotProduct(up))
							> depth * state.missileHalfVerticalTan
					|| !hasBlockLineOfSight(player, camera, center)) {
				continue;
			}
			nearest = candidate;
			nearestDistance = distance;
		}
		return nearest;
	}

	private static boolean fireMissileAt(ServerPlayerEntity player,
			BackpackCharge state, LivingEntity target, int sequence, long now) {
		if (state.charges <= 0) {
			return false;
		}
		ItemStack stored = com.tk.gun.item.BackpackAmmoData.stored(player);
		if (!stored.isOf(Items.FIREWORK_ROCKET)) {
			return false;
		}
		double yaw = Math.toRadians(player.getBodyYaw());
		Vec3d forward = new Vec3d(-Math.sin(yaw), 0.0D, Math.cos(yaw));
		Vec3d right = new Vec3d(-Math.cos(yaw), 0.0D, -Math.sin(yaw));
		// Alternating top->mid->bottom right/left pod order: {0,3,1,4,2,5}.
		int portSlot = MISSILE_PORT_SEQUENCE[sequence % MISSILE_PORT_SEQUENCE.length];
		double side = portSlot < 3 ? 1.0D : -1.0D;
		int tier = portSlot % 3; // 0 = upper, 1 = mid, 2 = lower
		Vec3d spawn = resolveMissilePortPosition(player, state, portSlot,
				forward, right, side, tier);

		// Layered fan-out: upper ports eject higher, mid ports wider, lower ports flatter.
		double upBias = tier == 0 ? 0.56D : tier == 1 ? 0.34D : 0.16D;
		double sideBias = tier == 1 ? 0.88D : 0.72D;
		double backBias = tier == 2 ? 0.52D : 0.42D;
		Vec3d coldDirection = right.multiply(side * sideBias)
				.subtract(forward.multiply(backBias))
				.add(0.0D, upBias, 0.0D)
				.normalize();

		// Wall safety: if backed against a solid wall, deflect cold ejection upward.
		ServerWorld world = player.getServerWorld();
		net.minecraft.util.hit.BlockHitResult wallHit = world.raycast(
				new net.minecraft.world.RaycastContext(
						spawn, spawn.add(coldDirection.multiply(1.8D)),
						net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
						net.minecraft.world.RaycastContext.FluidHandling.NONE,
						player));
		if (wallHit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK) {
			coldDirection = right.multiply(side * 0.38D)
					.add(0.0D, 0.90D, 0.0D)
					.normalize();
		}

		// Inherit 75% of player's real horizontal velocity so sprinting/flying volleys
		// form a tight shoulder fan instead of falling behind the player.
		Vec3d playerVel = player.getVelocity();
		double inheritVx = playerVel.x;
		double inheritVz = playerVel.z;
		PState pst = STATES.get(player.getUuid());
		if (pst != null && !Double.isNaN(pst.lastX)) {
			double dx = player.getX() - pst.lastX;
			double dz = player.getZ() - pst.lastZ;
			if (Math.hypot(dx, dz) < 1.8D
					&& Math.hypot(dx, dz) > Math.hypot(inheritVx, inheritVz)) {
				inheritVx = dx;
				inheritVz = dz;
			}
		}
		Vec3d coldVelocity = coldDirection.multiply(MISSILE_BOX_COLD_INIT_SPEED)
				.add(inheritVx * 0.75D, 0.0D, inheritVz * 0.75D);

		ItemStack launched = stored.copyWithCount(1);
		com.tk.gun.item.BackpackFireworkData.markNoSelfDamage(launched);
		com.tk.gun.item.BackpackFireworkData.markMissileVisual(launched);
		Entity projectile = createBackpackProjectile(
				player, launched, spawn, coldDirection);
		if (projectile == null || !world.spawnEntity(projectile)) {
			return false;
		}
		projectile.setSilent(true);
		projectile.setNoGravity(true);
		if (projectile instanceof net.minecraft.entity.projectile.FireworkRocketEntity rocket) {
			((com.tk.gun.mixin.FireworkRocketEntityAccessor) rocket)
					.mechaniciancombat$setLifeTime(MISSILE_BOX_COLD_MAX_TICKS
							+ BACKPACK_PROJECTILE_TRACK_TICKS);
		}
		projectile.setVelocity(coldVelocity);
		projectile.velocityModified = true;

		// Stage 1 audio: rising mechanical cold-ejection cue (no white smoke particles).
		world.playSound(null, spawn.x, spawn.y, spawn.z,
				SoundEvent.of(TkGun.SND_MISSILE_COLD_LAUNCH), SoundCategory.PLAYERS,
				0.82F, 0.94F + (sequence % MISSILE_BOX_MAX_TARGETS) * 0.045F);

		projectile.addCommandTag(CombatTargeting.BACKPACK_PROJECTILE_TAG);
		BACKPACK_PROJECTILES.put(projectile.getUuid(),
				now + BACKPACK_PROJECTILE_TRACK_TICKS);
		MISSILE_TRACKERS.put(projectile.getUuid(),
				new MissileTracker(world, projectile.getUuid(),
						target.getId(), player.getUuid(),
						now + BACKPACK_PROJECTILE_TRACK_TICKS,
						spawn, coldDirection, coldVelocity, sequence, now));
		state.charges = Math.max(0, state.charges - 1);
		com.tk.gun.item.BackpackAmmoData.consumeOne(player);
		return true;
	}

	private static Vec3d resolveMissilePortPosition(ServerPlayerEntity player,
			BackpackCharge state, int portSlot, Vec3d forward, Vec3d right,
			double side, int tier) {
		int idx = portSlot * 3;
		if (idx + 2 < state.missilePorts.length) {
			double px = state.missilePorts[idx];
			double py = state.missilePorts[idx + 1];
			double pz = state.missilePorts[idx + 2];
			if (Double.isFinite(px) && Double.isFinite(py) && Double.isFinite(pz)
					&& (px != 0.0D || py != 0.0D || pz != 0.0D)) {
				// Shift sampled port coordinates by player's motion since volley began.
				Vec3d shifted = new Vec3d(
						px + (player.getX() - state.missilePortsOriginX),
						py + (player.getY() - state.missilePortsOriginY),
						pz + (player.getZ() - state.missilePortsOriginZ));
				if (shifted.squaredDistanceTo(player.getBoundingBox().getCenter()) <= 9.0D) {
					return shifted;
				}
			}
		}
		double yOffset = tier == 0 ? 0.30D : tier == 1 ? 0.14D : -0.02D;
		return player.getBoundingBox().getCenter()
				.add(right.multiply(side * 0.52D))
				.subtract(forward.multiply(0.55D))
				.add(0.0D, yOffset, 0.0D);
	}

	private static void finishMissileVolley(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		state.missileFiring = false;
		state.missileNextShotAt = 0;
		state.missileShotIndex = 0;
		state.missileCooldownUntil = now + MISSILE_BOX_POD_CLOSE_TICKS;
		int maxTargets = missileBoxMaxTargets(player);
		int rechargeTicks = missileBoxRechargeTicks(player);
		state.missileNextRechargeAt = state.charges < maxTargets
				? now + rechargeTicks : 0L;
		// Launched marks remain visible until their entities are hit or die.
		state.missileTargets.clear();
		syncBackpackStatus(player, state, now);
	}

	private static void clearMissileTargets(ServerPlayerEntity player,
			BackpackCharge state) {
		state.missileTargets.clear();
		state.missileMarkedTargets.clear();
	}

	private static boolean pruneMissileMarks(ServerPlayerEntity player,
			BackpackCharge state) {
		boolean changed = false;
		ServerWorld world = player.getServerWorld();
		Iterator<UUID> iterator = state.missileMarkedTargets.iterator();
		while (iterator.hasNext()) {
			UUID targetId = iterator.next();
			Entity entity = world.getEntity(targetId);
			if (entity instanceof LivingEntity living
					&& isAvailableMissileTarget(living)
					&& living.hurtTime <= 0) {
				continue;
			}
			iterator.remove();
			int queuedIndex = state.missileTargets.indexOf(targetId);
			if (queuedIndex >= 0) {
				state.missileTargets.remove(queuedIndex);
				if (queuedIndex < state.missileShotIndex) {
					state.missileShotIndex--;
				}
			}
			changed = true;
		}
		return changed;
	}

	private static void clearMissileState(ServerPlayerEntity player) {
		BackpackCharge state = BACKPACK_STATES.get(player.getUuid());
		if (state == null) {
			return;
		}
		clearMissileTargets(player, state);
		state.missileBoxInstalled = false;
		state.missileAiming = false;
		state.missileFiring = false;
		state.missileNextMarkAt = 0;
		state.missileNextShotAt = 0;
		state.missileCooldownUntil = 0;
		state.missileNextRechargeAt = 0;
		state.missileShotIndex = 0;
		if (state.launcherType
				== com.tk.gun.item.BackpackUpgradeData.LauncherType.JUMP_THRUSTER) {
			state.charges = 0;
		}
	}

	private static void handleBackpackView(ServerPlayerEntity player,
			com.tk.gun.net.CombatBackpackViewPayload payload) {
		if (!com.tk.gun.item.BackpackUpgradeData.canUseLauncher(
				com.tk.gun.item.BackpackPlatform.stack(player))) {
			return;
		}
		long now = player.getWorld().getTime();
		BackpackCharge state = backpackState(player, now);
		updateBackpackAim(player, state, payload.cameraX(), payload.cameraY(), payload.cameraZ(),
				payload.cameraYaw(), payload.cameraPitch(),
				payload.halfHorizontalTan(), payload.halfVerticalTan(), now);
		if (payload.hasMuzzleOffset()) {
			updateAutoMuzzleWorldOffset(state,
					payload.muzzleOffsetX(), payload.muzzleOffsetY(),
					payload.muzzleOffsetZ(), now);
		}
	}

	private static void updateBackpackAim(ServerPlayerEntity player, BackpackCharge state,
			double cameraX, double cameraY, double cameraZ,
			double cameraYaw, double cameraPitch, long now) {
		updateBackpackAim(player, state, cameraX, cameraY, cameraZ,
				cameraYaw, cameraPitch, Double.NaN, Double.NaN, now);
	}

	private static void updateBackpackAim(ServerPlayerEntity player, BackpackCharge state,
			double cameraX, double cameraY, double cameraZ,
			double cameraYaw, double cameraPitch,
			double halfHorizontalTan, double halfVerticalTan, long now) {
		if (!Double.isFinite(cameraX) || !Double.isFinite(cameraY)
				|| !Double.isFinite(cameraZ) || !Double.isFinite(cameraYaw)
				|| !Double.isFinite(cameraPitch)) {
			return;
		}
		Vec3d camera = new Vec3d(cameraX, cameraY, cameraZ);
		if (camera.squaredDistanceTo(player.getBoundingBox().getCenter()) > 64.0D) {
			return;
		}
		state.aimCameraX = cameraX;
		state.aimCameraY = cameraY;
		state.aimCameraZ = cameraZ;
		state.aimYaw = cameraYaw;
		state.aimPitch = cameraPitch;
		if (Double.isFinite(halfHorizontalTan) && halfHorizontalTan > 0.0D) {
			state.aimHalfHorizontalTan = Math.max(0.02D, Math.min(4.0D, halfHorizontalTan));
		}
		if (Double.isFinite(halfVerticalTan) && halfVerticalTan > 0.0D) {
			state.aimHalfVerticalTan = Math.max(0.02D, Math.min(4.0D, halfVerticalTan));
		}
		state.aimUpdatedAt = now;
	}

	private static void afterHeraldGolemDeath(LivingEntity entity,
			DamageSource source) {
		if (!(entity instanceof com.tk.gun.entity.MoltenGolemEntity golem)) {
			return;
		}
		UUID summonerUuid = golem.getOwnerUuid();
		if (summonerUuid == null
				|| !(golem.getWorld() instanceof ServerWorld world)) {
			return;
		}
		MinecraftServer server = world.getServer();
		if (server == null) {
			return;
		}
		ServerPlayerEntity owner = server.getPlayerManager()
				.getPlayer(summonerUuid);
		if (owner == null) {
			return;
		}
		long now = owner.getWorld().getTime();
		BackpackCharge state = BACKPACK_STATES.get(owner.getUuid());
		if (state != null) {
			state.heraldGolemCooldownUntil = Math.max(
					state.heraldGolemCooldownUntil,
					now + SUMMON_ANTENNA_COOLDOWN_TICKS);
			syncHeraldState(owner);
		}
	}

	private static void handleHeraldSummonSelect(ServerPlayerEntity player,
			String summonId) {
		if (player == null || summonId == null || summonId.isEmpty()
				|| !com.tk.gun.item.ArmorUpgradeData.hasHeraldAntenna(player)) {
			return;
		}
		boolean valid = (com.tk.gun.item.ArmorUpgradeData.HERALD_SUMMON_GOLEM
				.equals(summonId)
				&& com.tk.gun.item.ArmorUpgradeData.hasHeraldGolem(player))
				|| (com.tk.gun.item.ArmorUpgradeData.HERALD_SUMMON_FORTRESS
						.equals(summonId)
						&& com.tk.gun.item.ArmorUpgradeData
								.hasHeraldFortress(player));
		if (!valid) {
			return;
		}
		com.tk.gun.item.ArmorUpgradeData.setHeraldSelectedSummon(
				player, summonId);
		com.tk.gun.item.BackpackPlatform.markSuitChanged(player);
		syncHeraldState(player);
	}

	public static void syncHeraldState(ServerPlayerEntity player) {
		if (player == null) {
			return;
		}
		long now = player.getWorld().getTime();
		ItemStack backpack = com.tk.gun.item.BackpackPlatform.stack(player);
		boolean hasAntenna = com.tk.gun.item.BackpackUpgradeData
				.canUseLauncher(backpack)
				&& com.tk.gun.item.BackpackUpgradeData.launcherType(backpack)
						== com.tk.gun.item.BackpackUpgradeData.LauncherType.SUMMON_ANTENNA;
		if (!hasAntenna) {
			ServerPlayNetworking.send(player,
					new com.tk.gun.net.HeraldStatusPayload("", 0, 0, 0));
			return;
		}
		BackpackCharge state = backpackState(player, now);
		String selected = com.tk.gun.item.ArmorUpgradeData
				.heraldSelectedSummon(player);
		int golemCd = (int) Math.max(0L, state.heraldGolemCooldownUntil - now);
		int fortressCd = (int) Math.max(0L,
				state.heraldFortressCooldownUntil - now);
		int briefCd = (int) Math.max(0L, state.cooldownUntil - now);
		ServerPlayNetworking.send(player,
				new com.tk.gun.net.HeraldStatusPayload(
						selected, golemCd, fortressCd, briefCd));
		syncBackpackStatus(player, state, now);
	}

	private static void handleSummonAntennaAction(ServerPlayerEntity player,
			BackpackCharge state, com.tk.gun.net.CombatBackpackFirePayload payload,
			long now) {
		updateBackpackAim(player, state, payload.cameraX(), payload.cameraY(),
				payload.cameraZ(), payload.cameraYaw(), payload.cameraPitch(),
				payload.halfHorizontalTan(), payload.halfVerticalTan(), now);
		int phase = summonAntennaPhase(state, now);
		ItemStack equippedBackpack =
				com.tk.gun.item.BackpackPlatform.stack(player);
		boolean entityLockUnlocked = com.tk.gun.item.ArmorUpgradeData
				.hasHeraldEntityLock(player);
		if (phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_DORMANT) {
			clearBackpackTarget(state, now);
			state.summonPreviewGraceUntil = 0;
			state.summonMarkHoldUntil = 0;
			state.summonReadyUntil = now + SUMMON_ANTENNA_READY_TICKS;
			state.summonCastUntil = 0;
			if (entityLockUnlocked) {
				updateSummonAntennaPreviewTarget(player, state, now);
			}
		} else if (phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_READY
				|| phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_ARMED
				|| phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_MARKED) {
			if (phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_READY
					&& now < state.summonReadyUntil - SUMMON_ANTENNA_READY_TICKS + 4) {
				syncBackpackStatus(player, state, now);
				sendBackpackFireResult(player);
				return;
			}
			LivingEntity target = null;
			if (entityLockUnlocked) {
				target = findSummonAntennaCrosshairTarget(player, state);
				if (target == null) {
					target = activeSummonPreviewTarget(player, state);
				}
				if (target == null) {
					target = findSummonAntennaTarget(player, payload);
				}
			}
			String selected = com.tk.gun.item.ArmorUpgradeData
					.heraldSelectedSummon(player);
			if (selected.isEmpty()) {
				player.sendMessage(net.minecraft.text.Text.translatable(
						"message.mechaniciancombat.herald.no_summon"), true);
				if (target != null) {
					markSummonAntennaTarget(player, state, target, now);
				} else if (phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_MARKED) {
					clearBackpackTarget(state, now);
					state.summonReadyUntil = now + 1;
				}
				syncHeraldState(player);
				sendBackpackFireResult(player);
				return;
			}
			boolean isFortress = com.tk.gun.item.ArmorUpgradeData
					.HERALD_SUMMON_FORTRESS.equals(selected);
			long summonCdUntil = isFortress
					? state.heraldFortressCooldownUntil
					: state.heraldGolemCooldownUntil;
			if (now < summonCdUntil) {
				int sec = (int) Math.max(1L, (summonCdUntil - now + 19L) / 20L);
				player.sendMessage(net.minecraft.text.Text.translatable(
						"message.mechaniciancombat.herald.summon_cooldown",
						net.minecraft.text.Text.translatable(isFortress
								? "equipment_tree.mechaniciancombat.herald_fortress"
								: "equipment_tree.mechaniciancombat.herald_golem"),
						sec), true);
				syncHeraldState(player);
				sendBackpackFireResult(player);
				return;
			}
			boolean canSummon = isFortress
					? canTriggerFortressAirdrop(player, equippedBackpack, true)
					: com.tk.gun.item.BackpackUpgradeData
							.canSummonGolems(equippedBackpack);
			if (canSummon) {
				state.heraldPendingSummonId = selected;
				if (target != null) {
					markSummonAntennaTarget(player, state, target, now);
					beginSummonAntennaCast(player, state, payload, now, target);
				} else {
					clearBackpackTarget(state, now);
					beginSummonAntennaCast(player, state, payload, now, null);
				}
			} else if (target != null) {
				markSummonAntennaTarget(player, state, target, now);
			}
		}
		syncHeraldState(player);
		sendBackpackFireResult(player);
	}

	private static LivingEntity activeSummonPreviewTarget(
			ServerPlayerEntity player, BackpackCharge state) {
		if (state.targetEntityId < 0) {
			return null;
		}
		Entity entity = player.getServerWorld().getEntityById(state.targetEntityId);
		if (!(entity instanceof LivingEntity living) || !living.isAlive()
				|| living.isSpectator()
				|| !CombatTargeting.isTargetable(living)) {
			return null;
		}
		return living;
	}

	private static boolean updateSummonAntennaPreviewTarget(
			ServerPlayerEntity player, BackpackCharge state, long now) {
		LivingEntity target = findSummonAntennaCrosshairTarget(player, state);
		if (target != null) {
			state.summonPreviewGraceUntil = now + 4;
			int nextId = target.getId();
			UUID nextUuid = target.getUuid();
			if (state.targetEntityId == nextId) {
				return false;
			}
			state.targetEntityId = nextId;
			state.targetUuid = nextUuid;
			state.targetUntil = 0;
			return true;
		}
		if (state.targetEntityId >= 0 && now < state.summonPreviewGraceUntil
				&& activeSummonPreviewTarget(player, state) != null) {
			return false;
		}
		if (state.targetEntityId < 0) {
			return false;
		}
		state.targetEntityId = -1;
		state.targetUuid = null;
		state.targetUntil = 0;
		return true;
	}

	private static LivingEntity findSummonAntennaCrosshairTarget(
			ServerPlayerEntity player, BackpackCharge state) {
		long now = player.getWorld().getTime();
		Vec3d start;
		Vec3d look;
		if (state.aimUpdatedAt > 0 && now - state.aimUpdatedAt <= 10L) {
			start = new Vec3d(state.aimCameraX, state.aimCameraY, state.aimCameraZ);
			look = Vec3d.fromPolar((float) state.aimPitch, (float) state.aimYaw).normalize();
		} else {
			start = player.getEyePos();
			look = player.getRotationVector().normalize();
		}
		double range = com.tk.gun.item.ArmorUpgradeData.HERALD_ENTITY_LOCK_RANGE;
		Vec3d end = start.add(look.multiply(range));
		ServerWorld world = player.getServerWorld();
		net.minecraft.util.hit.BlockHitResult block = world.raycast(
				new RaycastContext(start, end, RaycastContext.ShapeType.COLLIDER,
						RaycastContext.FluidHandling.NONE, player));
		double blockDistance = block.getType() == net.minecraft.util.hit.HitResult.Type.MISS
				? range : start.distanceTo(block.getPos());
		net.minecraft.util.hit.EntityHitResult hit =
				net.minecraft.entity.projectile.ProjectileUtil.raycast(
						player, start, end,
						player.getBoundingBox().stretch(look.multiply(range)).expand(1.0D),
						entity -> entity instanceof LivingEntity
								&& entity != player && entity.isAlive()
								&& !entity.isSpectator() && entity.canHit()
								&& CombatTargeting.isTargetable(entity),
						range * range);
		if (hit != null && hit.getEntity() instanceof LivingEntity direct
				&& start.distanceTo(hit.getPos()) <= blockDistance + 0.05D) {
			return direct;
		}
		LivingEntity nearest = null;
		double bestCosine = Math.cos(Math.toRadians(10.0D));
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity living : world.getEntitiesByClass(
				LivingEntity.class,
				player.getBoundingBox().expand(range),
				entity -> entity != player && entity.isAlive()
						&& !entity.isSpectator() && entity.canHit()
						&& CombatTargeting.isTargetable(entity))) {
			Vec3d center = living.getBoundingBox().getCenter();
			Vec3d delta = center.subtract(start);
			double distance = delta.length();
			if (distance < 1.0E-4D || distance > range
					|| distance > blockDistance + 0.05D
					|| !hasBlockLineOfSight(player, start, center)) {
				continue;
			}
			double cosine = delta.multiply(1.0D / distance).dotProduct(look);
			if (cosine < bestCosine
					|| (cosine == bestCosine && distance >= bestDistance)) {
				continue;
			}
			bestCosine = cosine;
			bestDistance = distance;
			nearest = living;
		}
		return nearest;
	}

	private static void markSummonAntennaTarget(ServerPlayerEntity player,
			BackpackCharge state, LivingEntity target, long now) {
		state.targetEntityId = target.getId();
		state.targetUuid = target.getUuid();
		state.targetUntil = now + SUMMON_ANTENNA_COOLDOWN_TICKS;
		playSound(player, TkGun.SND_BACKPACK_LOCK_ON, 0.8F, 1.0F);
	}

	private static void tickSummonAntenna(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		ItemStack equippedBackpack =
				com.tk.gun.item.BackpackPlatform.stack(player);
		boolean entityLockUnlocked = com.tk.gun.item.ArmorUpgradeData
				.hasHeraldEntityLock(player);
		if (state.summonMarkHoldUntil > 0 && now >= state.summonMarkHoldUntil) {
			state.summonMarkHoldUntil = 0;
			clearBackpackTarget(state, now);
			syncBackpackStatus(player, state, now);
		}
		if (state.summonCastUntil > 0) {
			net.minecraft.registry.RegistryKey<net.minecraft.world.World> currentDim =
					player.getServerWorld().getRegistryKey();
			if (state.summonDimension != null
					&& !state.summonDimension.equals(currentDim)) {
				cancelPendingSummonCast(player, state, now);
				return;
			}
			String pending = state.heraldPendingSummonId != null
					? state.heraldPendingSummonId : "";
			boolean pendingFortress = com.tk.gun.item.ArmorUpgradeData
					.HERALD_SUMMON_FORTRESS.equals(pending);
			boolean pendingGolem = com.tk.gun.item.ArmorUpgradeData
					.HERALD_SUMMON_GOLEM.equals(pending);
			if (!pendingFortress && !pendingGolem) {
				cancelPendingSummonCast(player, state, now);
				return;
			}
			boolean pendingAvailable = pendingFortress
					? com.tk.gun.item.BackpackUpgradeData
							.canSummonFortressDropPod(equippedBackpack)
					: com.tk.gun.item.BackpackUpgradeData
							.canSummonGolems(equippedBackpack);
			if (!pendingAvailable) {
				cancelPendingSummonCast(player, state, now);
				return;
			}
		}
		int phase = summonAntennaPhase(state, now);
		if (phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_READY
				|| phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_ARMED) {
			if (entityLockUnlocked) {
				if (updateSummonAntennaPreviewTarget(player, state, now)) {
					syncBackpackStatus(player, state, now);
				}
			} else if (state.targetEntityId >= 0) {
				clearBackpackTarget(state, now);
				syncBackpackStatus(player, state, now);
			}
		} else if (phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_CAST
				&& state.targetEntityId >= 0) {
			LivingEntity locked = activeSummonPreviewTarget(player, state);
			if (locked != null) {
				state.summonX = locked.getX();
				state.summonY = locked.getY();
				state.summonZ = locked.getZ();
			}
		}
		if (state.summonCastUntil > 0 && now >= state.summonCastUntil) {
			String pending = state.heraldPendingSummonId != null
					? state.heraldPendingSummonId : "";
			net.minecraft.registry.RegistryKey<net.minecraft.world.World> castDim =
					state.summonDimension;
			state.heraldPendingSummonId = "";
			state.summonDimension = null;
			if (castDim != null
					&& !castDim.equals(player.getServerWorld().getRegistryKey())) {
				state.summonReadyUntil = 0;
				state.summonCastUntil = 0;
				clearBackpackTarget(state, now);
				syncHeraldState(player);
				return;
			}
			if (com.tk.gun.item.ArmorUpgradeData.HERALD_SUMMON_FORTRESS
					.equals(pending)) {
				if (now < state.heraldFortressCooldownUntil
						|| !canTriggerFortressAirdrop(
								player, equippedBackpack, true)) {
					state.summonReadyUntil = 0;
					state.summonCastUntil = 0;
					clearBackpackTarget(state, now);
					syncHeraldState(player);
					return;
				}
				LivingEntity locked = activeSummonPreviewTarget(player, state);
				if (locked != null) {
					state.summonX = locked.getX();
					state.summonY = locked.getY();
					state.summonZ = locked.getZ();
				}
				boolean spawned = summonFortressDropPod(
						player, equippedBackpack,
						state.summonX, state.summonY, state.summonZ);
				state.summonReadyUntil = 0;
				state.summonCastUntil = 0;
				if (spawned) {
					state.heraldFortressCooldownUntil =
							now + SUMMON_ANTENNA_FORTRESS_COOLDOWN_TICKS;
					state.cooldownUntil = now + com.tk.gun.item.ArmorUpgradeData
							.HERALD_ANTENNA_BRIEF_COOLDOWN_TICKS;
					if (state.targetEntityId >= 0) {
						state.summonMarkHoldUntil =
								now + com.tk.gun.entity.FortressDropPodEntity.DAMAGE_TICK;
					} else {
						clearBackpackTarget(state, now);
					}
				} else {
					clearBackpackTarget(state, now);
				}
				syncHeraldState(player);
				return;
			}
			if (com.tk.gun.item.ArmorUpgradeData.HERALD_SUMMON_GOLEM
					.equals(pending)) {
				if (now < state.heraldGolemCooldownUntil
						|| !com.tk.gun.item.BackpackUpgradeData
								.canSummonGolems(equippedBackpack)) {
					state.summonReadyUntil = 0;
					state.summonCastUntil = 0;
					clearBackpackTarget(state, now);
					syncHeraldState(player);
					return;
				}
				LivingEntity locked = activeSummonPreviewTarget(player, state);
				if (locked != null) {
					state.summonX = locked.getX();
					state.summonY = locked.getY();
					state.summonZ = locked.getZ();
				}
				com.tk.gun.entity.MoltenGolemEntity golem =
						findLivingSummonedGolem(player, state.summonX, state.summonY,
								state.summonZ);
				boolean summoned = false;
				if (golem != null) {
					golem.setSummoner(player.getUuid());
					golem.beginRelocationSummon(state.summonX, state.summonY,
							state.summonZ, player.getYaw());
					summoned = true;
				} else {
					golem = MOLTEN_GOLEM.create(player.getServerWorld());
					if (golem != null) {
						golem.refreshPositionAndAngles(state.summonX, state.summonY,
								state.summonZ, player.getYaw(), 0.0F);
						golem.setSummoner(player.getUuid());
						summoned = player.getServerWorld().spawnEntity(golem);
					}
				}
				if (summoned && golem != null && locked != null && locked.isAlive()
						&& !CombatTargeting.isFriendlyTo(locked, player)) {
					golem.setTarget(locked);
				}
				clearBackpackTarget(state, now);
				state.summonReadyUntil = 0;
				state.summonCastUntil = 0;
				state.heraldGolemCooldownUntil = now + (summoned
						? SUMMON_ANTENNA_ALIVE_COOLDOWN_TICKS
						: SUMMON_ANTENNA_COOLDOWN_TICKS);
				state.cooldownUntil = now + com.tk.gun.item.ArmorUpgradeData
						.HERALD_ANTENNA_BRIEF_COOLDOWN_TICKS;
				syncHeraldState(player);
				return;
			}
			state.summonReadyUntil = 0;
			state.summonCastUntil = 0;
			clearBackpackTarget(state, now);
			syncHeraldState(player);
		}
	}

	private static void cancelPendingSummonCast(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		state.summonCastUntil = 0;
		state.summonReadyUntil = 0;
		state.heraldPendingSummonId = "";
		state.summonDimension = null;
		state.summonMarkHoldUntil = 0;
		clearBackpackTarget(state, now);
		syncHeraldState(player);
	}

	private static boolean isHoldingBoundFortressGun(ServerPlayerEntity player,
													 ItemStack backpack) {
		ItemStack activeGun = TkGun.activeWeaponStack(player);
		if (!com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(activeGun)) {
			return false;
		}
		UUID boundUuid = com.tk.gun.item.BackpackUpgradeData
				.fortressCapsuleGunUuid(backpack);
		if (boundUuid != null) {
			return boundUuid.equals(com.tk.gun.item.FortressCapsuleBindingData
					.gunUuid(activeGun));
		}
		return true;
	}

	private static boolean isShulkerBoxStack(ItemStack stack) {
		return stack != null && !stack.isEmpty()
				&& stack.getItem() instanceof net.minecraft.item.BlockItem blockItem
				&& blockItem.getBlock() instanceof net.minecraft.block.ShulkerBoxBlock;
	}

	private static boolean shulkerContainsBoundGun(ItemStack stack, UUID boundUuid) {
		if (!isShulkerBoxStack(stack)) {
			return false;
		}
		net.minecraft.component.type.ContainerComponent contents =
				stack.get(net.minecraft.component.DataComponentTypes.CONTAINER);
		if (contents == null) {
			return false;
		}
		for (ItemStack inner : contents.iterateNonEmpty()) {
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(inner)
					&& (boundUuid == null
							|| boundUuid.equals(com.tk.gun.item.FortressCapsuleBindingData
									.gunUuid(inner)))) {
				return true;
			}
		}
		return false;
	}

	private static ItemStack extractFortressGunFromShulker(ItemStack stack,
														   UUID targetUuid) {
		if (!isShulkerBoxStack(stack)) {
			return ItemStack.EMPTY;
		}
		net.minecraft.component.type.ContainerComponent contents =
				stack.get(net.minecraft.component.DataComponentTypes.CONTAINER);
		if (contents == null) {
			return ItemStack.EMPTY;
		}
		net.minecraft.util.collection.DefaultedList<ItemStack> slots =
				net.minecraft.util.collection.DefaultedList.ofSize(27, ItemStack.EMPTY);
		contents.copyTo(slots);
		for (int i = 0; i < slots.size(); i++) {
			ItemStack inner = slots.get(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(inner)
					&& (targetUuid == null
							|| targetUuid.equals(com.tk.gun.item.FortressCapsuleBindingData
									.gunUuid(inner)))) {
				ItemStack copy = inner.copyWithCount(1);
				inner.decrement(1);
				if (inner.isEmpty()) {
					slots.set(i, ItemStack.EMPTY);
				}
				stack.set(net.minecraft.component.DataComponentTypes.CONTAINER,
						net.minecraft.component.type.ContainerComponent.fromStacks(slots));
				return copy;
			}
		}
		return ItemStack.EMPTY;
	}

	private static boolean hasBoundFortressGunAvailable(ServerPlayerEntity player,
														UUID boundUuid) {
		if (boundUuid == null) {
			return false;
		}
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.main.size(); i++) {
			ItemStack stack = inventory.main.get(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(stack)
					&& boundUuid.equals(com.tk.gun.item.FortressCapsuleBindingData
							.gunUuid(stack))) {
				return true;
			}
			if (shulkerContainsBoundGun(stack, boundUuid)) {
				return true;
			}
		}
		for (int i = 0; i < inventory.offHand.size(); i++) {
			ItemStack stack = inventory.offHand.get(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(stack)
					&& boundUuid.equals(com.tk.gun.item.FortressCapsuleBindingData
							.gunUuid(stack))) {
				return true;
			}
			if (shulkerContainsBoundGun(stack, boundUuid)) {
				return true;
			}
		}
		var enderChest = player.getEnderChestInventory();
		for (int i = 0; i < enderChest.size(); i++) {
			ItemStack stack = enderChest.getStack(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(stack)
					&& boundUuid.equals(com.tk.gun.item.FortressCapsuleBindingData
							.gunUuid(stack))) {
				return true;
			}
			if (shulkerContainsBoundGun(stack, boundUuid)) {
				return true;
			}
		}
		for (com.tk.gun.entity.FortressDropPodEntity existing :
				com.tk.gun.entity.FortressDropPodEntity.loadedPodsForOwner(
						player.getUuid())) {
			if (!existing.isGunTaken()
					&& boundUuid.equals(existing.storedGunUuid())) {
				return true;
			}
		}
		return false;
	}

	private static boolean canTriggerFortressAirdrop(ServerPlayerEntity player,
													 ItemStack backpack,
													 boolean notifyOnFail) {
		if (!com.tk.gun.item.BackpackUpgradeData.canSummonFortressDropPod(backpack)) {
			return false;
		}
		if (isHoldingBoundFortressGun(player, backpack)) {
			return false;
		}
		UUID boundUuid = com.tk.gun.item.BackpackUpgradeData
				.fortressCapsuleGunUuid(backpack);
		String boundCode = com.tk.gun.item.BackpackUpgradeData
				.fortressCapsuleCode(backpack);
		if (boundUuid == null) {
			// Auto-fallback: allow dispatching any heavy cannon found in inventory,
			// offhand, shulker boxes, Ender Chest, or an existing pod.
			if (hasAnyFortressGunAvailable(player)) {
				return true;
			}
			if (!player.isCreative()) {
				if (notifyOnFail) {
					player.sendMessage(net.minecraft.text.Text.translatable(
							"message.mechaniciancombat.fortress_capsule.not_bound"), true);
				}
				return false;
			}
			return true;
		}
		if (hasBoundFortressGunAvailable(player, boundUuid)) {
			return true;
		}
		if (!player.isCreative()) {
			if (notifyOnFail) {
				player.sendMessage(net.minecraft.text.Text.translatable(
						"message.mechaniciancombat.fortress_capsule.gun_missing",
						boundCode.isEmpty() ? "?" : boundCode), true);
			}
			return false;
		}
		return true;
	}

	private static boolean summonFortressDropPod(ServerPlayerEntity player,
												 ItemStack backpack,
												 double x, double y, double z) {
		if (FORTRESS_DROP_POD == null) {
			return false;
		}
		UUID boundUuid = com.tk.gun.item.BackpackUpgradeData
				.fortressCapsuleGunUuid(backpack);
		String boundCode = com.tk.gun.item.BackpackUpgradeData
				.fortressCapsuleCode(backpack);
		ServerWorld world = player.getServerWorld();
		boolean wasBackStowed = TkGun.isHeavyCannon(player.getOffHandStack())
				&& !isHeavyGunActive(player);
		ItemStack payloadGun = boundUuid != null
				? extractFortressGunFromInventoryByUuid(player, boundUuid)
				: extractFortressGunFromInventory(player);
		boolean extractedFromBackStowed = wasBackStowed
				&& !payloadGun.isEmpty()
				&& player.getOffHandStack().isEmpty();
		boolean teleported = !payloadGun.isEmpty();
		List<com.tk.gun.entity.FortressDropPodEntity> existingPods =
				com.tk.gun.entity.FortressDropPodEntity.loadedPodsForOwner(
						player.getUuid());
		for (com.tk.gun.entity.FortressDropPodEntity existing : existingPods) {
			if (!existing.isGunTaken()) {
				boolean matches = boundUuid == null
						|| boundUuid.equals(existing.storedGunUuid());
				if (matches && payloadGun.isEmpty()) {
					ItemStack existingGun = existing.extractStoredGunForRedeploy();
					if (!existingGun.isEmpty()) {
						payloadGun = existingGun;
						teleported = true;
					}
				}
			}
		}
		if (payloadGun.isEmpty() && !player.isCreative()) {
			return false;
		}
		for (com.tk.gun.entity.FortressDropPodEntity oldPod : existingPods) {
			if (!oldPod.isGunTaken()) {
				ItemStack leftover = oldPod.extractStoredGunForRedeploy();
				if (!leftover.isEmpty()) {
					int emptySlot = player.getInventory().getEmptySlot();
					if (emptySlot >= 0) {
						player.getInventory().setStack(emptySlot, leftover);
						player.getInventory().markDirty();
						player.currentScreenHandler.sendContentUpdates();
						player.sendMessage(net.minecraft.text.Text.translatable(
								"message.mechaniciancombat.fortress_drop_pod.returned"),
								true);
					} else {
						oldPod.dropStack(leftover);
						player.sendMessage(net.minecraft.text.Text.translatable(
								"message.mechaniciancombat.fortress_drop_pod.dropped"),
								true);
					}
					TkGun.LOGGER.info(
							"[mechaniciancombat] 旧空降仓退枪保护：已处理未取出重炮 玩家={}",
							player.getName().getString());
				}
			}
			oldPod.discard();
		}
		if (teleported) {
			world.playSound(null, player.getX(), player.getY(), player.getZ(),
					SoundEvents.ENTITY_ENDERMAN_TELEPORT,
					SoundCategory.PLAYERS, 1.0F, 1.0F);
			if (extractedFromBackStowed) {
				spawnBackStowedTeleportParticles(world, player);
			}
		}
		if (payloadGun.isEmpty()) {
			int variant = com.tk.gun.item.BackpackUpgradeData
					.fortressCapsuleVariant(backpack);
			payloadGun = new ItemStack(com.tk.gun.item.FortressCapsuleBindingData
					.itemForVariant(variant));
			if (boundUuid != null && !boundCode.isEmpty()) {
				com.tk.gun.item.FortressCapsuleBindingData.setGunBinding(
						payloadGun, boundUuid, boundCode);
			}
		}
		com.tk.gun.entity.FortressDropPodEntity pod = FORTRESS_DROP_POD.create(world);
		if (pod == null) {
			if (teleported) {
				player.getInventory().offerOrDrop(payloadGun);
			}
			return false;
		}
		Vec3d grounded = resolveDropPodGroundPosition(world, x, y, z);
		float yaw = player.getYaw();
		pod.refreshPositionAndAngles(grounded.x, grounded.y, grounded.z, yaw, 0.0F);
		pod.setVisualYaw(yaw);
		pod.setOwnerUuid(player.getUuid());
		pod.setStoredGun(payloadGun);
		if (!world.spawnEntity(pod)) {
			if (teleported) {
				player.getInventory().offerOrDrop(payloadGun);
			}
			return false;
		}
		TkGun.LOGGER.info(
				"[mechaniciancombat] 破垒重炮空降仓召唤完成 pos=({}, {}, {}) code={} redeploy={} 玩家={}",
				round3(grounded.x), round3(grounded.y), round3(grounded.z),
				boundCode.isEmpty() ? "unbound" : boundCode,
				teleported, player.getName().getString());
		return true;
	}

	/**
	 * Reproduces the vanilla Eye of Ender shatter purple PORTAL particle burst
	 * ({@code WorldEvents.EYE_OF_ENDER_BREAKS}) at the player's back when a
	 * back-stowed heavy cannon is teleported into a drop pod.
	 */
	private static void spawnBackStowedTeleportParticles(ServerWorld world,
														 ServerPlayerEntity player) {
		double bodyYawRad = Math.toRadians(player.getBodyYaw());
		double cx = player.getX() + Math.sin(bodyYawRad) * 0.4D;
		double cy = player.getY() + 1.15D;
		double cz = player.getZ() - Math.cos(bodyYawRad) * 0.4D;
		for (double angle = 0.0D; angle < Math.PI * 2.0D; angle += Math.PI / 20.0D) {
			double cos = Math.cos(angle);
			double sin = Math.sin(angle);
			double px = cx + cos * 5.0D;
			double py = cy - 0.4D;
			double pz = cz + sin * 5.0D;
			world.spawnParticles(ParticleTypes.PORTAL,
					px, py, pz, 0,
					cos * -5.0D, 0.0D, sin * -5.0D, 1.0D);
			world.spawnParticles(ParticleTypes.PORTAL,
					px, py, pz, 0,
					cos * -7.0D, 0.0D, sin * -7.0D, 1.0D);
		}
	}

	/** Projects a drop-pod summon coordinate onto the solid ground surface directly beneath it. */
	private static Vec3d resolveDropPodGroundPosition(ServerWorld world,
													  double x, double y, double z) {
		int blockX = net.minecraft.util.math.MathHelper.floor(x);
		int blockZ = net.minecraft.util.math.MathHelper.floor(z);
		double probeY = y + 0.5D;
		for (int step = 0; step < 4; step++) {
			BlockPos probePos = new BlockPos(blockX,
					net.minecraft.util.math.MathHelper.floor(probeY), blockZ);
			if (world.getBlockState(probePos).getCollisionShape(world, probePos).isEmpty()) {
				break;
			}
			probeY += 1.0D;
		}
		double minY = Math.max(world.getBottomY(), probeY - 64.0D);
		net.minecraft.util.hit.BlockHitResult hit = world.raycast(
				new RaycastContext(
						new Vec3d(x, probeY, z),
						new Vec3d(x, minY, z),
						RaycastContext.ShapeType.COLLIDER,
						RaycastContext.FluidHandling.NONE,
						net.minecraft.block.ShapeContext.absent()));
		if (hit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK) {
			return new Vec3d(x, hit.getPos().y, z);
		}
		return new Vec3d(x, y, z);
	}

	private static ItemStack extractFortressGunFromInventoryByUuid(
			ServerPlayerEntity player, UUID targetUuid) {
		if (targetUuid == null) {
			return ItemStack.EMPTY;
		}
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.main.size(); i++) {
			ItemStack stack = inventory.main.get(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(stack)
					&& targetUuid.equals(com.tk.gun.item.FortressCapsuleBindingData
							.gunUuid(stack))) {
				ItemStack copy = stack.copyWithCount(1);
				stack.decrement(1);
				if (stack.isEmpty()) {
					inventory.main.set(i, ItemStack.EMPTY);
				}
				inventory.markDirty();
				player.currentScreenHandler.sendContentUpdates();
				return copy;
			}
		}
		for (int i = 0; i < inventory.offHand.size(); i++) {
			ItemStack stack = inventory.offHand.get(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(stack)
					&& targetUuid.equals(com.tk.gun.item.FortressCapsuleBindingData
							.gunUuid(stack))) {
				ItemStack copy = stack.copyWithCount(1);
				stack.decrement(1);
				if (stack.isEmpty()) {
					inventory.offHand.set(i, ItemStack.EMPTY);
				}
				inventory.markDirty();
				player.currentScreenHandler.sendContentUpdates();
				return copy;
			}
		}
		// 扫描背包与副手内的潜影盒
		for (int i = 0; i < inventory.main.size(); i++) {
			ItemStack extracted = extractFortressGunFromShulker(
					inventory.main.get(i), targetUuid);
			if (!extracted.isEmpty()) {
				inventory.markDirty();
				player.currentScreenHandler.sendContentUpdates();
				return extracted;
			}
		}
		for (int i = 0; i < inventory.offHand.size(); i++) {
			ItemStack extracted = extractFortressGunFromShulker(
					inventory.offHand.get(i), targetUuid);
			if (!extracted.isEmpty()) {
				inventory.markDirty();
				player.currentScreenHandler.sendContentUpdates();
				return extracted;
			}
		}
		// 扫描末影箱（直接存放或末影箱内的潜影盒）
		var enderChest = player.getEnderChestInventory();
		for (int i = 0; i < enderChest.size(); i++) {
			ItemStack stack = enderChest.getStack(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(stack)
					&& targetUuid.equals(com.tk.gun.item.FortressCapsuleBindingData
							.gunUuid(stack))) {
				ItemStack copy = stack.copyWithCount(1);
				stack.decrement(1);
				if (stack.isEmpty()) {
					enderChest.setStack(i, ItemStack.EMPTY);
				}
				enderChest.markDirty();
				return copy;
			}
		}
		for (int i = 0; i < enderChest.size(); i++) {
			ItemStack extracted = extractFortressGunFromShulker(
					enderChest.getStack(i), targetUuid);
			if (!extracted.isEmpty()) {
				enderChest.markDirty();
				return extracted;
			}
		}
		return ItemStack.EMPTY;
	}

	private static boolean hasAnyFortressGunAvailable(
			ServerPlayerEntity player) {
		var inventory = player.getInventory();
		for (int i = 0; i < inventory.main.size(); i++) {
			ItemStack stack = inventory.main.get(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(stack)
					|| shulkerContainsBoundGun(stack, null)) {
				return true;
			}
		}
		for (int i = 0; i < inventory.offHand.size(); i++) {
			ItemStack stack = inventory.offHand.get(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(stack)
					|| shulkerContainsBoundGun(stack, null)) {
				return true;
			}
		}
		var enderChest = player.getEnderChestInventory();
		for (int i = 0; i < enderChest.size(); i++) {
			ItemStack stack = enderChest.getStack(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(stack)
					|| shulkerContainsBoundGun(stack, null)) {
				return true;
			}
		}
		for (com.tk.gun.entity.FortressDropPodEntity existing :
				com.tk.gun.entity.FortressDropPodEntity.loadedPodsForOwner(
						player.getUuid())) {
			if (!existing.isGunTaken()) {
				return true;
			}
		}
		return false;
	}

	private static ItemStack extractFortressGunFromInventory(ServerPlayerEntity player) {
		var inventory = player.getInventory();
		int selected = inventory.selectedSlot;
		if (selected >= 0 && selected < inventory.main.size()) {
			ItemStack held = inventory.main.get(selected);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(held)) {
				ItemStack copy = held.copyWithCount(1);
				held.decrement(1);
				if (held.isEmpty()) {
					inventory.main.set(selected, ItemStack.EMPTY);
				}
				inventory.markDirty();
				player.currentScreenHandler.sendContentUpdates();
				return copy;
			}
		}
		for (int i = 0; i < inventory.main.size(); i++) {
			ItemStack stack = inventory.main.get(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(stack)) {
				ItemStack copy = stack.copyWithCount(1);
				stack.decrement(1);
				if (stack.isEmpty()) {
					inventory.main.set(i, ItemStack.EMPTY);
				}
				inventory.markDirty();
				player.currentScreenHandler.sendContentUpdates();
				return copy;
			}
		}
		for (int i = 0; i < inventory.offHand.size(); i++) {
			ItemStack stack = inventory.offHand.get(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(stack)) {
				ItemStack copy = stack.copyWithCount(1);
				stack.decrement(1);
				if (stack.isEmpty()) {
					inventory.offHand.set(i, ItemStack.EMPTY);
				}
				inventory.markDirty();
				player.currentScreenHandler.sendContentUpdates();
				return copy;
			}
		}
		for (int i = 0; i < inventory.main.size(); i++) {
			ItemStack extracted = extractFortressGunFromShulker(
					inventory.main.get(i), null);
			if (!extracted.isEmpty()) {
				inventory.markDirty();
				player.currentScreenHandler.sendContentUpdates();
				return extracted;
			}
		}
		for (int i = 0; i < inventory.offHand.size(); i++) {
			ItemStack extracted = extractFortressGunFromShulker(
					inventory.offHand.get(i), null);
			if (!extracted.isEmpty()) {
				inventory.markDirty();
				player.currentScreenHandler.sendContentUpdates();
				return extracted;
			}
		}
		var enderChest = player.getEnderChestInventory();
		for (int i = 0; i < enderChest.size(); i++) {
			ItemStack stack = enderChest.getStack(i);
			if (com.tk.gun.item.FortressCapsuleBindingData.isFortressGun(stack)) {
				ItemStack copy = stack.copyWithCount(1);
				stack.decrement(1);
				if (stack.isEmpty()) {
					enderChest.setStack(i, ItemStack.EMPTY);
				}
				enderChest.markDirty();
				return copy;
			}
		}
		for (int i = 0; i < enderChest.size(); i++) {
			ItemStack extracted = extractFortressGunFromShulker(
					enderChest.getStack(i), null);
			if (!extracted.isEmpty()) {
				enderChest.markDirty();
				return extracted;
			}
		}
		return ItemStack.EMPTY;
	}

	private static com.tk.gun.entity.MoltenGolemEntity findLivingSummonedGolem(
			ServerPlayerEntity player, double x, double y, double z) {
		Vec3d destination = new Vec3d(x, y, z);
		com.tk.gun.entity.MoltenGolemEntity nearest = null;
		double nearestDistance = Double.MAX_VALUE;
		for (Entity entity : player.getServerWorld().iterateEntities()) {
			if (!(entity instanceof com.tk.gun.entity.MoltenGolemEntity golem)
					|| !golem.isAlive() || golem.isRemoved()
					|| !golem.isSummonedBy(player.getUuid())) {
				continue;
			}
			double distance = golem.squaredDistanceTo(destination);
			if (distance < nearestDistance) {
				nearest = golem;
				nearestDistance = distance;
			}
		}
		return nearest;
	}

	private static int summonAntennaPhase(BackpackCharge state, long now) {
		if (now < state.cooldownUntil) {
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_COOLDOWN;
		}
		if (state.summonCastUntil > 0) {
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_CAST;
		}
		if (state.summonReadyUntil > now) {
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_READY;
		}
		if (state.targetEntityId >= 0 && now < state.targetUntil) {
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_MARKED;
		}
		if (state.summonReadyUntil > 0) {
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_ARMED;
		}
		return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_DORMANT;
	}

	private static LivingEntity findSummonAntennaTarget(ServerPlayerEntity player,
			com.tk.gun.net.CombatBackpackFirePayload payload) {
		Vec3d cameraPos = new Vec3d(payload.cameraX(), payload.cameraY(), payload.cameraZ());
		Vec3d forward = Vec3d.fromPolar(
				(float) payload.cameraPitch(), (float) payload.cameraYaw()).normalize();
		double yaw = Math.toRadians(payload.cameraYaw());
		Vec3d right = new Vec3d(Math.cos(yaw), 0.0D, -Math.sin(yaw));
		Vec3d up = right.crossProduct(forward).normalize();
		double halfHorizontal = Math.max(0.02D,
				Math.min(4.0D, payload.halfHorizontalTan()));
		double halfVertical = Math.max(0.02D,
				Math.min(4.0D, payload.halfVerticalTan()));
		Vec3d playerCenter = player.getBoundingBox().getCenter();
		double lockRange = com.tk.gun.item.ArmorUpgradeData
				.HERALD_ENTITY_LOCK_RANGE;
		net.minecraft.util.math.Box search =
				player.getBoundingBox().expand(lockRange);
		LivingEntity best = null;
		double bestAngle = -2.0D;
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity candidate : player.getServerWorld().getEntitiesByClass(
				LivingEntity.class, search,
				entity -> entity != player && entity.isAlive() && !entity.isSpectator()
						&& entity.canHit() && CombatTargeting.isTargetable(entity))) {
			Vec3d offset = candidate.getBoundingBox().getCenter().subtract(cameraPos);
			if (offset.lengthSquared() < 1.0E-8D
					|| playerCenter.squaredDistanceTo(candidate.getBoundingBox().getCenter())
					> lockRange * lockRange) {
				continue;
			}
			double depth = offset.dotProduct(forward);
			if (depth <= 0.0D
					|| Math.abs(offset.dotProduct(right)) > depth * halfHorizontal
					|| Math.abs(offset.dotProduct(up)) > depth * halfVertical
					|| !hasBlockLineOfSight(player, cameraPos,
							candidate.getBoundingBox().getCenter())) {
				continue;
			}
			double alignment = offset.normalize().dotProduct(forward);
			double distance = offset.lengthSquared();
			if (alignment > bestAngle
					|| (Math.abs(alignment - bestAngle) < 1.0E-6D
							&& distance < bestDistance)) {
				best = candidate;
				bestAngle = alignment;
				bestDistance = distance;
			}
		}
		return best;
	}

	private static boolean hasBlockLineOfSight(ServerPlayerEntity player,
			Vec3d from, Vec3d to) {
		return player.getServerWorld().raycast(new RaycastContext(from, to,
						RaycastContext.ShapeType.COLLIDER,
						RaycastContext.FluidHandling.NONE, player))
				.getType() == net.minecraft.util.hit.HitResult.Type.MISS;
	}

	private static void beginSummonAntennaCast(ServerPlayerEntity player,
			BackpackCharge state, com.tk.gun.net.CombatBackpackFirePayload payload,
			long now, LivingEntity target) {
		Vec3d origin = new Vec3d(payload.x(), payload.y(), payload.z());
		Vec3d playerCenter = player.getBoundingBox().getCenter();
		if (!Double.isFinite(origin.x) || !Double.isFinite(origin.y)
				|| !Double.isFinite(origin.z)
				|| origin.squaredDistanceTo(playerCenter) > 64.0D) {
			origin = player.getBoundingBox().getCenter();
		}
		Vec3d destination;
		if (target != null && target.isAlive()) {
			destination = new Vec3d(target.getX(), target.getY(), target.getZ());
		} else {
			Vec3d direction = Vec3d.fromPolar(
					(float) payload.cameraPitch(), (float) payload.cameraYaw()).normalize();
			Vec3d start = new Vec3d(payload.cameraX(), payload.cameraY(),
					payload.cameraZ());
			Vec3d end = start.add(direction.multiply(
					com.tk.gun.item.ArmorUpgradeData.HERALD_BASE_POSITION_RANGE));
			net.minecraft.util.hit.BlockHitResult hit = player.getServerWorld().raycast(
					new RaycastContext(start, end, RaycastContext.ShapeType.COLLIDER,
							RaycastContext.FluidHandling.NONE, player));
			destination = hit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK
					? hit.getPos()
					: resolveDropPodGroundPosition(
							player.getServerWorld(), end.x, end.y, end.z);
		}
		state.summonDimension = player.getServerWorld().getRegistryKey();
		state.summonX = destination.x;
		state.summonY = destination.y;
		state.summonZ = destination.z;
		state.summonCastUntil = now + SUMMON_ANTENNA_CAST_TICKS;
		state.summonReadyUntil = 0;
		playSummonAntennaTrigger(player, origin);
	}

	private static void playSummonAntennaTrigger(ServerPlayerEntity player,
			Vec3d origin) {
		ServerWorld world = player.getServerWorld();
		// Three simultaneous triggers form the stronger antenna activation cue.
		for (int i = 0; i < 3; i++) {
			world.playSound(null, origin.x, origin.y, origin.z,
					SoundEvents.BLOCK_SCULK_SENSOR_CLICKING,
					SoundCategory.BLOCKS, TkGun.BACKPACK_SOUND_VOLUME, 1.0F);
		}
		com.tk.gun.net.CombatBackpackParticlePayload payload =
				new com.tk.gun.net.CombatBackpackParticlePayload(
						player.getId(), origin.x, origin.y, origin.z);
		sendToNearbyViewers(player, origin, payload);
	}

	public static void clearBackpackCooldown(ServerPlayerEntity player) {
		long now = player.getWorld().getTime();
		BackpackCharge state = backpackState(player, now);
		clearBackpackTarget(state, now);
		clearMissileState(player);
		state.cooldownUntil = 0;
		state.targetUntil = 0;
		state.jumpCloseUntil = 0;
		state.jumpEnergyPixels = TkGun.JUMP_BACKPACK_ENERGY_MAX_PIXELS;
		state.jumpEnergyLocked = false;
		state.nextJumpEnergyUseAt = 0;
		state.nextJumpEnergyRecoveryAt = 0;
		state.summonReadyUntil = 0;
		state.summonCastUntil = 0;
		state.heraldGolemCooldownUntil = 0;
		state.heraldFortressCooldownUntil = 0;
		state.heraldPendingSummonId = "";
		state.summonDimension = null;
		state.autoActive = false;
		state.autoHoldAim = false;
		state.nextAutoAttackAt = 0;
		state.nextChargeAt = 0;
		state.charges = Math.max(state.charges,
				maxBackpackCharges(player, state.launcherType));
		state.lastSyncAt = -1;
		syncHeraldState(player);
		syncBackpackStatus(player, state, now);
		sendBackpackFireResult(player);
	}

	/** Development tool entrypoint: reset every player-facing cooldown system. */
	public static void clearAllCooldowns(ServerPlayerEntity player) {
		clearBackpackCooldown(player);
		ArmorAbilities.clearCooldowns(player);
		clearGunCooldowns(player);
		clearItemCooldowns(player);
		ServerWorld world = player.getServerWorld();
		for (com.tk.gun.entity.MoltenGolemEntity golem :
				world.getEntitiesByClass(
						com.tk.gun.entity.MoltenGolemEntity.class,
						player.getBoundingBox().expand(256.0D),
						candidate -> candidate.isOwner(player))) {
			golem.clearAttackCooldowns();
		}
	}

	private static void clearGunCooldowns(ServerPlayerEntity player) {
		PState st = state(player);
		st.overheatUntil = 0L;
		st.aimLockUntil = 0L;
		st.fallbackRollReadyAt = 0L;
		st.dodgeLockUntil = 0L;
		st.dodgeBlockUntil = 0L;
		st.lastDodgeAt = 0L;
		st.lastDodgeKind = 0;
		st.armorDodgeBoostActive = false;
		st.armorDodgeCooldownUntil = 0L;
		st.lastArmorDodgeAt = 0L;
		st.armorDodgeDimension = "";
		st.kineticSwordDodgeBoost = false;
		st.conditionDodgeWeapon = "";
		st.kineticSwordRunJump = false;
		GunStateMachine.clearDash(player);
		rebroadcast(player);
	}

	private static void clearItemCooldowns(ServerPlayerEntity player) {
		var manager = player.getItemCooldownManager();
		if (manager instanceof ItemCooldownManagerAccessor accessor) {
			for (Item item : List.copyOf(accessor.mechaniciancombat$entries().keySet())) {
				manager.remove(item);
			}
		}
	}

	private static BackpackCharge backpackState(ServerPlayerEntity player, long now) {
		BackpackCharge state = BACKPACK_STATES.computeIfAbsent(
				player.getUuid(), ignored -> new BackpackCharge());
		com.tk.gun.item.BackpackUpgradeData.LauncherType type =
				com.tk.gun.item.BackpackUpgradeData.launcherType(
						com.tk.gun.item.BackpackPlatform.stack(player));
		if (player.isOnGround()) {
			state.jumpLastGroundAt = now;
		}
		if (state.launcherType != type) {
			clearBackpackTarget(state, now);
			state.launcherType = type;
			state.autoActive = false;
			state.autoHoldAim = false;
			ItemStack equippedBackpack =
					com.tk.gun.item.BackpackPlatform.stack(player);
			state.cooldownUntil = 0;
			state.heraldGolemCooldownUntil = 0;
			state.heraldFortressCooldownUntil = 0;
			state.heraldPendingSummonId = "";
			state.nextAutoAttackAt = 0;
			state.autoShotsOnTarget = 0;
			state.nextChargeAt = 0;
			boolean hasMissileBox = type
					== com.tk.gun.item.BackpackUpgradeData.LauncherType.JUMP_THRUSTER
					&& com.tk.gun.item.BackpackUpgradeData.canUseMissileBox(
							equippedBackpack);
			state.charges = type
					== com.tk.gun.item.BackpackUpgradeData.LauncherType.AUTO
					? com.tk.gun.item.ArmorUpgradeData.gunnerMaxCharges(player)
					: hasMissileBox ? missileBoxMaxTargets(player) : 0;
			state.attackMarkEntityId = -1;
			state.attackMarkUuid = null;
			state.attackMarkUntil = 0L;
			state.lastAutoFireAt = 0L;
			state.hasAutoSpawnOffset = false;
			state.autoSpawnOffsetUpdatedAt = -1L;
			state.missileBoxInstalled = hasMissileBox;
			state.missileNextRechargeAt = 0;
			state.summonReadyUntil = 0;
			state.summonCastUntil = 0;
			state.jumpStartedAt = 0;
			state.jumpReadyUntil = 0;
			state.jumpThrustTicksUsed = 0;
			state.jumpCloseUntil = 0;
			state.jumpEnergyPixels = TkGun.JUMP_BACKPACK_ENERGY_MAX_PIXELS;
			state.jumpEnergyLocked = false;
			state.nextJumpEnergyUseAt = 0;
			state.nextJumpEnergyRecoveryAt = 0;
			state.specialThrustActive = false;
			state.specialThrustUntil = 0;
			state.jumpLastGroundAt = 0;
			state.jumpAirborne = false;
			state.jumpKeyHeld = false;
			state.jumpMoveX = 0.0D;
			state.jumpMoveZ = 0.0D;
			state.jumpHovering = false;
			state.jumpSneakCancelled = false;
			state.jumpThrustSoundPlayed = false;
			clearMissileTargets(player, state);
			state.missileAiming = false;
			state.missileFiring = false;
			state.missileNextMarkAt = 0;
			state.missileNextShotAt = 0;
			state.missileCooldownUntil = 0;
			state.missileShotIndex = 0;
			if (!player.isCreative() || !player.getAbilities().flying) {
				player.setNoGravity(false);
			}
		}
		int maxCharges = maxBackpackCharges(player, state.launcherType);
		state.charges = Math.max(0, Math.min(maxCharges, state.charges));
		if (state.cooldownUntil <= now && state.targetEntityId < 0
				&& state.charges < maxCharges && state.nextChargeAt <= 0
				&& !state.autoActive
				&& state.launcherType
						!= com.tk.gun.item.BackpackUpgradeData.LauncherType.SUMMON_ANTENNA
				&& state.launcherType
						!= com.tk.gun.item.BackpackUpgradeData.LauncherType.JUMP_THRUSTER
				&& state.launcherType
						!= com.tk.gun.item.BackpackUpgradeData.LauncherType.AUTO) {
			state.nextChargeAt = now + backpackChargeInterval(state.launcherType);
		}
		return state;
	}

	private static void markBackpackTarget(ServerPlayerEntity player, BackpackCharge state,
										   com.tk.gun.net.CombatBackpackFirePayload payload) {
		ServerWorld world = player.getServerWorld();
		Vec3d center = player.getBoundingBox().getCenter();
		net.minecraft.util.math.Box search = player.getBoundingBox()
				.expand(BACKPACK_TARGET_RADIUS);
		double maxDistanceSq = BACKPACK_TARGET_RADIUS * BACKPACK_TARGET_RADIUS;
		double bestDistanceSq = Double.MAX_VALUE;
		LivingEntity nearest = null;
		for (LivingEntity candidate : world.getEntitiesByClass(LivingEntity.class, search,
				entity -> entity != player && entity.isAlive() && !entity.isSpectator()
						&& entity.canHit() && CombatTargeting.isTargetable(entity))) {
			double distanceSq = candidate.getBoundingBox().getCenter()
					.squaredDistanceTo(center);
			if (distanceSq <= maxDistanceSq && distanceSq < bestDistanceSq
					&& backpackTargetVisible(candidate, center, payload)) {
				nearest = candidate;
				bestDistanceSq = distanceSq;
			}
		}
		if (nearest == null) {
			clearBackpackTarget(state, world.getTime());
			syncBackpackStatus(player, state, world.getTime());
			return;
		}

		long now = world.getTime();
		state.targetEntityId = nearest.getId();
		state.targetUuid = nearest.getUuid();
		state.targetUntil = now + BACKPACK_TARGET_WINDOW_TICKS;
		state.nextChargeAt = 0;
		syncBackpackStatus(player, state, now);
		playSound(player, TkGun.SND_BACKPACK_LOCK_ON, 0.8F, 1.0F);
		TkGun.LOGGER.info("[mechaniciancombat] 战斗背包锁定最近生物 id={} 距离={} 玩家={}",
				nearest.getId(), round3(Math.sqrt(bestDistanceSq)),
				player.getName().getString());
	}

	/**
	 * Five blocks or closer stay omnidirectional. Farther targets must project
	 * inside the client camera's current viewport, while the 20-block radius is
	 * deliberately unchanged.
	 */
	private static boolean backpackTargetVisible(LivingEntity candidate, Vec3d playerCenter,
			com.tk.gun.net.CombatBackpackFirePayload payload) {
		Vec3d targetCenter = candidate.getBoundingBox().getCenter();
		if (targetCenter.squaredDistanceTo(playerCenter) <= 25.0D) {
			return true;
		}
		Vec3d cameraPos = new Vec3d(payload.cameraX(), payload.cameraY(), payload.cameraZ());
		if (!Double.isFinite(cameraPos.x) || !Double.isFinite(cameraPos.y)
				|| !Double.isFinite(cameraPos.z)
				|| cameraPos.squaredDistanceTo(playerCenter) > 64.0D) {
			return false;
		}
		double halfHorizontal = Math.max(0.02D,
				Math.min(4.0D, payload.halfHorizontalTan()));
		double halfVertical = Math.max(0.02D,
				Math.min(4.0D, payload.halfVerticalTan()));
		Vec3d forward = Vec3d.fromPolar(
				(float) payload.cameraPitch(), (float) payload.cameraYaw());
		if (forward.lengthSquared() < 1.0E-8D) {
			return false;
		}
		double yaw = Math.toRadians(payload.cameraYaw());
		Vec3d right = new Vec3d(Math.cos(yaw), 0.0D, -Math.sin(yaw));
		Vec3d up = right.crossProduct(forward).normalize();
		Vec3d offset = targetCenter.subtract(cameraPos);
		double depth = offset.dotProduct(forward);
		if (depth <= 0.0D) {
			return false;
		}
		return Math.abs(offset.dotProduct(right)) <= depth * halfHorizontal
				&& Math.abs(offset.dotProduct(up)) <= depth * halfVertical;
	}

	private static LivingEntity activeBackpackTarget(ServerPlayerEntity player,
													 BackpackCharge state, long now) {
		if (state.targetEntityId < 0) {
			return null;
		}
		Entity entity = player.getServerWorld().getEntityById(state.targetEntityId);
		if (now >= state.targetUntil || !(entity instanceof LivingEntity living)
				|| !living.isAlive() || CombatTargeting.isGolem(living)
				|| !living.getUuid().equals(state.targetUuid)) {
			clearBackpackTarget(state, now);
			return null;
		}
		return living;
	}

	/** 当前仍在高亮窗口内、由该玩家战斗背包标记的实体。 */
	public static LivingEntity backpackHighlightedTarget(ServerPlayerEntity owner) {
		BackpackCharge state = BACKPACK_STATES.get(owner.getUuid());
		if (state == null) {
			return null;
		}
		return activeBackpackTarget(owner, state, owner.getWorld().getTime());
	}

	private static void clearBackpackTarget(BackpackCharge state, long now) {
		state.targetEntityId = -1;
		state.targetUuid = null;
		state.targetUntil = 0;
		if (state.cooldownUntil <= now) {
			state.nextChargeAt = now + backpackChargeInterval(state.launcherType);
		}
	}

	private static int backpackPhase(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		if (state.launcherType
				== com.tk.gun.item.BackpackUpgradeData.LauncherType.JUMP_THRUSTER) {
			return jumpBackpackPhase(player, state, now);
		}
		if (state.launcherType
				== com.tk.gun.item.BackpackUpgradeData.LauncherType.SUMMON_ANTENNA) {
			return summonAntennaPhase(state, now);
		}
		if (state.launcherType
				== com.tk.gun.item.BackpackUpgradeData.LauncherType.BATTLE_BANNER) {
			PState skillState = TkGunServer.state(player);
			if (skillState.battleBannerCastStarted > 0L) {
				return com.tk.gun.net.CombatBackpackStatusPayload
						.PHASE_BANNER_READY;
			}
			if (hasActiveWarBanner(player)) {
				return com.tk.gun.net.CombatBackpackStatusPayload
						.PHASE_BANNER_ACTIVE;
			}
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_BANNER_CD;
		}
		if (now < state.cooldownUntil) {
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_COOLDOWN;
		}
		if (state.autoActive) {
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_AUTO_ACTIVE;
		}
		if (state.targetEntityId >= 0 && now < state.targetUntil) {
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_MARKED;
		}
		if (state.autoHoldAim) {
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_AUTO_PAUSED;
		}
		return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_READY;
	}

	private static int missilePhase(BackpackCharge state, long now) {
		if (state.launcherType
				!= com.tk.gun.item.BackpackUpgradeData.LauncherType.JUMP_THRUSTER) {
			return com.tk.gun.net.CombatBackpackStatusPayload.MISSILE_NONE;
		}
		if (state.missileAiming || state.missileFiring) {
			return com.tk.gun.net.CombatBackpackStatusPayload.MISSILE_AIM;
		}
		if (now < state.missileCooldownUntil) {
			return com.tk.gun.net.CombatBackpackStatusPayload.MISSILE_CD;
		}
		return com.tk.gun.net.CombatBackpackStatusPayload.MISSILE_NONE;
	}

	private static int maxBackpackCharges(ServerPlayerEntity player,
			com.tk.gun.item.BackpackUpgradeData.LauncherType type) {
		return switch (type) {
			case PORTABLE -> BACKPACK_MAX_CHARGES;
			case AUTO -> com.tk.gun.item.ArmorUpgradeData
					.gunnerMaxCharges(player);
			case JUMP_THRUSTER -> missileBoxMaxTargets(player);
			default -> 0;
		};
	}

	private static int backpackChargeInterval(
			com.tk.gun.item.BackpackUpgradeData.LauncherType type) {
		return type == com.tk.gun.item.BackpackUpgradeData.LauncherType.AUTO
				? AUTO_BACKPACK_CHARGE_INTERVAL_TICKS : BACKPACK_CHARGE_INTERVAL_TICKS;
	}

	private static void syncBackpackStatus(ServerPlayerEntity owner,
										   BackpackCharge state, long now) {
		ServerWorld world = owner.getServerWorld();
		int phase = backpackPhase(owner, state, now);
		int missilePhase = missilePhase(state, now);
		int remaining = missilePhase
				== com.tk.gun.net.CombatBackpackStatusPayload.MISSILE_CD
				? (int) Math.max(0, state.missileCooldownUntil - now)
				: phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_COOLDOWN
				? (int) Math.max(0, state.cooldownUntil - now)
				: phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_READY
						? (int) Math.max(0, state.summonReadyUntil - now)
				: phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_CAST
						? (int) Math.max(0, state.summonCastUntil - now)
				: phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_MARKED
						|| phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_AUTO_ACTIVE
				? (int) Math.max(0, state.targetUntil - now)
				: phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_READY_TO_FLY
						? (int) Math.max(0, state.jumpReadyUntil - now)
				: phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_FLYING
						? state.specialThrustActive
								? (int) Math.max(0, state.specialThrustUntil - now)
									: state.jumpEnergyPixels
				: phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_CLOSE
						? (int) Math.max(0, state.jumpCloseUntil - now) : 0;
		if (phase == com.tk.gun.net.CombatBackpackStatusPayload
				.PHASE_BANNER_READY) {
			PState skillState = state(owner);
			remaining = (int) Math.max(0,
					skillState.battleBannerCastUntil - now);
		} else if (phase == com.tk.gun.net.CombatBackpackStatusPayload
				.PHASE_BANNER_ACTIVE) {
			UUID bannerUuid = WAR_BANNERS.get(owner.getUuid());
			Entity banner = bannerUuid == null ? null
					: owner.getServerWorld().getEntity(bannerUuid);
			remaining = banner instanceof WarBannerEntity
					? ((WarBannerEntity) banner).remainingLifetimeTicks()
					: 0;
		} else if (phase == com.tk.gun.net.CombatBackpackStatusPayload
				.PHASE_BANNER_CD) {
			remaining = 0;
		}
		boolean targetPhase =
				phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_MARKED
						|| phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_AUTO_ACTIVE
						|| phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_READY
						|| phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_ARMED
						|| phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_MARKED
						|| phase == com.tk.gun.net.CombatBackpackStatusPayload.PHASE_SUMMON_CAST
						|| (state.launcherType
								== com.tk.gun.item.BackpackUpgradeData.LauncherType.SUMMON_ANTENNA
								&& now < state.summonMarkHoldUntil);
		int[] missileTargetIds = new int[state.missileMarkedTargets.size()];
		for (int index = 0; index < state.missileMarkedTargets.size(); index++) {
			Entity target = world.getEntity(
					state.missileMarkedTargets.get(index));
			missileTargetIds[index] = target == null ? -1 : target.getId();
		}
		com.tk.gun.net.CombatBackpackStatusPayload payload =
				new com.tk.gun.net.CombatBackpackStatusPayload(owner.getId(),
						targetPhase
								? state.targetEntityId : -1,
						phase, state.charges, remaining,
						switch (state.launcherType) {
							case PORTABLE -> 1;
							case AUTO -> 2;
							case SUMMON_ANTENNA -> 3;
							case JUMP_THRUSTER -> 4;
							case BATTLE_BANNER -> 5;
							default -> 0;
				}, missilePhase, state.jumpEnergyPixels,
				state.jumpEnergyLocked, missileTargetIds);
		sendToNearbyViewers(owner, owner.getPos(), payload);
		state.lastSyncAt = now;
	}

	private static void tickBackpackStates(MinecraftServer server) {
		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			if (!player.isAlive()
					|| !com.tk.gun.item.BackpackUpgradeData.canUseLauncher(
							com.tk.gun.item.BackpackPlatform.stack(player))) {
				clearBackpackState(player);
				continue;
			}
			long now = player.getWorld().getTime();
			BackpackCharge state = backpackState(player, now);
			int previousPhase = backpackPhase(player, state, now);
			int previousMissilePhase = missilePhase(state, now);
			int previousTargetEntityId = state.targetEntityId;
			int previousMissileTargetCount = state.missileMarkedTargets.size();
			int previousCharges = state.charges;
			int previousJumpEnergy = state.jumpEnergyPixels;
			boolean previousJumpLocked = state.jumpEnergyLocked;
			if (state.launcherType
					== com.tk.gun.item.BackpackUpgradeData.LauncherType.AUTO) {
				tickAutoBackpack(player, state, now);
			} else if (state.launcherType
					== com.tk.gun.item.BackpackUpgradeData.LauncherType.SUMMON_ANTENNA) {
				tickSummonAntenna(player, state, now);
			} else if (state.launcherType
					== com.tk.gun.item.BackpackUpgradeData.LauncherType.JUMP_THRUSTER) {
				tickJumpEnergy(player, state, now);
				tickMissileBox(player, state, now);
				tickJumpBackpack(player, state, now);
			} else if (state.launcherType
					!= com.tk.gun.item.BackpackUpgradeData.LauncherType.BATTLE_BANNER) {
				tickPortableBackpack(player, state, now);
			} else {
				state.charges = 0;
				state.nextChargeAt = 0;
			}
			int currentPhase = backpackPhase(player, state, now);
			int currentMissilePhase = missilePhase(state, now);
			boolean changed = previousPhase != currentPhase
					|| previousMissilePhase != currentMissilePhase
					|| previousTargetEntityId != state.targetEntityId
					|| previousMissileTargetCount != state.missileMarkedTargets.size()
					|| previousCharges != state.charges
					|| previousJumpEnergy != state.jumpEnergyPixels
					|| previousJumpLocked != state.jumpEnergyLocked;
			boolean activeCountdown = now < state.cooldownUntil
					|| now < state.missileCooldownUntil
					|| now < state.summonCastUntil
					|| now < state.summonReadyUntil
					|| now < state.jumpReadyUntil
					|| now < state.jumpCloseUntil
					|| state.specialThrustActive
					|| state.missileAiming
					|| state.missileFiring;
			long syncInterval = activeCountdown ? 10L : 40L;
			if (changed || state.lastSyncAt < 0
					|| now - state.lastSyncAt >= syncInterval) {
				syncBackpackStatus(player, state, now);
			}
		}
	}

	private static void tickPortableBackpack(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		if (state.cooldownUntil > 0) {
			if (now >= state.cooldownUntil) {
				state.cooldownUntil = 0;
				state.charges = BACKPACK_MAX_CHARGES;
				state.nextChargeAt = 0;
			}
		} else if (activeBackpackTarget(player, state, now) == null) {
			if (state.nextChargeAt <= 0) {
				state.nextChargeAt = now + BACKPACK_CHARGE_INTERVAL_TICKS;
			}
			if (now >= state.nextChargeAt && state.charges < BACKPACK_MAX_CHARGES) {
				state.charges++;
				state.nextChargeAt = state.charges >= BACKPACK_MAX_CHARGES
						? 0 : now + BACKPACK_CHARGE_INTERVAL_TICKS;
			}
		}
	}

	/**
	 * Plan B weapon-switch compatibility:
	 * <ul>
	 *   <li>Non-gun items and empty hands may continue free-flight normally.</li>
	 *   <li>Kinetic Sword / Thunder Hammer may carry an already-active flight
	 *       while in {@code IDLE}; starting an attack or skill ends flight cleanly.</li>
	 *   <li>Heavy cannons immediately shut down flight on equip.</li>
	 * </ul>
	 */
	private static boolean canContinueJumpBackpackFlight(ServerPlayerEntity player) {
		if (!TkGun.holdingGun(player)) {
			return true;
		}
		if (!holdingBasicCombatWeapon(player)) {
			return false;
		}
		PState st = STATES.get(player.getUuid());
		return st == null || st.state == TkGun.State.IDLE;
	}

	public static void handleJumpBackpackInput(ServerPlayerEntity player,
			boolean pressed, float directionX, float directionZ,
			boolean cancel) {
		if (!com.tk.gun.item.ArmorUpgradeData.canUseStriderFreeFlight(player)) {
			return;
		}
		long now = player.getWorld().getTime();
		BackpackCharge state = backpackState(player, now);
		if (cancel) {
			if (state.jumpAirborne) {
				cancelJumpBackpackBySneak(player, state, now);
			}
			return;
		}
		if (state.jumpAirborne) {
			if (state.jumpSneakCancelled) {
				// Allow mid-air re-ignition after cancel if energy remains (non-gun only).
				boolean canReignite = pressed && !TkGun.holdingGun(player)
						&& player.isAlive() && !player.isSpectator()
						&& !state.jumpEnergyLocked && state.jumpEnergyPixels > 0;
				if (!canReignite) {
					return;
				}
				state.jumpSneakCancelled = false;
				state.jumpReadyUntil = now;
				state.jumpReadyChecked = true;
				state.jumpThrustSoundPlayed = false;
				state.jumpKeyHeld = true;
				setJumpDirection(state, directionX, directionZ);
				Vec3d vel = player.getVelocity();
				boolean unlimitedHeight = com.tk.gun.item.ArmorUpgradeData
						.hasStriderHighEnergyEngine(player);
				double remainingLift = state.jumpOriginY
						+ TkGun.JUMP_BACKPACK_MAX_HEIGHT - player.getY();
				if ((unlimitedHeight || remainingLift > 0.25D)
						&& vel.y < TkGun.JUMP_BACKPACK_IGNITE_IMPULSE_Y) {
					double lift = Math.min(TkGun.JUMP_BACKPACK_IGNITE_IMPULSE_Y,
							Math.max(vel.y + 0.18D, 0.22D));
					player.setVelocity(vel.x, lift, vel.z);
					player.velocityModified = true;
				}
				playJumpThrustActivationSound(player, state);
				syncBackpackStatus(player, state, now);
				return;
			}
			boolean canContinue = canContinueJumpBackpackFlight(player);
			if (!canContinue) {
				finishJumpBackpackOnWeaponSwitch(player, state, now);
				return;
			}
			setJumpDirection(state, directionX, directionZ);
			boolean wasHeld = state.jumpKeyHeld;
			boolean canThrust = pressed
					&& player.isAlive() && !player.isSpectator()
					&& !state.jumpEnergyLocked && state.jumpEnergyPixels > 0;
			state.jumpKeyHeld = canThrust;
			if (canThrust && !wasHeld && now >= state.jumpReadyUntil) {
				playJumpThrustActivationSound(player, state);
			}
			return;
		}
		state.jumpKeyHeld = pressed;
		if (!pressed || TkGun.holdingGun(player) || !player.isAlive()
				|| player.isSpectator() || player.hasVehicle() || player.isFallFlying()
				|| state.jumpEnergyLocked || state.jumpEnergyPixels <= 0
				|| jumpBackpackPhase(player, state, now)
						!= com.tk.gun.net.CombatBackpackStatusPayload.PHASE_READY) {
			return;
		}

		boolean airborneStart = !player.isOnGround();
		state.jumpStartedAt = now;
		state.jumpReadyUntil = airborneStart ? now
				: now + TkGun.JUMP_BACKPACK_READY_TICKS;
		state.jumpThrustTicksUsed = 0;
		state.jumpCloseUntil = 0;
		state.jumpOriginY = player.getY();
		state.jumpStartX = player.getX();
		state.jumpStartZ = player.getZ();
		state.jumpMaxY = player.getY();
		state.jumpReadyChecked = true;
		state.jumpAirborne = true;
		setJumpDirection(state, directionX, directionZ);
		state.jumpHovering = false;
		state.jumpSneakCancelled = false;
		state.jumpThrustSoundPlayed = false;
		player.setNoGravity(false);
		player.setSprinting(false);
		// Crisp lift impulse on ignition so low-ceiling / mid-air double-jumps
		// feel immediate instead of stalling in slow-falling.
		Vec3d launchVel = player.getVelocity();
		if (launchVel.y < TkGun.JUMP_BACKPACK_IGNITE_IMPULSE_Y) {
			player.setVelocity(launchVel.x,
					Math.max(launchVel.y + 0.16D, TkGun.JUMP_BACKPACK_IGNITE_IMPULSE_Y),
					launchVel.z);
			player.velocityModified = true;
		}
		syncBackpackStatus(player, state, now);
		TkGun.LOGGER.info("[mechaniciancombat] jump backpack {} launch player={} originY={}",
				airborneStart ? "airborne" : "ground",
				player.getName().getString(), round3(state.jumpOriginY));
	}

	private static int jumpBackpackPhase(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		if (state.specialThrustActive) {
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_FLYING;
		}
		if (state.jumpAirborne) {
			if (state.jumpSneakCancelled) {
				return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_FALLING;
			}
			if (now < state.jumpReadyUntil) {
				return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_READY_TO_FLY;
			}
			if (state.jumpHovering) {
				return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_HOVERING;
			}
			if (canContinueJumpBackpackFlight(player)
					&& !state.jumpEnergyLocked
					&& state.jumpEnergyPixels > 0
					&& (state.jumpKeyHeld || state.jumpHovering
							|| jumpDirectionalInput(state))) {
				return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_FLYING;
			}
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_FALLING;
		}
		if (now < state.jumpCloseUntil) {
			return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_CLOSE;
		}
		return com.tk.gun.net.CombatBackpackStatusPayload.PHASE_READY;
	}

	/**
	 * Starts the jump-thruster rig animation for a gun-owned action without
	 * enabling the normal jump backpack's gravity or held-key movement.
	 */
	private static boolean beginBackpackSpecialThrust(ServerPlayerEntity player,
			long now, long until) {
		if (!TkGun.holdingGun(player)
				|| !com.tk.gun.item.BackpackUpgradeData.canUseJumpThruster(
						com.tk.gun.item.BackpackPlatform.stack(player))) {
			return false;
		}
		BackpackCharge state = backpackState(player, now);
		if (state.specialThrustActive || state.jumpAirborne
				|| now < state.jumpCloseUntil
				|| state.jumpEnergyLocked || state.jumpEnergyPixels <= 0) {
			return false;
		}
		state.specialThrustActive = true;
		state.specialThrustUntil = until;
		state.jumpCloseUntil = 0;
		state.jumpThrustSoundPlayed = false;
		playJumpThrustActivationSound(player, state);
		syncBackpackStatus(player, state, now);
		TkGun.LOGGER.info("[mechaniciancombat] jump thruster attached to gun action until={} player={}",
				until, player.getName().getString());
		return true;
	}

	private static void finishBackpackSpecialThrust(ServerPlayerEntity player,
			long now) {
		BackpackCharge state = BACKPACK_STATES.get(player.getUuid());
		if (state == null || !state.specialThrustActive) {
			return;
		}
		state.specialThrustActive = false;
		state.specialThrustUntil = 0;
		state.jumpCloseUntil = now + TkGun.JUMP_BACKPACK_CLOSE_TICKS;
		playJumpThrustOverSound(player, state);
		syncBackpackStatus(player, state, now);
		TkGun.LOGGER.info("[mechaniciancombat] jump thruster gun action ended -> close={} energy={} player={}",
				TkGun.JUMP_BACKPACK_CLOSE_TICKS,
				state.jumpEnergyPixels,
				player.getName().getString());
	}

	private static boolean jumpDirectionalInput(BackpackCharge state) {
		return state.jumpMoveX * state.jumpMoveX
				+ state.jumpMoveZ * state.jumpMoveZ > 1.0E-6D;
	}

	private static void setJumpDirection(BackpackCharge state,
			float directionX, float directionZ) {
		if (!Float.isFinite(directionX) || !Float.isFinite(directionZ)) {
			state.jumpMoveX = 0.0D;
			state.jumpMoveZ = 0.0D;
			return;
		}
		double length = Math.sqrt(directionX * directionX
				+ directionZ * directionZ);
		if (length < 1.0E-5D) {
			state.jumpMoveX = 0.0D;
			state.jumpMoveZ = 0.0D;
			return;
		}
		state.jumpMoveX = directionX / length;
		state.jumpMoveZ = directionZ / length;
	}

	private static boolean jumpHovering(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		// Hover is the released, stationary-input slow descent state. It never
		// freezes altitude; the descent velocity is applied every tick.
		return !state.jumpSneakCancelled
				&& state.jumpAirborne && !state.specialThrustActive
				&& canContinueJumpBackpackFlight(player)
				&& now >= state.jumpReadyUntil
				&& !state.jumpKeyHeld
				&& !jumpDirectionalInput(state)
				&& !state.jumpEnergyLocked
				&& state.jumpEnergyPixels > 0;
	}

	private static void tickJumpEnergy(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		int maximum = TkGun.JUMP_BACKPACK_ENERGY_MAX_PIXELS;
		int step = TkGun.JUMP_BACKPACK_ENERGY_STEP_PIXELS;
		if (state.jumpEnergyLocked) {
			state.jumpHovering = false;
			if (state.nextJumpEnergyRecoveryAt <= 0L) {
				state.nextJumpEnergyRecoveryAt =
						now + TkGun.JUMP_BACKPACK_ENERGY_EMPTY_RECOVERY_TICKS;
			} else if (now >= state.nextJumpEnergyRecoveryAt) {
				state.jumpEnergyPixels = Math.min(maximum,
						state.jumpEnergyPixels + step);
				if (state.jumpEnergyPixels >= maximum) {
					state.jumpEnergyLocked = false;
					state.nextJumpEnergyRecoveryAt = 0L;
				} else {
					state.nextJumpEnergyRecoveryAt =
							now + TkGun.JUMP_BACKPACK_ENERGY_EMPTY_RECOVERY_TICKS;
				}
			}
			return;
		}

		boolean hovering = jumpHovering(player, state, now);
		if (state.jumpHovering != hovering) {
			state.jumpHovering = hovering;
			state.nextJumpEnergyUseAt = 0L;
			if (hovering) {
				TkGun.LOGGER.info(
						"[mechaniciancombat] jump thruster hover engaged at y={} player={}",
						round3(player.getY()), player.getName().getString());
			}
		}
		boolean thrusting = state.specialThrustActive || hovering
				|| (state.jumpAirborne && now >= state.jumpReadyUntil
						&& (state.jumpKeyHeld || jumpDirectionalInput(state)));
		if (thrusting) {
			state.nextJumpEnergyRecoveryAt = 0L;
			PState combatState = STATES.get(player.getUuid());
			boolean meleeOverdriveThrust = state.specialThrustActive
					&& holdingBasicCombatWeapon(player)
					&& combatState != null
					&& combatState.basicCombatFallAttackActive
					&& combatState.basicCombatFallAttackThrusting
					&& !(holdingKineticSword(player)
							&& combatState.basicCombatFallAttackRunJump);
			if (meleeOverdriveThrust) {
				double baseDrainPerTick =
						(double) step / TkGun.JUMP_BACKPACK_ENERGY_DRAIN_TICKS;
				double drainPerTick = baseDrainPerTick
						* TkGun.MELEE_THRUSTER_ENERGY_DRAIN_MULTIPLIER;
				if (com.tk.gun.item.ArmorUpgradeData
						.hasStriderHighEnergyEngine(player)) {
					drainPerTick /= 6.0D;
				}
				state.jumpEnergyDrainDebt += drainPerTick;
				if (state.jumpEnergyDrainDebt >= step) {
					int steps = (int) (state.jumpEnergyDrainDebt / step);
					int deduct = steps * step;
					state.jumpEnergyDrainDebt -= deduct;
					state.jumpEnergyPixels = Math.max(0,
							state.jumpEnergyPixels - deduct);
					if (state.jumpEnergyPixels <= 0) {
						state.jumpEnergyPixels = 0;
						state.jumpEnergyDrainDebt = 0.0D;
						state.jumpEnergyLocked = true;
						state.nextJumpEnergyUseAt = 0L;
						state.nextJumpEnergyRecoveryAt =
								now + TkGun.JUMP_BACKPACK_ENERGY_EMPTY_RECOVERY_TICKS;
						state.jumpKeyHeld = false;
						state.jumpHovering = false;
						playJumpThrustOverSound(player, state);
						state.jumpThrustSoundPlayed = false;
						state.specialThrustActive = false;
						state.specialThrustUntil = 0L;
						state.jumpCloseUntil =
								now + TkGun.JUMP_BACKPACK_CLOSE_TICKS;
						ServerWorld world = player.getServerWorld();
						world.spawnParticles(ParticleTypes.POOF,
								player.getX(), player.getY() + 0.85D, player.getZ(),
								10, 0.25D, 0.18D, 0.25D, 0.04D);
					} else if (state.jumpEnergyPixels <= TkGun.JUMP_BACKPACK_LOW_ENERGY_PIXELS
							&& (state.jumpEnergyPixels % 4) == 0) {
						sendHitConfirmation(player, false,
								TkGun.SND_BACKPACK_LOCK_ON, 0.30F, 1.65F);
					}
				}
				return;
			}
			state.jumpEnergyDrainDebt = 0.0D;
			int drainTicks = hovering
					? TkGun.JUMP_BACKPACK_ENERGY_DRAIN_TICKS * 2
					: TkGun.JUMP_BACKPACK_ENERGY_DRAIN_TICKS;
			// High-Energy Engine extends thruster endurance to 6x.
			if (com.tk.gun.item.ArmorUpgradeData
					.hasStriderHighEnergyEngine(player)) {
				drainTicks *= 6;
			}
			if (state.nextJumpEnergyUseAt <= 0L) {
				state.nextJumpEnergyUseAt = now + drainTicks;
			} else if (now >= state.nextJumpEnergyUseAt) {
				state.jumpEnergyPixels = Math.max(0,
						state.jumpEnergyPixels - step);
				state.nextJumpEnergyUseAt = now + drainTicks;
				if (state.jumpEnergyPixels <= 0) {
					state.jumpEnergyPixels = 0;
					state.jumpEnergyLocked = true;
					state.nextJumpEnergyUseAt = 0L;
					state.nextJumpEnergyRecoveryAt =
							now + TkGun.JUMP_BACKPACK_ENERGY_EMPTY_RECOVERY_TICKS;
					state.jumpKeyHeld = false;
					state.jumpHovering = false;
					playJumpThrustOverSound(player, state);
					state.jumpThrustSoundPlayed = false;
					state.specialThrustActive = false;
					state.specialThrustUntil = 0L;
					state.jumpCloseUntil =
							now + TkGun.JUMP_BACKPACK_CLOSE_TICKS;
					// Flameout steam puff + thruster flameout cue so empty cutoff is unmistakably felt
					ServerWorld world = player.getServerWorld();
					world.spawnParticles(ParticleTypes.POOF,
							player.getX(), player.getY() + 0.85D, player.getZ(),
							10, 0.25D, 0.18D, 0.25D, 0.04D);
				} else if (state.jumpEnergyPixels <= TkGun.JUMP_BACKPACK_LOW_ENERGY_PIXELS
						&& !hovering
						&& (state.jumpEnergyPixels % 4) == 0) {
					// Subtle low-fuel warning tick below 25% energy (every 4 px to avoid high-rate buzz)
					sendHitConfirmation(player, false,
							TkGun.SND_BACKPACK_LOCK_ON, 0.30F, 1.65F);
				}
			}
			return;
		}

		state.nextJumpEnergyUseAt = 0L;
		state.jumpHovering = false;
		boolean falling = state.jumpAirborne && !player.isOnGround()
				&& jumpBackpackPhase(player, state, now)
				== com.tk.gun.net.CombatBackpackStatusPayload.PHASE_FALLING;
		boolean grounded = player.isOnGround();
		int recoveryTicks = falling
				? TkGun.JUMP_BACKPACK_ENERGY_FALL_RECOVERY_TICKS
				: grounded ? TkGun.JUMP_BACKPACK_ENERGY_GROUND_RECOVERY_TICKS : 0;
		if (recoveryTicks > 0 && state.jumpEnergyPixels < maximum) {
			if (state.nextJumpEnergyRecoveryAt <= 0L) {
				state.nextJumpEnergyRecoveryAt =
						now + recoveryTicks;
			} else if (now >= state.nextJumpEnergyRecoveryAt) {
				state.jumpEnergyPixels = Math.min(maximum,
						state.jumpEnergyPixels + step);
				state.nextJumpEnergyRecoveryAt =
						state.jumpEnergyPixels >= maximum ? 0L
								: now + recoveryTicks;
			}
		} else {
			state.nextJumpEnergyRecoveryAt = 0L;
		}
	}

	/**
	 * True only while the jump backpack is actively providing upward/hover thrust
	 * (false during Shift-cancelled or fuel-depleted freefall so the F1 boot
	 * thruster can fire its retro-burn landing cushion).
	 */
	public static boolean isJumpBackpackActive(ServerPlayerEntity player) {
		if (player == null) {
			return false;
		}
		BackpackCharge state = BACKPACK_STATES.get(player.getUuid());
		if (state == null) {
			return false;
		}
		if (state.specialThrustActive) {
			return true;
		}
		return state.jumpAirborne
				&& !state.jumpSneakCancelled
				&& !state.jumpEnergyLocked
				&& state.jumpEnergyPixels > 0
				&& (state.jumpKeyHeld || jumpDirectionalInput(state) || state.jumpHovering);
	}

	private static void tickJumpBackpack(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		if (!state.jumpAirborne) {
			return;
		}
		if (!player.isAlive() || player.isSpectator()) {
			state.jumpAirborne = false;
			state.jumpKeyHeld = false;
			state.jumpHovering = false;
			state.jumpSneakCancelled = false;
			player.setNoGravity(false);
			return;
		}
		if (state.jumpSneakCancelled) {
			state.jumpKeyHeld = false;
			state.jumpHovering = false;
			player.setNoGravity(false);
			if (player.isOnGround() || player.isTouchingWater()) {
				finishJumpBackpack(player, state, now);
			}
			return;
		}
		if (!canContinueJumpBackpackFlight(player)) {
			// Plan B: heavy cannons (or starting a melee attack/skill) cleanly
			// shut down flight, retract nozzles/flames, and preserve 75% glide
			// momentum with normal gravity instead of leaving stale jumpMoveX/Z.
			finishJumpBackpackOnWeaponSwitch(player, state, now);
			return;
		}
		state.jumpMaxY = Math.max(state.jumpMaxY, player.getY());
		if (now < state.jumpReadyUntil) {
			player.setNoGravity(false);
			return;
		}
		// Shut down flight automatically when descending (Space not held) and
		// touching the ground or water, instead of staying in hover/glide on the floor.
		if (!state.jumpKeyHeld && now - state.jumpStartedAt >= 3L
				&& (player.isOnGround() || player.isTouchingWater())) {
			finishJumpBackpack(player, state, now);
			return;
		}
		boolean directional = jumpDirectionalInput(state);
		boolean hovering = jumpHovering(player, state, now);
		if ((state.jumpKeyHeld || directional || hovering)
				&& !state.jumpEnergyLocked && state.jumpEnergyPixels > 0) {
			player.setNoGravity(true);
			player.removeStatusEffect(StatusEffects.SLOW_FALLING);
			playJumpThrustActivationSound(player, state);
			double moveX = state.jumpMoveX;
			double moveZ = state.jumpMoveZ;
			double speedMultiplier = state.jumpThrustTicksUsed
					< TkGun.JUMP_BACKPACK_START_BOOST_TICKS
					? TkGun.JUMP_BACKPACK_START_SPEED_MULTIPLIER : 1.0D;
			boolean unlimitedHeight = com.tk.gun.item.ArmorUpgradeData
					.hasStriderHighEnergyEngine(player);
			double remainingLift = state.jumpOriginY
					+ TkGun.JUMP_BACKPACK_MAX_HEIGHT - player.getY();
			double targetVertical;
			if (state.jumpKeyHeld) {
				if (unlimitedHeight) {
					// F1 boot thruster removes the backpack's vertical height ceiling.
					targetVertical = TkGun.JUMP_BACKPACK_BOOST_RISE * speedMultiplier;
				} else {
					// Soft ceiling taper over the top 1.8 blocks avoids hitting an invisible wall
					double ceilingScale = MathHelper.clamp(
							remainingLift / TkGun.JUMP_BACKPACK_SOFT_CEILING_BAND,
							0.0D, 1.0D);
					targetVertical = Math.max(0.0D, Math.min(
							TkGun.JUMP_BACKPACK_BOOST_RISE * speedMultiplier * ceilingScale,
							Math.max(0.0D, remainingLift)));
				}
			} else {
				targetVertical = -TkGun.JUMP_BACKPACK_HOVER_DESCENT_SPEED;
			}
			Vec3d currentVelocity = player.getVelocity();
			double horizontalSpeed = currentVelocity.horizontalLength();
			double nextX;
			double nextZ;
			if (directional) {
				// Smooth inertial acceleration & curved direction steering
				double targetX = moveX * TkGun.JUMP_BACKPACK_HORIZONTAL_SPEED * speedMultiplier;
				double targetZ = moveZ * TkGun.JUMP_BACKPACK_HORIZONTAL_SPEED * speedMultiplier;
				nextX = MathHelper.lerp(
						TkGun.JUMP_BACKPACK_HORIZONTAL_ACCEL, currentVelocity.x, targetX);
				nextZ = MathHelper.lerp(
						TkGun.JUMP_BACKPACK_HORIZONTAL_ACCEL, currentVelocity.z, targetZ);
			} else if (horizontalSpeed * TkGun.JUMP_BACKPACK_HOVER_DRAG
					<= TkGun.JUMP_BACKPACK_HOVER_STOP_SPEED) {
				nextX = 0.0D;
				nextZ = 0.0D;
			} else {
				nextX = currentVelocity.x * TkGun.JUMP_BACKPACK_HOVER_DRAG;
				nextZ = currentVelocity.z * TkGun.JUMP_BACKPACK_HOVER_DRAG;
			}
			double vyAlpha = state.jumpKeyHeld
					? TkGun.JUMP_BACKPACK_VERTICAL_ACCEL_UP
					: TkGun.JUMP_BACKPACK_VERTICAL_ACCEL_DOWN;
			double nextY = MathHelper.lerp(vyAlpha, currentVelocity.y, targetVertical);
			if (!unlimitedHeight && remainingLift <= 0.0D && nextY > 0.0D) {
				nextY = 0.0D;
			}
			player.setVelocity(nextX, nextY, nextZ);
			player.velocityModified = true;
			if (!hovering) {
				state.jumpThrustTicksUsed++;
			}
			return;
		}
		player.setNoGravity(false);
		if (!state.jumpAirborne || now - state.jumpStartedAt < 2L) {
			return;
		}
		if (player.isOnGround() || player.isTouchingWater()) {
			finishJumpBackpack(player, state, now);
		}
	}

	private static void cancelJumpBackpackBySneak(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		if (state.jumpSneakCancelled) {
			return;
		}
		state.jumpSneakCancelled = true;
		state.jumpKeyHeld = false;
		state.jumpHovering = false;
		state.jumpMoveX = 0.0D;
		state.jumpMoveZ = 0.0D;
		playJumpThrustOverSound(player, state);
		state.jumpThrustSoundPlayed = false;
		Vec3d cancelVelocity = player.getVelocity();
		player.setNoGravity(false);
		player.setVelocity(cancelVelocity.x * 0.75D,
				Math.min(-0.02D, cancelVelocity.y),
				cancelVelocity.z * 0.75D);
		player.velocityModified = true;
		syncBackpackStatus(player, state, now);
		TkGun.LOGGER.info(
				"[mechaniciancombat] jump thruster sneak cancel -> falling at y={} player={}",
				round3(player.getY()), player.getName().getString());
	}

	private static void playJumpThrustActivationSound(ServerPlayerEntity player,
			BackpackCharge state) {
		long now = player.getWorld().getTime();
		if (state.jumpThrustSoundPlayed) {
			return;
		}
		if (state.lastJumpThrustSoundAt > 0L
				&& now - state.lastJumpThrustSoundAt < 8L) {
			return;
		}
		state.jumpThrustSoundPlayed = true;
		state.lastJumpThrustSoundAt = now;
		ServerWorld world = player.getServerWorld();
		world.playSound(null,
				player.getX(), player.getY(), player.getZ(),
				SoundEvent.of(TkGun.SND_THRUSTER_ACTIVATED),
				SoundCategory.PLAYERS, 0.9F, 1.0F);
	}

	private static void playJumpThrustOverSound(ServerPlayerEntity player,
			BackpackCharge state) {
		if (!state.jumpThrustSoundPlayed) {
			return;
		}
		long now = player.getWorld().getTime();
		state.jumpThrustSoundPlayed = false;
		if (state.lastJumpThrustOverSoundAt > 0L
				&& now - state.lastJumpThrustOverSoundAt < 6L) {
			return;
		}
		state.lastJumpThrustOverSoundAt = now;
		ServerWorld world = player.getServerWorld();
		world.playSound(null,
				player.getX(), player.getY(), player.getZ(),
				SoundEvent.of(TkGun.SND_THRUSTER_OVER),
				SoundCategory.PLAYERS, 0.85F, 1.0F);
	}

	private static void finishJumpBackpackOnWeaponSwitch(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		state.jumpAirborne = false;
		state.jumpKeyHeld = false;
		state.jumpMoveX = 0.0D;
		state.jumpMoveZ = 0.0D;
		state.jumpHovering = false;
		state.jumpSneakCancelled = false;
		playJumpThrustOverSound(player, state);
		state.jumpThrustSoundPlayed = false;
		state.jumpCloseUntil = now + TkGun.JUMP_BACKPACK_CLOSE_TICKS;
		player.setNoGravity(false);
		Vec3d vel = player.getVelocity();
		player.setVelocity(vel.x * 0.75D, Math.min(vel.y, 0.05D), vel.z * 0.75D);
		player.velocityModified = true;
		syncBackpackStatus(player, state, now);
	}

	private static void finishJumpBackpack(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		boolean wasCancelled = state.jumpSneakCancelled;
		state.jumpAirborne = false;
		state.jumpKeyHeld = false;
		state.jumpMoveX = 0.0D;
		state.jumpMoveZ = 0.0D;
		state.jumpHovering = false;
		state.jumpSneakCancelled = false;
		if (!wasCancelled) {
			playJumpThrustOverSound(player, state);
		}
		state.jumpThrustSoundPlayed = false;
		state.jumpCloseUntil = now + TkGun.JUMP_BACKPACK_CLOSE_TICKS;
		player.setNoGravity(false);
		Vec3d velocity = player.getVelocity();
		player.setVelocity(velocity.x * 0.35D,
				Math.min(0.0D, velocity.y), velocity.z * 0.35D);
		player.velocityModified = true;
		syncBackpackStatus(player, state, now);
		double horizontal = Math.sqrt(
				(player.getX() - state.jumpStartX) * (player.getX() - state.jumpStartX)
				+ (player.getZ() - state.jumpStartZ) * (player.getZ() - state.jumpStartZ));
		TkGun.LOGGER.info("[mechaniciancombat] jump backpack landed -> close, height={}, distance={}, "
						+ "energy={} player={}",
				round3(state.jumpMaxY - state.jumpOriginY), round3(horizontal),
				state.jumpEnergyPixels, player.getName().getString());
	}

	public static void syncGunnerCap(ServerPlayerEntity player,
			boolean refillIfReady) {
		if (player == null) {
			return;
		}
		long now = player.getWorld().getTime();
		ItemStack backpack = com.tk.gun.item.BackpackPlatform.stack(player);
		if (!com.tk.gun.item.BackpackUpgradeData.canUseLauncher(backpack)
				|| com.tk.gun.item.BackpackUpgradeData.launcherType(backpack)
						!= com.tk.gun.item.BackpackUpgradeData.LauncherType.AUTO) {
			clearBackpackState(player);
			broadcastClearedBackpackStatus(player);
			return;
		}
		BackpackCharge state = backpackState(player, now);
		int cap = com.tk.gun.item.ArmorUpgradeData.gunnerMaxCharges(player);
		if (cap <= 0) {
			state.charges = 0;
			state.cooldownUntil = 0L;
			state.nextChargeAt = 0L;
			state.nextAutoAttackAt = 0L;
		} else if (refillIfReady && now >= state.cooldownUntil) {
			state.charges = cap;
			state.nextChargeAt = 0L;
		} else if (state.charges > cap) {
			state.charges = cap;
		}
		if (!com.tk.gun.item.ArmorUpgradeData
				.hasGunnerComputeOptimization(player)) {
			state.attackMarkEntityId = -1;
			state.attackMarkUuid = null;
			state.attackMarkUntil = 0L;
		}
		syncBackpackStatus(player, state, now);
	}

	private static void afterGunnerOwnerDamage(LivingEntity target,
			DamageSource source, float baseDamage, float damageTaken,
			boolean blocked) {
		if (blocked || damageTaken <= 0.0F || source == null
				|| !(source.getAttacker() instanceof ServerPlayerEntity player)
				|| target == null || target == player || !target.isAlive()
				|| !CombatTargeting.isTargetable(target)
				|| CombatTargeting.isFriendlyTo(target, player)) {
			return;
		}
		Entity direct = source.getSource();
		if (direct != null && direct.getCommandTags()
				.contains(CombatTargeting.BACKPACK_PROJECTILE_TAG)) {
			// Turret projectiles never refresh the Compute Optimization mark.
			return;
		}
		if (!com.tk.gun.item.ArmorUpgradeData
				.hasGunnerComputeOptimization(player)) {
			return;
		}
		ItemStack backpack = com.tk.gun.item.BackpackPlatform.stack(player);
		if (!com.tk.gun.item.BackpackUpgradeData.canUseLauncher(backpack)
				|| com.tk.gun.item.BackpackUpgradeData.launcherType(backpack)
						!= com.tk.gun.item.BackpackUpgradeData.LauncherType.AUTO) {
			return;
		}
		long now = player.getWorld().getTime();
		BackpackCharge state = backpackState(player, now);
		int previousId = state.attackMarkEntityId;
		state.attackMarkEntityId = target.getId();
		state.attackMarkUuid = target.getUuid();
		state.attackMarkUntil = now + com.tk.gun.item.ArmorUpgradeData
				.GUNNER_ATTACK_MARK_TICKS;
		state.targetEntityId = target.getId();
		state.targetUuid = target.getUuid();
		state.targetUntil = state.attackMarkUntil;
		if (previousId != target.getId()) {
			playSound(player, TkGun.SND_BACKPACK_LOCK_ON, 0.7F, 1.15F);
		}
		syncBackpackStatus(player, state, now);
	}

	private static boolean isHostileRadarTarget(LivingEntity entity) {
		return entity instanceof net.minecraft.entity.mob.Monster
				|| (entity instanceof net.minecraft.entity.mob.Angerable angerable
						&& angerable.hasAngerTime());
	}

	private static LivingEntity resolveAttackMarkTarget(
			ServerPlayerEntity player, BackpackCharge state, long now) {
		if (state.attackMarkEntityId < 0 || now >= state.attackMarkUntil
				|| !com.tk.gun.item.ArmorUpgradeData
						.hasGunnerComputeOptimization(player)) {
			state.attackMarkEntityId = -1;
			state.attackMarkUuid = null;
			state.attackMarkUntil = 0L;
			return null;
		}
		ServerWorld world = player.getServerWorld();
		Entity entity = world.getEntityById(state.attackMarkEntityId);
		if (!(entity instanceof LivingEntity living)
				|| (state.attackMarkUuid != null
						&& !state.attackMarkUuid.equals(living.getUuid()))
				|| !living.isAlive() || living.isSpectator() || !living.canHit()
				|| !CombatTargeting.isTargetable(living)
				|| CombatTargeting.isFriendlyTo(living, player)) {
			state.attackMarkEntityId = -1;
			state.attackMarkUuid = null;
			state.attackMarkUntil = 0L;
			return null;
		}
		double maxRange = com.tk.gun.item.ArmorUpgradeData
				.GUNNER_ATTACK_MARK_RANGE;
		if (living.getBoundingBox().getCenter()
				.squaredDistanceTo(player.getBoundingBox().getCenter())
				> maxRange * maxRange) {
			state.attackMarkEntityId = -1;
			state.attackMarkUuid = null;
			state.attackMarkUntil = 0L;
			return null;
		}
		return living;
	}

	private static void tickAutoBackpack(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		boolean hasLauncher = com.tk.gun.item.ArmorUpgradeData
				.hasGunnerLauncher(player);
		int maxCharges = hasLauncher
				? com.tk.gun.item.ArmorUpgradeData.gunnerMaxCharges(player) : 0;
		if (state.charges > maxCharges) {
			state.charges = maxCharges;
		}
		if (state.cooldownUntil > 0 && now >= state.cooldownUntil) {
			state.cooldownUntil = 0;
			state.charges = maxCharges;
			state.nextChargeAt = 0;
			state.autoHoldAim = false;
		}

		LivingEntity attackMark = resolveAttackMarkTarget(player, state, now);
		LivingEntity target;
		if (attackMark != null) {
			target = attackMark;
			state.targetEntityId = target.getId();
			state.targetUuid = target.getUuid();
			state.targetUntil = state.attackMarkUntil;
		} else if (state.autoActive) {
			target = activeBackpackTarget(player, state, now);
			boolean needRetarget = target == null
					|| !autoTargetVisible(player, target, state, now);
			if (!needRetarget
					&& com.tk.gun.item.ArmorUpgradeData.hasGunnerOmniRadar(player)
					&& !isAutoTargetInView(player, target, state, now)) {
				LivingEntity inViewTarget = findAutoTarget(
						player, -1, state, now, true);
				if (inViewTarget != null
						&& inViewTarget.getId() != target.getId()) {
					target = inViewTarget;
					state.targetEntityId = target.getId();
					state.targetUuid = target.getUuid();
					state.targetUntil = now + 20;
					playSound(player, TkGun.SND_BACKPACK_LOCK_ON, 0.8F, 1.0F);
				} else {
					state.targetUntil = now + 20;
				}
			} else if (needRetarget) {
				int oldTarget = state.targetEntityId;
				target = findAutoTarget(player, -1, state, now, false);
				if (oldTarget != targetId(target) && target != null) {
					playSound(player, TkGun.SND_BACKPACK_LOCK_ON, 0.8F, 1.0F);
				}
				if (target == null) {
					state.targetEntityId = -1;
					state.targetUuid = null;
					state.targetUntil = 0;
				} else {
					state.targetEntityId = target.getId();
					state.targetUuid = target.getUuid();
					state.targetUntil = now + 20;
				}
			} else {
				state.targetUntil = now + 20;
			}
		} else {
			target = null;
			if (state.targetEntityId >= 0) {
				state.targetEntityId = -1;
				state.targetUuid = null;
				state.targetUntil = 0;
			}
		}

		if (!hasLauncher) {
			FloatingTridentService.despawn(player, true);
			return;
		}
		ItemStack storedAmmo = com.tk.gun.item.BackpackAmmoData.stored(player);
		FloatingTridentService.syncWithSlot(player,
				autoSpawnPosition(player, state, target, now));
		if (now < state.cooldownUntil) {
			FloatingTridentService.enterCooldownOrbit(player);
			return;
		}

		if (FloatingTridentService.hasActive(player)) {
			FloatingTridentService.syncActiveTarget(player, target, now);
			if (target != null && state.charges > 0) {
				state.nextChargeAt = 0;
				if (now >= state.nextAutoAttackAt
						&& FloatingTridentService.tryStartStrike(player, target, now)) {
					state.charges--;
					state.lastAutoFireAt = now;
					sendBackpackFireResult(player);
					if (state.charges <= 0) {
						state.cooldownUntil = now + com.tk.gun.item.ArmorUpgradeData
								.gunnerDepletedCooldownTicks(player);
						state.nextChargeAt = 0;
						state.autoHoldAim = false;
						syncBackpackStatus(player, state, now);
					} else {
						state.nextAutoAttackAt = now
								+ FloatingTridentService.attackIntervalTicks(player);
					}
				}
				return;
			}
		} else {
			boolean hasAmmo = com.tk.gun.item.BackpackLauncherRules
					.isLaunchable(storedAmmo)
					&& !FloatingTridentService.isLoyaltyTrident(
							player.getServerWorld(), storedAmmo);
			if (target != null && hasAmmo && state.charges > 0) {
				state.nextChargeAt = 0;
				if (now >= state.nextAutoAttackAt) {
					if (fireAutoBackpack(player, state, target, now)) {
						state.lastAutoFireAt = now;
						if (state.charges > 0) {
							state.nextAutoAttackAt = now + com.tk.gun.item.ArmorUpgradeData
									.gunnerFireIntervalTicks(player);
						}
					}
				}
				return;
			}
		}

		// Standby idle recharge after 1.5s without firing (only when not depleted).
		if (state.charges < maxCharges && now >= state.lastAutoFireAt + 30L) {
			int rechargeTicks = com.tk.gun.item.ArmorUpgradeData
					.gunnerIdleRechargeTicks(player);
			if (state.nextChargeAt <= 0) {
				state.nextChargeAt = now + rechargeTicks;
			} else if (now >= state.nextChargeAt) {
				state.charges = Math.min(maxCharges, state.charges + 1);
				state.nextChargeAt = state.charges >= maxCharges
						? 0 : now + rechargeTicks;
			}
		} else if (state.charges >= maxCharges) {
			state.nextChargeAt = 0;
		}
	}

	private static int targetId(LivingEntity target) {
		return target == null ? -1 : target.getId();
	}

	private static boolean hasAggroOnPlayer(ServerPlayerEntity player,
			LivingEntity entity) {
		if (player == null || entity == null) {
			return false;
		}
		if (entity instanceof net.minecraft.entity.mob.MobEntity mob
				&& mob.getTarget() == player) {
			return true;
		}
		if (entity instanceof net.minecraft.entity.mob.Angerable angerable
				&& angerable.hasAngerTime()
				&& player.getUuid().equals(angerable.getAngryAt())) {
			return true;
		}
		return player.getAttacker() == entity;
	}

	private static boolean isWithinAutoRadarRange(ServerPlayerEntity player,
			LivingEntity target, double range) {
		Vec3d playerCenter = player.getBoundingBox().getCenter();
		Vec3d center = target.getBoundingBox().getCenter();
		double distSq = center.squaredDistanceTo(playerCenter);
		return distSq <= range * range && distSq >= 1.0E-8D;
	}

	private static boolean isAutoTargetInView(ServerPlayerEntity player,
			LivingEntity target, BackpackCharge state, long now) {
		Vec3d center = target.getBoundingBox().getCenter();
		Vec3d camera;
		double aimYaw;
		double aimPitch;
		if (state.aimUpdatedAt >= 0 && now - state.aimUpdatedAt <= 20) {
			camera = new Vec3d(
					state.aimCameraX, state.aimCameraY, state.aimCameraZ);
			aimYaw = state.aimYaw;
			aimPitch = state.aimPitch;
		} else {
			camera = player.getEyePos();
			aimYaw = player.getYaw();
			aimPitch = player.getPitch();
		}
		Vec3d forward = Vec3d.fromPolar((float) aimPitch, (float) aimYaw)
				.normalize();
		// Exclude entities standing behind the player's back (between player and
		// a third-person camera) from counting as forward in-view targets.
		if (center.subtract(player.getEyePos()).dotProduct(forward) <= 0.0D) {
			return false;
		}
		Vec3d offset = center.subtract(camera);
		double depth = offset.dotProduct(forward);
		if (depth <= 0.0D) {
			return false;
		}
		double yawRad = Math.toRadians(aimYaw);
		Vec3d right = new Vec3d(-Math.cos(yawRad), 0.0D, -Math.sin(yawRad));
		Vec3d up = right.crossProduct(forward).normalize();
		double halfH = Math.max(0.02D, Math.min(4.0D, state.aimHalfHorizontalTan));
		double halfV = Math.max(0.02D, Math.min(4.0D, state.aimHalfVerticalTan));
		return Math.abs(offset.dotProduct(right)) <= depth * halfH
				&& Math.abs(offset.dotProduct(up)) <= depth * halfV
				&& hasBlockLineOfSight(player, camera, center);
	}

	private static boolean autoTargetVisible(ServerPlayerEntity player,
			LivingEntity target, BackpackCharge state, long now) {
		if (target == null || !isHostileRadarTarget(target)) {
			return false;
		}
		double range = com.tk.gun.item.ArmorUpgradeData.gunnerRadarRange(player);
		if (!isWithinAutoRadarRange(player, target, range)) {
			return false;
		}
		if (isAutoTargetInView(player, target, state, now)) {
			return true;
		}
		return com.tk.gun.item.ArmorUpgradeData.hasGunnerOmniRadar(player)
				&& hasAggroOnPlayer(player, target)
				&& hasBlockLineOfSight(player, player.getEyePos(),
						target.getBoundingBox().getCenter());
	}

	private static LivingEntity findAutoTarget(ServerPlayerEntity player,
			int excludedEntityId, BackpackCharge state, long now,
			boolean inViewOnly) {
		ServerWorld world = player.getServerWorld();
		double range = com.tk.gun.item.ArmorUpgradeData.gunnerRadarRange(player);
		boolean omniRadar = !inViewOnly
				&& com.tk.gun.item.ArmorUpgradeData.hasGunnerOmniRadar(player);
		net.minecraft.util.math.Box search =
				player.getBoundingBox().expand(range);
		LivingEntity nearestInView = null;
		double nearestInViewDist = Double.MAX_VALUE;
		LivingEntity nearestRearAggro = null;
		double nearestRearAggroDist = Double.MAX_VALUE;
		for (LivingEntity candidate : world.getEntitiesByClass(LivingEntity.class, search,
				entity -> entity != player && entity.getId() != excludedEntityId
						&& entity.isAlive() && !entity.isSpectator()
						&& entity.canHit() && CombatTargeting.isTargetable(entity)
						&& !CombatTargeting.isFriendlyTo(entity, player)
						&& isHostileRadarTarget(entity))) {
			if (!isWithinAutoRadarRange(player, candidate, range)) {
				continue;
			}
			double distance = candidate.squaredDistanceTo(player);
			if (isAutoTargetInView(player, candidate, state, now)) {
				if (distance < nearestInViewDist) {
					nearestInView = candidate;
					nearestInViewDist = distance;
				}
			} else if (omniRadar
					&& hasAggroOnPlayer(player, candidate)
					&& hasBlockLineOfSight(player, player.getEyePos(),
							candidate.getBoundingBox().getCenter())) {
				if (distance < nearestRearAggroDist) {
					nearestRearAggro = candidate;
					nearestRearAggroDist = distance;
				}
			}
		}
		return nearestInView != null ? nearestInView : nearestRearAggro;
	}

	private static void toggleAutoBackpack(ServerPlayerEntity player,
			BackpackCharge state, com.tk.gun.net.CombatBackpackFirePayload payload,
			long now) {
		if (state.autoActive) {
			stopAutoBackpack(player, state, now, false, true);
			sendBackpackFireResult(player);
			return;
		}
		captureAutoSpawnOffset(player, state, payload);
		state.autoActive = true;
		state.autoHoldAim = false;
		state.autoShotsOnTarget = 0;
		LivingEntity target = resolveAttackMarkTarget(player, state, now);
		if (target == null) {
			target = findAutoTarget(player, -1, state, now, false);
		}
		boolean hasLauncher = com.tk.gun.item.ArmorUpgradeData
				.hasGunnerLauncher(player);
		ItemStack storedOnToggle = com.tk.gun.item.BackpackAmmoData.stored(player);
		if (hasLauncher) {
			FloatingTridentService.syncWithSlot(player,
					autoSpawnPosition(player, state, target, now));
		}
		if (target != null) {
			state.targetEntityId = target.getId();
			state.targetUuid = target.getUuid();
			state.targetUntil = target.getId() == state.attackMarkEntityId
					? state.attackMarkUntil : now + 20;
			playSound(player, TkGun.SND_BACKPACK_LOCK_ON, 0.8F, 1.0F);
			if (hasLauncher && now >= state.cooldownUntil
					&& now >= state.nextAutoAttackAt && state.charges > 0) {
				if (FloatingTridentService.hasActive(player)) {
					if (FloatingTridentService.tryStartStrike(player, target, now)) {
						state.charges--;
						state.lastAutoFireAt = now;
						if (state.charges <= 0) {
							state.cooldownUntil = now + com.tk.gun.item.ArmorUpgradeData
									.gunnerDepletedCooldownTicks(player);
							state.nextChargeAt = 0;
							state.autoHoldAim = false;
						} else {
							state.nextAutoAttackAt = now
									+ FloatingTridentService.attackIntervalTicks(player);
						}
					}
				} else if (com.tk.gun.item.BackpackLauncherRules.isLaunchable(storedOnToggle)
						&& !FloatingTridentService.isLoyaltyTrident(
								player.getServerWorld(), storedOnToggle)) {
					if (fireAutoBackpack(player, state, target, now)) {
						state.lastAutoFireAt = now;
						if (state.charges > 0) {
							state.nextAutoAttackAt = now + com.tk.gun.item.ArmorUpgradeData
									.gunnerFireIntervalTicks(player);
						}
					}
				}
			}
		}
		syncBackpackStatus(player, state, now);
		sendBackpackFireResult(player);
	}

	private static void captureAutoSpawnOffset(ServerPlayerEntity player,
			BackpackCharge state, com.tk.gun.net.CombatBackpackFirePayload payload) {
		long now = player.getWorld().getTime();
		if (Double.isFinite(payload.x()) && Double.isFinite(payload.y())
				&& Double.isFinite(payload.z())) {
			Vec3d offset = new Vec3d(payload.x(), payload.y(), payload.z())
					.subtract(player.getPos());
			updateAutoMuzzleWorldOffset(state, offset.x, offset.y, offset.z, now);
		}
	}

	private static boolean updateAutoMuzzleWorldOffset(BackpackCharge state,
			double dx, double dy, double dz, long now) {
		if (!Double.isFinite(dx) || !Double.isFinite(dy) || !Double.isFinite(dz)) {
			return false;
		}
		if (dx * dx + dy * dy + dz * dz > 9.0D) {
			return false;
		}
		state.frontOffsetX = dx;
		state.frontOffsetY = dy;
		state.frontOffsetZ = dz;
		state.hasAutoSpawnOffset = true;
		state.autoSpawnOffsetUpdatedAt = now;
		return true;
	}

	private static Vec3d autoSpawnPosition(ServerPlayerEntity player,
			BackpackCharge state, LivingEntity target, long now) {
		if (state.hasAutoSpawnOffset
				&& state.autoSpawnOffsetUpdatedAt >= 0L
				&& now - state.autoSpawnOffsetUpdatedAt <= 10L) {
			return player.getPos().add(
					state.frontOffsetX, state.frontOffsetY, state.frontOffsetZ);
		}
		// First-person fallback: model auto_C1..auto_front sits on the player's
		// LEFT shoulder (negative geo X maps to +X left when bodyYaw == 0).
		double bodyRad = Math.toRadians(player.getBodyYaw());
		Vec3d left = new Vec3d(Math.cos(bodyRad), 0.0D, Math.sin(bodyRad));
		Vec3d forward = new Vec3d(-Math.sin(bodyRad), 0.0D, Math.cos(bodyRad));
		Vec3d shoulderPivot = player.getPos()
				.add(0.0D, player.getStandingEyeHeight() - 0.12D, 0.0D)
				.add(left.multiply(0.68D))
				.add(forward.multiply(-0.25D));
		if (target != null && target.isAlive()) {
			Vec3d toTarget = target.getBoundingBox().getCenter()
					.subtract(shoulderPivot);
			if (toTarget.lengthSquared() > 1.0E-6D) {
				return shoulderPivot.add(toTarget.normalize().multiply(0.35D));
			}
		}
		return shoulderPivot.add(forward.multiply(0.35D));
	}

	private static boolean fireAutoBackpack(ServerPlayerEntity player,
			BackpackCharge state, LivingEntity target, long now) {
		ItemStack stored = com.tk.gun.item.BackpackAmmoData.stored(player);
		if (!com.tk.gun.item.BackpackLauncherRules.isLaunchable(stored)
				|| FloatingTridentService.isLoyaltyTrident(
						player.getServerWorld(), stored)
				|| state.charges <= 0) {
			return false;
		}
		Vec3d spawn = autoSpawnPosition(player, state, target, now);
		Vec3d targetCenter = target.getBoundingBox().getCenter();
		Vec3d targetTickVel = new Vec3d(
				target.getX() - target.prevX,
				target.getY() - target.prevY,
				target.getZ() - target.prevZ);
		if (targetTickVel.lengthSquared() <= 2.25D) {
			double dist = targetCenter.distanceTo(spawn);
			double leadTicks = Math.min(4.0D, dist / 2.2D);
			targetCenter = targetCenter.add(targetTickVel.multiply(leadTicks));
		}
		Vec3d direction = targetCenter.subtract(spawn).normalize();
		if (direction.lengthSquared() < 1.0E-8D) {
			return false;
		}
		ItemStack launched = stored.copyWithCount(1);
		if (launched.isOf(Items.FIREWORK_ROCKET)) {
			com.tk.gun.item.BackpackFireworkData.markNoSelfDamage(launched);
		}
		Entity projectile = createBackpackProjectile(player, launched, spawn, direction);
		if (projectile == null) {
			return false;
		}
		if (projectile instanceof net.minecraft.entity.projectile.FireworkRocketEntity rocket) {
			((com.tk.gun.mixin.FireworkRocketEntityAccessor) rocket)
					.mechaniciancombat$setLifeTime(80);
		}
		projectile.addCommandTag(CombatTargeting.BACKPACK_PROJECTILE_TAG);
		projectile.refreshPositionAndAngles(
				spawn.x, spawn.y, spawn.z,
				projectile.getYaw(), projectile.getPitch());
		BACKPACK_PROJECTILES.put(projectile.getUuid(),
				now + BACKPACK_PROJECTILE_TRACK_TICKS);
		if (!player.getServerWorld().spawnEntity(projectile)) {
			BACKPACK_PROJECTILES.remove(projectile.getUuid());
			return false;
		}
		if (!com.tk.gun.item.BackpackLauncherRules.isTridentLike(launched)) {
			trackBackpackTurretProjectile(player.getServerWorld(), projectile,
					target, now);
		}
		com.tk.gun.item.BackpackAmmoData.consumeOne(player);
		state.charges--;
		playBackpackLaunchSound(player.getServerWorld(), spawn, launched);
		sendBackpackFireResult(player);
		if (state.charges <= 0) {
			state.cooldownUntil = now + com.tk.gun.item.ArmorUpgradeData
					.gunnerDepletedCooldownTicks(player);
			state.nextChargeAt = 0;
			state.autoHoldAim = false;
			syncBackpackStatus(player, state, now);
		}
		return true;
	}

	private static void stopAutoBackpack(ServerPlayerEntity player,
			BackpackCharge state, long now, boolean depleted, boolean holdAim) {
		state.autoActive = false;
		state.autoHoldAim = holdAim;
		state.nextAutoAttackAt = 0;
		state.autoShotsOnTarget = 0;
		LivingEntity attackMark = resolveAttackMarkTarget(player, state, now);
		if (attackMark != null) {
			state.targetEntityId = attackMark.getId();
			state.targetUuid = attackMark.getUuid();
			state.targetUntil = state.attackMarkUntil;
		} else {
			FloatingTridentService.recallToOrbit(player);
			state.targetEntityId = -1;
			state.targetUuid = null;
			state.targetUntil = 0;
		}
		int maxCharges = com.tk.gun.item.ArmorUpgradeData
				.gunnerMaxCharges(player);
		if (depleted && state.charges <= 0) {
			state.cooldownUntil = now + com.tk.gun.item.ArmorUpgradeData
					.gunnerDepletedCooldownTicks(player);
			state.nextChargeAt = 0;
			state.autoHoldAim = false;
		} else if (state.charges < maxCharges) {
			state.nextChargeAt = now + com.tk.gun.item.ArmorUpgradeData
					.gunnerIdleRechargeTicks(player);
		}
		syncBackpackStatus(player, state, now);
	}

	private static void clearBackpackState(ServerPlayerEntity player) {
		FloatingTridentService.despawn(player, false);
		BackpackCharge state = BACKPACK_STATES.remove(player.getUuid());
		if (state == null) {
			return;
		}
		clearMissileTargets(player, state);
		if (state.jumpAirborne) {
			player.setNoGravity(false);
		}
	}

	private static void broadcastClearedBackpackStatus(
			ServerPlayerEntity player) {
		com.tk.gun.net.CombatBackpackStatusPayload cleared =
				new com.tk.gun.net.CombatBackpackStatusPayload(
						player.getId(),
						-1,
						com.tk.gun.net.CombatBackpackStatusPayload.PHASE_READY,
						0,
						0,
						0,
						com.tk.gun.net.CombatBackpackStatusPayload.MISSILE_NONE,
						TkGun.JUMP_BACKPACK_ENERGY_MAX_PIXELS,
						false,
						new int[0]);
		sendToNearbyViewers(player, player.getPos(), cleared);
	}

	/**
	 * Reconciles active profession skills, runtime caches and client mirrors
	 * immediately after the equipped undersuit is swapped via the U slot.
	 */
	public static void onUndersuitReplaced(ServerPlayerEntity player,
			com.tk.gun.item.SuitProfession oldProfession,
			com.tk.gun.item.SuitProfession newProfession) {
		if (player == null || newProfession == null) {
			return;
		}
		boolean professionChanged = oldProfession == null
				|| !oldProfession.id().equals(newProfession.id());
		long now = player.getWorld().getTime();
		PState st = STATES.get(player.getUuid());
		if (professionChanged) {
			cleanupWarBannerForPlayer(player);
			finishBackpackSpecialThrust(player, now);
			clearBackpackState(player);
			sendBackpackFireResult(player);
			SoulAnchorSkillService.finishForPlayer(player);
			if (st != null) {
				stopArmorDodge(player, st, now, "profession switch");
				st.armorDodgeCooldownUntil = 0L;
				st.armorDodgeDimension = "";
				GunStateMachine.clearDash(player);
			}
			player.getItemCooldownManager().remove(WAR_BANNER);
			player.getItemCooldownManager().remove(JUMP_BACKPACK_THRUSTER);
			player.getItemCooldownManager().remove(MISSILE_BOX);
			player.getItemCooldownManager().remove(SOUL_ANCHOR_PART);
			player.getItemCooldownManager().remove(SOUL_CHAIN);
			player.getItemCooldownManager().remove(BOOT_THRUSTER_PART);
			player.getItemCooldownManager().remove(PORTABLE_LAUNCHER);
			player.getItemCooldownManager().remove(AUTO_PORTABLE_LAUNCHER);
			player.getItemCooldownManager().remove(SUMMON_ANTENNA);
			player.getItemCooldownManager().remove(GOLEM_DISPATCH_CAPSULE);
			player.getItemCooldownManager().remove(FORTRESS_DISPATCH_CAPSULE);
			ArmorAbilities.resetForProfessionSwitch(player);
			if (newProfession.intrinsicBackpackCore()) {
				TkGun.ensureWardenEnergyCore(player);
			}
			ItemStack nextBackpack = com.tk.gun.item.BackpackPlatform.stack(player);
			if (com.tk.gun.item.BackpackUpgradeData.canUseLauncher(nextBackpack)) {
				syncBackpackStatus(player, backpackState(player, now), now);
			} else {
				broadcastClearedBackpackStatus(player);
			}
			syncHeraldState(player);
			com.tk.gun.item.BackpackPlatform.broadcastState(player);
			rebroadcast(player);
			TkGun.LOGGER.info(
					"[mechaniciancombat] undersuit profession switched {} -> {} player={}",
					oldProfession == null ? "none" : oldProfession.id(),
					newProfession.id(),
					player.getName().getString());
			return;
		}
		if (newProfession.intrinsicBackpackCore()) {
			TkGun.ensureWardenEnergyCore(player);
		}
		ItemStack activeBackpack = com.tk.gun.item.BackpackPlatform.stack(player);
		if (com.tk.gun.item.BackpackUpgradeData.launcherType(activeBackpack)
				!= com.tk.gun.item.BackpackUpgradeData.LauncherType.BATTLE_BANNER) {
			cleanupWarBannerForPlayer(player);
		}
		if (!com.tk.gun.item.ArmorUpgradeData.canUseStriderFreeFlight(player)) {
			clearJumpFlightForPlayer(player);
		}
		if (!com.tk.gun.item.ArmorUpgradeData.hasSuitPart(
				player, com.tk.gun.item.ArmorPartItem.Kind.C1)) {
			player.getItemCooldownManager().remove(UNDYING_TOTEM_PART);
		}
		if (!com.tk.gun.item.ArmorUpgradeData.hasSuitPart(
				player, com.tk.gun.item.ArmorPartItem.Kind.C2)) {
			player.getItemCooldownManager().remove(PAULDRON_LEFT);
		}
		if (!com.tk.gun.item.BackpackLauncherRules
				.isBattleBannerInstalled(player)) {
			player.getItemCooldownManager().remove(WAR_BANNER);
		}
		if (!com.tk.gun.item.BackpackUpgradeData.canUseMissileBox(activeBackpack)) {
			player.getItemCooldownManager().remove(MISSILE_BOX);
		}
		clearBackpackState(player);
		if (com.tk.gun.item.BackpackUpgradeData.canUseLauncher(activeBackpack)) {
			syncBackpackStatus(player, backpackState(player, now), now);
		} else {
			broadcastClearedBackpackStatus(player);
		}
		if (!com.tk.gun.item.ArmorUpgradeData.hasSuitPart(
				player, com.tk.gun.item.ArmorPartItem.Kind.C3)
				|| !com.tk.gun.item.ArmorUpgradeData.hasSuitPart(
						player, com.tk.gun.item.ArmorPartItem.Kind.T1)) {
			SoulAnchorSkillService.finishForPlayer(player);
		}
		if (!ArmorAbilities.hasBootThruster(player)) {
			ArmorAbilities.clearBootState(player);
		}
		if (st != null && !com.tk.gun.item.MechanicianUndersuitItem
				.canUseArmorDodge(player)) {
			stopArmorDodge(player, st, now, "undersuit swap");
		}
		ArmorAbilities.syncShieldCap(player, false);
		syncMissileBoxCap(player, false);
		syncGunnerCap(player, false);
		syncHeraldState(player);
		ArmorAbilities.sendSnapshot(player);
		com.tk.gun.item.BackpackPlatform.broadcastState(player);
		rebroadcast(player);
	}

	private static void launchBackpackProjectile(ServerPlayerEntity player,
			com.tk.gun.net.CombatBackpackFirePayload payload, LivingEntity target,
			BackpackCharge state) {
		long now = player.getWorld().getTime();

		ItemStack stored = com.tk.gun.item.BackpackAmmoData.stored(player);
		if (!com.tk.gun.item.BackpackLauncherRules.isLaunchable(stored)) {
			sendBackpackFireResult(player);
			return;
		}

		Vec3d requested = new Vec3d(payload.x(), payload.y(), payload.z());
		Vec3d fallback = player.getPos().add(0.0D, player.getStandingEyeHeight() - 0.15D, 0.0D);
		Vec3d spawn = Double.isFinite(requested.x) && Double.isFinite(requested.y)
				&& Double.isFinite(requested.z) && player.squaredDistanceTo(requested) <= 64.0D
				? requested : fallback;
		Vec3d targetCenter = target == null
				? crosshairAimPoint(player, payload)
				: target.getBoundingBox().getCenter();
		Vec3d direction = targetCenter.subtract(spawn).normalize();
		if (direction.lengthSquared() < 1.0E-8D) {
			direction = player.getRotationVector();
		}
		ItemStack launchedStack = stored.copyWithCount(1);
		Entity projectile = createBackpackProjectile(player, launchedStack, spawn, direction);
		if (projectile == null) {
			sendBackpackFireResult(player);
			return;
		}
		projectile.addCommandTag(CombatTargeting.BACKPACK_PROJECTILE_TAG);
		projectile.setPosition(spawn.x, spawn.y, spawn.z);
		BACKPACK_PROJECTILES.put(projectile.getUuid(),
				now + BACKPACK_PROJECTILE_TRACK_TICKS);
		if (!player.getServerWorld().spawnEntity(projectile)) {
			BACKPACK_PROJECTILES.remove(projectile.getUuid());
			sendBackpackFireResult(player);
			return;
		}
		if (target != null && target.isAlive()
				&& !com.tk.gun.item.BackpackLauncherRules.isTridentLike(launchedStack)) {
			trackBackpackTurretProjectile(player.getServerWorld(), projectile,
					target, now);
		}
		playBackpackLaunchSound(player.getServerWorld(), spawn, launchedStack);
		com.tk.gun.item.BackpackAmmoData.consumeOne(player);
		state.charges = Math.max(0, state.charges - 1);
		if (state.charges == 0) {
			clearBackpackTarget(state, now);
			state.cooldownUntil = now + BACKPACK_FIREWORK_COOLDOWN_TICKS;
			state.nextChargeAt = 0;
		}
		syncBackpackStatus(player, state, now);
		sendBackpackFireResult(player);
		TkGun.LOGGER.info("[mechaniciancombat] 战斗背包烟花：从({}, {}, {})向({}, {}, {})以弩速发射 玩家={}",
				round3(spawn.x), round3(spawn.y), round3(spawn.z),
				round3(direction.x), round3(direction.y), round3(direction.z),
				player.getName().getString());
	}

	private static Entity createBackpackProjectile(ServerPlayerEntity player, ItemStack stack,
			Vec3d spawn, Vec3d direction) {
		ServerWorld world = player.getServerWorld();
		if (stack.isOf(Items.FIREWORK_ROCKET)) {
			com.tk.gun.item.BackpackFireworkData.markNoSelfDamage(stack);
			var rocket = new net.minecraft.entity.projectile.FireworkRocketEntity(
					world, stack, player, spawn.x, spawn.y, spawn.z, true);
			rocket.setVelocity(direction.multiply(1.6D));
			return rocket;
		}
		if (stack.isOf(Items.TIPPED_ARROW)) {
			var arrow = new ArrowEntity(world, player, stack, stack.copy());
			arrow.setVelocity(direction.multiply(2.5D));
			return arrow;
		}
		if (stack.isOf(Items.WIND_CHARGE)) {
			var windCharge = new net.minecraft.entity.projectile.WindChargeEntity(
					player, world, spawn.x, spawn.y, spawn.z);
			windCharge.setVelocity(direction.multiply(1.6D));
			return windCharge;
		}
		if (stack.isOf(Items.FIRE_CHARGE)) {
			Vec3d velocity = direction.multiply(1.6D);
			var fireball = new net.minecraft.entity.projectile.SmallFireballEntity(
					world, player, velocity);
			fireball.setPosition(spawn.x, spawn.y, spawn.z);
			fireball.setVelocity(velocity);
			return fireball;
		}
		if (stack.isOf(Items.TNT)) {
			ItemStack rocketStack = new ItemStack(Items.FIREWORK_ROCKET);
			com.tk.gun.item.BackpackFireworkData.markNoSelfDamage(rocketStack);
			com.tk.gun.item.BackpackFireworkData.markMissileVisual(rocketStack);
			com.tk.gun.item.BackpackFireworkData.markTntPayload(rocketStack);
			var rocket = new net.minecraft.entity.projectile.FireworkRocketEntity(
					world, rocketStack, player, spawn.x, spawn.y, spawn.z, true);
			((com.tk.gun.mixin.FireworkRocketEntityAccessor) rocket)
					.mechaniciancombat$setLifeTime(80);
			rocket.setVelocity(direction.multiply(1.6D));
			return rocket;
		}
		if (stack.getItem() instanceof TridentItem) {
			TridentEntity trident;
			if (BOLT != null && stack.isOf(BOLT)) {
				var molten = new com.tk.gun.entity.MoltenTridentEntity(
						MOLTEN_TRIDENT_ENTITY, world, player, stack);
				molten.setGunFired(true);
				if (player.isInCreativeMode()) {
					molten.pickupType =
							net.minecraft.entity.projectile.PersistentProjectileEntity.PickupPermission.CREATIVE_ONLY;
				}
				float yaw = (float) Math.toDegrees(Math.atan2(-direction.x, direction.z));
				float pitch = (float) Math.toDegrees(Math.atan2(-direction.y,
						Math.sqrt(direction.x * direction.x + direction.z * direction.z)));
				molten.refreshPositionAndAngles(spawn.x, spawn.y, spawn.z, yaw, pitch);
				molten.prevYaw = yaw;
				molten.prevPitch = pitch;
				trident = molten;
			} else {
				trident = new TridentEntity(world, player, stack);
			}
			trident.setVelocity(direction.multiply(2.5D));
			return trident;
		}
		return null;
	}

	public static void detonateBackpackTntMissile(ServerWorld world,
			net.minecraft.entity.projectile.FireworkRocketEntity rocket) {
		Vec3d pos = rocket.getPos();
		Entity owner = rocket.getOwner();
		double radius = 8.0D;
		net.minecraft.util.math.Box area = new net.minecraft.util.math.Box(
				pos.x - radius, pos.y - radius, pos.z - radius,
				pos.x + radius, pos.y + radius, pos.z + radius);
		net.minecraft.entity.damage.DamageSource source =
				world.getDamageSources().explosion(rocket, owner);
		boolean damagedAny = false;
		for (LivingEntity living : world.getEntitiesByClass(
				LivingEntity.class, area,
				e -> e != owner && e.isAlive() && !e.isSpectator()
						&& e.canHit() && e.isAttackable()
						&& CombatTargeting.isTargetable(e)
						&& !CombatTargeting.isFriendlyTo(e, owner))) {
			double dist = living.getPos().distanceTo(pos);
			double distRatio = dist / radius;
			if (distRatio > 1.0D) {
				continue;
			}
			double dx = living.getX() - pos.x;
			double dy = living.getEyeY() - pos.y;
			double dz = living.getZ() - pos.z;
			double dirLen = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (dirLen < 1.0E-5D) {
				dx = 0.0D;
				dy = 1.0D;
				dz = 0.0D;
				dirLen = 1.0D;
			}
			float exposure = net.minecraft.world.explosion.Explosion.getExposure(pos, living);
			double impact = (1.0D - distRatio) * exposure;
			float damage = (float) ((int) ((impact * impact + impact) / 2.0D * 7.0D * radius + 1.0D));
			if (damage <= 0.0F) {
				continue;
			}
			if (living.damage(source, damage)) {
				damagedAny = true;
				if (impact > 0.0D) {
					double invLen = impact / dirLen;
					living.setVelocity(living.getVelocity().add(
							dx * invLen, dy * invLen, dz * invLen));
				}
			}
		}
		world.spawnParticles(ParticleTypes.EXPLOSION_EMITTER,
				pos.x, pos.y, pos.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
		world.spawnParticles(ParticleTypes.FLAME,
				pos.x, pos.y, pos.z, 18, 0.45D, 0.45D, 0.45D, 0.12D);
		world.spawnParticles(ParticleTypes.SMOKE,
				pos.x, pos.y, pos.z, 14, 0.40D, 0.40D, 0.40D, 0.06D);
		float pitch = (1.0F + (world.random.nextFloat() - world.random.nextFloat()) * 0.2F) * 0.7F;
		world.playSound(null, pos.x, pos.y, pos.z,
				SoundEvents.ENTITY_GENERIC_EXPLODE.value(),
				SoundCategory.BLOCKS, 4.0F, pitch);
		if (damagedAny && owner instanceof ServerPlayerEntity player) {
			sendHitConfirmation(player, true,
					SoundEvents.ITEM_TRIDENT_HIT.getId(), 1.0F, 2.0F);
		}
	}

	private static void playBackpackLaunchSound(ServerWorld world, Vec3d position,
			ItemStack stack) {
		SoundEvent sound;
		if (stack.isOf(Items.FIREWORK_ROCKET) || stack.isOf(Items.TNT)) {
			sound = SoundEvents.ENTITY_FIREWORK_ROCKET_LAUNCH;
		} else if (stack.isOf(Items.FIRE_CHARGE)) {
			sound = SoundEvents.ITEM_FIRECHARGE_USE;
		} else if (stack.isOf(Items.TIPPED_ARROW)) {
			sound = SoundEvents.ENTITY_ARROW_SHOOT;
		} else if (stack.isOf(Items.WIND_CHARGE)) {
			sound = SoundEvents.ENTITY_WIND_CHARGE_THROW;
		} else if (stack.getItem() instanceof TridentItem) {
			sound = SoundEvents.ITEM_TRIDENT_THROW.value();
		} else {
			return;
		}
		world.playSound(null, position.x, position.y, position.z, sound,
				SoundCategory.PLAYERS, 1.0F, 1.0F);
	}

	private static Vec3d crosshairAimPoint(ServerPlayerEntity player,
			com.tk.gun.net.CombatBackpackFirePayload payload) {
		Vec3d camera = new Vec3d(payload.cameraX(), payload.cameraY(), payload.cameraZ());
		Vec3d forward = Vec3d.fromPolar(
				(float) payload.cameraPitch(), (float) payload.cameraYaw());
		if (!Double.isFinite(camera.x) || !Double.isFinite(camera.y)
				|| !Double.isFinite(camera.z)
				|| camera.squaredDistanceTo(player.getEyePos()) > 4096.0D
				|| forward.lengthSquared() < 1.0E-8D) {
			camera = player.getEyePos();
			forward = player.getRotationVector();
		}
		return camera.add(forward.multiply(128.0D));
	}

	private static void clearBackpackMarker(ServerPlayerEntity player,
			BackpackCharge state, long now) {
		clearBackpackTarget(state, now);
	}

	public static void restoreBackpackChargeAfterLoyalty(ServerPlayerEntity player) {
		long now = player.getWorld().getTime();
		BackpackCharge state = backpackState(player, now);
		if (state.cooldownUntil > 0) {
			state.cooldownUntil = 0;
			state.charges = BACKPACK_MAX_CHARGES;
			state.nextChargeAt = 0;
		} else if (state.charges < BACKPACK_MAX_CHARGES) {
			state.charges++;
			state.nextChargeAt = state.charges >= BACKPACK_MAX_CHARGES
					? 0 : now + BACKPACK_CHARGE_INTERVAL_TICKS;
		}
		syncBackpackStatus(player, state, now);
	}

	public static boolean isBackpackProjectile(Entity entity) {
		return entity != null && BACKPACK_PROJECTILES.containsKey(entity.getUuid());
	}

	private static void tickBackpackProjectiles(MinecraftServer server) {
		FloatingTridentService.tick(server);
		long overworldNow = server.getOverworld().getTime();
		Iterator<Map.Entry<UUID, Long>> iterator = BACKPACK_PROJECTILES.entrySet().iterator();
		while (iterator.hasNext()) {
			if (iterator.next().getValue() < overworldNow) {
				iterator.remove();
			}
		}
		Iterator<Map.Entry<UUID, MissileTracker>> missiles =
				MISSILE_TRACKERS.entrySet().iterator();
		while (missiles.hasNext()) {
			Map.Entry<UUID, MissileTracker> entry = missiles.next();
			MissileTracker tracker = entry.getValue();
			long worldNow = tracker.world.getTime();
			Entity projectile = ProjectileLifecycle.active(tracker, worldNow);
			if (projectile == null) {
				missiles.remove();
				continue;
			}
			LivingEntity living = resolveMissileTarget(tracker, projectile);
			if (living == null) {
				// Target lost: detonate the missile immediately (no auto-retargeting,
				// preserving realistic salvo attrition when targets die mid-flight).
				detonateLostMissile(tracker.world, projectile);
				missiles.remove();
				continue;
			}
			if (!tracker.tracking) {
				long coldAge = worldNow - tracker.launchedAt;
				if (coldAge < MISSILE_BOX_COLD_IGNITE_TICKS) {
					tracker.coldVelocity = new Vec3d(
							tracker.coldVelocity.x * MISSILE_BOX_COLD_DRAG,
							tracker.coldVelocity.y * 0.82D - MISSILE_BOX_COLD_GRAVITY,
							tracker.coldVelocity.z * MISSILE_BOX_COLD_DRAG);
					projectile.setVelocity(tracker.coldVelocity);
					projectile.velocityModified = true;
					continue;
				}
				// Stage 2: hot rocket ignition (reveals group F flame on client via setSilent(false))
				tracker.tracking = true;
				tracker.ignitedAt = worldNow;
				tracker.ignitionY = projectile.getY();
				tracker.descending = false;
				projectile.setNoGravity(false);
				projectile.setSilent(false);
				Vec3d pos = projectile.getPos();
				tracker.world.spawnParticles(ParticleTypes.FLAME,
						pos.x, pos.y, pos.z,
						10, 0.14D, 0.14D, 0.14D, 0.06D);
				tracker.world.spawnParticles(ParticleTypes.CLOUD,
						pos.x, pos.y, pos.z,
						6, 0.16D, 0.16D, 0.16D, 0.04D);
				tracker.world.spawnParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
						pos.x, pos.y, pos.z,
						2, 0.08D, 0.08D, 0.08D, 0.02D);
				tracker.world.playSound(null, pos.x, pos.y, pos.z,
						SoundEvent.of(TkGun.SND_VENT), SoundCategory.PLAYERS,
						0.65F, 1.35F);
				if (projectile instanceof net.minecraft.entity.projectile.FireworkRocketEntity rocket) {
					playBackpackLaunchSound(tracker.world, pos, rocket.getStack());
				}
				Vec3d startDir = tracker.coldVelocity.lengthSquared() > 1.0E-5D
						? tracker.coldVelocity.normalize()
						: tracker.coldDirection;
				Vec3d toTarget = living.getBoundingBox().getCenter().subtract(pos);
				Vec3d horizontal = new Vec3d(toTarget.x, 0.0D, toTarget.z);
				if (horizontal.lengthSquared() > 1.0E-6D) {
					horizontal = horizontal.normalize();
				} else {
					horizontal = new Vec3d(startDir.x, 0.0D, startDir.z).normalize();
				}
				Vec3d climbGoal = horizontal.multiply(MISSILE_BOX_ASCENT_HORIZONTAL)
						.add(0.0D, 1.0D, 0.0D).normalize();
				Vec3d smoothStart = rotateTowards(startDir, climbGoal,
						Math.toRadians(38.0D));
				projectile.setVelocity(smoothStart.multiply(MISSILE_BOX_IGNITE_START_SPEED));
				projectile.velocityModified = true;
				continue;
			}
			Vec3d currentVelocity = projectile.getVelocity();
			Vec3d current = currentVelocity.lengthSquared() < 1.0E-8D
					? projectile.getRotationVector()
					: currentVelocity.normalize();
			long ascentAge = worldNow - tracker.ignitedAt;
			double speedRamp = MathHelper.clamp(ascentAge / 4.0D, 0.0D, 1.0D);
			double currentSpeed = MathHelper.lerp(
					speedRamp, MISSILE_BOX_IGNITE_START_SPEED,
					MISSILE_BOX_IGNITED_SPEED);

			if (!tracker.descending) {
				// Indoor low-ceiling guard (sampled every 2 ticks to cut raycasts in half).
				Vec3d pos = projectile.getPos();
				boolean lowCeiling = false;
				if ((ascentAge & 1L) == 0L) {
					net.minecraft.util.hit.BlockHitResult ceilingHit = tracker.world.raycast(
							new net.minecraft.world.RaycastContext(
									pos, pos.add(0.0D, 2.2D, 0.0D),
									net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
									net.minecraft.world.RaycastContext.FluidHandling.NONE,
									projectile));
					lowCeiling = ceilingHit.getType()
							== net.minecraft.util.hit.HitResult.Type.BLOCK;
				}
				boolean risenEnough = projectile.getY()
						- tracker.ignitionY >= MISSILE_BOX_ASCENT_HEIGHT;
				if (!lowCeiling
						&& (ascentAge < MISSILE_BOX_ASCENT_TICKS
								|| (!risenEnough && ascentAge < MISSILE_BOX_MAX_ASCENT_TICKS))) {
					Vec3d targetOffset = living.getBoundingBox().getCenter()
							.subtract(pos);
					Vec3d horizontal = new Vec3d(targetOffset.x, 0.0D,
							targetOffset.z);
					if (horizontal.lengthSquared() < 1.0E-6D) {
						horizontal = new Vec3d(current.x, 0.0D, current.z);
					}
					horizontal = horizontal.normalize();
					// Subtle lateral weave per missile index for layered Macross-style arcs.
					double weaveSign = (tracker.sequence & 1) == 0 ? 1.0D : -1.0D;
					Vec3d sideVec = new Vec3d(-horizontal.z, 0.0D, horizontal.x);
					Vec3d ascentTarget = horizontal
							.multiply(MISSILE_BOX_ASCENT_HORIZONTAL)
							.add(sideVec.multiply(weaveSign * 0.16D))
							.add(0.0D, 1.0D, 0.0D).normalize();
					Vec3d steered = rotateTowards(current, ascentTarget,
							MISSILE_BOX_TURN_RADIANS);
					projectile.setVelocity(steered.multiply(currentSpeed));
					projectile.velocityModified = true;
					continue;
				}
				tracker.descending = true;
			}
			Vec3d desired = living.getBoundingBox().getCenter()
					.subtract(projectile.getPos()).normalize();
			Vec3d steered = rotateTowards(current, desired,
					MISSILE_BOX_TURN_RADIANS);
			projectile.setVelocity(steered.multiply(currentSpeed));
			projectile.velocityModified = true;
		}
		Iterator<Map.Entry<UUID, PortableProjectileTracker>> portable =
				PORTABLE_PROJECTILE_TRACKERS.entrySet().iterator();
		while (portable.hasNext()) {
			Map.Entry<UUID, PortableProjectileTracker> entry = portable.next();
			PortableProjectileTracker tracker = entry.getValue();
			Entity projectile = ProjectileLifecycle.active(tracker, tracker.world.getTime());
			Entity target = tracker.world.getEntityById(tracker.targetEntityId);
			if (projectile == null) {
				Entity retiring = tracker.world.getEntity(
						tracker.projectileUuid);
				if (retiring != null && retiring.isAlive()) {
					retiring.setNoGravity(false);
				}
				portable.remove();
				continue;
			}
			if (!(target instanceof LivingEntity living)
					|| !living.isAlive()) {
				projectile.setNoGravity(false);
				portable.remove();
				continue;
			}
			Vec3d velocity = projectile.getVelocity();
			double speed = velocity.length();
			if (speed < 1.0E-6D
					|| projectile.squaredDistanceTo(living) < 1.0D) {
				continue;
			}
			Vec3d current = velocity.multiply(1.0D / speed);
			Vec3d desired = living.getBoundingBox().getCenter()
					.subtract(projectile.getPos()).normalize();
			Vec3d steered = rotateTowards(current, desired,
					BACKPACK_TURRET_TURN_RADIANS);
			projectile.setVelocity(steered.multiply(speed));
			projectile.velocityModified = true;
		}
	}

	private static LivingEntity resolveMissileTarget(MissileTracker tracker,
			Entity projectile) {
		Entity current = tracker.world.getEntityById(tracker.targetEntityId);
		if (current instanceof LivingEntity living
				&& isAvailableMissileTarget(living)) {
			return living;
		}
		MinecraftServer server = tracker.world.getServer();
		ServerPlayerEntity owner = server == null ? null
				: server.getPlayerManager().getPlayer(tracker.ownerUuid);
		if (owner != null && owner.isAlive()
				&& owner.getServerWorld() == tracker.world
				&& com.tk.gun.item.ArmorUpgradeData
						.hasStriderMissileRetarget(owner)) {
			LivingEntity retarget = findMissileRetargetInOwnerRange(
					owner, projectile.getPos());
			if (retarget != null) {
				tracker.targetEntityId = retarget.getId();
				return retarget;
			}
		}
		// Target lost without fire-control retargeting: detonate immediately.
		return null;
	}

	/**
	 * Fire-Control Barrage retargeting: searches for the nearest valid enemy
	 * within the owner's 32-block lock-on radius.
	 */
	private static LivingEntity findMissileRetargetInOwnerRange(
			ServerPlayerEntity owner, Vec3d missilePos) {
		ServerWorld world = owner.getServerWorld();
		double maxOwnerDistSq =
				MISSILE_BOX_TARGET_RADIUS * MISSILE_BOX_TARGET_RADIUS;
		Vec3d ownerEye = owner.getEyePos();
		LivingEntity nearest = null;
		double nearestDistSq = Double.MAX_VALUE;
		for (LivingEntity candidate : world.getEntitiesByClass(
				LivingEntity.class,
				owner.getBoundingBox().expand(MISSILE_BOX_TARGET_RADIUS),
				entity -> entity != owner
						&& isAvailableMissileTarget(entity)
						&& !isWarBannerFriendly(entity, owner))) {
			Vec3d center = candidate.getBoundingBox().getCenter();
			if (owner.squaredDistanceTo(center) > maxOwnerDistSq
					|| !hasBlockLineOfSight(owner, ownerEye, center)) {
				continue;
			}
			double distSq = center.squaredDistanceTo(missilePos);
			if (distSq < nearestDistSq) {
				nearest = candidate;
				nearestDistSq = distSq;
			}
		}
		return nearest;
	}

	private static void detonateLostMissile(ServerWorld world, Entity projectile) {
		projectile.setSilent(false);
		projectile.setNoGravity(false);
		Vec3d pos = projectile.getPos();
		world.spawnParticles(ParticleTypes.FLAME,
				pos.x, pos.y, pos.z, 8, 0.16D, 0.16D, 0.16D, 0.06D);
		world.spawnParticles(ParticleTypes.POOF,
				pos.x, pos.y, pos.z, 6, 0.18D, 0.18D, 0.18D, 0.04D);
		if (projectile instanceof net.minecraft.entity.projectile.FireworkRocketEntity rocket) {
			((com.tk.gun.mixin.FireworkRocketEntityAccessor) rocket)
					.mechaniciancombat$setLifeTime(0);
		} else {
			projectile.discard();
		}
	}

	private static boolean isAvailableMissileTarget(LivingEntity entity) {
		return entity != null && !entity.isRemoved() && entity.isAlive()
				&& !entity.isSpectator() && entity.canHit()
				&& CombatTargeting.isTargetable(entity);
	}

	private static void trackBackpackTurretProjectile(ServerWorld world,
			Entity projectile, LivingEntity target, long now) {
		if (projectile == null || target == null || !target.isAlive()) {
			return;
		}
		projectile.setNoGravity(true);
		PORTABLE_PROJECTILE_TRACKERS.put(projectile.getUuid(),
				new PortableProjectileTracker(world, projectile.getUuid(),
						target.getId(),
						now + BACKPACK_PROJECTILE_TRACK_TICKS));
	}

	private static Vec3d rotateTowards(Vec3d current, Vec3d target,
									   double maxRadians) {
		double dot = Math.max(-1.0D, Math.min(1.0D,
				current.dotProduct(target)));
		double angle = Math.acos(dot);
		if (angle <= maxRadians || angle < 1.0E-5D) {
			return target.normalize();
		}
		double denominator = Math.sin(angle);
		if (Math.abs(denominator) < 1.0E-6D) {
			Vec3d fallback = current.crossProduct(new Vec3d(0.0D, 1.0D, 0.0D));
			if (fallback.lengthSquared() < 1.0E-6D) {
				fallback = current.crossProduct(new Vec3d(1.0D, 0.0D, 0.0D));
			}
			return fallback.normalize();
		}
		double t = maxRadians / angle;
		double a = Math.sin((1.0D - t) * angle) / denominator;
		double b = Math.sin(t * angle) / denominator;
		return current.multiply(a).add(target.normalize().multiply(b)).normalize();
	}

	private static void enforceLauncherOffhandStorage(ServerPlayerEntity player) {
		com.tk.gun.item.BackpackAmmoData.tickAmmoReturns(player);
		net.minecraft.entity.player.PlayerInventory inventory = player.getInventory();
		ItemStack offhand = inventory.getStack(
				net.minecraft.entity.player.PlayerInventory.OFF_HAND_SLOT);
		if (player.isUsingItem() && player.getActiveHand() == Hand.OFF_HAND
				&& TkGun.isHeavyCannon(offhand)
				&& !TkGun.isHeavyGunActive(player)) {
			player.stopUsingItem();
		}
		if (com.tk.gun.item.BackpackLauncherRules
				.isVirtualBattleBanner(offhand)) {
			offhand.setCount(0);
			inventory.markDirty();
			player.playerScreenHandler.syncState();
			return;
		}
		com.tk.gun.item.BackpackAmmoData.returnStoredIfUnsupported(player);
	}

	/** Follows the latest camera heading at the shared melee / mortar / fall-attack turn speed. */
	private static void enforceMeleeTurnLimit(ServerPlayerEntity player,
			PState st) {
		boolean mortarTurn = st.state.isMortar()
				&& st.state != TkGun.State.MORTAR_OVER;
		boolean meleeTurn = st.state == TkGun.State.MELEE && !st.meleeReturning;
		boolean fallAttackTurn = st.state == TkGun.State.FALL_ATTACK
				&& st.basicCombatFallAttackActive;
		if (!meleeTurn && !mortarTurn && !fallAttackTurn) {
			st.meleeTurnYaw = player.getYaw();
			return;
		}
		if (!mortarTurn && st.basicCombatFirstPerson
				&& TkGun.isBasicCombatWeapon(player)) {
			st.meleeTurnYaw = player.getYaw();
			return;
		}
		if (meleeTurn && (st.meleeHoldOver
				|| (st.meleeAtk3Lunge
						&& player.getWorld().getTime() - st.stateStarted
								< TkGun.MELEE_ATK3_LUNGE_MOVE_TICKS))) {
			float lockYaw = st.meleeAtk3Lunge ? st.meleeDashAimYaw : st.meleeTurnYaw;
			player.setYaw(lockYaw);
			player.setBodyYaw(lockYaw);
			player.setHeadYaw(lockYaw);
			st.meleeTurnYaw = lockYaw;
			return;
		}
		float maxDeg = mortarTurn
				? TkGun.MORTAR_TURN_DEG_PER_TICK
				: fallAttackTurn
						? TkGun.FALL_ATTACK_UNBOOSTED_TURN_DEG_PER_TICK
						: TkGun.MELEE_ATTACK_TURN_DEG_PER_TICK;
		float limited = TkGun.turnTowardsYaw(st.meleeTurnYaw,
				player.getYaw(), maxDeg);
		player.setYaw(limited);
		player.setBodyYaw(limited);
		player.setHeadYaw(limited);
		st.meleeTurnYaw = limited;
	}

	private static void sendBackpackFireResult(ServerPlayerEntity player) {
		ServerPlayNetworking.send(player,
				new com.tk.gun.net.CombatBackpackFireResultPayload());
	}

	public static boolean isOverheated(ServerPlayerEntity player) {
		PState st = state(player);
		return player.getWorld().getTime() < st.overheatUntil;
	}

	// ---------------------------------------------------------------- 开火
	/** @param charged true=右键蓄满，false=左键腰射（腰射要额外等拉栓） */
	/**
	 * 举枪状态三档：AIM（24 tick）、AIM_FAST（14 tick）、AIM_SLIDE（10 tick）。
	 * 客户端按状态选择对应动画和播放速度。
	 *
	 * <p>普通右键只建立 item-use 瞄准状态；专注由 Z 切换。本方法供调试命令和快速举枪路径使用。
	 */
	public static boolean isVeritasMainHand(ServerPlayerEntity player) {
		return TkGun.holdingGun(player)
				&& TkGun.definition(player).id()
						.equals(TkGun.id("veritas_et_justitia"));
	}

	private static void handleMeleeInput(ServerPlayerEntity player, boolean pressed,
			boolean movingForward, boolean special, double effectX,
			double effectY, double effectZ) {
		if (player == null || player.getServer() == null || !player.isAlive()) {
			return;
		}
		PState st = state(player);
		long now = player.getWorld().getTime();
		if (pressed && now < st.battleBannerCastUntil) {
			return;
		}
		if (special) {
			if (TkGun.isKineticSword(player)) {
				handleKineticSwordSpecialInput(player, st, now, pressed,
						effectX, effectY, effectZ);
			} else if (TkGun.isThunderHammer(player)) {
				handleThunderHammerExInput(player, st, now, pressed);
			}
			return;
		}
		if (TkGun.isThunderHammer(player)) {
			handleThunderHammerInput(player, st, now, pressed);
			return;
		}
		if (pressed && !SoulAnchorSkillService.allowsMeleeStart(player)) {
			return;
		}
		st.meleeInputHeld = pressed;
		st.meleeInputPressedAt = pressed ? now : 0L;
		if (!pressed) {
			if (st.veritasStandingPressAt > 0L) {
				st.veritasStandingPressAt = 0L;
				if (isVeritasMainHand(player) && player.isOnGround()
						&& st.state == TkGun.State.IDLE && !st.deployed
						&& !player.isUsingItem()
						&& GunStateMachine.canFire(st.state)
						&& SoulAnchorSkillService.allowsMeleeStart(player)) {
					int next = st.lastMeleeAt > 0 && now - st.lastMeleeAt <= 60
							? nextMeleeTap(st.meleeCombo) : 1;
					beginMelee(player, st, now, next, false);
				}
				return;
			}
			if (st.state == TkGun.State.MELEE && TkGun.isMeleeExReadyStep(st.meleeCombo)
					&& !st.meleeHoldOver && !st.meleeReturning
					&& st.meleeAtk3MainEnded) {
				long holdElapsed = now - (st.stateStarted
						+ TkGun.meleeExMainEndTick(st.meleeCombo));
				if (holdElapsed >= TkGun.MELEE_EX_HOLD_FULL_TICKS) {
					beginMeleeHoldOver(player, st, now);
				} else {
					beginVeritasChargeAtk3(player, st, now);
				}
			}
			return;
		}
		if (TkGun.isKineticSword(player)) {
			handleKineticSwordInput(player, st, now);
			return;
		}
		if (!isVeritasMainHand(player) || !isVeritasGrounded(player, st, now)) {
			st.meleeInputHeld = false;
			st.meleeInputPressedAt = 0L;
			st.veritasStandingPressAt = 0L;
			return;
		}
		if (st.state == TkGun.State.ROLL) {
			long rollElapsed = now - st.stateStarted;
			int cancelTick = st.veritasRollLoop
					? TkGun.VERITAS_ROLL_LOOP_DASH_CANCEL_TICK
					: TkGun.VERITAS_ROLL_DASH_CANCEL_TICK;
			int queueTick = st.veritasRollLoop
					? TkGun.VERITAS_ROLL_LOOP_DASH_QUEUE_TICK
					: TkGun.VERITAS_ROLL_DASH_QUEUE_TICK;
			if (!st.deployed && !player.isUsingItem()) {
				if (rollElapsed >= cancelTick
						&& isVeritasGrounded(player, st, now)
						&& SoulAnchorSkillService.allowsMeleeStart(player)) {
					boolean wasLoop = st.veritasRollLoop;
					st.veritasRollDashQueued = false;
					st.rollStartedFromFocus = false;
					st.rollQuickFocusEligible = false;
					st.state = TkGun.State.IDLE;
					st.stateUntil = 0L;
					st.veritasRollLoop = false;
					beginDashMelee(player, st, now);
					TkGun.LOGGER.info("[mechaniciancombat] Veritas {} ({}t) -> immediate ATK_run branch player={}",
							wasLoop ? "ROLL_LOOP" : "ROLL", rollElapsed,
							player.getName().getString());
				} else if (rollElapsed >= queueTick) {
					st.veritasRollDashQueued = true;
					TkGun.LOGGER.info("[mechaniciancombat] Veritas {} -> queued ATK_run player={}",
							st.veritasRollLoop ? "ROLL_LOOP" : "ROLL",
							player.getName().getString());
				}
			}
			return;
		}
		if (st.state == TkGun.State.MELEE) {
			st.veritasStandingPressAt = 0L;
			if (st.meleeDashAttack) {
				if (now >= st.stateStarted + TkGun.MELEE_DASH_HIT_START_TICK) {
					st.meleeQueued = true;
				}
				return;
			}
			if (st.meleeHoldOver || TkGun.isMeleeExReadyStep(st.meleeCombo)) {
				return;
			}
			if (st.meleeReturning) {
				st.meleeQueued = true;
				return;
			}
			if ((st.meleeCombo == 1 || st.meleeCombo == 2
					|| st.meleeCombo == 3 || st.meleeCombo == 5
					|| st.meleeCombo == 7)
					&& now >= st.stateStarted + TkGun.meleeHitTick(st.meleeCombo)) {
				st.meleeQueued = true;
			}
			return;
		}
		if (st.state != TkGun.State.IDLE || st.deployed || player.isUsingItem()
				|| !GunStateMachine.canFire(st.state)) {
			st.meleeInputHeld = false;
			st.meleeInputPressedAt = 0L;
			st.veritasStandingPressAt = 0L;
			return;
		}
		if (now < st.dashUntil
				&& movingForward) {
			st.veritasStandingPressAt = 0L;
			beginDashMelee(player, st, now);
			return;
		}
		// Defer tap ATK_1 vs standing long-press ATK_EX-ready by up to 4 ticks.
		st.veritasStandingPressAt = now;
	}

	private static void handleThunderHammerInput(ServerPlayerEntity player,
			PState st, long now, boolean pressed) {
		st.meleeInputHeld = pressed;
		st.meleeInputPressedAt = pressed ? now : 0L;
		if (!pressed || now < st.battleBannerCastUntil) {
			return;
		}
		if (!player.isOnGround() || player.isUsingItem()
				|| !SoulAnchorSkillService.allowsMeleeStart(player)) {
			return;
		}
		if (st.state == TkGun.State.MELEE) {
			if (st.thunderHammerExAttack
					&& st.thunderHammerExStage > 0
					&& st.thunderHammerExStage <= 2) {
				st.thunderHammerQueued = true;
			} else if (st.thunderHammerAttack
					&& !st.thunderHammerReturn) {
				st.thunderHammerQueued = true;
			}
			return;
		}
		if (st.state != TkGun.State.IDLE || st.deployed
				|| !GunStateMachine.canFire(st.state)) {
			return;
		}
		beginThunderHammerAttack(player, st, now, 1);
	}

	private static void handleThunderHammerExInput(
			ServerPlayerEntity player, PState st, long now, boolean pressed) {
		if (player == null || !player.isAlive()
				|| !TkGun.isThunderHammer(player)) {
			return;
		}
		st.thunderHammerExHeld = pressed;
		st.basicCombatFallAttackHeld = pressed;
		if (pressed) {
			if (!player.isOnGround()) {
				st.thunderHammerExQueued = false;
				armBasicCombatFallAttack(player, st, now);
				return;
			}
			if (isThunderHammerExCooling(player)) {
				st.thunderHammerExQueued = false;
				return;
			}
			st.thunderHammerExQueued =
					st.state == TkGun.State.MELEE
					&& st.thunderHammerAttack
					&& !st.thunderHammerReturn;
			if (st.state == TkGun.State.IDLE && !st.deployed
					&& player.isOnGround() && !player.isUsingItem()
					&& GunStateMachine.canFire(st.state)
					&& SoulAnchorSkillService
							.allowsMeleeStart(player)) {
				beginThunderHammerExHold(player, st, 4);
			}
			return;
		}
		if (st.basicCombatFallAttackActive) {
			stopBasicCombatFallAttackThrust(player, st, now, true);
		}
		st.thunderHammerExQueued = false;
		if (st.thunderHammerExHolding && !st.thunderHammerExAttack
				&& !st.thunderHammerExReturning) {
			st.thunderHammerExFullChargeRelease =
					now - st.stateStarted
					>= TkGun.THUNDER_HAMMER_EX_AUTO_RELEASE_TICKS;
			beginThunderHammerExAttack(player, st, now);
		}
	}

	private static boolean isThunderHammerExCooling(
			ServerPlayerEntity player) {
		ItemStack held = player.getMainHandStack();
		return held.isEmpty() || player.getItemCooldownManager()
				.isCoolingDown(held.getItem());
	}

	private static void beginThunderHammerAttack(ServerPlayerEntity player,
			PState st, long now, int combo) {
		if (player.getServer() == null) {
			return;
		}
		combo = Math.max(1, Math.min(
				TkGun.THUNDER_HAMMER_ATTACK_TICKS.length, combo));
		int attackTicks = TkGun.thunderHammerAttackTicks(combo);
		st.meleeCombo = combo;
		st.shotIndex = combo;
		st.shotSeq++;
		st.meleeHitDone = false;
		st.meleeQueued = false;
		st.meleeReturning = false;
		st.meleeDashAttack = false;
		st.meleeAtk3Lunge = false;
		st.meleeHoldOver = false;
		st.kineticSwordAttack = false;
		st.kineticSwordReturn = false;
		st.kineticSwordQueued = false;
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		captureThunderHammerSprintInertia(player, st, combo == 1);
		stopKineticSwordDodgeBoost(player, st, "thunder hammer attack");
		st.thunderHammerAttack = true;
		st.thunderHammerReturn = false;
		st.thunderHammerQueued = false;
		st.thunderHammerExHolding = false;
		st.thunderHammerExAttack = false;
		st.thunderHammerExReturning = false;
		st.thunderHammerExImpactStarted = false;
		st.thunderHammerExFullChargeRelease = false;
		st.thunderHammerExAimValid = false;
		st.thunderHammerExAimYaw = 0.0F;
		st.thunderHammerExStage = 0;
		st.thunderHammerExSweepHits.clear();
		clearThunderHammerLaunches(st);
		st.thunderHammerHitIndex = 0;
		st.meleeLungeHitLanded = false;
		st.meleeHitstopTicks = 0;
		st.meleeHitstopClaimedMask = 0;
		double yaw = Math.toRadians(player.getYaw());
		st.thunderHammerMoveDirX = -Math.sin(yaw);
		st.thunderHammerMoveDirZ = Math.cos(yaw);
		st.thunderHammerMoveDistance =
				TkGun.thunderHammerAttackDistance(combo);
		st.thunderHammerMoveLastX = player.getX();
		st.thunderHammerMoveLastZ = player.getZ();
		st.thunderHammerMoveTraveled = 0.0D;
		double initialGap = nearestMeleeForwardSurfaceGap(
				player, st.thunderHammerMoveDirX, st.thunderHammerMoveDirZ);
		clampThunderHammerCarryForward(
				st, st.thunderHammerMoveDirX, st.thunderHammerMoveDirZ,
				initialGap);
		st.meleePlayedSoundCues.clear();
		st.lastMeleeAt = now;
		st.deployed = false;
		player.stopUsingItem();
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		Vec3d velocity = player.getVelocity();
		player.setVelocity(st.thunderHammerCarryVx, velocity.y,
				st.thunderHammerCarryVz);
		player.velocityModified = true;
		setState(player.getServer(), player, TkGun.State.MELEE,
				attackTicks);
		playMeleeAnimationSounds(player, st, "GH_ATK_" + combo, 0.0D);
		TkGun.LOGGER.info(
				"[mechaniciancombat] thunder hammer ATK_{} started player={}",
				combo, player.getName().getString());
	}

	private static void beginThunderHammerExHold(
			ServerPlayerEntity player, PState st, int requestedCombo) {
		if (player.getServer() == null) {
			return;
		}
		int entryCombo = requestedCombo >= 1
				&& requestedCombo <= TkGun.THUNDER_HAMMER_ATTACK_TICKS.length
				? requestedCombo : TkGun.THUNDER_HAMMER_ATTACK_TICKS.length;
		st.meleeCombo = entryCombo;
		st.shotIndex = entryCombo;
		st.thunderHammerAttack = false;
		st.thunderHammerReturn = false;
		st.thunderHammerQueued = false;
		st.thunderHammerExQueued = false;
		captureThunderHammerSprintInertia(player, st, true);
		stopKineticSwordDodgeBoost(player, st, "thunder hammer EX hold");
		st.thunderHammerExHolding = true;
		st.thunderHammerExAttack = false;
		st.thunderHammerExReturning = false;
		st.thunderHammerExImpactStarted = false;
		st.thunderHammerExFullChargeRelease = false;
		st.thunderHammerExAimValid = true;
		st.thunderHammerExAimYaw = player.getYaw();
		st.thunderHammerExStage = 0;
		st.thunderHammerExSweepHits.clear();
		clearThunderHammerLaunches(st);
		st.meleeReturning = false;
		st.meleeQueued = false;
		st.meleeInputHeld = false;
		st.meleeInputPressedAt = 0L;
		st.shotSeq++;
		st.meleePlayedSoundCues.clear();
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		Vec3d velocity = player.getVelocity();
		player.setVelocity(st.thunderHammerCarryVx, velocity.y,
				st.thunderHammerCarryVz);
		player.velocityModified = true;
		setState(player.getServer(), player, TkGun.State.MELEE,
				TkGun.THUNDER_HAMMER_EX_HOLD_TICKS);
		String animation = TkGun.thunderHammerExEntryAnimation(entryCombo);
		playThunderHammerExStageSounds(player, st, 0L);
		TkGun.LOGGER.info(
				"[mechaniciancombat] thunder hammer GH-EX hold started "
						+ "animation={} player={}",
				animation, player.getName().getString());
	}

	private static void beginThunderHammerExAttack(
			ServerPlayerEntity player, PState st, long now) {
		if (player.getServer() == null) {
			return;
		}
		int stage = st.thunderHammerExStage > 0
				? st.thunderHammerExStage
				: st.thunderHammerExHolding
				? TkGun.thunderHammerExStage(
						(int) Math.max(0,
								now - st.stateStarted))
				: st.thunderHammerExStage;
		stage = Math.max(1, Math.min(TkGun.THUNDER_HAMMER_EX_STAGE_FALL_SLAM, stage));
		int ticks = stage == TkGun.THUNDER_HAMMER_EX_STAGE_FALL_SLAM
				? TkGun.THUNDER_HAMMER_EX_FALL_SLAM_TICKS
				: stage <= 2
						? TkGun.THUNDER_HAMMER_EX_STAGE12_TICKS
						: TkGun.THUNDER_HAMMER_EX_STAGE34_TICKS;
		if (!st.thunderHammerExAimValid) {
			st.thunderHammerExAimValid = true;
			st.thunderHammerExAimYaw = player.getYaw();
		}
		applyThunderHammerExAim(player, st);
		st.thunderHammerExHolding = false;
		st.thunderHammerExAttack = true;
		st.thunderHammerExReturning = false;
		st.thunderHammerExImpactStarted = false;
		st.thunderHammerExPendingSlamFeedback = false;
		st.thunderHammerExPendingSlamScale = 1.15F;
		st.thunderHammerExStage = stage;
		if (stage == 1
				&& TkGun.isThunderHammer(player.getMainHandStack())) {
			player.getItemCooldownManager().set(
					player.getMainHandStack().getItem(),
					TkGun.THUNDER_HAMMER_EX_STAGE1_COOLDOWN_TICKS);
		}
		st.meleeCombo = stage;
		st.shotIndex = stage;
		st.shotSeq++;
		st.meleeReturning = false;
		st.meleeQueued = false;
		st.meleeInputHeld = false;
		st.meleeInputPressedAt = 0L;
		st.thunderHammerHitIndex = 0;
		st.meleeLungeHitLanded = false;
		st.meleeHitstopTicks = 0;
		st.meleeHitstopClaimedMask = 0;
		st.thunderHammerExSweepHits.clear();
		clearThunderHammerLaunches(st);
		st.meleePlayedSoundCues.clear();
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		Vec3d velocity = player.getVelocity();
		player.setVelocity(0.0D, velocity.y, 0.0D);
		player.velocityModified = true;
		setState(player.getServer(), player, TkGun.State.MELEE, ticks);
		String animation = TkGun.thunderHammerExAttackAnimation(stage);
		playMeleeAnimationSounds(player, st, animation, 0.0D);
		TkGun.LOGGER.info(
				"[mechaniciancombat] thunder hammer GH-EX stage {} attack started animation={} player={}",
				stage, animation, player.getName().getString());
	}

	private static void beginThunderHammerReturn(
			ServerPlayerEntity player, PState st, long now) {
		if (player.getServer() == null) {
			return;
		}
		st.thunderHammerAttack = false;
		st.thunderHammerReturn = true;
		st.thunderHammerQueued = false;
		st.thunderHammerExHolding = false;
		st.thunderHammerExAttack = false;
		st.thunderHammerExReturning = false;
		st.thunderHammerExImpactStarted = false;
		st.thunderHammerExFullChargeRelease = false;
		st.thunderHammerExAimValid = false;
		st.thunderHammerExAimYaw = 0.0F;
		st.thunderHammerExStage = 0;
		st.thunderHammerExSweepHits.clear();
		clearThunderHammerLaunches(st);
		st.thunderHammerHitIndex = 0;
		st.meleeLungeHitLanded = false;
		st.meleeHitstopTicks = 0;
		st.meleeHitstopClaimedMask = 0;
		st.thunderHammerMoveDistance = 0.0D;
		st.thunderHammerMoveTraveled = 0.0D;
		st.meleeReturning = true;
		st.shotIndex = Math.max(1, Math.min(
				TkGun.THUNDER_HAMMER_ATTACK_TICKS.length,
				st.meleeCombo));
		st.shotSeq++;
		st.meleeInputHeld = false;
		st.meleeInputPressedAt = 0L;
		setState(player.getServer(), player, TkGun.State.MELEE,
				TkGun.thunderHammerBackIdleTicks(st.meleeCombo));
		TkGun.LOGGER.info(
				"[mechaniciancombat] thunder hammer ATK_{} -> back-idle player={}",
				st.meleeCombo, player.getName().getString());
	}

	private static void tickThunderHammerAttack(
			ServerPlayerEntity player, PState st, long now) {
		long elapsed = now - st.stateStarted;
		int attackTicks = TkGun.thunderHammerAttackTicks(st.meleeCombo);
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		tickThunderHammerMotion(player, st, elapsed, attackTicks);
		String animation = "GH_ATK_" + st.meleeCombo;
		playMeleeAnimationSounds(player, st, animation,
				elapsed / 20.0D);
		int[] damageTicks = TkGun.THUNDER_HAMMER_DAMAGE_TICKS[
				Math.max(0, Math.min(
						TkGun.THUNDER_HAMMER_DAMAGE_TICKS.length - 1,
						st.meleeCombo - 1))];
		while (st.thunderHammerHitIndex < damageTicks.length
				&& elapsed >= Math.min(attackTicks,
						damageTicks[st.thunderHammerHitIndex])) {
			st.thunderHammerHitIndex++;
			performKineticSwordHit(player, st, st.meleeCombo, false);
		}
		if (elapsed < attackTicks) {
			return;
		}
		if ((st.thunderHammerExHeld || st.thunderHammerExQueued)
				&& !isThunderHammerExCooling(player)) {
			beginThunderHammerExHold(player, st, st.meleeCombo);
			return;
		}
		boolean queued = st.meleeInputHeld || st.thunderHammerQueued;
		if (queued) {
			int next = st.meleeCombo
					< TkGun.THUNDER_HAMMER_ATTACK_TICKS.length
					? st.meleeCombo + 1 : 1;
			beginThunderHammerAttack(player, st, now, next);
			return;
		}
		beginThunderHammerReturn(player, st, now);
	}

	private static void tickThunderHammerExHold(
			ServerPlayerEntity player, PState st, long now) {
		long elapsed = now - st.stateStarted;
		if (!st.thunderHammerExAimValid) {
			st.thunderHammerExAimValid = true;
			st.thunderHammerExAimYaw = player.getYaw();
		}
		if (st.basicCombatFirstPerson) {
			st.thunderHammerExAimYaw = player.getYaw();
		} else {
			st.thunderHammerExAimYaw = TkGun.turnTowardsYaw(
					st.thunderHammerExAimYaw, player.getYaw(),
					TkGun.THUNDER_HAMMER_EX_AIM_TURN_DEG_PER_TICK);
			applyThunderHammerExAim(player, st);
		}
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		decayThunderHammerCarry(st);
		Vec3d velocity = player.getVelocity();
		player.setVelocity(st.thunderHammerCarryVx, velocity.y,
				st.thunderHammerCarryVz);
		player.velocityModified = true;
		playThunderHammerExStageSounds(player, st, elapsed);
		if (elapsed
				>= TkGun.THUNDER_HAMMER_EX_AUTO_RELEASE_TICKS) {
			st.thunderHammerExStage = 4;
			st.thunderHammerExFullChargeRelease = true;
			beginThunderHammerExAttack(player, st, now);
		}
	}

	/**
	 * Emits escalating stage-up audio strictly aligned with the authoritative
	 * EX charge thresholds (0.0s / 0.5s / 1.0s / 1.5s) across all four combo
	 * entry animations without altering any bone keyframes.
	 */
	private static void playThunderHammerExStageSounds(
			ServerPlayerEntity player, PState st, long elapsed) {
		playThunderHammerExStageCue(player, st, elapsed, 1, 0L,
				0.70F, 0.88F, 0.70F, 0.90F, 0.0F, 1.0F);
		playThunderHammerExStageCue(player, st, elapsed, 2,
				TkGun.THUNDER_HAMMER_EX_STAGE2_TICK,
				0.85F, 1.02F, 0.85F, 1.02F, 0.0F, 1.0F);
		playThunderHammerExStageCue(player, st, elapsed, 3,
				TkGun.THUNDER_HAMMER_EX_STAGE3_TICK,
				1.00F, 1.18F, 1.00F, 1.15F, 0.45F, 1.05F);
		playThunderHammerExStageCue(player, st, elapsed, 4,
				TkGun.THUNDER_HAMMER_EX_STAGE4_TICK,
				1.15F, 1.35F, 1.15F, 1.28F, 0.70F, 1.25F);
	}

	private static void playThunderHammerExStageCue(
			ServerPlayerEntity player, PState st, long elapsed, int stage,
			long triggerTick, float sparkVol, float sparkPitch,
			float impVol, float impPitch,
			float currentVol, float currentPitch) {
		if (elapsed >= triggerTick
				&& st.meleePlayedSoundCues.add("gh_ex_spark_" + stage)) {
			playMeleeSound(player, "skill_spark", sparkVol, sparkPitch);
			if (currentVol > 0.0F) {
				playMeleeSound(player, "current", currentVol, currentPitch);
			}
		}
		if (elapsed >= triggerTick + 1L
				&& st.meleePlayedSoundCues.add("gh_ex_imp_" + stage)) {
			playMeleeSound(player, "imp1", impVol, impPitch);
		}
	}

	/**
	 * Gives the 2-5/3-5/4-5 branch a readable lateral projectile parry while
	 * keeping the projectile alive and at its original speed.
	 */
	private static void deflectKineticSwordSpecialProjectiles(
			ServerPlayerEntity player, PState st) {
		if (!isKineticSwordProjectileDeflectionActive(player)) {
			return;
		}
		ServerWorld world = player.getServerWorld();
		Box search = player.getBoundingBox().expand(
				KINETIC_SWORD_PROJECTILE_DEFLECT_RADIUS,
				KINETIC_SWORD_PROJECTILE_DEFLECT_RADIUS * 0.65D,
				KINETIC_SWORD_PROJECTILE_DEFLECT_RADIUS);
		Vec3d center = player.getBoundingBox().getCenter();
		for (ProjectileEntity projectile : world.getEntitiesByClass(
				ProjectileEntity.class, search,
				candidate -> !candidate.isRemoved()
						&& candidate.getOwner() != player)) {
			Vec3d velocity = projectile.getVelocity();
			double speedSq = velocity.lengthSquared();
			if (speedSq < 1.0E-6D) {
				continue;
			}
			Vec3d toPlayer = center.subtract(projectile.getPos());
			if (velocity.dotProduct(toPlayer) <= 0.0D) {
				continue;
			}
			double ticksToClosest = MathHelper.clamp(
					velocity.dotProduct(toPlayer) / speedSq, 0.0D, 1.0D);
			Vec3d nextClosest = projectile.getPos()
					.add(velocity.multiply(ticksToClosest));
			if (nextClosest.squaredDistanceTo(center)
					> KINETIC_SWORD_PROJECTILE_DANGER_RADIUS_SQ) {
				continue;
			}

			Vec3d horizontalVelocity = new Vec3d(
					velocity.x, 0.0D, velocity.z);
			Vec3d side = horizontalVelocity.lengthSquared() > 1.0E-6D
					? new Vec3d(-horizontalVelocity.z, 0.0D,
							horizontalVelocity.x).normalize()
					: new Vec3d(Math.cos(Math.toRadians(player.getYaw())),
							0.0D, Math.sin(Math.toRadians(player.getYaw())));
			Vec3d fromPlayer = projectile.getPos().subtract(center);
			if (side.x * fromPlayer.x + side.z * fromPlayer.z < 0.0D) {
				side = side.negate();
			}

			double speed = velocity.length();
			Vec3d redirected = velocity.normalize()
					.add(side.multiply(1.25D))
					.add(0.0D, 0.12D, 0.0D)
					.normalize().multiply(speed);
			projectile.setPosition(projectile.getPos()
					.add(side.multiply(0.55D)));
			projectile.setVelocity(redirected);
			projectile.velocityModified = true;
		}
	}

	private static void tickThunderHammerExAttack(
			ServerPlayerEntity player, PState st, long now) {
		long elapsed = now - st.stateStarted;
		applyThunderHammerExAim(player, st);
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		decayThunderHammerCarry(st);
		Vec3d velocity = player.getVelocity();
		player.setVelocity(st.thunderHammerCarryVx, velocity.y,
				st.thunderHammerCarryVz);
		player.velocityModified = true;
		if (st.thunderHammerExStage == TkGun.THUNDER_HAMMER_EX_STAGE_FALL_SLAM) {
			player.fallDistance = 0.0F;
		}
		String animation =
				TkGun.thunderHammerExAttackAnimation(
						st.thunderHammerExStage);
		int hitTick = st.thunderHammerExStage == TkGun.THUNDER_HAMMER_EX_STAGE_FALL_SLAM
				? TkGun.THUNDER_HAMMER_EX_FALL_SLAM_HIT_TICK
				: st.thunderHammerExStage <= 2
						? TkGun.THUNDER_HAMMER_EX_STAGE12_HIT_TICK
						: TkGun.THUNDER_HAMMER_EX_STAGE34_HIT_TICK;
		boolean waitingForFallSlamGround =
				st.thunderHammerExStage == TkGun.THUNDER_HAMMER_EX_STAGE_FALL_SLAM
						&& !st.thunderHammerExImpactStarted
						&& elapsed >= hitTick
						&& elapsed < hitTick + TkGun.THUNDER_HAMMER_FALL_SLAM_GROUND_WAIT_TICKS
						&& !player.isOnGround()
						&& !hasTargetUnderThunderHammer(player);
		if (waitingForFallSlamGround) {
			Vec3d v = player.getVelocity();
			if (v.y > -0.55D) {
				player.setVelocity(v.x, -0.55D, v.z);
				player.velocityModified = true;
			}
		}
		if (!st.thunderHammerExImpactStarted && elapsed >= hitTick
				&& !waitingForFallSlamGround) {
			st.thunderHammerExImpactStarted = true;
			if (st.thunderHammerExStage >= 3) {
				// Anchor horizontal carry on ground slam so the hammer head stays
				// locked on the world-fixed impact shockwave & dust pillar.
				st.thunderHammerCarryVx = 0.0D;
				st.thunderHammerCarryVz = 0.0D;
				player.setVelocity(0.0D, player.getVelocity().y, 0.0D);
				player.velocityModified = true;
			}
			startThunderHammerExLaunches(player, st);
		}
		// Defer stage 3/4 authored ground-slam cue (smash_ground_heavy) and heavy
		// vertical slam shake until after hitstop finishes and the hammer lands.
		if (st.meleeHitstopTicks <= 0) {
			playMeleeAnimationSounds(player, st, animation,
					elapsed / 20.0D);
			if (st.thunderHammerExPendingSlamFeedback) {
				st.thunderHammerExPendingSlamFeedback = false;
				MeleeImpactService.sendVerticalSlamFeedback(
						player, 6, st.thunderHammerExPendingSlamScale, 0);
			}
		}
		tickThunderHammerLaunches(player, st);
		int animationTicks = st.thunderHammerExStage == TkGun.THUNDER_HAMMER_EX_STAGE_FALL_SLAM
				? TkGun.THUNDER_HAMMER_EX_FALL_SLAM_TICKS
				: st.thunderHammerExStage <= 2
						? TkGun.THUNDER_HAMMER_EX_STAGE12_TICKS
						: TkGun.THUNDER_HAMMER_EX_STAGE34_TICKS;
		if (elapsed < animationTicks
				|| !st.thunderHammerExLaunches.isEmpty()) {
			return;
		}
		if (st.thunderHammerExStage <= 2
				&& (st.meleeInputHeld || st.thunderHammerQueued)) {
			beginThunderHammerAttack(player, st, now, 2);
			return;
		}
		beginThunderHammerExReturn(player, st);
	}

	private static void beginThunderHammerExReturn(
			ServerPlayerEntity player, PState st) {
		if (player.getServer() == null) {
			return;
		}
		st.thunderHammerExHolding = false;
		st.thunderHammerExAttack = false;
		st.thunderHammerExReturning = true;
		st.thunderHammerExAimValid = false;
		st.thunderHammerExAimYaw = 0.0F;
		st.meleeReturning = true;
		st.shotSeq++;
		st.meleeInputHeld = false;
		st.meleeInputPressedAt = 0L;
		setState(player.getServer(), player, TkGun.State.MELEE,
				TkGun.THUNDER_HAMMER_EX_RETURN_TICKS);
		TkGun.LOGGER.info(
				"[mechaniciancombat] thunder hammer GH-EX stage {} -> back-idle player={}",
				st.thunderHammerExStage,
				player.getName().getString());
	}

	private static void startThunderHammerExLaunches(
			ServerPlayerEntity player, PState st) {
		ServerWorld world = player.getServerWorld();
		List<LivingEntity> targets = new ArrayList<>();
		float aimYaw = st.thunderHammerExAimValid
				? st.thunderHammerExAimYaw : player.getYaw();
		AttackAxes axes = attackAxes(0.0F, aimYaw);
		if (st.thunderHammerExStage <= 2) {
			Vec3d center = player.getPos().add(0.0D, 1.0D, 0.0D)
					.add(axes.forward().multiply(1.5D));
			Box area = player.getBoundingBox().expand(5.0D, 5.0D,
					5.0D);
			for (LivingEntity candidate : world.getEntitiesByClass(
					LivingEntity.class, area,
					entity -> entity != player && entity.isAlive()
							&& entity.canHit() && !entity.isSpectator()
							&& CombatTargeting.isTargetable(entity))) {
				if (orientedBoxOverlaps(candidate.getBoundingBox(),
						center, axes.right(), axes.up(),
						axes.forward(),
						TkGun.THUNDER_HAMMER_ATTACK_HALF_WIDTH,
						TkGun.THUNDER_HAMMER_ATTACK_HALF_HEIGHT,
						TkGun.THUNDER_HAMMER_ATTACK_RANGES[3]
								* 0.5D)) {
					targets.add(candidate);
				}
			}
		} else {
			double radius = TkGun.THUNDER_HAMMER_EX_STAGE34_RADIUS;
			Vec3d center = player.getPos()
					.add(0.0D, TkGun.THUNDER_HAMMER_EX_STAGE34_CENTER_Y_OFFSET, 0.0D)
					.add(axes.forward().multiply(
							TkGun.THUNDER_HAMMER_EX_STAGE34_FORWARD_OFFSET));
			Box area = Box.of(center, radius * 2.0D + 2.0D,
					radius * 2.0D + 2.0D, radius * 2.0D + 2.0D);
			for (LivingEntity candidate : world.getEntitiesByClass(
					LivingEntity.class, area,
					entity -> entity != player && entity.isAlive()
							&& entity.canHit() && !entity.isSpectator()
							&& CombatTargeting.isTargetable(entity))) {
				if (sphereOverlapsBox(center, radius,
						candidate.getBoundingBox())) {
					targets.add(candidate);
				}
			}
		}
		Vec3d facing = horizontalForward(aimYaw);
		boolean noStrongKnockback = st.thunderHammerFallAttackNoStrongKnockback;
		float fallAttackDamage = st.thunderHammerFallAttackDamage;
		float fallAttackSlamScale = st.thunderHammerFallAttackSlamScale;
		st.thunderHammerFallAttackNoStrongKnockback = false;
		st.thunderHammerFallAttackDamage = 0.0F;
		st.thunderHammerFallAttackSlamScale = 1.15F;
		if (noStrongKnockback && st.thunderHammerExStage >= 3) {
			float damage = fallAttackDamage > 0.0F
					? fallAttackDamage : TkGun.THUNDER_HAMMER_DAMAGE;
			boolean heavySlam = !targets.isEmpty()
					&& fallAttackSlamScale >= TkGun.THUNDER_HAMMER_FALL_HEAVY_HITSTOP_SCALE;
			int heavyHitstop = heavySlam
					? claimMeleeHitstop(st, fallAttackSlamScale >= 1.42F ? 3 : 2)
					: 0;
			for (LivingEntity target : targets) {
				Vec3d pushDir = radialLaunchDirection(player, target, facing);
				applyThunderHammerExImpact(player, target, damage, false);
				if (target.isAlive()) {
					Vec3d tv = target.getVelocity();
					target.setVelocity(
							pushDir.x * TkGun.THUNDER_HAMMER_FALL_ATTACK_RADIAL_KNOCKBACK,
							Math.min(tv.y, 0.12D),
							pushDir.z * TkGun.THUNDER_HAMMER_FALL_ATTACK_RADIAL_KNOCKBACK);
					target.velocityModified = true;
					if (heavyHitstop > 0) {
						HitstopTargetService.freezeOnly(target, heavyHitstop);
					}
				}
			}
			if (!targets.isEmpty()) {
				// Refund 20%..35% jump backpack energy on fall-attack slam hit.
				BackpackCharge bp = BACKPACK_STATES.get(player.getUuid());
				if (bp != null) {
					double refundFrac = Math.min(0.35D,
							0.20D + 0.05D * (targets.size() - 1));
					int refundPx = Math.max(2, (int) Math.round(
							TkGun.JUMP_BACKPACK_ENERGY_MAX_PIXELS * refundFrac));
					bp.jumpEnergyPixels = Math.min(
							TkGun.JUMP_BACKPACK_ENERGY_MAX_PIXELS,
							bp.jumpEnergyPixels + refundPx);
					bp.jumpEnergyLocked = false;
					bp.jumpEnergyDrainDebt = 0.0D;
					syncBackpackStatus(player, bp, world.getTime());
				}
			}
			if (heavyHitstop > 0) {
				LivingEntity firstTarget = targets.get(0);
				world.playSound(player, firstTarget.getX(), firstTarget.getY(),
						firstTarget.getZ(), SoundEvent.of(TkGun.SND_HAMMER_HIT),
						SoundCategory.MASTER, 1.75F, 0.92F);
				sendHitConfirmation(player, true, TkGun.SND_HAMMER_HIT, 1.0F, 0.95F);
				MeleeImpactService.broadcastAttackerHitstop(player, heavyHitstop);
				Vec3d ringCenter = player.getPos()
						.add(facing.multiply(TkGun.THUNDER_HAMMER_EX_STAGE34_FORWARD_OFFSET));
				int ringPoints = fallAttackSlamScale >= 1.42F ? 18 : 12;
				double ringR = TkGun.THUNDER_HAMMER_EX_STAGE34_RADIUS * 0.72D;
				for (int i = 0; i < ringPoints; i++) {
					double ang = (Math.PI * 2.0D * i) / ringPoints;
					double px = ringCenter.x + Math.cos(ang) * ringR;
					double pz = ringCenter.z + Math.sin(ang) * ringR;
					world.spawnParticles(ParticleTypes.ELECTRIC_SPARK,
							px, ringCenter.y + 0.35D, pz, 3, 0.15D, 0.25D, 0.15D, 0.12D);
				}
				world.spawnParticles(ParticleTypes.CLOUD,
						ringCenter.x, ringCenter.y + 0.25D, ringCenter.z,
						16, 1.2D, 0.25D, 1.2D, 0.08D);
			}
			MeleeImpactService.sendVerticalSlamFeedback(
					player, 6, fallAttackSlamScale, heavyHitstop);
			TkGun.LOGGER.info(
					"[mechaniciancombat] thunder hammer fall-attack slam hit {} entities damage={} scale={} hitstop={} player={}",
					targets.size(), round3(damage), round3(fallAttackSlamScale),
					heavyHitstop, player.getName().getString());
			return;
		}
		int exHitstop = 0;
		if (!targets.isEmpty()) {
			int baseHitstop = st.thunderHammerExStage >= 4
					? TkGun.THUNDER_HAMMER_EX_STAGE4_HITSTOP_TICKS
					: st.thunderHammerExStage >= 3
							? TkGun.THUNDER_HAMMER_EX_STAGE3_HITSTOP_TICKS
							: TkGun.THUNDER_HAMMER_EX_STAGE12_HITSTOP_TICKS;
			exHitstop = claimMeleeHitstop(st, baseHitstop);
		}
		for (LivingEntity target : targets) {
			Vec3d direction = st.thunderHammerExStage <= 2
					? facing : radialLaunchDirection(player, target,
							facing);
			addThunderHammerLaunch(player, st, target, direction);
			if (exHitstop > 0 && target.isAlive()) {
				HitstopTargetService.freezeOnly(target, exHitstop);
			}
		}
		if (st.thunderHammerExStage >= 3) {
			float slamScale = st.thunderHammerExStage >= 4 ? 1.45F : 1.15F;
			if (exHitstop > 0) {
				// Entity contact during mid-air hitstop plays the hammer hit
				// confirmation cue; ground-slam SFX/VFX and heavy vertical shake
				// wait until hitstop releases and the hammer actually hits ground.
				LivingEntity firstTarget = targets.get(0);
				world.playSound(player, firstTarget.getX(), firstTarget.getY(),
						firstTarget.getZ(), SoundEvent.of(TkGun.SND_HAMMER_HIT),
						SoundCategory.MASTER, 1.75F, 1.0F);
				sendHitConfirmation(player, false, TkGun.SND_HAMMER_HIT, 1.0F, 1.0F);
				MeleeImpactService.broadcastAttackerHitstop(player, exHitstop);
				MeleeImpactService.sendThunderHammerHitstop(
						player, 3, 0.34F, false, exHitstop);
				st.thunderHammerExPendingSlamFeedback = true;
				st.thunderHammerExPendingSlamScale = slamScale;
			} else {
				MeleeImpactService.sendVerticalSlamFeedback(
						player, 6, slamScale, 0);
			}
		} else if (exHitstop > 0) {
			LivingEntity firstTarget = targets.get(0);
			world.playSound(player, firstTarget.getX(), firstTarget.getY(),
					firstTarget.getZ(), SoundEvent.of(TkGun.SND_HAMMER_HIT),
					SoundCategory.MASTER, 1.75F, 1.0F);
			sendHitConfirmation(player, false, TkGun.SND_HAMMER_HIT, 1.0F, 1.0F);
			MeleeImpactService.broadcastAttackerHitstop(player, exHitstop);
			MeleeImpactService.sendThunderHammerHitstop(
					player, 3, 0.40F, false, exHitstop);
		}
		TkGun.LOGGER.info(
				"[mechaniciancombat] thunder hammer GH-EX stage {} launched {} entities player={}",
				st.thunderHammerExStage, targets.size(),
				player.getName().getString());
	}

	private static boolean sphereOverlapsBox(Vec3d center, double radius,
			Box bounds) {
		double dx = Math.max(Math.max(bounds.minX - center.x, 0.0D),
				center.x - bounds.maxX);
		double dy = Math.max(Math.max(bounds.minY - center.y, 0.0D),
				center.y - bounds.maxY);
		double dz = Math.max(Math.max(bounds.minZ - center.z, 0.0D),
				center.z - bounds.maxZ);
		return dx * dx + dy * dy + dz * dz <= radius * radius;
	}

	private static void applyThunderHammerExAim(
			ServerPlayerEntity player, PState st) {
		if (!st.thunderHammerExAimValid) {
			return;
		}
		if (st.basicCombatFirstPerson) {
			st.thunderHammerExAimYaw = player.getYaw();
			return;
		}
		float yaw = st.thunderHammerExAimYaw;
		player.setYaw(yaw);
		player.setBodyYaw(yaw);
		player.setHeadYaw(yaw);
	}

	private static Vec3d radialLaunchDirection(
			ServerPlayerEntity player, LivingEntity target,
			Vec3d fallback) {
		Vec3d direction = new Vec3d(target.getX() - player.getX(),
				0.0D, target.getZ() - player.getZ());
		return direction.lengthSquared() < 0.04D
				? fallback : direction.normalize();
	}

	private static void addThunderHammerLaunch(
			ServerPlayerEntity player, PState st, LivingEntity target,
			Vec3d direction) {
		Vec3d start = target.getPos();
		double launchDistance = st.thunderHammerExStage == 1
				? TkGun.THUNDER_HAMMER_EX_STAGE1_LAUNCH_DISTANCE
				: TkGun.THUNDER_HAMMER_EX_LAUNCH_DISTANCE;
		Vec3d intended = start.add(direction.multiply(
				launchDistance));
		Vec3d rayStart = start.add(0.0D, 0.5D, 0.0D);
		Vec3d rayEnd = intended.add(0.0D, 0.5D, 0.0D);
		net.minecraft.util.hit.BlockHitResult hit =
				player.getServerWorld().raycast(
						new RaycastContext(rayStart, rayEnd,
								RaycastContext.ShapeType.COLLIDER,
								RaycastContext.FluidHandling.NONE,
								target));
		if (hit.getType()
				== net.minecraft.util.hit.HitResult.Type.BLOCK) {
			intended = hit.getPos().subtract(direction.multiply(0.6D));
		}
		Vec3d end = new Vec3d(intended.x, start.y, intended.z);
		float mainDamage = TkGun.thunderHammerExMainDamage(
				st.thunderHammerExStage)
				+ (st.thunderHammerExFullChargeRelease
						? TkGun.THUNDER_HAMMER_EX_FULL_CHARGE_DAMAGE_BONUS
						: 0.0F);
		ThunderHammerLaunch launch = new ThunderHammerLaunch(
				target, st.thunderHammerExStage, mainDamage, start, end,
				target.hasNoGravity());
		st.thunderHammerExLaunches.add(launch);
		acquireTargetGravityLock(target, launch);
		target.setVelocity(0.0D, 0.0D, 0.0D);
		target.velocityModified = true;
		sendToNearbyViewers(player, target.getPos(),
				new com.tk.gun.net.ExLaunchConvergePayload(
						target.getId()));
	}

	private static void tickThunderHammerLaunches(
			ServerPlayerEntity player, PState st) {
		Iterator<ThunderHammerLaunch> iterator =
				st.thunderHammerExLaunches.iterator();
		while (iterator.hasNext()) {
			ThunderHammerLaunch launch = iterator.next();
			LivingEntity target = launch.entity;
			if (target.isRemoved() || !target.isAlive()) {
				restoreThunderHammerLaunchGravity(launch);
				iterator.remove();
				continue;
			}
			Vec3d previous = target.getPos();
			launch.elapsed++;
			if (launch.elapsed >= TkGun.THUNDER_HAMMER_EX_LAUNCH_TICKS) {
				target.setPosition(launch.end.x, launch.end.y,
						launch.end.z);
				target.setVelocity(0.0D, 0.0D, 0.0D);
				target.velocityModified = true;
				applyThunderHammerExPathHit(player, st, previous,
						target.getPos());
				restoreThunderHammerLaunchGravity(launch);
				applyThunderHammerExImpact(player, target,
						launch.mainDamage);
				iterator.remove();
				continue;
			}
			double progress = launch.elapsed
					/ (double) TkGun.THUNDER_HAMMER_EX_LAUNCH_TICKS;
			double x = launch.start.x
					+ (launch.end.x - launch.start.x) * progress;
			double z = launch.start.z
					+ (launch.end.z - launch.start.z) * progress;
			double y = launch.start.y
					+ Math.sin(Math.PI * progress) * 1.35D;
			target.setPosition(x, y, z);
			target.setVelocity(0.0D, 0.0D, 0.0D);
			target.velocityModified = true;
			applyThunderHammerExPathHit(player, st, previous,
					target.getPos());
		}
	}

	private static void applyThunderHammerExPathHit(
			ServerPlayerEntity player, PState st, Vec3d from,
			Vec3d to) {
		double radius = TkGun.THUNDER_HAMMER_EX_SWEEP_RADIUS;
		Box area = new Box(
				Math.min(from.x, to.x) - radius,
				Math.min(from.y, to.y) - 1.0D,
				Math.min(from.z, to.z) - radius,
				Math.max(from.x, to.x) + radius,
				Math.max(from.y, to.y) + 2.0D,
				Math.max(from.z, to.z) + radius);
		Set<UUID> activeLaunches = new HashSet<>();
		for (ThunderHammerLaunch launch : st.thunderHammerExLaunches) {
			activeLaunches.add(launch.entityId);
		}
		for (LivingEntity candidate : player.getServerWorld()
				.getEntitiesByClass(LivingEntity.class, area,
						entity -> entity != player && entity.isAlive()
								&& entity.canHit()
								&& !entity.isSpectator()
								&& CombatTargeting
										.isTargetable(entity))) {
			UUID id = candidate.getUuid();
			if (activeLaunches.contains(id)
					|| st.thunderHammerExSweepHits.contains(id)
					|| horizontalDistanceToSegment(
							candidate.getBoundingBox().getCenter(),
							from, to) > radius) {
				continue;
			}
			st.thunderHammerExSweepHits.add(id);
			if (st.thunderHammerExStage >= 3) {
				spawnMaceSmashDust(player, candidate);
			}
			applyThunderHammerExImpact(player, candidate,
					TkGun.THUNDER_HAMMER_EX_SWEEP_DAMAGE);
		}
	}

	/** Replays the vanilla mace dust-pillar world event at the hit entity. */
	private static void spawnMaceSmashDust(ServerPlayerEntity player,
			Entity target) {
		if (player == null || target == null) {
			return;
		}
		player.getServerWorld().syncWorldEvent(2013,
				target.getSteppingPos(), 750);
	}

	private static double horizontalDistanceToSegment(Vec3d point,
			Vec3d from, Vec3d to) {
		double dx = to.x - from.x;
		double dz = to.z - from.z;
		double lengthSquared = dx * dx + dz * dz;
		if (lengthSquared < 1.0E-8D) {
			double px = point.x - from.x;
			double pz = point.z - from.z;
			return Math.sqrt(px * px + pz * pz);
		}
		double t = Math.max(0.0D, Math.min(1.0D,
				((point.x - from.x) * dx
						+ (point.z - from.z) * dz)
						/ lengthSquared));
		double px = point.x - (from.x + dx * t);
		double pz = point.z - (from.z + dz * t);
		return Math.sqrt(px * px + pz * pz);
	}

	private static void applyThunderHammerExImpact(
			ServerPlayerEntity player, LivingEntity target,
			float damage) {
		applyThunderHammerExImpact(player, target, damage, true);
	}

	private static void applyThunderHammerExImpact(
			ServerPlayerEntity player, LivingEntity target,
			float damage, boolean spawnImpactParticle) {
		ServerWorld world = player.getServerWorld();
		if (spawnImpactParticle) {
			world.spawnParticles(
					TkGunParticles.EX_HAMMER_THUNDER_EFFECTS[
							player.getRandom().nextInt(
									TkGunParticles
											.EX_HAMMER_THUNDER_EFFECTS.length)],
					target.getX(), target.getY() + 0.02D, target.getZ(),
					1, 0.0D, 0.0D, 0.0D, 0.0D);
		}
		world.playSound(player, target.getX(), target.getY(),
				target.getZ(), SoundEvent.of(
						TkGun.SND_IMPACT),
				SoundCategory.MASTER, 1.75F, 1.0F);
		sendHitConfirmation(player, false, TkGun.SND_IMPACT, 1.0F, 1.0F);
		if (!target.isAlive()
				|| !CombatTargeting.isTargetable(target)) {
			return;
		}
		target.timeUntilRegen = 0;
		target.damage(meleeDamageSource(player), damage);
	}

	private static void restoreThunderHammerLaunchGravity(
			ThunderHammerLaunch launch) {
		releaseTargetGravityLock(launch.entity, launch);
	}

	private static void clearThunderHammerLaunches(PState st) {
		for (ThunderHammerLaunch launch : st.thunderHammerExLaunches) {
			restoreThunderHammerLaunchGravity(launch);
		}
		st.thunderHammerExLaunches.clear();
	}

	private static void captureThunderHammerSprintInertia(
			ServerPlayerEntity player, PState st, boolean freshEntry) {
		boolean boosted = st.kineticSwordDodgeBoost;
		boolean sprinting = player.isSprinting() || boosted;
		if (!freshEntry && !sprinting) {
			return;
		}
		Vec3d vel = player.getVelocity();
		double vx = vel.x;
		double vz = vel.z;
		double velSpeed = Math.hypot(vx, vz);
		if (!Double.isNaN(st.lastX)) {
			double dx = player.getX() - st.lastX;
			double dz = player.getZ() - st.lastZ;
			double deltaSpeed = Math.hypot(dx, dz);
			if (deltaSpeed < 1.6D && deltaSpeed > velSpeed) {
				vx = dx;
				vz = dz;
				velSpeed = deltaSpeed;
			}
		}
		if (!sprinting && velSpeed < 0.24D) {
			if (freshEntry) {
				st.thunderHammerCarryVx = 0.0D;
				st.thunderHammerCarryVz = 0.0D;
			}
			return;
		}
		if (velSpeed < 0.22D) {
			double yaw = Math.toRadians(player.getYaw());
			double fallback = boosted ? 0.56D : 0.36D;
			vx = -Math.sin(yaw) * fallback;
			vz = Math.cos(yaw) * fallback;
			velSpeed = fallback;
		}
		double maxCarry = boosted ? 0.78D : 0.52D;
		if (velSpeed > maxCarry) {
			double scale = maxCarry / velSpeed;
			vx *= scale;
			vz *= scale;
		}
		st.thunderHammerCarryVx = vx;
		st.thunderHammerCarryVz = vz;
	}

	private static void decayThunderHammerCarry(PState st) {
		st.thunderHammerCarryVx *= 0.82D;
		st.thunderHammerCarryVz *= 0.82D;
		if (Math.hypot(st.thunderHammerCarryVx, st.thunderHammerCarryVz) < 0.015D) {
			st.thunderHammerCarryVx = 0.0D;
			st.thunderHammerCarryVz = 0.0D;
		}
	}

	/**
	 * Scans a tight forward corridor along {@code (dirX, dirZ)} for the nearest
	 * alive, hittable, non-friendly living target and returns the horizontal
	 * hitbox surface gap in blocks ({@code forwardCenterDist - (w_p + w_e) / 2}).
	 */
	private static double nearestMeleeForwardSurfaceGap(
			ServerPlayerEntity player, double dirX, double dirZ) {
		double dirLen = Math.hypot(dirX, dirZ);
		if (dirLen <= 1.0E-6D) {
			return Double.POSITIVE_INFINITY;
		}
		double nx = dirX / dirLen;
		double nz = dirZ / dirLen;
		net.minecraft.util.math.Box playerBox = player.getBoundingBox();
		double endX = player.getX() + nx * TkGun.MELEE_LUNGE_PROBE_RANGE;
		double endZ = player.getZ() + nz * TkGun.MELEE_LUNGE_PROBE_RANGE;
		double pad = 1.6D;
		net.minecraft.util.math.Box search = new net.minecraft.util.math.Box(
				Math.min(player.getX(), endX) - pad,
				playerBox.minY - 0.5D,
				Math.min(player.getZ(), endZ) - pad,
				Math.max(player.getX(), endX) + pad,
				playerBox.maxY + 0.5D,
				Math.max(player.getZ(), endZ) + pad);
		double minGap = Double.POSITIVE_INFINITY;
		double playerHalfWidth = player.getWidth() * 0.5D;
		for (Entity entity : player.getServerWorld().getOtherEntities(player, search,
				candidate -> candidate instanceof LivingEntity
						&& candidate.isAlive()
						&& candidate.canHit()
						&& !candidate.isSpectator()
						&& CombatTargeting.isTargetable(candidate)
						&& !CombatTargeting.isFriendlyTo(candidate, player))) {
			net.minecraft.util.math.Box targetBox = entity.getBoundingBox();
			if (targetBox.maxY <= playerBox.minY + 0.05D
					|| targetBox.minY >= playerBox.maxY - 0.05D) {
				continue;
			}
			double dx = entity.getX() - player.getX();
			double dz = entity.getZ() - player.getZ();
			double combinedHalfWidth = playerHalfWidth + entity.getWidth() * 0.5D;
			double forwardDist = dx * nx + dz * nz;
			if (forwardDist <= -0.15D * combinedHalfWidth) {
				continue;
			}
			double surfaceGap = forwardDist - combinedHalfWidth;
			if (surfaceGap > TkGun.MELEE_LUNGE_PROBE_RANGE) {
				continue;
			}
			double lateralDist = Math.abs(dx * (-nz) + dz * nx);
			if (lateralDist > combinedHalfWidth + TkGun.MELEE_LUNGE_CORRIDOR_PADDING) {
				continue;
			}
			if (surfaceGap < minGap) {
				minGap = surfaceGap;
			}
		}
		return minGap;
	}

	/**
	 * Closed-loop melee lunge speed clamp combining:
	 * (A) 3-zone surface-gap brake & single-tick overshoot cap, and
	 * (C) post-hit remaining lunge attenuation while a target remains close.
	 */
	private static double clampMeleeLungeSpeed(double desiredSpeed,
			double surfaceGap, double friction, boolean hitLanded) {
		if (desiredSpeed <= 0.0D) {
			return 0.0D;
		}
		if (surfaceGap <= TkGun.MELEE_LUNGE_STOP_GAP) {
			return 0.0D;
		}
		double speed = desiredSpeed;
		if (hitLanded && surfaceGap < TkGun.MELEE_LUNGE_HIT_CAP_MAX_GAP) {
			speed *= TkGun.MELEE_LUNGE_HIT_REMAINING_SCALE;
		}
		if (Double.isFinite(surfaceGap)) {
			if (surfaceGap < TkGun.MELEE_LUNGE_BRAKE_GAP) {
				double t = (surfaceGap - TkGun.MELEE_LUNGE_STOP_GAP)
						/ (TkGun.MELEE_LUNGE_BRAKE_GAP - TkGun.MELEE_LUNGE_STOP_GAP);
				speed *= MathHelper.clamp(t, 0.0D, 1.0D);
			}
			double safeStep = Math.max(0.0D, surfaceGap - TkGun.MELEE_LUNGE_STOP_GAP);
			double maxSpeed = friction > 1.0E-4D ? (safeStep / friction) : safeStep;
			if (speed > maxSpeed) {
				speed = maxSpeed;
			}
		}
		return Math.max(0.0D, speed);
	}

	/**
	 * Strips or smoothly dampens only the forward approach component of Thunder Hammer
	 * sprint-carry velocity when closing inside the stop/brake gap (Option B).
	 */
	private static void clampThunderHammerCarryForward(PState st,
			double dirX, double dirZ, double surfaceGap) {
		if (!Double.isFinite(surfaceGap)
				|| surfaceGap >= TkGun.MELEE_LUNGE_BRAKE_GAP) {
			return;
		}
		double dirLen = Math.hypot(dirX, dirZ);
		if (dirLen <= 1.0E-6D) {
			return;
		}
		double nx = dirX / dirLen;
		double nz = dirZ / dirLen;
		double forwardCarry = st.thunderHammerCarryVx * nx
				+ st.thunderHammerCarryVz * nz;
		if (forwardCarry <= 0.0D) {
			return;
		}
		double keepScale = surfaceGap <= TkGun.MELEE_LUNGE_STOP_GAP
				? 0.0D
				: MathHelper.clamp(
						(surfaceGap - TkGun.MELEE_LUNGE_STOP_GAP)
								/ (TkGun.MELEE_LUNGE_BRAKE_GAP - TkGun.MELEE_LUNGE_STOP_GAP),
						0.0D, 1.0D);
		double remove = forwardCarry * (1.0D - keepScale);
		st.thunderHammerCarryVx -= nx * remove;
		st.thunderHammerCarryVz -= nz * remove;
	}

	private static void tickThunderHammerMotion(
			ServerPlayerEntity player, PState st, long elapsed,
			int attackTicks) {
		double fromX = st.thunderHammerMoveLastX;
		double fromZ = st.thunderHammerMoveLastZ;
		double toX = player.getX();
		double toZ = player.getZ();
		st.thunderHammerMoveLastX = toX;
		st.thunderHammerMoveLastZ = toZ;
		st.thunderHammerMoveTraveled += Math.max(0.0D,
				(toX - fromX) * st.thunderHammerMoveDirX
						+ (toZ - fromZ) * st.thunderHammerMoveDirZ);
		decayThunderHammerCarry(st);
		Vec3d velocity = player.getVelocity();
		if (!st.kineticSwordForwardInput) {
			st.thunderHammerCarryVx = 0.0D;
			st.thunderHammerCarryVz = 0.0D;
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
			return;
		}
		double surfaceGap = nearestMeleeForwardSurfaceGap(
				player, st.thunderHammerMoveDirX, st.thunderHammerMoveDirZ);
		clampThunderHammerCarryForward(
				st, st.thunderHammerMoveDirX, st.thunderHammerMoveDirZ,
				surfaceGap);
		if (st.thunderHammerMoveDistance <= 0.0D
				|| elapsed >= attackTicks) {
			player.setVelocity(st.thunderHammerCarryVx, velocity.y,
					st.thunderHammerCarryVz);
			player.velocityModified = true;
			return;
		}
		// Feed-forward the authored distance profile. Do not compensate from
		// measured position: client prediction and collision correction make
		// that feedback oscillate at low per-tick speeds.
		double targetNow = thunderHammerTargetDistance(
				st.thunderHammerMoveDistance, (int) elapsed,
				attackTicks);
		double targetNext = thunderHammerTargetDistance(
				st.thunderHammerMoveDistance, (int) elapsed + 1,
				attackTicks);
		double step = Math.max(0.0D, targetNext - targetNow);
		double speed = step
				/ TkGun.THUNDER_HAMMER_CONTROLLED_FRICTION;
		speed = clampMeleeLungeSpeed(speed, surfaceGap,
				TkGun.THUNDER_HAMMER_CONTROLLED_FRICTION,
				st.meleeLungeHitLanded);
		double totalVx = st.thunderHammerMoveDirX * speed + st.thunderHammerCarryVx;
		double totalVz = st.thunderHammerMoveDirZ * speed + st.thunderHammerCarryVz;
		if (Double.isFinite(surfaceGap)) {
			double forwardTotal = totalVx * st.thunderHammerMoveDirX
					+ totalVz * st.thunderHammerMoveDirZ;
			double safeMax = Math.max(0.0D, surfaceGap - TkGun.MELEE_LUNGE_STOP_GAP)
					/ TkGun.THUNDER_HAMMER_CONTROLLED_FRICTION;
			if (forwardTotal > safeMax) {
				double excess = forwardTotal - safeMax;
				totalVx -= st.thunderHammerMoveDirX * excess;
				totalVz -= st.thunderHammerMoveDirZ * excess;
			}
		}
		player.setVelocity(totalVx, velocity.y, totalVz);
		player.velocityModified = true;
	}

	private static double thunderHammerTargetDistance(double distance,
			int tick, int moveTicks) {
		int total = Math.max(1, moveTicks);
		int clampedTick = Math.max(0, Math.min(total, tick));
		double totalWeight = 0.0D;
		double coveredWeight = 0.0D;
		for (int index = 0; index < total; index++) {
			double weight = thunderHammerMotionWeight(index, total);
			totalWeight += weight;
			if (index < clampedTick) {
				coveredWeight += weight;
			}
		}
		return totalWeight <= 1.0E-8D ? distance
				: distance * coveredWeight / totalWeight;
	}

	private static double thunderHammerMotionWeight(int tick, int total) {
		double rampTicks = Math.max(1.0D, Math.min(2.0D, total / 5.0D));
		double decelTicks = Math.max(2.0D,
				Math.min(3.0D, total / 4.0D));
		double position = tick + 0.5D;
		if (position < rampTicks) {
			return smoothStep(position / rampTicks);
		}
		if (position > total - decelTicks) {
			return smoothStep((total - position) / decelTicks);
		}
		return 1.0D;
	}

	private static void handleKineticSwordInput(ServerPlayerEntity player,
			PState st, long now) {
		if (now < st.battleBannerCastUntil) {
			return;
		}
		if (!player.isOnGround() || player.isUsingItem()) {
			return;
		}
		boolean sprintAttackIntent = st.kineticSwordDodgeBoost
				&& (st.kineticSwordMoveInput
						|| player.getVelocity().horizontalLength() > 0.03D);
		if (sprintAttackIntent) {
			st.kineticSwordSprintAttackQueuedUntil = now + 8L;
			if (st.state == TkGun.State.IDLE || st.state == TkGun.State.RUN) {
				beginKineticSwordAccelerationAttack(player, st, now);
				return;
			}
			if (st.state == TkGun.State.ROLL
					|| st.state == TkGun.State.ROLL_TO_IDLE
					|| st.state == TkGun.State.ROLL_TO_RUN) {
				TkGun.LOGGER.info(
						"[mechaniciancombat] buffered kinetic sword sprint attack "
								+ "during {} player={}",
						st.state, player.getName().getString());
				return;
			}
		}
		if (st.state == TkGun.State.MELEE) {
			if (st.kineticSwordAccelerationAttack) {
				// A newer left click selects normal ATK_6; a later right click
				// replaces it with the authored ATK_2-5 branch.
				st.meleeInputPressedAt = now;
				st.meleeInputHeld = true;
				st.kineticSwordQueued = true;
				st.kineticSwordSpecialQueued = 0;
				return;
			}
			if (st.kineticSwordAttack && !st.kineticSwordReturn
					&& st.kineticSwordSpecial < TkGun.KINETIC_SWORD_SPECIAL_EX) {
				// The active special branch owns one shared input slot. A newer
				// left click cancels a queued right-click follow-up.
				st.kineticSwordQueued = true;
				st.kineticSwordSpecialQueued = 0;
			}
			return;
		}
		if (st.state != TkGun.State.IDLE || st.deployed
				|| !GunStateMachine.canFire(st.state)) {
			return;
		}
		beginKineticSwordAttack(player, st, now, 1);
	}

	private static void handleKineticSwordSpecialInput(
			ServerPlayerEntity player, PState st, long now, boolean pressed,
			double effectX, double effectY, double effectZ) {
		st.basicCombatFallAttackHeld = pressed;
		if (!pressed) {
			if (st.basicCombatFallAttackActive) {
				stopBasicCombatFallAttackThrust(player, st, now, true);
				if (!st.basicCombatFallAttackRunJump
						&& holdingKineticSword(player)
						&& now - st.stateStarted >= TkGun.KINETIC_SWORD_EX2_TICKS) {
					launchKineticSwordFallAttackEx3(player, st, now);
				}
			}
			return;
		}
		if (!player.isOnGround() && st.state != TkGun.State.MELEE) {
			armBasicCombatFallAttack(player, st, now);
			return;
		}
		if (st.state != TkGun.State.MELEE || st.kineticSwordReturn
				|| !st.kineticSwordAttack
				|| st.kineticSwordSpecial >= TkGun.KINETIC_SWORD_SPECIAL_EX2) {
			return;
		}
		if (st.kineticSwordAccelerationAttack) {
			st.meleeInputHeld = false;
			st.meleeInputPressedAt = 0L;
			st.kineticSwordQueued = false;
			st.kineticSwordSpecialQueued = TkGun.KINETIC_SWORD_SPECIAL_EX;
			TkGun.LOGGER.info(
					"[mechaniciancombat] GS_run_ATK queued GS_ATK_6_EX (no-ascent-boost) player={}",
					player.getName().getString());
			return;
		}
		if (st.kineticSwordSpecial == TkGun.KINETIC_SWORD_SPECIAL_EX) {
			if (st.kineticSwordExNoAscentBoost) {
				// No-ascent-boost EX6 from GS_run_ATK lands naturally without EX2/EX3 follow-up.
				return;
			}
			st.meleeInputHeld = false;
			st.meleeInputPressedAt = 0L;
			st.kineticSwordQueued = false;
			st.kineticSwordSpecialQueued = TkGun.KINETIC_SWORD_SPECIAL_EX2;
			if (isPlausibleEffectPoint(player, effectX, effectY, effectZ)) {
				st.kineticSwordSpecialEffectX = effectX;
				st.kineticSwordSpecialEffectY = effectY;
				st.kineticSwordSpecialEffectZ = effectZ;
			} else {
				st.kineticSwordSpecialEffectX = Double.NaN;
				st.kineticSwordSpecialEffectY = 0.0D;
				st.kineticSwordSpecialEffectZ = 0.0D;
			}
			TkGun.LOGGER.info(
					"[mechaniciancombat] kinetic sword EX6 buffered EX2 player={}",
					player.getName().getString());
			return;
		}
		if (st.kineticSwordSpecial > 0) {
			// During a 2-5/3-5/4-5 branch, another right click queues the EX
			// finisher. This shared slot lets a later left click override it.
			st.meleeInputHeld = false;
			st.meleeInputPressedAt = 0L;
			st.kineticSwordQueued = false;
			st.kineticSwordSpecialQueued = TkGun.KINETIC_SWORD_SPECIAL_EX;
			return;
		}
		int startStep = TkGun.kineticSwordSpecialStart(st.meleeCombo);
		if (startStep <= 0) {
			TkGun.LOGGER.info(
					"[mechaniciancombat] kinetic sword special ignored after ATK_{} player={}",
					st.meleeCombo, player.getName().getString());
			return;
		}
		long elapsed = now - st.stateStarted;
		int cutTick = TkGun.kineticSwordSpecialCutTick(st.meleeCombo);
		// The branch is an authored late-attack hand-off, not an early cancel.
		if (elapsed < Math.max(1L, cutTick / 2L)) {
			return;
		}
		// Right-click is authoritative over any left-click input buffered first.
		st.meleeInputHeld = false;
		st.meleeInputPressedAt = 0L;
		st.kineticSwordQueued = false;
		st.kineticSwordSpecialQueued = startStep;
		if (isPlausibleEffectPoint(player, effectX, effectY, effectZ)) {
			st.kineticSwordSpecialEffectX = effectX;
			st.kineticSwordSpecialEffectY = effectY;
			st.kineticSwordSpecialEffectZ = effectZ;
		} else {
			st.kineticSwordSpecialEffectX = Double.NaN;
			st.kineticSwordSpecialEffectY = 0.0D;
			st.kineticSwordSpecialEffectZ = 0.0D;
		}
		if (elapsed >= cutTick) {
			beginKineticSwordSpecial(player, st, now, startStep);
		}
	}

	private static boolean isPlausibleEffectPoint(ServerPlayerEntity player,
			double x, double y, double z) {
		if (!Double.isFinite(x) || !Double.isFinite(y)
				|| !Double.isFinite(z)) {
			return false;
		}
		return new Vec3d(x, y, z).squaredDistanceTo(player.getPos()) <= 36.0D;
	}

	private static void beginKineticSwordAttack(ServerPlayerEntity player,
			PState st, long now, int step) {
		if (player.getServer() == null) {
			return;
		}
		boolean carryRunAttackInertia =
				step == 6
						&& st.kineticSwordForwardInput
						&& st.kineticSwordAccelerationAttack
						&& st.kineticSwordRunAttackInertiaActive
						&& st.kineticSwordRunAttackInertiaSpeed
								>= TkGun.KINETIC_SWORD_RUN_ATTACK_MIN_SPEED;
		double carriedSpeed = st.kineticSwordRunAttackInertiaSpeed;
		double carriedDirX = st.kineticSwordMoveDirX;
		double carriedDirZ = st.kineticSwordMoveDirZ;
		stopKineticSwordDodgeBoost(player, st, "attack");
		int combo = Math.max(1, Math.min(TkGun.KINETIC_SWORD_DAMAGE_TICKS.length, step));
		int attackTicks = TkGun.kineticSwordAttackTicks(combo);
		st.meleeCombo = combo;
		st.shotIndex = combo;
		st.shotSeq++;
		st.meleeHitDone = false;
		st.meleeLungeHitLanded = false;
		st.meleeQueued = false;
		st.meleeAtk3MainEnded = false;
		st.meleeAtk3Lunge = false;
		st.meleeAtk4Empowered = false;
		st.meleeHoldOver = false;
		st.meleeDashAttack = false;
		st.meleeDashStunHits.clear();
		st.meleeReturning = false;
		st.kineticSwordReturn = false;
		st.kineticSwordAttack = true;
		st.kineticSwordDraft = false;
		st.kineticSwordAccelerationAttack = false;
		if (!carryRunAttackInertia) {
			clearKineticSwordRunAttackInertia(st);
		} else {
			double initialGap = nearestMeleeForwardSurfaceGap(
					player, carriedDirX, carriedDirZ);
			if (initialGap <= TkGun.MELEE_LUNGE_STOP_GAP) {
				carryRunAttackInertia = false;
				clearKineticSwordRunAttackInertia(st);
			} else {
				carriedSpeed = clampMeleeLungeSpeed(
						carriedSpeed, initialGap,
						holdOverMovementFriction(player), false);
			}
		}
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		st.kineticSwordQueued = false;
		st.kineticSwordHitIndex = 0;
		double yaw = Math.toRadians(player.getYaw());
		st.kineticSwordMoveDirX = carryRunAttackInertia
				? carriedDirX : -Math.sin(yaw);
		st.kineticSwordMoveDirZ = carryRunAttackInertia
				? carriedDirZ : Math.cos(yaw);
		st.kineticSwordMoveDistance = switch (combo) {
			case 1 -> 1.0D;
			case 2, 3, 4, 5, 6 -> 1.0D;
			default -> 0.0D;
		};
		st.kineticSwordMoveStartTick = combo == 1
				? TkGun.KINETIC_SWORD_DAMAGE_TICKS[0][0] : 0;
		st.kineticSwordMoveEndTick =
				Math.max(st.kineticSwordMoveStartTick + 1,
						attackTicks - 1);
		st.kineticSwordMoveLastX = player.getX();
		st.kineticSwordMoveLastZ = player.getZ();
		st.kineticSwordMoveTraveled = 0.0D;
		st.meleePlayedSoundCues.clear();
		st.lastMeleeAt = now;
		st.deployed = false;
		player.stopUsingItem();
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		Vec3d velocity = player.getVelocity();
		player.setVelocity(
				carryRunAttackInertia
						? carriedDirX * carriedSpeed : 0.0D,
				velocity.y,
				carryRunAttackInertia
						? carriedDirZ * carriedSpeed : 0.0D);
		player.velocityModified = true;
		setState(player.getServer(), player, TkGun.State.MELEE,
				attackTicks);
		playMeleeAnimationSounds(player, st, "GS_ATK_" + combo, 0.0D);
		TkGun.LOGGER.info("[mechaniciancombat] kinetic sword attack {} started player={}",
				combo, player.getName().getString());
	}

	private static void beginKineticSwordSpecial(ServerPlayerEntity player,
			PState st, long now, int startStep) {
		beginKineticSwordSpecial(player, st, now, startStep, false);
	}

	private static void beginKineticSwordSpecial(ServerPlayerEntity player,
			PState st, long now, int startStep, boolean noAscentBoost) {
		if (player.getServer() == null) {
			return;
		}
		startStep = startStep >= TkGun.KINETIC_SWORD_SPECIAL_EX
				&& startStep <= TkGun.KINETIC_SWORD_SPECIAL_EX3
				? startStep
				: Math.max(2, Math.min(4, startStep));
		boolean ex = startStep == TkGun.KINETIC_SWORD_SPECIAL_EX;
		boolean ex2 = startStep == TkGun.KINETIC_SWORD_SPECIAL_EX2;
		boolean ex3 = startStep == TkGun.KINETIC_SWORD_SPECIAL_EX3;
		boolean anyEx = ex || ex2 || ex3;
		boolean carryRunAttackInertia =
				startStep == 2
						&& st.kineticSwordForwardInput
						&& st.kineticSwordAccelerationAttack
						&& st.kineticSwordRunAttackInertiaActive
						&& st.kineticSwordRunAttackInertiaSpeed
								>= TkGun.KINETIC_SWORD_RUN_ATTACK_MIN_SPEED;
		double carriedSpeed = st.kineticSwordRunAttackInertiaSpeed;
		double carriedDirX = st.kineticSwordMoveDirX;
		double carriedDirZ = st.kineticSwordMoveDirZ;
		stopKineticSwordDodgeBoost(player, st, "special attack");
		int attackTicks = TkGun.kineticSwordSpecialTicks(startStep);
		st.meleeCombo = anyEx ? 6 : startStep;
		st.shotIndex = anyEx ? 6 : startStep;
		st.shotSeq++;
		st.meleeHitDone = false;
		st.meleeLungeHitLanded = false;
		st.meleeQueued = false;
		st.meleeAtk3MainEnded = false;
		st.meleeAtk3Lunge = false;
		st.meleeAtk4Empowered = false;
		st.meleeHoldOver = false;
		st.meleeDashAttack = false;
		st.meleeDashStunHits.clear();
		st.meleeReturning = false;
		st.kineticSwordReturn = false;
		st.kineticSwordAttack = true;
		st.kineticSwordDraft = false;
		st.kineticSwordAccelerationAttack = false;
		if (!carryRunAttackInertia) {
			clearKineticSwordRunAttackInertia(st);
		} else {
			double initialGap = nearestMeleeForwardSurfaceGap(
					player, carriedDirX, carriedDirZ);
			if (initialGap <= TkGun.MELEE_LUNGE_STOP_GAP) {
				carryRunAttackInertia = false;
				clearKineticSwordRunAttackInertia(st);
			} else {
				carriedSpeed = clampMeleeLungeSpeed(
						carriedSpeed, initialGap,
						holdOverMovementFriction(player), false);
			}
		}
		st.kineticSwordQueued = false;
		st.kineticSwordSpecial = startStep;
		st.kineticSwordSpecialQueued = 0;
		st.kineticSwordHitIndex = 0;
		st.meleeInputHeld = false;
		st.meleeInputPressedAt = 0L;
		double yaw = Math.toRadians(player.getYaw());
		st.kineticSwordMoveDirX = carryRunAttackInertia
				? carriedDirX : -Math.sin(yaw);
		st.kineticSwordMoveDirZ = carryRunAttackInertia
				? carriedDirZ : Math.cos(yaw);
		st.kineticSwordMoveDistance = anyEx ? 0.0D : switch (startStep) {
			case 2 -> 2.0D;
			case 3 -> 1.5D;
			default -> 1.0D;
		};
		st.kineticSwordMoveStartTick = 0;
		st.kineticSwordMoveEndTick = Math.max(1, attackTicks - 1);
		st.kineticSwordMoveLastX = player.getX();
		st.kineticSwordMoveLastZ = player.getZ();
		st.kineticSwordMoveTraveled = 0.0D;
		st.meleePlayedSoundCues.clear();
		st.lastMeleeAt = now;
		st.deployed = false;
		player.stopUsingItem();
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		Vec3d velocity = player.getVelocity();
		if (ex) {
			st.kineticSwordExLanded = false;
			st.kineticSwordExLaunched = false;
			st.kineticSwordExApexReached = false;
			st.kineticSwordExHitDealt = false;
			st.kineticSwordExNoAscentBoost = noAscentBoost;
			st.kineticSwordEx3ImpactDone = false;
			st.kineticSwordExAnchorX = player.getX();
			st.kineticSwordExAnchorY = player.getY();
			st.kineticSwordExAnchorZ = player.getZ();
			clearKineticSwordExPulls(st);
			removeKineticSwordExGravity(player);
			player.setNoGravity(true);
			player.fallDistance = 0.0F;
			player.setVelocity(0.0D, 0.0D, 0.0D);
		} else if (ex2) {
			st.kineticSwordExLanded = false;
			st.kineticSwordEx3ImpactDone = false;
			removeKineticSwordExGravity(player);
			player.setNoGravity(true);
			player.fallDistance = 0.0F;
			player.setVelocity(0.0D, 0.0D, 0.0D);
		} else if (ex3) {
			st.kineticSwordExLanded = false;
			st.kineticSwordEx3ImpactDone = false;
			removeKineticSwordExGravity(player);
			player.setNoGravity(false);
			player.fallDistance = 0.0F;
			double plungeVy = Math.max(
					-TkGun.KINETIC_SWORD_EX3_MAX_FALL_SPEED,
					Math.min(-TkGun.KINETIC_SWORD_EX3_INITIAL_FALL_SPEED,
							velocity.y));
			player.setVelocity(0.0D, plungeVy, 0.0D);
		} else {
			player.setNoGravity(false);
			player.setVelocity(
					carryRunAttackInertia
							? carriedDirX * carriedSpeed : 0.0D,
					velocity.y,
					carryRunAttackInertia
							? carriedDirZ * carriedSpeed : 0.0D);
		}
		player.velocityModified = true;
		setState(player.getServer(), player, TkGun.State.MELEE,
				attackTicks);
		String animation = TkGun.kineticSwordSpecialAnimation(startStep);
		playMeleeAnimationSounds(player, st, animation, 0.0D);
		if (!ex3) {
			playMeleeSoundAt(player, st, TkGun.SND_SKILL_SPARK, 2.0F);
		}
		if (ex2) {
			playMeleeSoundAt(player, st, TkGun.SND_BREEZE_IDLE_AIR4, 1.0F);
		}
		TkGun.LOGGER.info(
				"[mechaniciancombat] kinetic sword special {} started step={} ticks={} player={}",
				animation, startStep, attackTicks,
				player.getName().getString());
	}

	private static void playMeleeSoundAt(ServerPlayerEntity player, PState st,
			Identifier sound, float volume) {
		Vec3d forward = horizontalForward(player.getYaw());
		Vec3d right = new Vec3d(-forward.z, 0.0D, forward.x);
		double x = player.getX() + forward.x * 0.875D + right.x * 0.375D;
		double y = player.getY() + 0.75D;
		double z = player.getZ() + forward.z * 0.875D + right.z * 0.375D;
		if (Double.isFinite(st.kineticSwordSpecialEffectX)
				&& new Vec3d(st.kineticSwordSpecialEffectX,
						st.kineticSwordSpecialEffectY,
						st.kineticSwordSpecialEffectZ)
						.squaredDistanceTo(player.getPos()) <= 9.0D) {
			x = st.kineticSwordSpecialEffectX;
			y = st.kineticSwordSpecialEffectY;
			z = st.kineticSwordSpecialEffectZ;
		}
		player.getServerWorld().playSound(null, x, y, z,
				SoundEvent.of(sound), SoundCategory.PLAYERS, volume, 1.0F);
	}

	private static void beginKineticSwordAccelerationAttack(
			ServerPlayerEntity player, PState st, long now) {
		if (player.getServer() == null || !player.isOnGround()
				|| !holdingKineticSword(player)
				|| !st.kineticSwordDodgeBoost) {
			return;
		}
		Vec3d inheritedVelocity = player.getVelocity();
		double carryX = inheritedVelocity.x;
		double carryZ = inheritedVelocity.z;
		double inheritedSpeed = Math.hypot(carryX, carryZ);
		if (inheritedSpeed <= 0.03D && !st.kineticSwordMoveInput) {
			return;
		}
		double travelSpeed = 0.0D;
		if (!Double.isNaN(st.lastX)) {
			double dx = player.getX() - st.lastX;
			double dz = player.getZ() - st.lastZ;
			travelSpeed = Math.hypot(dx, dz);
			if (travelSpeed < 1.6D && travelSpeed > inheritedSpeed) {
				carryX = dx;
				carryZ = dz;
				inheritedSpeed = travelSpeed;
			}
		}
		if (inheritedSpeed < 0.22D) {
			double yawRadians = Math.toRadians(player.getYaw());
			inheritedSpeed =
					TkGun.KINETIC_SWORD_RUN_ATTACK_FALLBACK_SPEED;
			carryX = -Math.sin(yawRadians) * inheritedSpeed;
			carryZ = Math.cos(yawRadians) * inheritedSpeed;
		} else if (inheritedSpeed
				> TkGun.KINETIC_SWORD_RUN_ATTACK_MAX_CARRY_SPEED) {
			double scale = TkGun.KINETIC_SWORD_RUN_ATTACK_MAX_CARRY_SPEED
					/ inheritedSpeed;
			carryX *= scale;
			carryZ *= scale;
			inheritedSpeed =
					TkGun.KINETIC_SWORD_RUN_ATTACK_MAX_CARRY_SPEED;
		}
		Vec3d inheritedHorizontal = new Vec3d(carryX, 0.0D, carryZ)
				.normalize();
		stopKineticSwordDodgeBoost(player, st, "GS_run_ATK");
		st.kineticSwordSprintAttackQueuedUntil = 0L;
		st.kineticSwordAccelerationInitialSpeed = inheritedSpeed;
		st.kineticSwordRunAttackInertiaActive = true;
		st.kineticSwordRunAttackInertiaSpeed = inheritedSpeed;
		st.meleeCombo = 1;
		st.shotIndex = 1;
		st.shotSeq++;
		st.meleeHitDone = false;
		st.meleeQueued = false;
		st.meleeAtk3MainEnded = false;
		st.meleeAtk3Lunge = false;
		st.meleeAtk4Empowered = false;
		st.meleeHoldOver = false;
		st.meleeDashAttack = false;
		st.meleeDashStunHits.clear();
		st.meleeReturning = false;
		st.kineticSwordReturn = false;
		st.kineticSwordAttack = true;
		st.kineticSwordDraft = false;
		st.kineticSwordAccelerationAttack = true;
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		st.kineticSwordQueued = false;
		st.kineticSwordHitIndex = 0;
		// Preserve st.meleeInputHeld so holding left-click from before or during
		// GS_run_ATK seamlessly chains into the ATK_6 follow-up on completion.
		st.kineticSwordMoveDirX = inheritedHorizontal.x;
		st.kineticSwordMoveDirZ = inheritedHorizontal.z;
		st.kineticSwordMoveDistance = 0.0D;
		st.kineticSwordMoveStartTick = 0;
		st.kineticSwordMoveEndTick = TkGun.KINETIC_SWORD_RUN_ATTACK_TICKS;
		st.kineticSwordMoveLastX = player.getX();
		st.kineticSwordMoveLastZ = player.getZ();
		st.kineticSwordMoveTraveled = 0.0D;
		st.meleePlayedSoundCues.clear();
		st.lastMeleeAt = now;
		st.deployed = false;
		player.stopUsingItem();
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		player.setVelocity(
				st.kineticSwordMoveDirX * inheritedSpeed,
				inheritedVelocity.y,
				st.kineticSwordMoveDirZ * inheritedSpeed);
		player.velocityModified = true;
		setState(player.getServer(), player, TkGun.State.MELEE,
				TkGun.KINETIC_SWORD_RUN_ATTACK_TICKS);
		playMeleeAnimationSounds(player, st, "GS_run_ATK", 0.0D);
		TkGun.LOGGER.info(
				"[mechaniciancombat] kinetic sword GS_run_ATK started: "
						+ "speed={} travel={} ticks={} player={}",
				round3(inheritedSpeed),
				round3(travelSpeed),
				TkGun.KINETIC_SWORD_RUN_ATTACK_TICKS,
				player.getName().getString());
	}

	private static void beginKineticSwordRecovery(ServerPlayerEntity player,
			PState st, long now) {
		if (player.getServer() == null) {
			return;
		}
		if (st.state == TkGun.State.MELEE && st.kineticSwordReturn
				&& st.meleeReturning) {
			return;
		}
		boolean carryRunAttackInertia =
				st.kineticSwordAccelerationAttack
						&& st.kineticSwordRunAttackInertiaActive
						&& st.kineticSwordRunAttackInertiaSpeed
								>= TkGun.KINETIC_SWORD_RUN_ATTACK_MIN_SPEED;
		int recoveryStep = st.kineticSwordSpecial > 0
				? 5 : st.meleeCombo;
		st.kineticSwordAttack = false;
		st.kineticSwordQueued = false;
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		st.kineticSwordReturn = true;
		st.kineticSwordDraft = false;
		st.kineticSwordAccelerationAttack = false;
		if (!carryRunAttackInertia) {
			clearKineticSwordRunAttackInertia(st);
		}
		st.kineticSwordHitIndex = 0;
		st.kineticSwordMoveDistance = 0.0D;
		st.kineticSwordMoveTraveled = 0.0D;
		st.meleeReturning = true;
		st.shotIndex = Math.max(1, Math.min(6, recoveryStep));
		st.shotSeq++;
		st.meleeInputHeld = false;
		st.meleeInputPressedAt = 0L;
		setState(player.getServer(), player, TkGun.State.MELEE,
				TkGun.KINETIC_SWORD_BACK_IDLE_TICKS);
		TkGun.LOGGER.info(
				"[mechaniciancombat] kinetic sword attack {} -> back-idle {} player={}",
				st.meleeCombo, st.shotIndex, player.getName().getString());
	}

	private static void tickKineticSwordAttack(ServerPlayerEntity player,
			PState st, long now) {
		long elapsed = now - st.stateStarted;
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		if (st.kineticSwordSpecial == TkGun.KINETIC_SWORD_SPECIAL_EX) {
			tickKineticSwordExMotion(player, st, elapsed);
			spawnKineticSwordExCastEffects(player, st, elapsed);
		} else if (st.kineticSwordSpecial == TkGun.KINETIC_SWORD_SPECIAL_EX2) {
			player.setNoGravity(true);
			player.fallDistance = 0.0F;
			player.setVelocity(0.0D, 0.0D, 0.0D);
			player.velocityModified = true;
		} else if (st.kineticSwordSpecial == TkGun.KINETIC_SWORD_SPECIAL_EX3) {
			tickKineticSwordEx3Motion(player, st, elapsed);
		} else {
			Vec3d velocity = player.getVelocity();
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
			tickKineticSwordAttackMotion(player, st, elapsed);
		}
		tickKineticSwordRunAttackInertia(player, st, true);

		int specialStep = st.kineticSwordSpecial;
		String animation = specialStep > 0
				? TkGun.kineticSwordSpecialAnimation(specialStep)
				: "GS_ATK_" + st.meleeCombo;
		playMeleeAnimationSounds(player, st, animation, elapsed / 20.0D);
		int[] damageTicks = specialStep > 0
				? TkGun.kineticSwordSpecialDamageTicks(specialStep)
				: TkGun.KINETIC_SWORD_DAMAGE_TICKS[Math.max(0, Math.min(
						TkGun.KINETIC_SWORD_DAMAGE_TICKS.length - 1,
						st.meleeCombo - 1))];
		int attackTicks = specialStep > 0
				? TkGun.kineticSwordSpecialTicks(specialStep)
				: TkGun.kineticSwordAttackTicks(st.meleeCombo);
		while (st.kineticSwordHitIndex < damageTicks.length
				&& elapsed >= Math.min(attackTicks,
						damageTicks[st.kineticSwordHitIndex])) {
			int hitIndex = st.kineticSwordHitIndex;
			int hitStep = specialStep > 0
					? specialStep == 6 ? 6
							: Math.min(5, specialStep + hitIndex)
					: st.meleeCombo;
			boolean finalHit = hitIndex == damageTicks.length - 1;
			boolean finisher = specialStep <= 0 && hitStep == 6 && finalHit;
			st.kineticSwordHitIndex++;
			performKineticSwordHit(player, st, hitStep, finisher,
					hitIndex, finalHit, damageTicks.length > 1);
		}

		if (specialStep <= 0 && st.kineticSwordSpecialQueued > 0
				&& elapsed >= TkGun.kineticSwordSpecialCutTick(
						st.meleeCombo)) {
			beginKineticSwordSpecial(player, st, now,
					st.kineticSwordSpecialQueued);
			return;
		}
		if (specialStep == TkGun.KINETIC_SWORD_SPECIAL_EX) {
			int endTick = st.kineticSwordExHitDealt
					? TkGun.KINETIC_SWORD_EX_HIT_ANIM_TICKS
					: TkGun.KINETIC_SWORD_EX_TOP_TICK;
			boolean wantsEx2 = st.kineticSwordSpecialQueued
					== TkGun.KINETIC_SWORD_SPECIAL_EX2
					&& st.kineticSwordExHitDealt;
			if (wantsEx2 && (elapsed >= TkGun.KINETIC_SWORD_EX_HIT_ANIM_TICKS
					|| elapsed >= endTick && player.isOnGround())) {
				beginKineticSwordSpecial(player, st, now,
						TkGun.KINETIC_SWORD_SPECIAL_EX2);
				return;
			}
			if (elapsed >= endTick && player.isOnGround()) {
				finishKineticSwordEx(player, st, now, true);
				return;
			}
			if (elapsed >= attackTicks) {
				finishKineticSwordEx(player, st, now, false);
				return;
			}
			return;
		}
		if (specialStep == TkGun.KINETIC_SWORD_SPECIAL_EX2) {
			if (elapsed >= TkGun.KINETIC_SWORD_EX2_TICKS) {
				beginKineticSwordSpecial(player, st, now,
						TkGun.KINETIC_SWORD_SPECIAL_EX3);
			}
			return;
		}
		if (specialStep == TkGun.KINETIC_SWORD_SPECIAL_EX3) {
			if ((st.kineticSwordEx3ImpactDone
					&& elapsed >= TkGun.KINETIC_SWORD_EX3_TICKS)
					|| elapsed >= TkGun.KINETIC_SWORD_EX3_MAX_TICKS) {
				beginKineticSwordEx3Recovery(player, st, now);
			}
			return;
		}
		if (elapsed >= attackTicks) {
			boolean wantsNext =
					st.meleeInputHeld || st.kineticSwordQueued;
			if (specialStep > 0) {
				if (st.kineticSwordSpecialQueued == 6) {
					beginKineticSwordSpecial(player, st, now, 6);
					return;
				}
				if (wantsNext) {
					beginKineticSwordAttack(player, st, now, 2);
					return;
				}
			} else if (wantsNext) {
				beginKineticSwordAttack(player, st, now,
						st.meleeCombo
								< TkGun.KINETIC_SWORD_DAMAGE_TICKS.length
								? st.meleeCombo + 1 : 1);
				return;
			}
			beginKineticSwordRecovery(player, st, now);
		}
	}

	private static void tickKineticSwordExMotion(ServerPlayerEntity player,
			PState st, long elapsed) {
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		player.fallDistance = 0.0F;
		if (!st.kineticSwordExLaunched
				&& elapsed < TkGun.KINETIC_SWORD_EX_TAKEOFF_TICK) {
			player.setNoGravity(true);
			player.setVelocity(0.0D, 0.0D, 0.0D);
			player.velocityModified = true;
			return;
		}
		if (!st.kineticSwordExLaunched) {
			GunStateMachine.syncTemporaryModifier(
					player.getAttributeInstance(EntityAttributes.GENERIC_GRAVITY),
					KINETIC_SWORD_EX_GRAVITY,
					TkGun.KINETIC_SWORD_EX_GRAVITY_MULTIPLIER,
					EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
					true);
			player.setNoGravity(false);
			player.setOnGround(false);
			player.setVelocity(0.0D,
					TkGun.KINETIC_SWORD_EX_INITIAL_VERTICAL_SPEED, 0.0D);
			player.velocityModified = true;
			st.kineticSwordExLaunched = true;
			return;
		}
		int apexTick = st.kineticSwordExHitDealt
				? TkGun.KINETIC_SWORD_EX_HIT_ANIM_TICKS
				: TkGun.KINETIC_SWORD_EX_TOP_TICK;
		if (!st.kineticSwordExApexReached
				&& elapsed >= apexTick) {
			removeKineticSwordExGravity(player);
			Vec3d velocity = player.getVelocity();
			player.setVelocity(0.0D, Math.min(0.0D, velocity.y), 0.0D);
			player.velocityModified = true;
			st.kineticSwordExApexReached = true;
			return;
		}
	}

	private static void removeKineticSwordExGravity(
			ServerPlayerEntity player) {
		var gravity = player.getAttributeInstance(
				EntityAttributes.GENERIC_GRAVITY);
		if (gravity != null) {
			gravity.removeModifier(KINETIC_SWORD_EX_GRAVITY);
		}
	}

	private static void tickKineticSwordEx3Motion(ServerPlayerEntity player,
			PState st, long elapsed) {
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		player.setNoGravity(false);
		player.fallDistance = 0.0F;
		if (!st.kineticSwordEx3ImpactDone) {
			if (player.isOnGround()) {
				player.setVelocity(0.0D, 0.0D, 0.0D);
				player.velocityModified = true;
				if (elapsed >= TkGun.KINETIC_SWORD_EX3_IMPACT_TICK) {
					st.kineticSwordEx3ImpactDone = true;
					performKineticSwordEx3Impact(player, st);
				}
				return;
			}
			double nextVy = Math.max(
					-TkGun.KINETIC_SWORD_EX3_MAX_FALL_SPEED,
					Math.min(-TkGun.KINETIC_SWORD_EX3_INITIAL_FALL_SPEED,
							player.getVelocity().y
									- TkGun.KINETIC_SWORD_EX3_FALL_ACCEL));
			player.setVelocity(0.0D, nextVy, 0.0D);
			player.velocityModified = true;
			return;
		}
		player.setVelocity(0.0D, Math.min(0.0D, player.getVelocity().y), 0.0D);
		player.velocityModified = true;
	}

	private static void performKineticSwordEx3Impact(ServerPlayerEntity player,
			PState st) {
		clearKineticSwordExPulls(st);
		ServerWorld world = player.getServerWorld();
		spawnKineticSwordEx3DustPillar(world, player.getSteppingPos());
		playMeleeSoundAt(player, st, TkGun.SND_BREEZE_WIND_BURST2, 1.0F);
		Vec3d center = player.getBoundingBox().getCenter();
		double radius = TkGun.KINETIC_SWORD_EX_RADIUS;
		Box area = Box.of(center, radius * 2.0D, radius * 2.0D, radius * 2.0D);
		int hitCount = 0;
		for (Entity entity : world.getOtherEntities(
				player, area,
				candidate -> candidate.isAlive() && candidate.canHit()
						&& !candidate.isSpectator()
						&& CombatTargeting.isTargetable(candidate)
						&& candidate.getBoundingBox().getCenter()
								.squaredDistanceTo(center)
								<= radius * radius)) {
			if (entity instanceof LivingEntity living) {
				living.timeUntilRegen = 0;
			}
			if (entity.damage(meleeDamageSource(player),
					TkGun.KINETIC_SWORD_EX3_DAMAGE)) {
				Vec3d vel = entity.getVelocity();
				entity.setVelocity(vel.x * 0.2D,
						TkGun.KINETIC_SWORD_EX3_LAUNCH_VERTICAL_SPEED,
						vel.z * 0.2D);
				entity.velocityModified = true;
				entity.fallDistance = 0.0F;
				if (hitCount < 2) {
					world.playSound(player, entity.getX(), entity.getY(),
							entity.getZ(),
							SoundEvents.ENTITY_BREEZE_DEATH,
							SoundCategory.PLAYERS, 1.0F, 1.0F);
				}
				hitCount++;
			}
		}
		if (hitCount > 0) {
			sendHitConfirmation(player, false,
					SoundEvents.ENTITY_BREEZE_DEATH.getId(), 1.0F, 1.0F);
		}
		TkGun.LOGGER.info(
				"[mechaniciancombat] GS_ATK_6_EX3 ground impact hit={} radius={} dmg={} player={}",
				hitCount, radius, TkGun.KINETIC_SWORD_EX3_DAMAGE,
				player.getName().getString());
	}

	/**
	 * Replicates vanilla smash-attack dust pillars (750 particles across inner
	 * plume + 3.5-block outer ring) using the 3-color Kinetic Sword EX palette.
	 */
	private static void spawnKineticSwordEx3DustPillar(ServerWorld world,
			net.minecraft.util.math.BlockPos steppingPos) {
		Vec3d center = steppingPos.toCenterPos().add(0.0D, 0.5D, 0.0D);
		world.spawnParticles(TkGunParticles.KINETIC_SWORD_EX3_DUST_PILLAR,
				center.x, center.y, center.z,
				250, 0.5D, 0.0D, 0.5D, 0.2D);
		int ringSegments = 25;
		for (int i = 0; i < ringSegments; i++) {
			double angle = (Math.PI * 2.0D * i) / ringSegments;
			double rx = center.x + Math.cos(angle) * 3.5D;
			double rz = center.z + Math.sin(angle) * 3.5D;
			world.spawnParticles(TkGunParticles.KINETIC_SWORD_EX3_DUST_PILLAR,
					rx, center.y, rz,
					20, 0.5D, 0.0D, 0.5D, 0.05D);
		}
	}

	private static void beginKineticSwordEx3Recovery(ServerPlayerEntity player,
			PState st, long now) {
		if (player.getServer() == null) {
			return;
		}
		player.setNoGravity(false);
		player.fallDistance = 0.0F;
		removeKineticSwordExGravity(player);
		player.setVelocity(0.0D, Math.min(0.0D, player.getVelocity().y), 0.0D);
		player.velocityModified = true;
		st.kineticSwordAttack = false;
		st.kineticSwordQueued = false;
		st.kineticSwordSpecial = TkGun.KINETIC_SWORD_SPECIAL_EX3;
		st.kineticSwordSpecialQueued = 0;
		st.kineticSwordReturn = true;
		st.kineticSwordDraft = false;
		st.kineticSwordAccelerationAttack = false;
		st.kineticSwordHitIndex = 0;
		st.kineticSwordMoveDistance = 0.0D;
		st.kineticSwordMoveTraveled = 0.0D;
		st.kineticSwordExLanded = false;
		st.kineticSwordExLaunched = false;
		st.kineticSwordExApexReached = false;
		st.kineticSwordExHitDealt = false;
		st.kineticSwordEx3ImpactDone = false;
		st.meleeReturning = true;
		st.shotIndex = 6;
		st.shotSeq++;
		st.meleeInputHeld = false;
		st.meleeInputPressedAt = 0L;
		st.lastMeleeAt = now;
		setState(player.getServer(), player, TkGun.State.MELEE,
				TkGun.KINETIC_SWORD_EX3_BACK_IDLE_TICKS);
		TkGun.LOGGER.info(
				"[mechaniciancombat] GS_ATK_6_EX3 -> GS_ATK_6_EX3_back-idle player={}",
				player.getName().getString());
	}

	private static void finishKineticSwordEx(ServerPlayerEntity player,
			PState st, long now, boolean landed) {
		player.setNoGravity(false);
		player.fallDistance = 0.0F;
		if (landed) {
			player.setVelocity(0.0D, 0.0D, 0.0D);
		} else {
			Vec3d velocity = player.getVelocity();
			player.setVelocity(0.0D, Math.min(-0.08D, velocity.y), 0.0D);
		}
		player.velocityModified = true;
		st.kineticSwordAttack = false;
		st.kineticSwordReturn = false;
		st.kineticSwordQueued = false;
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		st.kineticSwordMoveDistance = 0.0D;
		st.kineticSwordMoveTraveled = 0.0D;
		st.kineticSwordExLanded = landed;
		st.kineticSwordExLaunched = false;
		st.kineticSwordExApexReached = false;
		st.kineticSwordExHitDealt = false;
		st.kineticSwordExNoAscentBoost = false;
		st.kineticSwordEx3ImpactDone = false;
		removeKineticSwordExGravity(player);
		st.meleeInputHeld = false;
		st.meleeInputPressedAt = 0L;
		st.shotIndex = 6;
		st.lastMeleeAt = now;
		setState(player.getServer(), player, TkGun.State.IDLE, 1);
		TkGun.LOGGER.info("[mechaniciancombat] GS_ATK_6_EX {} -> {} player={}",
				landed ? "landed" : "timed out airborne",
				landed ? "fall_back-idle" : "fall", player.getName().getString());
	}

	private static void tickKineticSwordAccelerationAttack(
			ServerPlayerEntity player, PState st, long now) {
		long elapsed = now - st.stateStarted;
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;

		playMeleeAnimationSounds(player, st, "GS_run_ATK",
				elapsed / 20.0D);
		Vec3d velocity = player.getVelocity();
		double inertiaSpeed = st.kineticSwordAccelerationInitialSpeed
				* Math.pow(
						TkGun.KINETIC_SWORD_RUN_ATTACK_INERTIA_FRICTION,
						elapsed);
		st.kineticSwordRunAttackInertiaSpeed = inertiaSpeed;
		if (inertiaSpeed >= TkGun.KINETIC_SWORD_RUN_ATTACK_MIN_SPEED) {
			player.setVelocity(st.kineticSwordMoveDirX * inertiaSpeed,
					velocity.y, st.kineticSwordMoveDirZ * inertiaSpeed);
		} else {
			st.kineticSwordRunAttackInertiaActive = false;
			player.setVelocity(0.0D, velocity.y, 0.0D);
		}
		player.velocityModified = true;
		while (st.kineticSwordHitIndex
				< TkGun.KINETIC_SWORD_RUN_ATTACK_DAMAGE_TICKS.length
				&& elapsed >= TkGun.KINETIC_SWORD_RUN_ATTACK_DAMAGE_TICKS[
						st.kineticSwordHitIndex]) {
			performKineticSwordRunAttackHit(player,
					st.kineticSwordHitIndex++);
		}
		if (elapsed >= TkGun.KINETIC_SWORD_RUN_ATTACK_TICKS) {
			if (st.kineticSwordSpecialQueued == TkGun.KINETIC_SWORD_SPECIAL_EX) {
				beginKineticSwordSpecial(player, st, now,
						TkGun.KINETIC_SWORD_SPECIAL_EX, true);
			} else if (st.kineticSwordSpecialQueued >= 2) {
				beginKineticSwordSpecial(player, st, now,
						st.kineticSwordSpecialQueued);
			} else if (st.meleeInputHeld || st.kineticSwordQueued) {
				beginKineticSwordAttack(player, st, now, 6);
			} else {
				beginKineticSwordRecovery(player, st, now);
			}
		}
	}

	private static void performKineticSwordRunAttackHit(
			ServerPlayerEntity player, int hitIndex) {
		Vec3d center = player.getBoundingBox().getCenter();
		double radius = TkGun.KINETIC_SWORD_RUN_ATTACK_RADIUS;
		Box area = Box.of(center,
				radius * 2.0D, radius * 2.0D, radius * 2.0D);
		List<Entity> hitTargets = new ArrayList<>();
		for (Entity entity : player.getServerWorld().getOtherEntities(
				player, area,
				candidate -> candidate.isAlive() && candidate.canHit()
						&& !candidate.isSpectator()
						&& CombatTargeting.isTargetable(candidate)
						&& candidate.getBoundingBox().getCenter()
								.squaredDistanceTo(center)
								<= radius * radius)) {
			if (entity instanceof LivingEntity living) {
				living.timeUntilRegen = 0;
			}
			if (entity.damage(meleeDamageSource(player),
					TkGun.KINETIC_SWORD_DAMAGE)) {
				hitTargets.add(entity);
			}
		}
		if (!hitTargets.isEmpty()) {
			boolean finalHit = hitIndex
					>= TkGun.KINETIC_SWORD_RUN_ATTACK_DAMAGE_TICKS.length - 1;
			int baseHitstop = finalHit
					? TkGun.KINETIC_SWORD_SPECIAL_HITSTOP_TICKS
					: TkGun.KINETIC_SWORD_MULTI_LIGHT_HITSTOP_TICKS;
			int hitstop = claimMeleeHitstop(state(player), baseHitstop, hitIndex, finalHit);
			MeleeImpactService.apply(player, hitTargets,
					horizontalForward(player.getYaw()),
					MeleeImpactService.ATK_2_TICKS, false, false,
					false, hitstop);
			if (hitstop > 0) {
				MeleeImpactService.sendCameraShake(player,
						2, finalHit, finalHit ? 0.28F : 0.16F);
			}
		}
		TkGun.LOGGER.info(
				"[mechaniciancombat] GS_run_ATK hit {} targets "
						+ "frame={} radius={} player={}",
				hitTargets.size(), hitIndex, radius,
				player.getName().getString());
	}

	/**
	 * Carries GS_run_ATK momentum through recovery or the pre-input ATK_2-5.
	 * Special attacks add this velocity to their authored step; recovery uses
	 * it directly.
	 */
	private static void tickKineticSwordRunAttackInertia(
			ServerPlayerEntity player, PState st, boolean additive) {
		if (!st.kineticSwordRunAttackInertiaActive) {
			return;
		}
		double nextSpeed = st.kineticSwordRunAttackInertiaSpeed
				* TkGun.KINETIC_SWORD_RUN_ATTACK_HANDOFF_FRICTION;
		if (nextSpeed < TkGun.KINETIC_SWORD_RUN_ATTACK_MIN_SPEED) {
			clearKineticSwordRunAttackInertia(st);
			if (!additive) {
				Vec3d velocity = player.getVelocity();
				player.setVelocity(0.0D, velocity.y, 0.0D);
				player.velocityModified = true;
			}
			return;
		}
		st.kineticSwordRunAttackInertiaSpeed = nextSpeed;
		Vec3d velocity = player.getVelocity();
		double baseX = additive ? velocity.x : 0.0D;
		double baseZ = additive ? velocity.z : 0.0D;
		if (additive) {
			double surfaceGap = nearestMeleeForwardSurfaceGap(
					player, st.kineticSwordMoveDirX, st.kineticSwordMoveDirZ);
			if (surfaceGap <= TkGun.MELEE_LUNGE_STOP_GAP) {
				clearKineticSwordRunAttackInertia(st);
				return;
			}
			double friction = holdOverMovementFriction(player);
			nextSpeed = clampMeleeLungeSpeed(nextSpeed, surfaceGap,
					friction, st.meleeLungeHitLanded);
			if (Double.isFinite(surfaceGap)) {
				double baseForward = baseX * st.kineticSwordMoveDirX
						+ baseZ * st.kineticSwordMoveDirZ;
				double safeMax = Math.max(0.0D, surfaceGap - TkGun.MELEE_LUNGE_STOP_GAP)
						/ Math.max(1.0E-4D, friction);
				nextSpeed = Math.max(0.0D,
						Math.min(nextSpeed, safeMax - Math.max(0.0D, baseForward)));
			}
			if (nextSpeed <= 1.0E-5D) {
				return;
			}
		}
		player.setVelocity(
				baseX + st.kineticSwordMoveDirX * nextSpeed,
				velocity.y,
				baseZ + st.kineticSwordMoveDirZ * nextSpeed);
		player.velocityModified = true;
	}

	private static void clearKineticSwordRunAttackInertia(PState st) {
		st.kineticSwordRunAttackInertiaActive = false;
		st.kineticSwordRunAttackInertiaSpeed = 0.0D;
	}

	private static void tickKineticSwordSprintAttackQueue(
			ServerPlayerEntity player, PState st, long now) {
		if (st.kineticSwordSprintAttackQueuedUntil <= 0L) {
			return;
		}
		if (now < st.battleBannerCastUntil) {
			return;
		}
		if (now > st.kineticSwordSprintAttackQueuedUntil
				|| !holdingKineticSword(player)
				|| !st.kineticSwordDodgeBoost) {
			st.kineticSwordSprintAttackQueuedUntil = 0L;
			return;
		}
		if (st.state != TkGun.State.IDLE && st.state != TkGun.State.RUN) {
			return;
		}
		if (!st.kineticSwordMoveInput
				&& player.getVelocity().horizontalLength() <= 0.03D) {
			st.kineticSwordSprintAttackQueuedUntil = 0L;
			return;
		}
		beginKineticSwordAccelerationAttack(player, st, now);
	}

	private static void tickKineticSwordAttackMotion(ServerPlayerEntity player,
			PState st, long elapsed) {
		double dx = player.getX() - st.kineticSwordMoveLastX;
		double dz = player.getZ() - st.kineticSwordMoveLastZ;
		st.kineticSwordMoveLastX = player.getX();
		st.kineticSwordMoveLastZ = player.getZ();
		st.kineticSwordMoveTraveled += Math.max(0.0D,
				dx * st.kineticSwordMoveDirX + dz * st.kineticSwordMoveDirZ);
		if (!st.kineticSwordForwardInput) {
			clearKineticSwordRunAttackInertia(st);
			Vec3d velocity = player.getVelocity();
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
			return;
		}
		if (st.kineticSwordMoveDistance <= 0.0D
				|| elapsed < st.kineticSwordMoveStartTick
				|| elapsed >= st.kineticSwordMoveEndTick) {
			return;
		}
		double remaining = Math.max(0.0D,
				st.kineticSwordMoveDistance - st.kineticSwordMoveTraveled);
		long totalTicks = Math.max(1L,
				st.kineticSwordMoveEndTick - st.kineticSwordMoveStartTick);
		// Feed-forward quadratic ease-out profile (matches tickThunderHammerMotion's
		// anti-surge rule): never divide remaining by shrinking ticksLeft, which
		// caused sharp back-half acceleration after hitstop or mob collision.
		double p0 = MathHelper.clamp(
				(elapsed - st.kineticSwordMoveStartTick) / (double) totalTicks,
				0.0D, 1.0D);
		double p1 = MathHelper.clamp(
				(elapsed + 1L - st.kineticSwordMoveStartTick) / (double) totalTicks,
				0.0D, 1.0D);
		double d0 = st.kineticSwordMoveDistance * (1.0D - (1.0D - p0) * (1.0D - p0));
		double d1 = st.kineticSwordMoveDistance * (1.0D - (1.0D - p1) * (1.0D - p1));
		double step = Math.min(remaining, Math.max(0.0D, d1 - d0));
		double friction = holdOverMovementFriction(player);
		double speed = step / friction;
		double surfaceGap = nearestMeleeForwardSurfaceGap(
				player, st.kineticSwordMoveDirX, st.kineticSwordMoveDirZ);
		if (surfaceGap <= TkGun.MELEE_LUNGE_STOP_GAP) {
			clearKineticSwordRunAttackInertia(st);
		}
		speed = clampMeleeLungeSpeed(
				speed, surfaceGap, friction, st.meleeLungeHitLanded);
		Vec3d velocity = player.getVelocity();
		player.setVelocity(st.kineticSwordMoveDirX * speed, velocity.y,
				st.kineticSwordMoveDirZ * speed);
		player.velocityModified = true;
	}

	private static void performKineticSwordHit(ServerPlayerEntity player,
			PState st, int step, boolean finisher) {
		performKineticSwordHit(player, st, step, finisher, 0, true, false);
	}

	private static void performKineticSwordHit(ServerPlayerEntity player,
			PState st, int step, boolean finisher,
			int hitIndex, boolean finalHit, boolean multiHitClip) {
		if (st.kineticSwordSpecial == 6) {
			performKineticSwordExAreaHit(player);
			return;
		}
		boolean thunderHammer = TkGun.isThunderHammer(player);
		AttackAxes axes = attackAxes(
				thunderHammer
						? 0.0F
						: TkGun.kineticSwordAttackPitch(
								player.getPitch(), st.basicCombatFirstPerson),
				player.getYaw());
		Vec3d forward = axes.forward();
		Vec3d right = axes.right();
		Vec3d up = axes.up();
		Vec3d knockbackForward = horizontalForward(player.getYaw());
		Vec3d origin = player.getPos().add(0.0D, 1.0D, 0.0D);
		int attackStep = Math.max(1, Math.min(6, step));
		double attackRange = finisher
				? TkGun.KINETIC_SWORD_FINISHER_RANGE
				: thunderHammer
						? TkGun.thunderHammerAttackRange(attackStep)
						: TkGun.kineticSwordAttackRange(attackStep);
		Vec3d center = origin.add(forward.multiply(attackRange * 0.5D));
		double halfWidth = finisher
				? TkGun.KINETIC_SWORD_FINISHER_HALF_WIDTH
				: thunderHammer
						? TkGun.THUNDER_HAMMER_ATTACK_HALF_WIDTH
						: TkGun.KINETIC_SWORD_ATTACK_HALF_WIDTH;
		double halfHeight = thunderHammer
				? TkGun.THUNDER_HAMMER_ATTACK_HALF_HEIGHT
				: TkGun.KINETIC_SWORD_ATTACK_HALF_HEIGHT;
		double halfDepth = attackRange * 0.5D;
		boolean ringHit = !thunderHammer && attackStep == 6;
		double ringHalfHeight = Math.max(halfHeight, 1.5D);
		net.minecraft.util.math.Box search = player.getBoundingBox()
				.expand(5.0D, 5.0D, 5.0D);
		List<Entity> hitTargets = new ArrayList<>();
		for (Entity entity : player.getServerWorld().getOtherEntities(player, search,
				candidate -> candidate.isAlive() && candidate.canHit()
						&& !candidate.isSpectator()
						&& CombatTargeting.isTargetable(candidate))) {
			if (ringHit) {
				net.minecraft.util.math.Box targetBox = entity.getBoundingBox();
				double clampedX = MathHelper.clamp(player.getX(), targetBox.minX, targetBox.maxX);
				double clampedZ = MathHelper.clamp(player.getZ(), targetBox.minZ, targetBox.maxZ);
				double dx = clampedX - player.getX();
				double dz = clampedZ - player.getZ();
				if (dx * dx + dz * dz > attackRange * attackRange
						|| targetBox.maxY < origin.y - ringHalfHeight
						|| targetBox.minY > origin.y + ringHalfHeight) {
					continue;
				}
			} else if (!orientedBoxOverlaps(entity.getBoundingBox(), center,
					right, up, forward, halfWidth, halfHeight, halfDepth)) {
				continue;
			}
			if (entity instanceof LivingEntity living) {
				living.timeUntilRegen = 0;
			}
			if (entity.damage(meleeDamageSource(player),
					thunderHammer ? TkGun.THUNDER_HAMMER_DAMAGE
							: TkGun.KINETIC_SWORD_DAMAGE)) {
				hitTargets.add(entity);
			}
		}
		if (!hitTargets.isEmpty()) {
			st.meleeLungeHitLanded = true;
			if (thunderHammer) {
				if (st.meleeCombo == 2) {
					for (Entity target : hitTargets) {
						spawnMaceSmashDust(player, target);
					}
				}
				applyThunderHammerBurst(player, hitTargets);
				int hitstop = claimMeleeHitstop(st,
						TkGun.thunderHammerNormalHitstopTicks(st.meleeCombo));
				MeleeImpactService.applyThunderHammer(player, hitTargets,
						knockbackForward,
						MeleeImpactService.ATK_2_TICKS, hitstop);
				if (hitstop > 0) {
					boolean heavyStep = st.meleeCombo == 2 || st.meleeCombo == 4;
					float shakeScale = switch (st.meleeCombo) {
						case 1 -> 0.25F;
						case 2 -> 0.38F;
						case 3 -> 0.30F;
						default -> 0.42F;
					};
					MeleeImpactService.sendThunderHammerHitstop(
							player, heavyStep ? 3 : 2, shakeScale,
							st.meleeCombo == 2, hitstop);
				}
			} else {
				int baseSwordHitstop;
				if (st.kineticSwordSpecial > 0) {
					if (st.kineticSwordSpecial >= TkGun.KINETIC_SWORD_SPECIAL_EX) {
						baseSwordHitstop = TkGun.KINETIC_SWORD_EX_HITSTOP_TICKS;
					} else {
						baseSwordHitstop = finalHit
								? TkGun.KINETIC_SWORD_SPECIAL_HITSTOP_TICKS
								: TkGun.KINETIC_SWORD_MULTI_LIGHT_HITSTOP_TICKS;
					}
				} else if (multiHitClip && !finalHit) {
					baseSwordHitstop = TkGun.KINETIC_SWORD_MULTI_LIGHT_HITSTOP_TICKS;
				} else {
					baseSwordHitstop = TkGun.kineticSwordNormalHitstopTicks(st.meleeCombo);
				}
				boolean pauseServerTimeline = !(multiHitClip && !finalHit
						&& baseSwordHitstop <= TkGun.KINETIC_SWORD_MULTI_LIGHT_HITSTOP_TICKS);
				int hitstop = claimMeleeHitstop(st, baseSwordHitstop, hitIndex,
						pauseServerTimeline);
				MeleeImpactService.apply(player, hitTargets,
						knockbackForward,
						MeleeImpactService.ATK_2_TICKS, false, false,
						false, hitstop);
				if (hitstop > 0) {
					boolean heavy = hitstop >= TkGun.KINETIC_SWORD_SPECIAL_HITSTOP_TICKS;
					boolean light = hitstop <= TkGun.KINETIC_SWORD_MULTI_LIGHT_HITSTOP_TICKS;
					MeleeImpactService.sendCameraShake(player,
							heavy ? 3 : 2,
							heavy,
							heavy ? 0.32F : (light ? 0.16F : 0.24F));
				}
			}
			TkGun.LOGGER.info(
					"[mechaniciancombat] {} ATK_{} hit {} targets "
							+ "finisher={} player={}",
					thunderHammer ? "thunder hammer" : "kinetic sword",
					st.meleeCombo, hitTargets.size(), finisher,
					player.getName().getString());
		}
	}

	/**
	 * Surviving direct targets have a 50% chance to create a thunder pulse.
	 * Any kill guarantees one pulse centered on a random targetable entity
	 * within a 9-block radius of the attacker.
	 */
	private static void applyThunderHammerBurst(
			ServerPlayerEntity player, List<Entity> directTargets) {
		ServerWorld world = player.getServerWorld();
		Set<UUID> directIds = new HashSet<>();
		Set<UUID> burstIds = new HashSet<>();
		List<Vec3d> centers = new ArrayList<>();
		boolean killed = false;
		Vec3d killFallback = null;
		for (Entity target : directTargets) {
			directIds.add(target.getUuid());
			Vec3d center = target.getBoundingBox().getCenter();
			if (!target.isAlive()) {
				killed = true;
				if (killFallback == null) {
					killFallback = center;
				}
				continue;
			}
			if (player.getRandom().nextDouble()
					< TkGun.THUNDER_HAMMER_BURST_CHANCE) {
				centers.add(center);
			}
		}
		if (killed) {
			Entity randomTarget = randomThunderTarget(player,
					TkGun.THUNDER_HAMMER_KILL_CHAIN_RADIUS);
			centers.add(randomTarget == null ? killFallback
					: randomTarget.getBoundingBox().getCenter());
		}
		for (Vec3d center : centers) {
			world.spawnParticles(
					TkGunParticles.NORMAL_HAMMER_THUNDER_EFFECTS[
							player.getRandom().nextInt(
									TkGunParticles
											.NORMAL_HAMMER_THUNDER_EFFECTS.length)],
					center.x, center.y, center.z, 1,
					0.0D, 0.0D, 0.0D, 0.0D);
		}
		double radius = TkGun.THUNDER_HAMMER_BURST_RADIUS;
		for (Vec3d center : centers) {
			net.minecraft.util.math.Box area =
					net.minecraft.util.math.Box.of(center,
							radius * 2.0D, radius * 2.0D,
							radius * 2.0D);
			for (LivingEntity candidate : world.getEntitiesByClass(
					LivingEntity.class, area,
					entity -> entity != player && entity.isAlive()
							&& entity.canHit() && !entity.isSpectator()
							&& CombatTargeting.isTargetable(entity))) {
				UUID candidateId = candidate.getUuid();
				if (directIds.contains(candidateId)
						|| burstIds.contains(candidateId)) {
					continue;
				}
				Vec3d candidateCenter =
						candidate.getBoundingBox().getCenter();
				double dx = candidateCenter.x - center.x;
				double dy = candidateCenter.y - center.y;
				double dz = candidateCenter.z - center.z;
				if (dx * dx + dz * dz > radius * radius
						|| Math.abs(dy) > radius) {
					continue;
				}
				candidate.timeUntilRegen = 0;
				if (candidate.damage(meleeDamageSource(player),
						TkGun.THUNDER_HAMMER_DAMAGE)) {
					burstIds.add(candidateId);
				}
			}
		}
		TkGun.LOGGER.info(
				"[mechaniciancombat] thunder hammer burst "
						+ "centres={} killed={} damaged={} radius={} "
						+ "player={}",
				centers.size(), killed, burstIds.size(), radius,
				player.getName().getString());
	}

	private static Entity randomThunderTarget(ServerPlayerEntity player,
			double radius) {
		List<LivingEntity> candidates = new ArrayList<>();
		for (LivingEntity candidate : player.getServerWorld()
				.getEntitiesByClass(LivingEntity.class,
						player.getBoundingBox().expand(radius),
						entity -> entity != player && entity.isAlive()
								&& entity.canHit()
								&& !entity.isSpectator()
								&& CombatTargeting.isTargetable(entity))) {
			if (candidate.getBoundingBox().getCenter()
					.squaredDistanceTo(player.getBoundingBox().getCenter())
					<= radius * radius) {
				candidates.add(candidate);
			}
		}
		return candidates.isEmpty() ? null
				: candidates.get(player.getRandom().nextInt(
						candidates.size()));
	}

	private static void performKineticSwordExAreaHit(
			ServerPlayerEntity player) {
		Vec3d center = player.getBoundingBox().getCenter();
		double radius = TkGun.KINETIC_SWORD_EX_RADIUS;
		net.minecraft.util.math.Box area = net.minecraft.util.math.Box.of(
				center, radius * 2.0D, radius * 2.0D, radius * 2.0D);
		Vec3d knockbackForward = horizontalForward(player.getYaw());
		List<Entity> hitTargets = new ArrayList<>();
		for (Entity entity : player.getServerWorld().getOtherEntities(
				player, area,
				candidate -> candidate.isAlive() && candidate.canHit()
						&& !candidate.isSpectator()
						&& CombatTargeting.isTargetable(candidate)
						&& candidate.getBoundingBox().getCenter()
								.squaredDistanceTo(center)
								<= radius * radius)) {
			if (entity instanceof LivingEntity living) {
				living.timeUntilRegen = 0;
			}
			if (entity.damage(meleeDamageSource(player),
					TkGun.KINETIC_SWORD_DAMAGE)) {
				hitTargets.add(entity);
			}
		}
		PState st = state(player);
		boolean dealtDamage = !hitTargets.isEmpty();
		boolean applyAscentBoost = dealtDamage && !st.kineticSwordExNoAscentBoost;
		st.kineticSwordExHitDealt = applyAscentBoost;
		if (applyAscentBoost && st.kineticSwordExLaunched
				&& !st.kineticSwordExApexReached) {
			removeKineticSwordExGravity(player);
			GunStateMachine.syncTemporaryModifier(
					player.getAttributeInstance(EntityAttributes.GENERIC_GRAVITY),
					KINETIC_SWORD_EX_GRAVITY,
					TkGun.KINETIC_SWORD_EX_MULTI_PULL_GRAVITY_MULTIPLIER,
					EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL,
					true);
		}
		if (dealtDamage) {
			rebroadcast(player);
		}
		if (!hitTargets.isEmpty()) {
			int hitstop = claimMeleeHitstop(st,
					TkGun.KINETIC_SWORD_EX_HITSTOP_TICKS);
			MeleeImpactService.apply(player, hitTargets,
					knockbackForward,
					MeleeImpactService.ATK_2_TICKS, false, false,
					false, hitstop);
			if (hitstop > 0) {
				MeleeImpactService.sendCameraShake(player, 3, true, 0.34F);
			}
		}
		startKineticSwordExPull(player, st);
		TkGun.LOGGER.info(
				"[mechaniciancombat] kinetic sword EX6 area hit {} targets "
						+ "center=({}, {}, {}) player={}",
				hitTargets.size(), round3(center.x), round3(center.y),
				round3(center.z), player.getName().getString());
	}

	private static void startKineticSwordExPull(
			ServerPlayerEntity player, PState st) {
		clearKineticSwordExPulls(st);
		Vec3d anchor = new Vec3d(
				st.kineticSwordExAnchorX,
				st.kineticSwordExAnchorY,
				st.kineticSwordExAnchorZ);
		double outerRadius = TkGun.KINETIC_SWORD_EX_RADIUS;
		Box search = Box.of(anchor,
				outerRadius * 2.0D,
				outerRadius * 2.0D,
				outerRadius * 2.0D);
		List<Entity> candidates = new ArrayList<>();
		List<Double> sourceAngles = new ArrayList<>();
		int skippedInner = 0;
		for (Entity entity : player.getServerWorld().getOtherEntities(
				player, search,
				candidate -> candidate.isAlive()
						&& candidate.canHit()
						&& !candidate.isSpectator()
						&& CombatTargeting.isTargetable(candidate))) {
			Vec3d center = entity.getBoundingBox().getCenter();
			double dx = center.x - anchor.x;
			double dz = center.z - anchor.z;
			double horizontalDistance = Math.hypot(dx, dz);
			double targetRadius = Math.max(
					KINETIC_SWORD_EX_PULL_RING_RADIUS,
					KINETIC_SWORD_EX_PULL_INNER_HALF_SIZE
							+ entity.getWidth() * 0.5D);
			if (horizontalDistance > outerRadius
					|| Math.abs(center.y - anchor.y) > outerRadius) {
				continue;
			}
			if (horizontalDistance <= targetRadius) {
				skippedInner++;
				continue;
			}
			candidates.add(entity);
			sourceAngles.add(Math.atan2(dz, dx));
		}
		sourceAngles.sort(Double::compareTo);
		if (candidates.isEmpty()) {
			TkGun.LOGGER.info(
					"[mechaniciancombat] kinetic sword EX6 pull started "
							+ "0 targets (alreadyInRing={}) player={}",
					skippedInner, player.getName().getString());
			return;
		}
		double firstAngle = sourceAngles.get(0);
		double angleStep = Math.PI * 2.0D / candidates.size();
		for (int index = 0; index < candidates.size(); index++) {
			Entity entity = candidates.get(index);
			double angle = candidates.size() == 1
					? sourceAngles.get(0)
					: firstAngle + angleStep * index;
			double radius = Math.max(
					KINETIC_SWORD_EX_PULL_RING_RADIUS,
					KINETIC_SWORD_EX_PULL_INNER_HALF_SIZE
							+ entity.getWidth() * 0.5D);
			KineticSwordExPull pull = new KineticSwordExPull(
					entity, angle, radius,
					entity.hasNoGravity());
			acquireTargetGravityLock(entity, pull);
			entity.fallDistance = 0.0F;
			st.kineticSwordExPulls.add(pull);
		}
		TkGun.LOGGER.info(
				"[mechaniciancombat] kinetic sword EX6 pull started "
						+ "{} targets player={}",
				st.kineticSwordExPulls.size(),
				player.getName().getString());
	}

	private static void tickKineticSwordExPulls(
			ServerPlayerEntity player, PState st) {
		if (st.kineticSwordExPulls.isEmpty()) {
			return;
		}
		Iterator<KineticSwordExPull> iterator =
				st.kineticSwordExPulls.iterator();
		while (iterator.hasNext()) {
			KineticSwordExPull pull = iterator.next();
			Entity entity = pull.entity;
			if (entity.isRemoved() || !entity.isAlive()
					|| entity.getWorld() != player.getServerWorld()
					|| !entity.getUuid().equals(pull.entityId)) {
				releaseTargetGravityLock(entity, pull);
				iterator.remove();
				continue;
			}
			pull.elapsed++;
			Vec3d target = new Vec3d(
					st.kineticSwordExAnchorX
							+ Math.cos(pull.targetAngle)
									* pull.targetRadius,
					st.kineticSwordExAnchorY,
					st.kineticSwordExAnchorZ
							+ Math.sin(pull.targetAngle)
									* pull.targetRadius);
			int remaining = Math.max(1,
					KINETIC_SWORD_EX_PULL_TICKS - pull.elapsed);
			Vec3d current = entity.getPos();
			Vec3d next = current.add(target.subtract(current)
					.multiply(1.0D / remaining));
			entity.setPosition(next);
			entity.setVelocity(0.0D, 0.0D, 0.0D);
			entity.velocityModified = true;
			entity.fallDistance = 0.0F;
			if (pull.elapsed >= KINETIC_SWORD_EX_PULL_TICKS) {
				entity.setPosition(target);
				releaseTargetGravityLock(entity, pull);
				iterator.remove();
			}
		}
	}

	private static void clearKineticSwordExPulls(PState st) {
		for (KineticSwordExPull pull : st.kineticSwordExPulls) {
			releaseTargetGravityLock(pull.entity, pull);
		}
		st.kineticSwordExPulls.clear();
	}

	private static void spawnKineticSwordExCastEffects(
			ServerPlayerEntity player, PState st, long elapsed) {
		if (elapsed < 0L
				|| elapsed > KINETIC_SWORD_EX_CAST_FX_TICKS) {
			return;
		}
		ServerWorld world = player.getServerWorld();
		double progress = KINETIC_SWORD_EX_CAST_FX_TICKS <= 0
				? 1.0D : elapsed / (double) KINETIC_SWORD_EX_CAST_FX_TICKS;
		double radius = MathHelper.lerp(progress,
				KINETIC_SWORD_EX_PULL_OUTER_HALF_SIZE,
				KINETIC_SWORD_EX_PULL_INNER_HALF_SIZE);
		Vector3f color = kineticSwordExRingColor((float) progress);
		DustParticleEffect ring = new DustParticleEffect(color, 1.15F);
		int ringPoints = 40;
		for (int point = 0; point < ringPoints; point++) {
			double angle = Math.PI * 2.0D * point / ringPoints;
			double x = st.kineticSwordExAnchorX
					+ Math.cos(angle) * radius;
			double z = st.kineticSwordExAnchorZ
					+ Math.sin(angle) * radius;
			world.spawnParticles(ring, x,
					st.kineticSwordExAnchorY + 0.12D, z,
					1, 0.015D, 0.015D, 0.015D, 0.0D);
		}
	}

	private static Vector3f kineticSwordExRingColor(float progress) {
		float t = MathHelper.clamp(progress, 0.0F, 1.0F);
		if (t <= 0.5F) {
			return kineticSwordExLerpColor(
					KINETIC_SWORD_EX_DUST_DARK_R,
					KINETIC_SWORD_EX_DUST_DARK_G,
					KINETIC_SWORD_EX_DUST_DARK_B,
					KINETIC_SWORD_EX_DUST_MID_R,
					KINETIC_SWORD_EX_DUST_MID_G,
					KINETIC_SWORD_EX_DUST_MID_B, t * 2.0F);
		}
		return kineticSwordExLerpColor(
				KINETIC_SWORD_EX_DUST_MID_R,
				KINETIC_SWORD_EX_DUST_MID_G,
				KINETIC_SWORD_EX_DUST_MID_B,
				KINETIC_SWORD_EX_DUST_LIGHT_R,
				KINETIC_SWORD_EX_DUST_LIGHT_G,
				KINETIC_SWORD_EX_DUST_LIGHT_B,
				(t - 0.5F) * 2.0F);
	}

	private static Vector3f kineticSwordExLerpColor(
			float fromR, float fromG, float fromB,
			float toR, float toG, float toB, float t) {
		return new Vector3f(
				MathHelper.lerp(t, fromR, toR),
				MathHelper.lerp(t, fromG, toG),
				MathHelper.lerp(t, fromB, toB));
	}

	private record AttackAxes(Vec3d right, Vec3d up, Vec3d forward) {
	}

	/** Better Combat-style fixed orientation: pitch and yaw own all three axes. */
	private static AttackAxes attackAxes(float pitch, float yaw) {
		Vec3d forward = Vec3d.fromPolar(pitch, yaw).normalize();
		Vec3d up = Vec3d.fromPolar(pitch + 90.0F, yaw).normalize();
		Vec3d right = forward.crossProduct(up).normalize();
		return new AttackAxes(right, up, forward);
	}

	private static Vec3d horizontalForward(float yawDegrees) {
		double yaw = Math.toRadians(yawDegrees);
		return new Vec3d(-Math.sin(yaw), 0.0D,
				Math.cos(yaw)).normalize();
	}

	private static int nextMeleeTap(int current) {
		return switch (current) {
			case 1, 7 -> 2;
			case 2 -> 3;
			case 3 -> 5;
			case 5 -> 3;
			default -> 1;
		};
	}

	private static boolean isMeleeLongPress(PState st, long now) {
		return st.meleeInputHeld && st.meleeInputPressedAt > 0L
				&& now - st.meleeInputPressedAt >= TkGun.MELEE_LONG_PRESS_TICKS;
	}

	private static java.lang.reflect.Method betterCombatDisableMethod;
	private static boolean betterCombatBridgeResolved;

	private static void syncBetterCombatAttackFlag(ServerPlayerEntity player, boolean disabled) {
		PState st = state(player);
		if (st.betterCombatAttackDisabled == disabled) {
			return;
		}
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("bettercombat")) {
			return;
		}
		if (!betterCombatBridgeResolved) {
			betterCombatBridgeResolved = true;
			try {
				Class<?> flags = Class.forName("net.bettercombat.api.CombatFlags");
				betterCombatDisableMethod = flags.getMethod("setAttacksDisabled",
						ServerPlayerEntity.class, boolean.class);
			} catch (Throwable throwable) {
				TkGun.LOGGER.warn("[mechaniciancombat] Better Combat attack bridge unavailable: {}",
						throwable.toString());
			}
		}
		try {
			if (betterCombatDisableMethod != null) {
				betterCombatDisableMethod.invoke(null, player, disabled);
				st.betterCombatAttackDisabled = disabled;
			}
		} catch (Throwable throwable) {
			TkGun.LOGGER.warn("[mechaniciancombat] Failed to update Better Combat attack flag: {}",
					throwable.toString());
		}
	}

	private static void beginMelee(ServerPlayerEntity player, PState st, long now,
			int step, boolean empowered) {
		if (player.getServer() == null) {
			return;
		}
		st.meleeCombo = Math.max(1, Math.min(7, step));
		st.shotIndex = st.meleeCombo;
		st.shotSeq++;
		st.meleeHitDone = false;
		st.meleeLungeHitLanded = false;
		st.meleeQueued = false;
		st.meleeAtk3MainEnded = false;
		st.meleeAtk3Lunge = false;
		boolean exReady = TkGun.isMeleeExReadyStep(st.meleeCombo);
		st.meleeAtk4Empowered = exReady && empowered;
		st.meleeHoldOver = false;
		st.meleePlayedSoundCues.clear();
		st.meleeHoldOverHits = 0;
		st.meleeHoldOverDirX = 0.0D;
		st.meleeHoldOverDirZ = 0.0D;
		st.meleeDashAttack = false;
		st.meleeDashStunHits.clear();
		st.kineticSwordAttack = false;
		st.kineticSwordReturn = false;
		st.kineticSwordQueued = false;
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		st.meleeReturning = false;
		st.meleeSpLoadPhase = false;
		st.veritasSpQueued = false;
		st.veritasSpShotsFired = 0;
		st.veritasSpRecoilActive = false;
		st.veritasMeleeLungeActive = false;
		st.veritasRollDashActive = false;
		st.veritasRollDashStillTicks = 0;
		st.meleeDashReturn = false;
		st.meleeReturnToRun = false;
		st.meleeDashResumeSprint = false;
		st.lastMeleeAt = now;
		st.deployed = false;
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		Vec3d velocity = player.getVelocity();
		player.setVelocity(0.0D, velocity.y, 0.0D);
		player.velocityModified = true;
		setState(player.getServer(), player, TkGun.State.MELEE,
				TkGun.meleeTicks(st.meleeCombo));
	}

	private static void beginMeleeHoldOver(ServerPlayerEntity player, PState st, long now) {
		if (player.getServer() == null) {
			return;
		}
		st.meleeCombo = 4;
		st.shotIndex = 4;
		st.shotSeq++;
		st.meleeHitDone = false;
		st.meleeQueued = false;
		st.meleeAtk3MainEnded = true;
		st.meleeAtk3Lunge = false;
		st.meleeAtk4Empowered = true;
		st.meleeHoldOver = true;
		st.meleePlayedSoundCues.clear();
		st.meleeHoldOverHits = 0;
		double yaw = Math.toRadians(player.getYaw());
		st.meleeTurnYaw = player.getYaw();
		st.meleeHoldOverDirX = -Math.sin(yaw);
		st.meleeHoldOverDirZ = Math.cos(yaw);
		st.meleeDashAttack = false;
		st.meleeDashStunHits.clear();
		st.meleeDashStunFromX = player.getX();
		st.meleeDashStunFromZ = player.getZ();
		st.kineticSwordAttack = false;
		st.kineticSwordReturn = false;
		st.kineticSwordQueued = false;
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		st.meleeReturning = false;
		st.meleeSpLoadPhase = false;
		st.veritasSpQueued = false;
		st.veritasSpShotsFired = 0;
		st.veritasSpRecoilActive = false;
		st.veritasMeleeLungeActive = false;
		st.meleeDashReturn = false;
		st.meleeReturnToRun = false;
		st.meleeDashResumeSprint = false;
		st.lastMeleeAt = now;
		st.deployed = false;
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		Vec3d velocity = player.getVelocity();
		player.setVelocity(0.0D, velocity.y, 0.0D);
		player.velocityModified = true;
		setState(player.getServer(), player, TkGun.State.MELEE,
				TkGun.MELEE_HOLD_OVER_TICKS);
	}

	private static void beginMeleeReturn(ServerPlayerEntity player, PState st, int step,
										 boolean dashReturn, boolean returnToRun) {
		if (player.getServer() == null) {
			return;
		}
		boolean holdOverReturn = st.meleeHoldOver;
		st.meleeReturning = true;
		st.meleeSpLoadPhase = true;
		st.veritasSpQueued = st.veritasSpJumpHeld;
		st.veritasSpShotsFired = 0;
		st.veritasSpRecoilActive = false;
		st.veritasMeleeLungeActive = false;
		st.meleeDashReturn = dashReturn;
		st.meleeReturnToRun = dashReturn && returnToRun;
		st.meleeHoldOver = false;
		st.meleeAtk3Lunge = false;
		st.meleeHoldOverHits = 0;
		st.meleeDashAttack = false;
		st.meleeDashStunHits.clear();
		st.meleePlayedSoundCues.clear();
		st.kineticSwordAttack = false;
		st.kineticSwordReturn = false;
		st.kineticSwordQueued = false;
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		st.meleeHitDone = true;
		st.meleeQueued = false;
		st.shotIndex = dashReturn ? TkGun.MELEE_DASH_RETURN_SHOT_INDEX
				: Math.max(1, Math.min(7, step));
		st.shotSeq++;
		int returnTicks = dashReturn ? TkGun.MELEE_DASH_RETURN_TICKS
				: (holdOverReturn ? TkGun.MELEE_HOLDOVER_RETURN_TICKS
						: TkGun.meleeReturnTicks(step));
		setState(player.getServer(), player, TkGun.State.MELEE, returnTicks);
		String animName = TkGun.meleeReturnAnimation(st.shotIndex);
		playMeleeAnimationSounds(player, st, animName, 0.0D);
		TkGun.LOGGER.info("[mechaniciancombat] melee recovery -> {} ({} ticks) player={}",
				animName, returnTicks, player.getName().getString());
	}

	private static void beginMeleeSpLoadToIdle(ServerPlayerEntity player, PState st) {
		if (player.getServer() == null) {
			return;
		}
		st.meleeReturning = true;
		st.meleeSpLoadPhase = false;
		st.meleeDashReturn = false;
		st.meleeReturnToRun = false;
		st.meleeHitDone = true;
		st.meleeQueued = false;
		st.veritasSpQueued = false;
		st.meleePlayedSoundCues.clear();
		st.shotIndex = TkGun.MELEE_SP_LOAD_TO_IDLE_SHOT_INDEX;
		st.shotSeq++;
		setState(player.getServer(), player, TkGun.State.MELEE,
				TkGun.MELEE_SP_LOAD_TO_IDLE_TICKS);
		TkGun.LOGGER.info("[mechaniciancombat] SP-Load -> SP-Load_to_idle ({} ticks) player={}",
				TkGun.MELEE_SP_LOAD_TO_IDLE_TICKS, player.getName().getString());
	}

	private static void beginVeritasRollSpLoad(ServerPlayerEntity player, PState st, long now) {
		if (player.getServer() == null) {
			return;
		}
		st.meleeCombo = 0;
		st.meleeReturning = true;
		st.meleeSpLoadPhase = true;
		st.veritasSpQueued = st.veritasSpJumpHeld;
		st.veritasSpShotsFired = 0;
		st.veritasSpRecoilActive = false;
		st.veritasRollDashActive = false;
		st.veritasRollDashStillTicks = 0;
		st.meleeDashReturn = false;
		st.meleeReturnToRun = false;
		st.meleeHoldOver = false;
		st.meleeAtk3Lunge = false;
		st.meleeHoldOverHits = 0;
		st.meleeDashAttack = false;
		st.meleeDashStunHits.clear();
		st.meleePlayedSoundCues.clear();
		st.kineticSwordAttack = false;
		st.kineticSwordReturn = false;
		st.kineticSwordQueued = false;
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		st.meleeHitDone = true;
		st.meleeQueued = false;
		st.shotIndex = TkGun.MELEE_ROLL_SP_LOAD_SHOT_INDEX;
		st.shotSeq++;
		st.lastMeleeAt = now;
		int ticks = TkGun.meleeReturnTicks(TkGun.MELEE_ROLL_SP_LOAD_SHOT_INDEX);
		setState(player.getServer(), player, TkGun.State.MELEE, ticks);
		playMeleeAnimationSounds(player, st, "roll_SP-Load", 0.0D);
		TkGun.LOGGER.info("[mechaniciancombat] Veritas roll acceleration stop -> roll_SP-Load ({} ticks) player={}",
				ticks, player.getName().getString());
	}

	private static void tickHeavySprintBrake(ServerPlayerEntity player,
			PState st, long now) {
		boolean heavyCannon = TkGun.isHeavyGunActive(player);
		boolean rollSpLoad = st.state == TkGun.State.MELEE
				&& st.meleeReturning
				&& st.shotIndex == TkGun.MELEE_ROLL_SP_LOAD_SHOT_INDEX;
		boolean locomotionState = st.state == TkGun.State.IDLE
				|| st.state == TkGun.State.RUN
				|| rollSpLoad;
		boolean eligible = heavyCannon && locomotionState
				&& player.isOnGround() && !st.deployed
				&& !player.getAbilities().flying && !player.isSpectator()
				&& !player.hasVehicle() && !player.isTouchingWater()
				&& !player.isSwimming() && !player.isFallFlying();
		if (!eligible) {
			st.heavySprintLastActive = false;
			st.heavySprintLastSpeed = 0.0D;
			st.heavySprintBrakeUntil = 0L;
			st.heavySprintBrakeElapsed = 0;
			return;
		}
		double dx = player.getX() - st.lastX;
		double dz = player.getZ() - st.lastZ;
		double stepSpeed = Math.hypot(dx, dz);
		if (stepSpeed > 2.0D) {
			stepSpeed = 0.0D;
		}
		boolean dashingNow = now < st.dashUntil;
		boolean movingInput = st.kineticSwordMoveInput || wantsMove(player);
		if (dashingNow && movingInput) {
			if (stepSpeed >= TkGun.HEAVY_SPRINT_INERTIA_MIN_TRIGGER_SPEED) {
				st.heavySprintLastDirX = dx / stepSpeed;
				st.heavySprintLastDirZ = dz / stepSpeed;
				st.heavySprintLastSpeed = stepSpeed;
				st.heavySprintLastActive = true;
			} else if (stepSpeed < 0.05D) {
				st.heavySprintLastSpeed = stepSpeed;
			}
			// Resumed moving during active dash: cancel any residual brake timer.
			st.heavySprintBrakeUntil = 0L;
			st.heavySprintBrakeElapsed = 0;
			return;
		}
		if (st.heavySprintLastActive
				&& st.heavySprintLastSpeed
						>= TkGun.HEAVY_SPRINT_INERTIA_MIN_TRIGGER_SPEED
				&& (!movingInput || !dashingNow)) {
			st.heavySprintBrakeUntil = now + TkGun.HEAVY_SPRINT_INERTIA_MAX_TICKS;
			st.heavySprintBrakeElapsed = 0;
			st.heavySprintBrakeDirX = st.heavySprintLastDirX;
			st.heavySprintBrakeDirZ = st.heavySprintLastDirZ;
		}
		st.heavySprintLastActive = false;
		st.heavySprintLastSpeed = 0.0D;
		if (now < st.heavySprintBrakeUntil) {
			if (stepSpeed < TkGun.HEAVY_SPRINT_INERTIA_MIN_SPEED
					&& st.heavySprintBrakeElapsed >= 2) {
				st.heavySprintBrakeUntil = 0L;
				st.heavySprintBrakeElapsed = 0;
				return;
			}
			if (st.heavySprintBrakeElapsed % 2 == 0
					&& stepSpeed >= TkGun.HEAVY_SPRINT_INERTIA_DUST_MIN_SPEED) {
				spawnRemoteHeavySprintFrictionDust(player, st.heavySprintBrakeDirX,
						st.heavySprintBrakeDirZ, stepSpeed,
						st.heavySprintBrakeElapsed);
			}
			st.heavySprintBrakeElapsed++;
		}
	}

	private static void spawnRemoteHeavySprintFrictionDust(
			ServerPlayerEntity player, double dirX, double dirZ,
			double speed, int elapsed) {
		ServerWorld world = player.getServerWorld();
		double sideSign = ((elapsed / 2) % 2 == 0) ? -1.0D : 1.0D;
		double sideX = -dirZ;
		double sideZ = dirX;
		double baseX = player.getX() + sideX * (sideSign * 0.17D) - dirX * 0.12D;
		double baseZ = player.getZ() + sideZ * (sideSign * 0.17D) - dirZ * 0.12D;
		net.minecraft.block.BlockState ground = null;
		if (speed >= 0.09D) {
			net.minecraft.util.math.BlockPos stepPos = player.getSteppingPos();
			ground = world.getBlockState(stepPos);
			if (ground.isAir()) {
				ground = world.getBlockState(stepPos.down());
			}
			if (ground.isAir()) {
				ground = null;
			}
		}
		for (ServerPlayerEntity viewer : world.getPlayers()) {
			if (viewer == player || viewer.squaredDistanceTo(player) > 4096.0D) {
				continue;
			}
			world.spawnParticles(viewer, ParticleTypes.CLOUD, false,
					baseX, player.getY() + 0.14D, baseZ,
					1, 0.04D, 0.03D, 0.04D, 0.015D);
			if (speed >= 0.11D) {
				world.spawnParticles(viewer, ParticleTypes.SMOKE, false,
						player.getX() - sideX * (sideSign * 0.14D) - dirX * 0.08D,
						player.getY() + 0.24D,
						player.getZ() - sideZ * (sideSign * 0.14D) - dirZ * 0.08D,
						1, 0.04D, 0.04D, 0.04D, 0.01D);
			}
			if (ground != null) {
				world.spawnParticles(viewer,
						new net.minecraft.particle.BlockStateParticleEffect(
								ParticleTypes.BLOCK, ground),
						false, baseX, player.getY() + 0.06D, baseZ,
						1, 0.05D, 0.02D, 0.05D, 0.03D);
			}
		}
	}

	private static void tickVeritasRollDashBoost(ServerPlayerEntity player, PState st, long now) {
		if (!st.veritasRollDashActive) {
			return;
		}
		if (!isVeritasMainHand(player) || st.deployed || player.isUsingItem()
				|| player.isSpectator() || player.hasVehicle()
				|| player.getAbilities().flying || player.isFallFlying()) {
			st.veritasRollDashActive = false;
			st.veritasRollDashStillTicks = 0;
			return;
		}
		if (st.state == TkGun.State.ROLL || st.state == TkGun.State.ROLL_TO_RUN) {
			st.veritasRollDashStillTicks = 0;
			return;
		}
		if (st.state != TkGun.State.IDLE && st.state != TkGun.State.RUN
				&& st.state != TkGun.State.ROLL_TO_IDLE) {
			st.veritasRollDashActive = false;
			st.veritasRollDashStillTicks = 0;
			return;
		}
		if (now >= st.dashUntil) {
			st.veritasRollDashActive = false;
			st.veritasRollDashStillTicks = 0;
			st.dashUntil = 0L;
			st.lastDodgeKind = 0;
			GunStateMachine.tickDash(player, st, now);
			beginVeritasRollSpLoad(player, st, now);
			return;
		}
		double movedHoriz = Math.hypot(player.getX() - st.lastX,
				player.getZ() - st.lastZ);
		boolean brakingSkid = now < st.heavySprintBrakeUntil
				&& !st.kineticSwordMoveInput;
		boolean moving = st.kineticSwordMoveInput
				|| wantsMove(player)
				|| (!brakingSkid && movedHoriz > 0.03D);
		if (moving) {
			st.veritasRollDashStillTicks = 0;
			return;
		}
		st.veritasRollDashStillTicks++;
		if (st.veritasRollDashStillTicks >= TkGun.VERITAS_ROLL_DASH_STOP_TICKS) {
			st.veritasRollDashActive = false;
			st.veritasRollDashStillTicks = 0;
			st.dashUntil = 0L;
			st.lastDodgeKind = 0;
			GunStateMachine.tickDash(player, st, now);
			beginVeritasRollSpLoad(player, st, now);
		}
	}

	private static void beginVeritasSpShot(ServerPlayerEntity player, PState st,
			long now, int step) {
		if (player.getServer() == null) {
			return;
		}
		st.meleeCombo = step;
		st.shotIndex = step;
		st.shotSeq++;
		st.meleeHitDone = TkGun.meleeHitTick(step) < 0;
		st.meleeQueued = false;
		st.veritasSpQueued = false;
		st.meleeAtk3MainEnded = false;
		st.meleeAtk3Lunge = false;
		st.meleeAtk4Empowered = false;
		st.meleeHoldOver = false;
		st.meleeHoldOverHits = 0;
		st.meleePlayedSoundCues.clear();
		st.meleeDashAttack = false;
		st.meleeDashStunHits.clear();
		st.kineticSwordAttack = false;
		st.kineticSwordReturn = false;
		st.kineticSwordQueued = false;
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		st.meleeReturning = false;
		st.meleeSpLoadPhase = false;
		st.meleeDashReturn = false;
		st.meleeReturnToRun = false;
		st.meleeDashResumeSprint = false;
		st.lastMeleeAt = now;
		st.deployed = false;
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		if (step == TkGun.MELEE_STEP_ATK_SP_WINDUP) {
			st.veritasSpRecoilActive = false;
			Vec3d velocity = player.getVelocity();
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
		}
		int ticks = TkGun.meleeTicks(step);
		setState(player.getServer(), player, TkGun.State.MELEE, ticks);
		String anim = TkGun.meleeAnimation(step);
		playMeleeAnimationSounds(player, st, anim, 0.0D);
		TkGun.LOGGER.info("[mechaniciancombat] Veritas SP -> {} ({} ticks, shotCount={}/{}) player={}",
				anim, ticks, st.veritasSpShotsFired, TkGun.VERITAS_SP_MAX_SHOTS,
				player.getName().getString());
	}

	private static void startVeritasSpRecoil(ServerPlayerEntity player,
			PState st, long now, Vec3d backward) {
		Vec3d flat = new Vec3d(backward.x, 0.0D, backward.z);
		if (flat.lengthSquared() < 1.0E-6D) {
			return;
		}
		flat = flat.normalize();
		st.veritasSpRecoilActive = true;
		st.veritasSpRecoilStartedAt = now;
		st.veritasSpRecoilFromX = player.getX();
		st.veritasSpRecoilFromZ = player.getZ();
		st.veritasSpRecoilDirX = flat.x;
		st.veritasSpRecoilDirZ = flat.z;
		int ticks = TkGun.VERITAS_SP_RECOIL_TICKS;
		double initialSpeed = TkGun.VERITAS_SP_RECOIL_DISTANCE
				* ticks / (ticks * (ticks + 1) * 0.5D);
		Vec3d velocity = player.getVelocity();
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.setVelocity(flat.x * initialSpeed, velocity.y,
				flat.z * initialSpeed);
		player.velocityModified = true;
	}

	private static void tickVeritasSpMotion(ServerPlayerEntity player,
			PState st, long now) {
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		if (st.veritasSpRecoilActive) {
			long elapsed = now - st.veritasSpRecoilStartedAt;
			int ticks = TkGun.VERITAS_SP_RECOIL_TICKS;
			if (elapsed <= 0L) {
				return;
			}
			if (elapsed < ticks) {
				double dx = player.getX() - st.veritasSpRecoilFromX;
				double dz = player.getZ() - st.veritasSpRecoilFromZ;
				double travelled = dx * st.veritasSpRecoilDirX
						+ dz * st.veritasSpRecoilDirZ;
				double left = Math.max(0.0D,
						TkGun.VERITAS_SP_RECOIL_DISTANCE - travelled);
				double planned = TkGun.VERITAS_SP_RECOIL_DISTANCE
						* (ticks - elapsed) / (ticks * (ticks + 1) * 0.5D);
				double speed = Math.min(left, planned);
				Vec3d velocity = player.getVelocity();
				player.setVelocity(st.veritasSpRecoilDirX * speed, velocity.y,
						st.veritasSpRecoilDirZ * speed);
				player.velocityModified = true;
				return;
			}
			st.veritasSpRecoilActive = false;
			Vec3d velocity = player.getVelocity();
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
			return;
		}
		if (now < st.dashUntil
				|| player.getVelocity().horizontalLength()
						> GunStateMachine.ROLL_DETECT_SPEED) {
			return;
		}
		Vec3d velocity = player.getVelocity();
		if (Math.abs(velocity.x) > 1.0E-5D || Math.abs(velocity.z) > 1.0E-5D) {
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
		}
	}

	private static Vec3d resolveVeritasSpProjectileOrigin(
			ServerWorld world, ServerPlayerEntity player,
			Vec3d shoulderPos, Vec3d muzzlePos) {
		Vec3d delta = muzzlePos.subtract(shoulderPos);
		double fullLen = delta.length();
		if (fullLen < 1.0E-4D) {
			return muzzlePos;
		}
		Vec3d dir = delta.multiply(1.0D / fullLen);
		double bestDist = fullLen;
		net.minecraft.util.hit.BlockHitResult blockHit = world.raycast(
				new RaycastContext(shoulderPos, muzzlePos,
						RaycastContext.ShapeType.COLLIDER,
						RaycastContext.FluidHandling.NONE, player));
		if (blockHit.getType() != net.minecraft.util.hit.HitResult.Type.MISS) {
			bestDist = Math.min(bestDist, Math.max(0.45D,
					shoulderPos.distanceTo(blockHit.getPos()) - 0.15D));
		}
		Vec3d clampedEnd = shoulderPos.add(dir.multiply(bestDist));
		net.minecraft.util.math.Box barrelBox =
				new net.minecraft.util.math.Box(shoulderPos, clampedEnd)
						.expand(0.6D);
		for (Entity candidate : world.getOtherEntities(player, barrelBox,
				e -> e.isAlive() && e.canHit() && !e.isSpectator()
						&& CombatTargeting.isTargetable(e))) {
			java.util.Optional<Vec3d> hit = candidate.getBoundingBox()
					.expand(0.2D).raycast(shoulderPos, clampedEnd);
			if (hit.isPresent()) {
				bestDist = Math.min(bestDist, Math.max(0.45D,
						shoulderPos.distanceTo(hit.get()) - 0.25D));
			}
		}
		return shoulderPos.add(dir.multiply(bestDist));
	}

	private static boolean hasVeritasSpAmmo(ServerPlayerEntity player, PState st) {
		ensureMagazineLoaded(player, st);
		int hipCapacity = TkGun.magazineCapacity(player, false);
		int remaining = Math.max(0, hipCapacity - st.mag);
		if (remaining > 0 && st.magAmmo != null && !st.magAmmo.isEmpty()) {
			return true;
		}
		String selectedId = com.tk.gun.item.GunAmmoData.selectedAmmoId(player);
		if (selectedId == null || selectedId.isEmpty()) {
			return false;
		}
		return player.isCreative()
				|| com.tk.gun.item.GunAmmoData.countAmmo(player, selectedId) > 0;
	}

	private static boolean hasVeritasSpAmmoAfterCurrentShot(
			ServerPlayerEntity player, PState st) {
		ensureMagazineLoaded(player, st);
		int hipCapacity = TkGun.magazineCapacity(player, false);
		int remaining = Math.max(0, hipCapacity - st.mag);
		if (remaining > 2 && st.magAmmo != null && !st.magAmmo.isEmpty()) {
			return true;
		}
		String selectedId = com.tk.gun.item.GunAmmoData.selectedAmmoId(player);
		if (selectedId == null || selectedId.isEmpty()) {
			return false;
		}
		if (player.isCreative()) {
			return true;
		}
		int invCount = com.tk.gun.item.GunAmmoData.countAmmo(player, selectedId);
		if (remaining > 0) {
			return invCount > 0;
		}
		return invCount > 2;
	}

	private static void performVeritasSpBlast(ServerPlayerEntity player, PState st) {
		ensureMagazineLoaded(player, st);
		int hipCapacity = TkGun.magazineCapacity(player, false);
		int remaining = Math.max(0, hipCapacity - st.mag);
		String ammoId;
		int shotsFired;
		if (remaining <= 0 || st.magAmmo == null || st.magAmmo.isEmpty()) {
			String selectedId = com.tk.gun.item.GunAmmoData.selectedAmmoId(player);
			ItemStack selectedStack =
					com.tk.gun.item.GunAmmoData.selectedAmmo(player).copyWithCount(1);
			if (selectedId == null || selectedId.isEmpty()) {
				return;
			}
			int available = player.isCreative()
					? hipCapacity
					: com.tk.gun.item.GunAmmoData.countAmmo(player, selectedId);
			if (available <= 0) {
				return;
			}
			int fillCount = Math.min(hipCapacity, available);
			if (!player.isCreative()
					&& !com.tk.gun.item.GunAmmoData.consumeExpected(
							player, selectedId, fillCount)) {
				return;
			}
			st.magAmmo = selectedId;
			st.magAmmoStack = selectedStack;
			st.magExplosive =
					com.tk.gun.item.GunAmmoData.selectedIsExplosive(player);
			st.lastSavedAmmo = selectedId;
			ammoId = selectedId;
			shotsFired = Math.min(2, fillCount);
			int afterFill = Math.max(0, fillCount - shotsFired);
			st.mag = Math.max(0, Math.min(hipCapacity, hipCapacity - afterFill));
			persistHipMagazine(player, st, true);
		} else {
			ammoId = st.magAmmo;
			shotsFired = Math.min(2, remaining);
			st.mag = Math.min(hipCapacity, st.mag + shotsFired);
			persistHipMagazine(player, st, true);
		}
		st.veritasSpShotsFired++;
		rebroadcast(player);

		ServerWorld world = player.getServerWorld();
		long now = world.getTime();
		double yawRad = Math.toRadians(player.getYaw());
		Vec3d forward = new Vec3d(-Math.sin(yawRad), 0.0D, Math.cos(yawRad));
		Vec3d right = new Vec3d(-Math.cos(yawRad), 0.0D, -Math.sin(yawRad));
		Vec3d shoulderPos = player.getPos()
				.add(right.multiply(TkGun.VERITAS_SP_MUZZLE_RIGHT))
				.add(0.0D, TkGun.VERITAS_SP_MUZZLE_UP, 0.0D);
		Vec3d muzzlePos = shoulderPos
				.add(forward.multiply(TkGun.VERITAS_SP_MUZZLE_FORWARD));

		playShotSound(player, 0, ammoId, muzzlePos);
		world.spawnParticles(TkGunParticles.MUZZLE_GLOW,
				muzzlePos.x, muzzlePos.y, muzzlePos.z,
				1, 0.0D, 0.0D, 0.0D, 0.0D);
		MeleeImpactService.sendCameraShake(player,
				MeleeImpactService.ATK_3_TICKS, true);
		startVeritasSpRecoil(player, st, now, forward.multiply(-1.0D));

		ProjectileShotProfile baseProfile = ProjectileShotProfile.create(
				ammoId, rangedDamage(player), 1.0F);
		float shotScale = shotsFired >= 2 ? 1.0F : 0.5F;
		ItemStack ammoStack = st.magAmmoStack != null && !st.magAmmoStack.isEmpty()
				? st.magAmmoStack.copyWithCount(1)
				: com.tk.gun.item.GunAmmoData.stackForId(ammoId);

		if (baseProfile.is(ProjectileShotProfile.Kind.GRAPESHOT)
				|| baseProfile.is(ProjectileShotProfile.Kind.MOLTEN_TRIDENT)
				|| baseProfile.is(ProjectileShotProfile.Kind.ROSE_QUARTZ)) {
			Vec3d projOrigin = resolveVeritasSpProjectileOrigin(
					world, player, shoulderPos, muzzlePos);
			Vec3d aimDir = player.getRotationVec(1.0F).normalize();
			Vec3d reference = Math.abs(aimDir.y) > 0.98D
					? new Vec3d(1.0D, 0.0D, 0.0D)
					: new Vec3d(0.0D, 1.0D, 0.0D);
			Vec3d aimRight = aimDir.crossProduct(reference).normalize();
			Vec3d aimUp = aimRight.crossProduct(aimDir).normalize();

			if (baseProfile.is(ProjectileShotProfile.Kind.GRAPESHOT)) {
				float plasmaMult = TkGun.VERITAS_SP_PLASMA_DAMAGE_MULTIPLIER
						* shotScale;
				ProjectileShotProfile plasmaProfile = baseProfile.withDamage(
						baseProfile.damage() * plasmaMult);
				spawnGrapeshot(world, player, projOrigin, aimDir, plasmaProfile,
						TkGun.GRAPESHOT_RANGE, true);
				TkGun.LOGGER.info("[mechaniciancombat] Veritas SP plasma wave: shot={}/{} consumed={} dmg={} origin=({}, {}, {}) player={}",
						st.veritasSpShotsFired, TkGun.VERITAS_SP_MAX_SHOTS,
						shotsFired, round3(plasmaProfile.damage()),
						round3(projOrigin.x), round3(projOrigin.y),
						round3(projOrigin.z), player.getName().getString());
				return;
			}
			if (baseProfile.is(ProjectileShotProfile.Kind.MOLTEN_TRIDENT)) {
				Vec3d sparkPos = muzzlePos.add(aimDir.multiply(0.45D));
				world.spawnParticles(TkGunParticles.SKILL_SPARK,
						sparkPos.x, sparkPos.y, sparkPos.z,
						1, 0.0D, 0.0D, 0.0D, 0.0D);
				float boltMult = TkGun.VERITAS_SP_BOLT_DAMAGE_MULTIPLIER
						* shotScale;
				double[] yawDegs = {-9.0D, -3.0D, 3.0D, 9.0D};
				double[] pitchDegs = {-1.2D, 1.2D, -1.2D, 1.2D};
				for (int i = 0; i < TkGun.VERITAS_SP_BOLT_SCATTER_COUNT; i++) {
					double tanYaw = Math.tan(Math.toRadians(yawDegs[i]));
					double tanPitch = Math.tan(Math.toRadians(pitchDegs[i]));
					Vec3d spreadDir = aimDir
							.add(aimRight.multiply(tanYaw))
							.add(aimUp.multiply(tanPitch))
							.normalize();
					spawnMoltenTrident(world, player, projOrigin, spreadDir,
							ammoStack, false, boltMult, true);
				}
				TkGun.LOGGER.info("[mechaniciancombat] Veritas SP molten bolt scatter: shot={}/{} consumed={} count={} mult={}x origin=({}, {}, {}) player={}",
						st.veritasSpShotsFired, TkGun.VERITAS_SP_MAX_SHOTS,
						shotsFired, TkGun.VERITAS_SP_BOLT_SCATTER_COUNT,
						round3(boltMult), round3(projOrigin.x),
						round3(projOrigin.y), round3(projOrigin.z),
						player.getName().getString());
				return;
			}
			float roseMult = TkGun.VERITAS_SP_ROSE_QUARTZ_DAMAGE_MULTIPLIER
					* shotScale;
			ProjectileShotProfile roseProfile = baseProfile.withDamage(
					baseProfile.damage() * roseMult);
			double tanH = Math.tan(Math.toRadians(11.0D));
			double tanV = Math.tan(Math.toRadians(6.0D));
			int count = TkGun.VERITAS_SP_ROSE_QUARTZ_SCATTER_COUNT;
			for (int i = 0; i < count; i++) {
				double angle = Math.toRadians(30.0D + i * (360.0D / count));
				Vec3d spreadDir = aimDir
						.add(aimRight.multiply(Math.cos(angle) * tanH))
						.add(aimUp.multiply(Math.sin(angle) * tanV))
						.normalize();
				spawnRoseQuartz(world, player, projOrigin, spreadDir,
						roseProfile, true);
			}
			TkGun.LOGGER.info("[mechaniciancombat] Veritas SP rose quartz scatter: shot={}/{} consumed={} count={} dmg={} origin=({}, {}, {}) player={}",
					st.veritasSpShotsFired, TkGun.VERITAS_SP_MAX_SHOTS,
					shotsFired, count, round3(roseProfile.damage()),
					round3(projOrigin.x), round3(projOrigin.y),
					round3(projOrigin.z), player.getName().getString());
			return;
		}

		float mult = 4.0F * shotScale;
		float blastDamage = baseProfile.damage() * mult;

		switch (baseProfile.kind()) {
			case EXPLOSIVE -> {
				broadcastProjectileImpactFx(world, player, muzzlePos,
						com.tk.gun.net.ProjectileImpactFxPayload.Kind
								.EXPLOSIVE_BOLT_IMPACT);
				world.spawnParticles(ParticleTypes.FLAME,
						muzzlePos.x, muzzlePos.y, muzzlePos.z,
						16, 0.25D, 0.25D, 0.25D, 0.08D);
				world.spawnParticles(ParticleTypes.SMALL_FLAME,
						muzzlePos.x, muzzlePos.y, muzzlePos.z,
						12, 0.25D, 0.25D, 0.25D, 0.06D);
				world.spawnParticles(ParticleTypes.CRIT,
						muzzlePos.x, muzzlePos.y, muzzlePos.z,
						16, 0.25D, 0.25D, 0.25D, 0.25D);
				world.spawnParticles(ParticleTypes.SMOKE,
						muzzlePos.x, muzzlePos.y, muzzlePos.z,
						10, 0.22D, 0.22D, 0.22D, 0.05D);
				world.playSound(null, BlockPos.ofFloored(muzzlePos),
						SoundEvent.of(TkGun.SND_EXPLOSION1),
						SoundCategory.PLAYERS, 1.0F, 1.0F);
			}
			case CUTTING -> {
				broadcastProjectileImpactFx(world, player, muzzlePos,
						com.tk.gun.net.ProjectileImpactFxPayload.Kind
								.CUTTING_EXPLO);
				world.playSound(null, BlockPos.ofFloored(muzzlePos),
						SoundEvent.of(TkGun.SND_CUTTING1),
						SoundCategory.PLAYERS, 1.0F, 1.0F);
			}
			case SCULK -> {
				broadcastProjectileImpactFx(world, player, muzzlePos,
						com.tk.gun.net.ProjectileImpactFxPayload.Kind
								.SONIC_BOOM);
				world.playSound(null, BlockPos.ofFloored(muzzlePos),
						SoundEvent.of(TkGun.SND_SONIC_BOOM),
						SoundCategory.PLAYERS, 1.0F, 1.0F);
			}
			default -> {
				broadcastProjectileImpactFx(world, player, muzzlePos,
						com.tk.gun.net.ProjectileImpactFxPayload.Kind
								.ENERGY_XPLO);
				world.spawnParticles(ParticleTypes.FLAME,
						muzzlePos.x, muzzlePos.y, muzzlePos.z,
						14, 0.2D, 0.2D, 0.2D, 0.08D);
				world.spawnParticles(ParticleTypes.CRIT,
						muzzlePos.x, muzzlePos.y, muzzlePos.z,
						14, 0.2D, 0.2D, 0.2D, 0.22D);
				world.playSound(null, BlockPos.ofFloored(muzzlePos),
						SoundEvent.of(TkGun.SND_EXPLOSION1),
						SoundCategory.PLAYERS, 1.0F, 1.0F);
			}
		}

		double radius = TkGun.VERITAS_SP_BLAST_RADIUS;
		net.minecraft.util.math.Box search = new net.minecraft.util.math.Box(
				muzzlePos.add(-radius, -radius, -radius),
				muzzlePos.add(radius, radius, radius));
		net.minecraft.entity.damage.DamageSource dmgSource =
				baseProfile.is(ProjectileShotProfile.Kind.SCULK)
						? sonicDamageSource(player)
						: gunDamageSource(player);
		List<Entity> hitTargets = new ArrayList<>();
		for (Entity entity : world.getOtherEntities(player, search,
				candidate -> candidate.isAlive() && candidate.canHit()
						&& !candidate.isSpectator()
						&& CombatTargeting.isTargetable(candidate))) {
			if (!sphereOverlapsBox(muzzlePos, radius, entity.getBoundingBox())) {
				continue;
			}
			if (entity instanceof LivingEntity living) {
				living.timeUntilRegen = 0;
			}
			if (entity.damage(dmgSource, blastDamage)) {
				hitTargets.add(entity);
			}
		}
		if (!hitTargets.isEmpty()) {
			MeleeImpactService.apply(player, hitTargets, forward,
					MeleeImpactService.ATK_3_TICKS, true, false);
			sendHitConfirmation(player, true,
					SoundEvents.ITEM_TRIDENT_HIT.getId(), 1.0F, 2.0F);
		}
		TkGun.LOGGER.info("[mechaniciancombat] Veritas SP muzzle blast: shot={}/{} ammo={} consumed={} dmg={} targets={} pos=({}, {}, {}) player={}",
				st.veritasSpShotsFired, TkGun.VERITAS_SP_MAX_SHOTS,
				ammoId, shotsFired, round3(blastDamage), hitTargets.size(),
				round3(muzzlePos.x), round3(muzzlePos.y), round3(muzzlePos.z),
				player.getName().getString());
	}

	private static void beginDashMelee(ServerPlayerEntity player, PState st, long now) {
		if (player.getServer() == null) {
			return;
		}
		st.meleeDashAimYaw = player.getYaw();
		double yaw = Math.toRadians(st.meleeDashAimYaw);
		st.meleeCombo = 2;
		st.shotIndex = 2;
		st.shotSeq++;
		st.meleeHitDone = false;
		st.meleeQueued = false;
		st.meleeAtk3MainEnded = false;
		st.meleeAtk3Lunge = false;
		st.meleeAtk4Empowered = false;
		st.meleePlayedSoundCues.clear();
		st.meleeDashAttack = true;
		st.kineticSwordAttack = false;
		st.kineticSwordReturn = false;
		st.kineticSwordQueued = false;
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		st.meleeDashStunSpeed = 0.0D;
		st.meleeDashStunHits.clear();
		st.meleeReturning = false;
		st.meleeSpLoadPhase = false;
		st.veritasSpShotsFired = 0;
		st.veritasSpRecoilActive = false;
		st.veritasRollDashQueued = false;
		st.veritasRollDashActive = false;
		st.veritasRollDashStillTicks = 0;
		st.veritasDashDodgeQueued = false;
		st.lastDodgeKind = 0;
		st.lastDodgeAt = 0L;
		st.dodgeLockUntil = 0L;
		st.dodgeBlockUntil = 0L;
		st.fallbackRollReadyAt = 0L;
		st.meleeDashResumeSprint = player.isSprinting();
		st.meleeDashDirX = -Math.sin(yaw);
		st.meleeDashDirZ = Math.cos(yaw);
		st.meleeDashFromX = player.getX();
		st.meleeDashFromZ = player.getZ();
		st.meleeDashStunFromX = player.getX();
		st.meleeDashStunFromZ = player.getZ();
		st.dashUntil = 0L;
		st.speedBoostUntil = 0L;
		st.dashSyncActive = false;
		st.lastMeleeAt = now;
		st.deployed = false;
		GunStateMachine.clearDash(player);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		setState(player.getServer(), player, TkGun.State.MELEE,
				TkGun.MELEE_DASH_TOTAL_TICKS);
		playMeleeAnimationSounds(player, st, "ATK_run", 0.0D);
		double initialSpeed = 2.0D * TkGun.MELEE_DASH_DISTANCE
				/ TkGun.MELEE_DASH_MOVE_TICKS;
		Vec3d velocity = player.getVelocity();
		player.setVelocity(st.meleeDashDirX * initialSpeed, velocity.y,
				st.meleeDashDirZ * initialSpeed);
		player.velocityModified = true;
		TkGun.LOGGER.info("[mechaniciancombat] dash attack triggered: acceleration cleared, "
						+ "{} tick slide + {} tick stop, swept hit ticks {}..{} player={}",
				TkGun.MELEE_DASH_MOVE_TICKS, TkGun.MELEE_DASH_STUN_TICKS,
				TkGun.MELEE_DASH_HIT_START_TICK, TkGun.MELEE_DASH_HIT_END_TICK,
				player.getName().getString());
	}

	private static void beginVeritasChargeAtk3(ServerPlayerEntity player, PState st, long now) {
		beginMelee(player, st, now, 3, false);
		st.meleeAtk3Lunge = true;
		st.meleeDashAimYaw = player.getYaw();
		st.meleeTurnYaw = st.meleeDashAimYaw;
		double yaw = Math.toRadians(st.meleeDashAimYaw);
		st.meleeDashDirX = -Math.sin(yaw);
		st.meleeDashDirZ = Math.cos(yaw);
		st.meleeDashFromX = player.getX();
		st.meleeDashFromZ = player.getZ();
		st.meleeDashStunFromX = player.getX();
		st.meleeDashStunFromZ = player.getZ();
		st.meleeDashStunHits.clear();
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		playMeleeAnimationSounds(player, st, "ATK_3", 0.0D);
		double initialSpeed = 2.0D * TkGun.MELEE_ATK3_LUNGE_DISTANCE
				/ TkGun.MELEE_ATK3_LUNGE_MOVE_TICKS;
		Vec3d velocity = player.getVelocity();
		player.setVelocity(st.meleeDashDirX * initialSpeed, velocity.y,
				st.meleeDashDirZ * initialSpeed);
		player.velocityModified = true;
		TkGun.LOGGER.info("[mechaniciancombat] Veritas EX sub-0.5s release -> 4-block swept ATK_3 lunge player={}",
				player.getName().getString());
	}

	private static void startVeritasMeleeLunge(ServerPlayerEntity player,
			PState st, long now, int step) {
		int hitTick = TkGun.meleeHitTick(step);
		int lungeTicks = Math.max(1, TkGun.meleeTicks(step) - Math.max(0, hitTick));
		Vec3d forward = horizontalForward(player.getYaw());
		st.veritasMeleeLungeActive = true;
		st.veritasMeleeLungeStartedAt = now;
		st.veritasMeleeLungeTicks = lungeTicks;
		st.veritasMeleeLungeFromX = player.getX();
		st.veritasMeleeLungeFromZ = player.getZ();
		st.veritasMeleeLungeDirX = forward.x;
		st.veritasMeleeLungeDirZ = forward.z;
		double initialSpeed = TkGun.VERITAS_MELEE_LUNGE_DISTANCE
				* lungeTicks / (lungeTicks * (lungeTicks + 1) * 0.5D);
		double surfaceGap = nearestMeleeForwardSurfaceGap(
				player, forward.x, forward.z);
		initialSpeed = clampMeleeLungeSpeed(
				initialSpeed, surfaceGap, 1.0D, st.meleeLungeHitLanded);
		Vec3d velocity = player.getVelocity();
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.setVelocity(forward.x * initialSpeed, velocity.y,
				forward.z * initialSpeed);
		player.velocityModified = true;
	}

	private static void tickVeritasMeleeLunge(ServerPlayerEntity player,
			PState st, long now) {
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		if (st.veritasMeleeLungeActive) {
			long elapsed = now - st.veritasMeleeLungeStartedAt;
			int ticks = Math.max(1, st.veritasMeleeLungeTicks);
			if (elapsed <= 0L) {
				return;
			}
			if (elapsed < ticks) {
				double dx = player.getX() - st.veritasMeleeLungeFromX;
				double dz = player.getZ() - st.veritasMeleeLungeFromZ;
				double travelled = dx * st.veritasMeleeLungeDirX
						+ dz * st.veritasMeleeLungeDirZ;
				double left = Math.max(0.0D,
						TkGun.VERITAS_MELEE_LUNGE_DISTANCE - travelled);
				double planned = TkGun.VERITAS_MELEE_LUNGE_DISTANCE
						* (ticks - elapsed) / (ticks * (ticks + 1) * 0.5D);
				double speed = Math.min(left, planned);
				double surfaceGap = nearestMeleeForwardSurfaceGap(
						player, st.veritasMeleeLungeDirX,
						st.veritasMeleeLungeDirZ);
				speed = clampMeleeLungeSpeed(
						speed, surfaceGap, 1.0D, st.meleeLungeHitLanded);
				Vec3d velocity = player.getVelocity();
				player.setVelocity(st.veritasMeleeLungeDirX * speed, velocity.y,
						st.veritasMeleeLungeDirZ * speed);
				player.velocityModified = true;
				return;
			}
			st.veritasMeleeLungeActive = false;
			Vec3d velocity = player.getVelocity();
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
			return;
		}
		if (now < st.dashUntil
				|| player.getVelocity().horizontalLength()
						> GunStateMachine.ROLL_DETECT_SPEED) {
			return;
		}
		Vec3d velocity = player.getVelocity();
		if (Math.abs(velocity.x) > 1.0E-5D || Math.abs(velocity.z) > 1.0E-5D) {
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
		}
	}

	private static void tickVeritasAtk3Lunge(ServerPlayerEntity player, PState st, long now) {
		long elapsed = now - st.stateStarted;
		if (elapsed < TkGun.MELEE_ATK3_LUNGE_MOVE_TICKS) {
			player.setYaw(st.meleeDashAimYaw);
			player.setBodyYaw(st.meleeDashAimYaw);
			player.setHeadYaw(st.meleeDashAimYaw);
			double dx = player.getX() - st.meleeDashFromX;
			double dz = player.getZ() - st.meleeDashFromZ;
			double travelled = dx * st.meleeDashDirX + dz * st.meleeDashDirZ;
			double left = Math.max(0.0D, TkGun.MELEE_ATK3_LUNGE_DISTANCE - travelled);
			double progress = elapsed / (double) TkGun.MELEE_ATK3_LUNGE_MOVE_TICKS;
			double speed = Math.min(left,
					2.0D * TkGun.MELEE_ATK3_LUNGE_DISTANCE
							/ TkGun.MELEE_ATK3_LUNGE_MOVE_TICKS * (1.0D - progress));
			Vec3d velocity = player.getVelocity();
			player.setVelocity(st.meleeDashDirX * speed, velocity.y, st.meleeDashDirZ * speed);
			player.velocityModified = true;
			player.setSprinting(false);
			player.forwardSpeed = 0.0F;
			player.sidewaysSpeed = 0.0F;
			player.upwardSpeed = 0.0F;
		} else if (elapsed == TkGun.MELEE_ATK3_LUNGE_MOVE_TICKS) {
			Vec3d velocity = player.getVelocity();
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
			player.forwardSpeed = 0.0F;
			player.sidewaysSpeed = 0.0F;
			player.upwardSpeed = 0.0F;
			double dx = player.getX() - st.meleeDashFromX;
			double dz = player.getZ() - st.meleeDashFromZ;
			TkGun.LOGGER.info("[mechaniciancombat] Veritas charge ATK_3 lunge stop: forward={} blocks, target={} player={}",
					round3(dx * st.meleeDashDirX + dz * st.meleeDashDirZ),
					TkGun.MELEE_ATK3_LUNGE_DISTANCE, player.getName().getString());
		}
		if (elapsed >= TkGun.MELEE_ATK3_LUNGE_HIT_START_TICK
				&& elapsed <= TkGun.MELEE_ATK3_LUNGE_HIT_END_TICK) {
			performDashMeleeStunHit(player, st);
		} else {
			st.meleeDashStunFromX = player.getX();
			st.meleeDashStunFromZ = player.getZ();
		}
	}

	private static int claimMeleeHitstop(PState st, int hitstopTicks) {
		return claimMeleeHitstop(st, hitstopTicks, 0);
	}

	private static int claimMeleeHitstop(PState st, int hitstopTicks, int hitSlot) {
		return claimMeleeHitstop(st, hitstopTicks, hitSlot, true);
	}

	private static int claimMeleeHitstop(PState st, int hitstopTicks, int hitSlot,
			boolean pauseServerTimeline) {
		if (st == null || hitstopTicks <= 0 || st.state != TkGun.State.MELEE) {
			return 0;
		}
		int bit = 1 << Math.max(0, Math.min(30, hitSlot));
		if ((st.meleeHitstopClaimedMask & bit) != 0) {
			return 0;
		}
		st.meleeHitstopClaimedMask |= bit;
		if (pauseServerTimeline) {
			st.meleeHitstopTicks = Math.max(st.meleeHitstopTicks, hitstopTicks);
		}
		return hitstopTicks;
	}

	private static void tickMelee(ServerPlayerEntity player, PState st, long now) {
		if (st.meleeHitstopTicks > 0) {
			st.meleeHitstopTicks--;
			st.stateStarted++;
			st.stateUntil++;
			st.kineticSwordMoveLastX = player.getX();
			st.kineticSwordMoveLastZ = player.getZ();
			if (st.thunderHammerExAttack) {
				applyThunderHammerExAim(player, st);
			}
			player.setSprinting(false);
			player.forwardSpeed = 0.0F;
			player.sidewaysSpeed = 0.0F;
			player.upwardSpeed = 0.0F;
			Vec3d vel = player.getVelocity();
			player.setVelocity(0.0D, player.hasNoGravity() ? 0.0D : vel.y, 0.0D);
			player.velocityModified = true;
			return;
		}
		switch (com.tk.gun.state.MeleeSubMode.resolve(st)) {
			case NONE, THUNDER_HAMMER_EX_RETURN, THUNDER_HAMMER_RETURN -> {
				return;
			}
			case VERITAS_RETURN -> {
				if (st.meleeSpLoadPhase && st.veritasSpJumpHeld) {
					st.veritasSpQueued = true;
				}
				playMeleeAnimationSounds(player, st,
						TkGun.meleeReturnAnimation(st.shotIndex),
						Math.max(0L, now - st.stateStarted) / 20.0D);
				return;
			}
			case KINETIC_SWORD_RETURN -> {
				tickKineticSwordRunAttackInertia(player, st, false);
				return;
			}
			case THUNDER_HAMMER_EX_HOLD -> {
				tickThunderHammerExHold(player, st, now);
				return;
			}
			case THUNDER_HAMMER_EX_ATTACK -> {
				tickThunderHammerExAttack(player, st, now);
				return;
			}
			case THUNDER_HAMMER_ATTACK -> {
				tickThunderHammerAttack(player, st, now);
				return;
			}
			case KINETIC_SWORD_ACCEL_ATTACK -> {
				tickKineticSwordAccelerationAttack(player, st, now);
				return;
			}
			case KINETIC_SWORD_EX, KINETIC_SWORD_ATTACK -> {
				tickKineticSwordAttack(player, st, now);
				return;
			}
			case VERITAS_DASH_ATTACK -> {
				tickDashMeleeMove(player, st, now);
				return;
			}
			case VERITAS_HOLD_OVER -> {
				tickMeleeHoldOver(player, st, now);
				return;
			}
			case VERITAS_COMBO -> {
				// Handled below.
			}
		}
		playMeleeAttackSounds(player, st, now - st.stateStarted);
		if (TkGun.isVeritasSpStep(st.meleeCombo)) {
			tickVeritasSpMotion(player, st, now);
			int hitTick = TkGun.meleeHitTick(st.meleeCombo);
			if (!st.meleeHitDone && hitTick >= 0
					&& now >= st.stateStarted + hitTick) {
				st.meleeHitDone = true;
				performVeritasSpBlast(player, st);
			}
			// Late tap follow-up buffered on tick 0 before the fire tick landed:
			// trigger the follow-up shot right after firing while still in the 0.20 s cancel window.
			if (st.meleeCombo == TkGun.MELEE_STEP_ATK_SP_CHAIN
					&& st.meleeHitDone
					&& st.veritasSpQueued
					&& now - st.stateStarted <= TkGun.MELEE_ATK_SP_CANCEL_WINDOW_TICKS
					&& st.veritasSpShotsFired < TkGun.VERITAS_SP_MAX_SHOTS
					&& hasVeritasSpAmmo(player, st)) {
				beginVeritasSpShot(player, st, now, TkGun.MELEE_STEP_ATK_SP_CHAIN);
			}
			return;
		}
		if (st.meleeCombo == 3 && st.meleeAtk3Lunge) {
			tickVeritasAtk3Lunge(player, st, now);
		}
		if (!st.meleeHitDone
				&& now >= st.stateStarted + TkGun.meleeHitTick(st.meleeCombo)) {
			st.meleeHitDone = true;
			if (st.meleeCombo == 3 || TkGun.isMeleeExReadyStep(st.meleeCombo)) {
				MeleeImpactService.sendCameraShake(player,
						MeleeImpactService.ticksForStep(st.meleeCombo), false);
			}
			performMeleeHit(player, st, st.meleeCombo);
			if (!(st.meleeCombo == 3 && st.meleeAtk3Lunge)
					&& !TkGun.isMeleeExReadyStep(st.meleeCombo)) {
				startVeritasMeleeLunge(player, st, now, st.meleeCombo);
			}
		}
		if (!(st.meleeCombo == 3 && st.meleeAtk3Lunge)
				&& !TkGun.isMeleeExReadyStep(st.meleeCombo)) {
			tickVeritasMeleeLunge(player, st, now);
		}
		if (!TkGun.isMeleeExReadyStep(st.meleeCombo)) {
			return;
		}
		int mainEndTick = TkGun.meleeExMainEndTick(st.meleeCombo);
		if (!st.meleeAtk3MainEnded
				&& now >= st.stateStarted + mainEndTick) {
			st.meleeAtk3MainEnded = true;
			if (!st.meleeInputHeld) {
				beginVeritasChargeAtk3(player, st, now);
				return;
			}
			TkGun.LOGGER.info("[mechaniciancombat] {} end -> ATK_EX_hold player={}",
					TkGun.meleeAnimation(st.meleeCombo),
					player.getName().getString());
		}
		if (st.meleeAtk3MainEnded
				&& now >= st.stateStarted + mainEndTick
						+ TkGun.MELEE_ATK3_HOLD_MAX_TICKS) {
			TkGun.LOGGER.info("[mechaniciancombat] ATK_EX_hold max charge -> ATK_EX-Strike player={}",
					player.getName().getString());
			beginMeleeHoldOver(player, st, now);
		}
	}

	private record MeleeSoundCue(double seconds, String key) {
	}

	private static final Map<Identifier, Map<String, List<MeleeSoundCue>>>
			MELEE_SOUND_TIMELINES = new HashMap<>();

	private static void playMeleeAttackSounds(ServerPlayerEntity player,
											  PState st, long elapsed) {
		String animation = TkGun.meleeAnimation(st.meleeCombo);
		long animationElapsed = elapsed;
		if (TkGun.isMeleeExReadyStep(st.meleeCombo)) {
			int mainEndTick = TkGun.meleeExMainEndTick(st.meleeCombo);
			if (elapsed >= mainEndTick) {
				animation = "ATK_EX_hold";
				animationElapsed -= mainEndTick;
			}
		}
		playMeleeAnimationSounds(player, st, animation,
				animationElapsed / 20.0D);
	}

	private static void playMeleeAnimationSounds(ServerPlayerEntity player,
												 PState st, String animation,
												 double elapsedSeconds) {
		List<MeleeSoundCue> cues =
				meleeSoundTimelines(TkGun.definition(player).animationResource())
						.getOrDefault(animation, List.of());
		for (int index = 0; index < cues.size(); index++) {
			MeleeSoundCue cue = cues.get(index);
			if (elapsedSeconds + 1.0E-4D < cue.seconds()) {
				continue;
			}
			String cueId = animation + "#" + index;
			if (!st.meleePlayedSoundCues.add(cueId)) {
				continue;
			}
			String key = cue.key();
			playMeleeSound(player, key, 1.0F, 1.0F);
			TkGun.LOGGER.info("[mechaniciancombat] melee attack sound {} at {}s ({}) player={}",
					key, cue.seconds(), animation,
					player.getName().getString());
		}
	}

	private static Map<String, List<MeleeSoundCue>> meleeSoundTimelines(
			Identifier animationResource) {
		Map<String, List<MeleeSoundCue>> cached =
				MELEE_SOUND_TIMELINES.get(animationResource);
		if (cached != null) {
			return cached;
		}
		Map<String, List<MeleeSoundCue>> loaded = new HashMap<>();
		String resource = "/assets/" + animationResource.getNamespace() + "/"
				+ animationResource.getPath();
		try (java.io.InputStream stream =
					 TkGunServer.class.getResourceAsStream(resource)) {
			if (stream == null) {
				throw new IllegalStateException("Missing resource " + resource);
			}
			String text = new String(stream.readAllBytes(),
					java.nio.charset.StandardCharsets.UTF_8);
			com.google.gson.JsonObject animations =
					com.google.gson.JsonParser.parseString(text)
							.getAsJsonObject().getAsJsonObject("animations");
			for (Map.Entry<String, com.google.gson.JsonElement> animation
					: animations.entrySet()) {
				if (!animation.getValue().isJsonObject()) {
					continue;
				}
				com.google.gson.JsonElement soundsElement =
						animation.getValue().getAsJsonObject().get("sound_effects");
				if (soundsElement == null || !soundsElement.isJsonObject()) {
					continue;
				}
				List<MeleeSoundCue> cues = new ArrayList<>();
				for (Map.Entry<String, com.google.gson.JsonElement> sound
						: soundsElement.getAsJsonObject().entrySet()) {
					if (!sound.getValue().isJsonObject()) {
						continue;
					}
					com.google.gson.JsonObject value =
							sound.getValue().getAsJsonObject();
					String key = value.has("effect")
							? value.get("effect").getAsString() : "";
					if (key.isBlank() || !TkGun.KEYFRAME_SOUNDS.containsKey(key)) {
						continue;
					}
					cues.add(new MeleeSoundCue(
							Double.parseDouble(sound.getKey()), key));
				}
				if ("ATK_2".equals(animation.getKey())
						&& cues.stream().noneMatch(cue ->
								Math.abs(cue.seconds() - 0.25D) < 1.0E-3D)) {
					cues.add(new MeleeSoundCue(0.25D, "claymore_swing"));
				}
				cues.sort(java.util.Comparator.comparingDouble(
						MeleeSoundCue::seconds));
				if (!cues.isEmpty()) {
					loaded.put(animation.getKey(), List.copyOf(cues));
				}
			}
		} catch (Throwable throwable) {
			TkGun.LOGGER.warn("[mechaniciancombat] failed to load melee sound timelines: {}",
					throwable.toString());
		}
		Map<String, List<MeleeSoundCue>> immutable =
				Map.copyOf(loaded);
		MELEE_SOUND_TIMELINES.put(animationResource, immutable);
		TkGun.LOGGER.info("[mechaniciancombat] loaded melee sound timelines for {}: {}",
				animationResource, immutable.keySet());
		return immutable;
	}

	private static boolean playMeleeSound(ServerPlayerEntity player, String key,
									   float volume, float pitch) {
		TkGun.KeyframeSound sound = TkGun.KEYFRAME_SOUNDS.get(key);
		if (sound != null) {
			playSound(player, sound.id(), volume * sound.volume(),
					pitch * sound.pitch());
			return true;
		}
		TkGun.LOGGER.warn(
				"[mechaniciancombat] Missing keyframe sound mapping: {}", key);
		return false;
	}

	private static void tickDashMeleeMove(ServerPlayerEntity player, PState st, long now) {
		long elapsed = now - st.stateStarted;
		player.setYaw(st.meleeDashAimYaw);
		player.setBodyYaw(st.meleeDashAimYaw);
		playMeleeAnimationSounds(player, st, "ATK_run", elapsed / 20.0D);
		if (elapsed >= TkGun.MELEE_DASH_MOVE_TICKS) {
			player.forwardSpeed = 0.0F;
			player.sidewaysSpeed = 0.0F;
			player.upwardSpeed = 0.0F;
			if (elapsed <= TkGun.MELEE_DASH_HIT_END_TICK) {
				st.meleeHitDone = true;
				performDashMeleeStunHit(player, st);
			}
			if (st.veritasDashDodgeQueued
					&& elapsed >= TkGun.VERITAS_DASH_DODGE_CANCEL_TICK) {
				executeVeritasDashCancelRoll(player, st, now,
						st.veritasDashDodgeDirX, st.veritasDashDodgeDirZ,
						st.veritasDashDodgeBackward);
				return;
			}
			int stunElapsed = (int) (elapsed - TkGun.MELEE_DASH_MOVE_TICKS);
			Vec3d velocity = player.getVelocity();
			if (st.meleeDashStunSpeed <= 0.0D && stunElapsed == 0) {
				st.meleeDashStunSpeed = Math.max(0.0D,
						velocity.x * st.meleeDashDirX + velocity.z * st.meleeDashDirZ);
				TkGun.LOGGER.info("[mechaniciancombat] dash hard-stop inherited speed={} player={}",
						round3(st.meleeDashStunSpeed),
						player.getName().getString());
			}
			double inertia = stunElapsed < TkGun.MELEE_DASH_STUN_TICKS
					? st.meleeDashStunSpeed
						* (1.0D - stunElapsed / (double) TkGun.MELEE_DASH_STUN_TICKS)
					: 0.0D;
			player.setVelocity(st.meleeDashDirX * inertia, velocity.y,
					st.meleeDashDirZ * inertia);
			player.velocityModified = true;
			return;
		}
		if (elapsed >= TkGun.MELEE_DASH_HIT_START_TICK
				&& elapsed <= TkGun.MELEE_DASH_HIT_END_TICK) {
			st.meleeHitDone = true;
			performDashMeleeStunHit(player, st);
		} else {
			st.meleeDashStunFromX = player.getX();
			st.meleeDashStunFromZ = player.getZ();
		}
		double dx = player.getX() - st.meleeDashFromX;
		double dz = player.getZ() - st.meleeDashFromZ;
		double travelled = dx * st.meleeDashDirX + dz * st.meleeDashDirZ;
		double left = Math.max(0.0D, TkGun.MELEE_DASH_DISTANCE - travelled);
		double progress = elapsed / (double) TkGun.MELEE_DASH_MOVE_TICKS;
		double speed = Math.min(left,
				2.0D * TkGun.MELEE_DASH_DISTANCE
						/ TkGun.MELEE_DASH_MOVE_TICKS * (1.0D - progress));
		Vec3d velocity = player.getVelocity();
		player.setVelocity(st.meleeDashDirX * speed, velocity.y, st.meleeDashDirZ * speed);
		player.velocityModified = true;
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
	}

	private static void tickMeleeHoldOver(ServerPlayerEntity player, PState st, long now) {
		long elapsed = now - st.stateStarted;
		tickMeleeHoldOverMovement(player, st, elapsed);
		playMeleeAnimationSounds(player, st, "ATK_EX-Strike", elapsed / 20.0D);
		if (elapsed >= TkGun.MELEE_HOLD_OVER_SWEEP_START_TICK
				&& elapsed <= TkGun.MELEE_HOLD_OVER_SWEEP_END_TICK) {
			performMeleeHoldOverSweptHit(player, st);
		} else {
			st.meleeDashStunFromX = player.getX();
			st.meleeDashStunFromZ = player.getZ();
		}
		while (st.meleeHoldOverHits < TkGun.MELEE_HOLD_OVER_HIT_TICKS.length
				&& elapsed >= TkGun.MELEE_HOLD_OVER_HIT_TICKS[st.meleeHoldOverHits]) {
			st.meleeHoldOverHits++;
			MeleeImpactService.sendCameraShake(
					player, MeleeImpactService.HOLD_OVER_TICKS, true);
			performMeleeHit(player, st, 4);
		}
	}

	/**
	 * Sweeps sphere damage along the player's horizontal dash segment during the
	 * mid-phase of ATK_EX-Strike (between the 0.125 s initial slash and 0.875 s slam),
	 * hitting each target along the rush once with empowered EX damage and no hitstop.
	 */
	private static void performMeleeHoldOverSweptHit(
			ServerPlayerEntity player, PState st) {
		double fromX = st.meleeDashStunFromX;
		double fromZ = st.meleeDashStunFromZ;
		double toX = player.getX();
		double toZ = player.getZ();
		double pathLength = Math.hypot(toX - fromX, toZ - fromZ);

		Vec3d knockbackForward = new Vec3d(
				st.meleeHoldOverDirX, 0.0D, st.meleeHoldOverDirZ);
		double range = TkGun.MELEE_RANGE;
		double centerY = player.getY() + 0.9D;
		Vec3d from = new Vec3d(fromX, centerY, fromZ);
		Vec3d to = new Vec3d(toX, centerY, toZ);
		net.minecraft.util.math.Box search = player.getBoundingBox()
				.expand(range + pathLength + 1.0D,
						range + 2.0D,
						range + pathLength + 1.0D);
		float damage = TkGun.DIAMOND_AXE_DAMAGE
				* (st.meleeAtk4Empowered ? 2.0F : 1.0F);
		List<Entity> hitTargets = new ArrayList<>();
		for (Entity entity : player.getServerWorld().getOtherEntities(player, search,
				candidate -> candidate.isAlive() && candidate.canHit()
						&& !candidate.isSpectator() && CombatTargeting.isTargetable(candidate))) {
			if (st.meleeDashStunHits.contains(entity.getUuid())
					|| !sweptSphereOverlapsBox(from, to, range,
							entity.getBoundingBox())) {
				continue;
			}
			st.meleeDashStunHits.add(entity.getUuid());
			if (entity instanceof LivingEntity living) {
				living.timeUntilRegen = 0;
			}
			if (entity.damage(meleeDamageSource(player), damage)) {
				hitTargets.add(entity);
			}
		}
		if (!hitTargets.isEmpty()) {
			MeleeImpactService.sendCameraShake(
					player, MeleeImpactService.HOLD_OVER_TICKS, true);
			MeleeImpactService.apply(player, hitTargets,
					knockbackForward, MeleeImpactService.ticksForStep(4),
					true, false, true, 0);
		}
		st.meleeDashStunFromX = toX;
		st.meleeDashStunFromZ = toZ;
	}

	private static void tickMeleeHoldOverMovement(ServerPlayerEntity player,
			PState st, long elapsed) {
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		Vec3d velocity = player.getVelocity();
		if (elapsed >= TkGun.MELEE_HOLD_OVER_MOTION_END_TICK) {
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
			return;
		}

		double speedFactorTotal = 0.0D;
		for (long tick = 0;
				tick < TkGun.MELEE_HOLD_OVER_MOTION_END_TICK; tick++) {
			speedFactorTotal += holdOverStrikeEnvelope(tick + 0.5D);
		}
		double peakSpeed = TkGun.MELEE_HOLD_OVER_TOTAL_DISTANCE
				/ speedFactorTotal;
		double speed = peakSpeed
				* holdOverStrikeEnvelope(elapsed + 0.5D)
				/ holdOverMovementFriction(player);
		player.setVelocity(st.meleeHoldOverDirX * speed, velocity.y,
				st.meleeHoldOverDirZ * speed);
		player.velocityModified = true;
	}

	private static double holdOverStrikeEnvelope(double tick) {
		double fadeStart = TkGun.MELEE_HOLD_OVER_STRIKE_FADE_START_TICK;
		double start = TkGun.MELEE_HOLD_OVER_STRIKE_START_TICK;
		double end = TkGun.MELEE_HOLD_OVER_STRIKE_END_TICK;
		double fadeEnd = TkGun.MELEE_HOLD_OVER_STRIKE_FADE_END_TICK;
		if (tick <= fadeStart) {
			return 0.0D;
		}
		if (tick <= start) {
			return smoothStep((tick - fadeStart) / (start - fadeStart));
		}
		if (tick <= end) {
			return 1.0D;
		}
		if (tick >= fadeEnd) {
			return 0.0D;
		}
		return smoothStep((fadeEnd - tick) / (fadeEnd - end));
	}

	private static double smoothStep(double value) {
		double t = Math.max(0.0D, Math.min(1.0D, value));
		return t * t * (3.0D - 2.0D * t);
	}

	/** Match the horizontal multiplier applied by LivingEntity#travel next tick. */
	private static double holdOverMovementFriction(ServerPlayerEntity player) {
		double friction = 0.91D;
		if (player.isOnGround()) {
			friction = player.getSteppingBlockState().getBlock()
					.getSlipperiness() * 0.91D;
		}
		return Math.max(0.05D, friction);
	}

	private static boolean finishDashMelee(ServerPlayerEntity player, PState st,
			boolean keepHeldInput) {
		double dx = player.getX() - st.meleeDashFromX;
		double dz = player.getZ() - st.meleeDashFromZ;
		TkGun.LOGGER.info("[mechaniciancombat] dash melee end: forward={} blocks, target={} player={}",
				round3(dx * st.meleeDashDirX + dz * st.meleeDashDirZ),
				TkGun.MELEE_DASH_DISTANCE, player.getName().getString());
		st.dashUntil = 0L;
		st.speedBoostUntil = 0L;
		st.meleeDashAttack = false;
		st.meleeDashStunHits.clear();
		// Dash attacks terminate the current normal combo; the next attack
		// after hard-stop/recovery starts from ATK_1.
		st.meleeCombo = 0;
		st.lastMeleeAt = 0L;
		if (!keepHeldInput) {
			st.meleeInputHeld = false;
			st.meleeInputPressedAt = 0L;
		}
		boolean resumeSprint = st.meleeDashResumeSprint;
		st.meleeDashResumeSprint = false;
		GunStateMachine.clearDash(player);
		Vec3d velocity = player.getVelocity();
		player.setVelocity(0.0D, velocity.y, 0.0D);
		player.velocityModified = true;
		player.setSprinting(resumeSprint);
		return resumeSprint;
	}

	private static void performMeleeHit(ServerPlayerEntity player, PState st, int step) {
		AttackAxes axes = attackAxes(0.0F, player.getYaw());
		Vec3d forward = axes.forward();
		Vec3d right = axes.right();
		Vec3d up = axes.up();
		Vec3d knockbackForward = horizontalForward(player.getYaw());
		List<Entity> hitTargets = new ArrayList<>();
		double range = TkGun.MELEE_RANGE;
		Vec3d origin = player.getPos().add(0.0D, 0.9D, 0.0D);
		net.minecraft.util.math.Box search = player.getBoundingBox()
				.expand(range, range, range);
		for (Entity entity : player.getServerWorld().getOtherEntities(player, search,
				candidate -> candidate.isAlive() && candidate.canHit()
						&& !candidate.isSpectator() && CombatTargeting.isTargetable(candidate))) {
			boolean inBox = switch (step) {
				case 2, 5 -> orientedBoxOverlaps(entity.getBoundingBox(),
						origin.add(forward.multiply(2.0D)), right, up, forward,
						TkGun.MELEE_LATERAL_RADIUS, 1.5D, 2.0D);
				case 3, 4, 6 -> sphereOverlapsBox(origin, range,
						entity.getBoundingBox());
				default -> orientedBoxOverlaps(entity.getBoundingBox(),
						origin.add(forward.multiply(1.875D)), right, up,
						forward, TkGun.MELEE_LATERAL_RADIUS, 1.8D, 2.125D);
			};
			if (!inBox) {
				continue;
			}
			float damage = TkGun.DIAMOND_AXE_DAMAGE
					* (TkGun.isMeleeExReadyStep(step) && st.meleeAtk4Empowered ? 2.0F : 1.0F);
			if ((st.meleeHoldOver || step == 7)
					&& entity instanceof LivingEntity living) {
				living.timeUntilRegen = 0;
			}
			if (entity.damage(meleeDamageSource(player), damage)) {
				hitTargets.add(entity);
			}
		}
		if (!hitTargets.isEmpty()) {
			st.meleeLungeHitLanded = true;
			boolean critical = st.meleeHoldOver || st.meleeAtk4Empowered;
			int hitSlot = (step == 3 && st.meleeAtk3Lunge) ? 1 : 0;
			int hitstop = claimMeleeHitstop(st,
					TkGun.veritasMeleeHitstopTicks(step, st.meleeHoldOver),
					hitSlot);
			MeleeImpactService.apply(player, hitTargets,
					knockbackForward,
					MeleeImpactService.ticksForStep(step), critical, false,
					true, hitstop);
			if (hitstop > 0 && !st.meleeHoldOver) {
				boolean heavy = hitstop >= TkGun.VERITAS_HEAVY_HITSTOP_TICKS;
				MeleeImpactService.sendCameraShake(player, heavy ? 3 : 2,
						critical || heavy, heavy ? 0.35F : 0.24F);
			}
		}
	}

	/**
	 * Damages each target once while a pitch-independent swept sphere carries
	 * along the player's horizontal movement segment from the previous sampled
	 * position through the current one (used by ATK_run, Veritas roll, and
	 * charge-released ATK_3 lunge).
	 */
	private static void performDashMeleeStunHit(
			ServerPlayerEntity player, PState st) {
		double fromX = st.meleeDashStunFromX;
		double fromZ = st.meleeDashStunFromZ;
		double toX = player.getX();
		double toZ = player.getZ();
		double pathLength = Math.hypot(toX - fromX, toZ - fromZ);

		Vec3d knockbackForward = horizontalForward(st.meleeDashAimYaw);
		double range = TkGun.MELEE_RANGE;
		double centerY = player.getY() + 0.9D;
		Vec3d from = new Vec3d(fromX, centerY, fromZ);
		Vec3d to = new Vec3d(toX, centerY, toZ);
		net.minecraft.util.math.Box search = player.getBoundingBox()
				.expand(range + pathLength + 1.0D,
						range + 2.0D,
						range + pathLength + 1.0D);
		List<Entity> hitTargets = new ArrayList<>();
		for (Entity entity : player.getServerWorld().getOtherEntities(player, search,
				candidate -> candidate.isAlive() && candidate.canHit()
						&& !candidate.isSpectator() && CombatTargeting.isTargetable(candidate))) {
			if (st.meleeDashStunHits.contains(entity.getUuid())
					|| !sweptSphereOverlapsBox(from, to, range,
							entity.getBoundingBox())) {
				continue;
			}
			st.meleeDashStunHits.add(entity.getUuid());
			if (entity instanceof LivingEntity living) {
				living.timeUntilRegen = 0;
			}
			if (entity.damage(meleeDamageSource(player),
					TkGun.isKineticSword(player)
							? TkGun.KINETIC_SWORD_DAMAGE
							: TkGun.DIAMOND_AXE_DAMAGE)) {
				hitTargets.add(entity);
			}
		}
		if (!hitTargets.isEmpty()) {
			// Dash attack (ATK_run) and roll attack (roll / roll_loop) apply no hitstop;
			// only the sub-0.5 s EX release ATK_3 lunge claims heavy hitstop.
			int hitstop = (st.state == TkGun.State.MELEE
					&& !st.meleeDashAttack
					&& st.meleeCombo == 3 && st.meleeAtk3Lunge)
					? claimMeleeHitstop(st, TkGun.VERITAS_HEAVY_HITSTOP_TICKS)
					: 0;
			MeleeImpactService.apply(player, hitTargets,
					knockbackForward, MeleeImpactService.DASH_TICKS,
					false, false, true, hitstop);
			if (hitstop > 0) {
				MeleeImpactService.sendCameraShake(player, 2, false, 0.22F);
			}
		}
		st.meleeDashStunFromX = toX;
		st.meleeDashStunFromZ = toZ;
	}

	private static boolean sweptSphereOverlapsBox(Vec3d start, Vec3d end,
			double radius, net.minecraft.util.math.Box bounds) {
		if (sphereOverlapsBox(end, radius, bounds)
				|| sphereOverlapsBox(start, radius, bounds)) {
			return true;
		}
		Vec3d delta = end.subtract(start);
		double lenSq = delta.lengthSquared();
		if (lenSq < 1.0E-8D) {
			return false;
		}
		Vec3d mid = start.add(delta.multiply(0.5D));
		if (sphereOverlapsBox(mid, radius, bounds)) {
			return true;
		}
		double t = net.minecraft.util.math.MathHelper.clamp(
				bounds.getCenter().subtract(start).dotProduct(delta) / lenSq,
				0.0D, 1.0D);
		Vec3d closest = start.add(delta.multiply(t));
		return sphereOverlapsBox(closest, radius, bounds);
	}

	private static boolean orientedBoxOverlaps(net.minecraft.util.math.Box bounds,
			Vec3d center, Vec3d right, Vec3d up, Vec3d forward,
			double halfWidth, double halfHeight, double halfDepth) {
		Vec3d aabbCenter = bounds.getCenter();
		Vec3d aabbHalf = new Vec3d(
				(bounds.maxX - bounds.minX) * 0.5D,
				(bounds.maxY - bounds.minY) * 0.5D,
				(bounds.maxZ - bounds.minZ) * 0.5D);
		Vec3d delta = aabbCenter.subtract(center);
		Vec3d[] worldAxes = {
				new Vec3d(1.0D, 0.0D, 0.0D),
				new Vec3d(0.0D, 1.0D, 0.0D),
				new Vec3d(0.0D, 0.0D, 1.0D)
		};
		Vec3d[] boxAxes = {right, up, forward};
		for (Vec3d axis : worldAxes) {
			if (separatedOnAxis(delta, axis, aabbHalf, halfWidth, halfHeight, halfDepth,
					right, up, forward)) {
				return false;
			}
		}
		for (Vec3d axis : boxAxes) {
			if (separatedOnAxis(delta, axis, aabbHalf, halfWidth, halfHeight, halfDepth,
					right, up, forward)) {
				return false;
			}
		}
		for (Vec3d worldAxis : worldAxes) {
			for (Vec3d boxAxis : boxAxes) {
				Vec3d axis = worldAxis.crossProduct(boxAxis);
				if (axis.lengthSquared() < 1.0E-8D) {
					continue;
				}
				if (separatedOnAxis(delta, axis, aabbHalf, halfWidth, halfHeight, halfDepth,
						right, up, forward)) {
					return false;
				}
			}
		}
		return true;
	}

	private static boolean separatedOnAxis(Vec3d delta, Vec3d axis, Vec3d aabbHalf,
			double halfWidth, double halfHeight, double halfDepth,
			Vec3d right, Vec3d up, Vec3d forward) {
		double aabbRadius = aabbHalf.x * Math.abs(axis.x)
				+ aabbHalf.y * Math.abs(axis.y)
				+ aabbHalf.z * Math.abs(axis.z);
		double boxRadius = halfWidth * Math.abs(axis.dotProduct(right))
				+ halfHeight * Math.abs(axis.dotProduct(up))
				+ halfDepth * Math.abs(axis.dotProduct(forward));
		return Math.abs(delta.dotProduct(axis)) > aabbRadius + boxRadius + 1.0E-6D;
	}

	public static void startAim(ServerPlayerEntity player) {
		MinecraftServer server = player.getServer();
		if (server == null) {
			return;
		}
		if (TkGun.isMeleeWeapon(player)) {
			return;
		}
		PState st = state(player);
		if (!player.isOnGround()) {
			TkGun.LOGGER.info("[mechaniciancombat] aim denied: player is airborne player={}",
					player.getName().getString());
			return;
		}
		if (st.state == TkGun.State.MELEE || st.state.isMortar()) {
			return;
		}
		// 已经架着枪了（例如刚打完一发、或者又点了一次右键）→ **保持**当前姿势，
		// 别重播 Focus_ready：那段开头是收枪姿势，用户 2026-10-13 明确说"打完不要变成收枪动作"。
		if (st.deployed && st.shotQueue.isEmpty() && st.state != TkGun.State.FIRE) {
			setState(server, player, TkGun.State.AIM_HOLD, 600);
			return;
		}
		long now = player.getWorld().getTime();
		boolean fast = now < st.fastAimUntil || player.isSneaking();
		clearDodgeCooldownsForFocus(st);
		st.deployed = true;
		// **进蹲射 = 重置翻滚/滑铲的循环**（用户 2026-10-17："在蹲射后会重置此循环"）：
		// 交替状态归零、那把 1 秒锁也清掉 —— 蹲射之后的第一次闪避一定是翻滚。
		st.lastDodgeKind = 0;
		st.dodgeBlockUntil = 0;
		setState(server, player, fast ? TkGun.State.AIM_FAST : TkGun.State.AIM,
				600);   // 举枪状态保持足够长，由对应动画播放完成并停在尾帧。
	}

	/**
	 * **滑铲里按右键**：立刻结束滑铲、进"架枪（最快档）"。
	 *
	 * <p>用户 2026-10-13 原话："可以滑铲期间检测到右键，立刻加速播放架枪动画进入架枪状态"。
	 * 所以这里不给 sliding_ready 收势，直接切 Focus_ready 3 倍速（0.35s 架好），
	 * 滑铲剩下的冲量还在（不打速度，让原版摩擦自然收）。
	 */
	public static void startSlideBrace(ServerPlayerEntity player) {
		MinecraftServer server = player.getServer();
		if (server == null) {
			return;
		}
		if (!player.isOnGround()) {
			TkGun.LOGGER.info("[mechaniciancombat] slide fast focus denied: player is airborne player={}",
					player.getName().getString());
			return;
		}
		PState st = state(player);
		if (st.state == TkGun.State.MELEE) {
			return;
		}
		if (ensureMagazineLoaded(player, st)) {
			rebroadcast(player);
		}
		long now = player.getWorld().getTime();
		// 记录滑铲剩余时间，随后立即结束滑行并进入 AIM_SLIDE。
		boolean wasSliding = now < st.slideUntil;
		long slideLeft = Math.max(0, st.slideUntil - now);
		st.slideUntil = 0;                     // 滑铲立刻收
		st.slideMeasuring = false;
		if (wasSliding) {
			finishBackpackSpecialThrust(player, now);
		}
		st.fastAimUntil = now + 60;            // 之后这一小段里右键都算"快"
		clearDodgeCooldownsForFocus(st);
		st.deployed = true;
		setState(server, player, TkGun.State.AIM_SLIDE,
				TkGun.AIM_TICKS_SLIDE);
		if (wasSliding) {
			applySlideFastFocusInertia(player, st, now);
		}
		TkGun.LOGGER.info("[mechaniciancombat] 滑铲中右键 -> 架枪（快速部署动画，滑铲剩余={} tick）玩家={}",
				slideLeft, player.getName().getString());
		if (!wasSliding) {
			TkGun.LOGGER.info("[mechaniciancombat] （注意：这次右键进来时其实不在滑铲里，状态被强行设成 AIM_SLIDE）");
		}
	}

	/** 松开右键（或没架完就松手）→ 回到待机姿势。 */
	public static void stopAim(ServerPlayerEntity player) {
		MinecraftServer server = player.getServer();
		if (server == null) {
			return;
		}
		PState st = state(player);
		if (TkGun.State.isAiming(st.state)) {
			st.deployed = false;
			st.focusRamp = 0;             // 解除专注：射速/伤害的递增曲线归零
			st.state = TkGun.State.IDLE;
			st.stateUntil = 0;
			broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
		}
	}

	/** 这次部署要几 tick（右键至少按住这么久再松手才会开火）。 */
	public static int aimTicks(ServerPlayerEntity player) {
		PState st = state(player);
		long now = player.getWorld().getTime();
		// 冲刺加成窗口里也算"快档"：那条路进专注用的是 `fast_ready`（见 startFocus）。
		return (now < st.fastAimUntil || now < st.dashUntil || player.isSneaking())
				? TkGun.AIM_TICKS_FAST : TkGun.AIM_TICKS_NORMAL;
	}

	public static void tryFire(ServerPlayerEntity player, boolean charged) {
		MinecraftServer server = player.getServer();
		if (server == null) {
			return;
		}
		if (TkGun.isMeleeWeapon(player)) {
			return;
		}
		PState st = state(player);
		if (ensureMagazineLoaded(player, st)) {
			rebroadcast(player);
		}
		long now = player.getWorld().getTime();
		if (isEquipWindupLocked(st, now)) {
			return;
		}
		if (st.state == TkGun.State.EQUIP) {
			st.state = TkGun.State.IDLE;
			st.stateUntil = 0L;
			st.equipSoundPlayed = false;
		}
		syncHipAimTransition(player, st, now);
		if (!st.deployed && player.isUsingItem()
				&& now < st.hipAimReadyAt) {
			TkGun.LOGGER.info(
					"[mechaniciancombat] 扣扳机被拒（腰射举枪动作未完成）玩家={}",
					player.getName().getString());
			return;
		}
		if (now == st.lastFireTick) {                 // 同一 tick 里右键和左键都触发，只认一次
			return;
		}
		st.lastFireTick = now;
		if (now < st.overheatUntil) {
			playSound(player, TkGun.SND_VENT, 0.7F, 1.1F);
			TkGunTexts.say(player, TkGunTexts.OVERHEAT_NO_FIRE, true);
			return;
		}
		if (now < st.reloadUntil) {                   // 装填中（弹夹还没插回去）
			playSound(player, TkGun.SND_BOLT, 0.45F, 1.7F);
			TkGunTexts.say(player, TkGunTexts.RELOADING, true);
			return;
		}
		// ⚠️ 2026-10-15 用户："**正常按左键是不能开火的** —— 行走射击也得先瞄准，然后播行走射击的动画，
		//    然后才能开火"：扣扳机的前提是**举着枪**（右键按住 = `isUsingItem()`）。
		//    客户端那边已经先拦了一道（右键没按就不发开火包），这里是权威兜底（老客户端 / 改包的）。
		if (!player.isUsingItem() && !st.deployed) {
			playSound(player, emptySound(player), 0.45F, 1.6F);
			TkGunTexts.say(player, TkGunTexts.needAimText(), true);
			// 打一行日志：验收/排查时"这次没出膛到底是被谁拦的"要能一眼看出来
			TkGun.LOGGER.info("[mechaniciancombat] 扣扳机被拒（没举枪：isUsingItem=false）玩家={}",
					player.getName().getString());
			return;
		}
		// 开火资格由 GunStateMachine.canFire 统一决定。
		if (!GunStateMachine.canFire(st.state)) {
			playSound(player, emptySound(player), 0.45F, 1.5F);
			TkGunTexts.say(player, TkGunTexts.CANT_FIRE, true);
			TkGun.LOGGER.info("[mechaniciancombat] 扣扳机被拒（状态 {} 不允许开火）玩家={}", st.state,
					player.getName().getString());
			return;
		}
		// 专注每个射击间隔最多预输入 1 发；腰射不接受预输入。
		int queueLimit = st.deployed ? 1 : TkGun.SHOT_QUEUE_MAX;
		if (st.shotQueue.size() >= queueLimit) {
			return;
		}
		// **腰射取消预输入**（2026-10-18 用户）：当前这一发仍在播放 / 仍在队列里 /
		// 本 tick 已经消费过一次点击 → 后续点击直接忽略。快速点三下只会打出一发，
		// 不会在切物品或松手之后继续补射。专注模式不受这一段影响。
		// `now <= lastShotAt` 同时挡住同一服务端 tick 内连续到达的多个开火包。
		if (!st.deployed && (st.shotAnimating || !st.shotQueue.isEmpty()
				|| now <= st.lastShotAt || now < st.shotCycleAt)) {
			TkGun.LOGGER.info("[mechaniciancombat] 腰射无预输入：当前射击未结束，这次点击忽略 玩家={}",
					player.getName().getString());
			return;
		}
		enqueueShot(player, st, now);
	}

	private static boolean isMoltenTridentAmmo(String ammoId) {
		try {
			return "bolt".equals(net.minecraft.util.Identifier.tryParse(ammoId).getPath());
		} catch (RuntimeException ignored) {
			return false;
		}
	}

	private static boolean isGrapeshotAmmo(String ammoId) {
		try {
			return "armor_piercing_bolt".equals(net.minecraft.util.Identifier.tryParse(ammoId).getPath());
		} catch (RuntimeException ignored) {
			return false;
		}
	}

	private static boolean isRoseQuartzAmmo(String ammoId) {
		try {
			return "rose_quartz_bolt".equals(net.minecraft.util.Identifier.tryParse(ammoId).getPath());
		} catch (RuntimeException ignored) {
			return false;
		}
	}

	/** 从当前枪械 ItemStack 的 NBT 载入腰射弹匣；新枪默认 0/6 空弹匣。 */
	private static void loadMagazineFromGun(ServerPlayerEntity player, PState st) {
		ItemStack gun = com.tk.gun.item.GunAmmoData.heldGun(player);
		if (gun.isEmpty()) {
			return;
		}
		int hipCapacity = TkGun.magazineCapacity(gun, false);
		st.lastHeldGun = gun;
		int mag;
		String ammo;
		int version = com.tk.gun.item.GunAmmoData.savedMagazineVersion(gun);
		if (!com.tk.gun.item.GunAmmoData.hasSavedMagazine(gun)) {
			// 新枪不预装任何弹种：0/6、空弹匣；弹仓也保持空。
			ammo = "";
			mag = hipCapacity;
			com.tk.gun.item.GunAmmoData.saveMagazine(gun, mag, ammo);
			player.getInventory().markDirty();
			TkGun.LOGGER.info("[mechaniciancombat] 新枪初始化空弹匣: 0/{} 玩家={}",
					hipCapacity, player.getName().getString());
		} else {
			mag = com.tk.gun.item.GunAmmoData.savedMagazineCount(gun);
			ammo = com.tk.gun.item.GunAmmoData.savedMagazineAmmo(gun);
			if (version < 2 && mag == 0 && "mechaniciancombat:bolt".equals(ammo)
					&& !mechaniciancombat$ringHasAmmo(gun, ammo, player)) {
				// r163 自动填入的默认满弹匣：弹仓里并没有对应弹药，清掉。
				mag = hipCapacity;
				ammo = "";
				com.tk.gun.item.GunAmmoData.saveMagazine(gun, mag, ammo);
				player.getInventory().markDirty();
				TkGun.LOGGER.info("[mechaniciancombat] 清除旧版自动弹匣（弹仓无对应弹药）玩家={}",
						player.getName().getString());
			} else if (version < 2) {
				// 合法的旧弹匣：保留状态，只补写版本号，避免以后重复迁移。
				com.tk.gun.item.GunAmmoData.saveMagazine(gun, mag, ammo);
				player.getInventory().markDirty();
			}
		}
		if (ammo == null || ammo.isEmpty()) {
			// 无弹种的“满弹匣”是旧版默认状态；统一修复成真正的 0/6 空弹匣。
			if (mag != hipCapacity) {
				mag = hipCapacity;
				com.tk.gun.item.GunAmmoData.saveMagazine(gun, mag, "");
				player.getInventory().markDirty();
				TkGun.LOGGER.info("[mechaniciancombat] 修复无弹种满弹匣 -> 空弹匣 玩家={}",
						player.getName().getString());
			}
		}
		st.mag = Math.max(0, Math.min(hipCapacity, mag));
		st.magAmmo = ammo == null ? "" : ammo;
		st.magAmmoStack = ItemStack.EMPTY;
		if (!st.magAmmo.isEmpty()) {
			for (ItemStack candidate : com.tk.gun.item.GunAmmoData.read(
					gun, player.getWorld().getRegistryManager())) {
				if (!candidate.isEmpty()
						&& Registries.ITEM.getId(candidate.getItem()).toString().equals(st.magAmmo)) {
					st.magAmmoStack = candidate.copyWithCount(1);
					break;
				}
			}
			if (st.magAmmoStack.isEmpty()) {
				st.magAmmoStack = com.tk.gun.item.GunAmmoData.stackForId(st.magAmmo);
			}
		}
		st.lastSavedMag = st.mag;
		st.lastSavedAmmo = st.magAmmo;
		TkGun.LOGGER.info("[mechaniciancombat] 弹匣载入: {}/{} 弹种={} 版本={} 玩家={}",
				hipCapacity - st.mag, hipCapacity,
				st.magAmmo.isEmpty() ? "空" : st.magAmmo, version,
				player.getName().getString());
	}

	private static boolean ensureMagazineLoaded(ServerPlayerEntity player, PState st) {
		ItemStack gun = com.tk.gun.item.GunAmmoData.heldGun(player);
		if (gun.isEmpty()) {
			return false;
		}
		if (st.magLoaded && st.lastHeldGun == gun) {
			return false;
		}
		st.lastHeldGun = gun;
		loadMagazineFromGun(player, st);
		st.magLoaded = true;
		return true;
	}

	private static boolean mechaniciancombat$ringHasAmmo(ItemStack gun, String ammoId, ServerPlayerEntity player) {
		for (ItemStack stack : com.tk.gun.item.GunAmmoData.read(
				gun, player.getWorld().getRegistryManager())) {
			if (!stack.isEmpty()
					&& Registries.ITEM.getId(stack.getItem()).toString().equals(ammoId)) {
				return true;
			}
		}
		return false;
	}

	/** 腰射弹匣变化时写回枪械 NBT；专注弹匣不覆盖腰射状态。 */
	private static void persistHipMagazine(ServerPlayerEntity player, PState st) {
		persistHipMagazine(player, st, false);
	}

	private static void persistHipMagazine(ServerPlayerEntity player, PState st, boolean force) {
		if (!st.magLoaded || (st.deployed && !force)) {
			return;
		}
		ItemStack gun = com.tk.gun.item.GunAmmoData.heldGun(player);
		if (gun.isEmpty()) {
			gun = st.lastHeldGun;
		}
		if (gun.isEmpty()) {
			return;
		}
		if (st.mag == st.lastSavedMag
				&& java.util.Objects.equals(st.magAmmo, st.lastSavedAmmo)) {
			return;
		}
		com.tk.gun.item.GunAmmoData.saveMagazine(gun, st.mag, st.magAmmo);
		st.lastSavedMag = st.mag;
		st.lastSavedAmmo = st.magAmmo;
		player.getInventory().markDirty();
	}

	/** 清空尚未开火的预输入：腰射回退弹匣计数，专注退还已从弹仓扣除的弹药。 */
	private static void clearPendingShots(ServerPlayerEntity player, PState st, String reason) {
		int cleared = st.shotQueue.size();
		if (cleared == 0 && !st.shotAnimating) {
			return;
		}
		int hip = 0;
		int focus = 0;
		int focusQueued = 0;
		for (Pending p : st.shotQueue) {
			if (p.focus) {
				focusQueued++;
				ItemStack template = p.ammoStack;
				if (template.isEmpty() && !p.ammo.isEmpty()) {
					template = com.tk.gun.item.GunAmmoData.stackForId(p.ammo);
				}
				if (!template.isEmpty()
						&& com.tk.gun.item.GunAmmoData.refund(
						player, st.lastHeldGun, template, 1)) {
					focus++;
				}
			} else {
				hip++;
				st.mag = Math.max(0, st.mag - 1);
			}
		}
		st.focusShots = Math.max(0, st.focusShots - focusQueued);
		st.shotQueue.clear();
		st.shotAnimating = false;
		st.shotCycleAt = 0;
		st.boltAt = 0;
		persistHipMagazine(player, st);
		TkGun.LOGGER.info("[mechaniciancombat] 清空预输入（{}）：{} 发，腰射回退 {}，专注退还 {} 玩家={}",
				reason, cleared, hip, focus, player.getName().getString());
	}

	/**
	 * **入队一发**（真正的"扣扳机"动作）：弹夹计数 +1、排进射击队列、按 ramp 算这一发的节奏。
	 *
	 * <p>两条路都走它：单次扣扳机（{@link #tryFire}）和**专注里的按住左键全自动**（{@code tickAll}）。
	 *
	 * @return true = 真的入队了；false = 弹夹是空的（已经转成装填）
	 */
	private static boolean enqueueShot(ServerPlayerEntity player, PState st, long now) {
		GunDefinition definition = TkGun.definition(player);
		int capacity = TkGun.magazineCapacity(definition, st.deployed);
		if (activeMag(st) >= capacity) {
			// 当前模式的弹匣已经空了。
			// ⚠️ 2026-10-17 用户："在任何状态下空弹匣不会自动装填" —— 所以**扣扳机不再触发装填**，
			//    只响一声空仓 + 提示按 F。
			playSound(player, emptySound(player), 0.5F, 1.3F);
			TkGunTexts.say(player, TkGunTexts.MAG_EMPTY, true);
			return false;
		}
		String ammoId = st.deployed
				? com.tk.gun.item.GunAmmoData.selectedAmmoId(player)
				: st.magAmmo;
		ItemStack ammoStack = st.deployed
				? com.tk.gun.item.GunAmmoData.selectedAmmo(player).copyWithCount(1)
				: st.magAmmoStack.copyWithCount(1);
		if (st.deployed && !com.tk.gun.item.GunAmmoData.consumeExpected(player, ammoId, 1)) {
			playSound(player, emptySound(player), 0.5F, 1.3F);
			return false;
		}
		int shotIndex;
		if (st.deployed) {
			st.focusShots++;
			shotIndex = st.focusShots;
		} else {
			st.mag++;
			shotIndex = st.mag;
			persistHipMagazine(player, st);
		}
		st.shotQueue.add(Pending.shot(shotIndex, ammoId, ammoStack, st.deployed));
		st.shotSeq++;
		// 节奏：专注里**每发递减 0.25 秒**（用户 2026-10-16），下限 FOCUS_CYCLE_MIN；腰射固定 20 tick
		st.shotCycle = st.deployed
				? definition.focusCycleTicks(st.focusRamp)
				: definition.hipShotCycleTicks();
		if (st.deployed && isMoltenTridentAmmo(ammoId)) {
			st.shotCycle *= 2;                     // 蹲射连射间隔减慢一倍
		}
		if (st.deployed && isGrapeshotAmmo(ammoId)) {
			st.shotCycle = TkGun.grapeshotFocusCycleTicks(definition, st.focusRamp);
		}
		if (st.deployed && isRoseQuartzAmmo(ammoId)) {
			st.shotCycle = TkGun.roseQuartzFocusCycleTicks(st.focusRamp);
		}
		TkGun.LOGGER.info("[mechaniciancombat] 入队弹夹第 {} 发（动画 {}，队列 {} 件，节奏 {} tick/发，专注={} ramp={}）玩家={}",
				shotIndex, TkGun.shotAnimation(shotIndex), st.shotQueue.size(), st.shotCycle, st.deployed,
				st.focusRamp, player.getName().getString());
		st.lastShotAt = now;
		if (PROBE_NEXT_SHOT) {
			st.probeShot = true;
			PROBE_NEXT_SHOT = false;
		}
		return true;
	}

	/** 主动装填：从当前弹仓消耗对应弹药并播放 reload；空弹匣不会自动触发。 */
	/** Focus reload also consumes and loads one complete hip-fire magazine. */
	private static boolean reloadHipMagazineDuringFocus(ServerPlayerEntity player, PState st,
													   String focusAmmoId) {
		int capacity = TkGun.magazineCapacity(player, false);
		boolean sameAmmo = focusAmmoId.equals(st.magAmmo);
		int needed = sameAmmo ? st.mag : capacity;
		if (needed <= 0) {
			return true;
		}
		ItemStack selectedStack =
				com.tk.gun.item.GunAmmoData.selectedAmmo(player).copyWithCount(1);
		if (selectedStack.isEmpty()
				|| !com.tk.gun.item.GunAmmoData.consumeExpected(player, focusAmmoId, needed)) {
			return false;
		}
		if (!sameAmmo) {
			int refundAmount = Math.max(0, capacity - st.mag);
			ItemStack oldTemplate = st.magAmmoStack;
			if (oldTemplate.isEmpty() && !st.magAmmo.isEmpty()) {
				oldTemplate = com.tk.gun.item.GunAmmoData.stackForId(st.magAmmo);
			}
			if (refundAmount > 0
					&& (oldTemplate.isEmpty()
					|| !com.tk.gun.item.GunAmmoData.refund(player, oldTemplate, refundAmount))) {
				com.tk.gun.item.GunAmmoData.refund(player, selectedStack, needed);
				return false;
			}
			st.magExplosive = com.tk.gun.item.GunAmmoData.selectedIsExplosive(player);
			st.magAmmo = focusAmmoId;
		}
		st.mag = 0;
		st.magAmmoStack = selectedStack;
		persistHipMagazine(player, st, true);
		return true;
	}

	public static void reload(ServerPlayerEntity player) {
		if (TkGun.isMeleeWeapon(player)) {
			return;
		}
		PState st = state(player);
		if (ensureMagazineLoaded(player, st)) {
			rebroadcast(player);
		}
		long now = player.getWorld().getTime();
		if (now < st.reloadUntil) {
			return;                                    // 已经在装填了
		}
		if (!st.deployed) {
			int hipCapacity = TkGun.magazineCapacity(player, false);
			int loadedRemaining = Math.max(0, hipCapacity - st.mag);
			String selectedId = com.tk.gun.item.GunAmmoData.selectedAmmoId(player);
			ItemStack selectedStack =
					com.tk.gun.item.GunAmmoData.selectedAmmo(player).copyWithCount(1);
			if (selectedId.isEmpty()) {
				playSound(player, emptySound(player), 0.5F, 1.3F);
				return;
			}
			boolean sameAmmo = !st.magAmmo.isEmpty() && st.magAmmo.equals(selectedId);
			if (sameAmmo && loadedRemaining >= hipCapacity) {
				return;                                // full magazine, same ammo: no-op
			}
			int needed = sameAmmo ? st.mag : hipCapacity;
			if (needed <= 0
					|| !com.tk.gun.item.GunAmmoData.consumeExpected(player, selectedId, needed)) {
				playSound(player, emptySound(player), 0.5F, 1.3F);
				return;
			}
			if (!sameAmmo) {
				int refundAmount = st.magAmmo.isEmpty() ? 0 : loadedRemaining;
				ItemStack oldTemplate = st.magAmmoStack;
				if (oldTemplate.isEmpty() && !st.magAmmo.isEmpty()) {
					oldTemplate = com.tk.gun.item.GunAmmoData.stackForId(st.magAmmo);
				}
				if (refundAmount > 0
						&& (oldTemplate.isEmpty()
						|| !com.tk.gun.item.GunAmmoData.refund(player, oldTemplate, refundAmount))) {
					// Roll back the new rounds if the old rounds cannot be returned.
					com.tk.gun.item.GunAmmoData.refund(player, selectedStack, needed);
					playSound(player, emptySound(player), 0.5F, 1.3F);
					TkGun.LOGGER.warn("[mechaniciancombat] 换弹取消：弹仓没有空间返还旧弹 {} 发 玩家={}",
							refundAmount, player.getName().getString());
					return;
				}
				st.magExplosive = com.tk.gun.item.GunAmmoData.selectedIsExplosive(player);
				st.magAmmo = selectedId;
			}
			st.magAmmoStack = selectedStack;
		} else {
			String focusAmmoId = com.tk.gun.item.GunAmmoData.selectedAmmoId(player);
			if (focusAmmoId.isEmpty()
					|| !reloadHipMagazineDuringFocus(player, st, focusAmmoId)) {
				playSound(player, emptySound(player), 0.5F, 1.3F);
				return;
			}
			st.focusShots = 0;
			st.shotIndex = 1;
		}
		int reloadTicks = TkGun.reloadTicks(player);
		boolean veritasReload = isVeritasMainHand(player);
		st.mag = 0;
		st.reloadUntil = now + reloadTicks;
		st.lastShotAt = now;
		st.boltAt = now + reloadTicks;          // 装填完才允许开火（boltAt 到点还会补一声"上膛"）
		if (veritasReload) {
			st.reloadAuxSoundAt = 0;
			st.reloadClickAt = 0;
			st.meleePlayedSoundCues.clear();
		} else {
			// v4 素材（2026-10-16）给了两段真·换弹声：`换弹.ogg`（插弹夹）+ `换弹2.ogg`（弹夹到位）。
			// 作者在 `reload` 动画里把这两声埋在 0.111s / 0.833s，这里按同样的节奏放（1 tick = 0.05s）——
			// 服务端放的附近所有人都听得见，客户端那边就不重复放了（见 BowgunRig#onSoundKeyframe）。
			// 原来那两声（铁活板门 + 弩上膛）是"没有真素材时的凑合"，现在撤掉。
			playSound(player, TkGun.SND_RELOAD, 0.9F, 1.0F);
			st.reloadAuxSoundAt = now + 3;
			st.reloadClickAt = now + 17;
		}
		MinecraftServer server = player.getServer();
		if (server != null) {
			// 装填动作 = 作者的换弹动画 `reload`（破垒重炮/静谧风暴 1.67s，枢德之裁专属 1.5s）。
			// 架着枪时播完接着走"保持尾针"（AIM_HOLD，见 tickAll 的状态到期分支）；
			// 没架枪时播完回 IDLE。
			setState(server, player, TkGun.State.RELOAD, reloadTicks);
		}
		if (veritasReload) {
			playMeleeAnimationSounds(player, st, "reload", 0.0D);
		}
		persistHipMagazine(player, st);
		TkGun.LOGGER.info("[mechaniciancombat] 装填 {} tick（弹夹回满 {} 发，deployed={}）玩家={}",
				reloadTicks, TkGun.magazineCapacity(player, st.deployed), st.deployed,
				player.getName().getString());
	}

	/**
	 * 连发节奏机：队列里还有事就逐件来 —— 每一件都重新广播 FIRE（带它自己的 {@code shotIndex}，
	 * 客户端据此把**那一段**射击动画从头播一遍）：
	 * 隔 {@link TkGun#ATTACK_FRAME_TICKS} tick 到**出伤帧**才出膛，再隔
	 * {@link TkGun#SHOT_CYCLE_TICKS} 处理下一件。
	 */
	private static void tickShots(ServerPlayerEntity player, PState st, long now) {
		// **枪已离手 → 这一 tick 一发都不许出膛**（用户 2026-10-17："切换物品后仍然有子弹射出"）：
		// 腰射的预输入队列在 `tickAll` 里会被清掉，这里再加一道，保证它不会赶在清队列之前补射出去。
		if (!TkGun.holdingGun(player)) {
			return;
		}
		if (st.shotAnimating) {
			if (now >= st.shotReleaseAt) {
				st.shotAnimating = false;
				Pending p = st.shotQueue.poll();
				if (p != null) {
					releaseShot(player.getServer(), player, st, p);
					// Cadence is measured from shot start. Anchoring it to the release
					// tick would add ATTACK_FRAME_TICKS to every requested interval.
					st.shotCycleAt = st.shootStartTick + st.shotCycle;
				}
			}
			return;
		}
		if (!st.shotQueue.isEmpty() && now >= st.shotCycleAt && now >= st.boltAt
				&& st.state != TkGun.State.OVERHEAT) {
			Pending p = st.shotQueue.peek();
			if (p == null) {
				return;
			}
			st.shotAnimating = true;
			st.shootStartTick = now;
			st.shotIndex = p.shotIndex;
			// 当前模式的最后一发：播放卸匣声并进入对应收尾逻辑。
			if (p.shotIndex >= TkGun.magazineCapacity(player, true)) {
				playSound(player, TkGun.SND_MAG, 0.85F, 1.0F);
			}
			st.shotReleaseAt = now + TkGun.ATTACK_FRAME_TICKS;
			if (st.probeShot) {
				TkGun.LOGGER.info("[mechaniciancombat] 开火起手 tick={} 动画={}（队列 {} 件，弹药等出伤帧 +{} tick）",
						now, TkGun.shotAnimation(p.shotIndex), st.shotQueue.size(), TkGun.ATTACK_FRAME_TICKS);
			}
			setState(player.getServer(), player, TkGun.State.FIRE,
					TkGun.definition(player).fireTicks());
		}
	}

	/**
	 * 调试/验收用：一次把 n 发塞进连发队列。
	 * 正常左键每 tick 只认一次（防连点重复触发），所以"排队"这条得靠这个命令来验：
	 * 入队 n 发后，日志里应该是 n 组「开火起手 → 攻击帧出膛」，彼此间隔 {@link TkGun#SHOT_CYCLE_TICKS} tick。
	 *
	 * <p>该命令会在当前弹匣容量用完后继续填充队列，以便压测连射节奏和过热；正常游戏流程仍要求主动装填。
	 */
	public static int queueShots(ServerPlayerEntity player, int n) {
		PState st = state(player);
		long now = player.getWorld().getTime();
		int added = 0;
		for (int i = 0; i < n && st.shotQueue.size() < TkGun.SHOT_QUEUE_MAX; i++) {
			if (now < st.overheatUntil) {
				break;
			}
			int capacity = TkGun.magazineCapacity(player, st.deployed);
			if (activeMag(st) >= capacity) {
				if (st.deployed) {
					st.focusShots = 0;
				} else {
					st.mag = 0;
				}
			}
			int shotIndex;
			if (st.deployed) {
				st.focusShots++;
				shotIndex = st.focusShots;
			} else {
				st.mag++;
				shotIndex = st.mag;
			}
			st.shotQueue.add(Pending.shot(shotIndex,
					com.tk.gun.item.GunAmmoData.selectedAmmoId(player),
					com.tk.gun.item.GunAmmoData.selectedAmmo(player).copyWithCount(1),
					st.deployed));
			st.shotSeq++;
			added++;
		}
		st.lastShotAt = now;
		if (added > 0) {
			st.probeShot = true;
			TkGun.LOGGER.info("[mechaniciancombat] 一次入队 {} 件（队列 {} 件，节奏 {} tick/发，弹夹 {}/{}）",
					added, st.shotQueue.size(), TkGun.definition(player).hipShotCycleTicks(),
					activeMag(st), TkGun.magazineCapacity(player, st.deployed));
		}
		return added;
	}

	/** 出伤帧到点：弹药真正出膛 + 枪口特效 + 炮声 + 热量/连射结算。 */
	private static void releaseShot(MinecraftServer server, ServerPlayerEntity player, PState st, Pending p) {
		if (p == null) {
			return;
		}
		long now = player.getWorld().getTime();
		if (st.probeShot) {
			st.probeShot = false;
			TkGun.LOGGER.info("[mechaniciancombat] 出伤帧到点 tick={} → 弹夹第 {} 发射出（动画 {}，起手 tick={}，差 {} tick）",
					now, p.shotIndex, TkGun.shotAnimation(p.shotIndex), st.shootStartTick,
					now - st.shootStartTick);
		}

		// —— 专注里的"越打越快/越打越疼"（2026-10-15 用户要的）——
		// ⚠️ **腰射（没进专注）完全不涨热、也不会过热**（用户："相当于站立射击的时候是不会过热的"）：
		//    那种情况下 ramp 归零、伤害倍率 1.0、节奏固定 SHOT_CYCLE_TICKS。
		boolean focus = st.deployed;
		float damageMult = 1.0F;
		if (focus) {
			st.focusRamp = (now <= st.focusWindowUntil) ? st.focusRamp + 1 : 1;
			st.focusWindowUntil = now + TkGun.COMBO_WINDOW;
			damageMult = Math.min(TkGun.FOCUS_DAMAGE_MAX,
					TkGun.FOCUS_DAMAGE_START + (st.focusRamp - 1) * TkGun.FOCUS_DAMAGE_STEP);
		} else {
			st.focusRamp = 0;
		}
		Vec3d shotMuzzle = fireOnce(
				player, st, damageMult, p.ammo, p.ammoStack);

		// 拉栓时长：专注里若当前节奏比拉栓还快（射速递减到 0.25s 一发），拉栓不能成为瓶颈，
		// 所以专注里取 min(拉栓, 当前节奏) —— 否则"每发间隔 -0.25s"会被 8 tick 的拉栓卡住（2026-10-16）。
		st.boltAt = now + (focus ? Math.min(TkGun.BOLT_TICKS, st.shotCycle) : TkGun.BOLT_TICKS);
		playShotSound(player, st.focusRamp, p.ammo, shotMuzzle);
		// 专注模式打出弹匣最后一发时进入过热。
		// 进过热会清掉连发队列、把 deployed 复位，并按规则挂上"缓慢 10"。
		if (focus && p.shotIndex >= TkGun.magazineCapacity(player, true)) {
			TkGun.LOGGER.info("[mechaniciancombat] 专注里打出最后一颗（第 {} 发）-> 进过热 玩家={}",
					p.shotIndex, player.getName().getString());
			startOverheat(server, player);
			return;
		}
		if (!focus) {
			return;                       // 腰射：不涨热、不算连射，打完就完事
		}
		st.heat = Math.min(TkGun.HEAT_MAX, st.heat + TkGun.HEAT_PER_SHOT);
		if (st.heat >= TkGun.HEAT_MAX * 0.75F && st.heat < TkGun.HEAT_MAX) {
			TkGunTexts.say(player, TkGunTexts.OVERHEAT_WARN, true);
		}
		rebroadcast(player);
		// 专注里连到第 N 发（或热量满）= **就在这一发的出伤帧当 tick 进过热动画**
		// （用户 2026-10-13 原话："连续射击 10 发以上，射击出伤帧会立刻触发 overheat 动画"）
		// 过热只由"专注弹匣最后一颗"触发；连射 ramp / 热量不再决定过热时机。
		int nextCycle = TkGun.definition(player).focusCycleTicks(st.focusRamp);
		if (isMoltenTridentAmmo(p.ammo)) {
			nextCycle *= 2;
		}
		if (isGrapeshotAmmo(p.ammo)) {
			nextCycle = TkGun.grapeshotFocusCycleTicks(
					TkGun.definition(player), st.focusRamp);
		}
		if (isRoseQuartzAmmo(p.ammo)) {
			nextCycle = TkGun.roseQuartzFocusCycleTicks(st.focusRamp);
		}
		st.shotCycle = nextCycle;
		TkGun.LOGGER.info("[mechaniciancombat] 专注第 {} 发：伤害 x{}，下一发节奏 {} tick（热 {}）玩家={}",
				st.focusRamp, Math.round(damageMult * 100) / 100.0F,
				nextCycle,
				st.heat, player.getName().getString());
	}

	/** 枪击的伤害类型（mechaniciancombat:bolt：死亡信息"被 xxx 的熔铁弩矢打穿"）。 */
	/** Runs on the tick the visible bullet reaches its impact point. */
	private static void applyBulletImpact(ServerWorld world, ServerPlayerEntity player,
										  net.minecraft.entity.Entity target, Vec3d hitPos,
										  boolean hitSomething,
										  ProjectileShotProfile profile, Vec3d dir) {
		applyBulletImpact(world, player, target, hitPos, hitSomething, profile, dir, false);
	}

	private static void applyBulletImpact(ServerWorld world, ServerPlayerEntity player,
										  net.minecraft.entity.Entity target, Vec3d hitPos,
										  boolean hitSomething,
										  ProjectileShotProfile profile, Vec3d dir,
										  boolean mortarSub) {
		if (!hitSomething) {
			return;
		}
		if (target != null && (!target.isAlive()
				|| !CombatTargeting.isTargetable(target))) {
			target = null;
		}
		boolean entityDamaged = false;
		if (profile.is(ProjectileShotProfile.Kind.SCULK)) {
			// 幽匿弹：直击与范围共用 6 点无视护甲伤害，避免直击目标被结算两次。
			entityDamaged = applySonicBurst(world, player, hitPos, target, 7.2F);
		} else if (target != null && target.isAlive()) {
			if (target instanceof net.minecraft.entity.LivingEntity living) {
				if (mortarSub) {
					living.timeUntilRegen = 0;
				}
				if (profile.is(ProjectileShotProfile.Kind.CUTTING)) {
					entityDamaged |= applyCuttingDamage(living, gunDamageSource(player));
				} else {
					entityDamaged |= living.damage(gunDamageSource(player), profile.damage());
				}
				if (profile.knockback() > 0.0F) {
					living.takeKnockback(profile.knockback(),
							dir.x, dir.z);
				}
			} else {
				entityDamaged |= target.damage(gunDamageSource(player), profile.damage());
			}
		}
		if (profile.is(ProjectileShotProfile.Kind.SCULK)) {
			broadcastProjectileImpactFx(world, player, hitPos,
					com.tk.gun.net.ProjectileImpactFxPayload.Kind.SONIC_BOOM);
		} else if (profile.is(ProjectileShotProfile.Kind.EXPLOSIVE)) {
			entityDamaged |= applyExplosionDamage(
					world, player, hitPos, profile.damage(), true, mortarSub);
			broadcastProjectileImpactFx(world, player, hitPos,
					com.tk.gun.net.ProjectileImpactFxPayload.Kind
							.EXPLOSIVE_BOLT_IMPACT);
			world.spawnParticles(ParticleTypes.FLAME,
					hitPos.x, hitPos.y, hitPos.z, 14, 0.16, 0.16, 0.16, 0.08);
			world.spawnParticles(ParticleTypes.SMALL_FLAME,
					hitPos.x, hitPos.y, hitPos.z, 12, 0.2, 0.2, 0.2, 0.06);
			world.spawnParticles(ParticleTypes.CRIT,
					hitPos.x, hitPos.y, hitPos.z, 16, 0.2, 0.2, 0.2, 0.25);
			world.spawnParticles(ParticleTypes.SMOKE,
					hitPos.x, hitPos.y, hitPos.z, 10, 0.18, 0.18, 0.18, 0.05);
		} else if (profile.is(ProjectileShotProfile.Kind.CUTTING)) {
			// 切割弹同样带 3×3×3 范围伤害；数值与爆破弹一致（直伤 8 的 75% = 6 点）。
			entityDamaged |= applyExplosionDamage(
					world, player, hitPos, profile.damage(), false, mortarSub);
			broadcastProjectileImpactFx(world, player, hitPos,
					com.tk.gun.net.ProjectileImpactFxPayload.Kind
							.CUTTING_EXPLO);
		} else if (profile.is(ProjectileShotProfile.Kind.ROSE_QUARTZ)) {
			broadcastProjectileImpactFx(world, player, hitPos,
					com.tk.gun.net.ProjectileImpactFxPayload.Kind
							.ROSE_QUARTZ_IMPACT);
		}
		boolean confirmedHit = entityDamaged || target != null;
		if (profile.is(ProjectileShotProfile.Kind.ROSE_QUARTZ)) {
			if (confirmedHit) {
				world.playSound(player,
						net.minecraft.util.math.BlockPos.ofFloored(hitPos),
						net.minecraft.sound.SoundEvent.of(TkGun.SND_ROSE_QUARTZ_HIT),
						SoundCategory.MASTER, 1.0F, 1.0F);
				sendHitConfirmation(player, true,
						TkGun.SND_ROSE_QUARTZ_HIT, 1.0F, 1.0F);
			} else {
				world.playSound(null,
						net.minecraft.util.math.BlockPos.ofFloored(hitPos),
						net.minecraft.sound.SoundEvent.of(TkGun.SND_ROSE_QUARTZ_HIT),
						SoundCategory.MASTER, 1.0F, 1.0F);
				sendHitConfirmation(player, true, null, 0.0F, 1.0F);
			}
		} else if (confirmedHit) {
			// Non-positional hit confirmation directly at the shooter so long-range
			// and AoE/mortar hits always confirm audibly regardless of distance.
			sendHitConfirmation(player, true,
					SoundEvents.ITEM_TRIDENT_HIT.getId(), 1.0F, 2.0F);
			Identifier effectSound =
					profile.is(ProjectileShotProfile.Kind.SCULK)
							? TkGun.SND_SONIC_BOOM
							: (profile.is(ProjectileShotProfile.Kind.EXPLOSIVE)
									? TkGun.SND_EXPLOSION1
									: (profile.is(ProjectileShotProfile.Kind.CUTTING)
											? TkGun.SND_CUTTING1 : null));
			if (effectSound != null) {
				world.playSound(null,
						net.minecraft.util.math.BlockPos.ofFloored(
								hitPos.x, hitPos.y, hitPos.z),
						net.minecraft.sound.SoundEvent.of(effectSound),
						SoundCategory.MASTER, 1.0F, 1.0F);
			}
		} else {
			Identifier impactSound =
					profile.is(ProjectileShotProfile.Kind.SCULK)
							? TkGun.SND_SONIC_BOOM
							: (profile.is(ProjectileShotProfile.Kind.EXPLOSIVE)
									? TkGun.SND_EXPLOSION1
									: (profile.is(ProjectileShotProfile.Kind.CUTTING)
											? TkGun.SND_CUTTING1
											: TkGun.SND_IMPACT));
			world.playSound(null,
					net.minecraft.util.math.BlockPos.ofFloored(hitPos.x, hitPos.y, hitPos.z),
					net.minecraft.sound.SoundEvent.of(impactSound),
					SoundCategory.MASTER, 1.0F, 1.0F);
			sendHitConfirmation(player, true, null, 0.0F, 1.0F);
		}
	}

	/** Cutting rounds deal three independent hits: iron sword (6), then 3, then 1.5. */
	private static boolean applyCuttingDamage(net.minecraft.entity.LivingEntity target,
										   net.minecraft.entity.damage.DamageSource source) {
		float[] hits = {7.2F, 3.6F, 1.8F};
		boolean damaged = false;
		for (float amount : hits) {
			if (!target.isAlive()) {
				break;
			}
			target.timeUntilRegen = 0;
			damaged |= target.damage(source, amount);
		}
		return damaged;
	}

	/** Explosive and cutting rounds damage surrounding living entities in a 3x3x3 area. */
	private static boolean applyExplosionDamage(ServerWorld world, ServerPlayerEntity player,
											 Vec3d center, float damage, boolean knockback,
											 boolean clearInvuln) {
		net.minecraft.util.math.Box area = new net.minecraft.util.math.Box(
				center.add(-1.5D, -1.5D, -1.5D),
				center.add(1.5D, 1.5D, 1.5D));
		net.minecraft.entity.damage.DamageSource source = gunDamageSource(player);
		float splashDamage = damage * 0.75F;
		boolean damaged = false;
		for (net.minecraft.entity.LivingEntity living : world.getEntitiesByClass(
				net.minecraft.entity.LivingEntity.class, area,
				e -> e != player && e.isAlive() && !e.isSpectator() && e.canHit()
						&& CombatTargeting.isTargetable(e))) {
			Vec3d away = living.getPos().subtract(center);
			if (clearInvuln) {
				living.timeUntilRegen = 0;
			}
			damaged |= living.damage(source, splashDamage);
			if (knockback) {
				living.takeKnockback(0.45D, away.x, away.z);
			}
		}
		return damaged;
	}

	/**
	 * 幽匿弹音爆：以命中点为中心，3 格直径球体内所有生物受到 6 点无视护甲伤害。
	 * 所有受影响目标只受到伤害，不再附加击退或上挑。
	 */
	private static boolean applySonicBurst(ServerWorld world, ServerPlayerEntity player,
										Vec3d center, net.minecraft.entity.Entity direct, float damage) {
		net.minecraft.util.math.Box area = new net.minecraft.util.math.Box(
				center.add(-1.5D, -1.5D, -1.5D), center.add(1.5D, 1.5D, 1.5D));
		net.minecraft.entity.damage.DamageSource source = sonicDamageSource(player);
		java.util.Set<net.minecraft.entity.LivingEntity> affected =
				java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
		if (direct instanceof net.minecraft.entity.LivingEntity living && living.isAlive()
				&& CombatTargeting.isTargetable(living)) {
			affected.add(living);
		}
		for (net.minecraft.entity.LivingEntity living : world.getEntitiesByClass(
				net.minecraft.entity.LivingEntity.class, area,
				e -> e != player && e.isAlive() && !e.isSpectator() && e.canHit()
						&& CombatTargeting.isTargetable(e))) {
			Vec3d bodyCenter = living.getBoundingBox().getCenter();
			if (bodyCenter.squaredDistanceTo(center) <= 2.25D) {
				affected.add(living);
			}
		}
		TkGun.LOGGER.info("[mechaniciancombat] 幽匿弹音爆：中心=({}, {}, {}) 直击生物={} 影响生物={}",
				round3(center.x), round3(center.y), round3(center.z),
				direct instanceof net.minecraft.entity.LivingEntity, affected.size());
		boolean damaged = false;
		for (net.minecraft.entity.LivingEntity living : affected) {
			living.timeUntilRegen = 0;
			damaged |= living.damage(source, damage);
			if (!living.isAlive()) {
				continue;
			}
		}
		return damaged;
	}

	/** 幽匿弹的伤害类型：mechaniciancombat:sonic 已加入 bypasses_armor / bypasses_enchantments。 */
	private static net.minecraft.entity.damage.DamageSource sonicDamageSource(ServerPlayerEntity player) {
		net.minecraft.registry.RegistryKey<net.minecraft.entity.damage.DamageType> key =
				net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.DAMAGE_TYPE,
						TkGun.id("sonic"));
		RegistryEntry<net.minecraft.entity.damage.DamageType> entry = player.getServerWorld()
				.getRegistryManager().get(net.minecraft.registry.RegistryKeys.DAMAGE_TYPE).getEntry(key)
				.map(e -> (RegistryEntry<net.minecraft.entity.damage.DamageType>) e).orElse(null);
		if (entry == null) {
			return player.getDamageSources().sonicBoom(player);
		}
		return new net.minecraft.entity.damage.DamageSource(entry, player, player);
	}

	public static net.minecraft.entity.damage.DamageSource gunDamageSource(ServerPlayerEntity player) {
		net.minecraft.registry.RegistryKey<net.minecraft.entity.damage.DamageType> key =
				net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.DAMAGE_TYPE,
						TkGun.id("bolt"));
		RegistryEntry<net.minecraft.entity.damage.DamageType> entry = player.getServerWorld()
				.getRegistryManager().get(net.minecraft.registry.RegistryKeys.DAMAGE_TYPE).getEntry(key)
				.map(e -> (RegistryEntry<net.minecraft.entity.damage.DamageType>) e).orElse(null);
		if (entry == null) {
			return player.getDamageSources().playerAttack(player);
		}
		return new net.minecraft.entity.damage.DamageSource(entry, player, player);
	}

	/**
	 * Player-attributed melee damage without vanilla directional knockback.
	 * MeleeImpactService applies the single attack-forward impulse instead.
	 */
	private static net.minecraft.entity.damage.DamageSource meleeDamageSource(
			ServerPlayerEntity player) {
		net.minecraft.registry.RegistryKey<net.minecraft.entity.damage.DamageType> key =
				net.minecraft.registry.RegistryKey.of(
						net.minecraft.registry.RegistryKeys.DAMAGE_TYPE,
						TkGun.id("melee"));
		RegistryEntry<net.minecraft.entity.damage.DamageType> entry =
				player.getServerWorld().getRegistryManager()
						.get(net.minecraft.registry.RegistryKeys.DAMAGE_TYPE)
						.getEntry(key)
						.map(e -> (RegistryEntry<
								net.minecraft.entity.damage.DamageType>) e)
						.orElse(null);
		if (entry == null) {
			TkGun.LOGGER.warn(
					"[mechaniciancombat] Missing damage type mechaniciancombat:melee; using vanilla fallback");
			return player.getDamageSources().playerAttack(player);
		}
		return new net.minecraft.entity.damage.DamageSource(
				entry, player, player);
	}

	/**
	 * **开炮声 = 素材里那一声 `枪击3.ogg`，就这一声，别的都不要。**
	 *
	 * <p>沿革：2026-10-13 我自己合成过 cannon_boom/clank/tail 三层（音色发尖发空，已删）；
	 * 2026-10-14 改回"素材枪声 + 三层原版音效（龙息火球爆 / 通用爆炸 / 铁砧落地）压音高拼的炮感"；
	 * **用户要求完全删除现有射击音效并只使用素材枪声** —— 所以那三层原版叠层、
	 * 连同旧的 `枪击.ogg`（`mechaniciancombat:gunshot`：文件 + sounds.json 条目）**全部下线**，这里只剩素材那一声。
	 * 素材的 `枪击3.ogg` 与本包里的 `gunshot3.ogg` sha1 逐字节相同
	 * （`CBB76D33916656AD77ECD04AF30D2D9F6CBD5437`），没有做任何转码。
	 *
	 * <p>{@code ramp} 参数留着是为了不改进队侧那几处调用点；现在已经不分单发/连射了。
	 */
	private static void playShotSound(ServerPlayerEntity player, int ramp,
			String ammoId, Vec3d muzzle) {
		// 无论单发还是专注连射，统一播放素材 `枪击3.ogg`。
		String path = "";
		try {
			path = net.minecraft.util.Identifier.tryParse(ammoId).getPath();
		} catch (RuntimeException ignored) {
		}
		Identifier shot = switch (path) {
			case "bolt" -> TkGun.SND_BOLT_FIRE;
			case "cutting_bolt" -> TkGun.SND_CUTTING_BOLT_FIRE;
			case "sculk_bolt" -> TkGun.SND_SCULK_BOLT_FIRE;
			case "explosive_bolt" -> TkGun.SND_EXPLOSIVE_BOLT_FIRE;
			case "rose_quartz_bolt" -> TkGun.SND_ROSE_QUARTZ_BOLT_FIRE;
			case "armor_piercing_bolt" -> TkGun.SND_ARMOR_PIERCING_BOLT_FIRE;
			default -> TkGun.SND_SHOT3;
		};
		player.getServerWorld().playSound(null,
				muzzle.x, muzzle.y, muzzle.z,
				SoundEvent.of(shot), SoundCategory.PLAYERS, 1.26F, 1.0F);
	}

	private static void startOverheat(MinecraftServer server, ServerPlayerEntity player) {
		PState st = state(player);
		// 清掉尚未出膛的连发队列并归还对应弹药。
		clearPendingShots(player, st, "过热");
		// 过热会退出专注；清除 deployed 可避免 Overheat 结束后错误回到 AIM_HOLD。
		boolean wasDeployed = st.deployed;
		st.deployed = false;
		if (wasDeployed) {
			syncHipMagazineToSelectedFocusAmmo(player, st);
		}
		st.focusShots = 0;
		st.focusRamp = 0;              // 过热/收枪：递增曲线归零
		st.overheatUntil = player.getWorld().getTime() + TkGun.OVERHEAT_TICKS;
		st.heat = TkGun.HEAT_MAX;
		if (TkGun.definition(player).id()
				.equals(TkGun.id("veritas_et_justitia"))) {
			playSound(player, TkGun.SND_VERITAS_FOCUS_EMPTY, 1.0F, 1.0F);
		}
		// 音效：**交给 `Overheat` 自己的音效关键帧** —— 作者在那段 0.4167s 处配了 `散热.ogg`
		// （用户 2026-10-17："将专注相关的音效替换为…模型所引用的音频"）。原来这里那声即时 `vent`
		// 和一层原版灭火声（`BLOCK_FIRE_EXTINGUISH`）已删：动画到点响的那一声才对得上画面。
		TkGunTexts.say(player, TkGunTexts.OVERHEAT_START, true);
		// **过热期间也挂"缓慢 10"**（用户 2026-10-17："将缓慢效果绑定退出专注状态以及过热两种状态"）：
		// 时长 = **过热动画本身的时长**（`Overheat` 1.5s = 30 tick，见 TkGun#OVERHEAT_ANIM_TICKS）。
		// 原来错写成 100 tick（散热窗口）：动画 1.5s 就停了，人还被缓慢按在原地 3.5s。
		// 翻滚会把动画和这个效果一起打断（见 onRollStarted）。
		player.addStatusEffect(new net.minecraft.entity.effect.StatusEffectInstance(
				net.minecraft.entity.effect.StatusEffects.SLOWNESS,
				TkGun.OVERHEAT_ANIM_TICKS, TkGun.SLOW_ON_EXIT_AMPLIFIER, false, false, true));
		setState(server, player, TkGun.State.OVERHEAT, TkGun.OVERHEAT_ANIM_TICKS);
	}

	public static void startInspect(ServerPlayerEntity player) {
		MinecraftServer server = player.getServer();
		if (server == null) {
			return;
		}
		setState(server, player, TkGun.State.INSPECT, TkGun.INSPECT_TICKS);
		playSound(player, TkGun.SND_BOLT, 0.8F, 1.0F);
	}

	// ---------------------------------------------------------------- 专注（架枪）状态
	/** 熔铁矢：以满蓄力三叉戟的 2.5 格/tick 从枪口发射，附魔走真实 TridentEntity。 */
	private static void spawnMoltenTrident(ServerWorld world, ServerPlayerEntity player,
										   Vec3d muzzle, Vec3d dir, ItemStack ammoStack) {
		spawnMoltenTrident(world, player, muzzle, dir, ammoStack, false);
	}

	private static void spawnMoltenTrident(ServerWorld world, ServerPlayerEntity player,
										   Vec3d muzzle, Vec3d dir, ItemStack ammoStack,
										   boolean mortarSub) {
		spawnMoltenTrident(world, player, muzzle, dir, ammoStack,
				mortarSub, 1.0F, false);
	}

	private static void spawnMoltenTrident(ServerWorld world, ServerPlayerEntity player,
										   Vec3d muzzle, Vec3d dir, ItemStack ammoStack,
										   boolean mortarSub, float damageMultiplier,
										   boolean spScatter) {
		ItemStack stack = ammoStack == null || ammoStack.isEmpty()
				? new ItemStack(BOLT) : ammoStack.copyWithCount(1);
		com.tk.gun.entity.MoltenTridentEntity trident =
				new com.tk.gun.entity.MoltenTridentEntity(MOLTEN_TRIDENT_ENTITY, world, player, stack);
		trident.setGunFired(true);
		trident.setMortarSubProjectile(mortarSub);
		trident.setClearInvuln(mortarSub || spScatter);
		trident.setDamageMultiplier(damageMultiplier);
		float yaw = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
		float pitch = (float) Math.toDegrees(Math.atan2(-dir.y,
				Math.sqrt(dir.x * dir.x + dir.z * dir.z)));
		trident.refreshPositionAndAngles(muzzle.x, muzzle.y, muzzle.z, yaw, pitch);
		trident.prevYaw = yaw;
		trident.prevPitch = pitch;
		trident.setVelocity(dir.multiply(5.0D));
		if (spScatter) {
			trident.pickupType =
					net.minecraft.entity.projectile.PersistentProjectileEntity.PickupPermission.DISALLOWED;
		} else if (player.isInCreativeMode()) {
			trident.pickupType =
					net.minecraft.entity.projectile.PersistentProjectileEntity.PickupPermission.CREATIVE_ONLY;
		}
		boolean spawned = world.spawnEntity(trident);
		TkGun.LOGGER.info("[mechaniciancombat] 熔铁矢：spawn={} id={} 枪口=({}, {}, {}) 方向=({}, {}, {}) 附魔={}",
				spawned, trident.getId(),
				round3(muzzle.x), round3(muzzle.y), round3(muzzle.z),
				round3(dir.x), round3(dir.y), round3(dir.z), stack.hasGlint());
	}

	/**
	 * 放一颗**看得见的子弹**（2026-10-15 用户："用这个去代表那个弹丸"）：从枪口沿弹道飞，
	 * 飞够 {@code distance} 格就自己消失。伤害/爆裂粒子在 {@link #fireOnce} 里已经瞬时结算完了，
	 * 它只是"画面上飞出去的那颗"。
	 */
	private static void spawnGrapeshot(ServerWorld world, ServerPlayerEntity player,
									   Vec3d muzzle, Vec3d dir,
									   ProjectileShotProfile profile) {
		spawnGrapeshot(world, player, muzzle, dir, profile,
				TkGun.GRAPESHOT_RANGE, false);
	}

	private static void spawnGrapeshot(ServerWorld world, ServerPlayerEntity player,
									   Vec3d muzzle, Vec3d dir,
									   ProjectileShotProfile profile,
									   double effectiveRange,
									   boolean clearInvuln) {
		Vec3d forward = dir.normalize();
		Vec3d reference = Math.abs(forward.y) > 0.98D
				? new Vec3d(1.0D, 0.0D, 0.0D) : new Vec3d(0.0D, 1.0D, 0.0D);
		Vec3d right = forward.crossProduct(reference).normalize();
		Vec3d up = right.crossProduct(forward).normalize();
		double travelRange = Math.min(effectiveRange,
				grapeshotBlockDistance(world, player, muzzle, forward, effectiveRange));
		com.tk.gun.entity.GrapeshotVolley volley =
				new com.tk.gun.entity.GrapeshotVolley(
						player.getId(), muzzle, forward, right, up,
						effectiveRange, travelRange, profile.damage(), clearInvuln);

		com.tk.gun.entity.BulletEntity wave = spawnBullet(
				world, player, muzzle, forward, travelRange, profile);
		if (wave != null) {
			wave.setGrapeshotVolley(volley);
			// Immediate point-blank sweep near muzzle so enemies touching the barrel take damage on tick 0.
			wave.sweepGrapeshotInitial(world);
		}
		TkGun.LOGGER.info("[mechaniciancombat] 电浆弹：从枪口({}, {}, {}) 发射扁平电浆波，半宽 {} 格，射程 {}/{} 格，基础伤害 {}（电浆燃烧目标 {}→{}）",
				round3(muzzle.x), round3(muzzle.y), round3(muzzle.z),
				round3(TkGun.GRAPESHOT_FLAT_HALF_WIDTH), round3(travelRange), round3(effectiveRange),
				round3(profile.damage()), round3(profile.damage()),
				round3(profile.damage() * TkGun.PLASMA_BURNING_MAX_MULTIPLIER));
	}

	private static double grapeshotBlockDistance(ServerWorld world, ServerPlayerEntity player,
												 Vec3d muzzle, Vec3d dir, double maxRange) {
		Vec3d end = muzzle.add(dir.multiply(maxRange));
		net.minecraft.util.hit.BlockHitResult hit = world.raycast(
				new RaycastContext(muzzle, end, RaycastContext.ShapeType.COLLIDER,
						RaycastContext.FluidHandling.NONE, player));
		return hit.getType() == net.minecraft.util.hit.HitResult.Type.MISS
				? maxRange
				: Math.min(maxRange, muzzle.distanceTo(hit.getPos()));
	}

	private static void spawnDynamicBullet(ServerWorld world,
										   ServerPlayerEntity player,
										   Vec3d origin, Vec3d dir,
										   ProjectileShotProfile profile,
										   boolean mortarSub) {
		com.tk.gun.entity.BulletEntity bullet = spawnBullet(
				world, player, origin, dir, profile.range(), profile);
		if (bullet != null) {
			bullet.configureDynamicCollision(player, profile.entityHitRadius(),
					(target, hitPos, impactDir) -> {
						if (player.isRemoved()) {
							return;
						}
						applyBulletImpact(world, player, target, hitPos, true,
								profile, impactDir, mortarSub);
					});
			return;
		}
		ProjectileHitResolver.Hit hit = ProjectileHitResolver.resolve(
				world, player, origin, dir, profile.range(),
				profile.entityHitRadius());
		net.minecraft.util.hit.EntityHitResult entHit = hit.entityHit();
		applyBulletImpact(world, player,
				entHit == null ? null : entHit.getEntity(),
				hit.position(), hit.hitSomething(), profile, dir, mortarSub);
	}

	private static void spawnRoseQuartz(ServerWorld world, ServerPlayerEntity player,
										Vec3d muzzle, Vec3d dir,
										ProjectileShotProfile profile) {
		spawnRoseQuartz(world, player, muzzle, dir, profile, false);
	}

	private static void spawnRoseQuartz(ServerWorld world, ServerPlayerEntity player,
										Vec3d muzzle, Vec3d dir,
										ProjectileShotProfile profile,
										boolean mortarSub) {
		com.tk.gun.entity.BulletEntity projectile = spawnBullet(
				world, player, muzzle, dir, profile.range(), profile);
		if (projectile == null) {
			TkGun.LOGGER.warn("[mechaniciancombat] 玫瑰石英弹体注册不可用，本次发射取消。玩家={}",
					player.getName().getString());
			return;
		}
		projectile.configureGuidance(player, TkGun.ROSE_QUARTZ_GUIDANCE_RADIUS);
		projectile.setGuidedImpactAction((target, hitPos, impactDir) -> {
			if (player.isRemoved()) {
				return;
			}
			applyBulletImpact(world, player, target, hitPos, true,
					profile, impactDir, mortarSub);
		});
		TkGun.LOGGER.info("[mechaniciancombat] 玫瑰石英：制导半径={}格，实际碰撞结算，id={}，玩家={}",
				TkGun.ROSE_QUARTZ_GUIDANCE_RADIUS, projectile.getId(),
				player.getName().getString());
	}

	private static com.tk.gun.entity.BulletEntity spawnBullet(
			ServerWorld world, ServerPlayerEntity player, Vec3d muzzle, Vec3d dir,
			double distance, ProjectileShotProfile profile) {
		return spawnBullet(world, player, muzzle, dir, distance, profile,
				dir, 0);
	}

	private static com.tk.gun.entity.BulletEntity spawnBullet(
			ServerWorld world, ServerPlayerEntity player, Vec3d muzzle,
			Vec3d dir, double distance, ProjectileShotProfile profile,
			Vec3d steerToward, int steerTicks) {
		if (BULLET_ENTITY == null) {
			return null;
		}
		com.tk.gun.entity.BulletEntity bullet = new com.tk.gun.entity.BulletEntity(BULLET_ENTITY, world);
		bullet.setBulletStyle(profile.visualStyle());
		bullet.refreshPositionAndAngles(muzzle.x, muzzle.y, muzzle.z, player.getYaw(), player.getPitch());
		bullet.launch(dir, distance, profile.speed());
		bullet.steerVisualDirection(steerToward, steerTicks);
		world.spawnEntity(bullet);
		if (profile.visualStyle()
				!= com.tk.gun.entity.BulletEntity.STYLE_GRAPESHOT) {
		TkGun.LOGGER.info("[mechaniciancombat] 子弹实体：从({}, {}, {}) 朝({}, {}, {}) 飞 {} 格（{} tick）",
				round3(muzzle.x), round3(muzzle.y), round3(muzzle.z),
				round3(dir.x), round3(dir.y), round3(dir.z), round3(distance),
				Math.max(TkGun.BULLET_MIN_TICKS,
						(int) Math.ceil(distance / profile.speed())));
		}
		return bullet;
	}

	/**
	 * **这位玩家现在在专注（架枪）里吗**（服务端权威；客户端靠状态包的 `focus` 位镜像）。
	 */
	public static boolean focused(ServerPlayerEntity player) {
		PState st = state(player);
		return st.deployed && TkGun.holdingGun(player);
	}

	/**
	 * 切换专注模式。按 Z 或调用本方法：未专注时进入对应的 AIM 状态，已专注时播放 Focus_over 退出。
	 * 专注期间移动、跳跃及大部分热键被屏蔽；过热时无法进入。
	 *
	 * @return true = 本次进入专注；false = 本次退出或被拒绝
	 */
	private static void clearDodgeCooldownsForFocus(PState st) {
		st.fallbackRollReadyAt = 0;
		st.dodgeLockUntil = 0;
		st.dodgeBlockUntil = 0;
		st.lastDodgeAt = 0;
		st.lastDodgeKind = 0;
		st.rollFallbackPending = false;
		st.rollFallbackAt = 0;
		st.rollInputAccepted = false;
	}

	/** A successful Silent Storm landing refreshes the next manual dodge. */
	private static void completeDodgeCooldownAfterSkillJump(PState st) {
		st.fallbackRollReadyAt = 0;
		st.dodgeLockUntil = 0;
		st.dodgeBlockUntil = 0;
		st.lastDodgeAt = 0;
		st.lastDodgeKind = 0;
		st.rollFallbackPending = false;
		st.rollFallbackAt = 0;
		st.rollInputAccepted = false;
		st.dodgeFocusQueued = false;
		st.dodgeFocusQueuedAt = 0;
	}

	/**
	 * Basic-combat acceleration is condition-driven instead of timer-driven.
	 * Starting a melee attack, changing weapons or moving backward ends the
	 * reward. The sword still ends at standstill; the hammer keeps it so the
	 * authored idle-gallop state can remain active while stationary.
	 */
	/** 动能剑闪避冲刺停顿宽限（tick）：避免换向松键或瞬时碰撞卡顿 1~3 tick 直接打断冲刺。 */
	private static final long KINETIC_SWORD_DODGE_IDLE_GRACE_TICKS = 4L;

	private static void tickKineticSwordDodgeBoost(ServerPlayerEntity player,
			PState st, long now) {
		if (!st.kineticSwordDodgeBoost) {
			return;
		}
		boolean holdingConditionWeapon =
				TkGun.isBasicCombatWeapon(player);
		String heldId = holdingConditionWeapon
				? TkGun.definition(player).id().toString() : "";
		if (!holdingConditionWeapon
				|| !heldId.equals(st.conditionDodgeWeapon)
				|| st.state == TkGun.State.MELEE) {
			stopKineticSwordDodgeBoost(player, st, "attack or weapon change");
			return;
		}
		if (st.state == TkGun.State.ROLL || st.state == TkGun.State.ROLL_TO_IDLE
				|| st.state == TkGun.State.ROLL_TO_RUN
				|| st.state == TkGun.State.SLIDE
				|| st.state == TkGun.State.SLIDE_READY
				|| st.state == TkGun.State.SKILL_JUMP) {
			st.meleeDodgeIdleSince = 0L;
			return;
		}
		// 动能剑与雷霆战锤统一按客户端后退键意图判停，防止水流或实体挤压产生短暂反向速度时误断冲刺。
		if (st.kineticSwordBackwardInput) {
			stopKineticSwordDodgeBoost(player, st, "backward movement input");
			return;
		}
		boolean moving = TkGun.isKineticSword(player)
				&& st.kineticSwordMoveInput
				|| player.getVelocity().horizontalLength() > 0.03D
				|| now <= st.basicCombatJumpBufferUntil;
		if (!moving && TkGun.isKineticSword(player)) {
			if (st.meleeDodgeIdleSince <= 0L) {
				st.meleeDodgeIdleSince = now;
			} else if (now - st.meleeDodgeIdleSince >= KINETIC_SWORD_DODGE_IDLE_GRACE_TICKS) {
				stopKineticSwordDodgeBoost(player, st, "standstill");
			}
		} else {
			st.meleeDodgeIdleSince = 0L;
		}
	}

	private static void stopKineticSwordDodgeBoost(ServerPlayerEntity player,
			PState st, String reason) {
		if (!st.kineticSwordDodgeBoost) {
			return;
		}
		st.kineticSwordDodgeBoost = false;
		st.conditionDodgeWeapon = "";
		st.meleeDodgeIdleSince = 0L;
		player.setSprinting(false);
		GunStateMachine.clearDash(player);
		TkGun.LOGGER.info(
				"[mechaniciancombat] Melee dodge boost ended ({}) player={}",
				reason, player.getName().getString());
		rebroadcast(player);
	}

	private static void startGunJumpAction(ServerPlayerEntity player) {
		if (!TkGun.holdingGun(player)) {
			return;
		}
		Identifier gunId = TkGun.definition(player).id();
		if (TkGun.isBasicCombatWeapon(player)) {
			startBasicCombatWeaponJump(player);
		} else if (TkGun.isMeleeWeapon(player)) {
			return;
		} else if (gunId.equals(TkGun.id("abyssal_ancient_cannon"))) {
			startSkillJump(player);
		} else if (gunId.equals(TkGun.id("bowgun"))) {
			handleFortressMortarToggle(player);
		}
	}

	private static boolean canBasicCombatJumpFromState(TkGun.State state) {
		return state == TkGun.State.IDLE
				|| state == TkGun.State.RUN
				|| state == TkGun.State.ROLL_TO_IDLE
				|| state == TkGun.State.ROLL_TO_RUN;
	}

	private static boolean canSilentStormJumpFromState(TkGun.State state) {
		return state == TkGun.State.IDLE
				|| state == TkGun.State.EQUIP
				|| state == TkGun.State.FIRE
				|| state == TkGun.State.RUN
				|| state == TkGun.State.ROLL_TO_IDLE
				|| state == TkGun.State.ROLL_TO_RUN
				|| state == TkGun.State.SLIDE
				|| state == TkGun.State.SLIDE_READY
				|| state == TkGun.State.SLIDE_TO_IDLE
				|| state == TkGun.State.SLIDE_TO_RUN;
	}

	private static void handleGunJumpInput(ServerPlayerEntity player,
			boolean held) {
		PState st = state(player);
		if (TkGun.holdingGun(player) && TkGun.isBasicCombatWeapon(player)) {
			st.basicCombatJumpKeyHeld = held;
		}
		if (TkGun.holdingGun(player) && isVeritasMainHand(player)) {
			st.veritasSpJumpHeld = held;
			if (held && st.state == TkGun.State.MELEE) {
				if (st.meleeReturning && st.meleeSpLoadPhase) {
					st.veritasSpQueued = true;
				} else if (!st.meleeReturning
						&& st.veritasSpShotsFired < TkGun.VERITAS_SP_MAX_SHOTS) {
					if (TkGun.isVeritasSpWindupStep(st.meleeCombo)
							|| TkGun.isVeritasSpReadyEndStep(st.meleeCombo)) {
						st.veritasSpQueued = true;
					} else if (st.meleeCombo == TkGun.MELEE_STEP_ATK_SP_CHAIN) {
						long now = player.getWorld().getTime();
						long elapsed = now - st.stateStarted;
						if (elapsed <= TkGun.MELEE_ATK_SP_CANCEL_WINDOW_TICKS
								&& hasVeritasSpAmmo(player, st)) {
							if (st.meleeHitDone) {
								// Late tap inside 0.20 s post-fire window: cancel follow-through
								// into another ATK_SP_chain (smooth 2-tick blend + full authored tail).
								beginVeritasSpShot(player, st, now,
										TkGun.MELEE_STEP_ATK_SP_CHAIN);
							} else {
								st.veritasSpQueued = true;
							}
						}
					}
				}
			}
			return;
		}
		if (held) {
			if (holdingSilentStorm(player)) {
				long now = player.getWorld().getTime();
				if (st.state == TkGun.State.SKILL_JUMP) {
					handleSilentStormFallInput(player);
					return;
				}
				if (st.state == TkGun.State.FALL_ATTACK) {
					// Ignore Space during Silent Storm dive/touchdown slide so it never triggers a hop.
					return;
				}
				boolean coyote = st.silentStormLastGroundedAt > 0L
						&& now - st.silentStormLastGroundedAt
								<= TkGun.SKILL_JUMP_COYOTE_TICKS;
				boolean accelerated = now < st.dashUntil
						|| st.state == TkGun.State.SLIDE
						|| st.state == TkGun.State.SLIDE_READY;
				if (!((player.isOnGround() || coyote) && accelerated
						&& canSilentStormJumpFromState(st.state))) {
					st.silentStormJumpBufferUntil =
							now + TkGun.SKILL_JUMP_BUFFER_TICKS;
					return;
				}
				startSkillJump(player);
				return;
			}
			if (TkGun.holdingGun(player) && TkGun.isBasicCombatWeapon(player)) {
				long now = player.getWorld().getTime();
				boolean canLaunchNow = (player.isOnGround()
						|| (st.basicCombatLastGroundedAt > 0L
								&& now - st.basicCombatLastGroundedAt
										<= TkGun.BASIC_COMBAT_JUMP_COYOTE_TICKS))
						&& canBasicCombatJumpFromState(st.state);
				if (!canLaunchNow) {
					// Buffer pre-landing Space press for 4 ticks so consecutive
					// jumps chain on the exact touchdown tick.
					st.basicCombatJumpBufferUntil =
							now + TkGun.BASIC_COMBAT_JUMP_BUFFER_TICKS;
					return;
				}
			}
			startGunJumpAction(player);
			return;
		}
		if (st.state != TkGun.State.SKILL_JUMP
				|| !holdingBasicCombatWeapon(player)
				|| !st.basicCombatJumpHeld) {
			return;
		}
		st.basicCombatJumpHeld = false;
		if (st.skillJumpThrusterFlight) {
			long now = player.getWorld().getTime();
			finishBackpackSpecialThrust(player, now);
			st.skillJumpThrusterFlight = false;
			st.stateUntil = Math.max(st.stateUntil, now + 80L);
			rebroadcast(player);
			TkGun.LOGGER.info(
					"[mechaniciancombat] basic combat jump thruster released player={}",
					player.getName().getString());
			return;
		}
		// Smooth short-hop apex rounding instead of slamming downward into -0.08
		Vec3d velocity = player.getVelocity();
		if (velocity.y > 0.0D) {
			player.setVelocity(velocity.x,
					velocity.y * TkGun.BASIC_COMBAT_JUMP_RELEASE_VY_MULTIPLIER,
					velocity.z);
			player.velocityModified = true;
		}
		rebroadcast(player);
		TkGun.LOGGER.info(
				"[mechaniciancombat] basic combat jump released -> smooth apex player={}",
				player.getName().getString());
	}

	private static boolean isDodgeActionState(TkGun.State state) {
		return state == TkGun.State.ROLL || state == TkGun.State.ROLL_TO_IDLE
				|| state == TkGun.State.ROLL_TO_RUN
				|| state == TkGun.State.SLIDE || state == TkGun.State.SLIDE_READY
				|| state == TkGun.State.SLIDE_TO_IDLE
				|| state == TkGun.State.SLIDE_TO_RUN;
	}

	private static boolean holdingBowgun(ServerPlayerEntity player) {
		return TkGun.holdingGun(player)
				&& TkGun.definition(player).id().equals(TkGun.id("bowgun"));
	}

	private static void handleFortressMortarToggle(ServerPlayerEntity player) {
		if (player.getServer() == null || !player.isAlive() || !holdingBowgun(player)) {
			return;
		}
		PState st = state(player);
		if (st.state == TkGun.State.MORTAR_HOLD) {
			startMortarToFocus(player, st);
			return;
		}
		long now = player.getWorld().getTime();
		if (st.deployed
				&& (st.state == TkGun.State.AIM_HOLD || st.state == TkGun.State.FIRE)
				&& player.isOnGround()
				&& !SoulAnchorSkillService.isActive(player)
				&& now >= st.battleBannerCastUntil
				&& now >= st.hunterSpearDeployUntil) {
			startFocusToMortar(player, st);
			return;
		}
		if (st.state.isMortar() || !player.isOnGround()
				|| isEquipWindupLocked(st, now)
				|| st.deployed
				|| st.state.isAimDeploy()
				|| st.state == TkGun.State.AIM_HOLD
				|| isDodgeActionState(st.state)
				|| st.state == TkGun.State.MELEE
				|| st.state == TkGun.State.OVERHEAT
				|| st.state == TkGun.State.OVER
				|| SoulAnchorSkillService.isActive(player)
				|| now < st.battleBannerCastUntil
				|| now < st.hunterSpearDeployUntil) {
			return;
		}
		clearPendingShots(player, st, "迫击模式启动");
		player.stopUsingItem();
		player.setSprinting(false);
		player.removeStatusEffect(StatusEffects.SLOWNESS);
		st.deployed = false;
		st.focusShots = 0;
		st.focusRamp = 0;
		st.aimLockUntil = 0L;
		GunStateMachine.clearDash(player);
		st.mortarShotFired = false;
		st.mortarPendingOrigin = null;
		st.mortarPendingVelocity = null;
		st.mortarPendingTarget = null;
		st.mortarPendingAmmoId = "";
		st.mortarPendingAmmoStack = ItemStack.EMPTY;
		st.mortarSoundMask = 0;
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		Vec3d vel = player.getVelocity();
		player.setVelocity(0.0D, vel.y, 0.0D);
		player.velocityModified = true;
		setState(player.getServer(), player, TkGun.State.MORTAR_READY,
				TkGun.MORTAR_READY_TICKS);
		playSound(player, TkGun.SND_SKILL_SPARK, 2.0F, 1.0F);
		TkGun.LOGGER.info("[mechaniciancombat] 破垒重炮进入迫击模式 玩家={}",
				player.getName().getString());
	}

	/** In-place kneel morph: Focus_hold -> Focus_to_Mortar -> Mortar_hold. */
	private static void startFocusToMortar(ServerPlayerEntity player, PState st) {
		if (player.getServer() == null) {
			return;
		}
		clearPendingShots(player, st, "专注切换迫击模式");
		player.stopUsingItem();
		player.setSprinting(false);
		player.removeStatusEffect(StatusEffects.SLOWNESS);
		st.deployed = false;
		st.focusShots = 0;
		st.focusRamp = 0;
		st.aimLockUntil = 0L;
		GunStateMachine.clearDash(player);
		st.mortarShotFired = false;
		st.mortarPendingOrigin = null;
		st.mortarPendingVelocity = null;
		st.mortarPendingTarget = null;
		st.mortarPendingAmmoId = "";
		st.mortarPendingAmmoStack = ItemStack.EMPTY;
		st.mortarSoundMask = 0;
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		Vec3d vel = player.getVelocity();
		player.setVelocity(0.0D, vel.y, 0.0D);
		player.velocityModified = true;
		setState(player.getServer(), player, TkGun.State.FOCUS_TO_MORTAR,
				TkGun.MORTAR_SWITCH_TICKS);
		playSound(player, TkGun.SND_SKILL_SPARK, 1.8F, 1.08F);
		TkGun.LOGGER.info("[mechaniciancombat] 破垒重炮专注原地切换迫击模式 -> Focus_to_Mortar 玩家={}",
				player.getName().getString());
	}

	/** In-place kneel morph: Mortar_hold -> Mortar_to_Focus -> AIM_HOLD. */
	private static void startMortarToFocus(ServerPlayerEntity player, PState st) {
		if (player.getServer() == null) {
			return;
		}
		refundPendingMortarAmmo(player, st);
		st.mortarShotFired = false;
		st.mortarPendingOrigin = null;
		st.mortarPendingVelocity = null;
		st.mortarPendingTarget = null;
		st.mortarSoundMask = 0;
		st.deployed = true;
		st.focusShots = 0;
		st.focusRamp = 0;
		st.aimLockUntil = 0L;
		ensureMagazineLoaded(player, st);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		Vec3d vel = player.getVelocity();
		player.setVelocity(0.0D, vel.y, 0.0D);
		player.velocityModified = true;
		setState(player.getServer(), player, TkGun.State.MORTAR_TO_FOCUS,
				TkGun.MORTAR_SWITCH_TICKS);
		TkGun.KeyframeSound cue = TkGun.KEYFRAME_SOUNDS.get("reload");
		if (cue != null) {
			playSound(player, cue.id(), cue.volume(), cue.pitch());
		} else {
			playSound(player, TkGun.SND_HELMET_MECH3, 0.7F, 1.15F);
		}
		TkGun.LOGGER.info("[mechaniciancombat] 破垒重炮迫击原地切回专注模式 -> Mortar_to_Focus 玩家={}",
				player.getName().getString());
	}

	private static void refundPendingMortarAmmo(ServerPlayerEntity player, PState st) {
		if (!st.mortarShotFired && !st.mortarPendingAmmoStack.isEmpty()) {
			com.tk.gun.item.GunAmmoData.refund(
					player, st.lastHeldGun, st.mortarPendingAmmoStack,
					TkGun.MORTAR_AMMO_COST);
		}
		st.mortarPendingAmmoId = "";
		st.mortarPendingAmmoStack = ItemStack.EMPTY;
	}

	private static void startMortarOver(ServerPlayerEntity player, PState st) {
		if (player.getServer() == null || st.state == TkGun.State.MORTAR_OVER) {
			return;
		}
		refundPendingMortarAmmo(player, st);
		st.mortarShotFired = false;
		st.mortarPendingOrigin = null;
		st.mortarPendingVelocity = null;
		st.mortarPendingTarget = null;
		setState(player.getServer(), player, TkGun.State.MORTAR_OVER,
				TkGun.MORTAR_OVER_TICKS);
		TkGun.LOGGER.info("[mechaniciancombat] 破垒重炮退出迫击模式 -> Mortar_over 玩家={}",
				player.getName().getString());
	}

	private static void handleMortarFire(ServerPlayerEntity player, PState st,
										 com.tk.gun.net.GunFirePayload payload) {
		// 无预输入点射：仅在 MORTAR_HOLD 且当前弹仓选中弹种不少于 8 颗时接受左键开火
		if (st.state != TkGun.State.MORTAR_HOLD
				|| !holdingBowgun(player) || player.getServer() == null) {
			return;
		}
		String ammoId = com.tk.gun.item.GunAmmoData.selectedAmmoId(player);
		ItemStack ammoStack = com.tk.gun.item.GunAmmoData.selectedAmmo(player)
				.copyWithCount(1);
		if (ammoId.isEmpty() || ammoStack.isEmpty()
				|| !com.tk.gun.item.GunAmmoData.consumeExpected(
						player, ammoId, TkGun.MORTAR_AMMO_COST)) {
			playSound(player, emptySound(player), 0.5F, 1.3F);
			TkGunTexts.say(player, TkGunTexts.MAG_EMPTY, true);
			return;
		}
		ServerWorld world = player.getServerWorld();
		Vec3d origin = new Vec3d(payload.x(), payload.y(), payload.z());
		Vec3d velocity = new Vec3d(payload.dx(), payload.dy(), payload.dz());
		if (!Double.isFinite(origin.x) || !Double.isFinite(origin.y)
				|| !Double.isFinite(origin.z)
				|| origin.distanceTo(player.getPos()) > 6.0D) {
			double yawRad = Math.toRadians(player.getYaw());
			origin = player.getPos().add(-Math.sin(yawRad) * 0.65D, 1.35D,
					Math.cos(yawRad) * 0.65D);
		}
		double speed = velocity.length();
		com.tk.gun.MortarTrajectory.Result solved;
		if (!Double.isFinite(speed) || speed < 0.2D
				|| speed > com.tk.gun.MortarTrajectory.MAX_LAUNCH_SPEED + 0.3D) {
			Vec3d eye = player.getEyePos();
			Vec3d look = player.getRotationVec(1.0F);
			Vec3d target = com.tk.gun.MortarTrajectory.findAimTarget(
					world, player, eye, look);
			solved = com.tk.gun.MortarTrajectory.solve(world, player, origin, target);
			velocity = solved.launchVelocity();
		} else {
			solved = com.tk.gun.MortarTrajectory.simulate(world, player, origin, velocity);
		}
		st.mortarShotFired = false;
		st.mortarPendingOrigin = origin;
		st.mortarPendingVelocity = velocity;
		st.mortarPendingTarget = solved.hitPos();
		st.mortarPendingAmmoId = ammoId;
		st.mortarPendingAmmoStack = ammoStack;
		st.shotSeq++;
		setState(player.getServer(), player, TkGun.State.MORTAR_FIRE,
				TkGun.MORTAR_FIRE_TICKS);
		TkGun.LOGGER.info("[mechaniciancombat] 破垒重炮迫击发射 弹种={} 消耗={} 落点=({},{},{}) 玩家={}",
				ammoId, TkGun.MORTAR_AMMO_COST,
				round3(solved.hitPos().x), round3(solved.hitPos().y),
				round3(solved.hitPos().z), player.getName().getString());
	}

	private static void tickMortar(ServerPlayerEntity player, PState st, long now) {
		if (!st.state.isMortar()) {
			return;
		}
		if (!holdingBowgun(player) || !player.isAlive()) {
			refundPendingMortarAmmo(player, st);
			com.tk.gun.state.PlayerStateLifecycle.resetMortarState(st);
			setState(player.getServer(), player, TkGun.State.IDLE, 0);
			return;
		}
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		Vec3d vel = player.getVelocity();
		player.setVelocity(0.0D, vel.y, 0.0D);
		player.velocityModified = true;
		long elapsed = Math.max(0L, now - st.stateStarted);
		playMortarSounds(player, st, elapsed);
		if (st.state == TkGun.State.MORTAR_FIRE && !st.mortarShotFired
				&& elapsed >= TkGun.MORTAR_FIRE_SHOT_TICK) {
			st.mortarShotFired = true;
			spawnMortarProjectile(player, st);
		}
	}

	private static void spawnMortarProjectile(ServerPlayerEntity player, PState st) {
		if (BULLET_ENTITY == null) {
			return;
		}
		ServerWorld world = player.getServerWorld();
		Vec3d origin = st.mortarPendingOrigin;
		Vec3d launchVel = st.mortarPendingVelocity;
		Vec3d targetPos = st.mortarPendingTarget;
		String ammoId = st.mortarPendingAmmoId == null ? "" : st.mortarPendingAmmoId;
		ItemStack ammoStack = st.mortarPendingAmmoStack == null
				? ItemStack.EMPTY : st.mortarPendingAmmoStack.copyWithCount(1);
		st.mortarPendingAmmoId = "";
		st.mortarPendingAmmoStack = ItemStack.EMPTY;
		if (origin == null || launchVel == null) {
			double yawRad = Math.toRadians(player.getYaw());
			origin = player.getPos().add(-Math.sin(yawRad) * 0.65D, 1.35D,
					Math.cos(yawRad) * 0.65D);
			Vec3d target = com.tk.gun.MortarTrajectory.findAimTarget(
					world, player, player.getEyePos(), player.getRotationVec(1.0F));
			com.tk.gun.MortarTrajectory.Result solved =
					com.tk.gun.MortarTrajectory.solve(world, player, origin, target);
			launchVel = solved.launchVelocity();
			targetPos = solved.hitPos();
		} else if (targetPos == null) {
			targetPos = com.tk.gun.MortarTrajectory.simulate(
					world, player, origin, launchVel).hitPos();
		}
		MeleeImpactService.sendGunShotShake(player);
		com.tk.gun.entity.BulletEntity shell = BULLET_ENTITY.create(world);
		if (shell == null) {
			return;
		}
		shell.refreshPositionAndAngles(origin.x, origin.y, origin.z,
				player.getYaw(), player.getPitch());
		shell.configureMortar(player, launchVel, targetPos,
				(target, burstPos, burstDir) -> detonateMortarAirburst(
						world, player, burstPos, burstDir, ammoId, ammoStack));
		world.spawnEntity(shell);
		world.spawnParticles(ParticleTypes.FLAME,
				origin.x, origin.y, origin.z, 8, 0.12D, 0.12D, 0.12D, 0.06D);
		world.spawnParticles(ParticleTypes.SMOKE,
				origin.x, origin.y, origin.z, 6, 0.14D, 0.14D, 0.14D, 0.04D);
	}

	/**
	 * Airbursts the mortar shell ~5 blocks before landing using the mortar.gif
	 * particle and scatters 8 rounds of the consumed ammo in a 45-degree cone.
	 */
	private static void detonateMortarAirburst(ServerWorld world,
											   ServerPlayerEntity player,
											   Vec3d burstPos,
											   Vec3d burstDir,
											   String ammoId,
											   ItemStack ammoStack) {
		world.spawnParticles(TkGunParticles.MORTAR_AIRBURST,
				burstPos.x, burstPos.y, burstPos.z, 1,
				0.0D, 0.0D, 0.0D, 0.0D);
		world.playSound(null,
				net.minecraft.util.math.BlockPos.ofFloored(
						burstPos.x, burstPos.y, burstPos.z),
				SoundEvent.of(TkGun.SND_EXPLOSION1),
				SoundCategory.PLAYERS, 1.8F, 1.05F);
		if (player == null || player.isRemoved()) {
			return;
		}
		Vec3d forward = burstDir.lengthSquared() < 1.0E-6D
				? new Vec3d(0.0D, -1.0D, 0.0D) : burstDir.normalize();
		Vec3d reference = Math.abs(forward.y) > 0.98D
				? new Vec3d(1.0D, 0.0D, 0.0D) : new Vec3d(0.0D, 1.0D, 0.0D);
		Vec3d right = forward.crossProduct(reference).normalize();
		Vec3d up = right.crossProduct(forward).normalize();
		double maxTan = Math.tan(Math.toRadians(TkGun.MORTAR_SCATTER_CONE_HALF_DEG));
		ProjectileShotProfile profile = ProjectileShotProfile.create(
				ammoId, rangedDamage(player), 1.0F);
		int count = TkGun.MORTAR_AMMO_COST;
		double sectorAngle = Math.PI * 2.0D / count;
		double baseRotation = player.getRandom().nextDouble() * Math.PI * 2.0D;
		for (int i = 0; i < count; i++) {
			double angle = baseRotation
					+ (i + 0.5D) * sectorAngle
					+ (player.getRandom().nextDouble() - 0.5D) * sectorAngle * 0.35D;
			int radialBand = Math.floorMod(i * 3, count);
			double areaFraction = (radialBand + player.getRandom().nextDouble()) / count;
			double radius = Math.sqrt(areaFraction) * maxTan;
			Vec3d shotDir = forward
					.add(right.multiply(Math.cos(angle) * radius))
					.add(up.multiply(Math.sin(angle) * radius))
					.normalize();
			spawnMortarSubProjectile(world, player, burstPos, shotDir,
					profile, ammoStack);
		}
	}

	private static void spawnMortarSubProjectile(ServerWorld world,
												 ServerPlayerEntity player,
												 Vec3d origin,
												 Vec3d dir,
												 ProjectileShotProfile profile,
												 ItemStack ammoStack) {
		if (profile.is(ProjectileShotProfile.Kind.MOLTEN_TRIDENT)) {
			spawnMoltenTrident(world, player, origin, dir, ammoStack, true);
			return;
		}
		if (profile.is(ProjectileShotProfile.Kind.GRAPESHOT)) {
			spawnGrapeshot(world, player, origin, dir, profile, 18.0D, true);
			return;
		}
		if (profile.is(ProjectileShotProfile.Kind.ROSE_QUARTZ)) {
			spawnRoseQuartz(world, player, origin, dir, profile, true);
			return;
		}
		spawnDynamicBullet(world, player, origin, dir, profile, true);
	}

	private static void playMortarSounds(ServerPlayerEntity player, PState st,
										 long elapsed) {
		int[] ticks;
		String[] keys;
		switch (st.state) {
			case MORTAR_READY -> {
				ticks = TkGun.MORTAR_READY_SOUND_TICKS;
				keys = TkGun.MORTAR_READY_SOUND_KEYS;
			}
			case FOCUS_TO_MORTAR -> {
				ticks = TkGun.FOCUS_TO_MORTAR_SOUND_TICKS;
				keys = TkGun.FOCUS_TO_MORTAR_SOUND_KEYS;
			}
			case MORTAR_FIRE -> {
				ticks = TkGun.MORTAR_FIRE_SOUND_TICKS;
				keys = TkGun.MORTAR_FIRE_SOUND_KEYS;
			}
			case MORTAR_OVER -> {
				ticks = TkGun.MORTAR_OVER_SOUND_TICKS;
				keys = TkGun.MORTAR_OVER_SOUND_KEYS;
			}
			default -> {
				return;
			}
		}
		for (int i = 0; i < ticks.length && i < keys.length; i++) {
			int bit = 1 << i;
			if ((st.mortarSoundMask & bit) != 0 || elapsed < ticks[i]) {
				continue;
			}
			st.mortarSoundMask |= bit;
			TkGun.KeyframeSound cue = TkGun.KEYFRAME_SOUNDS.get(keys[i]);
			if (cue != null) {
				if ("mortar_fire".equals(keys[i])
						&& st.mortarPendingOrigin != null) {
					player.getServerWorld().playSound(null,
							st.mortarPendingOrigin.x,
							st.mortarPendingOrigin.y,
							st.mortarPendingOrigin.z,
							SoundEvent.of(cue.id()),
							SoundCategory.PLAYERS,
							cue.volume(), cue.pitch());
				} else {
					playSound(player, cue.id(), cue.volume(), cue.pitch());
				}
			}
		}
	}

	/**
	 * Silent Storm consumes its active acceleration for a fixed-height,
	 * fixed-distance leap. All eligibility checks are server-authoritative.
	 */
	private static boolean holdingSilentStorm(ServerPlayerEntity player) {
		return TkGun.holdingGun(player)
				&& TkGun.definition(player).id()
						.equals(TkGun.id("abyssal_ancient_cannon"));
	}

	private static boolean holdingKineticSword(ServerPlayerEntity player) {
		return TkGun.holdingGun(player)
				&& TkGun.definition(player).id()
						.equals(TkGun.id("kinetic_sword"));
	}

	private static boolean holdingBasicCombatWeapon(
			ServerPlayerEntity player) {
		return TkGun.holdingGun(player)
				&& TkGun.isBasicCombatWeapon(player);
	}

	/**
	 * Kinetic Sword and Thunder Hammer share the same authored combat jump
	 * entry, state gate, ballistic movement and ascent/descent clips.
	 */
	private static void startBasicCombatWeaponJump(
			ServerPlayerEntity player) {
		if (player.getServer() == null || !player.isAlive()
				|| !holdingBasicCombatWeapon(player)) {
			return;
		}
		PState st = state(player);
		long now = player.getWorld().getTime();
		boolean coyoteEligible = st.basicCombatLastGroundedAt > 0L
				&& now - st.basicCombatLastGroundedAt
						<= TkGun.BASIC_COMBAT_JUMP_COYOTE_TICKS;
		if (!player.isOnGround() && !coyoteEligible) {
			return;
		}
		if (!canBasicCombatJumpFromState(st.state)) {
			return;
		}
		// Consume coyote & buffer windows immediately so they cannot double-fire.
		st.basicCombatLastGroundedAt = 0L;
		st.basicCombatJumpBufferUntil = 0L;
		clearPendingShots(player, st, "kinetic sword jump");
		player.stopUsingItem();
		Vec3d inheritedVelocity = player.getVelocity();
		double inheritedHorizontalSpeed =
				inheritedVelocity.horizontalLength();
		boolean sprintJump = player.isSprinting()
				|| st.kineticSwordDodgeBoost;
		st.kineticSwordRunJump = sprintJump;
		double launchHorizontalSpeed = sprintJump
				? TkGun.KINETIC_SWORD_RUN_JUMP_HORIZONTAL_SPEED
				: inheritedVelocity.horizontalLength();
		double launchVerticalSpeed = sprintJump
				? TkGun.KINETIC_SWORD_RUN_JUMP_VERTICAL_SPEED
				: TkGun.KINETIC_SWORD_JUMP_VERTICAL_SPEED;
		st.deployed = false;
		st.focusShots = 0;
		st.focusRamp = 0;
		st.skillJumpStartedAt = now;
		st.skillJumpAirborne = false;
		st.skillJumpFalling = false;
		st.skillJumpResumeSprint = sprintJump;
		st.basicCombatJumpHeld = true;
		st.skillJumpHovering = false;
		st.skillJumpHoverConsumed = true;
		st.skillJumpThrusterFlight = false;
		st.skillJumpThrusterStartedAt = 0L;
		st.skillJumpOriginX = player.getX();
		st.skillJumpOriginZ = player.getZ();
		st.skillJumpOriginY = player.getY();
		st.skillJumpPeakY = player.getY();
		st.basicCombatFallAttackQueued = false;
		st.basicCombatFallAttackActive = false;
		st.basicCombatFallAttackRunJump = false;
		st.skillJumpHoverUntil = 0L;
		st.skillFallAttackQueued = false;
		st.skillFallDiveStarted = false;
		st.skillFallImpactDone = false;
		st.skillFallExtendedDetection = false;
		st.skillFallTailPose = false;
		st.skillFallSlowUntil = 0L;
		st.fallAttackQuickFocusQueued = false;

		double yaw = Math.toRadians(player.getYaw());
		Vec3d forward = new Vec3d(-Math.sin(yaw), 0.0D,
				Math.cos(yaw)).normalize();
		player.setSprinting(sprintJump);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		double launchX = sprintJump
				? forward.x * launchHorizontalSpeed
				: inheritedVelocity.x;
		double launchZ = sprintJump
				? forward.z * launchHorizontalSpeed
				: inheritedVelocity.z;
		player.setVelocity(
				launchX, launchVerticalSpeed, launchZ);
		player.velocityModified = true;
		player.setOnGround(false);
		player.fallDistance = 0.0F;
		setState(player.getServer(), player, TkGun.State.SKILL_JUMP,
				TkGun.KINETIC_SWORD_JUMP_MAX_TICKS);
		TkGun.LOGGER.info("[mechaniciancombat] basic combat weapon jump: vertical={}, "
						+ "horizontal={}, inherited={}, sprintJump={}, weapon={}, player={}",
				launchVerticalSpeed,
				launchHorizontalSpeed, inheritedHorizontalSpeed, sprintJump,
				TkGun.definition(player).id(),
				player.getName().getString());
	}

	/** Consumes Space during the jump to trigger an early dive. */
	private static void handleSilentStormFallInput(ServerPlayerEntity player) {
		if (!holdingSilentStorm(player)) {
			return;
		}
		PState st = state(player);
		if (st.state != TkGun.State.SKILL_JUMP
				|| st.skillFallImpactDone
				|| st.skillFallAttackQueued) {
			return;
		}
		long now = player.getWorld().getTime();
		st.skillFallAttackQueued = true;
		if (st.skillJumpFalling || now >= st.skillJumpStartedAt + 3L) {
			boolean thrusterBoost = st.skillJumpThrusterFlight
					|| (com.tk.gun.item.BackpackUpgradeData.canUseJumpThruster(
							com.tk.gun.item.BackpackPlatform.stack(player))
						&& beginBackpackSpecialThrust(player, now,
								st.skillJumpStartedAt + TkGun.SKILL_JUMP_THRUSTER_MAX_TICKS));
			if (thrusterBoost) {
				st.skillJumpThrusterFlight = true;
			}
			startSkillFallAttack(player, st, now, thrusterBoost);
			TkGun.LOGGER.info("[mechaniciancombat] fall attack triggered early by Space player={}",
					player.getName().getString());
		}
	}

	private static void startSkillJump(ServerPlayerEntity player) {
		if (player.getServer() == null || !player.isAlive()
				|| !TkGun.holdingGun(player)) {
			return;
		}
		PState st = state(player);
		long now = player.getWorld().getTime();
		boolean coyoteEligible = st.silentStormLastGroundedAt > 0L
				&& now - st.silentStormLastGroundedAt
						<= TkGun.SKILL_JUMP_COYOTE_TICKS;
		if (!player.isOnGround() && !coyoteEligible) {
			return;
		}
		boolean fromSlide = st.state == TkGun.State.SLIDE
				|| st.state == TkGun.State.SLIDE_READY;
		boolean accelerated = now < st.dashUntil || fromSlide;
		if (!accelerated || !canSilentStormJumpFromState(st.state)) {
			return;
		}
		if (!TkGun.definition(player).id()
				.equals(TkGun.id("abyssal_ancient_cannon"))) {
			return;
		}

		st.silentStormLastGroundedAt = 0L;
		st.silentStormJumpBufferUntil = 0L;
		if (fromSlide || st.slideMeasuring) {
			st.slideMeasuring = false;
			st.slideUntil = 0L;
			st.slideElapsedTicks = 0;
			st.slideCurrentSpeed = 0.0D;
		}
		clearPendingShots(player, st, "静谧风暴跳跃技能");
		player.stopUsingItem();
		st.deployed = false;
		st.focusShots = 0;
		st.focusRamp = 0;
		st.dashUntil = 0L;
		st.speedBoostUntil = 0L;
		st.dashSyncActive = false;
		st.skillJumpStartedAt = now;
		st.skillJumpAirborne = false;
		st.skillJumpFalling = false;
		st.kineticSwordRunJump = false;
		st.skillJumpResumeSprint = player.isSprinting();
		st.basicCombatJumpHeld = false;
		st.skillJumpHovering = false;
		st.skillJumpHoverConsumed = false;
		st.skillJumpThrusterFlight = false;
		st.skillJumpHoverUntil = 0L;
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
		st.fallAttackDodgeQueued = false;
		st.fallAttackDodgeDirX = 0.0D;
		st.fallAttackDodgeDirZ = 0.0D;
		st.fallAttackDodgeBackward = false;
		st.fallAttackQuickFocusQueued = false;
		st.fallAttackQuickFocusUntil = 0L;
		GunStateMachine.clearDash(player);

		boolean thrusterEquipped =
				com.tk.gun.item.BackpackUpgradeData.canUseJumpThruster(
						com.tk.gun.item.BackpackPlatform.stack(player));
		double horizontalSpeed = TkGun.SKILL_JUMP_HORIZONTAL_SPEED
				* (thrusterEquipped ? TkGun.SKILL_JUMP_THRUSTER_DISTANCE_MULTIPLIER : 1.0D);
		double yaw = Math.toRadians(player.getYaw());
		Vec3d forward = new Vec3d(-Math.sin(yaw), 0.0D, Math.cos(yaw)).normalize();
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		player.setVelocity(
				forward.x * horizontalSpeed,
				TkGun.SKILL_JUMP_VERTICAL_SPEED,
				forward.z * horizontalSpeed);
		player.velocityModified = true;
		// Use air friction for the launch tick instead of ground friction.
		player.setOnGround(false);
		player.fallDistance = 0.0F;

		setState(player.getServer(), player, TkGun.State.SKILL_JUMP,
				thrusterEquipped ? TkGun.SKILL_JUMP_THRUSTER_MAX_TICKS
						: TkGun.SKILL_JUMP_MAX_TICKS);
		if (thrusterEquipped) {
			long thrustUntil = now + TkGun.SKILL_JUMP_THRUSTER_MAX_TICKS;
			BackpackCharge bpState = BACKPACK_STATES.get(player.getUuid());
			if (bpState != null && bpState.specialThrustActive) {
				bpState.specialThrustUntil = Math.max(bpState.specialThrustUntil, thrustUntil);
				st.skillJumpThrusterFlight = true;
			} else if (beginBackpackSpecialThrust(player, now, thrustUntil)) {
				st.skillJumpThrusterFlight = true;
			}
		}
		int takeoffHits = triggerSilentStormShockwave(player, thrusterEquipped, false);
		TkGun.LOGGER.info("[mechaniciancombat] Silent Storm skill jump: vertical={}, horizontal={}, thruster={}, hits={} "
						+ "dir=({}, {}) player={}",
				TkGun.SKILL_JUMP_VERTICAL_SPEED,
				horizontalSpeed, thrusterEquipped, takeoffHits,
				round3(forward.x), round3(forward.z), player.getName().getString());
	}

	public static boolean startFocus(ServerPlayerEntity player) {
		MinecraftServer server = player.getServer();
		if (server == null) {
			return false;
		}
		if (TkGun.isMeleeWeapon(player)) {
			return false;
		}
		PState st = state(player);
		long now = player.getWorld().getTime();
		boolean fromFallQuickFocus = !st.deployed
				&& holdingSilentStorm(player)
				&& now <= st.fallAttackQuickFocusUntil
				&& (st.state == TkGun.State.FALL_ATTACK_RECOVERY
						|| st.state == TkGun.State.IDLE);
		if (!st.deployed && !player.isOnGround()) {
			TkGun.LOGGER.info("[mechaniciancombat] focus denied: player is airborne player={}",
					player.getName().getString());
			return false;
		}
		if (GunStateMachine.blocksFocus(st.state) && !fromFallQuickFocus) {
			return false;
		}
		if (fromFallQuickFocus) {
			st.fallAttackQuickFocusUntil = 0L;
			st.state = TkGun.State.IDLE;
			st.stateUntil = 0L;
		}
		if (ensureMagazineLoaded(player, st)) {
			rebroadcast(player);
		}
		if (!st.shotQueue.isEmpty() || st.shotAnimating) {
			clearPendingShots(player, st, "进入专注");
		}
		// 滑铲+Z 的组合输入可能同时走“滑铲开始时消费缓冲”和“随后到达的焦点包”两条路。
		// AIM_SLIDE 只有 10 tick，重复进入会把 `sliding_fast_ready` 从 Focus 保持中重新拉回开头，
		// 表现就是快速蹲射动作播两遍。这里直接吸收重复包。
		if (st.deployed && st.state == TkGun.State.AIM_SLIDE && now < st.stateUntil
				&& now <= st.lastSlideFastFocusAt + 4) {
			TkGun.LOGGER.info("[mechaniciancombat] AIM_SLIDE 已进入，忽略重复专注包 玩家={}",
					player.getName().getString());
			return true;
		}
		/**
		 * 这次 Z 是"翻滚过 2/3 后打断"或"翻滚刚结束的宽限窗"→ 用快档
		 * （`AIM_ROLL` → 基础快速动画或 `Focus_ready_quick`）。
		 */
		boolean fromRoll = false;
		boolean fromRollSettle = false;
		boolean rolling = st.state == TkGun.State.ROLL;
		if (rolling && !st.rollQuickFocusEligible) {
			TkGun.LOGGER.info("[mechaniciancombat] 快速专注仅限专注状态下开始的翻滚，普通翻滚中忽略 Z 玩家={}",
					player.getName().getString());
			return false;
		}
		if (rolling) {
			if (isVeritasMainHand(player)) {
				// Veritas only triggers rolling_fast_ready via Focus Dodge+Z combo;
				// once in ROLL, never accept any follow-up Z cancel.
				TkGun.LOGGER.info("[mechaniciancombat] 枢德已进入 ROLL，无补按通道，忽略 Z 玩家={}",
						player.getName().getString());
				return false;
			}
			long rollElapsed = Math.max(0L, now - st.stateStarted);
			if (rollElapsed <= TkGun.AIM_ROLL_COMBO_GRACE_TICKS) {
				// Fortress / Silent Storm Dodge+Z combo where Dodge arrived 1-2 ticks ahead of Z:
				// run the full 0.75 s rolling_fast_ready.
				st.rollFocusRequested = false;
				st.rollFocusAt = 0;
				st.state = TkGun.State.IDLE;
				st.stateUntil = 0;
				st.deployed = false;
				st.focusRamp = 0;
				fromRoll = true;
				fromRollSettle = false;
				TkGun.LOGGER.info("[mechaniciancombat] 专注态闪避+Z 组合容差命中（第 {} tick）-> 完整 rolling_fast_ready 玩家={}",
						rollElapsed, player.getName().getString());
			} else {
				// Fortress / Silent Storm mid-roll Z pre-input: switch into 0.4167 s
				// rolling_fast_ready_settle right at 0.3333 s (tick 7) touchdown.
				long fastAt = st.rollFocusAt > 0
						? st.rollFocusAt
						: st.stateStarted + com.tk.gun.CombatRollHook.ROLL_FAST_FOCUS_TICKS;
				if (now < fastAt) {
					st.rollFocusRequested = true;
					TkGun.LOGGER.info("[mechaniciancombat] 翻滚快速蹲射预输入：等待 0.333s 落地切入（剩 {} tick）玩家={}",
							fastAt - now, player.getName().getString());
					return false;
				}
				if (!st.rollFocusRequested) {
					TkGun.LOGGER.info("[mechaniciancombat] 翻滚快速蹲射窗口已结束（第 {} tick，仅接受 0.333s 前预输入）玩家={}",
							rollElapsed, player.getName().getString());
					return false;
				}
				st.rollFocusRequested = false;
				st.rollFocusAt = 0;
				TkGun.LOGGER.info("[mechaniciancombat] 翻滚已达 0.333s（第 {} tick）-> 落地切入 rolling_fast_ready_settle 玩家={}",
						rollElapsed, player.getName().getString());
				st.state = TkGun.State.IDLE;
				st.stateUntil = 0;
				st.deployed = false;
				st.focusRamp = 0;
				fromRoll = true;
				fromRollSettle = true;
			}
		}
		// **滑铲中点 Z = `sliding_fast_ready` 中断滑铲、进蹲射**（用户 2026-10-17）：收掉滑铲 → 下面按
		// `AIM_SLIDE` 进（客户端按枪型选择快速部署资源）。
		if (isEquipWindupLocked(st, now)) {
			return false;
		}
		if (st.state == TkGun.State.EQUIP) {
			st.state = TkGun.State.IDLE;
			st.stateUntil = 0L;
			st.equipSoundPlayed = false;
		}
		boolean fromSlide = st.state == TkGun.State.SLIDE
				|| st.state == TkGun.State.SLIDE_READY
				|| st.state == TkGun.State.SLIDE_TO_IDLE
				|| st.state == TkGun.State.SLIDE_TO_RUN;
		if (fromSlide) {
			lockAimAfterDodge(st, now);
			st.slideUntil = 0;
			st.slideMeasuring = false;
			finishBackpackSpecialThrust(player, now);
			st.lastSlideFastFocusAt = now;
			st.state = TkGun.State.IDLE;
			st.stateUntil = 0;
		}
		if (!TkGun.holdingGun(player)) {
			TkGunTexts.say(player, TkGunTexts.FOCUS_NO_GUN, true);
			return false;
		}
		if (now < st.overheatUntil) {
			playSound(player, TkGun.SND_VENT, 0.7F, 1.1F);
			TkGunTexts.say(player, TkGunTexts.FOCUS_OVERHEATED, true);
			return false;
		}
		if (st.deployed) {                 // 已经架着 → 再按一次 = 解除（省得"按了没反应"）
			stopFocus(player);
			return false;
		}
		clearDodgeCooldownsForFocus(st);
		st.deployed = true;
		st.focusShots = 0;
		st.shotIndex = (fromRoll && fromRollSettle)
				? TkGun.AIM_ROLL_SETTLE_SHOT_INDEX : 1;
		// 快速蹲射意图已经兑现，关掉宽限窗，避免之后一段普通按 Z 还被误判成翻滚快档。
		st.rollFocusUntil = 0;
		st.rollFocusRequested = false;
		st.rollFocusAt = 0;
		st.rollStartedFromFocus = false;
		st.rollQuickFocusEligible = false;
		// **进蹲射 = 立即装填弹匣**（用户 2026-10-17："将进入蹲射状态添加立即装填弹匣的效果"）：
		// `mag` 是"弹夹里已经打出去几发"，清零 = 满弹夹；顺手清掉装填窗口（不然刚进蹲射还会被
		// "装填中…" 拦着开火）。下面 `setState` 广播的包里带着新的 `mag`，客户端的弹夹计数/弹链
		// 会跟着一起刷新。
		st.heat = 0.0F;
		st.reloadUntil = 0;
		// **进蹲射会重置"翻滚/滑铲交替"循环**（用户 2026-10-17）：下一次 Alt 重新从翻滚开始，
		// 顺便把上一次循环留下的 1 秒屏蔽也清掉。
		st.lastDodgeKind = 0;
		st.dodgeBlockUntil = 0;
		// 进入动画 = 作者的 `Focus_ready`（起枪 → 落到架枪定格），播完 tickAll 接到 AIM_HOLD 保持。
		// ⚠️ 2026-10-16 用户把两段过门动画的用途定死了：**进入 = Focus_ready、退出 = Focus_over**
		//    （"按下进入专注模式，再次输入则退出并使用 Focus_over 动画"）—— 所以这里不再是 OVER。
		// **冲刺加成窗口里按 Z → 准备动作换成 `fast_ready`**（用户 2026-10-17："在这段加成时间内如果
		// 输入专注按键则使用 fast_ready 作为专注准备动画，此动画准备时间要快于通常准备动作，详情见
		// 资源文件夹中的动画时间线"）。作者的时间线：`fast_ready` 0.6667s / `Focus_ready` 1.0s ——
		// 所以状态时长 14 tick vs 24 tick（TkGun.AIM_TICKS_FAST / _NORMAL）；客户端 `pick` 里
		// AIM_FAST 播的就是 `fast_ready`，准备音由动画关键帧自行上报。
		// ⚠️ 2026-10-17 用户："取消加速状态下的快速专注功能" —— 冲刺窗口里按 Z 也走**普通**过门
		// （`Focus_ready`，`AIM_TICKS_NORMAL`），不再切 `AIM_FAST`/`fast_ready`。（滑铲中按 Z 仍走
		// `AIM_SLIDE` → 快速部署资源，那是另一条需求。）
		if (now < st.dashUntil) {
			TkGun.LOGGER.info("[mechaniciancombat] 进专注 -> 清空冲刺加成（原剩余 {} tick）玩家={}",
					st.dashUntil - now, player.getName().getString());
		}
		st.dashUntil = 0;
		st.speedBoostUntil = 0;
		GunStateMachine.clearDash(player);
		if (fromSlide) {
			applySlideFastFocusInertia(player, st, now);
		} else if (!fromRoll) {
			player.setSprinting(false);
			player.forwardSpeed = 0.0F;
			player.sidewaysSpeed = 0.0F;
			Vec3d v = player.getVelocity();
			if (player.isOnGround() && (v.x * v.x + v.z * v.z) > 1.0E-5D) {
				player.setVelocity(v.x * 0.15D, v.y, v.z * 0.15D);
				player.velocityModified = true;
			}
		}
		// 0.38 秒预输入兑现后直接进入 AIM_ROLL，使用对应快速部署资源；
		// 静谧风暴下坠命中后 15 tick 窗口内按 Z 直接进入 AIM_SLIDE（10 tick 快速部署）。
		TkGun.State aimState = (fromSlide || fromFallQuickFocus) ? TkGun.State.AIM_SLIDE
				: (fromRoll ? TkGun.State.AIM_ROLL : TkGun.State.AIM);
		int aimStateTicks = (fromSlide || fromFallQuickFocus) ? TkGun.AIM_TICKS_SLIDE
				: (fromRoll
						? (fromRollSettle ? TkGun.AIM_TICKS_ROLL_SETTLE : TkGun.AIM_TICKS_ROLL)
						: TkGun.AIM_TICKS_NORMAL);
		if (fromRoll) {
			lockAimAfterDodge(st, now);
		}
		st.quickFocusGuardUntil = (fromRoll || fromSlide || fromFallQuickFocus) ? now + 4 : 0;
		setState(server, player, aimState, aimStateTicks);
		if (fromRoll && !fromRollSettle) {
			startAimRollGlide(player, st, st.lastRollDirX, st.lastRollDirZ);
			playSound(player, TkGun.SND_ROLL, 0.9F, 1.0F);
		}
		// 蹲射准备音由动画关键帧上报，经服务端广播；点位和动画倍速保持一致。
		ServerWorld world = player.getServerWorld();
		// 表现：起手一簇火星（⚠️ 2026-10-15 用户："不要使用那个傀儡的、它的那个攻击特效" ——
		// 原来这里放的是 `energy_converge`，那是从**傀儡**那包 粒子.zip 里切出来的，已撤掉）
		world.spawnParticles(ParticleTypes.CRIT,
				player.getX(), player.getY() + 1.1, player.getZ(), 10, 0.25, 0.3, 0.25, 0.06);
		world.spawnParticles(ParticleTypes.ELECTRIC_SPARK,
				player.getX(), player.getY() + 1.05, player.getZ(), 12, 0.3, 0.35, 0.3, 0.12);
		TkGunTexts.say(player, TkGunTexts.focusEnterText(), true);
		TkGun.LOGGER.info("[mechaniciancombat] 进入专注状态（{}，过门 {} tick，此后按住左键全自动、射速/伤害递增）玩家={}",
				aimState, aimStateTicks, player.getName().getString());
		return true;
	}

	private static void applySlideFastFocusInertia(ServerPlayerEntity player,
												 PState st, long now) {
		double forwardX = st.slideDirX;
		double forwardZ = st.slideDirZ;
		double lengthSquared = forwardX * forwardX + forwardZ * forwardZ;
		if (lengthSquared < 1.0E-6D) {
			double yaw = Math.toRadians(player.getYaw());
			forwardX = -Math.sin(yaw);
			forwardZ = Math.cos(yaw);
			lengthSquared = 1.0D;
		}
		double length = Math.sqrt(lengthSquared);
		st.slideFastFocusStart = now;
		st.slideFastFocusUntil = now + TkGun.AIM_TICKS_SLIDE;
		st.slideFastFocusDirX = forwardX / length;
		st.slideFastFocusDirZ = forwardZ / length;
		Vec3d velocity = player.getVelocity();
		double currentSpeed = st.slideCurrentSpeed;
		if (currentSpeed <= 1.0E-6D) {
			currentSpeed = Math.max(0.0D,
					velocity.x * st.slideFastFocusDirX
							+ velocity.z * st.slideFastFocusDirZ);
		}
		int duration = Math.max(1, TkGun.AIM_TICKS_SLIDE);
		st.slideFastFocusStartSpeed = Math.max(0.0D, currentSpeed);
		st.slideFastFocusFadeTicks = st.slideFastFocusStartSpeed <= 1.0E-6D
				? 1
				: Math.min(duration, Math.max(1, (int) Math.ceil(
						TkGun.SLIDE_FAST_FOCUS_MAX_DISTANCE * 2.0D
								/ st.slideFastFocusStartSpeed)));
		st.slideFastFocusTraveled = 0.0D;
		st.slideFastFocusLastX = player.getX();
		st.slideFastFocusLastZ = player.getZ();
		applySlideFastFocusInertia(player, st);
	}

	private static void applySlideFastFocusInertia(ServerPlayerEntity player, PState st) {
		Vec3d velocity = player.getVelocity();
		player.setVelocity(
				st.slideFastFocusDirX * st.slideFastFocusStartSpeed,
				velocity.y,
				st.slideFastFocusDirZ * st.slideFastFocusStartSpeed);
		player.velocityModified = true;
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		TkGun.LOGGER.info("[mechaniciancombat] 滑铲 -> 快速部署动画：继承速度 {} 格/tick，前移上限 {} 格 玩家={}",
				round3(st.slideFastFocusStartSpeed),
				round3(TkGun.SLIDE_FAST_FOCUS_MAX_DISTANCE),
				player.getName().getString());
	}

	/** 解除专注；由 Z 切换、过热或收枪触发，并按 Focus_over 过渡收尾。 */
	/**
	 * A one-shot velocity is consumed by the next movement update after the
	 * client-side focus input lock zeroes the movement keys. Reapply a decaying
	 * velocity for exactly the quick deploy transition.
	 */
	private static void tickSlideFastFocusInertia(ServerPlayerEntity player,
												 PState st, long now) {
		if (st.slideFastFocusUntil == 0) {
			return;
		}
		if (st.state != TkGun.State.AIM_SLIDE) {
			st.slideFastFocusStart = 0;
			st.slideFastFocusUntil = 0;
			st.slideFastFocusStartSpeed = 0.0D;
			st.slideFastFocusFadeTicks = 0;
			st.slideFastFocusTraveled = 0.0D;
			return;
		}
		double dx = player.getX() - st.slideFastFocusLastX;
		double dz = player.getZ() - st.slideFastFocusLastZ;
		st.slideFastFocusLastX = player.getX();
		st.slideFastFocusLastZ = player.getZ();
		st.slideFastFocusTraveled += Math.max(0.0D,
				dx * st.slideFastFocusDirX + dz * st.slideFastFocusDirZ);
		double remaining = Math.max(0.0D,
				TkGun.SLIDE_FAST_FOCUS_MAX_DISTANCE
						- st.slideFastFocusTraveled);
		if (now >= st.slideFastFocusUntil || remaining <= 0.05D) {
			Vec3d velocity = player.getVelocity();
			player.setVelocity(0.0D, velocity.y, 0.0D);
			player.velocityModified = true;
			st.slideFastFocusStart = 0;
			st.slideFastFocusUntil = 0;
			st.slideFastFocusStartSpeed = 0.0D;
			st.slideFastFocusFadeTicks = 0;
			st.slideFastFocusTraveled = 0.0D;
			return;
		}
		int fadeTicks = Math.max(1, st.slideFastFocusFadeTicks);
		double progress = Math.min(1.0D,
				(now - st.slideFastFocusStart) / (double) fadeTicks);
		double speed = Math.min(remaining,
				st.slideFastFocusStartSpeed * (1.0D - progress));
		Vec3d velocity = player.getVelocity();
		player.setVelocity(
				st.slideFastFocusDirX * speed,
				velocity.y,
				st.slideFastFocusDirZ * speed);
		player.velocityModified = true;
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
	}

	public static void stopFocus(ServerPlayerEntity player) {
		PState st = state(player);
		if (!st.deployed) {
			return;
		}
		clearPendingShots(player, st, "退出专注");
		st.deployed = false;
		syncHipMagazineToSelectedFocusAmmo(player, st);
		st.focusShots = 0;
		st.heat = 0.0F;
		st.focusRamp = 0;
		st.rollFocusUntil = 0;          // 退出专注会消费掉所有快速蹲射意图
		st.rollFocusRequested = false;
		st.rollFocusAt = 0;
		// 退出专注（Focus_over）不再施加原版缓慢效果，改由双端移动输入锁（FocusMovementLockMixin
		// + GunStateMachine.movementLocked/tickImmovable）定身，避免缓慢导致的 FOV 镜头拉近与微量位移；
		// 翻滚（Alt）仍可随时打断 Focus_over。
		MinecraftServer server = player.getServer();
		if (server != null && TkGun.holdingGun(player) && st.state != TkGun.State.OVERHEAT) {
			// 退出动画 = 作者的 `Focus_over`（用户 2026-10-16："再次输入则退出并使用 Focus_over 动画"）。
			// 客户端把 OVER 播成 `Focus_over`；播完 `tickAll` 的状态到期分支发现 deployed=false → 回 IDLE。
			setState(server, player, TkGun.State.OVER,
					TkGun.focusExitTicks(player));
		} else if (server != null) {
			st.state = TkGun.State.IDLE;
			st.stateUntil = 0;
			broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
		}
		TkGunTexts.say(player, TkGunTexts.FOCUS_EXIT, true);
		TkGun.LOGGER.info("[mechaniciancombat] 专注解除 玩家={}", player.getName().getString());
	}

	/**
	 * When leaving focus (stand up or overheat), synchronizes the hip-fire
	 * magazine's loaded ammo type to the last ammo selected during focus:
	 * refunds any remaining old hip rounds and loads up to a full hip magazine
	 * of the selected focus ammo.
	 */
	private static void syncHipMagazineToSelectedFocusAmmo(
			ServerPlayerEntity player, PState st) {
		if (player == null || !TkGun.holdingGun(player)
				|| TkGun.isMeleeWeapon(player)) {
			return;
		}
		ensureMagazineLoaded(player, st);
		String focusAmmoId = com.tk.gun.item.GunAmmoData.selectedAmmoId(player);
		if (focusAmmoId.isEmpty() || focusAmmoId.equals(st.magAmmo)) {
			return;
		}
		ItemStack selectedTemplate =
				com.tk.gun.item.GunAmmoData.selectedAmmo(player).copyWithCount(1);
		if (selectedTemplate.isEmpty()) {
			return;
		}
		int hipCapacity = TkGun.magazineCapacity(player, false);
		int available = com.tk.gun.item.GunAmmoData.countAmmo(player, focusAmmoId);
		int loadCount = Math.min(hipCapacity, available);
		if (loadCount <= 0) {
			return;
		}
		int refundAmount = st.magAmmo.isEmpty()
				? 0 : Math.max(0, hipCapacity - st.mag);
		ItemStack oldTemplate = st.magAmmoStack;
		if (oldTemplate.isEmpty() && !st.magAmmo.isEmpty()) {
			oldTemplate = com.tk.gun.item.GunAmmoData.stackForId(st.magAmmo);
		}
		if (!com.tk.gun.item.GunAmmoData.consumeExpected(
				player, focusAmmoId, loadCount)) {
			return;
		}
		if (refundAmount > 0
				&& (oldTemplate.isEmpty()
				|| !com.tk.gun.item.GunAmmoData.refund(
						player, oldTemplate, refundAmount))) {
			com.tk.gun.item.GunAmmoData.refund(player, selectedTemplate, loadCount);
			return;
		}
		st.magAmmo = focusAmmoId;
		st.magAmmoStack = selectedTemplate;
		st.magExplosive = com.tk.gun.item.GunAmmoData.selectedIsExplosive(player);
		st.mag = hipCapacity - loadCount;
		persistHipMagazine(player, st, true);
		TkGun.LOGGER.info(
				"[mechaniciancombat] 蹲射起身同步腰射弹匣：弹种={} 装填={}/{} 玩家={}",
				focusAmmoId, loadCount, hipCapacity, player.getName().getString());
	}

	/** 调试/运维：强制进入某个状态（/mechaniciancombat state）。 */
	public static void forceState(ServerPlayerEntity player, TkGun.State state, int ticks) {
		MinecraftServer server = player.getServer();
		if (server != null) {
			setState(server, player, state, ticks);
		}
	}

	private static float rangedDamage(ServerPlayerEntity player) {
		return TkGun.definition(player).baseDamage();
	}

	/** 服务端看玩家这一 tick 是否还有移动输入（翻滚收尾选 idle/run 过渡用）。 */
	private static boolean wantsMove(ServerPlayerEntity player) {
		return Math.abs(player.forwardSpeed) > 0.01F || Math.abs(player.sidewaysSpeed) > 0.01F;
	}

	/** 动作结束：从这一 tick 起再屏蔽右键瞄准 1 秒。只延长，不缩短已有窗口。 */
	private static void lockAimAfterDodge(PState st, long now) {
		st.aimLockUntil = Math.max(st.aimLockUntil, now + AIM_LOCK_AFTER_DODGE_TICKS);
	}

	/**
	 * 滑铲真正开始时消费 Alt+Z / 潜行+Z 的组合专注意图。
	 * 与翻滚不同，Z 在滑铲里没有 0.38s 门槛：直接进入 `AIM_SLIDE`。
	 */
	private static void consumeSlideFocus(ServerPlayerEntity player, PState st, long now) {
		if (!st.dodgeFocusQueued) {
			return;
		}
		boolean valid = now <= st.dodgeFocusQueuedAt + DODGE_COMBO_BUFFER_TICKS;
		st.dodgeFocusQueued = false;
		st.dodgeFocusQueuedAt = 0;
		if (valid && st.state == TkGun.State.SLIDE && TkGun.holdingGun(player)) {
			TkGun.LOGGER.info("[mechaniciancombat] SLIDE 开始，接收 Z+闪避组合预输入 -> 快速部署动画 玩家={}",
					player.getName().getString());
			startFocus(player);
		}
	}

	private static void syncHipAimTransition(ServerPlayerEntity player,
			PState st, long now) {
		if (!TkGun.holdingGun(player) || st.deployed) {
			st.hipAimUsingLast = false;
			st.hipAimReadyAt = 0L;
			st.hipAimLowerStartedAt = 0L;
			st.hipAimLowerUntil = 0L;
			return;
		}
		boolean using = TkGun.isUsingActiveGun(player)
				&& TkGun.isGun(player.getActiveItem());
		if (using && st.state == TkGun.State.EQUIP
				&& !isEquipWindupLocked(st, now)
				&& player.getServer() != null) {
			st.state = TkGun.State.IDLE;
			st.stateUntil = 0L;
			st.equipSoundPlayed = false;
			broadcast(player.getServer(), player, TkGun.State.IDLE, 0, st.heat);
		}
		if (using && !st.hipAimUsingLast) {
			long transition = TkGun.HIP_AIM_RAISE_TICKS;
			if (st.hipAimLowerUntil > now) {
				transition = Math.max(1L, Math.min(
						TkGun.HIP_AIM_RAISE_TICKS,
						now - st.hipAimLowerStartedAt));
			}
			st.hipAimReadyAt = now + transition;
			st.hipAimLowerStartedAt = 0L;
			st.hipAimLowerUntil = 0L;
		} else if (!using && st.hipAimUsingLast) {
			st.hipAimLowerStartedAt = now;
			st.hipAimLowerUntil = now + TkGun.HIP_AIM_LOWER_TICKS;
			st.hipAimReadyAt = 0L;
		}
		st.hipAimUsingLast = using;
	}

	public static void onPlayerWorldTransition(ServerPlayerEntity player) {
		if (player == null) {
			return;
		}
		BackpackCharge bc = BACKPACK_STATES.get(player.getUuid());
		if (bc != null) {
			boolean hadFlight = bc.jumpAirborne || bc.jumpHovering
					|| bc.jumpKeyHeld || bc.specialThrustActive;
			bc.jumpAirborne = false;
			bc.jumpHovering = false;
			bc.jumpKeyHeld = false;
			bc.jumpSneakCancelled = false;
			bc.specialThrustActive = false;
			bc.specialThrustUntil = 0L;
			bc.jumpReadyChecked = false;
			bc.jumpReadyUntil = 0L;
			bc.jumpCloseUntil = 0L;
			bc.jumpThrustTicksUsed = 0;
			bc.targetEntityId = -1;
			bc.targetUuid = null;
			bc.targetUntil = 0L;
			bc.attackMarkEntityId = -1;
			bc.attackMarkUuid = null;
			bc.attackMarkUntil = 0L;
			bc.missileAiming = false;
			bc.missileFiring = false;
			bc.missileTargets.clear();
			bc.missileMarkedTargets.clear();
			bc.summonCastUntil = 0L;
			bc.summonReadyUntil = 0L;
			bc.summonMarkHoldUntil = 0L;
			bc.heraldPendingSummonId = "";
			bc.summonDimension = null;
			bc.lastSyncAt = -1L;
			if (hadFlight) {
				player.setNoGravity(false);
			}
			if (com.tk.gun.item.BackpackUpgradeData.canUseLauncher(
					com.tk.gun.item.BackpackPlatform.stack(player))) {
				syncBackpackStatus(player, bc, player.getWorld().getTime());
			}
		}
		SoulAnchorSkillService.finishForPlayer(player);
		ArmorAbilities.clearBootState(player);
		PState st = STATES.get(player.getUuid());
		if (st != null && (st.skillJumpHovering || st.skillJumpThrusterFlight)) {
			st.skillJumpHovering = false;
			st.skillJumpThrusterFlight = false;
			player.setNoGravity(false);
		}
		FloatingTridentService.syncWithSlot(player);
	}

	private static void cleanupAllServerStateOnStop() {
		com.tk.gun.item.BackpackPlatform.clearServerState();
		com.tk.gun.entity.FortressDropPodEntity.clearServerRegistry();
		ArmorAbilities.clearAllServerState();
		removeAllWarBannerLights();
		for (PState st : STATES.values()) {
			clearKineticSwordExPulls(st);
			clearThunderHammerLaunches(st);
		}
		TARGET_GRAVITY_LOCKS.clear();
		STATES.clear();
		BACKPACK_STATES.clear();
		BACKPACK_PROJECTILES.clear();
		MISSILE_TRACKERS.clear();
		PORTABLE_PROJECTILE_TRACKERS.clear();
		WAR_BANNERS.clear();
		WAR_BANNER_DAMAGE_COUNTS.clear();
		WAR_BANNER_KNOCKBACKS.clear();
		WAR_BANNER_ANCHORS.clear();
		HUNTER_SPEAR_ANCHORS.clear();
		HUNTER_TURRETS.clear();
		BOLTS.clear();
		LAST_HIT_CONFIRM.clear();
	}

	private static void cleanupPlayerStateOnDisconnect(ServerPlayerEntity player) {
		ArmorAbilities.clearBootState(player);
		LAST_HIT_CONFIRM.remove(player.getUuid());
		PState st = STATES.remove(player.getUuid());
		if (st != null) {
			clearPendingShots(player, st, "离线清理");
			refundPendingMortarAmmo(player, st);
			clearKineticSwordExPulls(st);
			clearThunderHammerLaunches(st);
			if (st.skillJumpHovering || st.skillJumpThrusterFlight
					|| st.kineticSwordExLaunched
					|| st.kineticSwordSpecial >= TkGun.KINETIC_SWORD_SPECIAL_EX) {
				player.setNoGravity(false);
			}
		}
		removeKineticSwordExGravity(player);
		GunStateMachine.clearAllModifiers(player);
		applyHunterSpearDeploySlow(player, false);
		applyWarBannerCastMovement(player, false);
	}

	private static void cleanupDeadPlayerState(MinecraftServer server,
											   ServerPlayerEntity player,
											   PState st) {
		boolean hadActive = com.tk.gun.state.PlayerStateLifecycle
				.hasActiveWeaponCombatState(st);
		clearPendingShots(player, st, "玩家死亡");
		clearKineticSwordExPulls(st);
		clearThunderHammerLaunches(st);
		if (st.skillJumpHovering || st.skillJumpThrusterFlight
				|| st.kineticSwordExLaunched
				|| st.kineticSwordSpecial >= TkGun.KINETIC_SWORD_SPECIAL_EX) {
			finishBackpackSpecialThrust(player, player.getWorld().getTime());
			player.setNoGravity(false);
		}
		removeKineticSwordExGravity(player);
		GunStateMachine.clearAllModifiers(player);
		com.tk.gun.state.PlayerStateLifecycle.resetFocusAndShotTransient(st);
		com.tk.gun.state.PlayerStateLifecycle.resetRollTransitionFlags(st);
		com.tk.gun.state.PlayerStateLifecycle.resetSlideState(st);
		refundPendingMortarAmmo(player, st);
		com.tk.gun.state.PlayerStateLifecycle.resetMortarState(st);
		com.tk.gun.state.PlayerStateLifecycle.resetVeritasMelee(st);
		com.tk.gun.state.PlayerStateLifecycle.resetKineticSwordState(st);
		com.tk.gun.state.PlayerStateLifecycle.resetThunderHammerState(st);
		com.tk.gun.state.PlayerStateLifecycle.resetSkillJumpAndFall(st);
		com.tk.gun.state.PlayerStateLifecycle.resetGunDashTimers(st);
		st.armorDodgeBoostActive = false;
		st.armorDodgeCooldownUntil = 0L;
		st.armorDodgeDimension = "";
		st.heavyGunActive = false;
		st.heat = 0.0F;
		st.overheatUntil = 0L;
		st.state = TkGun.State.IDLE;
		st.stateUntil = 0L;
		if (hadActive) {
			st.shotSeq++;
			broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
		}
	}

	/**
	 * Resets active weapon-owned combat states when switching to an empty hand
	 * or non-mod item, while preserving weapon cooldowns and non-gun armor/banner state.
	 */
	private static void resetCombatStateForEmptyHand(
			MinecraftServer server, ServerPlayerEntity player, PState st,
			long now) {
		clearPendingShots(player, st, "切到空手/非模组物品");
		clearKineticSwordExPulls(st);
		clearThunderHammerLaunches(st);
		boolean ownedNoGravity = st.skillJumpHovering || st.skillJumpThrusterFlight
				|| st.state == TkGun.State.FALL_ATTACK
				|| st.kineticSwordExLaunched
				|| st.kineticSwordSpecial >= TkGun.KINETIC_SWORD_SPECIAL_EX;
		if (st.skillJumpThrusterFlight || st.basicCombatFallAttackThrusting
				|| st.slideMeasuring) {
			finishBackpackSpecialThrust(player, now);
		}
		removeKineticSwordExGravity(player);
		if (ownedNoGravity) {
			player.setNoGravity(false);
		}
		com.tk.gun.state.PlayerStateLifecycle.resetFocusAndShotTransient(st);
		com.tk.gun.state.PlayerStateLifecycle.resetRollTransitionFlags(st);
		com.tk.gun.state.PlayerStateLifecycle.resetSlideState(st);
		refundPendingMortarAmmo(player, st);
		com.tk.gun.state.PlayerStateLifecycle.resetMortarState(st);
		com.tk.gun.state.PlayerStateLifecycle.resetVeritasMelee(st);
		com.tk.gun.state.PlayerStateLifecycle.resetKineticSwordState(st);
		com.tk.gun.state.PlayerStateLifecycle.resetThunderHammerState(st);
		com.tk.gun.state.PlayerStateLifecycle.resetSkillJumpAndFall(st);
		com.tk.gun.state.PlayerStateLifecycle.resetGunDashTimers(st);
		if (!st.armorDodgeBoostActive) {
			GunStateMachine.clearDash(player);
		}
		st.shotSeq++;
		st.state = TkGun.State.IDLE;
		st.stateStarted = now;
		st.stateUntil = 0L;
		broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
	}

	private static void resetCombatStateForWeaponSwitch(
			MinecraftServer server, ServerPlayerEntity player, PState st) {
		long now = player.getWorld().getTime();
		stopArmorDodge(player, st, now, "weapon switch");
		clearPendingShots(player, st, "切换武器");
		clearKineticSwordExPulls(st);
		clearThunderHammerLaunches(st);
		if (st.skillJumpThrusterFlight || st.basicCombatFallAttackThrusting
				|| st.slideMeasuring) {
			finishBackpackSpecialThrust(player, now);
		}
		if (st.skillJumpHovering || st.skillJumpThrusterFlight
				|| st.state == TkGun.State.FALL_ATTACK) {
			player.setNoGravity(false);
		}
		com.tk.gun.state.PlayerStateLifecycle.resetFocusAndShotTransient(st);
		com.tk.gun.state.PlayerStateLifecycle.resetRollTransitionFlags(st);
		com.tk.gun.state.PlayerStateLifecycle.resetSlideState(st);
		refundPendingMortarAmmo(player, st);
		com.tk.gun.state.PlayerStateLifecycle.resetMortarState(st);
		com.tk.gun.state.PlayerStateLifecycle.resetVeritasMelee(st);
		com.tk.gun.state.PlayerStateLifecycle.resetKineticSwordState(st);
		com.tk.gun.state.PlayerStateLifecycle.resetThunderHammerState(st);
		com.tk.gun.state.PlayerStateLifecycle.resetSkillJumpAndFall(st);
		com.tk.gun.state.PlayerStateLifecycle.resetGunDashTimers(st);
		st.heat = 0.0F;
		st.overheatUntil = 0L;
		st.shotIndex = 1;
		st.shotSeq++;
		st.lastShotAt = 0L;
		st.mag = 0;
		st.magLoaded = false;
		st.lastSavedMag = -1;
		st.lastSavedAmmo = null;
		GunStateMachine.clearDash(player);
		removeKineticSwordExGravity(player);
		player.setNoGravity(false);
		player.stopUsingItem();
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		st.state = TkGun.State.IDLE;
		st.stateStarted = now;
		st.stateUntil = now + 1L;
		broadcast(server, player, TkGun.State.IDLE, 1, st.heat);
	}

	// ---------------------------------------------------------------- 每 tick
	private static void tickAll(MinecraftServer server) {
		tickBolts();
		tickBackpackProjectiles(server);
		tickBackpackStates(server);
		tickWarBannerLights(server);
		tickWarBannerKnockbacks(server);
		com.tk.gun.item.BackpackPlatform.tick(server);
		for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
			enforceLauncherOffhandStorage(player);
			removeGunFromOffhand(player);
			PState st = state(player);
			if (!player.isAlive()) {
				cleanupDeadPlayerState(server, player, st);
				continue;
			}
			TkGun.ensureWardenEnergyCore(player);
			long now = player.getWorld().getTime();
			if (st.heavyGunActive
					&& !TkGun.isHeavyCannon(player.getOffHandStack())) {
				st.heavyGunActive = false;
				resetCombatStateForEmptyHand(server, player, st, now);
			}
			enforceMeleeTurnLimit(player, st);
			syncHipAimTransition(player, st, now);
			tickWarBannerCast(player, st, now);
			tickHunterSpearDeploy(player, st, now);
			tickRollFallback(player, st, now);
			boolean holdingGunNow = TkGun.holdingGun(player);
			syncBetterCombatAttackFlag(player, holdingGunNow);
			if (holdingGunNow) {
				ItemStack held = com.tk.gun.item.GunAmmoData.heldGun(player);
				if (!held.isEmpty()) {
					GunDefinition heldDefinition = TkGun.definition(held);
					boolean switchedWeapon = st.gunDefinitionId != null
							&& !st.gunDefinitionId.equals(heldDefinition.id());
					if (switchedWeapon) {
						resetCombatStateForWeaponSwitch(
								server, player, st);
						TkGun.LOGGER.info("[mechaniciancombat] 枪种 {} -> {}，已重置专注状态 玩家={}",
								st.gunDefinitionId, heldDefinition.id(), player.getName().getString());
					}
					st.gunDefinitionId = heldDefinition.id();
					if (!st.magLoaded || st.lastHeldGun != held) {
						st.lastHeldGun = held;
						loadMagazineFromGun(player, st);
						st.magLoaded = true;
						rebroadcast(player);
					} else {
						st.lastHeldGun = held;
					}
					if ((!st.heldGunLastTick || switchedWeapon)
							&& TkGun.isHeavyCannon(held)
							&& st.state == TkGun.State.IDLE) {
						startEquip(server, player, st, now);
					}
				}
			} else {
				st.magLoaded = false;
				if (com.tk.gun.state.PlayerStateLifecycle
						.hasActiveWeaponCombatState(st)) {
					resetCombatStateForEmptyHand(server, player, st, now);
				}
			}
			if (st.state == TkGun.State.EQUIP
					&& !st.equipSoundPlayed
					&& now - st.stateStarted >= TkGun.EQUIP_SETTLE_SOUND_TICK) {
				st.equipSoundPlayed = true;
				playSound(player, TkGun.SND_RELOAD2, 0.55F, 0.9F);
			}
			st.heldGunLastTick = holdingGunNow;
			if (holdingGunNow && st.magLoaded && !st.deployed) {
				persistHipMagazine(player, st);
			}

			// 翻滚/滑铲及结束后 1 秒：右键是完全屏蔽的。玩家可能在这之前已经按住右键，
			// 仅让 `BowgunItem#use` 返回 fail 不会结束已经开始的 use，所以这里每 tick 权威兜底。
			if (aimInputLocked(player) && TkGun.isUsingActiveGun(player)
					&& TkGun.isGun(player.getActiveItem())) {
				player.stopUsingItem();
			}

			// 过热冷却
			if (st.overheatUntil > 0 && now >= st.overheatUntil) {
				st.overheatUntil = 0;
				st.heat = 0.0F;
				rebroadcast(player);
			}
			if (!st.deployed && now >= st.overheatUntil) {
				st.heat = Math.max(0.0F, st.heat - TkGun.HEAT_COOL);
			}
			// 连射窗口过期就把计数清掉：`/mechaniciancombat status` 里看到的"连射"才不是过期数字
			if (st.combo > 0 && now > st.comboWindowUntil) {
				st.combo = 0;
			}
			// 拉栓计时仅作为射击节奏闸；每发之后不额外播放栓声。
			// ⚠️ `boltAt` 本身还在用：它是"上一发的拉栓没走完之前不许出下一发"的节奏闸（见 tickShots），
			// 只把音效去掉，计时别删。
			if (st.boltAt > 0 && now >= st.boltAt) {
				st.boltAt = 0;
			}
			if (st.aimSoundAt > 0 && now >= st.aimSoundAt) {
				st.aimSoundAt = 0;
				if (TkGun.State.isAiming(st.state) && TkGun.holdingGun(player)) {
					playSound(player, isQuietStorm(player)
							? TkGun.SND_TENDRIL_CLICKS4 : TkGun.SND_BOLT,
							1.0F, 1.0F);
				}
			}
			if (st.reloadAuxSoundAt > 0 && now >= st.reloadAuxSoundAt) {
				st.reloadAuxSoundAt = 0;
				if (isQuietStorm(player) && st.state == TkGun.State.RELOAD
						&& TkGun.holdingGun(player)) {
					playSound(player, TkGun.SND_NEARBY_CLOSEST2, 1.0F, 1.0F);
				}
			}
			// 换弹第二声：弹夹到位（v4 素材 `换弹2.ogg`，动画里埋在 0.833s 处）
			if (st.reloadClickAt > 0 && now >= st.reloadClickAt) {
				st.reloadClickAt = 0;
				playSound(player, TkGun.SND_RELOAD2, 0.9F, 1.0F);
			}
			if (st.state == TkGun.State.RELOAD && isVeritasMainHand(player)) {
				playMeleeAnimationSounds(player, st, "reload",
						Math.max(0L, now - st.stateStarted) / 20.0D);
			}
			// 连发节奏（攻击帧出膛 + 逐发排队，见 tickShots）
			tickShots(player, st, now);
			// —— 专注（架枪）：把枪收起来就自动解除，并**立刻重播一包**（客户端靠 focus 位挑动画）——
			if (st.deployed && !TkGun.holdingGun(player)) {
				st.deployed = false;
				TkGun.LOGGER.info("[mechaniciancombat] 收枪了 -> 专注自动解除 玩家={}", player.getName().getString());
				rebroadcast(player);
			}
			// 枪离手时立即清理射击队列、动画与拉栓计时，禁止切换物品后继续补射。
			if (!TkGun.holdingGun(player)
					&& (!st.shotQueue.isEmpty() || st.shotAnimating || st.boltAt > 0)) {
				TkGun.LOGGER.info("[mechaniciancombat] 枪离手 -> 清掉排队的 {} 发（不再补射）玩家={}",
						st.shotQueue.size(), player.getName().getString());
				clearPendingShots(player, st, "枪离手");
			}
			// 空弹匣不会自动装填；装填入口仅为 GunReloadPayload。专注移动锁见 FocusMovementLockMixin，
			// 缓慢效果仅由退出专注和过热施加。
			// **翻滚的兜底检测**（2026-10-17）：用户报"翻滚（alt键）中断效果未能生效" —— 如果
			// combat_roll 的事件没到（按键被别的 mod 抢了、或它自己没触发），这里用"水平速度突然很大"
			// 来认这次翻滚。（事件正常触发时这条不会重复执行 —— 那时状态已经变成 ROLL 了。）
			// ⚠️ 阈值不能再用 0.35：冲刺加成 +50% 之后疾跑约 0.42 格/tick，会把"加速疾跑"误判成翻滚
			// （表现：过热 / Focus_over 动画被突然打断）。见 GunStateMachine#ROLL_DETECT_SPEED。
			// 冲刺加成窗口（`dashUntil`）里的高速也**不算**翻滚 —— 那本来就是我们自己给的奖励。
			if (st.state.isInterruptibleByRoll()
					&& now >= st.dashUntil
					&& player.getVelocity().horizontalLength() > GunStateMachine.ROLL_DETECT_SPEED) {
				interruptForRoll(player, st, "高速位移兜底");
			}
			//
			// ⚠️ 2026-10-17：服务端这条"按住左键自动连发"（靠扳机状态包）**删掉了** —— 用户报
			//    "按压一次打出两发"：那条包只要晚到/丢释放包，服务端就以为扳机还按着，于是自己又补一发；
			//    而客户端在专注里本来就会（按住超过 6 tick 后）每 5 tick 补一个**开火包**。
			//    现在连发只有一个来源（客户端补包），单击 = 一发，不会再出现"一下两发"。
			// 过热"不可移动" + 翻滚后的 3 秒加速冲刺（规则都在 GunStateMachine）
			GunStateMachine.tickImmovable(player, st, now);
			GunStateMachine.tickAtk3MovementLock(player, st);
			boolean armorDodgeChanged = tickArmorDodge(player, st, now);
			if (holdingBasicCombatWeapon(player)) {
				if (player.isOnGround() && st.state != TkGun.State.SKILL_JUMP) {
					st.basicCombatLastGroundedAt = now;
					if (canBasicCombatJumpFromState(st.state)
							&& (now <= st.basicCombatJumpBufferUntil
									|| (st.basicCombatJumpKeyHeld
											&& st.kineticSwordDodgeBoost))) {
						st.basicCombatJumpBufferUntil = 0L;
						startBasicCombatWeaponJump(player);
					}
				}
			} else {
				st.basicCombatJumpKeyHeld = false;
				st.basicCombatJumpBufferUntil = 0L;
				st.basicCombatLastGroundedAt = 0L;
			}
			if (holdingSilentStorm(player)) {
				if (player.isOnGround() && st.state != TkGun.State.SKILL_JUMP) {
					st.silentStormLastGroundedAt = now;
					boolean accelerated = now < st.dashUntil
							|| st.state == TkGun.State.SLIDE
							|| st.state == TkGun.State.SLIDE_READY;
					if (accelerated && canSilentStormJumpFromState(st.state)
							&& now <= st.silentStormJumpBufferUntil) {
						st.silentStormJumpBufferUntil = 0L;
						startSkillJump(player);
					}
				}
			} else {
				st.silentStormJumpBufferUntil = 0L;
				st.silentStormLastGroundedAt = 0L;
			}
			tickKineticSwordDodgeBoost(player, st, now);
			boolean dashChanged = GunStateMachine.tickDash(player, st, now);
			if (armorDodgeChanged || dashChanged) {
				rebroadcast(player);
			}
			GunStateMachine.tickNoJump(player, st, now);      // 散热期间屏蔽跳跃（属性修饰符）
			GunStateMachine.tickGunStepHeight(player);        // 持枪移动时自动跨 1 格
			// Alt 没有真正滚起来（被闪避锁/其它状态拒绝）时，别把 Z 永远吞掉：
			// 缓冲过期后退回普通专注切换。
			if (st.dodgeFocusQueued
					&& now > st.dodgeFocusQueuedAt + DODGE_COMBO_BUFFER_TICKS
					&& st.state != TkGun.State.ROLL
					&& st.state != TkGun.State.SLIDE
					&& st.state != TkGun.State.SLIDE_READY) {
				st.dodgeFocusQueued = false;
				st.dodgeFocusQueuedAt = 0;
				TkGun.LOGGER.info("[mechaniciancombat] Z+闪避组合缓冲过期（动作未开始）-> 按普通 Z 处理 玩家={}",
						player.getName().getString());
				startFocus(player);
			}
			// **翻滚快速蹲射预输入到点**：0.333s 前按下的 Z 在这里兑现（仅非枢德重炮）。
			// 必须放在"状态自然结束"之前，否则 ROLL 会先收成 IDLE，
			// 预输入就变成了普通举枪。
			if (st.state == TkGun.State.ROLL && st.rollFocusRequested
					&& st.rollFocusAt > 0 && now >= st.rollFocusAt) {
				TkGun.LOGGER.info("[mechaniciancombat] 翻滚快速蹲射预输入到点 -> 执行（第 {} tick）玩家={}",
						now - st.stateStarted, player.getName().getString());
				startFocus(player);
			}
			if (st.state == TkGun.State.ROLL && wantsMove(player)) {
				st.rollMoveIntent = true;
			}
			// Movement can begin after the single roll-end check. Exit the
			// recovery transition immediately instead of forcing a 4-tick
			// roll_to_idle segment before walking/running can take over.
			if (st.state == TkGun.State.ROLL_TO_IDLE
					&& TkGun.holdingGun(player) && wantsMove(player)) {
				st.stateUntil = 0;
				st.state = TkGun.State.IDLE;
				if (now < st.dashUntil) {
					player.setSprinting(true);
				}
				lockAimAfterDodge(st, now);
				broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
				TkGun.LOGGER.info("[mechaniciancombat] 翻滚收势期间出现移动输入 -> 立即切回行走/奔跑 玩家={}",
						player.getName().getString());
			}
			if ((st.state == TkGun.State.ROLL_TO_RUN
					|| st.state == TkGun.State.SLIDE_TO_RUN)
					&& now < st.dashUntil) {
				player.setSprinting(true);
			}
			tickMortar(player, st, now);
			tickHeavySprintBrake(player, st, now);
			tickVeritasRollDashBoost(player, st, now);
			st.lastX = player.getX();
			st.lastZ = player.getZ();
			if (st.veritasStandingPressAt > 0L) {
				if (!st.meleeInputHeld || st.state != TkGun.State.IDLE
						|| st.deployed || player.isUsingItem()
						|| !isVeritasMainHand(player) || !player.isOnGround()
						|| !SoulAnchorSkillService.allowsMeleeStart(player)) {
					st.veritasStandingPressAt = 0L;
				} else if (now - st.veritasStandingPressAt
						>= TkGun.VERITAS_STANDING_HOLD_TICKS) {
					st.veritasStandingPressAt = 0L;
					TkGun.LOGGER.info("[mechaniciancombat] standing Space hold -> ATK_EX-ready player={}",
							player.getName().getString());
					beginMelee(player, st, now, 4, false);
				}
			}
			if (player.isOnGround()) {
				st.veritasLastGroundedAt = now;
			}
			tickMelee(player, st, now);
			tickVeritasRoll(player, st, now);
			tickKineticSwordRunEntry(player, st, now);
			tickKineticSwordExPulls(player, st);
			deflectKineticSwordSpecialProjectiles(player, st);
			tickSkillJump(player, st, now);
			tickBasicCombatFallAttackQueue(player, st, now);
			tickSkillFallAttack(player, st, now);
			// 状态自然结束
			if (st.stateUntil > 0 && now >= st.stateUntil) {
				TkGun.State ended = st.state;
				com.tk.gun.state.MeleeSubMode endedMeleeMode =
						ended == TkGun.State.MELEE
								? com.tk.gun.state.MeleeSubMode.resolve(st)
								: com.tk.gun.state.MeleeSubMode.NONE;
				st.stateUntil = 0;
				st.state = TkGun.State.IDLE;
				boolean holding = TkGun.holdingGun(player);
				// 快速蹲射过门结束：立即解除翻滚/滑铲留下的右键瞄准锁。
				if (ended == TkGun.State.AIM_ROLL || ended == TkGun.State.AIM_SLIDE) {
					st.aimLockUntil = 0;
				}
				// Overheat final frame chains into the authored Focus_over state.
				if (ended == TkGun.State.FALL_ATTACK
						&& st.basicCombatFallAttackActive) {
					stopBasicCombatFallAttackThrust(player, st, now, false);
					st.basicCombatFallAttackActive = false;
					st.basicCombatFallAttackQueued = false;
					st.basicCombatFallAttackRunJump = false;
					st.basicCombatFallAttackHeld = false;
					st.basicCombatFallAttackThrustLocked = false;
					player.setNoGravity(false);
					broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
				} else if (ended == TkGun.State.OVERHEAT) {
					st.overheatUntil = 0;
					st.heat = 0.0F;
					if (holding) {
						setState(server, player, TkGun.State.OVER,
								TkGun.focusExitTicks(player));
					} else {
						broadcast(server, player, TkGun.State.IDLE, 0,
								st.heat);
					}
				} else if (ended == TkGun.State.MORTAR_READY
						|| ended == TkGun.State.FOCUS_TO_MORTAR) {
					if (holdingBowgun(player)) {
						setState(server, player, TkGun.State.MORTAR_HOLD,
								TkGun.MORTAR_HOLD_TICKS);
					} else {
						com.tk.gun.state.PlayerStateLifecycle.resetMortarState(st);
						broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
					}
				} else if (ended == TkGun.State.MORTAR_HOLD) {
					if (holdingBowgun(player)) {
						setState(server, player, TkGun.State.MORTAR_HOLD,
								TkGun.MORTAR_HOLD_TICKS);
					} else {
						com.tk.gun.state.PlayerStateLifecycle.resetMortarState(st);
						broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
					}
				} else if (ended == TkGun.State.MORTAR_FIRE) {
					if (!holdingBowgun(player)) {
						refundPendingMortarAmmo(player, st);
						com.tk.gun.state.PlayerStateLifecycle.resetMortarState(st);
						broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
					} else {
						setState(server, player, TkGun.State.MORTAR_HOLD,
								TkGun.MORTAR_HOLD_TICKS);
					}
				} else if (ended == TkGun.State.MORTAR_OVER) {
					com.tk.gun.state.PlayerStateLifecycle.resetMortarState(st);
					broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
				} else if (ended == TkGun.State.MELEE) {
					switch (endedMeleeMode) {
						case THUNDER_HAMMER_EX_RETURN -> {
							boolean keepExHeld = st.thunderHammerExHeld;
							boolean keepExQueued = st.thunderHammerExQueued;
							com.tk.gun.state.PlayerStateLifecycle
									.resetThunderHammerState(st);
							st.thunderHammerExHeld = keepExHeld;
							st.thunderHammerExQueued = keepExQueued;
							clearThunderHammerLaunches(st);
							st.meleeReturning = false;
							st.meleeCombo = 0;
							st.meleeInputHeld = false;
							st.meleeInputPressedAt = 0L;
							broadcast(server, player, TkGun.State.IDLE, 0,
									st.heat);
						}
						case THUNDER_HAMMER_RETURN -> {
							st.thunderHammerAttack = false;
							st.thunderHammerReturn = false;
							st.thunderHammerQueued = false;
							st.meleeCombo = 0;
							st.thunderHammerHitIndex = 0;
		st.meleeHitstopTicks = 0;
		st.meleeHitstopClaimedMask = 0;
							st.meleeReturning = false;
							st.meleeInputHeld = false;
							st.meleeInputPressedAt = 0L;
							broadcast(server, player, TkGun.State.IDLE, 0,
									st.heat);
						}
						case KINETIC_SWORD_RETURN -> {
							st.kineticSwordReturn = false;
							st.kineticSwordAttack = false;
							clearKineticSwordRunAttackInertia(st);
							st.kineticSwordQueued = false;
							st.kineticSwordSpecial = 0;
							st.kineticSwordSpecialQueued = 0;
							st.meleeReturning = false;
							st.meleeInputHeld = false;
							st.meleeInputPressedAt = 0L;
							broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
						}
						case VERITAS_DASH_ATTACK -> {
							boolean chainRun1 = st.meleeQueued;
							int returnStep = st.meleeCombo;
							boolean returnToRun = finishDashMelee(player, st, chainRun1);
							if (chainRun1) {
								TkGun.LOGGER.info("[mechaniciancombat] ATK_run -> ATK_run-1 player={}",
										player.getName().getString());
								beginMelee(player, st, now, 7, false);
							} else {
								beginMeleeReturn(player, st, returnStep, true, returnToRun);
							}
						}
						case VERITAS_RETURN -> {
							boolean finishingSpLoad = st.meleeSpLoadPhase;
							boolean wantSp = st.veritasSpQueued || st.veritasSpJumpHeld;
							st.meleeReturning = false;
							st.meleeSpLoadPhase = false;
							st.meleeDashReturn = false;
							st.meleeReturnToRun = false;
							st.veritasSpQueued = false;
							if (finishingSpLoad && wantSp
									&& hasVeritasSpAmmo(player, st)) {
								st.veritasSpShotsFired = 0;
								beginVeritasSpShot(player, st, now,
										TkGun.MELEE_STEP_ATK_SP_WINDUP);
							} else if (st.meleeQueued) {
								beginMelee(player, st, now,
										nextMeleeTap(st.meleeCombo), false);
							} else if (finishingSpLoad) {
								beginMeleeSpLoadToIdle(player, st);
							} else {
								st.meleeInputHeld = false;
								st.meleeInputPressedAt = 0L;
								st.veritasSpShotsFired = 0;
								st.veritasSpRecoilActive = false;
								broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
							}
						}
						case VERITAS_HOLD_OVER -> {
							beginMeleeReturn(player, st, 4, false, false);
						}
						default -> {
							if (TkGun.isVeritasSpWindupStep(st.meleeCombo)) {
								if (st.veritasSpShotsFired < TkGun.VERITAS_SP_MAX_SHOTS
										&& hasVeritasSpAmmo(player, st)) {
									boolean canChainMore = (st.veritasSpShotsFired + 1)
											< TkGun.VERITAS_SP_MAX_SHOTS;
									boolean wantLoop = canChainMore
											&& (st.veritasSpQueued || st.veritasSpJumpHeld)
											&& hasVeritasSpAmmoAfterCurrentShot(player, st);
									beginVeritasSpShot(player, st, now,
											wantLoop
													? TkGun.MELEE_STEP_ATK_SP2_CHAIN
													: TkGun.MELEE_STEP_ATK_SP_CHAIN);
								} else {
									st.meleeInputHeld = false;
									st.meleeInputPressedAt = 0L;
									st.veritasSpQueued = false;
									st.veritasSpShotsFired = 0;
									st.veritasSpRecoilActive = false;
									broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
								}
							} else if (TkGun.isVeritasSpReadyEndStep(st.meleeCombo)) {
								// Mode A (committed follow-up): finishing ATK_SP2_chain always fires
								// the committed next shot; loop again only if still holding/queued and
								// below max shots, otherwise end with full authored ATK_SP_chain tail.
								if (st.veritasSpShotsFired < TkGun.VERITAS_SP_MAX_SHOTS
										&& hasVeritasSpAmmo(player, st)) {
									boolean canChainMore = (st.veritasSpShotsFired + 1)
											< TkGun.VERITAS_SP_MAX_SHOTS;
									boolean wantLoop = canChainMore
											&& (st.veritasSpQueued || st.veritasSpJumpHeld)
											&& hasVeritasSpAmmoAfterCurrentShot(player, st);
									beginVeritasSpShot(player, st, now,
											wantLoop
													? TkGun.MELEE_STEP_ATK_SP2_CHAIN
													: TkGun.MELEE_STEP_ATK_SP_CHAIN);
								} else {
									st.meleeInputHeld = false;
									st.meleeInputPressedAt = 0L;
									st.veritasSpQueued = false;
									st.veritasSpShotsFired = 0;
									st.veritasSpRecoilActive = false;
									broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
								}
							} else if (TkGun.isVeritasSpIdleEndStep(st.meleeCombo)) {
								st.meleeInputHeld = false;
								st.meleeInputPressedAt = 0L;
								st.veritasSpQueued = false;
								st.veritasSpShotsFired = 0;
								st.veritasSpRecoilActive = false;
								broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
							} else if (TkGun.isMeleeExReadyStep(st.meleeCombo)) {
								beginMeleeHoldOver(player, st, now);
							} else if ((st.meleeCombo == 1 || st.meleeCombo == 2
									|| st.meleeCombo == 5 || st.meleeCombo == 7)
									&& isMeleeLongPress(st, now)) {
								TkGun.LOGGER.info("[mechaniciancombat] {} long press -> ATK_EX-ready player={}",
										TkGun.meleeAnimation(st.meleeCombo),
										player.getName().getString());
								beginMelee(player, st, now, 4, false);
							} else if (st.meleeCombo == 3
									&& isMeleeLongPress(st, now)) {
								TkGun.LOGGER.info("[mechaniciancombat] ATK_3 long press -> ATK_3-EX-ready player={}",
										player.getName().getString());
								beginMelee(player, st, now, 6, false);
							} else if (st.meleeQueued && (st.meleeCombo == 1
									|| st.meleeCombo == 2 || st.meleeCombo == 3
									|| st.meleeCombo == 5 || st.meleeCombo == 7)) {
								beginMelee(player, st, now, nextMeleeTap(st.meleeCombo), false);
							} else {
								beginMeleeReturn(player, st, st.meleeCombo, false, false);
							}
						}
					}
				} else if (ended == TkGun.State.ROLL) {
					boolean resumedMovement = st.rollMoveIntent || wantsMove(player);
					st.rollMoveIntent = false;
					if (holding && resumedMovement
							&& st.rollQuickFocusEligible) {
						if (now < st.dashUntil) {
							player.setSprinting(true);
						}
						lockAimAfterDodge(st, now);
						setState(server, player, TkGun.State.ROLL_TO_RUN,
								CombatRollHook.FOCUS_ROLL_RUN_TICKS);
						TkGun.LOGGER.info("[mechaniciancombat] 专注翻滚结束 -> focus-roll-run 进入奔跑 玩家={}",
								player.getName().getString());
					} else if (holding && isVeritasMainHand(player)) {
						st.rollStartedFromFocus = false;
						st.rollQuickFocusEligible = false;
						if (st.veritasRollDashQueued
								&& isVeritasGrounded(player, st, now)
								&& !st.deployed && !player.isUsingItem()
								&& SoulAnchorSkillService.allowsMeleeStart(player)) {
							st.veritasRollDashQueued = false;
							beginDashMelee(player, st, now);
							TkGun.LOGGER.info("[mechaniciancombat] 枢德翻滚结束 -> 衔接 ATK_run 玩家={}",
									player.getName().getString());
						} else {
							st.veritasRollDashQueued = false;
							if (resumedMovement && now < st.dashUntil) {
								player.setSprinting(true);
							}
							lockAimAfterDodge(st, now);
							broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
							TkGun.LOGGER.info("[mechaniciancombat] 枢德翻滚结束 -> 跳过 roll_to_idle 玩家={}",
									player.getName().getString());
						}
					} else if (holding && TkGun.isKineticSword(player)
							&& st.kineticSwordDodgeBoost) {
						st.rollStartedFromFocus = false;
						st.rollQuickFocusEligible = false;
						st.meleeDashStunHits.clear();
						if (resumedMovement) {
							player.setSprinting(true);
						}
						lockAimAfterDodge(st, now);
						broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
						TkGun.LOGGER.info("[mechaniciancombat] 逐岚之罡 idle_to_run 结束 -> 衔接奔跑/待机 玩家={}",
								player.getName().getString());
					} else if (holding && resumedMovement) {
						st.rollStartedFromFocus = false;
						st.rollQuickFocusEligible = false;
						if (now < st.dashUntil) {
							player.setSprinting(true);
						}
						lockAimAfterDodge(st, now);
						broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
						TkGun.LOGGER.info("[mechaniciancombat] 翻滚结束（检测到移动意图）-> 直接进入加速奔跑 玩家={}",
								player.getName().getString());
					} else {
						st.rollStartedFromFocus = false;
						st.rollQuickFocusEligible = false;
						TkGun.LOGGER.info("[mechaniciancombat] 翻滚结束（站定）-> roll_to_idle 玩家={}",
								player.getName().getString());
						setState(server, player, TkGun.State.ROLL_TO_IDLE,
								CombatRollHook.ROLL_TO_IDLE_TICKS);
					}
				} else if (ended == TkGun.State.ROLL_TO_IDLE) {
					st.rollStartedFromFocus = false;
					st.rollQuickFocusEligible = false;
					lockAimAfterDodge(st, now);
					broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
				} else if (ended == TkGun.State.ROLL_TO_RUN) {
					st.rollStartedFromFocus = false;
					st.rollQuickFocusEligible = false;
					if (now < st.dashUntil) {
						player.setSprinting(true);
					}
					lockAimAfterDodge(st, now);
					broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
				} else if (ended == TkGun.State.SLIDE) {
					clearVeritasSlideDash(player, st, now);
					if (holding && player.isUsingItem()) {
						lockAimAfterDodge(st, now);
						startSlideReady(player);
					} else if (holding) {
						boolean resumedMovement = st.kineticSwordMoveInput || wantsMove(player);
						boolean useRunRecovery = resumedMovement && now < st.dashUntil;
						lockAimAfterDodge(st, now);
						if (useRunRecovery) {
							if (now < st.dashUntil) {
								player.setSprinting(true);
							}
							setState(server, player, TkGun.State.SLIDE_TO_RUN,
									TkGun.SLIDE_TO_RUN_TICKS);
							TkGun.LOGGER.info("[mechaniciancombat] 滑铲结束（保持移动）-> sliding-run 玩家={}",
									player.getName().getString());
						} else {
							setState(server, player, TkGun.State.SLIDE_TO_IDLE,
									TkGun.SLIDE_TO_IDLE_TICKS);
							TkGun.LOGGER.info("[mechaniciancombat] 滑铲结束（{}）-> sliding-idle 玩家={}",
									resumedMovement ? "步行" : "站定",
									player.getName().getString());
						}
					} else {
						lockAimAfterDodge(st, now);
						broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
					}
				} else if (ended == TkGun.State.SLIDE_TO_RUN) {
					if (now < st.dashUntil) {
						player.setSprinting(true);
					}
					lockAimAfterDodge(st, now);
					broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
				} else if (ended == TkGun.State.SLIDE_TO_IDLE
						|| ended == TkGun.State.SLIDE_READY) {
					lockAimAfterDodge(st, now);
					broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
				} else if (st.deployed && holding && st.shotQueue.isEmpty()) {
					if (ended == TkGun.State.MORTAR_TO_FOCUS) {
						TkGun.KeyframeSound cue = TkGun.KEYFRAME_SOUNDS.get("reload2");
						if (cue != null) {
							playSound(player, cue.id(), cue.volume(), cue.pitch());
						}
					}
					if (ended == TkGun.State.RELOAD || ended == TkGun.State.OVER) {
						setState(server, player, TkGun.State.AIM_FAST, TkGun.AIM_TICKS_FAST);
					} else {
						// 打完了还架着枪 → **保持**在这一发动画的尾帧（别重播举枪动作）
						setState(server, player, TkGun.State.AIM_HOLD, 600);
					}
				} else {
					broadcast(server, player, TkGun.State.IDLE, 0, st.heat);
				}
			}
			tickKineticSwordSprintAttackQueue(player, st, now);
			tickSlideFastFocusInertia(player, st, now);
			tickAimRollGlide(player, st, now);
			tickSlide(player, st, now);
			tickAimSlow(player, st);
			tickLongAirborne(player, st, now);
		}
	}

	/** Maintains the Silent Storm leap until the first landing after takeoff. */
	private static void tickSkillJump(ServerPlayerEntity player, PState st, long now) {
		if (st.state != TkGun.State.SKILL_JUMP) {
			return;
		}
		boolean basicCombatJump = holdingBasicCombatWeapon(player);
		player.setSprinting(basicCombatJump
				&& st.kineticSwordRunJump);
		if (st.skillJumpHovering) {
			player.forwardSpeed = 0.0F;
			player.sidewaysSpeed = 0.0F;
			player.upwardSpeed = 0.0F;
			player.setNoGravity(true);
			player.fallDistance = 0.0F;
			player.setVelocity(0.0D, 0.0D, 0.0D);
			player.velocityModified = true;
			if (now < st.skillJumpHoverUntil) {
				return;
			}
			endSkillJumpHover(player, st);
			// Hover natural expiration automatically chains into thruster-boosted dive.
			startSkillFallAttack(player, st, now, true);
			TkGun.LOGGER.info("[mechaniciancombat] Silent Storm thruster hover ended -> auto fall_attack player={}",
					player.getName().getString());
			return;
		}
		if (!player.isOnGround()) {
			st.skillJumpAirborne = true;
			st.skillJumpPeakY = Math.max(st.skillJumpPeakY, player.getY());
			if (basicCombatJump) {
				if (!st.skillJumpThrusterFlight
						&& st.basicCombatJumpHeld
						&& st.basicCombatJumpKeyHeld
						&& now >= st.skillJumpStartedAt
								+ TkGun.MELEE_THRUSTER_HOLD_IGNITE_TICKS) {
					startBasicCombatJumpThruster(player, st, now);
				}
				if (st.skillJumpThrusterFlight) {
					tickBasicCombatJumpThruster(player, st, now);
				}
			}
			Vec3d velocity = player.getVelocity();
			boolean meleeThrusterFlight = basicCombatJump && st.skillJumpThrusterFlight;
			if (basicCombatJump && !meleeThrusterFlight
					&& st.basicCombatFallAttackQueued
					&& velocity.y <= 0.01D) {
				startBasicCombatFallAttack(player, st, now,
						st.kineticSwordRunJump, false);
				return;
			}
			if (!st.skillJumpFalling && !meleeThrusterFlight
					&& velocity.y <= 0.01D) {
				if (!st.skillJumpHoverConsumed) {
					st.skillJumpHoverConsumed = true;
					if (holdingSilentStorm(player)) {
						// Thruster hover removed: Silent Storm always auto-dives from apex,
						// retaining thruster boost (2x jump distance + shockwave/slide boost).
						boolean thrusterBoost = st.skillJumpThrusterFlight
								|| (com.tk.gun.item.BackpackUpgradeData.canUseJumpThruster(
										com.tk.gun.item.BackpackPlatform.stack(player))
									&& beginBackpackSpecialThrust(player, now,
											st.skillJumpStartedAt
													+ TkGun.SKILL_JUMP_THRUSTER_MAX_TICKS));
						if (thrusterBoost) {
							st.skillJumpThrusterFlight = true;
						}
						startSkillFallAttack(player, st, now, thrusterBoost);
						return;
					}
				}
				if (st.skillFallAttackQueued) {
					startSkillFallAttack(player, st, now);
					return;
				}
				st.skillJumpFalling = true;
				if (holdingBasicCombatWeapon(player)) {
					if (!st.kineticSwordRunJump) {
						stopKineticSwordDodgeBoost(player, st,
								"jump descent");
					}
					double fallFade = st.kineticSwordRunJump
							? 1.0D : TkGun.KINETIC_SWORD_JUMP_FALL_FADE;
					TkGun.LOGGER.info(
							"[mechaniciancombat] Kinetic Sword jump descent "
									+ "fade={} inherited={} player={}",
							fallFade,
							velocity.horizontalLength(),
							player.getName().getString());
				}
				// Silent Storm keeps its natural parabolic arc + gentle air steering
				// without abrupt apex horizontal velocity multiplication.
			}
			// Regular unboosted melee jumps keep full 100% client directional
			// air control throughout ascent and descent without server drag clamping.
		} else if (st.skillJumpAirborne
				|| now >= st.skillJumpStartedAt + 2L) {
			boolean kineticSwordLanding =
					holdingBasicCombatWeapon(player);
			if (st.skillJumpThrusterFlight) {
				finishBackpackSpecialThrust(player, now);
				st.skillJumpThrusterFlight = false;
			}
			st.skillJumpThrusterStartedAt = 0L;
			completeDodgeCooldownAfterSkillJump(st);
			if (kineticSwordLanding) {
				boolean resumeSprint = st.kineticSwordRunJump;
				if (!resumeSprint) {
					stopKineticSwordDodgeBoost(player, st,
							"jump landing");
				}
				st.skillJumpResumeSprint = resumeSprint;
				st.kineticSwordRunJump = false;
				st.basicCombatJumpHeld = false;
				st.basicCombatLastGroundedAt = now;
				Vec3d landVel = player.getVelocity();
				double groundedVy = Math.min(-0.08D, landVel.y);
				if (resumeSprint && st.kineticSwordMoveInput) {
					// Preserve horizontal sprint momentum and downward ground contact
					// so consecutive sprint jumps stay fluid without 1-tick air flicker.
					player.setVelocity(landVel.x * 0.72D, groundedVy, landVel.z * 0.72D);
				} else {
					player.setVelocity(0.0D, groundedVy, 0.0D);
				}
				player.velocityModified = true;
				spawnBasicCombatLandingFeedback(player);
			}
			if (st.skillJumpResumeSprint) {
				player.setSprinting(true);
			}
			st.skillJumpResumeSprint = false;
			st.stateUntil = now;
			// Consume pre-landing jump buffer or boosted hold-Space immediately on touchdown
			if (kineticSwordLanding
					&& (now <= st.basicCombatJumpBufferUntil
							|| (st.basicCombatJumpKeyHeld && st.kineticSwordDodgeBoost))) {
				st.state = TkGun.State.IDLE;
				st.basicCombatLastGroundedAt = now;
				st.basicCombatJumpBufferUntil = 0L;
				startBasicCombatWeaponJump(player);
				return;
			}
			TkGun.LOGGER.info("[mechaniciancombat] Silent Storm landing -> dodge cooldown complete player={}",
					player.getName().getString());
		}
		long jumpLifetime = st.skillJumpThrusterFlight
				? (com.tk.gun.item.ArmorUpgradeData
						.hasStriderHighEnergyEngine(player)
						? 600L : TkGun.SKILL_JUMP_THRUSTER_MAX_TICKS)
				: (basicCombatJump && st.skillJumpThrusterStartedAt > 0L
						? 400L : TkGun.SKILL_JUMP_MAX_TICKS);
		if (now >= st.skillJumpStartedAt + jumpLifetime) {
			if (st.skillJumpThrusterFlight) {
				finishBackpackSpecialThrust(player, now);
				st.skillJumpThrusterFlight = false;
				player.setNoGravity(false);
			}
			st.stateUntil = now;
		}
	}

	/**
	 * Ignites the jump backpack thruster when holding Space continuously during
	 * a Kinetic Sword or Thunder Hammer jump:
	 * <ul>
	 *   <li>Boosted jump ({@code kineticSwordRunJump == true}): switches to
	 *       falling glide pose with 40% reduced gravity and a decaying forward
	 *       burst push.</li>
	 *   <li>Normal jump ({@code kineticSwordRunJump == false}): stays in jump
	 *       ascent pose, climbs vertically with a decaying upward burst push,
	 *       and caps horizontal movement to walking speed.</li>
	 * </ul>
	 */
	private static boolean startBasicCombatJumpThruster(ServerPlayerEntity player,
			PState st, long now) {
		if (!holdingBasicCombatWeapon(player)
				|| !com.tk.gun.item.BackpackUpgradeData.canUseJumpThruster(
						com.tk.gun.item.BackpackPlatform.stack(player))) {
			return false;
		}
		long maxDuration = com.tk.gun.item.ArmorUpgradeData
				.hasStriderHighEnergyEngine(player) ? 600L : 200L;
		if (!beginBackpackSpecialThrust(player, now, now + maxDuration)) {
			return false;
		}
		st.skillJumpThrusterFlight = true;
		st.skillJumpThrusterStartedAt = now;
		st.stateUntil = Math.max(st.stateUntil, now + maxDuration);
		Vec3d vel = player.getVelocity();
		if (st.kineticSwordRunJump) {
			st.skillJumpFalling = true;
			double yaw = Math.toRadians(player.getYaw());
			double fwdX = -Math.sin(yaw);
			double fwdZ = Math.cos(yaw);
			double launchY = Math.max(vel.y, 0.02D);
			player.setVelocity(
					fwdX * TkGun.MELEE_THRUSTER_GLIDE_BURST_SPEED,
					launchY,
					fwdZ * TkGun.MELEE_THRUSTER_GLIDE_BURST_SPEED);
		} else {
			st.skillJumpFalling = false;
			double vx = vel.x;
			double vz = vel.z;
			double hLen = Math.hypot(vx, vz);
			if (hLen > TkGun.MELEE_THRUSTER_VERTICAL_WALK_SPEED) {
				double scale = TkGun.MELEE_THRUSTER_VERTICAL_WALK_SPEED / hLen;
				vx *= scale;
				vz *= scale;
			}
			boolean unlimitedHeight = com.tk.gun.item.ArmorUpgradeData
					.hasStriderHighEnergyEngine(player);
			double remainingLift = st.skillJumpOriginY
					+ TkGun.JUMP_BACKPACK_MAX_HEIGHT - player.getY();
			double rise = TkGun.MELEE_THRUSTER_VERTICAL_BURST_RISE;
			if (!unlimitedHeight) {
				double ceilingScale = MathHelper.clamp(
						remainingLift / TkGun.JUMP_BACKPACK_SOFT_CEILING_BAND,
						0.0D, 1.0D);
				rise = Math.max(0.0D, Math.min(rise * ceilingScale,
						Math.max(0.0D, remainingLift)));
			}
			player.setVelocity(vx, Math.max(vel.y, rise), vz);
		}
		player.velocityModified = true;
		rebroadcast(player);
		TkGun.LOGGER.info(
				"[mechaniciancombat] melee jump thruster ignited mode={} player={}",
				st.kineticSwordRunJump ? "boosted_glide" : "vertical_ascent",
				player.getName().getString());
		return true;
	}

	private static void tickBasicCombatJumpThruster(ServerPlayerEntity player,
			PState st, long now) {
		BackpackCharge bp = BACKPACK_STATES.get(player.getUuid());
		boolean bpActive = bp != null && bp.specialThrustActive
				&& !bp.jumpEnergyLocked && bp.jumpEnergyPixels > 0;
		if (!bpActive || !st.basicCombatJumpHeld || !st.basicCombatJumpKeyHeld) {
			st.skillJumpThrusterFlight = false;
			finishBackpackSpecialThrust(player, now);
			st.stateUntil = Math.max(st.stateUntil, now + 80L);
			rebroadcast(player);
			return;
		}
		long thrustAge = Math.max(0L, now - st.skillJumpThrusterStartedAt);
		Vec3d vel = player.getVelocity();
		if (st.kineticSwordRunJump) {
			st.skillJumpFalling = true;
			double decay = Math.exp(-thrustAge
					* TkGun.MELEE_THRUSTER_GLIDE_DECAY_RATE);
			double targetHoriz = TkGun.MELEE_THRUSTER_GLIDE_BASE_SPEED
					+ (TkGun.MELEE_THRUSTER_GLIDE_BURST_SPEED
							- TkGun.MELEE_THRUSTER_GLIDE_BASE_SPEED) * decay;
			double yaw = Math.toRadians(player.getYaw());
			double fwdX = -Math.sin(yaw);
			double fwdZ = Math.cos(yaw);
			double nextX = MathHelper.lerp(0.28D, vel.x, fwdX * targetHoriz);
			double nextZ = MathHelper.lerp(0.28D, vel.z, fwdZ * targetHoriz);
			// Counteract 40% of vanilla 0.08 blocks/tick^2 gravity (60% with High-Energy Engine).
			double gravityReduction = com.tk.gun.item.ArmorUpgradeData
					.hasStriderHighEnergyEngine(player)
					? TkGun.MELEE_THRUSTER_GLIDE_BOOT_GRAVITY_REDUCTION
					: TkGun.MELEE_THRUSTER_GLIDE_GRAVITY_REDUCTION;
			double nextY = vel.y + 0.08D * gravityReduction;
			player.setVelocity(nextX, nextY, nextZ);
			player.velocityModified = true;
		} else {
			st.skillJumpFalling = false;
			double decay = Math.exp(-thrustAge
					* TkGun.MELEE_THRUSTER_VERTICAL_DECAY_RATE);
			double targetVy = TkGun.MELEE_THRUSTER_VERTICAL_BASE_RISE
					+ (TkGun.MELEE_THRUSTER_VERTICAL_BURST_RISE
							- TkGun.MELEE_THRUSTER_VERTICAL_BASE_RISE) * decay;
			boolean unlimitedHeight = com.tk.gun.item.ArmorUpgradeData
					.hasStriderHighEnergyEngine(player);
			double remainingLift = st.skillJumpOriginY
					+ TkGun.JUMP_BACKPACK_MAX_HEIGHT - player.getY();
			if (!unlimitedHeight) {
				double ceilingScale = MathHelper.clamp(
						remainingLift / TkGun.JUMP_BACKPACK_SOFT_CEILING_BAND,
						0.0D, 1.0D);
				targetVy = Math.max(0.0D, Math.min(targetVy * ceilingScale,
						Math.max(0.0D, remainingLift)));
			}
			double nextY = MathHelper.lerp(0.36D, vel.y, targetVy);
			if (!unlimitedHeight && remainingLift <= 0.0D && nextY > 0.0D) {
				nextY = 0.0D;
			}
			double vx = vel.x;
			double vz = vel.z;
			double hLen = Math.hypot(vx, vz);
			if (hLen > TkGun.MELEE_THRUSTER_VERTICAL_WALK_SPEED) {
				double scale = TkGun.MELEE_THRUSTER_VERTICAL_WALK_SPEED / hLen;
				vx *= scale;
				vz *= scale;
			}
			player.setVelocity(vx, nextY, vz);
			player.velocityModified = true;
		}
	}

	private static void spawnBasicCombatLandingFeedback(ServerPlayerEntity player) {
		ServerWorld world = player.getServerWorld();
		BlockPos stepPos = player.getSteppingPos();
		net.minecraft.block.BlockState ground = world.getBlockState(stepPos);
		if (!ground.isAir()) {
			world.spawnParticles(
					new net.minecraft.particle.BlockStateParticleEffect(
							ParticleTypes.BLOCK, ground),
					player.getX(), player.getY() + 0.05D, player.getZ(),
					6, 0.25D, 0.04D, 0.25D, 0.08D);
			world.playSound(null, player.getX(), player.getY(), player.getZ(),
					ground.getSoundGroup().getStepSound(),
					SoundCategory.PLAYERS, 0.45F, 0.92F);
		}
	}

	private static void endSkillJumpHover(ServerPlayerEntity player, PState st) {
		st.skillJumpHovering = false;
		st.skillJumpHoverUntil = 0L;
		st.skillJumpFalling = true;
		player.setNoGravity(false);
		player.setVelocity(0.0D, -0.08D, 0.0D);
		player.velocityModified = true;
		rebroadcast(player);
	}

	private static void startSkillFallAttack(ServerPlayerEntity player,
											 PState st, long now) {
		startSkillFallAttack(player, st, now, false);
	}

	private static void startSkillFallAttack(ServerPlayerEntity player,
											 PState st, long now,
											 boolean extendedDetection) {
		if (st.state != TkGun.State.SKILL_JUMP || !holdingSilentStorm(player)
				|| st.skillFallImpactDone) {
			return;
		}
		st.skillJumpFalling = true;
		st.skillFallAttackQueued = false;
		st.skillFallDiveStarted = true;
		st.skillFallImpactDone = false;
		st.skillFallHeatEffectStarted = true;
		st.skillFallExtendedDetection = extendedDetection;
		// false = airborne dive clip ("fall"); true = ground-impact slide clip ("fall_attack").
		st.skillFallTailPose = false;
		st.skillFallSlowUntil = now;
		st.skillFallStartY = player.getY();
		st.skillFallDiveTicks = 0;
		st.skillFallAimGround = resolveFallAttackGroundTarget(player);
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
		// Seamless dive: no airborne stall; immediately begin accelerating along crosshair.
		player.setNoGravity(false);
		player.fallDistance = 0.0F;
		setState(player.getServer(), player, TkGun.State.FALL_ATTACK,
				TkGun.SKILL_FALL_ATTACK_MAX_TICKS);
		startFallAttackHeatEffect(player);
		Vec3d from = player.getBoundingBox().getCenter();
		Vec3d direction = st.skillFallAimGround != null
				? clampDiveDirection(st.skillFallAimGround.subtract(from), player)
				: clampDiveDirection(player.getRotationVec(1.0F), player);
		direction = direction.lengthSquared() < 1.0E-8D
				? new Vec3d(0.0D, -1.0D, 0.0D) : direction.normalize();
		st.skillFallDiveTicks = 1;
		player.setVelocity(direction.multiply(TkGun.SKILL_FALL_DIVE_SPEED_MIN));
		player.velocityModified = true;
		TkGun.LOGGER.info("[mechaniciancombat] fall_attack started seamlessly aimGround={} player={}",
				st.skillFallAimGround != null, player.getName().getString());
	}

	/**
	 * Immediately enters airborne FALL_ATTACK on right-click for Thunder Hammer
	 * (full implementation) and Kinetic Sword (reserved landing hook).
	 * <ul>
	 *   <li>Hold right-click (>= 2 ticks) with Jump Thruster + fuel: ignites 8x
	 *       overdrive boost while holding the fall-attack tail pose (vertical
	 *       constant climb or boosted constant-forward climb with yaw steering).</li>
	 *   <li>Tap right-click (< 2 ticks), release, empty fuel, or no thruster:
	 *       finishes the 0.25s slow-descent windup to tail frame then plunges.</li>
	 *   <li>No right-click input: leaves Space jump & 1x thruster untouched.</li>
	 * </ul>
	 */
	private static void armBasicCombatFallAttack(ServerPlayerEntity player,
			PState st, long now) {
		if (player == null || !player.isAlive() || player.isOnGround()
				|| !holdingBasicCombatWeapon(player)
				|| player.isTouchingWater() || player.isInLava()
				|| player.hasVehicle() || player.isFallFlying()
				|| player.getAbilities().flying
				|| com.tk.gun.block.ArmorDressingStationService.isMounted(player)) {
			return;
		}
		if (st.state == TkGun.State.FALL_ATTACK || st.state == TkGun.State.MELEE) {
			return;
		}
		if (st.state == TkGun.State.SKILL_JUMP) {
			st.skillJumpPeakY = Math.max(st.skillJumpPeakY, player.getY());
			startBasicCombatFallAttack(player, st, now,
					st.kineticSwordRunJump, st.skillJumpThrusterFlight);
			return;
		}
		if (st.state == TkGun.State.IDLE) {
			st.skillJumpOriginX = player.getX();
			st.skillJumpOriginZ = player.getZ();
			st.skillJumpPeakY = Math.max(player.getY() + player.fallDistance,
					player.getY());
			startBasicCombatFallAttack(player, st, now, false, false);
		}
	}

	private static void tickBasicCombatFallAttackQueue(
			ServerPlayerEntity player, PState st, long now) {
		if (!st.basicCombatFallAttackQueued) {
			return;
		}
		if (!holdingBasicCombatWeapon(player) || player.isOnGround()
				|| player.isTouchingWater() || player.isInLava()
				|| player.hasVehicle() || player.isFallFlying()
				|| player.getAbilities().flying) {
			st.basicCombatFallAttackQueued = false;
			return;
		}
		st.skillJumpPeakY = Math.max(st.skillJumpPeakY, player.getY());
		if (st.state == TkGun.State.IDLE && player.getVelocity().y <= 0.01D) {
			startBasicCombatFallAttack(player, st, now, false, false);
		}
	}

	private static void startBasicCombatFallAttack(ServerPlayerEntity player,
			PState st, long now, boolean runJump, boolean inheritThruster) {
		if (player.getServer() == null) {
			return;
		}
		st.skillJumpThrusterFlight = false;
		st.basicCombatJumpHeld = false;
		st.basicCombatFallAttackQueued = false;
		boolean swordReservedSprintFall = holdingKineticSword(player) && runJump;
		st.basicCombatFallAttackActive = true;
		st.basicCombatFallAttackRunJump = runJump;
		st.kineticSwordRunJump = runJump;
		st.basicCombatFallAttackHeld = true;
		st.basicCombatFallAttackThrustLocked = swordReservedSprintFall;
		st.basicCombatFallAttackThrusting = false;
		st.basicCombatFallAttackPlungeKicked = false;
		if (inheritThruster) {
			if (swordReservedSprintFall) {
				// Sprint-jump fall-attack clips for Kinetic Sword are still reserved;
				// do not escalate or inherit into 8x thruster overdrive boost.
				finishBackpackSpecialThrust(player, now);
			} else {
				BackpackCharge bp = BACKPACK_STATES.get(player.getUuid());
				if (bp != null && bp.specialThrustActive
						&& !bp.jumpEnergyLocked && bp.jumpEnergyPixels > 0) {
					long maxDuration = com.tk.gun.item.ArmorUpgradeData
							.hasStriderHighEnergyEngine(player) ? 600L : 200L;
					bp.specialThrustUntil = Math.max(bp.specialThrustUntil,
							now + maxDuration);
					st.basicCombatFallAttackThrusting = true;
				}
			}
		}
		st.basicCombatFallAttackOriginX = st.skillJumpOriginX;
		st.basicCombatFallAttackOriginZ = st.skillJumpOriginZ;
		st.basicCombatFallAttackLastX = player.getX();
		st.basicCombatFallAttackLastZ = player.getZ();
		st.basicCombatFallAttackPathDist = Math.hypot(
				player.getX() - st.skillJumpOriginX,
				player.getZ() - st.skillJumpOriginZ);
		st.basicCombatFallAttackPeakY = Math.max(
				Math.max(st.skillJumpPeakY, player.getY()),
				player.getY() + player.fallDistance);
		st.shotSeq++;
		setState(player.getServer(), player, TkGun.State.FALL_ATTACK,
				TkGun.BASIC_COMBAT_FALL_ATTACK_MAX_TICKS);
		if (holdingKineticSword(player) && !runJump) {
			st.meleePlayedSoundCues.clear();
			st.kineticSwordSpecialEffectX = Double.NaN;
			playMeleeAnimationSounds(player, st, "GS_ATK_6_EX2", 0.0D);
			playMeleeSoundAt(player, st, TkGun.SND_BREEZE_IDLE_AIR4, 1.0F);
		} else {
			playMeleeSound(player, "skill_spark", 0.45F, 1.25F);
		}
		TkGun.LOGGER.info(
				"[mechaniciancombat] basic combat fall-attack started runJump={} inheritedThrust={} peakY={} weapon={} player={}",
				runJump, st.basicCombatFallAttackThrusting,
				round3(st.basicCombatFallAttackPeakY),
				TkGun.definition(player).id(),
				player.getName().getString());
	}

	private static void stopBasicCombatFallAttackThrust(
			ServerPlayerEntity player, PState st, long now, boolean lockReignite) {
		if (lockReignite) {
			st.basicCombatFallAttackThrustLocked = true;
		}
		if (st.basicCombatFallAttackThrusting) {
			st.basicCombatFallAttackThrusting = false;
			finishBackpackSpecialThrust(player, now);
		}
	}

	private static void tickBasicCombatFallAttack(ServerPlayerEntity player,
			PState st, long now) {
		if (!holdingBasicCombatWeapon(player)
				|| player.isTouchingWater() || player.isInLava()
				|| player.hasVehicle() || player.isFallFlying()
				|| player.getAbilities().flying
				|| com.tk.gun.block.ArmorDressingStationService.isMounted(player)) {
			stopBasicCombatFallAttackThrust(player, st, now, true);
			st.basicCombatFallAttackActive = false;
			st.basicCombatFallAttackQueued = false;
			st.basicCombatFallAttackRunJump = false;
			st.basicCombatFallAttackHeld = false;
			player.setNoGravity(false);
			if (player.getServer() != null) {
				st.state = TkGun.State.IDLE;
				st.stateUntil = 0L;
				broadcast(player.getServer(), player, TkGun.State.IDLE, 0, st.heat);
			}
			return;
		}
		st.basicCombatFallAttackPeakY = Math.max(
				st.basicCombatFallAttackPeakY, player.getY());
		double stepHoriz = Math.hypot(
				player.getX() - st.basicCombatFallAttackLastX,
				player.getZ() - st.basicCombatFallAttackLastZ);
		if (stepHoriz < 4.0D) {
			st.basicCombatFallAttackPathDist += stepHoriz;
		}
		st.basicCombatFallAttackLastX = player.getX();
		st.basicCombatFallAttackLastZ = player.getZ();
		if (player.isOnGround()) {
			stopBasicCombatFallAttackThrust(player, st, now, true);
			onBasicCombatFallAttackLand(player, st, now, player.getY());
			return;
		}
		long elapsed = Math.max(0L, now - st.stateStarted);
		boolean swordNormalEx2 = holdingKineticSword(player)
				&& !st.basicCombatFallAttackRunJump;
		boolean swordReservedSprintFall = holdingKineticSword(player)
				&& st.basicCombatFallAttackRunJump;
		if (!swordReservedSprintFall
				&& !st.basicCombatFallAttackThrusting
				&& !st.basicCombatFallAttackThrustLocked
				&& st.basicCombatFallAttackHeld
				&& elapsed >= TkGun.BASIC_COMBAT_FALL_ATTACK_THRUST_HOLD_TICKS) {
			long maxDuration = com.tk.gun.item.ArmorUpgradeData
					.hasStriderHighEnergyEngine(player) ? 600L : 200L;
			if (beginBackpackSpecialThrust(player, now, now + maxDuration)) {
				st.basicCombatFallAttackThrusting = true;
				TkGun.LOGGER.info(
						"[mechaniciancombat] basic combat fall-attack 8x overdrive ignited runJump={} weapon={} player={}",
						st.basicCombatFallAttackRunJump,
						TkGun.definition(player).id(),
						player.getName().getString());
			} else {
				st.basicCombatFallAttackThrustLocked = true;
			}
		}
		if (st.basicCombatFallAttackThrusting) {
			BackpackCharge bp = BACKPACK_STATES.get(player.getUuid());
			boolean bpActive = bp != null && bp.specialThrustActive
					&& !bp.jumpEnergyLocked && bp.jumpEnergyPixels > 0;
			if (!bpActive || !st.basicCombatFallAttackHeld) {
				stopBasicCombatFallAttackThrust(player, st, now, true);
				if (swordNormalEx2 && elapsed >= TkGun.KINETIC_SWORD_EX2_TICKS) {
					launchKineticSwordFallAttackEx3(player, st, now);
					return;
				}
			} else {
				player.setNoGravity(false);
				Vec3d vel = player.getVelocity();
				boolean isHammer = TkGun.isThunderHammer(player);
				if (st.basicCombatFallAttackRunJump) {
					// Boosted fall-attack overdrive: Thunder Hammer maps camera pitch to
					// climb / level skim / active high-speed dive; other weapons keep climb.
					double yaw = Math.toRadians(player.getYaw());
					double fwdX = -Math.sin(yaw);
					double fwdZ = Math.cos(yaw);
					float pitch = player.getPitch();
					double diveBoost = isHammer && pitch > 10.0F
							? 1.0D + Math.min(0.18D, (pitch - 10.0D) / 35.0D * 0.18D)
							: 1.0D;
					double targetHoriz = TkGun.MELEE_THRUSTER_GLIDE_BURST_SPEED * diveBoost;
					double targetVy = isHammer
							? TkGun.thunderHammerBoostedFallTargetVy(pitch)
							: TkGun.MELEE_THRUSTER_BOOSTED_CLIMB_VY;
					double nextX = MathHelper.lerp(0.35D, vel.x, fwdX * targetHoriz);
					double nextZ = MathHelper.lerp(0.35D, vel.z, fwdZ * targetHoriz);
					double nextY = MathHelper.lerp(0.36D, vel.y, targetVy);
					Vec3d nextVel = new Vec3d(nextX, nextY, nextZ);
					player.setVelocity(nextVel);
					player.velocityModified = true;
					if (isHammer && (now & 1L) == 0L) {
						ServerWorld world = player.getServerWorld();
						world.spawnParticles(ParticleTypes.ELECTRIC_SPARK,
								player.getX() - fwdX * 0.45D,
								player.getY() + 0.95D,
								player.getZ() - fwdZ * 0.45D,
								2, 0.16D, 0.16D, 0.16D, 0.04D);
						world.spawnParticles(ParticleTypes.FLAME,
								player.getX() - fwdX * 0.55D,
								player.getY() + 0.85D,
								player.getZ() - fwdZ * 0.55D,
								1, 0.08D, 0.08D, 0.08D, 0.02D);
					}
					if (isHammer && nextY < -0.18D
							&& tryThunderHammerFallLookahead(player, st, now, nextVel)) {
						return;
					}
				} else {
					// Vertical fall-attack overdrive: constant non-decaying vertical climb.
					double nextY = MathHelper.lerp(0.40D, vel.y,
							TkGun.MELEE_THRUSTER_VERTICAL_BURST_RISE);
					double vx = vel.x;
					double vz = vel.z;
					double hLen = Math.hypot(vx, vz);
					if (hLen > TkGun.MELEE_THRUSTER_VERTICAL_WALK_SPEED) {
						double scale = TkGun.MELEE_THRUSTER_VERTICAL_WALK_SPEED / hLen;
						vx *= scale;
						vz *= scale;
					}
					player.setVelocity(vx, nextY, vz);
					player.velocityModified = true;
					if (isHammer && (now & 1L) == 0L) {
						ServerWorld world = player.getServerWorld();
						world.spawnParticles(ParticleTypes.ELECTRIC_SPARK,
								player.getX(), player.getY() + 0.55D, player.getZ(),
								2, 0.20D, 0.12D, 0.20D, 0.03D);
					}
				}
				player.fallDistance = 0.0F;
				return;
			}
		}
		if (elapsed < TkGun.BASIC_COMBAT_FALL_ATTACK_WINDUP_TICKS) {
			player.setNoGravity(true);
			if (swordNormalEx2) {
				// Align Kinetic Sword normal-jump EX2 windup with ground EX2 hover freeze.
				player.setVelocity(0.0D, 0.0D, 0.0D);
			} else {
				// Slow descent while the 0.25 s fall-attack windup clip plays up to its tail frame.
				Vec3d vel = player.getVelocity();
				double nextY = MathHelper.lerp(0.45D, vel.y,
						TkGun.BASIC_COMBAT_FALL_ATTACK_SLOW_DESCENT_VY);
				player.setVelocity(vel.x * 0.92D, nextY, vel.z * 0.92D);
			}
			player.velocityModified = true;
		} else {
			// For Kinetic Sword normal-jump EX2, reaching tick 5 without active thruster
			// overdrive (no thruster, depleted fuel, or right-click released) automatically
			// chains into EX3 high-speed plunge, matching grounded EX2 -> EX3.
			if (swordNormalEx2) {
				launchKineticSwordFallAttackEx3(player, st, now);
				return;
			}
			// Tail frame reached (and thrust released/empty/absent): apply crisp plunge
			// velocity kick once and hold the overhead pose until landing / lookahead trigger.
			player.setNoGravity(false);
			Vec3d vel = player.getVelocity();
			if (!swordNormalEx2 && !st.basicCombatFallAttackPlungeKicked) {
				st.basicCombatFallAttackPlungeKicked = true;
				if (vel.y > TkGun.BASIC_COMBAT_FALL_ATTACK_PLUNGE_VY) {
					vel = new Vec3d(vel.x, TkGun.BASIC_COMBAT_FALL_ATTACK_PLUNGE_VY, vel.z);
					player.setVelocity(vel);
					player.velocityModified = true;
				}
			}
			// Velocity-vector + entity lookahead pre-trigger for Thunder Hammer:
			// predicts pos + vel * 2.5 ticks so oblique high-speed dives neither
			// misfire over low walls nor slam late on slopes/boss heads.
			if (TkGun.isThunderHammer(player) && vel.y < -0.10D
					&& tryThunderHammerFallLookahead(player, st, now, vel)) {
				return;
			}
		}
		player.fallDistance = 0.0F;
	}

	private static boolean tryThunderHammerFallLookahead(ServerPlayerEntity player,
			PState st, long now, Vec3d vel) {
		Vec3d rayStart = player.getPos().add(0.0D, 0.10D, 0.0D);
		Vec3d delta = vel.multiply(TkGun.THUNDER_HAMMER_FALL_LOOKAHEAD_ETA_TICKS);
		if (delta.y > -0.35D) {
			delta = new Vec3d(delta.x, -0.35D, delta.z);
		}
		double deltaLen = delta.length();
		if (deltaLen > TkGun.THUNDER_HAMMER_FALL_LOOKAHEAD_MAX_RAY) {
			delta = delta.multiply(
					TkGun.THUNDER_HAMMER_FALL_LOOKAHEAD_MAX_RAY / deltaLen);
		}
		Vec3d rayEnd = rayStart.add(delta);
		ServerWorld world = player.getServerWorld();
		net.minecraft.util.hit.BlockHitResult hit = world.raycast(
				new RaycastContext(
						rayStart, rayEnd,
						RaycastContext.ShapeType.COLLIDER,
						RaycastContext.FluidHandling.NONE,
						player));
		if (hit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK) {
			stopBasicCombatFallAttackThrust(player, st, now, true);
			onBasicCombatFallAttackLand(player, st, now, hit.getPos().y);
			return true;
		}
		Box search = new Box(rayStart, rayEnd).expand(0.85D);
		for (LivingEntity candidate : world.getEntitiesByClass(
				LivingEntity.class, search,
				entity -> entity != player && entity.isAlive()
						&& entity.canHit() && !entity.isSpectator()
						&& CombatTargeting.isTargetable(entity))) {
			if (sweptSphereOverlapsBox(rayStart, rayEnd, 0.65D,
					candidate.getBoundingBox())) {
				stopBasicCombatFallAttackThrust(player, st, now, true);
				onBasicCombatFallAttackLand(player, st, now, candidate.getY());
				return true;
			}
		}
		return false;
	}

	private static boolean hasTargetUnderThunderHammer(ServerPlayerEntity player) {
		Box underfoot = player.getBoundingBox().stretch(0.0D, -1.25D, 0.0D).expand(0.45D, 0.0D, 0.45D);
		return !player.getServerWorld().getEntitiesByClass(
				LivingEntity.class, underfoot,
				entity -> entity != player && entity.isAlive()
						&& entity.canHit() && !entity.isSpectator()
						&& CombatTargeting.isTargetable(entity)).isEmpty();
	}

	private static void cancelThunderHammerFallAttackMidair(
			ServerPlayerEntity player, PState st, long now,
			float dirX, float dirZ) {
		stopBasicCombatFallAttackThrust(player, st, now, true);
		st.basicCombatFallAttackActive = false;
		st.basicCombatFallAttackQueued = false;
		st.basicCombatFallAttackRunJump = false;
		st.basicCombatFallAttackHeld = false;
		st.basicCombatFallAttackThrustLocked = false;
		st.basicCombatFallAttackPlungeKicked = false;
		st.basicCombatFallAttackPathDist = 0.0D;
		st.kineticSwordRunJump = false;
		player.setNoGravity(false);
		player.fallDistance = 0.0F;
		BackpackCharge bp = BACKPACK_STATES.get(player.getUuid());
		if (bp != null && bp.jumpEnergyPixels > 0) {
			int cost = Math.max(2, (int) Math.round(
					TkGun.JUMP_BACKPACK_ENERGY_MAX_PIXELS
							* TkGun.THUNDER_HAMMER_FALL_CANCEL_ENERGY_FRACTION));
			bp.jumpEnergyPixels = Math.max(0, bp.jumpEnergyPixels - cost);
			syncBackpackStatus(player, bp, now);
		}
		Vec3d vel = player.getVelocity();
		double impulseX = vel.x * 0.65D;
		double impulseZ = vel.z * 0.65D;
		double dirLen = Math.hypot(dirX, dirZ);
		if (dirLen > 1.0E-3D) {
			impulseX = (dirX / dirLen) * 0.38D;
			impulseZ = (dirZ / dirLen) * 0.38D;
		}
		player.setVelocity(impulseX, Math.max(vel.y * 0.35D, 0.16D), impulseZ);
		player.velocityModified = true;
		playSound(player, TkGun.SND_VENT, 0.65F, 1.35F);
		player.getServerWorld().spawnParticles(ParticleTypes.POOF,
				player.getX(), player.getY() + 0.75D, player.getZ(),
				8, 0.25D, 0.18D, 0.25D, 0.05D);
		if (player.getServer() != null) {
			st.state = TkGun.State.IDLE;
			st.stateUntil = 0L;
			broadcast(player.getServer(), player, TkGun.State.IDLE, 0, st.heat);
		}
		TkGun.LOGGER.info(
				"[mechaniciancombat] thunder hammer fall-attack cancelled mid-air via Dodge player={}",
				player.getName().getString());
	}

	/**
	 * Unified landing-attack dispatch for basic combat weapons after a
	 * right-click fall-attack. Thunder Hammer executes GH-EX_ATK_fall_slam;
	 * Kinetic Sword invokes the reserved hook awaiting authored sword clips.
	 */
	private static void onBasicCombatFallAttackLand(ServerPlayerEntity player,
			PState st, long now, double resolvedLandY) {
		double fallHeight = Math.max(0.0D,
				st.basicCombatFallAttackPeakY - resolvedLandY);
		double horizontalDist = Math.hypot(
				player.getX() - st.basicCombatFallAttackOriginX,
				player.getZ() - st.basicCombatFallAttackOriginZ);
		double pathDist = st.basicCombatFallAttackPathDist;
		boolean runJump = st.basicCombatFallAttackRunJump;
		Vec3d landVel = player.getVelocity();
		st.basicCombatFallAttackActive = false;
		st.basicCombatFallAttackQueued = false;
		st.basicCombatFallAttackRunJump = false;
		st.basicCombatFallAttackHeld = false;
		st.basicCombatFallAttackThrusting = false;
		st.basicCombatFallAttackThrustLocked = false;
		st.basicCombatFallAttackPlungeKicked = false;
		st.basicCombatFallAttackPathDist = 0.0D;
		st.kineticSwordRunJump = false;
		st.basicCombatLastGroundedAt = now;
		player.setNoGravity(false);
		player.fallDistance = 0.0F;
		completeDodgeCooldownAfterSkillJump(st);
		if (TkGun.isThunderHammer(player)) {
			float damage = TkGun.thunderHammerCombinedFallDamage(
					runJump, fallHeight, horizontalDist, pathDist);
			float slamScale = (float) MathHelper.clamp(
					0.95D + (damage - TkGun.THUNDER_HAMMER_DAMAGE) * 0.015D,
					0.95D, 1.55D);
			stopKineticSwordDodgeBoost(player, st, "thunder hammer fall-attack land");
			double carryVx = 0.0D;
			double carryVz = 0.0D;
			if (!player.isOnGround() || runJump) {
				carryVx = landVel.x * TkGun.THUNDER_HAMMER_FALL_SLAM_CARRY_FACTOR;
				carryVz = landVel.z * TkGun.THUNDER_HAMMER_FALL_SLAM_CARRY_FACTOR;
				double carryLen = Math.hypot(carryVx, carryVz);
				if (carryLen > TkGun.THUNDER_HAMMER_FALL_SLAM_CARRY_MAX) {
					double s = TkGun.THUNDER_HAMMER_FALL_SLAM_CARRY_MAX / carryLen;
					carryVx *= s;
					carryVz *= s;
				}
			}
			st.thunderHammerCarryVx = carryVx;
			st.thunderHammerCarryVz = carryVz;
			st.thunderHammerExAimValid = true;
			st.thunderHammerExAimYaw = player.getYaw();
			st.thunderHammerExStage = TkGun.THUNDER_HAMMER_EX_STAGE_FALL_SLAM;
			st.thunderHammerExFullChargeRelease = false;
			st.thunderHammerFallAttackNoStrongKnockback = true;
			st.thunderHammerFallAttackDamage = damage;
			st.thunderHammerFallAttackSlamScale = slamScale;
			beginThunderHammerExAttack(player, st, now);
			TkGun.LOGGER.info(
					"[mechaniciancombat] thunder hammer fall-attack landed (lookahead={}) runJump={} fallH={} horizD={} pathD={} carry={} damage={} player={}",
					!player.isOnGround(), runJump, round3(fallHeight),
					round3(horizontalDist), round3(pathDist),
					round3(Math.hypot(carryVx, carryVz)), round3(damage),
					player.getName().getString());
			return;
		}
		onKineticSwordFallAttackLandReserved(
				player, st, now, runJump, fallHeight, horizontalDist);
	}

	/**
	 * Transitions Kinetic Sword normal-jump fall-attack (GS_ATK_6_EX2) directly
	 * into the authored GS_ATK_6_EX3 aerial slam upon right-click release (or
	 * fuel exhaustion / early touchdown), landing on EX3's tail frame to match
	 * the grounded EX6 -> EX2 -> EX3 mechanic.
	 */
	private static void launchKineticSwordFallAttackEx3(
			ServerPlayerEntity player, PState st, long now) {
		stopBasicCombatFallAttackThrust(player, st, now, true);
		st.basicCombatFallAttackActive = false;
		st.basicCombatFallAttackQueued = false;
		st.basicCombatFallAttackRunJump = false;
		st.basicCombatFallAttackHeld = false;
		st.basicCombatFallAttackThrusting = false;
		st.basicCombatFallAttackThrustLocked = false;
		st.basicCombatFallAttackPlungeKicked = false;
		st.kineticSwordRunJump = false;
		st.kineticSwordSpecialEffectX = Double.NaN;
		player.setNoGravity(false);
		player.fallDistance = 0.0F;
		completeDodgeCooldownAfterSkillJump(st);
		beginKineticSwordSpecial(player, st, now, TkGun.KINETIC_SWORD_SPECIAL_EX3);
		TkGun.LOGGER.info(
				"[mechaniciancombat] kinetic sword normal-jump EX2 -> EX3 player={}",
				player.getName().getString());
	}

	/**
	 * Landing-attack dispatch for Kinetic Sword. Normal-jump fall-attack chains
	 * into GS_ATK_6_EX3; sprint-jump fall-attack remains reserved awaiting clips.
	 */
	private static void onKineticSwordFallAttackLandReserved(
			ServerPlayerEntity player, PState st, long now,
			boolean runJump, double fallHeight, double horizontalDist) {
		if (!runJump) {
			launchKineticSwordFallAttackEx3(player, st, now);
			return;
		}
		Vec3d landVel = player.getVelocity();
		player.setVelocity(runJump ? landVel.x * 0.72D : 0.0D,
				Math.min(-0.08D, landVel.y),
				runJump ? landVel.z * 0.72D : 0.0D);
		player.velocityModified = true;
		spawnBasicCombatLandingFeedback(player);
		if (player.getServer() != null) {
			st.state = TkGun.State.IDLE;
			st.stateUntil = 0L;
			broadcast(player.getServer(), player, TkGun.State.IDLE, 0, st.heat);
		}
		TkGun.LOGGER.info(
				"[mechaniciancombat] kinetic sword fall-attack landing hook (reserved) runJump={} fallH={} horizD={} player={}",
				runJump, round3(fallHeight), round3(horizontalDist),
				player.getName().getString());
	}

	private static void tickSkillFallAttack(ServerPlayerEntity player,
											PState st, long now) {
		if (st.state == TkGun.State.FALL_ATTACK_RECOVERY) {
			player.setSprinting(false);
			player.forwardSpeed = 0.0F;
			player.sidewaysSpeed = 0.0F;
			Vec3d velocity = player.getVelocity();
			if (Math.abs(velocity.x) > 1.0E-7D
					|| Math.abs(velocity.z) > 1.0E-7D) {
				player.setVelocity(0.0D, velocity.y, 0.0D);
				player.velocityModified = true;
			}
			return;
		}
		if (st.state != TkGun.State.FALL_ATTACK) {
			return;
		}
		if (st.basicCombatFallAttackActive) {
			tickBasicCombatFallAttack(player, st, now);
			return;
		}
		if (st.skillFallSliding) {
			tickSkillFallSlide(player, st, now);
			return;
		}
		if (st.skillFallImpactDone) {
			return;
		}
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		// The dive owns vertical and horizontal motion and can never deal fall damage.
		player.fallDistance = 0.0F;

		long elapsed = Math.max(0L, now - st.stateStarted);
		if (elapsed >= TkGun.SKILL_FALL_ATTACK_MAX_TICKS) {
			finishSkillFallAttack(player, st, now);
			return;
		}
		if (now < st.skillFallSlowUntil) {
			player.setNoGravity(true);
			player.setVelocity(0.0D, 0.0D, 0.0D);
			player.velocityModified = true;
			return;
		}
		player.setNoGravity(false);

		if (!st.skillFallDiveStarted) {
			st.skillFallDiveStarted = true;
			st.skillFallAimGround = resolveFallAttackGroundTarget(player);
			TkGun.LOGGER.info("[mechaniciancombat] fall_attack crosshair dive aimGround={} player={}",
					st.skillFallAimGround != null, player.getName().getString());
		}

		if (player.isOnGround()) {
			finishSkillFallAttack(player, st, now);
			return;
		}
		if (!st.skillFallHeatEffectStarted) {
			st.skillFallHeatEffectStarted = true;
			startFallAttackHeatEffect(player);
		}

		Vec3d from = player.getBoundingBox().getCenter();
		Vec3d direction = st.skillFallAimGround != null
				? clampDiveDirection(st.skillFallAimGround.subtract(from), player)
				: clampDiveDirection(player.getRotationVec(1.0F), player);
		direction = direction.lengthSquared() < 1.0E-8D
				? new Vec3d(0.0D, -1.0D, 0.0D) : direction.normalize();
		double diveSpeed = Math.min(TkGun.SKILL_FALL_DIVE_SPEED_MAX,
				TkGun.SKILL_FALL_DIVE_SPEED_MIN
						+ st.skillFallDiveTicks * TkGun.SKILL_FALL_DIVE_ACCEL_PER_TICK);
		st.skillFallDiveTicks++;
		Vec3d diveVel = direction.multiply(diveSpeed);
		double horizLen = Math.hypot(diveVel.x, diveVel.z);
		if (horizLen > 1.0E-4D) {
			st.skillFallSlideDirX = diveVel.x / horizLen;
			st.skillFallSlideDirZ = diveVel.z / horizLen;
			st.skillFallSlideInitialSpeed = horizLen;
		}
		player.setVelocity(diveVel);
		player.velocityModified = true;
	}

	/** Drives the 20-tick (1.0 s) forward inertia slide ("fall_attack" 0.38 s + tail-pose glide) after touchdown. */
	private static void tickSkillFallSlide(ServerPlayerEntity player,
										   PState st, long now) {
		player.setSprinting(false);
		player.forwardSpeed = 0.0F;
		player.sidewaysSpeed = 0.0F;
		player.upwardSpeed = 0.0F;
		player.fallDistance = 0.0F;
		long elapsed = Math.max(0L, now - st.skillFallSlideStartedAt);
		if (st.fallAttackDodgeQueued
				&& elapsed >= TkGun.SKILL_FALL_DODGE_CANCEL_TICK
				&& holdingSilentStorm(player)) {
			executeFallSlideDodgeCancel(player, st, now);
			return;
		}
		if (st.fallAttackQuickFocusQueued
				&& elapsed >= TkGun.SKILL_FALL_QUICK_FOCUS_TRANSITION_TICK
				&& holdingSilentStorm(player)) {
			transitionFallSlideToQuickFocus(player, st, now);
			return;
		}
		if (elapsed >= TkGun.SKILL_FALL_QUICK_FOCUS_TRANSITION_TICK
				&& st.kineticSwordBackwardInput) {
			cancelFallSlideToIdle(player, st, false, true);
			return;
		}
		if (elapsed >= 2L && player.horizontalCollision) {
			finishFallSlideToRecovery(player, st, "wall collision");
			return;
		}
		if (elapsed >= 2L && !player.isOnGround()
				&& player.getServerWorld().isSpaceEmpty(
						player, player.getBoundingBox().offset(0.0D, -1.5D, 0.0D))) {
			releaseFallSlideToAir(player, st);
			return;
		}
		if (elapsed >= TkGun.SKILL_FALL_LANDING_SLIDE_TICKS) {
			finishFallSlideToRecovery(player, st, "completed");
			return;
		}
		double progress = elapsed / (double) TkGun.SKILL_FALL_LANDING_SLIDE_TICKS;
		double decay = Math.pow(Math.max(0.0D, 1.0D - progress),
				TkGun.SKILL_FALL_LANDING_SLIDE_DECAY_POWER);
		double speed = st.skillFallSlideInitialSpeed * decay;
		if (elapsed < TkGun.SKILL_FALL_SLIDE_PUSH_TICKS && speed >= 0.20D) {
			pushEnemiesDuringFallSlide(player, st);
		}
		Vec3d cur = player.getVelocity();
		player.setVelocity(
				st.skillFallSlideDirX * speed,
				Math.min(cur.y, -0.08D),
				st.skillFallSlideDirZ * speed);
		player.velocityModified = true;
		if ((elapsed & 1L) == 0L && speed >= 0.08D) {
			spawnFallSlideSurfaceFx(player,
					elapsed == 2L || elapsed == 8L || elapsed == 14L);
		}
	}

	private static void finishFallSlideToRecovery(
			ServerPlayerEntity player, PState st, String reason) {
		st.skillFallSliding = false;
		st.skillFallTailPose = false;
		st.skillFallSlidePushed.clear();
		st.fallAttackDodgeQueued = false;
		Vec3d vel = player.getVelocity();
		player.setVelocity(0.0D, vel.y, 0.0D);
		player.velocityModified = true;
		playSound(player, TkGun.SND_HELMET_MECH2, 0.45F, 1.18F);
		setState(player.getServer(), player,
				TkGun.State.FALL_ATTACK_RECOVERY,
				TkGun.SKILL_FALL_RECOVERY_TICKS);
		TkGun.LOGGER.info("[mechaniciancombat] fall_attack slide -> recovery ({}) player={}",
				reason, player.getName().getString());
	}

	private static void executeFallSlideDodgeCancel(
			ServerPlayerEntity player, PState st, long now) {
		double dirX = st.fallAttackDodgeDirX;
		double dirZ = st.fallAttackDodgeDirZ;
		boolean backward = st.fallAttackDodgeBackward;
		cancelFallSlideToIdle(player, st, false, false);
		st.rollRequestX = dirX;
		st.rollRequestZ = dirZ;
		st.rollRequestBackward = backward;
		if (now < st.dodgeBlockUntil || now < st.fallbackRollReadyAt) {
			if (player.getServer() != null) {
				broadcast(player.getServer(), player, TkGun.State.IDLE, 0, st.heat);
			}
			return;
		}
		if (GunStateMachine.onDodgeStarted(player, st, now, true)) {
			if (player.getServer() != null) {
				broadcast(player.getServer(), player, TkGun.State.IDLE, 0, st.heat);
			}
			return;
		}
		st.rollInputAccepted = true;
		st.rollStartedFromFocus = false;
		clearPendingShots(player, st, "下坠滑行闪避打断");
		st.deployed = false;
		st.focusShots = 0;
		st.focusRamp = 0;
		startFallbackRoll(player, st, now);
		TkGun.LOGGER.info("[mechaniciancombat] fall_attack slide -> dodge cancel at 0.25s player={}",
				player.getName().getString());
	}

	private static void cancelFallSlideToIdle(
			ServerPlayerEntity player, PState st, boolean hop, boolean broadcastNow) {
		st.skillFallSliding = false;
		st.skillFallTailPose = false;
		st.fallAttackQuickFocusQueued = false;
		st.fallAttackDodgeQueued = false;
		st.skillFallSlidePushed.clear();
		st.state = TkGun.State.IDLE;
		st.stateUntil = 0L;
		Vec3d vel = player.getVelocity();
		if (hop) {
			player.setVelocity(vel.x * 0.45D, 0.42D, vel.z * 0.45D);
			player.setOnGround(false);
		} else {
			player.setVelocity(0.0D, Math.min(vel.y, -0.08D), 0.0D);
		}
		player.velocityModified = true;
		if (broadcastNow && player.getServer() != null) {
			playSound(player, TkGun.SND_HELMET_MECH2, 0.40F, 1.25F);
			broadcast(player.getServer(), player, TkGun.State.IDLE, 0, st.heat);
		}
		TkGun.LOGGER.info("[mechaniciancombat] fall_attack tail slide cancelled early hop={} player={}",
				hop, player.getName().getString());
	}

	private static void releaseFallSlideToAir(
			ServerPlayerEntity player, PState st) {
		st.skillFallSliding = false;
		st.skillFallTailPose = false;
		st.fallAttackQuickFocusQueued = false;
		st.skillFallSlidePushed.clear();
		st.state = TkGun.State.IDLE;
		st.stateUntil = 0L;
		Vec3d vel = player.getVelocity();
		player.setVelocity(vel.x * 0.60D, vel.y, vel.z * 0.60D);
		player.velocityModified = true;
		if (player.getServer() != null) {
			broadcast(player.getServer(), player, TkGun.State.IDLE, 0, st.heat);
		}
		TkGun.LOGGER.info("[mechaniciancombat] fall_attack slide left ledge -> free fall player={}",
				player.getName().getString());
	}

	private static void pushEnemiesDuringFallSlide(
			ServerPlayerEntity player, PState st) {
		ServerWorld world = player.getServerWorld();
		double r = TkGun.SKILL_FALL_SLIDE_PUSH_RADIUS;
		Vec3d center = player.getBoundingBox().getCenter();
		net.minecraft.util.math.Box area = player.getBoundingBox().expand(r, 0.4D, r);
		for (LivingEntity target : world.getEntitiesByClass(
				LivingEntity.class, area,
				entity -> entity != player && entity.isAlive()
						&& !entity.isSpectator()
						&& CombatTargeting.isTargetable(entity)
						&& !st.skillFallSlidePushed.contains(entity.getUuid()))) {
			Vec3d tCenter = target.getBoundingBox().getCenter();
			double dx = tCenter.x - center.x;
			double dz = tCenter.z - center.z;
			if (dx * dx + dz * dz > r * r) {
				continue;
			}
			st.skillFallSlidePushed.add(target.getUuid());
			double sideSign = (dx * (-st.skillFallSlideDirZ) + dz * st.skillFallSlideDirX) >= 0.0D
					? 1.0D : -1.0D;
			double pushX = st.skillFallSlideDirX * 0.72D + (-st.skillFallSlideDirZ) * sideSign * 0.69D;
			double pushZ = st.skillFallSlideDirZ * 0.72D + st.skillFallSlideDirX * sideSign * 0.69D;
			double len = Math.hypot(pushX, pushZ);
			if (len > 1.0E-5D) {
				pushX /= len;
				pushZ /= len;
			}
			target.damage(player.getDamageSources().playerAttack(player),
					TkGun.SKILL_FALL_SLIDE_PUSH_DAMAGE);
			target.takeKnockback(TkGun.SKILL_FALL_SLIDE_PUSH_STRENGTH, -pushX, -pushZ);
			Vec3d tv = target.getVelocity();
			target.setVelocity(tv.x + pushX * 0.25D, Math.max(tv.y, 0.14D), tv.z + pushZ * 0.25D);
			target.velocityModified = true;
		}
	}

	private static void transitionFallSlideToQuickFocus(
			ServerPlayerEntity player, PState st, long now) {
		double progress = Math.min(1.0D,
				Math.max(0L, now - st.skillFallSlideStartedAt)
						/ (double) TkGun.SKILL_FALL_LANDING_SLIDE_TICKS);
		double residualSpeed = st.skillFallSlideInitialSpeed
				* Math.pow(Math.max(0.0D, 1.0D - progress),
						TkGun.SKILL_FALL_LANDING_SLIDE_DECAY_POWER) * 0.65D;
		st.skillFallSliding = false;
		st.skillFallTailPose = false;
		st.fallAttackQuickFocusQueued = false;
		st.state = TkGun.State.IDLE;
		st.stateUntil = 0L;
		st.fallAttackQuickFocusUntil = now + TkGun.SKILL_FALL_QUICK_FOCUS_TICKS;
		if (startFocus(player)) {
			if (residualSpeed > 0.08D) {
				Vec3d cur = player.getVelocity();
				player.setVelocity(
						st.skillFallSlideDirX * residualSpeed,
						Math.min(cur.y, -0.08D),
						st.skillFallSlideDirZ * residualSpeed);
				player.velocityModified = true;
			}
			TkGun.LOGGER.info("[mechaniciancombat] fall_attack slide -> seamless AIM_SLIDE quick focus player={}",
					player.getName().getString());
		}
	}

	private static void spawnFallSlideSurfaceFx(ServerPlayerEntity player, boolean withSound) {
		ServerWorld world = player.getServerWorld();
		net.minecraft.util.math.BlockPos stepPos = player.getSteppingPos();
		net.minecraft.block.BlockState ground = world.getBlockState(stepPos);
		if (ground.isAir()) {
			stepPos = stepPos.down();
			ground = world.getBlockState(stepPos);
		}
		if (!ground.isAir()) {
			world.spawnParticles(
					new net.minecraft.particle.BlockStateParticleEffect(
							ParticleTypes.BLOCK, ground),
					player.getX(), player.getY() + 0.08D, player.getZ(),
					4, 0.22D, 0.05D, 0.22D, 0.06D);
			if (withSound) {
				world.playSound(null, player.getX(), player.getY(), player.getZ(),
						ground.getSoundGroup().getStepSound(),
						SoundCategory.PLAYERS, 0.65F, 0.82F);
			}
		}
		world.spawnParticles(ParticleTypes.CLOUD,
				player.getX(), player.getY() + 0.12D, player.getZ(),
				1, 0.16D, 0.03D, 0.16D, 0.015D);
	}

	private static Vec3d resolveFallAttackGroundTarget(ServerPlayerEntity player) {
		Vec3d eye = player.getEyePos();
		Vec3d look = player.getRotationVec(1.0F);
		Vec3d end = eye.add(look.multiply(48.0D));
		net.minecraft.util.hit.BlockHitResult hit = player.getServerWorld().raycast(
				new RaycastContext(eye, end, RaycastContext.ShapeType.COLLIDER,
						RaycastContext.FluidHandling.NONE, player));
		if (hit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK
				&& hit.getPos().y < player.getY()) {
			return hit.getPos();
		}
		return null;
	}

	/** Clamps un-targeted dive pitch between 35 deg and 80 deg downward. */
	private static Vec3d clampDiveDirection(Vec3d raw, ServerPlayerEntity player) {
		double horiz = Math.hypot(raw.x, raw.z);
		double yaw = Math.toRadians(player.getYaw());
		double hx = horiz > 1.0E-5D ? raw.x / horiz : -Math.sin(yaw);
		double hz = horiz > 1.0E-5D ? raw.z / horiz : Math.cos(yaw);
		double pitchRad = horiz > 1.0E-5D
				? Math.atan2(-raw.y, horiz) : Math.toRadians(70.0D);
		double clampedPitch = MathHelper.clamp(
				pitchRad, Math.toRadians(35.0D), Math.toRadians(80.0D));
		double cosP = Math.cos(clampedPitch);
		double sinP = Math.sin(clampedPitch);
		return new Vec3d(hx * cosP, -sinP, hz * cosP);
	}

	private static void startFallAttackHeatEffect(ServerPlayerEntity player) {
		ServerWorld world = player.getServerWorld();
		world.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.BLOCK_SCULK_SHRIEKER_SHRIEK,
				SoundCategory.PLAYERS, 1.0F, 1.0F);
		com.tk.gun.net.GunLocatorVentPayload payload =
				new com.tk.gun.net.GunLocatorVentPayload(
						player.getId(), player.getX(), player.getY() + 1.0D,
						player.getZ());
		sendToNearbyViewers(player,
				new Vec3d(player.getX(), player.getY() + 1.0D, player.getZ()),
				payload);
	}

	/**
	 * Custom particle packets are client-driven world geometry, not global
	 * broadcasts. Restrict them to clients that can actually observe the source
	 * player, preventing unrelated players in the same dimension from receiving
	 * and instantiating another player's effect state.
	 */
	private static void sendToNearbyViewers(ServerPlayerEntity source,
			Vec3d origin, net.minecraft.network.packet.CustomPayload payload) {
		if (source == null || origin == null || payload == null) {
			return;
		}
		ServerWorld world = source.getServerWorld();
		double maxDistanceSq = 64.0D * 64.0D;
		for (ServerPlayerEntity viewer : world.getPlayers()) {
			if (viewer.getServerWorld() == world
					&& viewer.squaredDistanceTo(origin) <= maxDistanceSq) {
				ServerPlayNetworking.send(viewer, payload);
			}
		}
	}

	/**
	 * Sends one compact event for an ammo-specific impact flipbook. The
	 * shooter is always included; other observers are limited to 112 blocks
	 * around the actual hit so repeated shots remain inexpensive.
	 */
	public static void broadcastProjectileImpactFx(ServerWorld world,
			ServerPlayerEntity guaranteedViewer, Vec3d position,
			com.tk.gun.net.ProjectileImpactFxPayload.Kind kind) {
		if (world == null || position == null || kind == null) {
			return;
		}
		com.tk.gun.net.ProjectileImpactFxPayload payload =
				new com.tk.gun.net.ProjectileImpactFxPayload(kind,
						position.x, position.y, position.z);
		double maxDistanceSq = 112.0D * 112.0D;
		for (ServerPlayerEntity viewer : world.getPlayers()) {
			if (viewer == guaranteedViewer
					|| viewer.squaredDistanceTo(position) <= maxDistanceSq) {
				ServerPlayNetworking.send(viewer, payload);
			}
		}
	}

	private static void finishSkillFallAttack(ServerPlayerEntity player,
											  PState st, long now) {
		if (st.skillFallImpactDone) {
			return;
		}
		st.skillFallImpactDone = true;
		player.setNoGravity(false);
		if (st.skillJumpThrusterFlight) {
			finishBackpackSpecialThrust(player, now);
			st.skillJumpThrusterFlight = false;
		}
		st.skillFallAimGround = null;
		refillMagazineAfterFallAttack(player, st);
		player.removeStatusEffect(StatusEffects.SLOW_FALLING);
		player.fallDistance = 0.0F;

		double dropHeight = Math.max(0.0D, st.skillFallStartY - player.getY());
		boolean empowered = st.skillFallExtendedDetection
				|| dropHeight > TkGun.SKILL_FALL_HIGH_DROP_THRESHOLD;
		int hitCount = triggerSilentStormShockwave(player, empowered, true);

		// Compute forward inertia slide vector & clamped initial speed.
		double dirX = st.skillFallSlideDirX;
		double dirZ = st.skillFallSlideDirZ;
		if (dirX * dirX + dirZ * dirZ < 1.0E-4D) {
			double yaw = Math.toRadians(player.getYaw());
			dirX = -Math.sin(yaw);
			dirZ = Math.cos(yaw);
		}
		double maxSlideSpeed = empowered
				? TkGun.SKILL_FALL_LANDING_SLIDE_THRUSTER_SPEED_MAX
				: TkGun.SKILL_FALL_LANDING_SLIDE_SPEED_MAX;
		double initialSpeed = MathHelper.clamp(
				st.skillFallSlideInitialSpeed > 0.05D
						? st.skillFallSlideInitialSpeed * 0.72D
						: TkGun.SKILL_FALL_LANDING_SLIDE_SPEED_MIN,
				TkGun.SKILL_FALL_LANDING_SLIDE_SPEED_MIN,
				maxSlideSpeed);
		st.skillFallSlideDirX = dirX;
		st.skillFallSlideDirZ = dirZ;
		st.skillFallSlideInitialSpeed = initialSpeed;
		st.skillFallSliding = true;
		st.skillFallSlideStartedAt = now;
		st.skillFallSlidePushed.clear();
		// Switch FALL_ATTACK client clip from airborne "fall" to ground-impact "fall_attack".
		st.skillFallTailPose = true;
		st.fallAttackQuickFocusUntil = now
				+ TkGun.SKILL_FALL_LANDING_SLIDE_TICKS
				+ TkGun.SKILL_FALL_QUICK_FOCUS_TICKS;
		st.skillJumpResumeSprint = false;
		st.basicCombatJumpHeld = false;
		completeDodgeCooldownAfterSkillJump(st);
		player.setVelocity(dirX * initialSpeed, -0.08D, dirZ * initialSpeed);
		player.velocityModified = true;
		spawnFallSlideSurfaceFx(player, true);
		setState(player.getServer(), player,
				TkGun.State.FALL_ATTACK,
				TkGun.SKILL_FALL_LANDING_SLIDE_TICKS);
		TkGun.LOGGER.info("[mechaniciancombat] fall_attack touchdown -> slide speed={} hits={} empowered={} drop={} player={}",
				round3(initialSpeed), hitCount, empowered, round3(dropHeight),
				player.getName().getString());
	}

	/**
	 * Shared sonic shockwave for both Silent Storm takeoff and fall-attack
	 * landing: spawns the ground dust pillar + center sonic boom, deals inner
	 * full / outer floored damage, applies Slowness II and radial knockback,
	 * and sends vertical camera feedback.
	 */
	private static int triggerSilentStormShockwave(
			ServerPlayerEntity player, boolean empowered, boolean isLanding) {
		double radius = TkGun.SKILL_FALL_EXPLOSION_RADIUS
				+ (empowered ? TkGun.SKILL_FALL_BOOST_RADIUS_BONUS : 0.0D);
		float maxDamage = TkGun.SKILL_FALL_EXPLOSION_DAMAGE
				* (empowered ? TkGun.SKILL_FALL_BOOST_DAMAGE_MULTIPLIER : 1.0F);
		ServerWorld world = player.getServerWorld();
		Vec3d center = player.getBoundingBox().getCenter();
		world.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvent.of(TkGun.id("golem_explosion")),
				SoundCategory.PLAYERS, isLanding ? 1.1F : 0.9F, isLanding ? 1.0F : 1.08F);
		world.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvent.of(TkGun.SND_SONIC_BOOM),
				SoundCategory.PLAYERS, 1.0F, isLanding ? 0.75F : 0.95F);
		net.minecraft.util.math.BlockPos dustPos = player.getSteppingPos();
		for (int dy = 0; dy < 3 && world.getBlockState(dustPos).isAir(); dy++) {
			dustPos = dustPos.down();
		}
		world.syncWorldEvent(2013, dustPos, 750);
		world.spawnParticles(TkGunParticles.SONIC_BOOM,
				player.getX(), player.getY() + 0.25D, player.getZ(),
				1, 0.0D, 0.0D, 0.0D, 0.0D);
		net.minecraft.util.math.Box area = net.minecraft.util.math.Box.of(
				center, radius * 2.0D, radius * 2.0D, radius * 2.0D);
		int hitCount = 0;
		for (LivingEntity target : world.getEntitiesByClass(
				LivingEntity.class, area,
				entity -> entity != player && entity.isAlive()
						&& !entity.isSpectator()
						&& CombatTargeting.isTargetable(entity))) {
			Vec3d targetCenter = target.getBoundingBox().getCenter();
			double distance = targetCenter.distanceTo(center);
			if (distance > radius) {
				continue;
			}
			float falloff;
			if (distance <= TkGun.SKILL_FALL_INNER_RADIUS) {
				falloff = 1.0F;
			} else {
				double outerSpan = Math.max(0.1D, radius - TkGun.SKILL_FALL_INNER_RADIUS);
				double t = MathHelper.clamp(
						(distance - TkGun.SKILL_FALL_INNER_RADIUS) / outerSpan, 0.0D, 1.0D);
				falloff = TkGun.SKILL_FALL_OUTER_FLOOR
						+ (1.0F - TkGun.SKILL_FALL_OUTER_FLOOR) * (float) (1.0D - t);
			}
			target.damage(player.getDamageSources().playerAttack(player),
					maxDamage * falloff);
			target.addStatusEffect(new StatusEffectInstance(
					StatusEffects.SLOWNESS, TkGun.SKILL_FALL_SLOWNESS_TICKS,
					1, false, true, true));
			Vec3d push = targetCenter.subtract(center);
			Vec3d horizontal = new Vec3d(push.x, 0.0D, push.z);
			if (horizontal.lengthSquared() > 1.0E-6D) {
				horizontal = horizontal.normalize();
				target.takeKnockback(1.4D * falloff,
						horizontal.x, horizontal.z);
			}
			hitCount++;
		}
		if (isLanding) {
			if (hitCount > 0) {
				MeleeImpactService.sendVerticalSlamFeedback(
						player, 6, empowered ? 1.25F : 1.05F, 0);
			} else {
				MeleeImpactService.sendVerticalSlamFeedback(
						player, 5, empowered ? 0.85F : 0.70F, 0);
			}
		} else {
			MeleeImpactService.sendVerticalSlamFeedback(
					player, 4, empowered ? 0.80F : 0.65F, 0);
		}
		return hitCount;
	}

	private static void refillMagazineAfterFallAttack(ServerPlayerEntity player,
													  PState st) {
		int capacity = TkGun.magazineCapacity(player, false);
		int needed = Math.max(0, Math.min(capacity, st.mag));
		if (needed <= 0) {
			return;
		}
		String ammoId = st.magAmmo;
		if (ammoId == null || ammoId.isEmpty()) {
			ammoId = com.tk.gun.item.GunAmmoData.selectedAmmoId(player);
			needed = capacity;
		}
		if (ammoId.isEmpty()
				|| !com.tk.gun.item.GunAmmoData.consumeExpected(
						player, ammoId, needed)) {
			return;
		}
		if (!ammoId.equals(st.magAmmo)) {
			st.magAmmo = ammoId;
			st.magAmmoStack =
					com.tk.gun.item.GunAmmoData.selectedAmmo(player).copyWithCount(1);
			st.magExplosive =
					com.tk.gun.item.GunAmmoData.selectedIsExplosive(player);
			st.lastSavedAmmo = ammoId;
		}
		st.mag = 0;
		persistHipMagazine(player, st, true);
		TkGun.LOGGER.info("[mechaniciancombat] fall_attack landed -> refilled {} rounds of {} player={}",
				needed, ammoId, player.getName().getString());
	}

	/** Handles ordinary long-airborne idle and the landing-roll fallback. */
	private static void tickLongAirborne(ServerPlayerEntity player, PState st, long now) {
		if (player.isOnGround()) {
			boolean landingRoll = player.isAlive() && TkGun.holdingGun(player)
					&& st.landingRollArmed && !st.airborneDisqualified
					&& !isAirborneActionState(st.state);
			boolean wasIdle = st.airborneIdle;
			st.airborneIdle = false;
			st.landingRollArmed = false;
			st.airborneDisqualified = false;
			if (landingRoll) {
				startAirborneLandingRoll(player, st, now);
			} else if (wasIdle) {
				rebroadcast(player);
			}
			return;
		}

		if (!GunAirborneRules.isOrdinaryAirborne(player) || isAirborneActionState(st.state)) {
			boolean wasIdle = st.airborneIdle;
			st.airborneIdle = false;
			st.landingRollArmed = false;
			st.airborneDisqualified = true;
			if (wasIdle) {
				rebroadcast(player);
			}
			return;
		}

		if (!TkGun.holdingGun(player)) {
			boolean wasIdle = st.airborneIdle;
			st.airborneIdle = false;
			st.landingRollArmed = false;
			if (wasIdle) {
				rebroadcast(player);
			}
			return;
		}

		if (st.airborneDisqualified) {
			return;
		}
		boolean shouldIdle = player.fallDistance > GunAirborneRules.IDLE_AFTER_DISTANCE;
		if (shouldIdle != st.airborneIdle) {
			st.airborneIdle = shouldIdle;
			rebroadcast(player);
			if (shouldIdle) {
				TkGun.LOGGER.info("[mechaniciancombat] gun airborne over one block -> idle player={}",
						player.getName().getString());
			}
		}
	}

	private static boolean isAirborneActionState(TkGun.State state) {
		return state == TkGun.State.ROLL || state == TkGun.State.ROLL_TO_IDLE
				|| state == TkGun.State.ROLL_TO_RUN
				|| state == TkGun.State.SLIDE || state == TkGun.State.SLIDE_READY
				|| state == TkGun.State.SLIDE_TO_IDLE
				|| state == TkGun.State.SLIDE_TO_RUN
				|| state == TkGun.State.AIM_ROLL || state == TkGun.State.AIM_SLIDE
				|| state == TkGun.State.OVERHEAT || state == TkGun.State.OVER
				|| state == TkGun.State.SKILL_JUMP
				|| state == TkGun.State.FALL_ATTACK
				|| state == TkGun.State.FALL_ATTACK_RECOVERY
				|| state.isMortar();
	}

	private static void startAirborneLandingRoll(ServerPlayerEntity player, PState st, long now) {
		if (player.getServer() == null || !player.isAlive() || !TkGun.holdingGun(player)) {
			return;
		}
		float yaw = (float) Math.toRadians(player.getYaw());
		Vec3d facing = new Vec3d(-Math.sin(yaw), 0.0D, Math.cos(yaw)).normalize();

		boolean wasOverheat = st.state == TkGun.State.OVERHEAT;
		clearPendingShots(player, st, "long airborne landing roll");
		player.stopUsingItem();
		player.removeStatusEffect(StatusEffects.SLOWNESS);
		st.deployed = false;
		st.focusShots = 0;
		st.focusRamp = 0;
		if (wasOverheat) {
			st.overheatUntil = 0;
			st.heat = 0.0F;
		}

		// Automatic rolls ignore the manual dodge lock, but retain the normal
		// roll speed window so the landing does not become a no-op.
		st.lastDodgeAt = now;
		st.speedBoostUntil = 0;
		st.lastDodgeKind = 1;
		st.dashUntil = now + GunStateMachine.dashTicksFor(player);
		st.rollRequestX = facing.x;
		st.rollRequestZ = facing.z;
		startFallbackRoll(player, st, now);
		TkGun.LOGGER.info("[mechaniciancombat] long airborne landing -> facing roll player={}",
				player.getName().getString());
	}

	private static void tickSlide(ServerPlayerEntity player, PState st, long now) {
		MinecraftServer server = player.getServer();
		int slideDuration = Math.max(TkGun.SLIDE_TICKS, st.slideDurationTicks);
		double slideDistance = TkGun.SLIDE_DISTANCE
				* Math.max(1.0D, st.slideDistanceMultiplier);
		if (now < st.slideUntil) {
			player.forwardSpeed = 0.0F;
			player.sidewaysSpeed = 0.0F;
			player.upwardSpeed = 0.0F;
			if (now != st.slideLastProcessedTick) {
				st.slideLastProcessedTick = now;
				st.slideElapsedTicks = Math.min(slideDuration,
						st.slideElapsedTicks + 1);
				double dx = player.getX() - st.slideFromX;
				double dz = player.getZ() - st.slideFromZ;
				double projected = dx * st.slideDirX + dz * st.slideDirZ;
				if (projected >= slideDistance - 0.05D) {
					st.slideUntil = now;
					st.slideCurrentSpeed = 0.0D;
					finishBackpackSpecialThrust(player, now);
				} else {
					double speed = slideTickSpeed(slideDistance, slideDuration,
							st.slideElapsedTicks);
					st.slideCurrentSpeed = speed;
					Vec3d velocity = player.getVelocity();
					player.setVelocity(st.slideDirX * speed, velocity.y,
							st.slideDirZ * speed);
					player.velocityModified = true;
				}
			}
			if (player.getWorld().getTime() % 2 == 0) {
				player.getServerWorld().spawnParticles(ParticleTypes.CLOUD,
						player.getX(), player.getY() + 0.15, player.getZ(), 2, 0.2, 0.05, 0.2, 0.02);
			}
		} else if (st.slideMeasuring) {
			// 滑完把**实测位移**打进日志：用户要 3~4 格，这条数字就是验收标准，别靠看
			st.slideMeasuring = false;
			finishBackpackSpecialThrust(player, now);
			clearVeritasSlideDash(player, st, now);
			// 滑铲结束后再锁 1 秒；从起铲时刻算会让最后一段滑行吃掉冷却。
			st.dodgeBlockUntil = Math.max(st.dodgeBlockUntil, now + 20);
			double dx = player.getX() - st.slideFromX;
			double dz = player.getZ() - st.slideFromZ;
			TkGun.LOGGER.info("[mechaniciancombat] 滑铲结束：实测位移 {}(水平 {}) 格，理论 {} 格，时长 {} tick",
					round3(Math.sqrt(dx * dx + dz * dz)),
					round3(dx * st.slideDirX + dz * st.slideDirZ),
					round3(slideDistance), slideDuration);
			st.slideDistanceMultiplier = 1.0D;
			st.slideDurationTicks = TkGun.SLIDE_TICKS;
			st.slideCurrentSpeed = 0.0D;
			// 滑到终点时右键仍按着则播放 sliding_ready 收势；滑行中右键走 startSlideBrace。
			if (TkGun.holdingGun(player) && player.isUsingItem()
					&& !TkGun.State.isAiming(st.state)
					&& st.state != TkGun.State.SLIDE_READY) {
				TkGun.LOGGER.info("[mechaniciancombat] 滑铲自然结束且右键仍按着 -> 播收势 sliding_ready 玩家={}",
						player.getName().getString());
				startSlideReady(player);
			} else if (st.state == TkGun.State.SLIDE && st.stateUntil > now) {
				st.stateUntil = now;
			}
		}
	}

	private static void clearVeritasSlideDash(ServerPlayerEntity player,
			PState st, long now) {
		if (!isVeritasMainHand(player)) {
			return;
		}
		boolean hadDash = st.dashUntil > now || st.speedBoostUntil > now
				|| st.dashSyncActive;
		st.dashUntil = 0L;
		st.speedBoostUntil = 0L;
		st.lastDodgeKind = 0;
		st.veritasRollDashActive = false;
		st.veritasRollDashStillTicks = 0;
		if (player.isSprinting()) {
			player.setSprinting(false);
		}
		if (hadDash) {
			// Update server modifiers and dashSyncActive silently; the caller's
			// immediately following setState/broadcast delivers the single
			// authoritative packet so the client never sees an intermediate IDLE frame.
			GunStateMachine.tickDash(player, st, now);
			TkGun.LOGGER.info("[mechaniciancombat] 枢德滑铲结束 -> 终止加速奖励 玩家={}",
					player.getName().getString());
		}
	}

	/**
	 * Closed-form distance curve D * (2s - s^2). Consecutive values give an
	 * exactly distance-limited impulse without feeding collision correction or
	 * off-axis movement back into the controller.
	 */
	private static double slideTickSpeed(double distance, int duration, int tick) {
		double before = MathHelper.clamp((tick - 1) / (double) duration,
				0.0D, 1.0D);
		double after = MathHelper.clamp(tick / (double) duration,
				0.0D, 1.0D);
		double beforeDistance = distance * before * (2.0D - before);
		double afterDistance = distance * after * (2.0D - after);
		return Math.max(0.0D, afterDistance - beforeDistance);
	}

	/** 玩家现在是不是在滑铲里（给 BowgunItem 判断"滑到一半按右键 = 收势接举枪"）。 */
	/** 调试/验收用：跳过"疾跑+蹲+落地"的输入判定直接起一次滑铲（/mechaniciancombat slide）。 */
	public static void forceSlide(ServerPlayerEntity player) {
		PState st = state(player);
		long now = player.getWorld().getTime();
		st.lastDodgeKind = 2;
		st.slideUntil = 0;                 // 允许立刻起铲
		Vec3d look = player.getRotationVec(1.0F);
		Vec3d flat = new Vec3d(look.x, 0.0, look.z).normalize();
		st.slideDurationTicks = TkGun.SLIDE_TICKS;
		st.slideUntil = now + st.slideDurationTicks;
		st.slideDirX = flat.x;
		st.slideDirZ = flat.z;
		st.slideFromX = player.getX();
		st.slideFromZ = player.getZ();
		st.slideMeasuring = true;
		st.veritasRollDashActive = false;
		st.veritasRollDashStillTicks = 0;
		st.slideDistanceMultiplier = 1.0D;
		int thrusterDuration = TkGun.SLIDE_TICKS
				* TkGun.SLIDE_THRUSTER_DURATION_MULTIPLIER;
		if (beginBackpackSpecialThrust(player, now, now + thrusterDuration)) {
			st.slideDistanceMultiplier = TkGun.SLIDE_THRUSTER_DISTANCE_MULTIPLIER;
			st.slideDurationTicks = thrusterDuration;
			st.slideUntil = now + st.slideDurationTicks;
		}
		st.slideElapsedTicks = 0;
		st.slideLastProcessedTick = now;
		double v0 = slideTickSpeed(TkGun.SLIDE_DISTANCE
				* st.slideDistanceMultiplier, st.slideDurationTicks, 1);
		st.slideCurrentSpeed = v0;
		player.setVelocity(flat.x * v0, player.getVelocity().y, flat.z * v0);
		player.velocityModified = true;
		setState(player.getServer(), player, TkGun.State.SLIDE, st.slideDurationTicks);
		consumeSlideFocus(player, st, now);
		playSound(player, TkGun.SND_VENT, 0.5F, 1.6F);
	}

	public static boolean isSliding(ServerPlayerEntity player) {
		PState st = state(player);
		return player.getWorld().getTime() < st.slideUntil;
	}

	/**
	 * 滑铲收势：播放 {@code sliding_ready}，结束后回到 IDLE 或重新举枪。
	 *
	 * <p>触发条件是"**滑铲自然滑到终点时右键还按着**"（见 {@code tickSlide} 里滑完那一下）。
	 * 滑铲中按右键走更快的 {@link #startSlideBrace} 路径。
	 */
	public static void startSlideReady(ServerPlayerEntity player) {
		PState st = state(player);
		st.slideUntil = 0;                      // 立刻结束滑行
		finishBackpackSpecialThrust(player, player.getWorld().getTime());
		// 收势之后的一小段时间内右键 = 快速部署（AIM_FAST）——"滑铲里按右键更快进架枪"
		st.fastAimUntil = player.getWorld().getTime() + 60;
		setState(player.getServer(), player, TkGun.State.SLIDE_READY, TkGun.SLIDE_READY_TICKS);
		playSound(player, TkGun.SND_BOLT, 0.5F, 1.3F);
	}

	/** 举枪时减速（原版只对 BOW/CROSSBOW 这类 useAction 减速，我们自己的物品要手写）。 */
	private static void tickAimSlow(ServerPlayerEntity player, PState st) {
		if (!TkGun.holdingGun(player)) {
			return;
		}
		if (aimInputLocked(player)) {
			return;
		}
		boolean aiming = TkGun.isUsingActiveGun(player);
		if (!aiming || player.getWorld().getTime() < st.slideUntil) {
			return;
		}
		// **蹲射预备 / 翻滚 / 滑铲 / 翻滚加速期间，长按右键都不减速**（用户 2026-10-17）：
		// 这些状态下右手按着右键只是"顺手"，不该把速度和动作按住；HUD/准星那套不受影响。
		if (TkGun.State.isAiming(st.state) || st.state == TkGun.State.ROLL
				|| st.state == TkGun.State.SLIDE || st.state == TkGun.State.SLIDE_READY) {
			return;
		}
		// **翻滚后的加速冲刺期间不算瞄准**（用户 2026-10-17 保留的那半）：
		// 疾跑不再挡瞄准 —— 用户："撤销原版疾跑不允许瞄准的设定，在原版疾跑状态下瞄准会终止疾跑并
		// 进入站立射击状态"；终止疾跑由下面的 `player.setSprinting(false)` 负责（客户端也同步压一次）。
		if (player.getWorld().getTime() < st.dashUntil) {
			return;
		}
		// **瞄着就取消疾跑**（用户 2026-10-17："将原版疾跑状态下按瞄准按键调整为取消疾跑"）。
		// 原版自己就不允许"用着物品还疾跑"（拉弓/吃东西都是），我们这把枪是自定义物品，得手写这一条。
		// ⚠️ 必须放在下面那个"速度 > 0.03 才处理"的判断**外面**：站着不动时按瞄准也得把疾跑清掉，
		//    否则一走动又直接是疾跑（客户端那边同步也做了一份，见 TkGunClient#trackMovement）。
		player.setSprinting(false);
		Vec3d v = player.getVelocity();
		Vec3d flat = new Vec3d(v.x, 0.0, v.z);
		if (flat.length() > 0.03D) {
			Vec3d slowed = flat.multiply(0.45D);
			player.setVelocity(slowed.x, v.y, slowed.z);
			player.velocityModified = true;
		}
	}

	/** 给别的 mod（比如战利品/成就）用：玩家附近掉落的子弹壳。 */
	public static void scatterShell(ServerPlayerEntity player, ItemStack shell) {
		ItemEntity e = new ItemEntity(player.getServerWorld(), player.getX(), player.getY() + 1.0, player.getZ(), shell);
		player.getServerWorld().spawnEntity(e);
	}

	/**
	 * **翻滚打断"过热 / Focus_over"**：清掉缓慢、复位专注标记、过热顺带清掉过热计时，
	 * 然后广播 ROLL（动画就被翻滚接管了）。
	 *
	 * <p>两条路径共用：① combat_roll 的翻滚事件（{@link #onRollStarted}）；
	 * ② `tickAll` 里的"高速位移兜底"（事件万一没到，Alt 翻滚也得能打断）。
	 *
	 * <p>用户 2026-10-17："Overheat 和 Focus_over 状态下输入翻滚将会中断动画并清空缓慢效果"。
	 */
	private static void interruptForRoll(ServerPlayerEntity player, PState st, String reason) {
		boolean wasOverheat = st.state == TkGun.State.OVERHEAT;
		st.rollStartedFromFocus = st.deployed;
		clearPendingShots(player, st, "翻滚离开专注");
		player.removeStatusEffect(net.minecraft.entity.effect.StatusEffects.SLOWNESS);
		st.deployed = false;
		st.focusShots = 0;
		st.focusRamp = 0;
		st.stateUntil = 0;
		if (wasOverheat) {
			st.overheatUntil = 0;                      // 翻滚把过热也打断（不然凉下来还会自己接着连发）
			st.heat = 0.0F;
		}
		broadcastRoll(player, com.tk.gun.CombatRollHook.ROLL_DURATION);
		TkGun.LOGGER.info("[mechaniciancombat] {} 里翻滚（{}）-> 打断动画 + 清掉缓慢 玩家={}",
				wasOverheat ? "过热" : "Focus_over 过门", reason, player.getName().getString());
	}

	/**
	 * **防滚一次后的"强制位移滑铲"**（用户 2026-10-17："添加一段强制位移并使用 sliding 动画…
	 * 翻滚一次后不允许使用模组翻滚并执行 sliding 状态"）。
	 *
	 * <p>和 `tickSlide` 的起手完全同一套数：沿水平视线给一次初速（`2×SLIDE_DISTANCE/SLIDE_TICKS`），
	 * 状态切 `SLIDE`（客户端播 `sliding`），`slideUntil` 管减速与收尾。
	 */
	private static void startModSlide(ServerPlayerEntity player, PState st, long now) {
		Vec3d flat = new Vec3d(st.rollRequestX, 0.0D, st.rollRequestZ);
		if (flat.lengthSquared() < 1.0E-4D) {
			Vec3d velocity = player.getVelocity();
			flat = new Vec3d(velocity.x, 0.0D, velocity.z);
		}
		if (flat.lengthSquared() < 1.0E-4D) {
			Vec3d look = player.getRotationVec(1.0F);
			flat = new Vec3d(look.x, 0.0D, look.z);
		}
		if (flat.lengthSquared() < 1.0E-6D || player.getServer() == null) {
			return;
		}
		flat = flat.normalize();
		// The request is camera-relative on the client. Commit the matching
		// body yaw so a decoupled camera cannot leave the model facing elsewhere.
		float slideYaw = (float) Math.toDegrees(Math.atan2(-flat.x, flat.z));
		player.setYaw(slideYaw);
		player.setBodyYaw(slideYaw);
		player.setHeadYaw(slideYaw);
		st.slideDistanceMultiplier = 1.0D;
		st.slideDurationTicks = TkGun.SLIDE_TICKS;
		int thrusterDuration = TkGun.SLIDE_TICKS
				* TkGun.SLIDE_THRUSTER_DURATION_MULTIPLIER;
		if (beginBackpackSpecialThrust(player, now, now + thrusterDuration)) {
			st.slideDistanceMultiplier = TkGun.SLIDE_THRUSTER_DISTANCE_MULTIPLIER;
			st.slideDurationTicks = thrusterDuration;
		}
		st.slideElapsedTicks = 0;
		st.slideLastProcessedTick = now;
		double v0 = slideTickSpeed(TkGun.SLIDE_DISTANCE
				* st.slideDistanceMultiplier, st.slideDurationTicks, 1);
		st.slideCurrentSpeed = v0;
		player.setVelocity(flat.x * v0, player.getVelocity().y, flat.z * v0);
		player.velocityModified = true;
		// 和 tickSlide 的自然滑铲保持同一套完整状态；否则后续 tick 会读到默认 0 方向，
		// 第一帧就把速度压成 0，表现成“刚滑一下就停”。
		clearPendingShots(player, st, "滑铲离开专注");
		st.deployed = false;
		st.focusShots = 0;
		st.focusRamp = 0;
		st.slideDirX = flat.x;
		st.slideDirZ = flat.z;
		st.slideFromX = player.getX();
		st.slideFromZ = player.getZ();
		st.slideUntil = now + st.slideDurationTicks;
		st.slideMeasuring = true;
		st.veritasRollDashActive = false;
		st.veritasRollDashStillTicks = 0;
		setState(player.getServer(), player, TkGun.State.SLIDE, st.slideDurationTicks);
		consumeSlideFocus(player, st, now);
		playSound(player, TkGun.SND_VENT, 0.5F, 1.6F);   // 铲地摩擦（和原滑铲同一套音）
		TkGun.LOGGER.info("[mechaniciancombat] 翻滚后再按 Alt -> 强制位移滑铲（sliding 动画）+ 屏蔽翻滚/滑铲 20 tick（1 秒）玩家={}",
				player.getName().getString());
	}

	private static void startFallbackRoll(ServerPlayerEntity player, PState st, long now) {
		Vec3d direction = new Vec3d(st.rollRequestX, 0.0D, st.rollRequestZ);
		if (direction.lengthSquared() < 1.0E-4D) {
			Vec3d velocity = player.getVelocity();
			direction = new Vec3d(velocity.x, 0.0D, velocity.z);
		}
		if (direction.lengthSquared() < 1.0E-4D) {
			direction = new Vec3d(player.sidewaysSpeed, 0.0D, player.forwardSpeed)
					.rotateY(-(float) Math.toRadians(player.getYaw()));
		}
		if (direction.lengthSquared() < 1.0E-4D) {
			Vec3d look = player.getRotationVec(1.0F);
			direction = new Vec3d(look.x, 0.0D, look.z);
		}
		if (direction.lengthSquared() < 1.0E-6D) {
			return;
		}
		direction = direction.normalize();
		st.lastRollDirX = direction.x;
		st.lastRollDirZ = direction.z;
		double dashSpeed = rollDashSpeed(direction);
		st.rollRequestX = 0.0D;
		st.rollRequestZ = 0.0D;
		player.setVelocity(direction.x * dashSpeed,
				player.getVelocity().y, direction.z * dashSpeed);
		player.velocityModified = true;
		st.fallbackRollReadyAt = now + FALLBACK_ROLL_COOLDOWN_TICKS;
		spawnNativeRollVisuals(player);
		broadcastRoll(player, CombatRollHook.ROLL_DURATION);
		TkGun.LOGGER.info("[mechaniciancombat] 无 Combat Roll：执行模组内置翻滚，速度={} 冷却 {} tick 玩家={}",
				dashSpeed, FALLBACK_ROLL_COOLDOWN_TICKS, player.getName().getString());
	}

	/**
	 * Full-suit input outside the gun state machine. Combat Roll owns the physical
	 * animation when installed; otherwise this path supplies the same dash impulse.
	 */
	private static void handleArmorDodgeRequest(ServerPlayerEntity player, PState st,
												float directionX, float directionZ) {
		long now = player.getWorld().getTime();
		st.rollRequestX = directionX;
		st.rollRequestZ = directionZ;
		if (armorDodgeUnavailable(st, now)) {
			return;
		}
		// Full-suit dodge is merged onto the sprint key and always executes the
		// mod-native dash impulse immediately instead of waiting on Combat Roll.
		startArmorDodge(player, st, now, true);
	}

	/** Entry point for Combat Roll's server event when no gun is held. */
	public static boolean onArmorRollStarted(ServerPlayerEntity player) {
		PState st = state(player);
		long now = player.getWorld().getTime();
		if (TkGun.holdingGun(player)
				|| !com.tk.gun.item.MechanicianUndersuitItem
						.canUseArmorDodge(player)) {
			return false;
		}
		return startArmorDodge(player, st, now, false);
	}

	private static boolean startArmorDodge(ServerPlayerEntity player, PState st,
										  long now, boolean fallbackRoll) {
		if (!player.isOnGround()
				&& !TkGun.holdingGun(player)
				&& com.tk.gun.item.ArmorUpgradeData
						.canUseStriderFreeFlight(player)) {
			// Airborne dodge key belongs to the jump backpack thruster.
			return false;
		}
		if (st.lastArmorDodgeAt == now) {
			return true;
		}
		if (armorDodgeUnavailable(st, now)) {
			return false;
		}
		st.lastArmorDodgeAt = now;
		st.armorDodgeBoostActive = true;
		st.armorDodgeCooldownUntil = 0L;
		st.armorDodgeDimension =
				player.getWorld().getRegistryKey().getValue().toString();
		st.speedBoostUntil = 0L;
		// Full armor outside a gun never enters ROLL/SLIDE gun states or the
		// roll-to-slide cycle. It only receives the roll and its speed reward.
		st.state = TkGun.State.IDLE;
		st.stateUntil = 0L;
		st.deployed = false;
		GunStateMachine.tickDash(player, st, now);
		if (fallbackRoll) {
			startArmorFallbackRoll(player, st, now);
		}
		rebroadcast(player);
		TkGun.LOGGER.info(
				"[mechaniciancombat] 全套盔甲翻滚 -> 持续加速，打断后冷却 {} tick 玩家={}",
				ARMOR_DODGE_COOLDOWN_TICKS,
				player.getName().getString());
		return true;
	}

	private static boolean armorDodgeUnavailable(PState st, long now) {
		return now < st.armorDodgeCooldownUntil
				|| st.armorDodgeBoostActive;
	}

	private static void startArmorFallbackRoll(ServerPlayerEntity player,
											  PState st, long now) {
		Vec3d direction = new Vec3d(st.rollRequestX, 0.0D, st.rollRequestZ);
		st.rollRequestX = 0.0D;
		st.rollRequestZ = 0.0D;
		if (direction.lengthSquared() < 1.0E-4D) {
			Vec3d velocity = player.getVelocity();
			direction = new Vec3d(velocity.x, 0.0D, velocity.z);
		}
		if (direction.lengthSquared() < 1.0E-4D) {
			Vec3d look = player.getRotationVec(1.0F);
			direction = new Vec3d(look.x, 0.0D, look.z);
		}
		if (direction.lengthSquared() < 1.0E-6D) {
			return;
		}
		direction = direction.normalize();
		double speed = rollDashSpeed(direction);
		player.setVelocity(direction.x * speed, player.getVelocity().y,
				direction.z * speed);
		player.velocityModified = true;
		spawnNativeRollVisuals(player);
		TkGun.LOGGER.info("[mechaniciancombat] 全套盔甲内置翻滚 速度={} 玩家={}",
				speed, player.getName().getString());
	}

	/** Keeps the persistent reward until manually or passively interrupted. */
	private static boolean tickArmorDodge(ServerPlayerEntity player,
			PState st, long now) {
		if (st.armorDodgeBoostActive) {
			String dimension = player.getWorld().getRegistryKey()
					.getValue().toString();
			boolean interrupted = !player.isAlive()
					|| player.isSpectator()
					|| player.hasVehicle()
					|| player.getAbilities().flying
					|| player.isFallFlying()
					|| TkGun.holdingGun(player)
					|| player.handSwinging
					|| player.isUsingItem()
					|| isJumpBackpackActive(player)
					|| SoulAnchorSkillService.isActive(player)
					|| !com.tk.gun.item.MechanicianUndersuitItem
							.canUseArmorDodge(player)
					|| !dimension.equals(st.armorDodgeDimension);
			if (interrupted) {
				stopArmorDodge(player, st, now, "passive");
				return true;
			}
		}
		if (st.armorDodgeCooldownUntil > 0L
				&& now >= st.armorDodgeCooldownUntil) {
			st.armorDodgeCooldownUntil = 0L;
			TkGun.LOGGER.info(
					"[mechaniciancombat] 全套盔甲闪避冷却结束 -> 可再次翻滚");
			return true;
		}
		return false;
	}

	private static boolean stopArmorDodge(ServerPlayerEntity player,
			PState st, long now, String reason) {
		if (!st.armorDodgeBoostActive) {
			return false;
		}
		st.armorDodgeBoostActive = false;
		st.armorDodgeCooldownUntil =
				now + ARMOR_DODGE_COOLDOWN_TICKS;
		st.armorDodgeDimension = "";
		player.setSprinting(false);
		GunStateMachine.tickDash(player, st, now);
		TkGun.LOGGER.info(
				"[mechaniciancombat] 全套盔甲加速结束（{}）-> 冷却 {} tick 玩家={}",
				reason, ARMOR_DODGE_COOLDOWN_TICKS,
				player.getName().getString());
		rebroadcast(player);
		return true;
	}

	private static void spawnNativeRollVisuals(ServerPlayerEntity player) {
		ServerWorld world = player.getServerWorld();
		for (int i = 0; i < 10; i++) {
			double angle = i * Math.PI / 5.0D;
			world.spawnParticles(net.minecraft.particle.ParticleTypes.CLOUD,
					player.getX() + Math.cos(angle) * 0.8D,
					player.getY() + 0.9D,
					player.getZ() + Math.sin(angle) * 0.8D,
					1, 0.0D, 0.0D, 0.0D, 0.02D);
		}
	}

	/** Falls back only when Combat Roll did not deliver its own physical-roll event in time. */
	private static void tickRollFallback(ServerPlayerEntity player, PState st, long now) {
		if (!st.rollFallbackPending || now < st.rollFallbackAt) {
			return;
		}
		st.rollFallbackPending = false;
		st.rollFallbackAt = 0;
		if (st.state == TkGun.State.ROLL || st.state == TkGun.State.ROLL_TO_IDLE
				|| st.state == TkGun.State.ROLL_TO_RUN
				|| st.state == TkGun.State.SLIDE || st.state == TkGun.State.SLIDE_READY
				|| player.getVelocity().horizontalLength() >= 0.15D) {
			return;
		}
		Vec3d flat = new Vec3d(st.rollRequestX, 0.0D, st.rollRequestZ);
		if (flat.lengthSquared() < 1.0E-4D) {
			Vec3d look = player.getRotationVec(1.0F);
			flat = new Vec3d(look.x, 0.0D, look.z);
		}
		st.rollRequestX = 0.0D;
		st.rollRequestZ = 0.0D;
		if (flat.lengthSquared() > 1.0E-6D) {
			flat = flat.normalize();
			flat = flat.multiply(rollDashSpeed(flat));
			player.setVelocity(flat.x, player.getVelocity().y, flat.z);
			player.velocityModified = true;
		}
		broadcastRoll(player, CombatRollHook.ROLL_DURATION);
		TkGun.LOGGER.info("[mechaniciancombat] Combat Roll 未启动物理翻滚 -> 延迟 {} tick 后执行兜底冲刺 玩家={}",
				2, player.getName().getString());
	}

	private static void startAimRollGlide(ServerPlayerEntity player, PState st,
			double rawDirX, double rawDirZ) {
		Vec3d dir = new Vec3d(rawDirX, 0.0D, rawDirZ);
		if (dir.lengthSquared() < 1.0E-6D) {
			Vec3d vel = player.getVelocity();
			dir = new Vec3d(vel.x, 0.0D, vel.z);
		}
		if (dir.lengthSquared() < 1.0E-6D) {
			Vec3d look = player.getRotationVec(1.0F);
			dir = new Vec3d(look.x, 0.0D, look.z);
		}
		if (dir.lengthSquared() < 1.0E-6D) {
			st.aimRollGlideActive = false;
			return;
		}
		dir = dir.normalize();
		double yawRad = Math.toRadians(player.getYaw());
		// Right horizontal unit vector in MC coordinates is (-cos(yaw), -sin(yaw)).
		double lateralWeight = Math.min(1.0D,
				Math.abs(dir.x * Math.cos(yawRad) + dir.z * Math.sin(yawRad)));
		double targetDistance = TkGun.AIM_ROLL_DISTANCE_FORWARD
				+ lateralWeight * (TkGun.AIM_ROLL_DISTANCE_SIDE
						- TkGun.AIM_ROLL_DISTANCE_FORWARD);
		st.aimRollGlideActive = true;
		st.aimRollGlideDirX = dir.x;
		st.aimRollGlideDirZ = dir.z;
		st.aimRollGlideFromX = player.getX();
		st.aimRollGlideFromZ = player.getZ();
		st.aimRollGlideTargetDistance = targetDistance;
		double initialSpeed = 2.0D * targetDistance / TkGun.AIM_ROLL_MOVE_TICKS;
		Vec3d velocity = player.getVelocity();
		player.setVelocity(dir.x * initialSpeed, velocity.y, dir.z * initialSpeed);
		player.velocityModified = true;
	}

	private static void tickAimRollGlide(ServerPlayerEntity player, PState st, long now) {
		if (!st.aimRollGlideActive) {
			return;
		}
		if (st.state != TkGun.State.AIM_ROLL
				|| st.shotIndex == TkGun.AIM_ROLL_SETTLE_SHOT_INDEX) {
			st.aimRollGlideActive = false;
			return;
		}
		long elapsed = Math.max(0L, now - st.stateStarted);
		Vec3d velocity = player.getVelocity();
		if (elapsed >= TkGun.AIM_ROLL_MOVE_TICKS) {
			st.aimRollGlideActive = false;
			if (Math.abs(velocity.x) > 1.0E-5D || Math.abs(velocity.z) > 1.0E-5D) {
				player.setVelocity(0.0D, velocity.y, 0.0D);
				player.velocityModified = true;
			}
			return;
		}
		double dx = player.getX() - st.aimRollGlideFromX;
		double dz = player.getZ() - st.aimRollGlideFromZ;
		double travelled = Math.max(0.0D,
				dx * st.aimRollGlideDirX + dz * st.aimRollGlideDirZ);
		double remaining = Math.max(0.0D,
				st.aimRollGlideTargetDistance - travelled);
		double progress = elapsed / (double) TkGun.AIM_ROLL_MOVE_TICKS;
		double speed = Math.min(remaining,
				2.0D * st.aimRollGlideTargetDistance
						/ TkGun.AIM_ROLL_MOVE_TICKS * (1.0D - progress));
		player.setVelocity(st.aimRollGlideDirX * speed, velocity.y,
				st.aimRollGlideDirZ * speed);
		player.velocityModified = true;
	}

	private static double rollDashSpeed(Vec3d direction) {
		double lateralWeight = Math.min(1.0D, Math.abs(direction.x));
		return TkGun.ROLL_DASH_SPEED
				* (1.0D + lateralWeight * (TkGun.ROLL_SIDE_SPEED_MULTIPLIER - 1.0D));
	}

	public static void broadcastRoll(ServerPlayerEntity player, int ticks) {
		MinecraftServer server = player.getServer();
		if (server != null) {
			PState st = state(player);
			long now = player.getWorld().getTime();
			int gameplayTicks = Math.max(1, ticks);
			boolean veritasMain = isVeritasMainHand(player);
			boolean veritasLoop = veritasMain && st.veritasRollLoop;
			boolean kineticSwordRunEntry = TkGun.isKineticSword(player)
					&& st.kineticSwordDodgeBoost;
			int stateTicks = veritasMain
					? (veritasLoop
							? TkGun.VERITAS_ROLL_LOOP_STATE_TICKS
							: TkGun.VERITAS_ROLL_STATE_TICKS)
					: kineticSwordRunEntry
							? TkGun.KINETIC_SWORD_IDLE_TO_RUN_TICKS
							: Math.max(gameplayTicks, CombatRollHook.ROLL_STATE_TICKS);
			// 每次真正开始翻滚都重开预输入。Alt+Z 的组合输入可能比 ROLL 状态先到，
			// 先把队列里的专注意图转成“0.38s 预输入”；没有组合输入才清空。
			boolean queuedFocus = st.dodgeFocusQueued
					&& now <= st.dodgeFocusQueuedAt + DODGE_COMBO_BUFFER_TICKS;
			boolean enteringRoll = st.state != TkGun.State.ROLL
					&& st.state != TkGun.State.ROLL_TO_IDLE
					&& st.state != TkGun.State.ROLL_TO_RUN;
			if (enteringRoll) {
				st.rollMoveIntent = false;
				st.rollQuickFocusEligible = st.rollStartedFromFocus
						&& TkGun.holdingGun(player);
			}
			if (enteringRoll && queuedFocus && st.rollQuickFocusEligible
					&& now >= st.overheatUntil) {
				// Scheme A: Focus-originated Dodge+Z combo goes straight into full 0.75 s
				// rolling_fast_ready (AIM_ROLL, 15 ticks) without playing a separate ROLL first.
				st.dodgeFocusQueued = false;
				st.dodgeFocusQueuedAt = 0;
				st.rollInputAccepted = false;
				st.rollFocusRequested = false;
				st.rollFocusAt = 0;
				st.rollFocusUntil = 0;
				st.rollStartedFromFocus = false;
				st.rollQuickFocusEligible = false;
				st.rollRequestBackward = false;
				st.veritasRollLoop = false;
				st.veritasRollDashActive = false;
				st.veritasRollDashStillTicks = 0;
				st.meleeDashStunHits.clear();
				clearDodgeCooldownsForFocus(st);
				st.deployed = true;
				st.focusShots = 0;
				st.shotIndex = 1;
				st.heat = 0.0F;
				st.reloadUntil = 0;
				st.lastDodgeKind = 0;
				st.dodgeBlockUntil = 0;
				st.dashUntil = 0;
				st.speedBoostUntil = 0;
				GunStateMachine.clearDash(player);
				lockAimAfterDodge(st, now);
				st.quickFocusGuardUntil = now + 4;
				setState(server, player, TkGun.State.AIM_ROLL, TkGun.AIM_TICKS_ROLL);
				startAimRollGlide(player, st, st.lastRollDirX, st.lastRollDirZ);
				playSound(player, TkGun.SND_ROLL, 0.9F, 1.0F);
				TkGun.LOGGER.info("[mechaniciancombat] 专注态闪避+Z 组合 -> 直进完整 rolling_fast_ready ({} ticks, 目标位移={}格) 玩家={}",
						TkGun.AIM_TICKS_ROLL, round3(st.aimRollGlideTargetDistance),
						player.getName().getString());
				return;
			}
			st.rollFocusRequested = queuedFocus && st.rollQuickFocusEligible && !veritasMain;
			st.dodgeFocusQueued = false;
			st.dodgeFocusQueuedAt = 0;
			st.rollInputAccepted = false;
			st.rollFocusAt = now + com.tk.gun.CombatRollHook.ROLL_FAST_FOCUS_TICKS;
			// 快速蹲射宽限从"翻滚玩法窗口结束"再往后算。多次路径（combat_roll 事件 / 按键兜底 /
			// 高速位移兜底）在同一 tick 重复进来也只延长窗口，不会缩短或重复扣奖励。
			st.rollFocusUntil = Math.max(st.rollFocusUntil,
					now + stateTicks + ROLL_FAST_FOCUS_GRACE_TICKS);
			if (queuedFocus) {
				TkGun.LOGGER.info("[mechaniciancombat] ROLL 开始，专注翻滚组合预输入={} -> 0.38s 快速蹲射判定 玩家={}",
						st.rollQuickFocusEligible, player.getName().getString());
			}
			st.rollStartedFromFocus = st.rollQuickFocusEligible;
			if (veritasMain) {
				st.shotIndex = veritasLoop ? TkGun.VERITAS_ROLL_LOOP_SHOT_INDEX : 0;
			}
			if (enteringRoll && kineticSwordRunEntry) {
				st.shotSeq++;
			}
			setState(server, player, TkGun.State.ROLL, stateTicks);
			if (enteringRoll && veritasMain) {
				st.veritasRollDashActive = st.dashUntil > now;
				st.veritasRollDashStillTicks = 0;
				st.meleeDashStunHits.clear();
				st.meleeDashStunFromX = player.getX();
				st.meleeDashStunFromZ = player.getZ();
				st.meleeDashAimYaw = player.getYaw();
				st.meleePlayedSoundCues.clear();
				playMeleeAnimationSounds(player, st,
						veritasLoop ? "roll_loop" : "roll", 0.0D);
			} else if (enteringRoll && kineticSwordRunEntry) {
				st.meleeDashStunHits.clear();
				st.meleeDashStunFromX = player.getX();
				st.meleeDashStunFromZ = player.getZ();
				st.meleeDashAimYaw = player.getYaw();
				st.meleePlayedSoundCues.clear();
				playMeleeAnimationSounds(player, st, "idle_to_run", 0.0D);
				TkGun.LOGGER.info(
						"[mechaniciancombat] kinetic sword idle_to_run dash-slash started "
								+ "({} ticks, swept hit ticks {}..{}) player={}",
						stateTicks,
						TkGun.KINETIC_SWORD_IDLE_TO_RUN_HIT_START_TICK,
						TkGun.KINETIC_SWORD_IDLE_TO_RUN_HIT_END_TICK,
						player.getName().getString());
			}
			st.rollRequestBackward = false;
		}
	}

	private static boolean isVeritasGrounded(ServerPlayerEntity player, PState st, long now) {
		return player.isOnGround()
				|| (st.veritasLastGroundedAt > 0L
						&& now - st.veritasLastGroundedAt <= TkGun.VERITAS_LOOP_COYOTE_TICKS);
	}

	private static void executeVeritasDashCancelRoll(ServerPlayerEntity player, PState st,
			long now, double dirX, double dirZ, boolean backward) {
		st.veritasDashDodgeQueued = false;
		st.veritasRollDashQueued = false;
		st.veritasStandingPressAt = 0L;
		st.meleeDashAttack = false;
		st.meleeReturning = false;
		st.meleeSpLoadPhase = false;
		st.veritasSpQueued = false;
		st.meleeDashReturn = false;
		st.meleeReturnToRun = false;
		st.meleeDashResumeSprint = false;
		st.meleeHoldOver = false;
		st.meleeAtk3Lunge = false;
		st.meleeCombo = 0;
		st.lastMeleeAt = 0L;
		st.meleeQueued = false;
		st.meleeInputHeld = false;
		st.meleeInputPressedAt = 0L;
		st.meleeDashStunHits.clear();
		// Unrestricted Veritas ATK_run <-> roll test loop: clear chain locks & cooldowns.
		st.lastDodgeKind = 0;
		st.lastDodgeAt = 0L;
		st.dodgeLockUntil = 0L;
		st.dodgeBlockUntil = 0L;
		st.fallbackRollReadyAt = 0L;
		st.state = TkGun.State.IDLE;
		st.stateUntil = 0;
		st.rollRequestX = dirX;
		st.rollRequestZ = dirZ;
		st.rollRequestBackward = backward;
		GunStateMachine.onDodgeStarted(player, st, now, true);
		st.rollInputAccepted = true;
		st.rollStartedFromFocus = false;
		st.rollQuickFocusEligible = false;
		st.deployed = false;
		st.focusShots = 0;
		st.focusRamp = 0;
		clearPendingShots(player, st, "Veritas ATK_run 循环翻滚");
		st.veritasRollLoop = true;
		startFallbackRoll(player, st, now);
		TkGun.LOGGER.info("[mechaniciancombat] Veritas ATK_run -> 循环翻滚 (roll_loop @ 0.21s) 玩家={}",
				player.getName().getString());
	}

	private static void tickVeritasRoll(ServerPlayerEntity player, PState st, long now) {
		if (st.state != TkGun.State.ROLL || !isVeritasMainHand(player)) {
			return;
		}
		long elapsed = Math.max(0L, now - st.stateStarted);
		boolean loopRoll = st.veritasRollLoop;
		int hitStart = loopRoll
				? TkGun.VERITAS_ROLL_LOOP_HIT_START_TICK
				: TkGun.VERITAS_ROLL_HIT_START_TICK;
		int hitEnd = loopRoll
				? TkGun.VERITAS_ROLL_LOOP_HIT_END_TICK
				: TkGun.VERITAS_ROLL_HIT_END_TICK;
		int cancelTick = loopRoll
				? TkGun.VERITAS_ROLL_LOOP_DASH_CANCEL_TICK
				: TkGun.VERITAS_ROLL_DASH_CANCEL_TICK;
		playMeleeAnimationSounds(player, st,
				loopRoll ? "roll_loop" : "roll", elapsed / 20.0D);
		if (elapsed < hitStart) {
			st.meleeDashStunFromX = player.getX();
			st.meleeDashStunFromZ = player.getZ();
			st.meleeDashAimYaw = player.getYaw();
			return;
		}
		if (elapsed <= hitEnd) {
			double dx = player.getX() - st.meleeDashStunFromX;
			double dz = player.getZ() - st.meleeDashStunFromZ;
			if (Math.hypot(dx, dz) > 0.02D) {
				st.meleeDashAimYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			} else {
				st.meleeDashAimYaw = player.getYaw();
			}
			performDashMeleeStunHit(player, st);
		}
		if (elapsed >= cancelTick
				&& st.veritasRollDashQueued
				&& isVeritasGrounded(player, st, now)
				&& !st.deployed && !player.isUsingItem()
				&& SoulAnchorSkillService.allowsMeleeStart(player)) {
			st.veritasRollDashQueued = false;
			st.rollStartedFromFocus = false;
			st.rollQuickFocusEligible = false;
			st.state = TkGun.State.IDLE;
			st.stateUntil = 0L;
			st.veritasRollLoop = false;
			beginDashMelee(player, st, now);
			TkGun.LOGGER.info("[mechaniciancombat] Veritas {} ({}t) -> early queued ATK_run branch player={}",
					loopRoll ? "ROLL_LOOP" : "ROLL", elapsed,
					player.getName().getString());
		}
	}

	private static void tickKineticSwordRunEntry(
			ServerPlayerEntity player, PState st, long now) {
		if (st.state != TkGun.State.ROLL
				|| !TkGun.isKineticSword(player)
				|| !st.kineticSwordDodgeBoost) {
			return;
		}
		long elapsed = Math.max(0L, now - st.stateStarted);
		playMeleeAnimationSounds(player, st, "idle_to_run", elapsed / 20.0D);
		if (elapsed < TkGun.KINETIC_SWORD_IDLE_TO_RUN_HIT_START_TICK) {
			st.meleeDashStunFromX = player.getX();
			st.meleeDashStunFromZ = player.getZ();
			st.meleeDashAimYaw = player.getYaw();
			return;
		}
		if (elapsed <= TkGun.KINETIC_SWORD_IDLE_TO_RUN_HIT_END_TICK) {
			double dx = player.getX() - st.meleeDashStunFromX;
			double dz = player.getZ() - st.meleeDashStunFromZ;
			if (Math.hypot(dx, dz) > 0.02D) {
				st.meleeDashAimYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			} else {
				st.meleeDashAimYaw = player.getYaw();
			}
			performDashMeleeStunHit(player, st);
		}
	}

	private static boolean isKineticSwordNormalAtk1To5(
			ServerPlayerEntity player, PState st) {
		return TkGun.isKineticSword(player)
				&& st.state == TkGun.State.MELEE
				&& st.kineticSwordSpecial <= 0
				&& !st.kineticSwordAccelerationAttack
				&& st.meleeCombo >= 1 && st.meleeCombo <= 5
				&& (st.kineticSwordAttack || st.kineticSwordReturn || st.meleeReturning);
	}

	private static void clearKineticSwordMeleeForDodgeCancel(PState st) {
		st.kineticSwordAttack = false;
		st.kineticSwordReturn = false;
		st.kineticSwordQueued = false;
		st.kineticSwordSpecial = 0;
		st.kineticSwordSpecialQueued = 0;
		st.kineticSwordHitIndex = 0;
		st.kineticSwordMoveDistance = 0.0D;
		st.kineticSwordMoveTraveled = 0.0D;
		st.meleeReturning = false;
		st.meleeQueued = false;
		st.meleeInputHeld = false;
		st.meleeInputPressedAt = 0L;
		st.meleeCombo = 0;
		st.meleeHitstopTicks = 0;
		st.meleeHitstopClaimedMask = 0;
		st.lastMeleeAt = 0L;
		st.state = TkGun.State.IDLE;
		st.stateUntil = 0L;
	}

	/**
	 * **翻滚开始**（`CombatRollHook` 调）：走状态机那一关 ——
	 * 连锁闪避（翻滚↔滑铲 连着来）会被锁；每次翻滚给 3 秒加速冲刺；翻滚 = 离开专注射击。
	 * 翻滚本身的位移/动画归 combat_roll，我们只管枪这边。
	 */
	public static void onRollStarted(ServerPlayerEntity player) {
		PState st = state(player);
		boolean startingFromFocus = st.deployed;
		long now = player.getWorld().getTime();
		boolean conditionDrivenDodge =
				TkGun.isBasicCombatWeapon(player);
		if (SoulAnchorSkillService.isActive(player)) {
			return;
		}
		boolean veritasMeleeRecovery = isVeritasMainHand(player)
				&& st.state == TkGun.State.MELEE
				&& (st.meleeReturning
						|| TkGun.isVeritasSpStep(st.meleeCombo));
		boolean kineticSwordNormalCancel =
				isKineticSwordNormalAtk1To5(player, st);
		if (GunStateMachine.blocksDodge(st.state,
				veritasMeleeRecovery || kineticSwordNormalCancel,
				now - st.stateStarted)) {
			return;
		}
		st.veritasRollLoop = false;
		if (kineticSwordNormalCancel) {
			clearKineticSwordMeleeForDodgeCancel(st);
		}
		if (veritasMeleeRecovery) {
			st.meleeReturning = false;
			st.meleeSpLoadPhase = false;
			st.veritasSpQueued = false;
			st.meleeDashReturn = false;
			st.meleeReturnToRun = false;
			st.meleeQueued = false;
			st.meleeCombo = 0;
			st.lastMeleeAt = 0L;
		}
		if (st.state.isMortar()) {
			refundPendingMortarAmmo(player, st);
			com.tk.gun.state.PlayerStateLifecycle.resetMortarState(st);
		}
		if (conditionDrivenDodge && st.kineticSwordDodgeBoost
				&& st.lastDodgeAt != now) {
			return;
		}
		// 非专注状态下，翻滚结束后的下一次 Alt 必须走滑铲。combat_roll 事件通常先于
		// GunRollPayload 到达；这里不能抢先广播 ROLL，否则会把“滑铲”覆盖成第二次翻滚。
		if (!conditionDrivenDodge && st.lastDodgeKind == 1
				&& !st.deployed && !st.rollInputAccepted
				&& now < st.dashUntil && st.lastDodgeAt != now) {
			TkGun.LOGGER.info("[mechaniciancombat] 翻滚事件：下一次 Alt 应由滑铲接管，事件先忽略 玩家={}",
					player.getName().getString());
			return;
		}
		if (!conditionDrivenDodge && st.lastDodgeKind == 1
				&& !st.deployed && now >= st.dashUntil) {
			st.lastDodgeKind = 0;
			TkGun.LOGGER.info("[mechaniciancombat] roll event: slide window expired -> restart roll cycle player={}",
					player.getName().getString());
		}
		// 滑铲结束后的 1 秒锁同样约束 combat_roll 自己触发的事件。
		// 过热 / Focus_over 仍允许翻滚打断，避免恢复流程被锁死。
		if (!conditionDrivenDodge && now < st.dodgeBlockUntil
				&& !st.state.isInterruptibleByRoll()) {
			TkGun.LOGGER.info("[mechaniciancombat] 翻滚事件：滑铲后冷却中，忽略 玩家={}", player.getName().getString());
			return;
		}
		boolean kineticRewardThisTick = conditionDrivenDodge
				&& st.kineticSwordDodgeBoost && st.lastDodgeAt == now;
		boolean rewardAlreadyGranted = kineticRewardThisTick
				|| !conditionDrivenDodge
						&& (st.rollFallbackPending || st.rollInputAccepted);
		st.rollFallbackPending = false;
		st.rollFallbackAt = 0;
		boolean locked = rewardAlreadyGranted
				? false : GunStateMachine.onDodgeStarted(player, st, now, true);
		if (st.state.isInterruptibleByRoll()) {
			interruptForRoll(player, st, "翻滚事件");
			return;
		}
		if (locked) {
			st.rollStartedFromFocus = false;
			TkGun.LOGGER.info("[mechaniciancombat] 闪避被锁（连锁冷却中）-> 这次翻滚不给冲刺/不切枪状态 玩家={}",
					player.getName().getString());
			return;
		}
		st.rollStartedFromFocus = startingFromFocus;
		clearPendingShots(player, st, "翻滚离开专注");
		st.deployed = false;                 // 翻滚 = 离开专注射击
		st.focusShots = 0;
		st.focusRamp = 0;
		broadcastRoll(player, com.tk.gun.CombatRollHook.ROLL_DURATION);
	}

	/** 让别的系统也能查到玩家当前状态（客户端只读镜像）。 */
	public static Map<UUID, PState> all() {
		return STATES;
	}

	/**
	 * **一次真实出膛**：量到的枪口 + 朝向 → 射线命中（hitscan）→ 伤害 / 落点爆裂 / 弹道粒子 / 枪口粒子。
	 *
	 * <p>2026-10-14 从 {@link #releaseShot} 里抽出来，因为**强化的过载连射**要复用同一份：
	 * 普通单发是"服务端排队 + 出伤帧出膛"；强化连射是"客户端按 `Focus_over_shooting` 里枪口焰的
	 * 节奏连发 7 个开火包"，服务端每收到一个包就当场调这里一次（见 {@link #tryOverFire}）。
	 *
	 * @param damageMult 伤害倍率（现在只有普通单发 1.0 这一个调用方；留参数是为了以后加"蓄力/过载"类效果）
	 */
	private static Vec3d fireOnce(ServerPlayerEntity player, PState st,
								 float damageMult, String ammoId,
								 ItemStack ammoStack) {
		MeleeImpactService.sendGunShotShake(player);
		ProjectileShotProfile profile = ProjectileShotProfile.create(
				ammoId, rangedDamage(player), damageMult);
		// —— 枪口 / 枪管朝向 ——
		// 优先用**客户端渲染 locator 骨骼时量出来的**（真正看得见的枪口/枪管）；
		// 没有或不合理（离玩家太远 = 乱报）就退回服务端按 bodyYaw 算的老办法。
		Vec3d muzzle;
		Vec3d dir;
		boolean usedClientMuzzle = st.fireMuzzleOk;
		if (usedClientMuzzle) {
			muzzle = new Vec3d(st.fireMx, st.fireMy, st.fireMz);
			dir = new Vec3d(st.fireDx, st.fireDy, st.fireDz);
		} else {
			muzzle = muzzlePos(player);
			dir = muzzleDir(player);
		}
		// ⚠️ 这里**不要**清 `fireMuzzleOk`！（2026-10-14 用户："第一发是对的，后面几发不在枪口"）
		// 客户端发枪口数据是"扣扳机那一下"发的，而第 2..N 发是排队十几 tick 后才出膛的 ——
		// 每发清一次标志的话，后面几发就会退回用服务端**固定推算**的枪口（MUZZLE_SIDE=-0.25 → 偏到枪口左边）。
		// 保留标志 = 整梭子都用客户端量出来的真实枪口（下一发扣扳机时客户端会再刷新一次）。
		dir = dir.normalize();

		ServerWorld world = player.getServerWorld();
		// ⚠️ 枪口在**模型自己的高度**上（作者把炮扛在腰/胯位置，实测离脚底只有 0.1~0.6 格），
		//    贴着斜坡/台阶时这个点可能正好在一个方块里面 → 射线 0 距离就"撞"停，像卡壳。
		//    这里沿枪管方向一点点往前挪，直到离开方块（最多 1.5 格），观感上还是从枪口出来。
		int nudges = 0;
		while (nudges < 15 && !world.getBlockState(net.minecraft.util.math.BlockPos.ofFloored(muzzle)).isAir()) {
			muzzle = muzzle.add(dir.multiply(0.1D));
			nudges++;
		}
		// 枪口自发光：与模型 fire1..4 的 0.2083s 枪口焰同寿命，5 tick 内由亮到暗。
		// 位置稍微沿枪管前移，避免辉光中心被枪管挡住。
		Vec3d glowPos = muzzle.add(dir.multiply(0.06D));
		world.spawnParticles(TkGunParticles.MUZZLE_GLOW,
				glowPos.x, glowPos.y, glowPos.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
		// 熔铁矢：从枪口定位器发射满蓄力三叉戟，出膛后播放一周期旧 skill_spark 粒子。
		if (profile.is(ProjectileShotProfile.Kind.MOLTEN_TRIDENT)) {
			spawnMoltenTrident(world, player, muzzle, dir, ammoStack);
			Vec3d sparkPos = muzzle.add(dir.multiply(0.45D));
			world.spawnParticles(TkGunParticles.SKILL_SPARK,
					sparkPos.x, sparkPos.y, sparkPos.z,
					1, 0.0D, 0.0D, 0.0D, 0.0D);
			return muzzle;
		}
		if (profile.is(ProjectileShotProfile.Kind.GRAPESHOT)) {
			spawnGrapeshot(world, player, muzzle, dir, profile);
			return muzzle;
		}
		if (profile.is(ProjectileShotProfile.Kind.ROSE_QUARTZ)) {
			spawnRoseQuartz(world, player, muzzle, dir, profile);
			return muzzle;
		}
		if (PROBE_NEXT_SHOT) {
			PROBE_NEXT_SHOT = false;
			TkGun.LOGGER.info("[mechaniciancombat] 枪口实测: 枪口=({}, {}, {}) 玩家=({}, {}, {}) 相对高度={} 朝向=({}, {}, {}) 客户端量到={}",
					round3(muzzle.x), round3(muzzle.y), round3(muzzle.z),
					round3(player.getX()), round3(player.getY()), round3(player.getZ()),
					round3(muzzle.y - player.getY()),
					round3(dir.x), round3(dir.y), round3(dir.z), st.fireMuzzleOk);
		}
		spawnDynamicBullet(world, player, muzzle, dir, profile, false);

		// —— 枪口特效 ——
		// ⚠️ 2026-10-15 用户："**枪口，不要使用那个傀儡的、它的那个攻击特效**，因为枪口它本来就有了" ——
		//    枪口焰本体（fire1..fire4 四段平面 + dash 速度线 + 弹壳 shell）是**作者模型自带**的，
		//    客户端按动画里的 scale 关键帧翻出来。之前服务端在这上面又叠了一层
		//    `energy_converge`（那是从**傀儡**那包 粒子.zip 里切出来的）+ 火焰/烟，
		//    现在**全部撤掉**，枪口只留模型自己的表现。
		// 弹壳本体由模型自带的 shell 骨骼和动画表现；开火时不再额外生成
		// 原版黑灰色烟雾粒子。
		return muzzle;
	}

}
