package com.tk.gun.entity;

import com.tk.gun.CombatTargeting;
import com.tk.gun.TkGun;
import com.tk.gun.TkGunParticles;
import com.tk.gun.TkGunServer;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.List;
import java.util.Set;

/**
 * Shared collision cache, flat-wave damage sweep, and hit-sound coalescing for
 * one Thermal Wave ({@code 热流弹}, formerly grapeshot) shot.
 *
 * <p>The damage volume is a flat horizontal slab aligned with {@code (forward,
 * right, up)} matching {@code 热流弹.bbmodel} extended 2 blocks on each lateral
 * side ({@link TkGun#GRAPESHOT_FLAT_HALF_WIDTH}), with damage ramping linearly
 * from {@code 0.5x} at muzzle to {@code 1.0x} at max range.</p>
 */
public final class GrapeshotVolley {
	private final int ownerId;
	private final Vec3d muzzle;
	private final Vec3d forward;
	private final Vec3d right;
	private final Vec3d up;
	private final double effectiveRange;
	private final double travelRange;
	private final float shotDamage;
	private final boolean clearInvuln;
	private final Box searchBox;
	private long candidateTick = Long.MIN_VALUE;
	private long soundTick = Long.MIN_VALUE;
	private List<Entity> candidates = List.of();

	public GrapeshotVolley(int ownerId, Vec3d muzzle, Vec3d forward,
						   Vec3d right, Vec3d up,
						   double effectiveRange, double travelRange,
						   float shotDamage, boolean clearInvuln) {
		this.ownerId = ownerId;
		this.muzzle = muzzle;
		this.forward = forward;
		this.right = right;
		this.up = up;
		this.effectiveRange = Math.max(0.5D, effectiveRange);
		this.travelRange = Math.max(0.0D, travelRange);
		this.shotDamage = shotDamage;
		this.clearInvuln = clearInvuln;

		Vec3d end = muzzle.add(forward.multiply(this.travelRange));
		double pad = TkGun.GRAPESHOT_FLAT_HALF_WIDTH + 1.5D;
		this.searchBox = new Box(
				Math.min(muzzle.x, end.x) - pad, Math.min(muzzle.y, end.y) - pad,
				Math.min(muzzle.z, end.z) - pad, Math.max(muzzle.x, end.x) + pad,
				Math.max(muzzle.y, end.y) + pad, Math.max(muzzle.z, end.z) + pad);
	}

	public List<Entity> candidates(ServerWorld world) {
		long now = world.getTime();
		if (candidateTick != now) {
			candidateTick = now;
			candidates = world.getEntitiesByClass(Entity.class, searchBox,
					e -> e.getId() != ownerId && e.isAlive() && !e.isSpectator()
							&& e.canHit() && CombatTargeting.isTargetable(e));
		}
		return candidates;
	}

	/**
	 * Sweeps the flat thermal-wave OBB across {@code [fromAlong, toAlong]} along
	 * {@code forward}, dealing distance-increasing damage once per target.
	 */
	public void applyFlatSweep(ServerWorld world, double fromAlong, double toAlong,
							   Set<Integer> touchedIds) {
		ServerPlayerEntity owner = world.getEntityById(ownerId) instanceof ServerPlayerEntity player
				? player : null;
		double minAlong = Math.max(0.0D, Math.min(fromAlong, toAlong));
		double maxAlong = Math.min(travelRange, Math.max(fromAlong, toAlong));
		double halfW = TkGun.GRAPESHOT_FLAT_HALF_WIDTH;
		double halfH = TkGun.GRAPESHOT_FLAT_HALF_HEIGHT;
		for (Entity target : candidates(world)) {
			if (touchedIds.contains(target.getId())) {
				continue;
			}
			Box box = target.getBoundingBox();
			Vec3d center = box.getCenter();
			Vec3d rel = center.subtract(muzzle);
			double sx = box.getLengthX() * 0.5D;
			double sy = box.getLengthY() * 0.5D;
			double sz = box.getLengthZ() * 0.5D;

			double along = rel.dotProduct(forward);
			double projFwd = sx * Math.abs(forward.x)
					+ sy * Math.abs(forward.y)
					+ sz * Math.abs(forward.z);
			if (along + projFwd < minAlong || along - projFwd > maxAlong
					|| along + projFwd < 0.0D || along - projFwd > travelRange) {
				continue;
			}

			double lateral = Math.abs(rel.dotProduct(right));
			double projRight = sx * Math.abs(right.x)
					+ sy * Math.abs(right.y)
					+ sz * Math.abs(right.z);
			if (lateral > halfW + projRight) {
				continue;
			}

			double vertical = Math.abs(rel.dotProduct(up));
			double projUp = sx * Math.abs(up.x)
					+ sy * Math.abs(up.y)
					+ sz * Math.abs(up.z);
			if (vertical > halfH + projUp) {
				continue;
			}

			if (!touchedIds.add(target.getId())) {
				continue;
			}
			double clampedAlong = MathHelper.clamp(along, 0.0D, effectiveRange);
			double progress = clampedAlong / effectiveRange;
			boolean alreadyPlasmaBurning = target instanceof LivingEntity livingTarget
					&& com.tk.gun.PlasmaBurnService.isBurning(livingTarget);
			// Normal target: 0.5x -> 1.0x (3 -> 6);
			// Already plasma-burning target: directly 1.0x (6) at close range,
			// ramping to max damage 3.0x (18) at the tail of flight (rounded up).
			double dmgScale = alreadyPlasmaBurning
					? (1.0D + (TkGun.PLASMA_BURNING_MAX_MULTIPLIER - 1.0D) * progress)
					: (TkGun.GRAPESHOT_MIN_DAMAGE_MULTIPLIER
							+ (1.0D - TkGun.GRAPESHOT_MIN_DAMAGE_MULTIPLIER) * progress);
			float damage = (float) Math.ceil(shotDamage * dmgScale - 1.0E-5D);

			if (owner != null) {
				if (target instanceof LivingEntity living) {
					if (clearInvuln) {
						living.timeUntilRegen = 0;
					}
					boolean hurt = living.damage(
							TkGunServer.gunDamageSource(owner), damage);
					com.tk.gun.PlasmaBurnService.ignite(living, owner);
					if (hurt) {
						Vec3d push = forward.add(right.multiply(
								rel.dotProduct(right) >= 0.0D ? 0.25D : -0.25D));
						if (push.horizontalLengthSquared() > 1.0E-6D) {
							living.takeKnockback(0.35D, -push.x, -push.z);
						}
					}
				} else {
					target.damage(TkGunServer.gunDamageSource(owner), damage);
				}
			}
			TkGunServer.broadcastProjectileImpactFx(world, owner, center,
					com.tk.gun.net.ProjectileImpactFxPayload.Kind
							.GRAPESHOT_IMPACT);
			playMergedHitSound(world, center);
		}
	}

	public void playMergedHitSound(ServerWorld world, Vec3d pos) {
		long now = world.getTime();
		if (soundTick == now) {
			return;
		}
		soundTick = now;
		float pitch = 0.92F + world.getRandom().nextFloat() * 0.16F;
		ServerPlayerEntity owner = world.getEntityById(ownerId) instanceof ServerPlayerEntity player
				? player : null;
		world.playSound(owner, net.minecraft.util.math.BlockPos.ofFloored(pos),
				net.minecraft.sound.SoundEvent.of(TkGun.SND_GRAPESHOT_HIT),
				net.minecraft.sound.SoundCategory.PLAYERS, 0.45F, pitch);
		if (owner != null) {
			TkGunServer.sendHitConfirmation(owner, true,
					TkGun.SND_GRAPESHOT_HIT, 0.75F, pitch);
		}
	}

	public void notifyDamageHit(ServerWorld world, ServerPlayerEntity owner) {
		if (owner == null) {
			return;
		}
		long now = world.getTime();
		if (soundTick == now) {
			return;
		}
		soundTick = now;
		float pitch = 0.92F + world.getRandom().nextFloat() * 0.16F;
		TkGunServer.sendHitConfirmation(owner, true,
				TkGun.SND_GRAPESHOT_HIT, 0.75F, pitch);
	}
}
