package com.tk.gun;

import com.tk.gun.item.ArmorPartItem;
import com.tk.gun.item.ArmorUpgradeData;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributeInstance;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** C3 soul-chain damage propagation, movement bind, and visual event dispatch. */
public final class SoulChainAbility {
	private static final double LINK_DIAMETER = 10.0D;
	private static final double LINK_RADIUS = LINK_DIAMETER * 0.5D;
	private static final double LINK_CHANCE = 0.40D;
	private static final float SECONDARY_DAMAGE = 0.70F;
	private static final float TERTIARY_DAMAGE = 0.50F;
	private static final float MINIMUM_DAMAGE_FACTOR = 0.50F;
	private static final float PAIN_LINK_MINIMUM_FACTOR = 0.30F;
	private static final int NORMAL_MAX_TARGETS = 3;
	private static final int PAIN_LINK_MAX_TARGETS = 5;
	private static final int MARKED_MAX_TARGETS = 6;
	private static final int BASE_EFFECT_TICKS = 30;
	private static final int SOUL_BIND_HOLD_TICKS = 60;
	private static final int SOUL_BIND_FADE_TICKS = 20;
	private static final int SOUL_BIND_EFFECT_TICKS =
			SOUL_BIND_HOLD_TICKS + SOUL_BIND_FADE_TICKS;
	private static final int SOUL_BIND_DURATION_TICKS = 60;
	private static final double SOUL_BIND_SPEED_PENALTY = -0.80D;
	private static final int PULL_ACTIVE_EXTEND_TICKS = 2;
	private static final int PULL_GRACE_TICKS = 15;
	private static final double PULL_GLIDE_SPEED_SQ_THRESHOLD = 0.04D;
	private static final Identifier SOUL_BIND_MODIFIER_ID =
			TkGun.id("soul_bind_slow");
	private static final Map<UUID, BoundTarget> BOUND_TARGETS = new HashMap<>();
	private static final Map<UUID, PullPriority> PULL_PRIORITIES = new HashMap<>();
	private static boolean resolving;

	private record BoundTarget(ServerWorld world, UUID entityId, long expiresAt) {
	}

	private record PullPriority(long activeUntil, long graceUntil) {
	}

	private SoulChainAbility() {
	}

	public static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register(
				SoulChainAbility::afterDamage);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			BOUND_TARGETS.remove(entity.getUuid());
			PULL_PRIORITIES.remove(entity.getUuid());
		});
		ServerTickEvents.END_SERVER_TICK.register(
				SoulChainAbility::tickBoundTargets);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BOUND_TARGETS.clear();
			PULL_PRIORITIES.clear();
		});
	}

	/**
	 * Marks an entity as actively pulled so Soul Bind's movement restriction
	 * yields to the pull impulse and airborne/sliding follow-through.
	 */
	public static void markPullActive(Entity entity, long now) {
		if (entity == null) {
			return;
		}
		long activeUntil = now + PULL_ACTIVE_EXTEND_TICKS;
		long graceUntil = now + PULL_GRACE_TICKS;
		PULL_PRIORITIES.compute(entity.getUuid(), (id, prev) -> prev == null
				? new PullPriority(activeUntil, graceUntil)
				: new PullPriority(
						Math.max(prev.activeUntil(), activeUntil),
						Math.max(prev.graceUntil(), graceUntil)));
		if (entity instanceof LivingEntity living) {
			syncBindSpeedModifier(living, false);
		}
	}

	private static boolean isPullPriorityActive(LivingEntity entity, long now) {
		PullPriority pull = PULL_PRIORITIES.get(entity.getUuid());
		if (pull == null) {
			return false;
		}
		if (now < pull.activeUntil()) {
			return true;
		}
		if (now < pull.graceUntil()) {
			Vec3d velocity = entity.getVelocity();
			double horizSq = velocity.x * velocity.x + velocity.z * velocity.z;
			if (!entity.isOnGround() || horizSq > PULL_GLIDE_SPEED_SQ_THRESHOLD) {
				return true;
			}
		}
		PULL_PRIORITIES.remove(entity.getUuid());
		return false;
	}

	private static void afterDamage(LivingEntity target, DamageSource source,
									float baseDamage, float damageTaken,
									boolean blocked) {
		if (resolving || blocked || damageTaken <= 0.0F || source == null) {
			return;
		}
		ServerPlayerEntity player = source.getAttacker() instanceof ServerPlayerEntity sp
				? sp
				: source.getSource() instanceof ServerPlayerEntity sp2
						? sp2 : null;
		if (player == null) {
			return;
		}
		boolean highlighted = SoulAnchorMarks.isMarked(target)
				|| target.isGlowing();
		if (!ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C3)) {
			return;
		}
		if (!highlighted
				&& player.getRandom().nextDouble() >= LINK_CHANCE) {
			return;
		}
		executeChain(player, target, damageTaken, highlighted, false);
	}

	/**
	 * Triggered by Soul Vortex when re-hooking an already-marked entity:
	 * forces maximum chain links regardless of RNG and returns all linked targets
	 * (including {@code primaryTarget}) for simultaneous pull.
	 */
	public static List<LivingEntity> triggerVortexMaxChain(
			ServerPlayerEntity player, LivingEntity primaryTarget) {
		if (player == null || primaryTarget == null
				|| !primaryTarget.isAlive()
				|| !ArmorUpgradeData.hasSuitPart(player, ArmorPartItem.Kind.C3)) {
			return primaryTarget == null ? List.of() : List.of(primaryTarget);
		}
		float baseDamage = Math.max(2.0F, (float) player.getAttributeValue(
				EntityAttributes.GENERIC_ATTACK_DAMAGE));
		List<LivingEntity> linked = executeChain(
				player, primaryTarget, baseDamage, true, true);
		return linked.isEmpty() ? List.of(primaryTarget) : linked;
	}

	private static List<LivingEntity> executeChain(ServerPlayerEntity player,
												   LivingEntity target,
												   float baseDamage,
												   boolean marked,
												   boolean forceMax) {
		if (!(target.getWorld() instanceof ServerWorld world)) {
			return List.of();
		}
		boolean painLink = ArmorUpgradeData.hasBinderPainLink(player);
		boolean soulBind = ArmorUpgradeData.hasBinderSoulBind(player);
		double radius = (marked || forceMax) ? LINK_RADIUS * 2.0D : LINK_RADIUS;
		int maxTargets = forceMax
				? Math.max(MARKED_MAX_TARGETS, PAIN_LINK_MAX_TARGETS)
				: marked
						? MARKED_MAX_TARGETS
						: painLink ? PAIN_LINK_MAX_TARGETS : NORMAL_MAX_TARGETS;
		List<LivingEntity> targets = new ArrayList<>(maxTargets);
		List<UUID> excluded = new ArrayList<>(maxTargets + 1);
		targets.add(target);
		excluded.add(target.getUuid());
		excluded.add(player.getUuid());
		LivingEntity current = target;
		while (targets.size() < maxTargets) {
			LivingEntity next = nearest(world, current, player,
					excluded, radius);
			if (next == null) {
				break;
			}
			targets.add(next);
			excluded.add(next.getUuid());
			current = next;
		}
		if (targets.size() < 2) {
			if (soulBind && (forceMax || marked)) {
				applySoulBind(target, world.getTime() + SOUL_BIND_DURATION_TICKS);
			}
			return targets;
		}

		resolving = true;
		try {
			for (int index = 1; index < targets.size(); index++) {
				float factor;
				if (painLink) {
					factor = Math.max(PAIN_LINK_MINIMUM_FACTOR,
							0.70F - 0.10F * (index - 1));
				} else if (marked) {
					factor = Math.max(MINIMUM_DAMAGE_FACTOR,
							0.70F - 0.10F * (index - 1));
				} else {
					factor = index == 1 ? SECONDARY_DAMAGE : TERTIARY_DAMAGE;
				}
				LivingEntity linked = targets.get(index);
				// Clear vanilla hurt i-frames so chain damage always lands
				// even when triggered during multi-target cleave or follow-up hits.
				linked.timeUntilRegen = 0;
				linked.damage(
						player.getDamageSources().playerAttack(player),
						baseDamage * factor);
			}
		} finally {
			resolving = false;
		}

		if (soulBind) {
			long bindUntil = world.getTime() + SOUL_BIND_DURATION_TICKS;
			for (LivingEntity linked : targets) {
				if (linked.isAlive()) {
					applySoulBind(linked, bindUntil);
				}
			}
		}

		int effectTicks = soulBind ? SOUL_BIND_EFFECT_TICKS : BASE_EFFECT_TICKS;
		List<com.tk.gun.net.SoulChainPayload.ChainNode> points =
				new ArrayList<>(targets.size());
		for (LivingEntity linked : targets) {
			Vec3d point = effectPoint(linked);
			points.add(new com.tk.gun.net.SoulChainPayload.ChainNode(
					linked.getId(), point.x, point.y, point.z));
		}
		com.tk.gun.net.SoulChainPayload payload =
				new com.tk.gun.net.SoulChainPayload(
						List.copyOf(points), effectTicks);
		for (ServerPlayerEntity viewer : world.getPlayers()) {
			if (viewer.squaredDistanceTo(target.getPos())
					<= 64.0D * 64.0D) {
				ServerPlayNetworking.send(viewer, payload);
			}
		}
		return targets;
	}

	private static void applySoulBind(LivingEntity target, long expiresAt) {
		if (target == null || !target.isAlive()
				|| !(target.getWorld() instanceof ServerWorld world)) {
			return;
		}
		long now = world.getTime();
		BOUND_TARGETS.put(target.getUuid(),
				new BoundTarget(world, target.getUuid(), expiresAt));
		target.addStatusEffect(new StatusEffectInstance(
				StatusEffects.SLOWNESS, SOUL_BIND_DURATION_TICKS, 3,
				true, true, true));
		if (!isPullPriorityActive(target, now)) {
			syncBindSpeedModifier(target, true);
		}
	}

	private static void tickBoundTargets(MinecraftServer server) {
		long overworldNow = server.getOverworld() == null
				? 0L : server.getOverworld().getTime();
		if (!PULL_PRIORITIES.isEmpty()) {
			PULL_PRIORITIES.entrySet().removeIf(
					entry -> overworldNow >= entry.getValue().graceUntil());
		}
		if (BOUND_TARGETS.isEmpty()) {
			return;
		}
		Iterator<Map.Entry<UUID, BoundTarget>> iterator =
				BOUND_TARGETS.entrySet().iterator();
		while (iterator.hasNext()) {
			BoundTarget entry = iterator.next().getValue();
			Entity entity = entry.world().getEntity(entry.entityId());
			if (!(entity instanceof LivingEntity living) || !living.isAlive()) {
				iterator.remove();
				continue;
			}
			long now = entry.world().getTime();
			if (now >= entry.expiresAt()) {
				syncBindSpeedModifier(living, false);
				iterator.remove();
				continue;
			}
			if (isPullPriorityActive(living, now)) {
				syncBindSpeedModifier(living, false);
				continue;
			}
			syncBindSpeedModifier(living, true);
			Vec3d velocity = living.getVelocity();
			double horizSq = velocity.x * velocity.x + velocity.z * velocity.z;
			if (horizSq > 0.0025D) {
				living.setVelocity(velocity.x * 0.35D, velocity.y,
						velocity.z * 0.35D);
				living.velocityModified = true;
			}
		}
	}

	private static void syncBindSpeedModifier(LivingEntity entity,
			boolean bound) {
		EntityAttributeInstance attr = entity.getAttributeInstance(
				EntityAttributes.GENERIC_MOVEMENT_SPEED);
		if (attr == null) {
			return;
		}
		boolean has = attr.getModifier(SOUL_BIND_MODIFIER_ID) != null;
		if (bound && !has) {
			attr.addTemporaryModifier(new EntityAttributeModifier(
					SOUL_BIND_MODIFIER_ID, SOUL_BIND_SPEED_PENALTY,
					EntityAttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else if (!bound && has) {
			attr.removeModifier(SOUL_BIND_MODIFIER_ID);
		}
	}

	private static LivingEntity nearest(ServerWorld world, LivingEntity center,
										ServerPlayerEntity owner,
										List<UUID> excluded,
										double radius) {
		Vec3d position = center.getPos();
		Box bounds = new Box(
				position.x - radius,
				position.y - radius,
				position.z - radius,
				position.x + radius,
				position.y + radius,
				position.z + radius);
		return world.getEntitiesByClass(LivingEntity.class, bounds, entity ->
						entity != owner
								&& entity.isAlive()
								&& entity.canHit()
								&& entity.squaredDistanceTo(position)
										<= radius * radius
								&& !excluded.contains(entity.getUuid())
								&& CombatTargeting.isTargetable(entity))
				.stream()
				.min(Comparator.comparingDouble(entity ->
						entity.squaredDistanceTo(position)))
				.orElse(null);
	}

	private static Vec3d effectPoint(Entity entity) {
		return new Vec3d(entity.getX(),
				entity.getY() + entity.getHeight() * 0.55D,
				entity.getZ());
	}
}
