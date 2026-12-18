package com.tk.gun;

import com.tk.gun.item.ArmorUpgradeData;
import com.tk.gun.item.BackpackAmmoData;
import com.tk.gun.item.BackpackLauncherRules;
import com.tk.gun.mixin.TridentEntityAccessor;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.TridentEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Manages vanilla tridents deployed by the Gunner shoulder auto-turret as
 * persistent floating drones:
 * <ul>
 *   <li>{@link Phase#ORBIT}: continuously orbits the owner while turret is active
 *       (including during depleted charge cooldown).</li>
 *   <li>{@link Phase#STRIKE}: high-speed homing dash that damages the locked target
 *       and slashes blocking hostiles along the single strike path.</li>
 *   <li>{@link Phase#LOITER}: hovers/circles near the target after impact instead of
 *       returning to the backpack, ready for the next strike window.</li>
 *   <li>{@link Phase#RETURN}: recalls smoothly to the owner and returns the exact
 *       trident stack to backpack storage (or inventory) on deactivate, unequip,
 *       disconnect, or low-durability protection ({@code <= 1} remaining).</li>
 * </ul>
 */
public final class FloatingTridentService {
	public static final String FLOATING_TRIDENT_TAG =
			"mechaniciancombat_floating_trident";

	private enum Phase {
		ORBIT,
		STRIKE,
		LOITER,
		RETURN
	}

	private static final double ORBIT_RADIUS = 3.6D;
	private static final double ORBIT_ANGULAR_SPEED = Math.toRadians(3.5D);
	private static final double ORBIT_BOB_AMPLITUDE = 0.12D;
	private static final double LOITER_RADIUS = 2.4D;
	private static final double LOITER_ANGULAR_SPEED = Math.toRadians(5.0D);
	private static final double STRIKE_BASE_SPEED = 2.5D;
	private static final double STRIKE_TURN_RADIANS = 0.34D;
	private static final long STRIKE_MAX_TICKS = 24L;
	private static final long MIN_LOITER_TICKS = 8L;
	private static final long MIN_CHAIN_LOITER_TICKS = 4L;
	private static final long LOITER_GRACE_TICKS = 30L;
	private static final double CHAIN_CLOSE_DISTANCE_SQ = 6.0D * 6.0D;
	private static final long RETURN_MAX_TICKS = 20L;
	private static final double RETURN_SNAP_DISTANCE_SQ = 1.5D * 1.5D;
	private static final float BASE_TRIDENT_DAMAGE = 8.0F;

	private static final class FloatingState {
		final UUID ownerUuid;
		ServerWorld world;
		UUID entityUuid;
		final ItemStack tridentStack;
		Phase phase = Phase.ORBIT;
		double orbitAngle;
		int targetEntityId = -1;
		long strikeStartedAt;
		long loiterUntil;
		long loiterGraceUntil;
		long returnStartedAt;
		Vec3d loiterAnchor = Vec3d.ZERO;
		Vec3d lastPos = Vec3d.ZERO;
		final Set<UUID> hitThisStrike = new HashSet<>();
		boolean struckAnyThisStrike;
		boolean reachedTarget;

		FloatingState(UUID ownerUuid, ServerWorld world, ItemStack tridentStack) {
			this.ownerUuid = ownerUuid;
			this.world = world;
			this.tridentStack = tridentStack;
		}
	}

	private static final Map<UUID, FloatingState> ACTIVE = new HashMap<>();

	private FloatingTridentService() {
	}

	public static boolean isFloatingTrident(Entity entity) {
		return entity != null
				&& entity.getCommandTags().contains(FLOATING_TRIDENT_TAG);
	}

	public static boolean hasActive(ServerPlayerEntity player) {
		if (player == null) {
			return false;
		}
		FloatingState state = ACTIVE.get(player.getUuid());
		return state != null && state.phase != Phase.RETURN;
	}

	public static boolean isDeployedOrReturning(ServerPlayerEntity player) {
		return player != null && ACTIVE.containsKey(player.getUuid());
	}

	/**
	 * Returns true if the trident has more than 1 durability remaining
	 * (or is unbreakable/non-damageable).
	 */
	public static boolean hasSafeDurability(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return false;
		}
		if (!stack.isDamageable()) {
			return true;
		}
		return stack.getMaxDamage() - stack.getDamage() > 1;
	}

	/**
	 * Ensures a vanilla trident from the shoulder ammo slot is deployed into
	 * floating orbit while the auto-turret is active.
	 */
	public static boolean ensureDeployed(ServerPlayerEntity player, Vec3d spawnPos) {
		if (player == null || !player.isAlive()) {
			return false;
		}
		FloatingState existing = ACTIVE.get(player.getUuid());
		if (existing != null) {
			if (existing.phase == Phase.RETURN) {
				if (!hasSafeDurability(existing.tridentStack)) {
					return false;
				}
				existing.phase = Phase.ORBIT;
				existing.targetEntityId = -1;
			}
			return true;
		}
		ItemStack stored = BackpackAmmoData.stored(player);
		if (!BackpackLauncherRules.isTridentLike(stored)) {
			return false;
		}
		if (!hasSafeDurability(stored)) {
			return false;
		}
		ItemStack borrowed = stored.copyWithCount(1);
		if (!BackpackAmmoData.consumeOne(player)) {
			return false;
		}
		ServerWorld world = player.getServerWorld();
		FloatingState state = new FloatingState(player.getUuid(), world, borrowed);
		state.orbitAngle = Math.toRadians(player.getBodyYaw()) + Math.PI * 0.5D;
		Vec3d initialPos = spawnPos != null ? spawnPos : orbitPosition(player, state.orbitAngle);
		if (!spawnTridentEntity(player, state, initialPos)) {
			// Failed to spawn: immediately return borrowed item so nothing is lost.
			returnStackToPlayer(player, borrowed);
			return false;
		}
		ACTIVE.put(player.getUuid(), state);
		world.playSound(null, initialPos.x, initialPos.y, initialPos.z,
				SoundEvents.ITEM_TRIDENT_THROW.value(),
				SoundCategory.PLAYERS, 0.85F, 1.15F);
		return true;
	}

	/**
	 * Attempts to launch a strike at {@code target} from {@code ORBIT} or ready
	 * {@code LOITER}. Returns true only when a new strike is actually started.
	 */
	public static boolean tryStartStrike(ServerPlayerEntity player,
			LivingEntity target, long now) {
		if (player == null || target == null || !target.isAlive()) {
			return false;
		}
		FloatingState state = ACTIVE.get(player.getUuid());
		if (state == null || state.phase == Phase.RETURN
				|| state.phase == Phase.STRIKE) {
			return false;
		}
		if (state.phase == Phase.LOITER && now < state.loiterUntil) {
			return false;
		}
		if (!hasSafeDurability(state.tridentStack)) {
			beginReturn(player, true);
			return false;
		}
		TridentEntity entity = resolveOrRespawnEntity(player, state);
		if (entity == null) {
			return false;
		}
		Vec3d from = entity.getPos();
		Vec3d aim = target.getBoundingBox().getCenter().subtract(from);
		if (aim.lengthSquared() < 1.0E-6D) {
			aim = player.getRotationVector();
		} else {
			aim = aim.normalize();
		}
		double speed = STRIKE_BASE_SPEED * loyaltySpeedScale(state.world, state.tridentStack);
		state.phase = Phase.STRIKE;
		state.targetEntityId = target.getId();
		state.strikeStartedAt = now;
		state.lastPos = from;
		state.hitThisStrike.clear();
		state.struckAnyThisStrike = false;
		state.reachedTarget = false;
		entity.setSilent(false);
		double horiz = aim.horizontalLength();
		float strikeYaw = (float) (MathHelper.atan2(aim.x, aim.z) * (180.0D / Math.PI));
		float strikePitch = (float) (MathHelper.atan2(aim.y, horiz) * (180.0D / Math.PI));
		entity.setYaw(strikeYaw);
		entity.setPitch(strikePitch);
		entity.prevYaw = strikeYaw;
		entity.prevPitch = strikePitch;
		entity.setVelocity(aim.multiply(speed));
		entity.velocityModified = true;
		state.world.playSound(null, from.x, from.y, from.z,
				SoundEvents.ITEM_TRIDENT_THROW.value(),
				SoundCategory.PLAYERS, 0.9F, 1.25F);
		return true;
	}

	/**
	 * Shifts a loitering trident's orbit anchor directly onto the radar's newly
	 * acquired target so killing low-HP mobs in a group chains seamlessly without
	 * flying back to the player between strikes.
	 */
	public static void syncActiveTarget(ServerPlayerEntity player,
			LivingEntity target, long now) {
		if (player == null || target == null || !target.isAlive()
				|| !isWithinLoiterRange(player, target)) {
			return;
		}
		FloatingState state = ACTIVE.get(player.getUuid());
		if (state == null || state.phase != Phase.LOITER) {
			return;
		}
		Entity currentEntity = state.targetEntityId >= 0
				? state.world.getEntityById(state.targetEntityId) : null;
		boolean currentAlive = currentEntity instanceof LivingEntity living
				&& living.isAlive() && !living.isSpectator()
				&& CombatTargeting.isTargetable(living);
		if (!currentAlive || state.targetEntityId != target.getId()) {
			state.targetEntityId = target.getId();
			Vec3d newCenter = target.getBoundingBox().getCenter();
			state.loiterAnchor = newCenter;
			state.loiterGraceUntil = now + LOITER_GRACE_TICKS;
			if (state.lastPos != null
					&& state.lastPos.squaredDistanceTo(newCenter) <= CHAIN_CLOSE_DISTANCE_SQ) {
				state.loiterUntil = Math.min(state.loiterUntil, now + MIN_CHAIN_LOITER_TICKS);
			}
		}
	}

	/**
	 * Pulls the trident back to player orbit during depleted cooldown (Option A).
	 */
	public static void enterCooldownOrbit(ServerPlayerEntity player) {
		if (player == null) {
			return;
		}
		FloatingState state = ACTIVE.get(player.getUuid());
		if (state == null) {
			return;
		}
		if (state.phase == Phase.LOITER) {
			state.phase = Phase.ORBIT;
			state.targetEntityId = -1;
		}
	}

	/** Begins smooth flight back to the owner and returns the trident to storage. */
	public static void beginReturn(ServerPlayerEntity player) {
		beginReturn(player, false);
	}

	private static void beginReturn(ServerPlayerEntity player, boolean lowDurabilityNotice) {
		if (player == null) {
			return;
		}
		FloatingState state = ACTIVE.get(player.getUuid());
		if (state == null || state.phase == Phase.RETURN) {
			return;
		}
		state.phase = Phase.RETURN;
		state.targetEntityId = -1;
		state.returnStartedAt = player.getServerWorld().getTime();
		if (state.world != null && state.entityUuid != null) {
			Entity found = state.world.getEntity(state.entityUuid);
			if (found instanceof TridentEntity trident && trident.isAlive()) {
				trident.setSilent(false);
				state.lastPos = trident.getPos();
			}
		}
		if (lowDurabilityNotice) {
			player.sendMessage(
					Text.literal("§e[肩炮] 三叉戟耐久不足，已自动收回保护"),
					true);
		}
	}

	/** Immediately discards entity and restores the trident stack to the player. */
	public static void forceReturnNow(ServerPlayerEntity player) {
		if (player == null) {
			return;
		}
		FloatingState state = ACTIVE.remove(player.getUuid());
		if (state == null) {
			return;
		}
		discardEntity(state);
		returnStackToPlayer(player, state.tridentStack);
	}

	/** Server-stop safeguard: returns every deployed trident before shutdown. */
	public static void forceReturnAll(MinecraftServer server) {
		if (ACTIVE.isEmpty()) {
			return;
		}
		for (FloatingState state : ACTIVE.values()) {
			discardEntity(state);
			if (server != null) {
				ServerPlayerEntity owner = server.getPlayerManager()
						.getPlayer(state.ownerUuid);
				if (owner != null) {
					returnStackToPlayer(owner, state.tridentStack);
				}
			}
		}
		ACTIVE.clear();
	}

	/** Advances all floating tridents each server tick. */
	public static void tick(MinecraftServer server) {
		if (server == null || ACTIVE.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, FloatingState>> it = ACTIVE.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, FloatingState> entry = it.next();
			FloatingState state = entry.getValue();
			ServerPlayerEntity player = server.getPlayerManager()
					.getPlayer(state.ownerUuid);
			if (player == null || player.isRemoved()) {
				discardEntity(state);
				it.remove();
				continue;
			}
			if (!player.isAlive()) {
				discardEntity(state);
				it.remove();
				returnStackToPlayer(player, state.tridentStack);
				continue;
			}
			ServerWorld playerWorld = player.getServerWorld();
			long now = playerWorld.getTime();

			// Handle cross-dimension travel cleanly.
			if (state.world != playerWorld) {
				discardEntity(state);
				state.world = playerWorld;
				state.entityUuid = null;
				if (state.phase == Phase.RETURN) {
					it.remove();
					returnStackToPlayer(player, state.tridentStack);
					continue;
				}
				state.phase = Phase.ORBIT;
				state.targetEntityId = -1;
				if (!spawnTridentEntity(player, state, orbitPosition(player, state.orbitAngle))) {
					it.remove();
					returnStackToPlayer(player, state.tridentStack);
					continue;
				}
			}

			TridentEntity trident = resolveOrRespawnEntity(player, state);
			if (trident == null) {
				it.remove();
				returnStackToPlayer(player, state.tridentStack);
				continue;
			}

			// Keep vanilla trident pickup/collision disabled every tick.
			trident.setNoClip(true);
			trident.setNoGravity(true);
			trident.pickupType = PersistentProjectileEntity.PickupPermission.DISALLOWED;
			((TridentEntityAccessor) (Object) trident).mechaniciancombat$setDealtDamage(false);
			boolean verticalIdle = state.phase == Phase.ORBIT;
			if (trident.isSilent() != verticalIdle) {
				trident.setSilent(verticalIdle);
			}

			switch (state.phase) {
				case ORBIT -> tickOrbit(player, state, trident);
				case STRIKE -> tickStrike(player, state, trident, now);
				case LOITER -> tickLoiter(player, state, trident, now);
				case RETURN -> {
					if (tickReturn(player, state, trident, now)) {
						discardEntity(state);
						it.remove();
						returnStackToPlayer(player, state.tridentStack);
					}
				}
			}
		}
	}

	private static void tickOrbit(ServerPlayerEntity player,
			FloatingState state, TridentEntity trident) {
		double scale = loyaltySpeedScale(state.world, state.tridentStack);
		state.orbitAngle = (state.orbitAngle + ORBIT_ANGULAR_SPEED * scale)
				% (Math.PI * 2.0D);
		Vec3d desired = orbitPosition(player, state.orbitAngle);
		Vec3d current = trident.getPos();
		if (current.squaredDistanceTo(desired) > 24.0D * 24.0D) {
			trident.refreshPositionAndAngles(desired.x, desired.y, desired.z,
					trident.getYaw(), trident.getPitch());
			trident.setVelocity(Vec3d.ZERO);
			trident.velocityModified = true;
			state.lastPos = desired;
			return;
		}
		Vec3d move = desired.subtract(current).multiply(0.55D);
		double len = move.length();
		if (len > 2.2D) {
			move = move.multiply(2.2D / len);
		}
		trident.setVelocity(move);
		trident.velocityModified = true;
		state.lastPos = current;
	}

	private static void tickStrike(ServerPlayerEntity player,
			FloatingState state, TridentEntity trident, long now) {
		Vec3d from = state.lastPos;
		Vec3d to = trident.getPos();
		if (from.squaredDistanceTo(to) < 1.0E-6D) {
			from = to.subtract(trident.getVelocity());
		}

		// Sweep path and damage blocking hostiles + locked target (once each per strike).
		Box search = new Box(from, to).expand(0.85D);
		for (LivingEntity candidate : state.world.getEntitiesByClass(
				LivingEntity.class, search,
				e -> e != player && e.isAlive() && !e.isSpectator()
						&& e.canHit() && e.isAttackable()
						&& CombatTargeting.isTargetable(e)
						&& !CombatTargeting.isFriendlyTo(e, player)
						&& !state.hitThisStrike.contains(e.getUuid()))) {
			Box expanded = candidate.getBoundingBox().expand(0.35D);
			boolean hit = expanded.contains(from)
					|| expanded.contains(to)
					|| expanded.raycast(from, to).isPresent();
			if (!hit) {
				continue;
			}
			state.hitThisStrike.add(candidate.getUuid());
			if (applyStrikeDamage(state.world, player, trident, state, candidate)) {
				state.struckAnyThisStrike = true;
			}
			if (candidate.getId() == state.targetEntityId) {
				state.reachedTarget = true;
			}
		}

		Entity targetEntity = state.targetEntityId >= 0
				? state.world.getEntityById(state.targetEntityId) : null;
		LivingEntity target = targetEntity instanceof LivingEntity living
				&& living.isAlive() && !living.isSpectator()
				&& CombatTargeting.isTargetable(living) ? living : null;

		boolean timedOut = now - state.strikeStartedAt >= STRIKE_MAX_TICKS;
		if (state.reachedTarget || timedOut || target == null) {
			finishStrike(player, state, target, trident, now);
			state.lastPos = to;
			return;
		}

		// Homing steer toward target center.
		double scale = loyaltySpeedScale(state.world, state.tridentStack);
		double speed = STRIKE_BASE_SPEED * scale;
		Vec3d vel = trident.getVelocity();
		Vec3d currentDir = vel.lengthSquared() > 1.0E-6D
				? vel.normalize()
				: target.getBoundingBox().getCenter().subtract(to).normalize();
		Vec3d desiredDir = target.getBoundingBox().getCenter().subtract(to);
		if (desiredDir.lengthSquared() > 1.0E-6D) {
			desiredDir = desiredDir.normalize();
			Vec3d steered = rotateTowards(currentDir, desiredDir,
					STRIKE_TURN_RADIANS * scale);
			trident.setVelocity(steered.multiply(speed));
			trident.velocityModified = true;
		}
		state.lastPos = to;
	}

	private static void finishStrike(ServerPlayerEntity player,
			FloatingState state, LivingEntity target, TridentEntity trident, long now) {
		if (state.struckAnyThisStrike && !player.isInCreativeMode()) {
			consumeOneDurabilitySafely(state.world, state.tridentStack);
			if (!hasSafeDurability(state.tridentStack)) {
				beginReturn(player, true);
				return;
			}
		}
		// Dampen post-impact velocity so killing a mob does not overshoot far away.
		trident.setVelocity(trident.getVelocity().multiply(0.35D));
		trident.velocityModified = true;
		boolean targetAlive = target != null && target.isAlive()
				&& isWithinLoiterRange(player, target);
		Vec3d anchor = targetAlive
				? target.getBoundingBox().getCenter()
				: (target != null ? target.getBoundingBox().getCenter() : trident.getPos());
		if (isPositionWithinLoiterRange(player, anchor)) {
			state.phase = Phase.LOITER;
			state.loiterAnchor = anchor;
			state.loiterGraceUntil = now + LOITER_GRACE_TICKS;
			if (!targetAlive) {
				state.targetEntityId = -1;
			}
			long interval = ArmorUpgradeData.gunnerFireIntervalTicks(player);
			state.loiterUntil = now + Math.max(MIN_LOITER_TICKS, interval - 2L);
			Vec3d rel = trident.getPos().subtract(anchor);
			if (rel.horizontalLengthSquared() > 1.0E-4D) {
				state.orbitAngle = Math.atan2(rel.z, rel.x);
			}
		} else {
			state.phase = Phase.ORBIT;
			state.targetEntityId = -1;
		}
	}

	private static void tickLoiter(ServerPlayerEntity player,
			FloatingState state, TridentEntity trident, long now) {
		Entity targetEntity = state.targetEntityId >= 0
				? state.world.getEntityById(state.targetEntityId) : null;
		LivingEntity target = targetEntity instanceof LivingEntity living
				&& living.isAlive() && !living.isSpectator()
				&& CombatTargeting.isTargetable(living) ? living : null;
		if (target != null && isWithinLoiterRange(player, target)) {
			state.loiterAnchor = target.getBoundingBox().getCenter();
			state.loiterGraceUntil = now + LOITER_GRACE_TICKS;
		} else {
			state.targetEntityId = -1;
			if (now >= state.loiterGraceUntil
					|| !isPositionWithinLoiterRange(player, state.loiterAnchor)) {
				state.phase = Phase.ORBIT;
				tickOrbit(player, state, trident);
				return;
			}
		}
		double scale = loyaltySpeedScale(state.world, state.tridentStack);
		state.orbitAngle = (state.orbitAngle + LOITER_ANGULAR_SPEED * scale)
				% (Math.PI * 2.0D);
		Vec3d center = state.loiterAnchor.add(0.0D, 0.35D, 0.0D);
		double bob = Math.sin(state.orbitAngle * 2.0D) * 0.14D;
		Vec3d desired = new Vec3d(
				center.x + Math.cos(state.orbitAngle) * LOITER_RADIUS,
				center.y + bob,
				center.z + Math.sin(state.orbitAngle) * LOITER_RADIUS);
		Vec3d current = trident.getPos();
		Vec3d move = desired.subtract(current).multiply(0.38D);
		double len = move.length();
		if (len > 1.6D) {
			move = move.multiply(1.6D / len);
		}
		trident.setVelocity(move);
		trident.velocityModified = true;
		state.lastPos = current;
	}

	private static boolean tickReturn(ServerPlayerEntity player,
			FloatingState state, TridentEntity trident, long now) {
		Vec3d goal = player.getEyePos().subtract(0.0D, 0.2D, 0.0D);
		Vec3d current = trident.getPos();
		double distSq = current.squaredDistanceTo(goal);
		if (distSq <= RETURN_SNAP_DISTANCE_SQ
				|| passedThroughGoal(state.lastPos, current, goal, RETURN_SNAP_DISTANCE_SQ)
				|| now - state.returnStartedAt >= RETURN_MAX_TICKS) {
			state.world.playSound(null, goal.x, goal.y, goal.z,
					SoundEvents.ITEM_TRIDENT_RETURN,
					SoundCategory.PLAYERS, 0.75F, 1.1F);
			return true;
		}
		double dist = Math.sqrt(distSq);
		double maxSpeed = 2.4D * loyaltySpeedScale(state.world, state.tridentStack);
		// Cap single-tick step to remaining distance so the trident never overshoots
		// and oscillates back and forth across the player.
		double step = Math.min(maxSpeed, dist);
		Vec3d dir = goal.subtract(current).multiply(1.0D / dist);
		trident.setVelocity(dir.multiply(step));
		trident.velocityModified = true;
		state.lastPos = current;
		return false;
	}

	private static boolean passedThroughGoal(Vec3d from, Vec3d to, Vec3d goal,
			double thresholdSq) {
		if (from == null || to == null) {
			return false;
		}
		Vec3d seg = to.subtract(from);
		double lenSq = seg.lengthSquared();
		if (lenSq < 1.0E-8D) {
			return false;
		}
		double t = MathHelper.clamp(goal.subtract(from).dotProduct(seg) / lenSq, 0.0D, 1.0D);
		Vec3d closest = from.add(seg.multiply(t));
		return closest.squaredDistanceTo(goal) <= thresholdSq;
	}

	private static boolean applyStrikeDamage(ServerWorld world,
			ServerPlayerEntity player, TridentEntity trident,
			FloatingState state, LivingEntity target) {
		DamageSource source = world.getDamageSources().trident(trident, player);
		float damage = EnchantmentHelper.getDamage(
				world, state.tridentStack, target, source, BASE_TRIDENT_DAMAGE);
		boolean damaged = target.damage(source, damage);
		if (!damaged) {
			return false;
		}
		Vec3d impact = target.getBoundingBox().getCenter();
		world.playSound(null, impact.x, impact.y, impact.z,
				SoundEvents.ITEM_TRIDENT_HIT, SoundCategory.PLAYERS, 1.0F, 1.0F);
		world.spawnParticles(ParticleTypes.CRIT,
				impact.x, impact.y, impact.z, 8, 0.25D, 0.25D, 0.25D, 0.12D);
		TkGunServer.sendHitConfirmation(player, true,
				SoundEvents.ITEM_TRIDENT_HIT.getId(), 1.0F, 1.0F);
		applyChannelingIfEligible(world, state.tridentStack, target);
		return true;
	}

	private static void applyChannelingIfEligible(ServerWorld world,
			ItemStack stack, LivingEntity target) {
		if (!world.isThundering()) {
			return;
		}
		if (enchantLevel(world, stack, Enchantments.CHANNELING) <= 0) {
			return;
		}
		BlockPos pos = target.getBlockPos();
		if (!world.isSkyVisibleAllowingSea(pos)) {
			return;
		}
		LightningEntity lightning = EntityType.LIGHTNING_BOLT.create(world);
		if (lightning != null) {
			lightning.refreshPositionAndAngles(
					pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D, 0.0F, 0.0F);
			world.spawnEntity(lightning);
		}
		world.playSound(null, pos, SoundEvents.ITEM_TRIDENT_THUNDER.value(),
				SoundCategory.PLAYERS, 5.0F, 1.0F);
	}

	private static void consumeOneDurabilitySafely(ServerWorld world, ItemStack stack) {
		if (!stack.isDamageable()) {
			return;
		}
		int unbreaking = enchantLevel(world, stack, Enchantments.UNBREAKING);
		if (unbreaking > 0 && world.random.nextInt(unbreaking + 1) > 0) {
			return;
		}
		int maxSafeDamage = Math.max(0, stack.getMaxDamage() - 1);
		if (stack.getDamage() < maxSafeDamage) {
			stack.setDamage(stack.getDamage() + 1);
		}
	}

	private static double loyaltySpeedScale(ServerWorld world, ItemStack stack) {
		int loyalty = enchantLevel(world, stack, Enchantments.LOYALTY);
		return 1.0D + Math.max(0, loyalty) * 0.15D;
	}

	private static int enchantLevel(ServerWorld world, ItemStack stack,
			RegistryKey<Enchantment> key) {
		RegistryEntry<Enchantment> entry = world.getRegistryManager()
				.get(RegistryKeys.ENCHANTMENT).getEntry(key).orElse(null);
		return entry == null ? 0 : EnchantmentHelper.getLevel(entry, stack);
	}

	private static boolean isWithinLoiterRange(ServerPlayerEntity player,
			LivingEntity target) {
		double range = Math.max(ArmorUpgradeData.gunnerRadarRange(player), 48.0D);
		return player.squaredDistanceTo(target) <= range * range;
	}

	private static boolean isPositionWithinLoiterRange(ServerPlayerEntity player,
			Vec3d pos) {
		if (pos == null) {
			return false;
		}
		double range = Math.max(ArmorUpgradeData.gunnerRadarRange(player), 48.0D);
		return player.squaredDistanceTo(pos) <= range * range;
	}

	private static Vec3d orbitPosition(ServerPlayerEntity player, double angle) {
		double centerY = player.getY() + player.getStandingEyeHeight() - 0.15D;
		double bob = Math.sin(angle * 2.0D) * ORBIT_BOB_AMPLITUDE;
		return new Vec3d(
				player.getX() + Math.cos(angle) * ORBIT_RADIUS,
				centerY + bob,
				player.getZ() + Math.sin(angle) * ORBIT_RADIUS);
	}

	private static boolean spawnTridentEntity(ServerPlayerEntity player,
			FloatingState state, Vec3d pos) {
		TridentEntity trident = new TridentEntity(
				state.world, player, state.tridentStack.copyWithCount(1));
		trident.refreshPositionAndAngles(pos.x, pos.y, pos.z,
				player.getYaw(), 90.0F);
		trident.prevPitch = 90.0F;
		trident.setSilent(true);
		trident.setNoClip(true);
		trident.setNoGravity(true);
		trident.pickupType = PersistentProjectileEntity.PickupPermission.DISALLOWED;
		trident.getDataTracker().set(
				TridentEntityAccessor.mechaniciancombat$getLoyaltyData(), (byte) 0);
		trident.getDataTracker().set(
				TridentEntityAccessor.mechaniciancombat$getEnchantedData(),
				state.tridentStack.hasGlint());
		((TridentEntityAccessor) (Object) trident).mechaniciancombat$setDealtDamage(false);
		trident.addCommandTag(CombatTargeting.BACKPACK_PROJECTILE_TAG);
		trident.addCommandTag(FLOATING_TRIDENT_TAG);
		if (!state.world.spawnEntity(trident)) {
			return false;
		}
		state.entityUuid = trident.getUuid();
		state.lastPos = pos;
		return true;
	}

	private static TridentEntity resolveOrRespawnEntity(ServerPlayerEntity player,
			FloatingState state) {
		if (state.entityUuid != null) {
			Entity found = state.world.getEntity(state.entityUuid);
			if (found instanceof TridentEntity trident && trident.isAlive()) {
				return trident;
			}
		}
		if (state.phase == Phase.RETURN) {
			return null;
		}
		Vec3d respawnPos = orbitPosition(player, state.orbitAngle);
		if (!spawnTridentEntity(player, state, respawnPos)) {
			return null;
		}
		Entity found = state.world.getEntity(state.entityUuid);
		return found instanceof TridentEntity trident ? trident : null;
	}

	private static void discardEntity(FloatingState state) {
		if (state.world == null || state.entityUuid == null) {
			return;
		}
		Entity found = state.world.getEntity(state.entityUuid);
		if (found != null && !found.isRemoved()) {
			found.discard();
		}
		state.entityUuid = null;
	}

	private static void returnStackToPlayer(ServerPlayerEntity player, ItemStack stack) {
		if (player == null || stack == null || stack.isEmpty()) {
			return;
		}
		ItemStack copy = stack.copy();
		if (BackpackAmmoData.storeIncoming(player, copy) && copy.isEmpty()) {
			return;
		}
		if (!copy.isEmpty()) {
			player.getInventory().offerOrDrop(copy);
		}
	}

	private static Vec3d rotateTowards(Vec3d current, Vec3d target, double maxRadians) {
		double dot = MathHelper.clamp(current.dotProduct(target), -1.0D, 1.0D);
		double angle = Math.acos(dot);
		if (angle <= maxRadians || angle < 1.0E-5D) {
			return target.normalize();
		}
		double sin = Math.sin(angle);
		if (Math.abs(sin) < 1.0E-6D) {
			return target.normalize();
		}
		double t = maxRadians / angle;
		double a = Math.sin((1.0D - t) * angle) / sin;
		double b = Math.sin(t * angle) / sin;
		return current.multiply(a).add(target.normalize().multiply(b)).normalize();
	}
}
