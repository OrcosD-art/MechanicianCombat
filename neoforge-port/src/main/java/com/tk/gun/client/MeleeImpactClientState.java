package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.net.CameraShakePayload;
import com.tk.gun.net.MeleeImpactPayload;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.RotationAxis;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Client feedback for melee impacts: slash effects, camera shake,
 * per-entity hitstop freeze (shared across local player and bystanders),
 * follow-through 1.15x snap, and weapon impact micro-tremor.
 */
public final class MeleeImpactClientState {
	private static ShakeState cameraShake;
	private static final Map<Integer, HitstopState> HITSTOPS = new HashMap<>();
	private static int lastHammerChargeStage;

	private MeleeImpactClientState() {
	}

	public static void apply(MeleeImpactPayload payload) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null) {
			return;
		}
		Entity attacker = client.world.getEntityById(payload.attackerId());
		for (int index = 0; index < payload.targetIds().length; index++) {
			Entity target = client.world.getEntityById(
					payload.targetIds()[index]);
			int effectId = index < payload.effectIds().length
					? payload.effectIds()[index] : 0;
			boolean killSpark = effectId == com.tk.gun.TkGunParticles.KILL_SPARK_EFFECT_ID;
			if (target == null || (!target.isAlive() && !killSpark)) {
				continue;
			}
			if (effectId >= 0) {
				SlashHitClientState.spawn(attacker, target, effectId);
			}
		}
		if (payload.hitstopTicks() > 0 && payload.attackerId() >= 0) {
			startHitstop(payload.attackerId(), payload.hitstopTicks());
		}
		if (payload.cameraShake() && client.player != null
				&& client.player.getId() == payload.attackerId()
				&& payload.ticks() > 0) {
			startCameraShake(payload.ticks(), payload.critical());
		}
	}

	public static void apply(CameraShakePayload payload) {
		if (payload.ticks() > 0) {
			startCameraShake(payload.ticks(), payload.critical(),
					payload.intensityScale(), payload.verticalSlam());
		}
		if (payload.hitstopTicks() > 0) {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client != null && client.player != null) {
				startHitstop(client.player.getId(), payload.hitstopTicks());
			}
		}
	}

	private static void startHitstop(int entityId, int ticks) {
		if (ticks <= 0) {
			return;
		}
		HitstopState existing = HITSTOPS.get(entityId);
		if (existing == null) {
			HITSTOPS.put(entityId, new HitstopState(ticks, ticks));
		} else {
			existing.remainingTicks = Math.max(existing.remainingTicks, ticks);
			existing.totalTicks = Math.max(existing.totalTicks, existing.remainingTicks);
			existing.snapTicks = 0;
		}
	}

	public static boolean hitstopActive(int entityId) {
		HitstopState state = HITSTOPS.get(entityId);
		return state != null && state.remainingTicks > 0;
	}

	public static boolean hitstopActive(Entity entity) {
		return entity != null && hitstopActive(entity.getId());
	}

	/**
	 * Animation speed multiplier for active hitstop-eligible melee clips:
	 * {@code 0.0D} full freeze for {@code GH-EX_ATK_stage3/4} and Kinetic Sword
	 * slashes, {@code 0.15D} slow-mo for Thunder Hammer normal/EX1-2 and Veritas
	 * attacks, {@code 1.15D} during the 2-tick post-hitstop follow-through snap,
	 * and {@code 1.0D} otherwise.
	 */
	public static double hitstopSpeedMultiplier(Entity entity) {
		return hitstopSpeedMultiplier(entity, null);
	}

	public static double hitstopSpeedMultiplier(Entity entity,
			String animationName) {
		if (entity == null) {
			return 1.0D;
		}
		HitstopState state = HITSTOPS.get(entity.getId());
		if (state == null) {
			return 1.0D;
		}
		if (state.remainingTicks > 0) {
			if (TkGun.isKineticSwordHitstopAnimation(animationName)) {
				return state.totalTicks <= TkGun.KINETIC_SWORD_MULTI_LIGHT_HITSTOP_TICKS
						? TkGun.KINETIC_SWORD_MULTI_LIGHT_HITSTOP_SPEED
						: 0.0D;
			}
			if ("GH-EX_ATK_stage3/4".equals(animationName)) {
				return 0.0D;
			}
			return TkGun.HITSTOP_SLOW_SPEED;
		}
		if (state.snapTicks > 0) {
			if (TkGun.isKineticSwordHitstopAnimation(animationName)
					&& state.totalTicks <= TkGun.KINETIC_SWORD_MULTI_LIGHT_HITSTOP_TICKS) {
				return TkGun.KINETIC_SWORD_MULTI_LIGHT_SNAP_SPEED;
			}
			return TkGun.HITSTOP_SNAP_SPEED;
		}
		return 1.0D;
	}

	/** Subtle high-frequency impact vibration on the slowed/frozen weapon bone during hitstop. */
	public static float hitstopJitterRad(Entity entity, float tickDelta) {
		if (entity == null) {
			return 0.0F;
		}
		HitstopState state = HITSTOPS.get(entity.getId());
		if (state == null || state.remainingTicks <= 0 || state.totalTicks <= 0) {
			return 0.0F;
		}
		float remaining = Math.max(0.0F, state.remainingTicks - tickDelta);
		float decay = Math.min(1.0F, remaining / state.totalTicks);
		float elapsed = state.totalTicks - remaining;
		double amp = 0.0125D;
		if (entity instanceof PlayerEntity p) {
			if (TkGun.isThunderHammer(p)) {
				amp = 0.013D;
			} else if (TkGun.isKineticSword(p)) {
				amp = 0.0105D;
			}
		}
		return (float) (Math.sin(elapsed * 22.0F) * amp * (0.45D + 0.55D * decay));
	}

	private static void startCameraShake(int ticks, boolean critical) {
		startCameraShake(ticks, critical, 1.0F, false);
	}

	private static void startCameraShake(int ticks, boolean critical,
			float intensityScale, boolean verticalSlam) {
		float intensity = ticks <= 1 ? 0.3F : ticks <= 3 ? 0.6F : 1.0F;
		if (critical) {
			intensity *= 1.2F;
		}
		intensity *= Math.max(0.0F, intensityScale);
		cameraShake = new ShakeState(ticks + 1, ticks + 1, intensity, verticalSlam);
	}

	public static void tick() {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.world == null || client.player == null) {
			clear();
			return;
		}
		SlashHitClientState.tick();
		if (cameraShake != null && --cameraShake.remainingTicks <= 0) {
			cameraShake = null;
		}
		Iterator<Map.Entry<Integer, HitstopState>> it = HITSTOPS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<Integer, HitstopState> mapEntry = it.next();
			int eid = mapEntry.getKey();
			HitstopState state = mapEntry.getValue();
			GunClientState.Entry gun = GunClientState.get(eid);
			if (gun == null || gun.state != TkGun.State.MELEE
					|| gun.meleeReturning || gun.thunderHammerExHolding
					|| client.world.getEntityById(eid) == null) {
				it.remove();
				continue;
			}
			if (state.remainingTicks > 0) {
				state.remainingTicks--;
				if (state.remainingTicks <= 0) {
					state.snapTicks = TkGun.HITSTOP_SNAP_TICKS;
				}
			} else if (state.snapTicks > 0) {
				state.snapTicks--;
				if (state.snapTicks <= 0) {
					it.remove();
				}
			} else {
				it.remove();
			}
		}
		GunClientState.Entry entry = GunClientState.get(client.player.getId());
		if (entry != null && entry.state == TkGun.State.MELEE
				&& entry.thunderHammerExHolding
				&& TkGun.isThunderHammer(client.player)) {
			int stage = TkGun.thunderHammerExStage(entry.elapsed);
			if (lastHammerChargeStage > 0 && stage > lastHammerChargeStage
					&& cameraShake == null) {
				int joltTicks = stage >= 4 ? 3 : 2;
				float joltScale = switch (stage) {
					case 2 -> 0.22F;
					case 3 -> 0.36F;
					default -> 0.52F;
				};
				startCameraShake(joltTicks, false, joltScale, false);
			}
			lastHammerChargeStage = stage;
		} else {
			lastHammerChargeStage = 0;
		}
	}

	public static void applyCameraShake(MatrixStack matrices, float tickDelta) {
		if (cameraShake != null && cameraShake.remainingTicks > 0
				&& cameraShake.totalTicks > 0) {
			float progress = Math.max(0.0F,
					(cameraShake.remainingTicks - tickDelta)
							/ cameraShake.totalTicks);
			float magnitude = cameraShake.intensity * progress;
			float elapsed = cameraShake.totalTicks
					- cameraShake.remainingTicks + tickDelta;
			if (cameraShake.verticalSlam) {
				// Vertical heavy-slam impulse: sharp downward pitch jolt + damped rebound.
				float punchPhase = Math.min(1.0F, elapsed / 2.2F);
				float slamDown = (float) Math.sin(punchPhase * Math.PI)
						* cameraShake.intensity * 2.4F;
				float tremorX = (float) (Math.sin(elapsed * 11.0F) * magnitude * 0.95F);
				float shakeZ = (float) (Math.sin(elapsed * 8.0F) * magnitude * 0.38F);
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(slamDown + tremorX));
				matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(shakeZ));
			} else {
				float shakeX = (float) (Math.sin(elapsed * 7.0F)
						* magnitude * 0.45F);
				float shakeZ = (float) (Math.sin(elapsed * 9.0F)
						* magnitude * 0.65F);
				matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(shakeX));
				matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(shakeZ));
			}
		}
		applyThunderHammerChargeTremor(matrices, tickDelta);
	}

	private static void applyThunderHammerChargeTremor(
			MatrixStack matrices, float tickDelta) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.player == null) {
			return;
		}
		GunClientState.Entry entry = GunClientState.get(client.player.getId());
		if (entry == null || entry.state != TkGun.State.MELEE
				|| !entry.thunderHammerExHolding
				|| !TkGun.isThunderHammer(client.player)) {
			return;
		}
		int stage = TkGun.thunderHammerExStage(entry.elapsed);
		float chargeTicks = entry.elapsed + tickDelta;
		float amp = switch (stage) {
			case 1 -> 0.05F;
			case 2 -> 0.12F;
			case 3 -> 0.22F;
			default -> 0.35F;
		};
		float freq = 13.0F + stage * 3.5F;
		float tremorX = (float) Math.sin(chargeTicks * freq) * amp;
		float tremorZ = (float) Math.cos(chargeTicks * (freq * 1.27F)) * amp * 0.7F;
		matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(tremorX));
		matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(tremorZ));
	}

	public static void clear() {
		SlashHitClientState.clear();
		cameraShake = null;
		HITSTOPS.clear();
		lastHammerChargeStage = 0;
	}

	private static final class HitstopState {
		private int remainingTicks;
		private int totalTicks;
		private int snapTicks;

		private HitstopState(int remainingTicks, int totalTicks) {
			this.remainingTicks = remainingTicks;
			this.totalTicks = totalTicks;
		}
	}

	private static final class ShakeState {
		private int remainingTicks;
		private final int totalTicks;
		private final float intensity;
		private final boolean verticalSlam;

		private ShakeState(int remainingTicks, int totalTicks,
				float intensity, boolean verticalSlam) {
			this.remainingTicks = remainingTicks;
			this.totalTicks = totalTicks;
			this.intensity = intensity;
			this.verticalSlam = verticalSlam;
		}
	}
}
