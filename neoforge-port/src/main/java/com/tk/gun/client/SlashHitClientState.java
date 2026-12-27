package com.tk.gun.client;

import com.tk.gun.TkGunParticles;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Client mirror for the foreground slash-hit and melee-kill-spark flipbooks.
 *
 * <p>Patterns {@code 0..2} are the five-frame {@code slash_hit_1..3} effects;
 * pattern {@code 3} ({@link #KILL_SPARK_PATTERN}) is the four-frame
 * {@code kill_spark} effect played at 20 FPS (50 ms/frame) when an entity is
 * killed by melee damage. Regular {@code slash_hit} entries replace any older
 * unfinished {@code slash_hit} on the same target and pause their frame clock
 * while the attacker is in hitstop so multi-hit combos never stack two slash
 * textures on the same frame.</p>
 */
public final class SlashHitClientState {
	public static final int SLASH_PATTERN_COUNT = 3;
	public static final int KILL_SPARK_PATTERN = TkGunParticles.KILL_SPARK_EFFECT_ID;
	public static final int PATTERN_COUNT = 4;
	public static final int FRAME_COUNT = 5;
	public static final int KILL_SPARK_FRAME_COUNT = 4;
	public static final int LIFETIME_TICKS = FRAME_COUNT;

	public static final class Effect {
		private final int attackerId;
		private final int targetEntityId;
		private final int pattern;
		private final double outwardX;
		private final double outwardZ;
		private final double fallbackX;
		private final double fallbackY;
		private final double fallbackZ;
		private int ageTicks;

		private Effect(int attackerId, int targetEntityId, int pattern,
				double outwardX, double outwardZ,
				double fallbackX, double fallbackY, double fallbackZ) {
			this.attackerId = attackerId;
			this.targetEntityId = targetEntityId;
			this.pattern = pattern;
			this.outwardX = outwardX;
			this.outwardZ = outwardZ;
			this.fallbackX = fallbackX;
			this.fallbackY = fallbackY;
			this.fallbackZ = fallbackZ;
		}

		public int attackerId() {
			return attackerId;
		}

		public int targetEntityId() {
			return targetEntityId;
		}

		public int pattern() {
			return pattern;
		}

		public double outwardX() {
			return outwardX;
		}

		public double outwardZ() {
			return outwardZ;
		}

		public int frame() {
			return Math.max(0, ageTicks);
		}

		public boolean isKillSpark() {
			return pattern == KILL_SPARK_PATTERN;
		}

		public int maxFrames() {
			return frameCount(pattern);
		}

		public Vec3d fallbackPos() {
			return new Vec3d(fallbackX, fallbackY, fallbackZ);
		}
	}

	private static final List<Effect> EFFECTS = new ArrayList<>();

	private SlashHitClientState() {
	}

	public static int frameCount(int pattern) {
		return pattern == KILL_SPARK_PATTERN ? KILL_SPARK_FRAME_COUNT : FRAME_COUNT;
	}

	public static void spawn(Entity attacker, Entity target, int pattern) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (target == null || client.world == null) {
			return;
		}
		Vec3d center = target.getBoundingBox().getCenter();
		Vec3d outward = attacker == null ? Vec3d.ZERO
				: attacker.getEyePos().subtract(center);
		outward = new Vec3d(outward.x, 0.0D, outward.z);
		if (outward.lengthSquared() < 1.0E-6D) {
			double yaw = Math.toRadians(target.getYaw());
			outward = new Vec3d(Math.sin(yaw), 0.0D, -Math.cos(yaw));
		}
		outward = outward.normalize();
		double surfaceOffset = target.getWidth() * 0.5D + 0.2D;
		double fx = target.getX() + outward.x * surfaceOffset;
		double fy = target.getY() + target.getHeight() * 0.62D;
		double fz = target.getZ() + outward.z * surfaceOffset;
		int resolvedPattern = pattern == KILL_SPARK_PATTERN
				? KILL_SPARK_PATTERN
				: Math.floorMod(pattern, SLASH_PATTERN_COUNT);
		if (resolvedPattern != KILL_SPARK_PATTERN) {
			// Replace any unfinished slash_hit on the same target so rapid
			// multi-hit derivations never overlap two slash_hit quads.
			int tid = target.getId();
			EFFECTS.removeIf(existing ->
					!existing.isKillSpark() && existing.targetEntityId() == tid);
		}
		int attackerId = attacker == null ? -1 : attacker.getId();
		EFFECTS.add(new Effect(attackerId, target.getId(), resolvedPattern,
				outward.x, outward.z, fx, fy, fz));
	}

	public static Vec3d position(Effect effect, Entity target) {
		if (target == null) {
			return effect.fallbackPos();
		}
		double surfaceOffset = target.getWidth() * 0.5D + 0.2D;
		return new Vec3d(
				target.getX() + effect.outwardX() * surfaceOffset,
				target.getY() + target.getHeight() * 0.62D,
				target.getZ() + effect.outwardZ() * surfaceOffset);
	}

	public static void tick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (EFFECTS.isEmpty()) {
			return;
		}
		if (client.world == null) {
			clear();
			return;
		}
		Iterator<Effect> it = EFFECTS.iterator();
		while (it.hasNext()) {
			Effect effect = it.next();
			if (!effect.isKillSpark()) {
				Entity target = client.world.getEntityById(
						effect.targetEntityId());
				if (target == null || !target.isAlive()) {
					it.remove();
					continue;
				}
				if (effect.attackerId() >= 0
						&& MeleeImpactClientState.hitstopActive(effect.attackerId())) {
					// Freeze slash_hit frame progression in lockstep with attacker hitstop.
					continue;
				}
			}
			effect.ageTicks++;
			if (effect.ageTicks >= effect.maxFrames()) {
				it.remove();
			}
		}
	}

	public static List<Effect> effects() {
		return new ArrayList<>(EFFECTS);
	}

	public static void clear() {
		EFFECTS.clear();
	}
}
