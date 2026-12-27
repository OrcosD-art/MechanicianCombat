package com.tk.gun;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Synchronized hitstop freeze for struck melee targets.
 *
 * <p>While an attacker freezes on impact, struck living targets pause their
 * motion for the same {@code hitstopTicks}, then release their deferred
 * knockback or launch velocity in one explosive burst the instant hitstop ends.</p>
 */
public final class HitstopTargetService {
	private static final class FrozenTarget {
		private final ServerWorld world;
		private int remainingTicks;
		private boolean hasKnockback;
		private double kbStrength;
		private double kbDirX;
		private double kbDirZ;
		private Vec3d deferredVelocity;

		private FrozenTarget(ServerWorld world, int remainingTicks) {
			this.world = world;
			this.remainingTicks = remainingTicks;
		}
	}

	private static final Map<UUID, FrozenTarget> FROZEN = new HashMap<>();
	private static boolean registered;

	private HitstopTargetService() {
	}

	public static void register() {
		if (registered) {
			return;
		}
		registered = true;
		ServerTickEvents.END_SERVER_TICK.register(HitstopTargetService::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FROZEN.clear());
	}

	/** Freezes {@code target} for {@code hitstopTicks} and defers its knockback until release. */
	public static void freezeKnockback(LivingEntity target, int hitstopTicks,
			double kbStrength, double kbDirX, double kbDirZ) {
		if (target == null || hitstopTicks <= 0
				|| !(target.getWorld() instanceof ServerWorld world)) {
			return;
		}
		FrozenTarget state = FROZEN.computeIfAbsent(target.getUuid(),
				ignored -> new FrozenTarget(world, hitstopTicks));
		state.remainingTicks = Math.max(state.remainingTicks, hitstopTicks);
		if (kbStrength > 0.0D) {
			state.hasKnockback = true;
			state.kbStrength = Math.max(state.kbStrength, kbStrength);
			state.kbDirX = kbDirX;
			state.kbDirZ = kbDirZ;
		}
		lockEntityMotion(target);
	}

	/** Freezes {@code target} for {@code hitstopTicks} and applies {@code deferredVelocity} upon release. */
	public static void freezeVelocity(LivingEntity target, int hitstopTicks,
			Vec3d deferredVelocity) {
		if (target == null || hitstopTicks <= 0
				|| !(target.getWorld() instanceof ServerWorld world)) {
			return;
		}
		FrozenTarget state = FROZEN.computeIfAbsent(target.getUuid(),
				ignored -> new FrozenTarget(world, hitstopTicks));
		state.remainingTicks = Math.max(state.remainingTicks, hitstopTicks);
		if (deferredVelocity != null) {
			state.deferredVelocity = deferredVelocity;
		}
		lockEntityMotion(target);
	}

	/** Freezes {@code target} in place for {@code hitstopTicks} with no extra velocity on release. */
	public static void freezeOnly(LivingEntity target, int hitstopTicks) {
		if (target == null || hitstopTicks <= 0
				|| !(target.getWorld() instanceof ServerWorld world)) {
			return;
		}
		FrozenTarget state = FROZEN.computeIfAbsent(target.getUuid(),
				ignored -> new FrozenTarget(world, hitstopTicks));
		state.remainingTicks = Math.max(state.remainingTicks, hitstopTicks);
		lockEntityMotion(target);
	}

	private static void lockEntityMotion(LivingEntity target) {
		target.fallDistance = 0.0F;
		target.setVelocity(0.0D, 0.0D, 0.0D);
		target.velocityModified = true;
		if (target instanceof MobEntity mob) {
			mob.getNavigation().stop();
		}
	}

	private static void tick(MinecraftServer server) {
		if (FROZEN.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, FrozenTarget>> it = FROZEN.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, FrozenTarget> entry = it.next();
			FrozenTarget state = entry.getValue();
			Entity entity = state.world.getEntity(entry.getKey());
			if (!(entity instanceof LivingEntity target) || target.isRemoved()) {
				it.remove();
				continue;
			}
			state.remainingTicks--;
			if (state.remainingTicks > 0 && target.isAlive()) {
				lockEntityMotion(target);
				continue;
			}
			it.remove();
			if (state.deferredVelocity != null) {
				target.setVelocity(state.deferredVelocity);
				target.velocityModified = true;
			} else if (state.hasKnockback) {
				target.takeKnockback(state.kbStrength,
						state.kbDirX, state.kbDirZ);
				target.velocityModified = true;
			}
		}
	}
}
