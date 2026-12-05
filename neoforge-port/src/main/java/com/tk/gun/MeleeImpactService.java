package com.tk.gun;

import com.tk.gun.net.CameraShakePayload;
import com.tk.gun.net.MeleeImpactPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

import java.util.List;

/**
 * Immediate close-combat impact feedback. This service never pauses entity,
 * camera, input or animation timelines and applies knockback immediately.
 */
public final class MeleeImpactService {
	public static final int ATK_1_TICKS = 3;
	public static final int ATK_2_TICKS = 3;
	public static final int ATK_3_TICKS = 4;
	public static final int ATK_4_TICKS = 5;
	public static final int HOLD_OVER_TICKS = 4;
	public static final int DASH_TICKS = 4;
	public static final int RANGED_IMPACT_TICKS = ATK_3_TICKS;
	public static final float GUN_SHOT_SHAKE_SCALE = 0.7F;
	public static final int CRIT_BONUS_TICKS = 2;
	public static final int MAX_FEEDBACK_TICKS = 8;
	public static final double KNOCKBACK_STRENGTH = 0.35D;

	private MeleeImpactService() {
	}

	public static int ticksForStep(int step) {
		return switch (step) {
			case 1 -> ATK_1_TICKS;
			case 2 -> ATK_2_TICKS;
			case 3 -> ATK_3_TICKS;
			default -> ATK_4_TICKS;
		};
	}

	public static void sendCameraShake(ServerPlayerEntity player, int ticks,
			boolean critical) {
		sendCameraShake(player, ticks, critical, 1.0F);
	}

	public static void sendCameraShake(ServerPlayerEntity player, int ticks,
			boolean critical, float intensityScale) {
		if (player == null || ticks <= 0) {
			return;
		}
		ServerPlayNetworking.send(player,
				new CameraShakePayload(ticks, critical, intensityScale));
	}

	public static void sendGunShotShake(ServerPlayerEntity player) {
		sendCameraShake(player, RANGED_IMPACT_TICKS, false,
				GUN_SHOT_SHAKE_SCALE);
	}

	public static void apply(ServerPlayerEntity attacker,
			List<Entity> targets, Vec3d forward, int baseTicks,
			boolean critical, boolean cameraShake) {
		apply(attacker, targets, forward, baseTicks, critical, cameraShake,
				true);
	}

	public static void apply(ServerPlayerEntity attacker,
			List<Entity> targets, Vec3d forward, int baseTicks,
			boolean critical, boolean cameraShake, boolean applyKnockback) {
		apply(attacker, targets, forward, baseTicks, critical, cameraShake,
				applyKnockback, TkGun.SND_MELEE_HIT, 2.0F, 2.0F);
	}

	public static void apply(ServerPlayerEntity attacker,
			List<Entity> targets, Vec3d forward, int baseTicks,
			boolean critical, boolean cameraShake, boolean applyKnockback,
			Identifier impactSound, float impactVolume, float impactPitch) {
		applyInternal(attacker, targets, forward, baseTicks, critical,
				cameraShake, applyKnockback, impactSound, impactVolume,
				impactPitch, true);
	}

	public static void applyThunderHammer(ServerPlayerEntity attacker,
			List<Entity> targets, Vec3d forward, int baseTicks) {
		applyInternal(attacker, targets, forward, baseTicks, false, false,
				true, TkGun.SND_HAMMER_HIT, 1.75F, 1.0F, false);
	}

	private static void applyInternal(ServerPlayerEntity attacker,
			List<Entity> targets, Vec3d forward, int baseTicks,
			boolean critical, boolean cameraShake, boolean applyKnockback,
			Identifier impactSound, float impactVolume, float impactPitch,
			boolean slashHitEffects) {
		if (attacker.getServer() == null || targets == null
				|| targets.isEmpty()) {
			return;
		}
		int feedbackTicks = Math.min(MAX_FEEDBACK_TICKS,
				Math.max(1, baseTicks + (critical ? CRIT_BONUS_TICKS : 0)));
		int[] targetIds = new int[targets.size()];
		int[] effectIds = new int[targets.size()];
		boolean impactSoundPlayed = false;
		Vec3d attackBack = new Vec3d(forward.x, 0.0D, forward.z);
		if (attackBack.lengthSquared() < 1.0E-6D) {
			double yaw = Math.toRadians(attacker.getYaw());
			attackBack = new Vec3d(Math.sin(yaw), 0.0D, -Math.cos(yaw));
		}
		attackBack = attackBack.normalize();
		for (int index = 0; index < targets.size(); index++) {
			Entity target = targets.get(index);
			targetIds[index] = target.getId();
			effectIds[index] = slashHitEffects
					? attacker.getRandom().nextInt(
							TkGunParticles.MELEE_HIT_EFFECTS.length)
					: -1;
			Vec3d center = target.getBoundingBox().getCenter();
			Vec3d outward = attacker.getEyePos().subtract(center);
			outward = new Vec3d(outward.x, 0.0D, outward.z);
			if (outward.lengthSquared() < 1.0E-6D) {
				double yaw = Math.toRadians(attacker.getYaw());
				outward = new Vec3d(Math.sin(yaw), 0.0D, -Math.cos(yaw));
			}
			outward = outward.normalize();
			double surfaceOffset = target.getWidth() * 0.5D + 0.2D;
			Vec3d impactPos = new Vec3d(
					center.x + outward.x * surfaceOffset,
					target.getY() + target.getHeight() * 0.62D,
					center.z + outward.z * surfaceOffset);
			if (!impactSoundPlayed) {
				impactSoundPlayed = true;
				boolean hammerHit = TkGun.SND_HAMMER_HIT.equals(impactSound);
				attacker.getServerWorld().playSound(
						hammerHit ? attacker : null, impactPos.x,
						impactPos.y, impactPos.z,
						SoundEvent.of(impactSound),
						hammerHit ? SoundCategory.MASTER
								: SoundCategory.PLAYERS,
						impactVolume, impactPitch);
				if (hammerHit) {
					attacker.getServerWorld().playSound(null,
							attacker.getX(), attacker.getY(), attacker.getZ(),
							SoundEvent.of(impactSound),
							SoundCategory.MASTER, 1.0F, impactPitch);
				}
			}
			if (applyKnockback && target instanceof LivingEntity living) {
				// LivingEntity#takeKnockback subtracts this vector, so pass the
				// negative attack direction to push the target forward once.
				living.takeKnockback(KNOCKBACK_STRENGTH,
						-attackBack.x, -attackBack.z);
			}
		}

		MeleeImpactPayload payload = new MeleeImpactPayload(
				attacker.getId(), targetIds, effectIds, feedbackTicks,
				critical, cameraShake);
		for (ServerPlayerEntity viewer :
				attacker.getServerWorld().getPlayers()) {
			if (viewer == attacker
					|| viewer.squaredDistanceTo(attacker) <= 96.0D * 96.0D) {
				ServerPlayNetworking.send(viewer, payload);
			}
		}
		TkGun.LOGGER.info(
				"[mechaniciancombat] melee impact: feedbackTicks={} critical={} targets={} player={}",
				feedbackTicks, critical, targets.size(),
				attacker.getName().getString());
	}
}
