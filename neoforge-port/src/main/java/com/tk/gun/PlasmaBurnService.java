package com.tk.gun;

import com.tk.gun.net.SoulAnchorStatusPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-authoritative Plasma Burn state inflicted by Plasma Shells ({@code 电浆弹}):
 * <ul>
 *   <li>Periodic burn DoT (1.0 fire damage / second; never quenched by water or rain,
 *       only extinguishes naturally when its timer expires).</li>
 *   <li>Custom burning particles colored directly from {@code shot-sheet.png}'s
 *       4-color plasma palette ({@code #00E4FF}, {@code #6550F8}, {@code #A6F3FF},
 *       {@code #FFFFFF}) plus rising soul-fire tongues.</li>
 *   <li>Blue glow outline ({@code #00E4FF}) for the burn duration, cleanly
 *       restoring any overlapping Soul Anchor mark when burn ends.</li>
 * </ul>
 */
public final class PlasmaBurnService {
	public static final int DURATION_TICKS = 5 * 20;
	private static final int DAMAGE_INTERVAL_TICKS = 20;
	private static final float BURN_DAMAGE = 1.0F;
	private static final int PARTICLE_INTERVAL_TICKS = 2;
	/** Dominant electric cyan-blue from shot-sheet.png (#00E4FF). */
	public static final int GLOW_COLOR = 0x00E4FF;

	/** Exact 4-color palette sampled from shot-sheet.png. */
	private static final DustParticleEffect[] PLASMA_PALETTE = {
			new DustParticleEffect(new Vector3f(0.000F, 0.894F, 1.000F), 0.95F), // #00E4FF
			new DustParticleEffect(new Vector3f(0.396F, 0.314F, 0.973F), 0.90F), // #6550F8
			new DustParticleEffect(new Vector3f(0.651F, 0.953F, 1.000F), 0.80F), // #A6F3FF
			new DustParticleEffect(new Vector3f(1.000F, 1.000F, 1.000F), 0.70F)  // #FFFFFF
	};

	private static final Map<UUID, BurnEntry> BURNS = new HashMap<>();

	private static final class BurnEntry {
		final ServerWorld world;
		final UUID entityUuid;
		UUID ownerUuid;
		long expiresAt;
		long nextDamageAt;
		long nextParticleAt;
		final boolean wasGlowing;

		BurnEntry(ServerWorld world, UUID entityUuid, UUID ownerUuid,
				  long expiresAt, long nextDamageAt, long nextParticleAt,
				  boolean wasGlowing) {
			this.world = world;
			this.entityUuid = entityUuid;
			this.ownerUuid = ownerUuid;
			this.expiresAt = expiresAt;
			this.nextDamageAt = nextDamageAt;
			this.nextParticleAt = nextParticleAt;
			this.wasGlowing = wasGlowing;
		}
	}

	private PlasmaBurnService() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(PlasmaBurnService::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> BURNS.clear());
	}

	public static boolean isBurning(LivingEntity entity) {
		return remainingTicks(entity) > 0;
	}

	public static int remainingTicks(LivingEntity entity) {
		if (entity == null || !entity.isAlive() || entity.isRemoved()) {
			return 0;
		}
		BurnEntry entry = BURNS.get(entity.getUuid());
		if (entry == null || entry.world != entity.getWorld()) {
			return 0;
		}
		long left = entry.expiresAt - entity.getWorld().getTime();
		return left > 0L ? (int) Math.min(Integer.MAX_VALUE, left) : 0;
	}

	public static void ignite(LivingEntity target, ServerPlayerEntity owner) {
		if (target == null || target.isRemoved() || !target.isAlive()
				|| !(target.getWorld() instanceof ServerWorld world)) {
			return;
		}
		long now = world.getTime();
		long expiresAt = now + DURATION_TICKS;
		BurnEntry existing = BURNS.get(target.getUuid());
		if (existing != null && existing.world == world) {
			existing.ownerUuid = owner == null ? existing.ownerUuid : owner.getUuid();
			existing.expiresAt = expiresAt;
		} else {
			boolean wasGlowing = target.isGlowing() && !SoulAnchorMarks.isMarked(target);
			BURNS.put(target.getUuid(), new BurnEntry(
					world, target.getUuid(),
					owner == null ? null : owner.getUuid(),
					expiresAt, now + DAMAGE_INTERVAL_TICKS, now,
					wasGlowing));
		}
		target.setGlowing(true);
		int ownerId = owner == null ? -1 : owner.getId();
		broadcast(world, target, new SoulAnchorStatusPayload(
				ownerId, target.getId(),
				SoulAnchorStatusPayload.GLOW_TARGET,
				DURATION_TICKS, GLOW_COLOR));
		spawnImpactBurst(world, target);
	}

	private static void tick(MinecraftServer server) {
		if (BURNS.isEmpty()) {
			return;
		}
		for (BurnEntry entry : new ArrayList<>(BURNS.values())) {
			long now = entry.world.getTime();
			Entity entity = entry.world.getEntity(entry.entityUuid);
			if (!(entity instanceof LivingEntity living)
					|| !living.isAlive() || living.isRemoved()
					|| now >= entry.expiresAt) {
				BURNS.remove(entry.entityUuid);
				if (entity instanceof LivingEntity livingEntity) {
					clearGlow(entry.world, livingEntity, entry.wasGlowing);
				}
				continue;
			}
			if (now >= entry.nextParticleAt) {
				entry.nextParticleAt = now + PARTICLE_INTERVAL_TICKS;
				spawnBurningParticles(entry.world, living, now);
			}
			if (now >= entry.nextDamageAt) {
				entry.nextDamageAt = now + DAMAGE_INTERVAL_TICKS;
				ServerPlayerEntity owner = entry.ownerUuid == null ? null
						: server.getPlayerManager().getPlayer(entry.ownerUuid);
				if (owner != null) {
					living.setAttacker(owner);
				}
				living.damage(entry.world.getDamageSources().onFire(), BURN_DAMAGE);
			}
		}
	}

	private static void clearGlow(ServerWorld world, LivingEntity living,
								  boolean wasGlowing) {
		if (SoulAnchorMarks.isMarked(living)) {
			// Restore overlapping Soul Anchor mark color cleanly.
			living.setGlowing(true);
			broadcast(world, living, new SoulAnchorStatusPayload(
					-1, living.getId(),
					SoulAnchorStatusPayload.GLOW_TARGET,
					SoulAnchorMarks.DURATION_TICKS, SoulAnchorMarks.COLOR));
			return;
		}
		if (!wasGlowing) {
			living.setGlowing(false);
		}
		broadcast(world, living, new SoulAnchorStatusPayload(
				-1, living.getId(),
				SoulAnchorStatusPayload.CLEAR_GLOW_TARGET,
				0, GLOW_COLOR));
	}

	private static void spawnImpactBurst(ServerWorld world, LivingEntity target) {
		Box box = target.getBoundingBox();
		Vec3d center = box.getCenter();
		double rx = Math.max(0.25D, box.getLengthX() * 0.45D);
		double ry = Math.max(0.30D, box.getLengthY() * 0.45D);
		double rz = Math.max(0.25D, box.getLengthZ() * 0.45D);
		for (DustParticleEffect dust : PLASMA_PALETTE) {
			world.spawnParticles(dust, center.x, center.y, center.z,
					3, rx, ry, rz, 0.02D);
		}
		world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME,
				center.x, center.y, center.z, 4, rx * 0.7D, ry * 0.7D, rz * 0.7D, 0.03D);
	}

	private static void spawnBurningParticles(ServerWorld world,
											  LivingEntity living, long now) {
		Box box = living.getBoundingBox();
		double halfX = Math.max(0.2D, box.getLengthX() * 0.45D);
		double halfZ = Math.max(0.2D, box.getLengthZ() * 0.45D);
		double height = Math.max(0.4D, box.getLengthY());
		var rand = world.getRandom();
		for (int i = 0; i < 3; i++) {
			double px = living.getX() + (rand.nextDouble() * 2.0D - 1.0D) * halfX;
			double py = box.minY + rand.nextDouble() * height;
			double pz = living.getZ() + (rand.nextDouble() * 2.0D - 1.0D) * halfZ;
			DustParticleEffect dust = PLASMA_PALETTE[rand.nextInt(PLASMA_PALETTE.length)];
			world.spawnParticles(dust, px, py, pz, 1, 0.03D, 0.06D, 0.03D, 0.01D);
		}
		if ((now & 3L) == 0L) {
			double fx = living.getX() + (rand.nextDouble() * 2.0D - 1.0D) * halfX * 0.7D;
			double fy = box.minY + rand.nextDouble() * height * 0.8D;
			double fz = living.getZ() + (rand.nextDouble() * 2.0D - 1.0D) * halfZ * 0.7D;
			world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME,
					fx, fy, fz, 1, 0.02D, 0.04D, 0.02D, 0.015D);
		}
	}

	private static void broadcast(ServerWorld world, Entity target,
								  SoulAnchorStatusPayload payload) {
		Vec3d center = target.getBoundingBox().getCenter();
		for (ServerPlayerEntity viewer : world.getPlayers()) {
			if (viewer.squaredDistanceTo(center) <= 64.0D * 64.0D) {
				ServerPlayNetworking.send(viewer, payload);
			}
		}
	}
}
