package com.tk.gun.client;

import com.tk.gun.TkGun;
import com.tk.gun.TkGunParticles;
import com.tk.gun.client.rig.BowgunRigRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.particle.ParticleUtil;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Player-scoped bridge from authored Hammer particle keyframes to client
 * effects. The deduplication entry is keyed by the owning player's UUID so
 * other players' rigs can never consume or replace this state.
 */
public final class ThunderHammerParticleEvents {
	private record LastEvent(long worldTick, String effect, String locator) {
	}

	private static final Map<UUID, LastEvent> LAST_EVENTS =
			new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_GROUND_DUST =
			new ConcurrentHashMap<>();
	private static final Map<Integer, Long> PENDING_STAGE34_IMPACT =
			new ConcurrentHashMap<>();
	private static final Map<Integer, Long> DEFERRED_STAGE34_IMPACT =
			new ConcurrentHashMap<>();
	private static final Map<Integer, Long> STAGE34_IMPACT_REACHED =
			new ConcurrentHashMap<>();
	private static final long GROUND_DUST_REPEAT_TICKS = 5L;
	private static final long STAGE34_HITSTOP_WINDOW_TICKS = 10L;
	/** Local first-person calibration: compact & translucent to keep center view clear. */
	private static final float FP_THUNDER_SCALE = 1.05F;
	private static final float FP_THUNDER_ALPHA = 0.55F;
	private static final float FP_CHARGE_THUNDER_SCALE = 1.35F;
	private static final float FP_CHARGE_THUNDER_ALPHA = 0.48F;
	private static final float FP_SLAM_THUNDER_SCALE = 6.5F;
	private static final float FP_SLAM_THUNDER_ALPHA = 0.62F;
	private static final float FP_CONVERGE_SCALE = 0.40F;
	private static final float FP_CONVERGE_2_SCALE = 0.42F;
	private static final float FP_CONVERGE_ALPHA = 0.48F;

	private static boolean isLocalFirstPerson(PlayerEntity player) {
		MinecraftClient client = MinecraftClient.getInstance();
		return client != null && client.player == player
				&& client.options.getPerspective().isFirstPerson();
	}

	public static boolean play(PlayerEntity player, String effect,
			String locator) {
		String key = effect == null ? "" : effect.trim();
		if (player == null || player.getWorld() == null
				|| !TkGun.isThunderHammer(player)) {
			return false;
		}
		String marker = locator == null || locator.isBlank()
				? "effects" : locator.trim();
		if (!"thunder".equals(key)
				&& !"thunder_big".equals(key)
				&& !"energy_converge".equals(key)
				&& !"energy_converge_2".equals(key)
				&& !"energy_xplo".equals(key)
				&& !"skill_spark".equals(key)) {
			return false;
		}
		long now = player.getWorld().getTime();
		LastEvent previous = LAST_EVENTS.get(player.getUuid());
		if (previous != null && previous.worldTick() == now
				&& previous.effect().equals(key)
				&& previous.locator().equals(marker)) {
			return true;
		}
		LAST_EVENTS.put(player.getUuid(), new LastEvent(now, key, marker));
		Vec3d position = resolvePosition(player, key, marker);
		boolean localFirstPerson = isLocalFirstPerson(player);
		ClientWorld clientWorld = player.getWorld() instanceof ClientWorld cw
				? cw : null;
		switch (key) {
			case "thunder" -> {
				if (!localFirstPerson || !ThunderParticle.spawnCustom(
						clientWorld, position,
						FP_THUNDER_SCALE, FP_THUNDER_ALPHA)) {
					player.getWorld().addParticle(
							TkGunParticles.THUNDER,
							position.x, position.y, position.z,
							0.0D, 0.0D, 0.0D);
				}
			}
			case "thunder_big" -> {
				boolean chargeLocator = "EFFECT_1".equals(marker)
						|| "EFFECT_2".equals(marker);
				if (!chargeLocator && "effects".equals(marker)) {
					if (MeleeImpactClientState.hitstopActive(player)) {
						// Defer ground-slam VFX until stage 3/4 hitstop finishes and
						// the hammer actually reaches the ground.
						DEFERRED_STAGE34_IMPACT.put(player.getId(), now);
						return true;
					}
					STAGE34_IMPACT_REACHED.put(player.getId(), now);
					if (localFirstPerson) {
						// In first-person, BowgunRigRenderer hides the local third-person
						// rig and the FPA item renderer is in camera-local space. Compute
						// the ground impact directly ahead of the player at the authored
						// hammer slam distance so it always matches the server strike.
						emitStage34GroundImpact(player, now,
								resolveFirstPersonSlamPosition(player));
						return true;
					}
					// In third-person, defer until this exact render frame finishes
					// updating the "effects" bone world position after super.renderRecursively.
					PENDING_STAGE34_IMPACT.put(player.getId(), now);
					return true;
				}
				boolean spawnedCustom = false;
				if (localFirstPerson) {
					spawnedCustom = chargeLocator
							? ThunderBigChargeParticle.spawnCustom(
									clientWorld, position,
									FP_CHARGE_THUNDER_SCALE,
									FP_CHARGE_THUNDER_ALPHA)
							: ThunderBigParticle.spawnCustom(
									clientWorld, position,
									FP_SLAM_THUNDER_SCALE,
									FP_SLAM_THUNDER_ALPHA);
				}
				if (!spawnedCustom) {
					player.getWorld().addParticle(
							chargeLocator
									? TkGunParticles.THUNDER_BIG_CHARGE
									: TkGunParticles.THUNDER_BIG,
							position.x, position.y, position.z,
							0.0D, 0.0D, 0.0D);
				}
				// Stage 3/4 uses one authored ground impact, independent of
				// entities struck while the launched targets travel.
				if (!chargeLocator
						&& claimGroundDust(player, now)
						&& clientWorld != null) {
					RoundAttackClientState.spawnFixed(player, position,
							"GH-EX_ATK_stage3/4");
					ParticleUtil.spawnSmashAttackParticles(clientWorld,
							groundBlockPos(clientWorld, position), 750);
				}
			}
			case "energy_converge" -> {
				float scale = localFirstPerson ? FP_CONVERGE_SCALE : 1.0F;
				float alpha = localFirstPerson ? FP_CONVERGE_ALPHA : 1.0F;
				if (!EnergyParticle.spawnAttached(
						player, position, marker, scale, alpha)) {
					player.getWorld().addParticle(
							TkGunParticles.ENERGY_CONVERGE,
							position.x, position.y, position.z,
							0.0D, 0.0D, 0.0D);
				}
			}
			case "energy_converge_2" -> {
				float scale = localFirstPerson ? FP_CONVERGE_2_SCALE : 1.0F;
				float alpha = localFirstPerson ? FP_CONVERGE_ALPHA : 1.0F;
				if (!GolemEnergyParticle.spawnAttachedToPlayer(
						player, position, marker, scale, alpha)) {
					player.getWorld().addParticle(
							TkGunParticles.GOLEM_ENERGY_CONVERGE_2,
							position.x, position.y, position.z,
							player.getId(), scale, 0.0D);
				}
			}
			case "energy_xplo" -> player.getWorld().addParticle(
					TkGunParticles.ENERGY_XPLO,
					position.x, position.y, position.z,
					0.0D, 0.0D, 0.0D);
			case "skill_spark" -> {
				if (!SkillSparkParticle.spawnAttached(player, position,
						marker, ThunderHammerFirstPersonState
								.animationName())) {
					player.getWorld().addParticle(
							TkGunParticles.SKILL_SPARK,
							position.x, position.y, position.z,
							0.0D, 0.0D, 0.0D);
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	/**
	 * Flushes a deferred stage 3/4 ground impact immediately after the current
	 * frame resolves the live world position of the hammer's {@code effects} bone.
	 */
	public static void onEffectsLocatorUpdated(PlayerEntity player,
			Vec3d effectsWorldPos) {
		if (player == null || effectsWorldPos == null
				|| player.getWorld() == null) {
			return;
		}
		Long queuedTick = PENDING_STAGE34_IMPACT.remove(player.getId());
		if (queuedTick == null) {
			return;
		}
		long now = player.getWorld().getTime();
		if (Math.abs(now - queuedTick) > 2L) {
			return;
		}
		emitStage34GroundImpact(player, now,
				snapToGround(player, effectsWorldPos));
	}

	/**
	 * True once GH-EX_ATK_stage3/4 has actually reached its ground-impact
	 * keyframe, preventing hitstop from freezing the hammer mid-air before contact.
	 */
	public static boolean isStage34ImpactReached(PlayerEntity player) {
		if (player == null || player.getWorld() == null) {
			return false;
		}
		Long reached = STAGE34_IMPACT_REACHED.get(player.getId());
		if (reached == null) {
			return false;
		}
		long age = player.getWorld().getTime() - reached;
		return age >= 0L && age <= STAGE34_HITSTOP_WINDOW_TICKS;
	}

	/**
	 * Emits the Veritas ATK_EX-Strike final ground slam FX anchored directly at
	 * the player's ground landing spot (same thunder_big + round_attack + smash
	 * dust pillar combo as Thunder Hammer).
	 */
	public static void emitVeritasExGroundImpact(PlayerEntity player,
			Vec3d rawPosition) {
		if (player == null || !(player.getWorld() instanceof ClientWorld world)) {
			return;
		}
		long now = world.getTime();
		if (!claimGroundDust(player, now)) {
			return;
		}
		Vec3d landingPos = player.getPos();
		Vec3d impactPos = snapToGround(player, landingPos);
		world.addParticle(
				TkGunParticles.THUNDER_BIG,
				impactPos.x, impactPos.y, impactPos.z,
				0.0D, 0.0D, 0.0D);
		RoundAttackClientState.spawnFixed(player, impactPos, "ATK_EX-Strike");
		ParticleUtil.spawnSmashAttackParticles(world,
				groundBlockPos(world, impactPos), 750);
	}

	private static void emitStage34GroundImpact(PlayerEntity player, long now,
			Vec3d impactPos) {
		STAGE34_IMPACT_REACHED.put(player.getId(), now);
		if (claimGroundDust(player, now)
				&& player.getWorld() instanceof ClientWorld world) {
			if (!isLocalFirstPerson(player)
					|| !ThunderBigParticle.spawnCustom(world, impactPos,
							FP_SLAM_THUNDER_SCALE, FP_SLAM_THUNDER_ALPHA)) {
				world.addParticle(
						TkGunParticles.THUNDER_BIG,
						impactPos.x, impactPos.y, impactPos.z,
						0.0D, 0.0D, 0.0D);
			}
			RoundAttackClientState.spawnFixed(player, impactPos,
					"GH-EX_ATK_stage3/4");
			ParticleUtil.spawnSmashAttackParticles(world,
					groundBlockPos(world, impactPos), 750);
		}
	}

	private static Vec3d resolveFirstPersonSlamPosition(PlayerEntity player) {
		double yawRad = Math.toRadians(player.getYaw());
		double forwardX = -Math.sin(yawRad);
		double forwardZ = Math.cos(yawRad);
		Vec3d raw = player.getPos().add(
				forwardX * TkGun.THUNDER_HAMMER_EX_STAGE34_FORWARD_OFFSET,
				0.25D,
				forwardZ * TkGun.THUNDER_HAMMER_EX_STAGE34_FORWARD_OFFSET);
		return snapToGround(player, raw);
	}

	/**
	 * Flushes any stage 3/4 ground-slam VFX that fired while hitstop was still
	 * active, emitting it on the first tick after hitstop releases and the hammer
	 * finishes landing on the ground.
	 */
	public static void tick() {
		if (DEFERRED_STAGE34_IMPACT.isEmpty()) {
			return;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.world == null) {
			DEFERRED_STAGE34_IMPACT.clear();
			return;
		}
		long now = client.world.getTime();
		var iterator = DEFERRED_STAGE34_IMPACT.entrySet().iterator();
		while (iterator.hasNext()) {
			var entry = iterator.next();
			int playerId = entry.getKey();
			if (now - entry.getValue() > 20L) {
				iterator.remove();
				continue;
			}
			if (MeleeImpactClientState.hitstopActive(playerId)) {
				continue;
			}
			iterator.remove();
			var entity = client.world.getEntityById(playerId);
			if (!(entity instanceof PlayerEntity player)) {
				continue;
			}
			STAGE34_IMPACT_REACHED.put(playerId, now);
			if (isLocalFirstPerson(player)) {
				emitStage34GroundImpact(player, now,
						resolveFirstPersonSlamPosition(player));
			} else {
				PENDING_STAGE34_IMPACT.put(playerId, now);
			}
		}
	}

	public static void clear() {
		LAST_EVENTS.clear();
		LAST_GROUND_DUST.clear();
		PENDING_STAGE34_IMPACT.clear();
		DEFERRED_STAGE34_IMPACT.clear();
		STAGE34_IMPACT_REACHED.clear();
		EnergyParticle.clearAllAttached();
		GolemEnergyParticle.clearAllAttached();
	}

	/** Stops every converge particle currently attached to this player. */
	public static void clearConverge(PlayerEntity player) {
		if (player == null) {
			return;
		}
		EnergyParticle.clearAttached(player.getId());
		GolemEnergyParticle.clearAttached(player.getId());
		LAST_EVENTS.remove(player.getUuid());
		LAST_GROUND_DUST.remove(player.getUuid());
		PENDING_STAGE34_IMPACT.remove(player.getId());
		DEFERRED_STAGE34_IMPACT.remove(player.getId());
		STAGE34_IMPACT_REACHED.remove(player.getId());
	}

	/**
	 * First-person and third-person render paths can observe the same authored
	 * keyframe one tick apart. Keep the world impact single-shot per attack
	 * while still allowing the next stage, roughly one second later.
	 */
	private static boolean claimGroundDust(PlayerEntity player, long now) {
		Long previous = LAST_GROUND_DUST.put(player.getUuid(), now);
		return previous == null
				|| now - previous > GROUND_DUST_REPEAT_TICKS;
	}

	/**
	 * A raycast hit lies exactly on a collision surface. Flooring it directly
	 * commonly selects the air block above the ground, whose DUST_PILLAR has
	 * no visible block texture. Step just below the surface and fall back one
	 * block if the selected position is still air.
	 */
	private static BlockPos groundBlockPos(ClientWorld world,
			Vec3d position) {
		BlockPos pos = BlockPos.ofFloored(position.x,
				position.y - 0.01D, position.z);
		return world.getBlockState(pos).isAir() ? pos.down() : pos;
	}

	private static Vec3d resolvePosition(PlayerEntity player,
			String effect, String locator) {
		int playerId = player.getId();
		Vec3d position = BowgunRigRenderer.authoredEffectPosition(
				playerId, locator);
		if (position != null) {
			if ("thunder_big".equals(effect)
					&& "effects".equals(locator)) {
				return snapToGround(player, position);
			}
			return position;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		double partialTick = client.world == null ? 1.0D
				: client.getRenderTickCounter().getTickDelta(false);
		Vec3d forward = player.getRotationVec((float) partialTick);
		if (isLocalFirstPerson(player)) {
			// Place fallback off-center toward the main-hand hammer head instead
			// of directly over the center crosshair.
			var camera = client.gameRenderer.getCamera();
			org.joml.Vector3f right = camera.getRotation().transform(
					new org.joml.Vector3f(1.0F, 0.0F, 0.0F));
			org.joml.Vector3f up = camera.getRotation().transform(
					new org.joml.Vector3f(0.0F, 1.0F, 0.0F));
			double handSign = player.getMainArm() == net.minecraft.util.Arm.LEFT
					? -1.0D : 1.0D;
			return camera.getPos()
					.add(forward.multiply(1.15D))
					.add(right.x * 0.45D * handSign,
							right.y * 0.45D * handSign,
							right.z * 0.45D * handSign)
					.add(-up.x * 0.25D, -up.y * 0.25D, -up.z * 0.25D);
		}
		return player.getEyePos().add(forward.multiply(0.75D));
	}

	private static Vec3d snapToGround(PlayerEntity player, Vec3d position) {
		Vec3d end = position.subtract(0.0D, 8.0D, 0.0D);
		BlockHitResult hit = player.getWorld().raycast(
				new RaycastContext(
						position.add(0.0D, 1.0D, 0.0D),
						end, RaycastContext.ShapeType.COLLIDER,
						RaycastContext.FluidHandling.NONE,
						player));
		return hit.getType() == HitResult.Type.BLOCK ? hit.getPos() : position;
	}

	private ThunderHammerParticleEvents() {
	}
}
