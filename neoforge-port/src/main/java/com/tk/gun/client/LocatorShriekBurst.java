package com.tk.gun.client;

import com.tk.gun.client.rig.BowgunRigRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.ShriekParticleEffect;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Reproduces the delayed ten-sprite sequence emitted by a sculk shrieker.
 * Each newly spawned ring samples the live locator world position at emit time
 * while already-spawned rings continue rising and expanding in place.
 */
public final class LocatorShriekBurst {
	private static final int PARTICLE_COUNT = 10;
	private static final int FRAME_DELAY_TICKS = 5;
	private static final long DUPLICATE_WINDOW_TICKS = 2;
	private static final ArrayDeque<Burst> BURSTS = new ArrayDeque<>();
	private static final Map<String, Long> LAST_STARTED = new HashMap<>();

	public enum Source {
		GUN,
		SUMMON_ANTENNA
	}

	public static void start(int playerId, Source source, Vec3d origin) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null) {
			return;
		}
		Entity entity = client.world.getEntityById(playerId);
		if (entity == null) {
			return;
		}
		long now = client.world.getTime();
		String key = playerId + ":" + source.name();
		Long previous = LAST_STARTED.put(key, now);
		if (previous != null && now - previous < DUPLICATE_WINDOW_TICKS) {
			return;
		}
		Vec3d fallback = origin == null ? fallbackOrigin(entity, source) : origin;
		BURSTS.addLast(new Burst(playerId, source, fallback, now));
	}

	public static void tick(MinecraftClient client) {
		if (client.world == null || BURSTS.isEmpty()) {
			return;
		}
		long now = client.world.getTime();
		Iterator<Burst> iterator = BURSTS.iterator();
		while (iterator.hasNext()) {
			Burst burst = iterator.next();
			long due = burst.startedAt
					+ (long) burst.emitted * FRAME_DELAY_TICKS;
			if (now < due) {
				continue;
			}
			Vec3d spawnPos = resolveLiveOrigin(client, burst);
			// Spawn one sprite now at the live locator. Already-spawned rings
			// keep rising and expanding in place.
			client.world.addParticle(new ShriekParticleEffect(0),
					spawnPos.x, spawnPos.y, spawnPos.z,
					0.0D, 0.0D, 0.0D);
			burst.emitted++;
			if (burst.emitted >= PARTICLE_COUNT) {
				iterator.remove();
			}
		}
		if (BURSTS.isEmpty()) {
			LAST_STARTED.clear();
		}
	}

	private static Vec3d resolveLiveOrigin(MinecraftClient client, Burst burst) {
		Entity entity = client.world == null
				? null : client.world.getEntityById(burst.playerId);
		if (entity == null || !entity.isAlive()) {
			return burst.fallbackOrigin;
		}
		Vec3d live = switch (burst.source) {
			case SUMMON_ANTENNA ->
					CombatBackpackGeoRenderer.summonLocatorPosition(burst.playerId);
			case GUN ->
					BowgunRigRenderer.locatorPosition(burst.playerId);
		};
		if (live != null
				&& Double.isFinite(live.x)
				&& Double.isFinite(live.y)
				&& Double.isFinite(live.z)) {
			burst.fallbackOrigin = live;
			return live;
		}
		return fallbackOrigin(entity, burst.source);
	}

	private static Vec3d fallbackOrigin(Entity entity, Source source) {
		if (source == Source.SUMMON_ANTENNA) {
			// Approximate the deployed left-shoulder antenna tip above the player
			// when third-person backpack geometry is not rendered (e.g. first-person).
			float bodyYaw = entity instanceof LivingEntity living
					? living.getBodyYaw() : entity.getYaw();
			double rad = Math.toRadians(bodyYaw);
			double backX = Math.sin(rad) * 0.18D;
			double backZ = -Math.cos(rad) * 0.18D;
			double leftX = Math.cos(rad) * 0.55D;
			double leftZ = Math.sin(rad) * 0.55D;
			return entity.getPos().add(backX + leftX, 2.25D, backZ + leftZ);
		}
		return entity.getEyePos()
				.add(entity.getRotationVec(1.0F).multiply(1.15D))
				.add(0.0D, -0.12D, 0.0D);
	}

	public static void clearSession() {
		BURSTS.clear();
		LAST_STARTED.clear();
	}

	private static final class Burst {
		private final int playerId;
		private final Source source;
		private Vec3d fallbackOrigin;
		private final long startedAt;
		private int emitted;

		private Burst(int playerId, Source source, Vec3d fallbackOrigin, long startedAt) {
			this.playerId = playerId;
			this.source = source;
			this.fallbackOrigin = fallbackOrigin;
			this.startedAt = startedAt;
		}
	}

	private LocatorShriekBurst() {
	}
}
