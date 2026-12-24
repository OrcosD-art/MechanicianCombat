package com.tk.gun;

import com.tk.gun.item.ArmorPartItem;
import com.tk.gun.item.ArmorUpgradeData;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;

/** Runtime effects supplied by modules installed in the Mechanician chestplate. */
public final class ArmorAbilities {
	public static final int SHIELD_COOLDOWN_TICKS = 40;
	public static final int SHIELD_DEPLETED_COOLDOWN_TICKS = 600;
	public static final int SHIELD_RECHARGE_WINDOW_TICKS = 200;
	public static final int SHIELD_RECHARGE_INTERVAL_TICKS = 100;
	public static final int SHIELD_RECHARGE_KILLS = 3;
	public static final int TOTEM_COOLDOWN_TICKS = 1200;
	private static final int BOOT_RETRO_MAX_TICKS = 40;
	private static final double BOOT_RETRO_BASE_HEIGHT = 3.0D;
	private static final double BOOT_RETRO_MAX_HEIGHT = 8.0D;
	private static final double BOOT_RETRO_TARGET_VY = -0.22D;
	private static final double BOOT_RETRO_DAMP_ALPHA = 0.38D;
	private static final float BOOT_RETRO_MIN_FALL_DISTANCE = 3.5F;
	private static final int BOOT_LAND_FALL_IMMUNITY_TICKS = 4;
	private static final java.util.Map<java.util.UUID, Long> BOOT_RETRO_UNTIL =
			new java.util.HashMap<>();
	private static final java.util.Map<java.util.UUID, Long> BOOT_FALL_IMMUNE_UNTIL =
			new java.util.HashMap<>();

	private ArmorAbilities() {
	}

	/** True when the player wears Mechanician Boots with the F1 thruster module installed. */
	public static boolean hasBootThruster(PlayerEntity player) {
		if (player == null) {
			return false;
		}
		return ArmorUpgradeData.hasSuitPart(
				player, ArmorPartItem.Kind.F1);
	}

	public static boolean isBootSlowFallActive(ServerPlayerEntity player) {
		if (player == null || !hasBootThruster(player)) {
			return false;
		}
		Long until = BOOT_RETRO_UNTIL.get(player.getUuid());
		return until != null && player.getWorld().getTime() < until;
	}

	public static void register() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(
				ArmorAbilities::allowDamage);
		ServerLivingEntityEvents.ALLOW_DEATH.register(
				ArmorAbilities::allowDeath);
		ServerLivingEntityEvents.AFTER_DEATH.register(
				ArmorAbilities::recoverShieldCharge);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			boolean send = server.getTicks() % 10 == 0;
			for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
				boolean changed = tickShieldRecovery(player);
				changed |= tickBootThrusterSafety(player);
				if (send || changed) {
					sendSnapshot(player);
				}
			}
		});
	}

	/**
	 * Physics-based F1 boot thruster retro-burn landing cushion:
	 * <ol>
	 *   <li>Trigger height scales adaptively with downward speed (3..8 blocks)
	 *       so even terminal-velocity falls get a clean 0.4-0.6 s retro-burn.</li>
	 *   <li>Smoothly damps vertical velocity toward -0.22 blocks/tick with zero
	 *       fall damage and no vanilla Slow Falling potion icon/floatiness.</li>
	 *   <li>Extinguishes immediately on touchdown with a radial airwave ring.</li>
	 * </ol>
	 */
	private static boolean tickBootThrusterSafety(ServerPlayerEntity player) {
		long now = player.getWorld().getTime();
		java.util.UUID id = player.getUuid();
		Long immuneUntil = BOOT_FALL_IMMUNE_UNTIL.get(id);
		if (immuneUntil != null && now > immuneUntil) {
			BOOT_FALL_IMMUNE_UNTIL.remove(id);
		}
		Long activeUntil = BOOT_RETRO_UNTIL.get(id);
		boolean installed = hasBootThruster(player);
		if (activeUntil != null) {
			boolean landed = player.isOnGround() || player.isTouchingWater();
			if (!installed || !player.isAlive() || landed || now >= activeUntil) {
				BOOT_RETRO_UNTIL.remove(id);
				if (installed && landed) {
					player.fallDistance = 0.0F;
					BOOT_FALL_IMMUNE_UNTIL.put(id, now + BOOT_LAND_FALL_IMMUNITY_TICKS);
					if (player.isOnGround()) {
						spawnBootLandingAirwave(player);
					}
				}
				return true;
			}
			// Active retro-burn: smoothly brake toward safe touchdown speed,
			// keep fallDistance zeroed, and emit downwash flames every 2 ticks.
			player.fallDistance = 0.0F;
			net.minecraft.util.math.Vec3d vel = player.getVelocity();
			if (vel.y < BOOT_RETRO_TARGET_VY) {
				double dampedY = net.minecraft.util.math.MathHelper.lerp(
						BOOT_RETRO_DAMP_ALPHA, vel.y, BOOT_RETRO_TARGET_VY);
				player.setVelocity(vel.x, dampedY, vel.z);
				player.velocityModified = true;
			}
			return false;
		}
		if (!installed || !player.isAlive() || player.isSpectator()
				|| player.isOnGround() || player.isTouchingWater()
				|| player.isInLava() || player.isClimbing()
				|| player.isFallFlying() || player.getAbilities().flying
				|| player.hasVehicle()
				|| TkGunServer.isJumpBackpackActive(player)) {
			return false;
		}
		net.minecraft.util.math.Vec3d vel = player.getVelocity();
		if (vel.y >= -0.15D || player.fallDistance <= BOOT_RETRO_MIN_FALL_DISTANCE) {
			return false;
		}
		// Adaptive lead height: 3.0 blocks for gentle falls, up to 8.0 blocks at terminal speed.
		double speedExtra = Math.max(0.0D, (-vel.y) - 0.8D) * 2.5D;
		double triggerHeight = net.minecraft.util.math.MathHelper.clamp(
				BOOT_RETRO_BASE_HEIGHT + speedExtra,
				BOOT_RETRO_BASE_HEIGHT, BOOT_RETRO_MAX_HEIGHT);
		net.minecraft.util.math.Vec3d start = player.getPos();
		net.minecraft.util.math.Vec3d end = start.subtract(0.0D, triggerHeight, 0.0D);
		net.minecraft.util.hit.BlockHitResult hit = player.getServerWorld().raycast(
				new net.minecraft.world.RaycastContext(
						start, end,
						net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
						net.minecraft.world.RaycastContext.FluidHandling.NONE,
						player));
		if (hit.getType() != net.minecraft.util.hit.HitResult.Type.BLOCK) {
			return false;
		}
		BOOT_RETRO_UNTIL.put(id, now + BOOT_RETRO_MAX_TICKS);
		BOOT_FALL_IMMUNE_UNTIL.put(id, now + BOOT_RETRO_MAX_TICKS);
		player.fallDistance = 0.0F;
		double initialY = Math.max(vel.y * 0.45D, -0.55D);
		if (initialY > vel.y) {
			player.setVelocity(vel.x, initialY, vel.z);
			player.velocityModified = true;
		}
		ServerWorld world = player.getServerWorld();
		world.playSound(null, player.getX(), player.getY(), player.getZ(),
				net.minecraft.sound.SoundEvent.of(TkGun.SND_VENT),
				SoundCategory.PLAYERS, 0.75F, 1.25F);
		return true;
	}

	private static void spawnBootLandingAirwave(ServerPlayerEntity player) {
		ServerWorld world = player.getServerWorld();
		double cx = player.getX();
		double cy = player.getY() + 0.08D;
		double cz = player.getZ();
		int points = 12;
		for (int i = 0; i < points; i++) {
			double angle = (Math.PI * 2.0D * i) / points;
			double dx = Math.cos(angle);
			double dz = Math.sin(angle);
			world.spawnParticles(ParticleTypes.CLOUD,
					cx + dx * 0.35D, cy, cz + dz * 0.35D,
					0, dx * 0.16D, 0.02D, dz * 0.16D, 1.0D);
		}
		world.playSound(null, cx, cy, cz,
				net.minecraft.sound.SoundEvent.of(TkGun.SND_VENT),
				SoundCategory.PLAYERS, 0.45F, 0.85F);
	}

	private static boolean allowDamage(
			net.minecraft.entity.LivingEntity entity,
			net.minecraft.entity.damage.DamageSource source,
			float amount) {
		if (amount <= 0.0F || !(entity instanceof ServerPlayerEntity player)) {
			return true;
		}
		if (source.isIn(DamageTypeTags.IS_FALL) && hasBootThruster(player)) {
			long now = player.getWorld().getTime();
			Long immuneUntil = BOOT_FALL_IMMUNE_UNTIL.get(player.getUuid());
			if (isBootSlowFallActive(player)
					|| (immuneUntil != null && now <= immuneUntil)) {
				player.fallDistance = 0.0F;
				return false;
			}
		}
		if (source.isIn(DamageTypeTags.BYPASSES_SHIELD)) {
			return true;
		}
		ItemStack chest = ArmorUpgradeData.equippedChestplate(player);
		if (!ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C2)) {
			return true;
		}
		long now = player.getWorld().getTime();
		int maxCharges = ArmorUpgradeData.maxShieldCharges(player);
		int currentCharges = ArmorUpgradeData.shieldCharges(chest, maxCharges);
		if (ArmorUpgradeData.shieldCooldownUntil(chest) > now
				|| currentCharges <= 0) {
			return true;
		}

		boolean chargedShield = ArmorUpgradeData.hasWardenSkill(
				player, ArmorUpgradeData.WardenSkill.CHARGED_SHIELD);
		int nextCharges = currentCharges - 1;
		ArmorUpgradeData.setShieldCharges(chest, nextCharges);
		if (nextCharges == 0) {
			ArmorUpgradeData.setShieldRechargeKills(chest, 0);
			ArmorUpgradeData.setShieldRechargeAt(chest, 0L);
			ArmorUpgradeData.setShieldRechargeWindowUntil(chest,
					chargedShield ? now + SHIELD_RECHARGE_WINDOW_TICKS : 0L);
			ArmorUpgradeData.setShieldCooldownUntil(
					chest, now + SHIELD_DEPLETED_COOLDOWN_TICKS);
		} else {
			ArmorUpgradeData.setShieldCooldownUntil(
					chest, now + SHIELD_COOLDOWN_TICKS);
			ArmorUpgradeData.setShieldRechargeAt(
					chest, now + SHIELD_RECHARGE_INTERVAL_TICKS);
		}
		player.getItemCooldownManager().set(
				TkGunServer.PAULDRON_LEFT, SHIELD_COOLDOWN_TICKS);
		ServerWorld world = player.getServerWorld();
		world.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.ITEM_SHIELD_BLOCK, SoundCategory.PLAYERS,
				1.0F, 1.0F);
		world.spawnParticles(ParticleTypes.CRIT,
				player.getX() - Math.sin(Math.toRadians(player.getYaw())),
				player.getY() + 1.25D,
				player.getZ() + Math.cos(Math.toRadians(player.getYaw())),
				10, 0.25D, 0.25D, 0.25D, 0.05D);
		String messageKey = nextCharges == 0
				? (chargedShield
						? "message.mechaniciancombat.shield_depleted"
						: "message.mechaniciancombat.shield_depleted_basic")
				: "message.mechaniciancombat.shield_blocked";
		player.sendMessage(Text.translatable(messageKey), true);
		sendSnapshot(player);
		return false;
	}

	private static boolean allowDeath(
			net.minecraft.entity.LivingEntity entity,
			net.minecraft.entity.damage.DamageSource source,
			float amount) {
		if (!(entity instanceof ServerPlayerEntity player)) {
			return true;
		}
		ItemStack chest = ArmorUpgradeData.equippedChestplate(player);
		if (!ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C1)) {
			return true;
		}
		long now = player.getWorld().getTime();
		if (ArmorUpgradeData.totemCooldownUntil(chest) > now) {
			return true;
		}

		ArmorUpgradeData.setTotemCooldownUntil(
				chest, now + TOTEM_COOLDOWN_TICKS);
		player.getItemCooldownManager().set(
				TkGunServer.UNDYING_TOTEM_PART, TOTEM_COOLDOWN_TICKS);
		player.setHealth(1.0F);
		player.clearStatusEffects();
		player.addStatusEffect(new StatusEffectInstance(
				StatusEffects.ABSORPTION, 100, 1));
		player.addStatusEffect(new StatusEffectInstance(
				StatusEffects.REGENERATION, 900, 1));
		player.addStatusEffect(new StatusEffectInstance(
				StatusEffects.FIRE_RESISTANCE, 800, 0));
		ServerWorld world = player.getServerWorld();
		world.sendEntityStatus(player, (byte) 35);
		world.playSound(null, player.getX(), player.getY(), player.getZ(),
				SoundEvents.ITEM_TOTEM_USE, SoundCategory.PLAYERS,
				1.0F, 1.0F);
		player.sendMessage(
				Text.translatable("message.mechaniciancombat.totem_saved"), true);
		sendSnapshot(player);
		return false;
	}

	private static void recoverShieldCharge(
			net.minecraft.entity.LivingEntity killed,
			net.minecraft.entity.damage.DamageSource source) {
		if (killed instanceof PlayerEntity
				|| !(source.getAttacker() instanceof ServerPlayerEntity player)) {
			return;
		}
		ItemStack chest = ArmorUpgradeData.equippedChestplate(player);
		if (!ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C2)
				|| !ArmorUpgradeData.hasWardenSkill(
						player, ArmorUpgradeData.WardenSkill.CHARGED_SHIELD)) {
			return;
		}
		int maxCharges = ArmorUpgradeData.maxShieldCharges(player);
		int charges = ArmorUpgradeData.shieldCharges(chest, maxCharges);
		if (charges != 0) {
			return;
		}
		long now = player.getWorld().getTime();
		if (ArmorUpgradeData.shieldCooldownUntil(chest) <= now) {
			return;
		}
		if (ArmorUpgradeData.shieldRechargeWindowUntil(chest) < now) {
			return;
		}
		int kills = ArmorUpgradeData.shieldRechargeKills(chest) + 1;
		if (kills >= SHIELD_RECHARGE_KILLS) {
			ArmorUpgradeData.setShieldRechargeKills(chest, 0);
			ArmorUpgradeData.setShieldCooldownUntil(chest, 0L);
			ArmorUpgradeData.setShieldRechargeAt(chest, 0L);
			ArmorUpgradeData.setShieldRechargeWindowUntil(chest, 0L);
			ArmorUpgradeData.setShieldCharges(chest, maxCharges);
		} else {
			ArmorUpgradeData.setShieldRechargeKills(chest, kills);
		}
		sendSnapshot(player);
	}

	private static boolean tickShieldRecovery(ServerPlayerEntity player) {
		ItemStack chest = ArmorUpgradeData.equippedChestplate(player);
		if (!ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C2)) {
			return false;
		}
		int maxCharges = ArmorUpgradeData.maxShieldCharges(player);
		int rawCharges = ArmorUpgradeData.shieldCharges(chest);
		int charges = Math.min(rawCharges, maxCharges);
		boolean changed = false;
		if (rawCharges > maxCharges) {
			ArmorUpgradeData.setShieldCharges(chest, maxCharges);
			changed = true;
		}
		long now = player.getWorld().getTime();
		long cooldown = ArmorUpgradeData.shieldCooldownUntil(chest);
		if (cooldown > 0L && now >= cooldown) {
			ArmorUpgradeData.setShieldCooldownUntil(chest, 0L);
			changed = true;
		}
		if (charges == 0) {
			if (cooldown > 0L && now >= cooldown) {
				ArmorUpgradeData.setShieldRechargeKills(chest, 0);
				ArmorUpgradeData.setShieldRechargeAt(chest, 0L);
				ArmorUpgradeData.setShieldRechargeWindowUntil(chest, 0L);
				ArmorUpgradeData.setShieldCharges(chest, maxCharges);
			}
			return changed;
		}
		if (charges >= maxCharges) {
			if (ArmorUpgradeData.shieldRechargeAt(chest) > 0L) {
				ArmorUpgradeData.setShieldRechargeAt(chest, 0L);
				changed = true;
			}
			return changed;
		}
		long rechargeAt = ArmorUpgradeData.shieldRechargeAt(chest);
		if (rechargeAt <= 0L) {
			ArmorUpgradeData.setShieldRechargeAt(
					chest, now + SHIELD_RECHARGE_INTERVAL_TICKS);
			return true;
		}
		if (now >= rechargeAt) {
			int nextCharges = charges;
			if (player.getHealth() == player.getMaxHealth()) {
				nextCharges++;
				ArmorUpgradeData.setShieldCharges(chest, nextCharges);
			}
			ArmorUpgradeData.setShieldRechargeAt(
					chest,
					nextCharges < maxCharges
							? now + SHIELD_RECHARGE_INTERVAL_TICKS : 0L);
			changed = true;
		}
		return changed;
	}

	public static void sendSnapshot(ServerPlayerEntity player) {
		ItemStack chest = ArmorUpgradeData.equippedChestplate(player);
		long now = player.getWorld().getTime();
		int maxCharges = ArmorUpgradeData.maxShieldCharges(player);
		ServerPlayNetworking.send(player, new com.tk.gun.net.ArmorAbilityPayload(
				ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C2),
				ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C1),
				ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C3),
				isBootSlowFallActive(player),
				ArmorUpgradeData.shieldCharges(chest, maxCharges),
				ArmorUpgradeData.shieldRechargeKills(chest),
				(int) Math.max(0,
						ArmorUpgradeData.shieldRechargeWindowUntil(chest) - now),
				(int) Math.max(0, ArmorUpgradeData.shieldCooldownUntil(chest) - now),
				(int) Math.max(0, ArmorUpgradeData.totemCooldownUntil(chest) - now)));
	}

	/** Synchronizes chestplate shield charges after unlocking or clearing shield skills. */
	public static void syncShieldCap(ServerPlayerEntity player,
			boolean refillIfReady) {
		if (player == null) {
			return;
		}
		ItemStack chest = ArmorUpgradeData.equippedChestplate(player);
		if (chest.isEmpty()) {
			return;
		}
		if (!ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C2)) {
			ArmorUpgradeData.setShieldCharges(chest, 0);
			ArmorUpgradeData.setShieldCooldownUntil(chest, 0L);
			ArmorUpgradeData.setShieldRechargeAt(chest, 0L);
			ArmorUpgradeData.setShieldRechargeKills(chest, 0);
			ArmorUpgradeData.setShieldRechargeWindowUntil(chest, 0L);
			return;
		}
		int maxCharges = ArmorUpgradeData.maxShieldCharges(player);
		long now = player.getWorld().getTime();
		if (refillIfReady && ArmorUpgradeData.shieldCooldownUntil(chest) <= now) {
			ArmorUpgradeData.setShieldCharges(chest, maxCharges);
			ArmorUpgradeData.setShieldRechargeAt(chest, 0L);
			return;
		}
		int current = ArmorUpgradeData.shieldCharges(chest);
		if (current > maxCharges) {
			ArmorUpgradeData.setShieldCharges(chest, maxCharges);
		}
		if (!ArmorUpgradeData.hasWardenSkill(
				player, ArmorUpgradeData.WardenSkill.CHARGED_SHIELD)) {
			ArmorUpgradeData.setShieldRechargeKills(chest, 0);
			ArmorUpgradeData.setShieldRechargeWindowUntil(chest, 0L);
		}
	}

	/** Clears every persistent cooldown/recharge gate on the equipped chestplate. */
	public static void clearCooldowns(ServerPlayerEntity player) {
		ItemStack chest = ArmorUpgradeData.equippedChestplate(player);
		if (chest.isEmpty()) {
			return;
		}
		ArmorUpgradeData.setShieldCooldownUntil(chest, 0L);
		ArmorUpgradeData.setTotemCooldownUntil(chest, 0L);
		ArmorUpgradeData.setShieldRechargeAt(chest, 0L);
		ArmorUpgradeData.setShieldRechargeKills(chest, 0);
		ArmorUpgradeData.setShieldRechargeWindowUntil(chest, 0L);
		if (ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C2)) {
			ArmorUpgradeData.setShieldCharges(
					chest, ArmorUpgradeData.maxShieldCharges(player));
		}
		sendSnapshot(player);
	}

	/** Clears transient F1 boot retro-burn and fall-immunity timers. */
	public static void clearBootState(ServerPlayerEntity player) {
		if (player == null) {
			return;
		}
		BOOT_RETRO_UNTIL.remove(player.getUuid());
		BOOT_FALL_IMMUNE_UNTIL.remove(player.getUuid());
	}

	/** Clears all transient server-side boot state on server stop. */
	public static void clearAllServerState() {
		BOOT_RETRO_UNTIL.clear();
		BOOT_FALL_IMMUNE_UNTIL.clear();
	}

	/**
	 * Resets passive/cooldown state when switching to a different undersuit
	 * profession so old profession buffs and timers do not bleed across trees.
	 */
	public static void resetForProfessionSwitch(ServerPlayerEntity player) {
		if (player == null) {
			return;
		}
		clearBootState(player);
		player.getItemCooldownManager().remove(TkGunServer.PAULDRON_LEFT);
		player.getItemCooldownManager().remove(TkGunServer.UNDYING_TOTEM_PART);
		ItemStack chest = ArmorUpgradeData.equippedChestplate(player);
		if (!chest.isEmpty()) {
			ArmorUpgradeData.setShieldCooldownUntil(chest, 0L);
			ArmorUpgradeData.setTotemCooldownUntil(chest, 0L);
			ArmorUpgradeData.setShieldRechargeAt(chest, 0L);
			ArmorUpgradeData.setShieldRechargeKills(chest, 0);
			ArmorUpgradeData.setShieldRechargeWindowUntil(chest, 0L);
			ArmorUpgradeData.setShieldCharges(chest,
					ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C2)
							? ArmorUpgradeData.maxShieldCharges(player) : 0);
		}
		sendSnapshot(player);
	}
}
