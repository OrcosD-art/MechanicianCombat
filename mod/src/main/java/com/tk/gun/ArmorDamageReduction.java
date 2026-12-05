package com.tk.gun;

import com.tk.gun.item.MechanicianArmorItem;
import com.tk.gun.item.MechanicianUndersuitItem;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Protection-like sequential damage reduction for the complete suit.
 * Each accepted hit adds one 8% step, capped at 64%.
 */
public final class ArmorDamageReduction {
	public static final int MAX_STACKS = 8;
	public static final float REDUCTION_PER_STACK = 0.08F;
	public static final int KEEP_TICKS = 100;
	public static final int DECAY_INTERVAL_TICKS = 20;

	private record State(int stacks, long nextDecayAt) {
	}

	private static final Map<UUID, State> STATES =
			new ConcurrentHashMap<>();

	private ArmorDamageReduction() {
	}

	public static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register(
				ArmorDamageReduction::afterDamage);
		ServerLivingEntityEvents.AFTER_DEATH.register(
				ArmorDamageReduction::afterDeath);
		ServerTickEvents.END_SERVER_TICK.register(
				ArmorDamageReduction::serverTick);
	}

	public static float applyIncoming(ServerPlayerEntity player,
			DamageSource source, float damage) {
		if (damage <= 0.0F || !eligible(player)
				|| source.isIn(DamageTypeTags.BYPASSES_EFFECTS)
				|| source.isIn(DamageTypeTags.BYPASSES_ENCHANTMENTS)) {
			return damage;
		}
		State state = STATES.get(player.getUuid());
		int stacks = state == null ? 0 : state.stacks();
		return damage * (1.0F - stacks * REDUCTION_PER_STACK);
	}

	public static int stacks(ServerPlayerEntity player) {
		State state = STATES.get(player.getUuid());
		return state == null ? 0 : state.stacks();
	}

	private static void afterDamage(LivingEntity entity, DamageSource source,
			float baseDamageTaken, float damageTaken, boolean blocked) {
		if (!(entity instanceof ServerPlayerEntity player)
				|| damageTaken <= 0.0F || !eligible(player)
				|| source.isIn(DamageTypeTags.BYPASSES_EFFECTS)
				|| source.isIn(DamageTypeTags.BYPASSES_ENCHANTMENTS)) {
			return;
		}
		long now = player.getWorld().getTime();
		int stacks = Math.min(MAX_STACKS, stacks(player) + 1);
		STATES.put(player.getUuid(),
				new State(stacks, now + KEEP_TICKS));
	}

	private static void afterDeath(LivingEntity entity,
			DamageSource source) {
		if (entity instanceof ServerPlayerEntity player) {
			STATES.remove(player.getUuid());
		}
	}

	private static void serverTick(
			net.minecraft.server.MinecraftServer server) {
		Set<UUID> online = new HashSet<>();
		for (ServerPlayerEntity player : server.getPlayerManager()
				.getPlayerList()) {
			online.add(player.getUuid());
			stripArmorEnchantments(player);
			State state = STATES.get(player.getUuid());
			if (state == null) {
				continue;
			}
			if (!eligible(player)) {
				STATES.remove(player.getUuid());
				continue;
			}
			long worldNow = player.getWorld().getTime();
			if (worldNow < state.nextDecayAt()) {
				continue;
			}
			int next = state.stacks() - 1;
			if (next <= 0) {
				STATES.remove(player.getUuid());
			} else {
				STATES.put(player.getUuid(), new State(
						next, worldNow + DECAY_INTERVAL_TICKS));
			}
		}
		STATES.keySet().removeIf(uuid -> !online.contains(uuid));
	}

	private static void stripArmorEnchantments(ServerPlayerEntity player) {
		MechanicianUndersuitItem.stripEnchantments(
				player.getEquippedStack(net.minecraft.entity.EquipmentSlot.HEAD));
		MechanicianArmorItem.stripEnchantments(
				player.getEquippedStack(net.minecraft.entity.EquipmentSlot.CHEST));
		MechanicianArmorItem.stripEnchantments(
				player.getEquippedStack(net.minecraft.entity.EquipmentSlot.LEGS));
		MechanicianArmorItem.stripEnchantments(
				player.getEquippedStack(net.minecraft.entity.EquipmentSlot.FEET));
	}

	private static boolean eligible(ServerPlayerEntity player) {
		return MechanicianUndersuitItem.isWearingFullSet(player);
	}
}
