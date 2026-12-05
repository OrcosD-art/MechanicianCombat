package com.tk.gun.projectile;

import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;

import java.util.UUID;

/** Shared validity checks for projectiles owned by server-side tracker maps. */
public final class ProjectileLifecycle {
	public interface Tracker {
		ServerWorld world();

		UUID projectileUuid();

		long expiresAt();
	}

	public static Entity active(Tracker tracker, long now) {
		if (tracker == null || now >= tracker.expiresAt()) {
			return null;
		}
		Entity projectile = tracker.world().getEntity(
				tracker.projectileUuid());
		return projectile != null && projectile.isAlive()
				? projectile : null;
	}

	private ProjectileLifecycle() {
	}
}
