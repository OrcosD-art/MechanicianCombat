package com.tk.gun.entity;

import com.tk.gun.CombatTargeting;
import com.tk.gun.TkGun;
import com.tk.gun.projectile.ProjectileHitResolver;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * **看得见的那颗子弹**（`mechaniciancombat:bullet`）—— 2026-10-15 用户："里面给了那个 bullet 的那个子弹模型，
 * 你用这个去代表那个弹丸，就射出去的那个"。
 *
 * <p>⚠️ 它**不负责伤害**：伤害/命中爆裂还是服务端那条 hitscan（瞬时、权威，见
 * {@code TkGunServer#fireOnce}）。这个实体只是"画面上从枪口飞出去的那颗子弹"：
 * 出生时给一个方向 + 要飞多远（= 落点距离），飞到就自己消失。
 *
 * <p>所以它 ①不用碰撞（`noClip`）、②不受重力（每 tick 自己推进位置）、
 * ③不改任何游戏状态（`isSpectator`/无敌对 AI 无影响，只是画个贴图，
 * 见 {@code client/entity/BulletRenderer}）。
 */
public class BulletEntity extends Entity {
	public static final int STYLE_TRAIL = 0;
	public static final int STYLE_EXPLOSIVE = 1;
	public static final int STYLE_CUTTING = 2;
	/** 幽匿弹：播放素材 `粒子/幽匿弹/sonic_bullet.ase` 的 6 帧飞行弹头。 */
	public static final int STYLE_SCULK = 3;
	public static final int STYLE_GRAPESHOT = 4;
	public static final int STYLE_ROSE_QUARTZ = 5;
	public static final int STYLE_MORTAR_SHELL = 6;
	private static final int ROSE_TARGET_SCAN_INTERVAL = 3;
	private static final int ROSE_LINE_OF_SIGHT_INTERVAL = 2;
	private static final int ROSE_MAX_LINE_OF_SIGHT_CHECKS = 3;
	private static final TrackedData<Integer> STYLE =
			DataTracker.registerData(BulletEntity.class, TrackedDataHandlerRegistry.INTEGER);
	private static final TrackedData<Float> FLIGHT_RANGE =
			DataTracker.registerData(BulletEntity.class, TrackedDataHandlerRegistry.FLOAT);
	/** 已经飞了几 tick（到 {@link TkGun#BULLET_MAX_TICKS} 兜底自毁） */
	private int age;
	/** 还要飞多远（格）：出生时算好，飞够就消失 */
	private double remaining;
	private Runnable impactAction;
	private GuidedImpactHandler guidedImpactAction;
	private int ownerId = -1;
	private double guidanceRadius;
	private boolean dynamicCollision;
	private double dynamicHitRadius;
	private int roseTargetId = -1;
	private int roseTargetScanAt;
	private int roseLineOfSightAt;
	private boolean roseTargetHighlighted;
	private boolean roseTracking;
	private int roseLockCandidateId = -1;
	private int roseLockConfirmAt;
	private final Set<Integer> grapeshotTouchedEntities = new HashSet<>();
	private double grapeshotTravelled;
	private GrapeshotVolley grapeshotVolley;
	private Vec3d visualSteerDirection;
	private int visualSteerTicks;
	private boolean mortarBallistic;
	private Vec3d mortarTargetPos;
	private Vec3d clientPrevVelocity = Vec3d.ZERO;
	private Vec3d clientLastMotion = Vec3d.ZERO;
	private Vec3d clientSpawnPos;

	@FunctionalInterface
	public interface GuidedImpactHandler {
		void impact(Entity target, Vec3d hitPos, Vec3d direction);
	}

	public BulletEntity(EntityType<? extends BulletEntity> type, World world) {
		super(type, world);
		this.noClip = true;
	}

	/** 出膛：方向（单位向量）+ 落点距离。 */
	public void launch(Vec3d dir, double distance) {
		launch(dir, distance, TkGun.BULLET_SPEED);
	}

	public void launch(Vec3d dir, double distance, double speed) {
		Vec3d d = dir.lengthSquared() < 1.0E-6D ? new Vec3d(0.0D, 0.0D, 1.0D) : dir.normalize();
		setVelocity(d.multiply(speed));
		remaining = Math.max(0.0D, distance);
		dataTracker.set(FLIGHT_RANGE, (float) remaining);
		grapeshotTravelled = 0.0D;
		visualSteerDirection = null;
		visualSteerTicks = 0;
		prevX = getX();
		prevY = getY();
		prevZ = getZ();
	}

	/** Visible-only direction blend; server hitscan damage has already been resolved. */
	public void steerVisualDirection(Vec3d direction, int ticks) {
		if (direction == null || direction.lengthSquared() < 1.0E-6D
				|| ticks <= 0) {
			visualSteerDirection = null;
			visualSteerTicks = 0;
			return;
		}
		visualSteerDirection = direction.normalize();
		visualSteerTicks = ticks;
	}

	public void setBulletStyle(int style) {
		dataTracker.set(STYLE, style);
	}

	public int bulletStyle() {
		return dataTracker.get(STYLE);
	}

	public void setImpactAction(Runnable impactAction) {
		this.impactAction = impactAction;
	}

	public void configureGuidance(Entity owner, double radius) {
		ownerId = owner == null ? -1 : owner.getId();
		guidanceRadius = Math.max(0.0D, radius);
	}

	public void configureDynamicCollision(Entity owner, double hitRadius,
										  GuidedImpactHandler action) {
		this.ownerId = owner == null ? -1 : owner.getId();
		this.dynamicCollision = true;
		this.dynamicHitRadius = Math.max(0.0D, hitRadius);
		this.guidedImpactAction = action;
	}

	public void setGuidedImpactAction(GuidedImpactHandler action) {
		guidedImpactAction = action;
	}

	public void setGrapeshotVolley(GrapeshotVolley volley) {
		this.grapeshotVolley = volley;
	}

	/** Point-blank sweep on spawn tick so targets touching the muzzle take damage immediately. */
	public void sweepGrapeshotInitial(ServerWorld world) {
		if (grapeshotVolley != null) {
			grapeshotVolley.applyFlatSweep(world, 0.0D, 0.35D, grapeshotTouchedEntities);
		}
	}

	public float flightRange() {
		return dataTracker.get(FLIGHT_RANGE);
	}

	/** Smooth direction vector for orienting the flat 3D thermal wave model. */
	public Vec3d thermalWaveDirection(float tickDelta) {
		Vec3d v = getVelocity();
		if (v.lengthSquared() > 1.0E-5D) {
			return v.normalize();
		}
		if (clientLastMotion.lengthSquared() > 1.0E-6D) {
			return clientLastMotion.normalize();
		}
		return new Vec3d(0.0D, 0.0D, 1.0D);
	}

	/**
	 * Opacity in {@code [0, 1]} for the thermal wave model: opaque across the
	 * main flight, then smoothly fading to transparent across the tail segment.
	 */
	public float thermalWaveAlpha(float tickDelta) {
		float range = flightRange();
		float progress;
		if (range > 0.25F) {
			if (clientSpawnPos == null) {
				clientSpawnPos = new Vec3d(prevX, prevY, prevZ);
			}
			double rx = net.minecraft.util.math.MathHelper.lerp(tickDelta, prevX, getX());
			double ry = net.minecraft.util.math.MathHelper.lerp(tickDelta, prevY, getY());
			double rz = net.minecraft.util.math.MathHelper.lerp(tickDelta, prevZ, getZ());
			double dist = clientSpawnPos.distanceTo(new Vec3d(rx, ry, rz));
			progress = net.minecraft.util.math.MathHelper.clamp((float) (dist / range), 0.0F, 1.0F);
		} else {
			float totalTicks = Math.max(2.0F, TkGun.GRAPESHOT_FLIGHT_TICKS);
			progress = net.minecraft.util.math.MathHelper.clamp((age + tickDelta) / totalTicks, 0.0F, 1.0F);
		}
		float start = TkGun.GRAPESHOT_FADE_START_PROGRESS;
		if (progress <= start) {
			return 1.0F;
		}
		float fade = net.minecraft.util.math.MathHelper.clamp(
				1.0F - (progress - start) / (1.0F - start), 0.0F, 1.0F);
		return fade * fade;
	}

	/** Configures this projectile for curved mortar arc flight with ~5m airburst. */
	public void configureMortar(Entity owner, Vec3d launchVelocity,
								Vec3d targetPos,
								GuidedImpactHandler handler) {
		this.mortarBallistic = true;
		this.mortarTargetPos = targetPos;
		this.ownerId = owner == null ? -1 : owner.getId();
		this.guidedImpactAction = handler;
		setBulletStyle(STYLE_MORTAR_SHELL);
		setVelocity(launchVelocity);
		this.remaining = 1000.0D;
		this.grapeshotTravelled = 0.0D;
		this.visualSteerDirection = null;
		this.visualSteerTicks = 0;
		this.prevX = getX();
		this.prevY = getY();
		this.prevZ = getZ();
		this.velocityModified = true;
	}

	/** Smooth parabolic tangent vector for aligning the mortar shell model. */
	public Vec3d mortarTangent(float tickDelta) {
		Vec3d v = getVelocity();
		if (v.lengthSquared() > 1.0E-5D) {
			if (clientPrevVelocity.lengthSquared() > 1.0E-5D) {
				Vec3d lerped = clientPrevVelocity.lerp(v,
						net.minecraft.util.math.MathHelper.clamp(tickDelta, 0.0F, 1.0F));
				if (lerped.lengthSquared() > 1.0E-6D) {
					return lerped.normalize();
				}
			}
			return v.normalize();
		}
		Vec3d delta = new Vec3d(getX() - prevX, getY() - prevY, getZ() - prevZ);
		if (delta.lengthSquared() > 1.0E-6D) {
			return delta.normalize();
		}
		if (clientLastMotion.lengthSquared() > 1.0E-6D) {
			return clientLastMotion.normalize();
		}
		return new Vec3d(0.0D, 1.0D, 0.0D);
	}


	@Override
	public void setVelocityClient(double x, double y, double z) {
		Vec3d prev = getVelocity();
		if (prev.lengthSquared() > 1.0E-5D && clientPrevVelocity.lengthSquared() <= 1.0E-5D) {
			clientPrevVelocity = prev;
		}
		super.setVelocityClient(x, y, z);
	}

	@Override
	public void tick() {
		baseTick();
		age++;                            // 客户端也要走（渲染逐帧翻页用；位置由服务端同步 + 插值）
		if (getWorld().isClient) {
			int clientStyle = bulletStyle();
			if (clientStyle == STYLE_GRAPESHOT) {
				if (clientSpawnPos == null) {
					clientSpawnPos = new Vec3d(prevX, prevY, prevZ);
				}
				Vec3d cur = getVelocity();
				if (cur.lengthSquared() > 1.0E-5D) {
					clientLastMotion = cur;
					float maxRange = flightRange();
					double soFar = clientSpawnPos.distanceTo(getPos());
					double step = maxRange > 0.0F
							? Math.min(cur.length(), Math.max(0.0D, maxRange - soFar))
							: cur.length();
					if (step > 1.0E-5D) {
						Vec3d dir = cur.normalize();
						setPosition(getX() + dir.x * step, getY() + dir.y * step,
								getZ() + dir.z * step);
					}
				} else {
					Vec3d delta = new Vec3d(getX() - prevX, getY() - prevY, getZ() - prevZ);
					if (delta.lengthSquared() > 1.0E-6D) {
						clientLastMotion = delta;
					}
				}
			} else if (clientStyle == STYLE_MORTAR_SHELL) {
				Vec3d cur = getVelocity();
				if (cur.lengthSquared() > 1.0E-5D) {
					clientPrevVelocity = cur;
					clientLastMotion = cur;
					setPosition(getX() + cur.x, getY() + cur.y, getZ() + cur.z);
					setVelocity(com.tk.gun.MortarTrajectory.stepVelocity(cur));
				} else {
					Vec3d delta = new Vec3d(getX() - prevX, getY() - prevY, getZ() - prevZ);
					if (delta.lengthSquared() > 1.0E-6D) {
						clientLastMotion = delta;
					}
				}
			}
			return;
		}
		if (mortarBallistic) {
			tickMortarBallistic();
			return;
		}
		int style = bulletStyle();
		if (age > TkGun.BULLET_MAX_TICKS) {
			discard();
			return;
		}
		Vec3d from = getPos();
		Vec3d v = getVelocity();
		if (visualSteerTicks > 0 && visualSteerDirection != null
				&& v.lengthSquared() > 1.0E-8D) {
			Vec3d steered = slerpDirection(v.normalize(),
					visualSteerDirection, 1.0D / visualSteerTicks);
			setVelocity(steered.multiply(v.length()));
			velocityModified = true;
			v = getVelocity();
			visualSteerTicks--;
		}
		List<LivingEntity> roseCandidates = null;
		if (style == STYLE_ROSE_QUARTZ && getWorld() instanceof ServerWorld guidedWorld) {
			Vec3d currentDirection = v.normalize();
			Box search = Box.from(from)
					.stretch(currentDirection.multiply(guidanceRadius))
					.expand(guidanceRadius);
			roseCandidates = guidedWorld.getEntitiesByClass(
					LivingEntity.class, search,
					e -> e.getId() != getId() && e.getId() != ownerId
							&& e.isAlive() && !e.isSpectator() && e.canHit()
							&& CombatTargeting.isTargetable(e));
			Vec3d guided = guidedDirection(
					guidedWorld, from, currentDirection, roseCandidates);
			Vec3d turned = limitedTurnDirection(
					currentDirection, guided,
					TkGun.ROSE_QUARTZ_MAX_TURN_DEG_PER_TICK);
			if (turned.squaredDistanceTo(currentDirection) > 1.0E-12D) {
				setVelocity(turned.multiply(v.length()));
				velocityModified = true;
			}
			v = getVelocity();
		}
		double stepDistance = Math.min(v.length(), Math.max(0.0D, remaining));
		Vec3d direction = v.normalize();
		Vec3d step = direction.multiply(stepDistance);
		Vec3d nextPos = from.add(step);
		if (style == STYLE_ROSE_QUARTZ && getWorld() instanceof ServerWorld trailWorld
				&& roseTracking) {
			int trailSteps = Math.max(1, (int) Math.ceil(stepDistance / 0.45D));
			for (int i = 1; i <= trailSteps; i++) {
				double f = i / (double) trailSteps;
				trailWorld.spawnParticles(
						com.tk.gun.TkGunParticles.ROSE_QUARTZ_TRAIL,
						from.x + step.x * f, from.y + step.y * f, from.z + step.z * f,
						1, 0.0D, 0.0D, 0.0D, 0.0D);
			}
		}
		if (style == STYLE_ROSE_QUARTZ && getWorld() instanceof ServerWorld collisionWorld
				&& roseQuartzCollides(collisionWorld, from, nextPos, direction, roseCandidates)) {
			discard();
			return;
		}
		if (dynamicCollision && getWorld() instanceof ServerWorld collisionWorld
				&& dynamicBulletCollides(collisionWorld, from, nextPos, direction, style)) {
			discard();
			return;
		}
		setPosition(getX() + step.x, getY() + step.y, getZ() + step.z);
		if (style == STYLE_TRAIL) {
			Vec3d to = getPos();
			int steps = Math.max(1, (int) Math.ceil(v.length() / 0.55D));
			for (int i = 1; i <= steps; i++) {
				double f = i / (double) steps;
				if (getWorld() instanceof ServerWorld serverWorld) {
					serverWorld.spawnParticles(ParticleTypes.FLAME,
							from.x + (to.x - from.x) * f,
							from.y + (to.y - from.y) * f,
							from.z + (to.z - from.z) * f,
							1, 0.0D, 0.0D, 0.0D, 0.0D);
				}
			}
		}
		if (style == STYLE_GRAPESHOT && getWorld() instanceof ServerWorld serverWorld) {
			double prevTravelled = grapeshotTravelled;
			grapeshotTravelled += stepDistance;
			if (grapeshotVolley != null) {
				grapeshotVolley.applyFlatSweep(
						serverWorld, prevTravelled, grapeshotTravelled,
						grapeshotTouchedEntities);
			}
		}
		remaining -= stepDistance;
		if (remaining <= 0.0D && age >= TkGun.BULLET_MIN_TICKS) {
			if (impactAction != null) {
				impactAction.run();
				impactAction = null;
			}
			discard();                    // 到落点（爆裂粒子那一下在 fireOnce 里已经放了）
		}
	}

	private void tickMortarBallistic() {
		if (!(getWorld() instanceof ServerWorld serverWorld)) {
			discard();
			return;
		}
		Vec3d from = getPos();
		Vec3d v = getVelocity();
		Vec3d dir = v.lengthSquared() < 1.0E-6D
				? new Vec3d(0.0D, -1.0D, 0.0D) : v.normalize();
		if (age > com.tk.gun.MortarTrajectory.MAX_FLIGHT_TICKS) {
			if (guidedImpactAction != null) {
				Vec3d burstDir = mortarTargetPos != null
						&& mortarTargetPos.subtract(from).lengthSquared() > 1.0E-4D
						? mortarTargetPos.subtract(from).normalize() : dir;
				guidedImpactAction.impact(null, from, burstDir);
				guidedImpactAction = null;
			}
			discard();
			return;
		}
		Vec3d next = from.add(v);

		// Airburst at 10 blocks height above the solved landing point on descent.
		if (mortarTargetPos != null && v.y <= 0.0D) {
			double burstY = mortarTargetPos.y + TkGun.MORTAR_AIRBURST_HEIGHT;
			if (from.y <= burstY || next.y <= burstY) {
				Vec3d burstPos;
				if (from.y <= burstY) {
					burstPos = from;
				} else {
					double span = Math.max(1.0E-5D, from.y - next.y);
					double frac = net.minecraft.util.math.MathHelper.clamp(
							(from.y - burstY) / span, 0.0D, 1.0D);
					burstPos = from.lerp(next, frac);
				}
				BlockHitResult earlyWall = serverWorld.raycast(new RaycastContext(
						from, burstPos,
						RaycastContext.ShapeType.COLLIDER,
						RaycastContext.FluidHandling.NONE,
						this));
				if (earlyWall.getType() != HitResult.Type.MISS) {
					burstPos = earlyWall.getPos().subtract(dir.multiply(0.35D));
				}
				Vec3d toTarget = mortarTargetPos.subtract(burstPos);
				Vec3d burstDir = toTarget.lengthSquared() < 1.0E-6D
						? dir : toTarget.normalize();
				if (guidedImpactAction != null) {
					guidedImpactAction.impact(null, burstPos, burstDir);
					guidedImpactAction = null;
				}
				discard();
				return;
			}
		}

		BlockHitResult blockHit = serverWorld.raycast(new RaycastContext(
				from, next,
				RaycastContext.ShapeType.COLLIDER,
				RaycastContext.FluidHandling.NONE,
				this));
		Vec3d segEnd = blockHit.getType() != HitResult.Type.MISS
				? blockHit.getPos() : next;
		Box segBox = new Box(from, segEnd).expand(0.35D);
		Entity owner = ownerId >= 0 ? serverWorld.getEntityById(ownerId) : null;
		EntityHitResult entityHit = net.minecraft.entity.projectile.ProjectileUtil.raycast(
				owner != null ? owner : this, from, segEnd, segBox,
				candidate -> candidate.getId() != getId()
						&& candidate.getId() != ownerId
						&& candidate.isAlive() && candidate.canHit()
						&& !candidate.isSpectator()
						&& CombatTargeting.isTargetable(candidate),
				from.squaredDistanceTo(segEnd));
		if (entityHit != null || blockHit.getType() != HitResult.Type.MISS) {
			Vec3d hitPos = entityHit != null ? entityHit.getPos() : blockHit.getPos();
			Vec3d burstPos = hitPos.subtract(dir.multiply(0.35D));
			Vec3d burstDir = dir;
			if (mortarTargetPos != null) {
				Vec3d toTarget = mortarTargetPos.subtract(burstPos);
				if (toTarget.lengthSquared() > 1.0E-4D) {
					burstDir = toTarget.normalize();
				}
			}
			if (guidedImpactAction != null) {
				guidedImpactAction.impact(entityHit == null ? null : entityHit.getEntity(),
						burstPos, burstDir);
				guidedImpactAction = null;
			}
			discard();
			return;
		}
		int trailSteps = Math.max(1, (int) Math.ceil(v.length() / 0.65D));
		for (int i = 1; i <= trailSteps; i++) {
			double f = i / (double) trailSteps;
			serverWorld.spawnParticles(ParticleTypes.SMOKE,
					from.x + v.x * f, from.y + v.y * f, from.z + v.z * f,
					1, 0.02D, 0.02D, 0.02D, 0.0D);
		}
		setPosition(next.x, next.y, next.z);
		setVelocity(com.tk.gun.MortarTrajectory.stepVelocity(v));
		velocityModified = true;
	}

	private static Vec3d slerpDirection(Vec3d from, Vec3d to,
			double amount) {
		double dot = Math.max(-1.0D, Math.min(1.0D,
				from.dotProduct(to)));
		double angle = Math.acos(dot);
		if (angle < 1.0E-5D || amount >= 1.0D) {
			return to;
		}
		double sin = Math.sin(angle);
		if (Math.abs(sin) < 1.0E-7D) {
			return to;
		}
		double a = Math.sin((1.0D - amount) * angle) / sin;
		double b = Math.sin(amount * angle) / sin;
		return from.multiply(a).add(to.multiply(b)).normalize();
	}

	private static Vec3d limitedTurnDirection(Vec3d from, Vec3d to,
			float maxDegrees) {
		if (from.lengthSquared() < 1.0E-8D
				|| to.lengthSquared() < 1.0E-8D) {
			return to;
		}
		Vec3d start = from.normalize();
		Vec3d target = to.normalize();
		double dot = Math.max(-1.0D,
				Math.min(1.0D, start.dotProduct(target)));
		double angle = Math.acos(dot);
		double maxAngle = Math.toRadians(maxDegrees);
		if (angle <= maxAngle) {
			return target;
		}
		return slerpDirection(start, target, maxAngle / angle);
	}

	private Vec3d guidedDirection(ServerWorld world, Vec3d from, Vec3d direction,
								  List<LivingEntity> candidates) {
		roseTracking = false;
		if (guidanceRadius <= 1.0E-6D) {
			return direction;
		}
		LivingEntity highlighted = backpackHighlightedTarget(world);
		if (highlighted != null) {
			boolean needsCheck = !roseTargetHighlighted
					|| roseTargetId != highlighted.getId()
					|| age >= roseLineOfSightAt;
			if (!needsCheck || hasRoseLineOfSight(world, from, highlighted)) {
				roseTargetId = highlighted.getId();
				roseTargetHighlighted = true;
				roseTargetScanAt = age + ROSE_TARGET_SCAN_INTERVAL;
				roseLineOfSightAt = age + ROSE_LINE_OF_SIGHT_INTERVAL;
				roseTracking = true;
				return roseLockReady(highlighted)
						? directionTo(from, highlighted, direction)
						: direction;
			}
		}
		if (roseTargetHighlighted) {
			roseTargetHighlighted = false;
			roseTargetId = -1;
			roseTargetScanAt = age;
			clearRoseLockConfirmation();
		}
		LivingEntity target = roseTarget(world);
		boolean rescan = age >= roseTargetScanAt
				|| !isRoseTargetValid(target, from, direction);
		if (!rescan && age >= roseLineOfSightAt) {
			if (!hasRoseLineOfSight(world, from, target)) {
				rescan = true;
			} else {
				roseLineOfSightAt = age + ROSE_LINE_OF_SIGHT_INTERVAL;
			}
		}
		if (rescan) {
			target = selectRoseTarget(world, from, direction, candidates);
		}
		if (target == null) {
			clearRoseLockConfirmation();
			return direction;
		}
		roseTracking = true;
		return roseLockReady(target)
				? directionTo(from, target, direction)
				: direction;
	}

	private boolean roseLockReady(LivingEntity target) {
		if (target == null) {
			clearRoseLockConfirmation();
			return false;
		}
		if (target.getId() != roseLockCandidateId) {
			roseLockCandidateId = target.getId();
			roseLockConfirmAt = age
					+ TkGun.ROSE_QUARTZ_LOCK_CONFIRM_TICKS;
			return false;
		}
		return age >= roseLockConfirmAt;
	}

	private void clearRoseLockConfirmation() {
		roseLockCandidateId = -1;
		roseLockConfirmAt = 0;
	}

	private LivingEntity backpackHighlightedTarget(ServerWorld world) {
		Entity owner = world.getEntityById(ownerId);
		return owner instanceof net.minecraft.server.network.ServerPlayerEntity player
				? com.tk.gun.TkGunServer.backpackHighlightedTarget(player) : null;
	}

	private Vec3d directionTo(Vec3d from, LivingEntity target, Vec3d fallback) {
		Vec3d aimed = target.getBoundingBox().getCenter().subtract(from);
		return aimed.lengthSquared() < 1.0E-6D ? fallback : aimed.normalize();
	}

	private LivingEntity roseTarget(ServerWorld world) {
		if (roseTargetId < 0) {
			return null;
		}
		return world.getEntityById(roseTargetId) instanceof LivingEntity living
				? living : null;
	}

	private boolean isRoseTargetValid(LivingEntity target, Vec3d from, Vec3d direction) {
		if (target == null || target.isRemoved() || !target.isAlive()
				|| target.isSpectator() || !target.canHit()
				|| !CombatTargeting.isTargetable(target)) {
			return false;
		}
		Vec3d offset = target.getBoundingBox().getCenter().subtract(from);
		return offset.lengthSquared() <= guidanceRadius * guidanceRadius
				&& offset.dotProduct(direction) > 0.0D;
	}

	private LivingEntity selectRoseTarget(ServerWorld world, Vec3d from, Vec3d direction,
										  List<LivingEntity> candidates) {
		roseTargetScanAt = age + ROSE_TARGET_SCAN_INTERVAL;
		roseLineOfSightAt = age + ROSE_LINE_OF_SIGHT_INTERVAL;
		if (candidates == null || candidates.isEmpty()) {
			roseTargetId = -1;
			roseTargetHighlighted = false;
			return null;
		}

		List<LivingEntity> ranked = new ArrayList<>(candidates.size());
		for (LivingEntity candidate : candidates) {
			if (isRoseTargetValid(candidate, from, direction)) {
				ranked.add(candidate);
			}
		}
		ranked.sort(Comparator.comparingDouble(candidate ->
				candidate.getBoundingBox().getCenter().squaredDistanceTo(from)));

		int checks = Math.min(ROSE_MAX_LINE_OF_SIGHT_CHECKS, ranked.size());
		for (int i = 0; i < checks; i++) {
			LivingEntity candidate = ranked.get(i);
			if (hasRoseLineOfSight(world, from, candidate)) {
				roseTargetId = candidate.getId();
				roseTargetHighlighted = false;
				return candidate;
			}
		}
		roseTargetId = -1;
		roseTargetHighlighted = false;
		return null;
	}

	private boolean hasRoseLineOfSight(ServerWorld world, Vec3d from, LivingEntity target) {
		if (target == null) {
			return false;
		}
		Vec3d center = target.getBoundingBox().getCenter();
		BlockHitResult obstruction = world.raycast(new RaycastContext(from, center,
				RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, this));
		return obstruction.getType() == HitResult.Type.MISS
				|| from.distanceTo(obstruction.getPos()) >= from.distanceTo(center) - 0.05D;
	}

	private boolean roseQuartzCollides(ServerWorld world, Vec3d from, Vec3d to,
									   Vec3d direction, List<LivingEntity> candidates) {
		Entity owner = ownerId >= 0 ? world.getEntityById(ownerId) : null;
		Entity source = owner != null ? owner : this;
		ProjectileHitResolver.Hit hit = ProjectileHitResolver.resolve(
				world, source, from, to, 1.0D,
				candidates == null ? List.of() : candidates);
		if (hit.entityHit() != null) {
			triggerGuidedImpact(hit.entityHit().getEntity(),
					hit.entityHit().getPos(), direction);
			return true;
		}
		if (hit.blockHit().getType() != HitResult.Type.MISS) {
			triggerGuidedImpact(null, hit.blockHit().getPos(), direction);
			return true;
		}
		return false;
	}

	private boolean dynamicBulletCollides(ServerWorld world, Vec3d from, Vec3d to,
										  Vec3d direction, int style) {
		Entity owner = ownerId >= 0 ? world.getEntityById(ownerId) : null;
		Entity source = owner != null ? owner : this;
		ProjectileHitResolver.Hit hit = ProjectileHitResolver.resolve(
				world, source, from, to, dynamicHitRadius);
		if (hit.entityHit() != null) {
			Vec3d hitPos = hit.entityHit().getPos();
			if (style == STYLE_TRAIL) {
				spawnTrailParticles(world, from, hitPos);
			}
			triggerGuidedImpact(hit.entityHit().getEntity(), hitPos, direction);
			return true;
		}
		if (hit.blockHit().getType() != HitResult.Type.MISS) {
			Vec3d hitPos = hit.blockHit().getPos();
			if (style == STYLE_TRAIL) {
				spawnTrailParticles(world, from, hitPos);
			}
			triggerGuidedImpact(null, hitPos, direction);
			return true;
		}
		return false;
	}

	private void spawnTrailParticles(ServerWorld world, Vec3d from, Vec3d to) {
		double dist = from.distanceTo(to);
		int steps = Math.max(1, (int) Math.ceil(dist / 0.55D));
		for (int i = 1; i <= steps; i++) {
			double f = i / (double) steps;
			world.spawnParticles(ParticleTypes.FLAME,
					from.x + (to.x - from.x) * f,
					from.y + (to.y - from.y) * f,
					from.z + (to.z - from.z) * f,
					1, 0.0D, 0.0D, 0.0D, 0.0D);
		}
	}

	private void triggerGuidedImpact(Entity target, Vec3d hitPos, Vec3d direction) {
		if (guidedImpactAction != null) {
			guidedImpactAction.impact(target, hitPos, direction);
			guidedImpactAction = null;
		}
	}

	/** Entities are pierced and only receive one contact effect each. */
	private boolean grapeshotContacts(ServerWorld world, Vec3d from, Vec3d to) {
		if (grapeshotVolley == null) {
			return true;
		}
		for (EntityHitResult hit : ProjectileHitResolver.raycastAll(
				this, from, to, 0.08D,
				grapeshotVolley.candidates(world))) {
			if (grapeshotTouchedEntities.add(hit.getEntity().getId())) {
				spawnImpact(world, hit.getPos());
			}
		}
		return true;
	}

	private void spawnImpact(ServerWorld world, Vec3d pos) {
		com.tk.gun.TkGunServer.broadcastProjectileImpactFx(world, null, pos,
				com.tk.gun.net.ProjectileImpactFxPayload.Kind
						.GRAPESHOT_IMPACT);
		if (grapeshotVolley != null) {
			grapeshotVolley.playMergedHitSound(world, pos);
		}
	}

	/** 别的模组/调试要看它飞了多久。 */
	public int age() {
		return age;
	}

	@Override
	public boolean shouldRender(double distance) {
		return true;
	}

	@Override
	public boolean isCollidable() {
		return false;
	}

	@Override
	public boolean canHit() {
		return false;
	}

	@Override
	protected void initDataTracker(DataTracker.Builder builder) {
		builder.add(STYLE, STYLE_TRAIL);
		builder.add(FLIGHT_RANGE, 0.0F);
	}

	@Override
	protected void readCustomDataFromNbt(NbtCompound nbt) {
		setBulletStyle(nbt.getInt("BulletStyle"));
	}

	@Override
	protected void writeCustomDataToNbt(NbtCompound nbt) {
		nbt.putInt("BulletStyle", bulletStyle());
	}
}
