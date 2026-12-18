package com.tk.gun.projectile;

import com.tk.gun.CombatTargeting;
import net.minecraft.entity.Entity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Shared swept projectile collision. Target boxes include one tick of entity
 * motion so fast-moving targets are not missed between server ticks.
 */
public final class ProjectileHitResolver {
	private static final double LOS_EPSILON = 0.05D;
	private static final double TARGET_MOTION_SEARCH_MARGIN = 1.0D;

	public record Hit(EntityHitResult entityHit, BlockHitResult blockHit,
			Vec3d position) {
		public boolean hitSomething() {
			return entityHit != null
					|| blockHit.getType() != HitResult.Type.MISS;
		}
	}

	private record Candidate(Entity entity, Vec3d point, double distance,
			Vec3d losTarget) {
	}

	public static Hit resolve(ServerWorld world, Entity source,
			Vec3d start, Vec3d direction, double range, double radius) {
		Vec3d end = start.add(direction.normalize().multiply(range));
		Box search = Box.from(start).stretch(end.subtract(start))
				.expand(radius + TARGET_MOTION_SEARCH_MARGIN);
		List<Entity> candidates = world.getOtherEntities(source, search,
				candidate -> validTarget(source, candidate));
		return resolve(world, source, start, end, radius, candidates);
	}

	public static Hit resolve(ServerWorld world, Entity source,
			Vec3d start, Vec3d end, double radius) {
		Box search = Box.from(start).stretch(end.subtract(start))
				.expand(radius + TARGET_MOTION_SEARCH_MARGIN);
		List<Entity> candidates = world.getOtherEntities(source, search,
				candidate -> validTarget(source, candidate));
		return resolve(world, source, start, end, radius, candidates);
	}

	public static Hit resolve(ServerWorld world, Entity source,
			Vec3d start, Vec3d end, double radius,
			Iterable<? extends Entity> candidates) {
		BlockHitResult block = world.raycast(new RaycastContext(start, end,
				RaycastContext.ShapeType.COLLIDER,
				RaycastContext.FluidHandling.NONE, source));
		double blockDistance = block.getType() == HitResult.Type.MISS
				? Double.MAX_VALUE : start.distanceTo(block.getPos());
		List<Candidate> intersections = raycastCandidates(
				source, start, end, radius, candidates);
		for (Candidate candidate : intersections) {
			if (candidate.distance() > blockDistance) {
				break;
			}
			if (!hasLineOfSight(world, source, start, candidate.losTarget())) {
				continue;
			}
			return new Hit(new EntityHitResult(candidate.entity(),
					candidate.point()), block, candidate.point());
		}
		if (block.getType() != HitResult.Type.MISS) {
			return new Hit(null, block, block.getPos());
		}
		return new Hit(null, block, end);
	}

	/**
	 * Returns every distinct entity intersected by the segment. Used by
	 * piercing visuals such as grapeshot without repeating the sweep code.
	 */
	public static List<EntityHitResult> raycastAll(Entity source,
			Vec3d start, Vec3d end, double margin,
			Iterable<? extends Entity> candidates) {
		List<Candidate> intersections = raycastCandidates(
				source, start, end, margin, candidates);
		List<EntityHitResult> result = new ArrayList<>(intersections.size());
		for (Candidate candidate : intersections) {
			result.add(new EntityHitResult(candidate.entity(),
					candidate.point()));
		}
		return result;
	}

	public static Box predictedBounds(Entity entity) {
		Box current = entity.getBoundingBox();
		Vec3d velocity = entity.getVelocity();
		return current.union(current.offset(
				velocity.x, velocity.y, velocity.z));
	}

	private static List<Candidate> raycastCandidates(Entity source,
			Vec3d start, Vec3d end, double radius,
			Iterable<? extends Entity> candidates) {
		Vec3d delta = end.subtract(start);
		double length = delta.length();
		if (length < 1.0E-6D) {
			return List.of();
		}
		Vec3d direction = delta.multiply(1.0D / length);
		double radiusSq = radius * radius;
		List<Candidate> result = new ArrayList<>();
		for (Entity candidate : candidates) {
			if (!validTarget(source, candidate)) {
				continue;
			}
			Box bounds = predictedBounds(candidate);
			if (bounds.contains(start)) {
				result.add(new Candidate(candidate, start, 0.0D, start));
				continue;
			}
			java.util.Optional<Vec3d> direct = bounds.raycast(start, end);
			if (direct.isPresent()) {
				Vec3d point = direct.get();
				result.add(new Candidate(candidate, point,
						start.distanceTo(point), point));
				continue;
			}
			if (radius <= 0.0D) {
				continue;
			}
			Vec3d center = bounds.getCenter();
			double along = center.subtract(start).dotProduct(direction);
			if (along < -radius || along > length + radius) {
				continue;
			}
			double clampedAlong = Math.max(0.0D, Math.min(length, along));
			Vec3d closest = start.add(direction.multiply(clampedAlong));
			double dx = Math.max(Math.max(bounds.minX - closest.x, 0.0D),
					closest.x - bounds.maxX);
			double dy = Math.max(Math.max(bounds.minY - closest.y, 0.0D),
					closest.y - bounds.maxY);
			double dz = Math.max(Math.max(bounds.minZ - closest.z, 0.0D),
					closest.z - bounds.maxZ);
			if (dx * dx + dy * dy + dz * dz > radiusSq) {
				continue;
			}
			Vec3d clampedPoint = new Vec3d(
					Math.max(bounds.minX, Math.min(bounds.maxX, closest.x)),
					Math.max(bounds.minY, Math.min(bounds.maxY, closest.y)),
					Math.max(bounds.minZ, Math.min(bounds.maxZ, closest.z)));
			result.add(new Candidate(candidate, clampedPoint, clampedAlong,
					clampedPoint));
		}
		result.sort(Comparator.comparingDouble(Candidate::distance));
		return result;
	}

	private static boolean hasLineOfSight(ServerWorld world, Entity source,
			Vec3d start, Vec3d center) {
		BlockHitResult obstruction = world.raycast(new RaycastContext(
				start, center, RaycastContext.ShapeType.COLLIDER,
				RaycastContext.FluidHandling.NONE, source));
		return obstruction.getType() == HitResult.Type.MISS
				|| start.distanceTo(obstruction.getPos())
						>= start.distanceTo(center) - LOS_EPSILON;
	}

	private static boolean validTarget(Entity source, Entity candidate) {
		return candidate != source && candidate.isAlive()
				&& !candidate.isSpectator() && candidate.canHit()
				&& candidate.isAttackable()
				&& CombatTargeting.isTargetable(candidate)
				&& !CombatTargeting.isFriendlyTo(candidate, source);
	}

	private ProjectileHitResolver() {
	}
}
