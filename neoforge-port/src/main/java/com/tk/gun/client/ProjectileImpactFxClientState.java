package com.tk.gun.client;

import com.tk.gun.net.ProjectileImpactFxPayload;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Bounded client-side queue for ammo-specific projectile impact flipbooks. */
public final class ProjectileImpactFxClientState {
	private static final int MAX_EFFECTS = 128;
	private static final Deque<Effect> EFFECTS = new ArrayDeque<>();

	public record Effect(ProjectileImpactFxPayload.Kind kind,
						 Vec3d position, long startedAt) {
		public int age(long now) {
			return Math.max(0, (int) (now - startedAt));
		}
	}

	private ProjectileImpactFxClientState() {
	}

	public static void apply(ProjectileImpactFxPayload payload) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null || payload == null) {
			return;
		}
		while (EFFECTS.size() >= MAX_EFFECTS) {
			EFFECTS.removeFirst();
		}
		EFFECTS.addLast(new Effect(payload.kind(),
				new Vec3d(payload.x(), payload.y(), payload.z()),
				client.world.getTime()));
	}

	public static void tick(MinecraftClient client) {
		if (EFFECTS.isEmpty()) {
			return;
		}
		if (client.world == null) {
			clear();
			return;
		}
		long now = client.world.getTime();
		EFFECTS.removeIf(effect ->
				effect.age(now) >= effect.kind().lifetimeTicks());
	}

	public static List<Effect> effects() {
		return new ArrayList<>(EFFECTS);
	}

	public static void clear() {
		EFFECTS.clear();
	}
}
