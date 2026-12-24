package com.tk.gun.client;

import com.tk.gun.client.rig.BowgunRigRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared cyan energy spark state used by Kinetic Sword and Veritas et Justitia.
 *
 * <p>The authored five-frame GIF is projected over 0.15 seconds while following
 * the authored rig locator ({@code effects} for Kinetic Sword, {@code aim} for
 * Veritas) and facing the camera.</p>
 */
public final class KineticSwordSparkClientState {
	public static final int FRAME_COUNT = 5;
	public static final int LIFETIME_TICKS = 3;

	public record Effect(int entityId, String locator, long startedAt,
						 Vec3d fallback) {
		public int age(long now) {
			return Math.max(0, (int) (now - startedAt));
		}
	}

	private static final Map<Integer, Effect> EFFECTS = new HashMap<>();

	private KineticSwordSparkClientState() {
	}

	public static boolean spawn(Entity entity, Vec3d position) {
		return spawn(entity, position, "effects");
	}

	public static boolean spawn(Entity entity, Vec3d position, String locator) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (entity == null || position == null || client.world == null) {
			return false;
		}
		EFFECTS.put(entity.getId(), new Effect(
				entity.getId(), locator == null ? "effects" : locator,
				client.world.getTime(), position));
		return true;
	}

	public static Vec3d position(Effect effect) {
		Vec3d locator = switch (effect.locator()) {
			case "aim" -> BowgunRigRenderer.aimPosition(effect.entityId());
			case "locator" -> BowgunRigRenderer.locatorPosition(effect.entityId());
			default -> BowgunRigRenderer.effectsPosition(effect.entityId());
		};
		if (locator == null) {
			locator = BowgunRigRenderer.locatorPosition(effect.entityId());
		}
		return locator == null ? effect.fallback() : locator;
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
		EFFECTS.entrySet().removeIf(entry ->
				entry.getValue().age(now) >= LIFETIME_TICKS
						|| client.world.getEntityById(entry.getKey()) == null);
	}

	public static List<Effect> effects() {
		return new ArrayList<>(EFFECTS.values());
	}

	public static void clearForEntity(int entityId) {
		EFFECTS.remove(entityId);
	}

	public static void clear() {
		EFFECTS.clear();
	}
}
