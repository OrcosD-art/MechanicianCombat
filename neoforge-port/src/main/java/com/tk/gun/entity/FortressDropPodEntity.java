package com.tk.gun.entity;

import com.tk.gun.CombatTargeting;
import com.tk.gun.TkGun;
import com.tk.gun.TkGunServer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtHelper;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Invulnerable drop pod summoned by the Summon Antenna with a Fortress Dispatch
 * Capsule installed.
 *
 * <p>Plays the authored {@code landing} animation (3.25 s = 65 ticks), fires
 * the Molten Golem landing blast at the authored 0.125 s damage/impact keyframe,
 * then allows an empty-handed player to right-click to retrieve the stored
 * Fortress Destroyer Gun. Upon retrieval the {@code gun} bone group hides
 * immediately, the pod plays the 2-second {@code recycle} takeoff animation
 * (40 ticks), and fades out over the final 1 second (20 ticks) before discarding.
 * All authored sounds are played as detached world-positioned sound events so
 * they always finish playing even after an animation completes or the pod discards.
 */
public final class FortressDropPodEntity extends Entity implements GeoEntity {
	public static final int LANDING_TICKS = 65;
	public static final int DAMAGE_TICK = 3;
	public static final int RECYCLE_TICKS = 40;
	public static final int RECYCLE_FADE_TICKS = 20;
	public static final int RECYCLE_FADE_START_TICK =
			RECYCLE_TICKS - RECYCLE_FADE_TICKS;
	public static final int FADE_TICKS = RECYCLE_TICKS;
	private static final double LANDING_DAMAGE_RADIUS = 6.0D;
	private static final float LANDING_BURN_DAMAGE = 4.0F;
	private static final float LANDING_IGNITE_SECONDS = 4.0F;
	private static final int LANDING_BURN_INTERVAL_TICKS = 10;
	private static final double RECYCLE_KNOCKBACK_RADIUS = 6.0D;
	private static final double PUSH_OUT_RADIUS = 5.0D;
	private static final double PUSH_TARGET_RADIUS = 5.5D;
	private static final int PUSH_TICKS = 6;
	private static final int SOUND_EXPLOSION_TICK = 2;
	private static final int SOUND_DRILLING_TICK = 3;
	private static final int SOUND_MECH4_TICK = 40;
	private static final int SOUND_STEAM_TICK = 52;
	private static final int SOUND_RECYCLE_ROCKET1_TICK = 1;
	private static final int SOUND_RECYCLE_ROCKET2_TICK = 13;

	private static final SoundEvent EXPLOSION_SOUND =
			SoundEvent.of(TkGun.SND_EXPLOSION1);
	private static final SoundEvent DRILLING_SOUND =
			SoundEvent.of(TkGun.id("drop_pod_drilling"));
	private static final SoundEvent MECH4_SOUND =
			SoundEvent.of(TkGun.SND_HUNTER_MECH4);
	private static final SoundEvent STEAM_SOUND =
			SoundEvent.of(TkGun.id("helmet_steam_hiss"));
	private static final SoundEvent RELOAD2_SOUND =
			SoundEvent.of(TkGun.id("reload2"));
	private static final SoundEvent ROCKET1_SOUND =
			SoundEvent.of(TkGun.id("drop_pod_rocket_1"));
	private static final SoundEvent ROCKET2_SOUND =
			SoundEvent.of(TkGun.id("drop_pod_rocket_2"));

	private static final TrackedData<Float> VISUAL_YAW =
			DataTracker.registerData(FortressDropPodEntity.class,
					TrackedDataHandlerRegistry.FLOAT);
	private static final TrackedData<Boolean> LANDED =
			DataTracker.registerData(FortressDropPodEntity.class,
					TrackedDataHandlerRegistry.BOOLEAN);
	private static final TrackedData<Boolean> GUN_TAKEN =
			DataTracker.registerData(FortressDropPodEntity.class,
					TrackedDataHandlerRegistry.BOOLEAN);
	private static final TrackedData<Integer> FADE_PROGRESS =
			DataTracker.registerData(FortressDropPodEntity.class,
					TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Integer> GUN_VARIANT =
			DataTracker.registerData(FortressDropPodEntity.class,
					TrackedDataHandlerRegistry.INTEGER);

	private static final RawAnimation LANDING =
			RawAnimation.begin().thenPlayAndHold("landing");
	private static final RawAnimation RECYCLE =
			RawAnimation.begin().thenPlayAndHold("recycle");

	private final AnimatableInstanceCache animationCache =
			GeckoLibUtil.createInstanceCache(this);
	private UUID ownerUuid;
	private ItemStack storedGun = ItemStack.EMPTY;
	private int landingElapsed;
	private int soundMask;
	private boolean impactTriggered;
	private int fadeElapsed;
	private final List<LandingPush> landingPushes = new ArrayList<>();

	private static final class LandingPush {
		private final UUID targetUuid;
		private final Vec3d direction;
		private final double speedPerTick;
		private int remainingTicks;

		private LandingPush(UUID targetUuid, Vec3d direction,
							double speedPerTick, int remainingTicks) {
			this.targetUuid = targetUuid;
			this.direction = direction;
			this.speedPerTick = speedPerTick;
			this.remainingTicks = remainingTicks;
		}
	}

	private static final java.util.Set<FortressDropPodEntity> ACTIVE_SERVER_PODS =
			java.util.concurrent.ConcurrentHashMap.newKeySet();

	public static java.util.List<FortressDropPodEntity> loadedPodsForOwner(UUID ownerUuid) {
		if (ownerUuid == null || ACTIVE_SERVER_PODS.isEmpty()) {
			return java.util.List.of();
		}
		java.util.List<FortressDropPodEntity> result = new java.util.ArrayList<>();
		java.util.Iterator<FortressDropPodEntity> iterator = ACTIVE_SERVER_PODS.iterator();
		while (iterator.hasNext()) {
			FortressDropPodEntity pod = iterator.next();
			if (pod == null || pod.isRemoved() || pod.getWorld() == null
					|| pod.getWorld().isClient()) {
				iterator.remove();
				continue;
			}
			if (pod.isOwnedBy(ownerUuid)) {
				result.add(pod);
			}
		}
		return result;
	}

	public static void clearServerRegistry() {
		ACTIVE_SERVER_PODS.clear();
	}

	public FortressDropPodEntity(EntityType<? extends FortressDropPodEntity> type,
								 World world) {
		super(type, world);
		setNoGravity(true);
		setInvulnerable(true);
		if (world != null && !world.isClient()) {
			ACTIVE_SERVER_PODS.add(this);
		}
	}

	public void setOwnerUuid(UUID ownerUuid) {
		this.ownerUuid = ownerUuid;
		if (getWorld() != null && !getWorld().isClient() && !isRemoved()) {
			ACTIVE_SERVER_PODS.add(this);
		}
	}

	public UUID getOwnerUuid() {
		return ownerUuid;
	}

	public boolean isOwnedBy(UUID uuid) {
		return uuid != null && uuid.equals(ownerUuid);
	}

	public void setVisualYaw(float yaw) {
		dataTracker.set(VISUAL_YAW, MathHelper.wrapDegrees(yaw));
	}

	public float visualYaw() {
		float yaw = dataTracker.get(VISUAL_YAW);
		return Float.isFinite(yaw) ? yaw : MathHelper.wrapDegrees(getYaw());
	}

	public void setStoredGun(ItemStack stack) {
		this.storedGun = stack == null || stack.isEmpty()
				? ItemStack.EMPTY : stack.copyWithCount(1);
		dataTracker.set(GUN_VARIANT,
				com.tk.gun.item.FortressCapsuleBindingData.gunVariant(this.storedGun));
	}

	public int gunVariant() {
		return dataTracker.get(GUN_VARIANT);
	}

	public UUID storedGunUuid() {
		return com.tk.gun.item.FortressCapsuleBindingData.gunUuid(storedGun);
	}

	public boolean isLanded() {
		return dataTracker.get(LANDED);
	}

	public boolean isGunTaken() {
		return dataTracker.get(GUN_TAKEN);
	}

	/**
	 * Transfers the stored gun out of this pod (for re-deployment by the owner)
	 * without leaving duplicates.
	 */
	public ItemStack extractStoredGunForRedeploy() {
		if (isGunTaken()) {
			return ItemStack.EMPTY;
		}
		ItemStack result = storedGun.isEmpty()
				? new ItemStack(com.tk.gun.item.FortressCapsuleBindingData
						.itemForVariant(gunVariant()))
				: storedGun.copyWithCount(1);
		storedGun = ItemStack.EMPTY;
		dataTracker.set(GUN_TAKEN, true);
		return result;
	}

	public float fadeAlpha(float partialTick) {
		if (!isGunTaken()) {
			return 1.0F;
		}
		int progress = dataTracker.get(FADE_PROGRESS);
		float elapsed = Math.min(RECYCLE_TICKS,
				progress + MathHelper.clamp(partialTick, 0.0F, 1.0F));
		if (elapsed <= RECYCLE_FADE_START_TICK) {
			return 1.0F;
		}
		float fadeProgress = (elapsed - RECYCLE_FADE_START_TICK)
				/ (float) RECYCLE_FADE_TICKS;
		return MathHelper.clamp(1.0F - fadeProgress, 0.0F, 1.0F);
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder) {
		builder.add(VISUAL_YAW, 0.0F);
		builder.add(LANDED, false);
		builder.add(GUN_TAKEN, false);
		builder.add(FADE_PROGRESS, 0);
		builder.add(GUN_VARIANT,
				com.tk.gun.item.FortressCapsuleBindingData.VARIANT_FORTRESS);
	}

	@Override
	public void tick() {
		super.tick();
		setVelocity(Vec3d.ZERO);
		if (getWorld().isClient()) {
			return;
		}
		ACTIVE_SERVER_PODS.add(this);
		tickLandingPushes();
		if (isGunTaken()) {
			fadeElapsed++;
			playRecycleSounds();
			dataTracker.set(FADE_PROGRESS, Math.min(RECYCLE_TICKS, fadeElapsed));
			if (fadeElapsed >= RECYCLE_TICKS) {
				discard();
			}
			return;
		}
		if (!isLanded()) {
			landingElapsed++;
			playLandingSounds();
			if (!impactTriggered && landingElapsed >= DAMAGE_TICK) {
				impactTriggered = true;
				performLandingExplosion();
			} else if (impactTriggered && landingElapsed > DAMAGE_TICK
					&& (landingElapsed - DAMAGE_TICK) % LANDING_BURN_INTERVAL_TICKS == 0) {
				applyLandingBurnZone();
			}
			if (landingElapsed >= LANDING_TICKS) {
				dataTracker.set(LANDED, true);
			}
		}
	}

	private void playLandingSounds() {
		if (landingElapsed >= SOUND_EXPLOSION_TICK && markSound(0)) {
			playPodSound(EXPLOSION_SOUND, 1.1F, 1.0F);
		}
		if (landingElapsed >= SOUND_DRILLING_TICK && markSound(1)) {
			playPodSound(DRILLING_SOUND, 1.0F, 1.0F);
		}
		if (landingElapsed >= SOUND_MECH4_TICK && markSound(2)) {
			playPodSound(MECH4_SOUND, 1.0F, 1.0F);
		}
		if (landingElapsed >= SOUND_STEAM_TICK && markSound(3)) {
			playPodSound(STEAM_SOUND, 1.0F, 1.0F);
		}
	}

	private void playRecycleSounds() {
		if (fadeElapsed >= SOUND_RECYCLE_ROCKET1_TICK && markSound(5)) {
			playPodSound(ROCKET1_SOUND, 1.0F, 1.0F);
		}
		if (fadeElapsed >= SOUND_RECYCLE_ROCKET2_TICK && markSound(6)) {
			playPodSound(ROCKET2_SOUND, 1.0F, 1.0F);
		}
	}

	private boolean markSound(int index) {
		int bit = 1 << index;
		if ((soundMask & bit) != 0) {
			return false;
		}
		soundMask |= bit;
		return true;
	}

	private void playPodSound(SoundEvent sound, float volume, float pitch) {
		getWorld().playSound(null, getX(), getY(), getZ(),
				sound, SoundCategory.PLAYERS, volume, pitch);
	}

	/**
	 * Impact explosion matching MoltenGolemEntity landing, plus vanilla mace
	 * dust-pillar particles and radial push moving entities within 5 blocks
	 * outside the 5-block radius.
	 */
	private void performLandingExplosion() {
		Vec3d center = getPos().add(0.0D, 1.0D, 0.0D);
		if (getWorld() instanceof ServerWorld serverWorld) {
			// Vanilla mace smash dust-pillar effect on the impact block.
			serverWorld.syncWorldEvent(2013, getSteppingPos(), 750);
		}
		double radius = LANDING_DAMAGE_RADIUS;
		Box area = Box.of(center, radius * 2.0D, radius * 2.0D, radius * 2.0D);
		PlayerEntity owner = ownerPlayer();
		for (LivingEntity target : getWorld().getEntitiesByClass(LivingEntity.class, area,
				entity -> entity.isAlive() && !entity.isSpectator()
						&& !CombatTargeting.isGolem(entity)
						&& !isOwnerAllied(entity, owner))) {
			Vec3d targetCenter = target.getBoundingBox().getCenter();
			double distance = targetCenter.distanceTo(center);
			if (distance > radius) {
				continue;
			}
			double falloff = 1.0D - distance / radius;
			float damage = (float) (20.0D * falloff);
			target.setOnFireFor(LANDING_IGNITE_SECONDS);
			if (damage > 0.0F) {
				DamageSource source = owner != null
						? getDamageSources().explosion(this, owner)
						: getDamageSources().generic();
				target.damage(source, damage);
			}
			double dx = targetCenter.x - getX();
			double dz = targetCenter.z - getZ();
			double horizDist = Math.hypot(dx, dz);
			Vec3d horizontal = horizDist < 1.0E-4D
					? new Vec3d(1.0D, 0.0D, 0.0D)
					: new Vec3d(dx / horizDist, 0.0D, dz / horizDist);
			if (horizDist <= PUSH_OUT_RADIUS) {
				double travel = Math.max(0.5D, PUSH_TARGET_RADIUS - horizDist);
				double speedPerTick = travel / PUSH_TICKS;
				target.setVelocity(
						horizontal.x * speedPerTick,
						Math.max(target.getVelocity().y, 0.25D),
						horizontal.z * speedPerTick);
				target.velocityModified = true;
				landingPushes.add(new LandingPush(
						target.getUuid(), horizontal, speedPerTick,
						PUSH_TICKS - 1));
			} else {
				target.takeKnockback(1.4D * falloff, -horizontal.x, -horizontal.z);
			}
		}
	}

	/** Periodically ignites and burns hostile entities inside the landing damage zone. */
	private void applyLandingBurnZone() {
		Vec3d center = getPos().add(0.0D, 1.0D, 0.0D);
		double radius = LANDING_DAMAGE_RADIUS;
		Box area = Box.of(center, radius * 2.0D, radius * 2.0D, radius * 2.0D);
		PlayerEntity owner = ownerPlayer();
		DamageSource burnSource = getDamageSources().inFire();
		for (LivingEntity target : getWorld().getEntitiesByClass(LivingEntity.class, area,
				entity -> entity.isAlive() && !entity.isSpectator()
						&& !CombatTargeting.isGolem(entity)
						&& !isOwnerAllied(entity, owner))) {
			if (target.getBoundingBox().getCenter().distanceTo(center) > radius) {
				continue;
			}
			target.setOnFireFor(LANDING_IGNITE_SECONDS);
			target.damage(burnSource, LANDING_BURN_DAMAGE);
		}
	}

	/** Triggers a single dust-pillar burst and knocks back surrounding entities on recycle start. */
	private void performRecycleBlast() {
		if (getWorld() instanceof ServerWorld serverWorld) {
			serverWorld.syncWorldEvent(2013, getSteppingPos(), 750);
		}
		Vec3d center = getPos().add(0.0D, 1.0D, 0.0D);
		double radius = RECYCLE_KNOCKBACK_RADIUS;
		Box area = Box.of(center, radius * 2.0D, radius * 2.0D, radius * 2.0D);
		PlayerEntity owner = ownerPlayer();
		for (LivingEntity target : getWorld().getEntitiesByClass(LivingEntity.class, area,
				entity -> entity.isAlive() && !entity.isSpectator()
						&& !CombatTargeting.isGolem(entity)
						&& !isOwnerAllied(entity, owner))) {
			Vec3d targetCenter = target.getBoundingBox().getCenter();
			double distance = targetCenter.distanceTo(center);
			if (distance > radius) {
				continue;
			}
			double dx = targetCenter.x - getX();
			double dz = targetCenter.z - getZ();
			double horizDist = Math.hypot(dx, dz);
			double nx = horizDist < 1.0E-4D ? 1.0D : dx / horizDist;
			double nz = horizDist < 1.0E-4D ? 0.0D : dz / horizDist;
			double falloff = 1.0D - distance / radius;
			double strength = 0.5D + 1.3D * falloff;
			target.takeKnockback(strength, -nx, -nz);
			target.velocityModified = true;
		}
	}

	private void tickLandingPushes() {
		if (landingPushes.isEmpty() || !(getWorld() instanceof ServerWorld serverWorld)) {
			return;
		}
		Iterator<LandingPush> iterator = landingPushes.iterator();
		while (iterator.hasNext()) {
			LandingPush push = iterator.next();
			Entity entity = serverWorld.getEntity(push.targetUuid);
			if (!(entity instanceof LivingEntity living)
					|| !living.isAlive() || push.remainingTicks <= 0) {
				iterator.remove();
				continue;
			}
			double horizDist = Math.hypot(living.getX() - getX(), living.getZ() - getZ());
			if (horizDist >= PUSH_TARGET_RADIUS) {
				iterator.remove();
				continue;
			}
			Vec3d velocity = living.getVelocity();
			living.setVelocity(
					push.direction.x * push.speedPerTick,
					velocity.y,
					push.direction.z * push.speedPerTick);
			living.velocityModified = true;
			push.remainingTicks--;
		}
	}

	private PlayerEntity ownerPlayer() {
		if (ownerUuid == null || !(getWorld() instanceof ServerWorld serverWorld)) {
			return null;
		}
		return serverWorld.getServer().getPlayerManager().getPlayer(ownerUuid);
	}

	private boolean isOwnerAllied(LivingEntity entity, PlayerEntity owner) {
		if (entity == null || !entity.isAlive() || entity.isSpectator()) {
			return false;
		}
		if (ownerUuid != null && ownerUuid.equals(entity.getUuid())) {
			return true;
		}
		if (owner != null && CombatTargeting.isFriendlyTo(entity, owner)) {
			return true;
		}
		return ownerUuid != null && entity instanceof TameableEntity pet
				&& ownerUuid.equals(pet.getOwnerUuid());
	}

	@Override
	public ActionResult interact(PlayerEntity player, Hand hand) {
		if (hand != Hand.MAIN_HAND) {
			return ActionResult.PASS;
		}
		if (!isLanded() || isGunTaken()) {
			return ActionResult.PASS;
		}
		boolean offhandEmpty = player.getOffHandStack().isEmpty();
		boolean mainEmpty = player.getMainHandStack().isEmpty();
		if (!offhandEmpty && !mainEmpty) {
			return ActionResult.PASS;
		}
		if (getWorld().isClient()) {
			return ActionResult.SUCCESS;
		}
		ItemStack reward = storedGun.isEmpty()
				? new ItemStack(com.tk.gun.item.FortressCapsuleBindingData
						.itemForVariant(gunVariant()))
				: storedGun.copyWithCount(1);
		storedGun = ItemStack.EMPTY;
		// 优先直接装备至副手槽；若副手已有物品则放入空主手。
		player.setStackInHand(offhandEmpty ? Hand.OFF_HAND : Hand.MAIN_HAND, reward);
		player.getInventory().markDirty();
		if (player instanceof ServerPlayerEntity serverPlayer) {
			serverPlayer.currentScreenHandler.sendContentUpdates();
			if (offhandEmpty) {
				com.tk.gun.TkGunServer.activateOffhandHeavyGun(serverPlayer);
			}
		}
		playPodSound(RELOAD2_SOUND, 0.9F, 1.05F);
		dataTracker.set(GUN_TAKEN, true);
		fadeElapsed = 0;
		dataTracker.set(FADE_PROGRESS, 0);
		performRecycleBlast();
		TkGun.LOGGER.info("[mechaniciancombat] 玩家 {} 从破垒重炮空降仓取出了破垒重炮 -> 隐藏枪体并播放 recycle 回收动画（尾段 1 秒淡出）",
				player.getName().getString());
		return ActionResult.SUCCESS;
	}

	@Override
	public ActionResult interactAt(PlayerEntity player, Vec3d hitPos, Hand hand) {
		return interact(player, hand);
	}

	@Override
	public boolean canHit() {
		return !isRemoved() && !isGunTaken();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean isCollidable() {
		return false;
	}

	@Override
	public boolean damage(DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isInvulnerableTo(DamageSource source) {
		return true;
	}

	@Override
	protected void readCustomDataFromNbt(NbtCompound nbt) {
		if (nbt.contains("Owner")) {
			ownerUuid = NbtHelper.toUuid(nbt.get("Owner"));
		} else {
			ownerUuid = null;
		}
		setVisualYaw(nbt.getFloat("VisualYaw"));
		landingElapsed = nbt.getInt("LandingElapsed");
		soundMask = nbt.getInt("SoundMask");
		impactTriggered = nbt.getBoolean("ImpactTriggered");
		boolean landed = nbt.getBoolean("Landed") || landingElapsed >= LANDING_TICKS;
		dataTracker.set(LANDED, landed);
		boolean taken = nbt.getBoolean("GunTaken");
		dataTracker.set(GUN_TAKEN, taken);
		fadeElapsed = nbt.getInt("FadeElapsed");
		dataTracker.set(FADE_PROGRESS, Math.min(FADE_TICKS, fadeElapsed));
		if (nbt.contains("StoredGun", NbtElement.COMPOUND_TYPE)) {
			storedGun = ItemStack.fromNbtOrEmpty(
					getRegistryManager(), nbt.getCompound("StoredGun"));
		} else {
			storedGun = ItemStack.EMPTY;
		}
		int variant = storedGun.isEmpty()
				? nbt.getInt("GunVariant")
				: com.tk.gun.item.FortressCapsuleBindingData.gunVariant(storedGun);
		dataTracker.set(GUN_VARIANT, variant);
		if (getWorld() != null && !getWorld().isClient() && !isRemoved()) {
			ACTIVE_SERVER_PODS.add(this);
		}
	}

	@Override
	public void onRemoved() {
		ACTIVE_SERVER_PODS.remove(this);
		super.onRemoved();
	}

	@Override
	protected void writeCustomDataToNbt(NbtCompound nbt) {
		if (ownerUuid != null) {
			nbt.put("Owner", NbtHelper.fromUuid(ownerUuid));
		}
		nbt.putFloat("VisualYaw", visualYaw());
		nbt.putInt("LandingElapsed", landingElapsed);
		nbt.putInt("SoundMask", soundMask);
		nbt.putBoolean("ImpactTriggered", impactTriggered);
		nbt.putBoolean("Landed", isLanded());
		nbt.putBoolean("GunTaken", isGunTaken());
		nbt.putInt("FadeElapsed", fadeElapsed);
		nbt.putInt("GunVariant", gunVariant());
		if (!storedGun.isEmpty()) {
			nbt.put("StoredGun", storedGun.encode(getRegistryManager()));
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<>(this, "drop_pod", 0,
				this::animationPredicate));
	}

	private PlayState animationPredicate(AnimationState<FortressDropPodEntity> state) {
		return state.setAndContinue(isGunTaken() ? RECYCLE : LANDING);
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return animationCache;
	}
}
