package com.tk.gun.client;

import com.tk.gun.CombatTargeting;
import com.tk.gun.TkGun;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.debug.DebugRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * F3+B visualization of the server-authored melee volumes. This intentionally
 * reconstructs the same box/cylinder tests used by TkGunServer instead of
 * drawing a generic Better Combat-style approximation.
 */
public final class MeleeHitboxDebugRenderer {
	private enum Shape {
		ORIENTED_BOX,
		RADIAL,
		SPHERE
	}

	private record HitVolume(Shape shape, Vec3d center, Vec3d right,
							 Vec3d up, Vec3d forward, double firstExtent,
							 double secondExtent, double thirdExtent,
							 String label) {
	}

	private record DashSample(int shotSeq, int elapsed, Vec3d position) {
	}

	private static final Map<Integer, DashSample> DASH_SAMPLES =
			new HashMap<>();
	private static final int[] BOX_EDGES = {
			0, 1, 1, 2, 2, 3, 3, 0,
			4, 5, 5, 6, 6, 7, 7, 4,
			0, 4, 1, 5, 2, 6, 3, 7
	};

	private MeleeHitboxDebugRenderer() {
	}

	public static void register() {
		WorldRenderEvents.AFTER_ENTITIES.register(
				MeleeHitboxDebugRenderer::render);
	}

	private static void render(WorldRenderContext context) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (context.world() == null || context.consumers() == null
				|| client.player == null
				|| !client.getEntityRenderDispatcher()
						.shouldRenderHitboxes()
				|| !TkGun.supportsManualMelee(
						TkGun.activeWeaponStack(client.player))) {
			return;
		}
		GunClientState.Entry entry =
				GunClientState.get(client.player.getId());
		boolean veritasRoll = entry != null
				&& entry.state == TkGun.State.ROLL
				&& entry.elapsed >= TkGun.VERITAS_ROLL_HIT_START_TICK
				&& entry.elapsed <= TkGun.VERITAS_ROLL_HIT_END_TICK
				&& TkGun.definition(client.player).id()
						.equals(TkGun.id("veritas_et_justitia"));
		boolean kineticSwordRunEntry = entry != null
				&& entry.state == TkGun.State.ROLL
				&& GunClientState.dashing(client.player.getId())
				&& entry.elapsed >= TkGun.KINETIC_SWORD_IDLE_TO_RUN_HIT_START_TICK
				&& entry.elapsed <= TkGun.KINETIC_SWORD_IDLE_TO_RUN_HIT_END_TICK
				&& TkGun.isKineticSword(client.player);
		if (entry == null
				|| (!veritasRoll && !kineticSwordRunEntry
						&& (entry.state != TkGun.State.MELEE
								|| entry.meleeReturning))) {
			DASH_SAMPLES.remove(client.player.getId());
			return;
		}

		HitVolume volume = buildVolume(client.player, entry,
				context.tickCounter().getTickDelta(false));
		if (volume == null) {
			DASH_SAMPLES.remove(client.player.getId());
			return;
		}
		List<Entity> targets = intersectingTargets(client.player, volume);
		boolean intersects = !targets.isEmpty();

		MatrixStack matrices = context.matrixStack();
		Vec3d camera = context.camera().getPos();
		matrices.push();
		try {
			matrices.translate(-camera.x, -camera.y, -camera.z);
			Matrix4f matrix = matrices.peek().getPositionMatrix();
			VertexConsumer lines =
					context.consumers().getBuffer(RenderLayer.getLines());
			switch (volume.shape()) {
				case ORIENTED_BOX ->
						drawOrientedBox(lines, matrix, volume, intersects);
				case RADIAL ->
						drawRadialVolume(lines, matrix, volume, intersects);
				case SPHERE ->
						drawSphere(lines, matrix, volume, intersects);
			}
			for (Entity target : targets) {
				drawWorldBox(lines, matrix, target.getBoundingBox(),
						1.0F, 0.12F, 0.12F, 1.0F);
			}
			if (context.consumers()
					instanceof VertexConsumerProvider.Immediate immediate) {
				immediate.draw(RenderLayer.getLines());
			}
			Vec3d labelPosition = volume.center().add(0.0D,
					volume.shape() != Shape.RADIAL
							? volume.secondExtent() + 0.2D
							: volume.secondExtent() + 0.2D,
					0.0D);
			DebugRenderer.drawString(matrices, context.consumers(),
					volume.label(), labelPosition.x, labelPosition.y,
					labelPosition.z, 0xFFFFFFFF);
		} finally {
			matrices.pop();
		}

		if (!entry.dashMeleeActive) {
			DASH_SAMPLES.remove(client.player.getId());
		}
	}

	private static HitVolume buildVolume(PlayerEntity player,
			GunClientState.Entry entry, float tickDelta) {
		float pitch = player.getPitch(tickDelta);
		float yawDegrees = player.getYaw(tickDelta);
		Vec3d forward = Vec3d.fromPolar(pitch, yawDegrees).normalize();
		Vec3d up = Vec3d.fromPolar(pitch + 90.0F,
				yawDegrees).normalize();
		Vec3d right = forward.crossProduct(up).normalize();
		Vec3d feet = player.getLerpedPos(tickDelta);

		if (TkGun.isKineticSword(player)) {
			if (entry.state == TkGun.State.ROLL
					&& GunClientState.dashing(player.getId())) {
				double range = TkGun.MELEE_RANGE;
				Vec3d origin = feet.add(0.0D, 0.9D, 0.0D);
				return new HitVolume(Shape.SPHERE, origin,
						new Vec3d(1.0D, 0.0D, 0.0D),
						new Vec3d(0.0D, 1.0D, 0.0D),
						new Vec3d(0.0D, 0.0D, 1.0D),
						range, range, range,
						"Kinetic Sword idle_to_run swept sphere R=" + range);
			}
			if (entry.kineticSwordSpecial == TkGun.KINETIC_SWORD_SPECIAL_EX2) {
				return null;
			}
			if (entry.kineticSwordSpecial == 6
					|| entry.kineticSwordSpecial
							== TkGun.KINETIC_SWORD_SPECIAL_EX3) {
				return new HitVolume(Shape.SPHERE,
						player.getBoundingBox().getCenter(),
						new Vec3d(1.0D, 0.0D, 0.0D),
						new Vec3d(0.0D, 1.0D, 0.0D),
						new Vec3d(0.0D, 0.0D, 1.0D),
						TkGun.KINETIC_SWORD_EX_RADIUS,
						TkGun.KINETIC_SWORD_EX_RADIUS,
						TkGun.KINETIC_SWORD_EX_RADIUS,
						net.minecraft.text.Text.translatable(
								"item.mechaniciancombat.kinetic_sword")
								.getString()
								+ (entry.kineticSwordSpecial
										== TkGun.KINETIC_SWORD_SPECIAL_EX3
										? " EX3 9-block radius centered"
										: " EX6 9-block radius centered"));
			}
			if (entry.kineticSwordAccelerationAttack) {
				double radius = TkGun.KINETIC_SWORD_RUN_ATTACK_RADIUS;
				return new HitVolume(Shape.SPHERE,
						player.getBoundingBox().getCenter(),
						new Vec3d(1.0D, 0.0D, 0.0D),
						new Vec3d(0.0D, 1.0D, 0.0D),
						new Vec3d(0.0D, 0.0D, 1.0D),
						radius, radius, radius,
						net.minecraft.text.Text.translatable(
								"item.mechaniciancombat.kinetic_sword")
								.getString()
								+ " GS_run_ATK center D=6");
			}
			int step = kineticSwordStep(entry);
			boolean finisher = entry.kineticSwordSpecial <= 0
					&& step == 6 && entry.elapsed >=
							TkGun.KINETIC_SWORD_DAMAGE_TICKS[5][1];
			double attackRange = finisher
					? TkGun.KINETIC_SWORD_FINISHER_RANGE
					: TkGun.kineticSwordAttackRange(step);
			MinecraftClient mc = MinecraftClient.getInstance();
			boolean firstPerson = mc.options != null
					&& mc.options.getPerspective().isFirstPerson();
			float swordPitch = TkGun.kineticSwordAttackPitch(pitch, firstPerson);
			Vec3d swordForward = Vec3d.fromPolar(swordPitch, yawDegrees).normalize();
			Vec3d swordUp = Vec3d.fromPolar(swordPitch + 90.0F, yawDegrees).normalize();
			Vec3d swordRight = swordForward.crossProduct(swordUp).normalize();
			Vec3d origin = feet.add(0.0D, 1.0D, 0.0D);
			Vec3d center = origin.add(
					swordForward.multiply(attackRange * 0.5D));
			return new HitVolume(Shape.ORIENTED_BOX, center, swordRight, swordUp,
					swordForward,
					finisher ? TkGun.KINETIC_SWORD_FINISHER_HALF_WIDTH
							: TkGun.KINETIC_SWORD_ATTACK_HALF_WIDTH,
					TkGun.KINETIC_SWORD_ATTACK_HALF_HEIGHT,
					attackRange * 0.5D,
					kineticSwordLabel(entry, step, finisher));
		}
		if (TkGun.isThunderHammer(player)) {
			yawDegrees = ThunderHammerExAimController.renderYaw(
					player, tickDelta);
			Vec3d hammerForward = Vec3d.fromPolar(0.0F,
					yawDegrees).normalize();
			Vec3d hammerUp = Vec3d.fromPolar(90.0F,
					yawDegrees).normalize();
			Vec3d hammerRight = hammerForward
					.crossProduct(hammerUp).normalize();
			if (entry.thunderHammerExHolding) {
				return null;
			}
			if (entry.thunderHammerExAttack
					&& entry.thunderHammerExStage > 0) {
				if (entry.thunderHammerExStage > 2) {
					double radius = TkGun.THUNDER_HAMMER_EX_STAGE34_RADIUS;
					Vec3d center = feet
							.add(0.0D, TkGun.THUNDER_HAMMER_EX_STAGE34_CENTER_Y_OFFSET, 0.0D)
							.add(hammerForward.multiply(
									TkGun.THUNDER_HAMMER_EX_STAGE34_FORWARD_OFFSET));
					return new HitVolume(Shape.SPHERE, center,
							new Vec3d(1.0D, 0.0D, 0.0D),
							new Vec3d(0.0D, 1.0D, 0.0D),
							new Vec3d(0.0D, 0.0D, 1.0D),
							radius, radius, radius,
							"Thunder Hammer GH-EX stage "
									+ entry.thunderHammerExStage
									+ " sphere D=8");
				}
				double halfSize = TkGun.THUNDER_HAMMER_ATTACK_RANGES[3] * 0.5D;
				double halfWidth = TkGun.THUNDER_HAMMER_ATTACK_HALF_WIDTH;
				double halfHeight = TkGun.THUNDER_HAMMER_ATTACK_HALF_HEIGHT;
				Vec3d center = feet.add(0.0D, 1.0D, 0.0D)
						.add(hammerForward.multiply(halfSize));
				return new HitVolume(Shape.ORIENTED_BOX, center,
						hammerRight, hammerUp, hammerForward,
						halfWidth, halfHeight,
						halfSize, "Thunder Hammer GH-EX stage "
								+ entry.thunderHammerExStage
								+ " front 3x3x2");
			}
			int step = Math.max(1, Math.min(4, entry.shotIndex));
			double attackRange = TkGun.thunderHammerAttackRange(step);
			Vec3d origin = feet.add(0.0D, 1.0D, 0.0D);
			Vec3d center = origin.add(
					hammerForward.multiply(attackRange * 0.5D));
			String label = net.minecraft.text.Text.translatable(
					"item.mechaniciancombat.thunder_hammer").getString()
					+ " ATK_" + step
					+ (step == 4 ? " double impact" : "");
			return new HitVolume(Shape.ORIENTED_BOX, center,
					hammerRight, hammerUp, hammerForward,
					TkGun.THUNDER_HAMMER_ATTACK_HALF_WIDTH,
					TkGun.THUNDER_HAMMER_ATTACK_HALF_HEIGHT,
					attackRange * 0.5D, label);
		}

		double range = TkGun.MELEE_RANGE;
		Vec3d origin = feet.add(0.0D, 0.9D, 0.0D);
		if (entry.state == TkGun.State.ROLL) {
			return new HitVolume(Shape.SPHERE, origin,
					new Vec3d(1.0D, 0.0D, 0.0D),
					new Vec3d(0.0D, 1.0D, 0.0D),
					new Vec3d(0.0D, 0.0D, 1.0D),
					range, range, range,
					"Veritas roll swept sphere R=" + range);
		}
		if (entry.dashMeleeActive) {
			return new HitVolume(Shape.SPHERE, origin,
					new Vec3d(1.0D, 0.0D, 0.0D),
					new Vec3d(0.0D, 1.0D, 0.0D),
					new Vec3d(0.0D, 0.0D, 1.0D),
					range, range, range,
					"ATK_run swept sphere R=" + range);
		}

		Vec3d flatForward = Vec3d.fromPolar(0.0F, yawDegrees).normalize();
		Vec3d flatUp = new Vec3d(0.0D, 1.0D, 0.0D);
		Vec3d flatRight = flatForward.crossProduct(flatUp).normalize();
		int step = Math.max(1, Math.min(TkGun.MELEE_STEP_MAX, entry.shotIndex));
		if (TkGun.isVeritasSpStep(step)) {
			net.minecraft.item.ItemStack gun =
					com.tk.gun.item.GunAmmoData.heldGun(player);
			String spAmmo = "";
			if (!gun.isEmpty()
					&& com.tk.gun.item.GunAmmoData.hasSavedMagazine(gun)) {
				int cap = TkGun.magazineCapacity(player, false);
				int used = com.tk.gun.item.GunAmmoData.savedMagazineCount(gun);
				if (cap - used > 0) {
					spAmmo = com.tk.gun.item.GunAmmoData.savedMagazineAmmo(gun);
				}
			}
			if (spAmmo == null || spAmmo.isEmpty()) {
				spAmmo = com.tk.gun.item.GunAmmoData.selectedAmmoId(player);
			}
			if (spAmmo != null && (spAmmo.endsWith(":bolt")
					|| spAmmo.endsWith(":armor_piercing_bolt")
					|| spAmmo.endsWith(":rose_quartz_bolt"))) {
				return null;
			}
			Vec3d muzzleOrigin = player.getPos()
					.add(flatForward.multiply(TkGun.VERITAS_SP_MUZZLE_FORWARD))
					.add(flatRight.multiply(TkGun.VERITAS_SP_MUZZLE_RIGHT))
					.add(0.0D, TkGun.VERITAS_SP_MUZZLE_UP, 0.0D);
			double r = TkGun.VERITAS_SP_BLAST_RADIUS;
			return new HitVolume(Shape.SPHERE, muzzleOrigin,
					new Vec3d(1.0D, 0.0D, 0.0D),
					new Vec3d(0.0D, 1.0D, 0.0D),
					new Vec3d(0.0D, 0.0D, 1.0D),
					r, r, r,
					TkGun.meleeAnimation(step) + " muzzle blast sphere R=" + r);
		}
		if (entry.meleeHoldOver) {
			return new HitVolume(Shape.SPHERE, origin,
					new Vec3d(1.0D, 0.0D, 0.0D),
					new Vec3d(0.0D, 1.0D, 0.0D),
					new Vec3d(0.0D, 0.0D, 1.0D),
					range, range, range,
					"ATK_EX-Strike sphere R=" + range);
		}
		if (step == 3 || TkGun.isMeleeExReadyStep(step)) {
			return new HitVolume(Shape.SPHERE, origin,
					new Vec3d(1.0D, 0.0D, 0.0D),
					new Vec3d(0.0D, 1.0D, 0.0D),
					new Vec3d(0.0D, 0.0D, 1.0D),
					range, range, range,
					TkGun.meleeAnimation(step) + " sphere R=" + range);
		}
		if (step == 2 || step == 5) {
			return new HitVolume(Shape.ORIENTED_BOX,
					origin.add(flatForward.multiply(2.0D)),
					flatRight, flatUp, flatForward,
					TkGun.MELEE_LATERAL_RADIUS, 1.5D, 2.0D,
					TkGun.meleeAnimation(step) + " forward OBB (level)");
		}
		return new HitVolume(Shape.ORIENTED_BOX,
				origin.add(flatForward.multiply(1.875D)),
				flatRight, flatUp, flatForward,
				TkGun.MELEE_LATERAL_RADIUS, 1.8D, 2.125D,
				TkGun.meleeAnimation(step) + " forward OBB (level)");
	}

	private static int kineticSwordStep(GunClientState.Entry entry) {
		int step = Math.max(1, Math.min(6, entry.shotIndex));
		if (entry.kineticSwordSpecial <= 0) {
			return step;
		}
		if (entry.kineticSwordSpecial >= 6) {
			return 6;
		}
		int currentStep = entry.kineticSwordSpecial;
		int[] damageTicks = TkGun.kineticSwordSpecialDamageTicks(
				entry.kineticSwordSpecial);
		for (int damageTick : damageTicks) {
			if (entry.elapsed >= damageTick) {
				currentStep++;
			}
		}
		return Math.min(5, currentStep);
	}

	private static String kineticSwordLabel(GunClientState.Entry entry,
			int step, boolean finisher) {
		String suffix = entry.kineticSwordAccelerationAttack
				? " sprint attack OBB"
				: entry.kineticSwordSpecial == 6
						? " / EX OBB"
				: entry.kineticSwordSpecial > 0
						? " / special " + entry.kineticSwordSpecial
								+ "-5 OBB"
						: " OBB";
		return net.minecraft.text.Text.translatable(
				"item.mechaniciancombat.kinetic_sword").getString()
				+ " ATK_" + step + suffix
				+ (finisher ? " finisher" : "")
				+ " reach=" + (finisher
						? TkGun.KINETIC_SWORD_FINISHER_RANGE
						: TkGun.kineticSwordAttackRange(step));
	}

	private static List<Entity> intersectingTargets(PlayerEntity player,
			HitVolume volume) {
		List<Entity> targets = new ArrayList<>();
		double horizontal = Math.max(14.0D,
				Math.max(volume.firstExtent(), volume.thirdExtent()) + 1.0D);
		double vertical = Math.max(6.0D,
				volume.secondExtent() + 1.0D);
		Box search = player.getBoundingBox().expand(
				horizontal, vertical, horizontal);
		for (Entity entity : player.getWorld().getOtherEntities(player, search,
				candidate -> candidate.isAlive() && candidate.canHit()
						&& !candidate.isSpectator()
						&& CombatTargeting.isTargetable(candidate))) {
			boolean hit = switch (volume.shape()) {
				case ORIENTED_BOX -> orientedBoxOverlaps(
						entity.getBoundingBox(), volume);
				case RADIAL -> radialOverlaps(
						entity.getBoundingBox(), volume);
				case SPHERE -> sphericalOverlaps(
						entity.getBoundingBox(), volume);
			};
			if (hit) {
				targets.add(entity);
			}
		}
		return targets;
	}

	private static boolean radialOverlaps(Box bounds, HitVolume volume) {
		Vec3d offset = bounds.getCenter().subtract(volume.center());
		double radial = Math.hypot(offset.dotProduct(volume.right()),
				offset.dotProduct(volume.forward()));
		double halfHeight = (bounds.maxY - bounds.minY) * 0.5D;
		return radial <= volume.firstExtent()
				+ (bounds.maxX - bounds.minX) * 0.5D
				&& Math.abs(offset.dotProduct(volume.up()))
						<= volume.secondExtent() + halfHeight;
	}

	private static boolean sphericalOverlaps(Box bounds, HitVolume volume) {
		Vec3d center = volume.center();
		double dx = Math.max(Math.max(bounds.minX - center.x, 0.0D),
				center.x - bounds.maxX);
		double dy = Math.max(Math.max(bounds.minY - center.y, 0.0D),
				center.y - bounds.maxY);
		double dz = Math.max(Math.max(bounds.minZ - center.z, 0.0D),
				center.z - bounds.maxZ);
		return dx * dx + dy * dy + dz * dz
				<= volume.firstExtent() * volume.firstExtent();
	}

	private static boolean orientedBoxOverlaps(Box bounds,
			HitVolume volume) {
		Vec3d aabbCenter = bounds.getCenter();
		Vec3d aabbHalf = new Vec3d(
				(bounds.maxX - bounds.minX) * 0.5D,
				(bounds.maxY - bounds.minY) * 0.5D,
				(bounds.maxZ - bounds.minZ) * 0.5D);
		Vec3d delta = aabbCenter.subtract(volume.center());
		Vec3d[] worldAxes = {
				new Vec3d(1.0D, 0.0D, 0.0D),
				new Vec3d(0.0D, 1.0D, 0.0D),
				new Vec3d(0.0D, 0.0D, 1.0D)
		};
		Vec3d[] boxAxes = {
				volume.right(), volume.up(), volume.forward()
		};
		for (Vec3d axis : worldAxes) {
			if (separatedOnAxis(delta, axis, aabbHalf, volume)) {
				return false;
			}
		}
		for (Vec3d axis : boxAxes) {
			if (separatedOnAxis(delta, axis, aabbHalf, volume)) {
				return false;
			}
		}
		for (Vec3d worldAxis : worldAxes) {
			for (Vec3d boxAxis : boxAxes) {
				Vec3d axis = worldAxis.crossProduct(boxAxis);
				if (axis.lengthSquared() > 1.0E-8D
						&& separatedOnAxis(delta, axis, aabbHalf, volume)) {
					return false;
				}
			}
		}
		return true;
	}

	private static boolean separatedOnAxis(Vec3d delta, Vec3d axis,
			Vec3d aabbHalf, HitVolume volume) {
		double aabbRadius = aabbHalf.x * Math.abs(axis.x)
				+ aabbHalf.y * Math.abs(axis.y)
				+ aabbHalf.z * Math.abs(axis.z);
		double boxRadius = volume.firstExtent()
				* Math.abs(axis.dotProduct(volume.right()))
				+ volume.secondExtent()
				* Math.abs(axis.dotProduct(volume.up()))
				+ volume.thirdExtent()
				* Math.abs(axis.dotProduct(volume.forward()));
		return Math.abs(delta.dotProduct(axis))
				> aabbRadius + boxRadius + 1.0E-6D;
	}

	private static void drawOrientedBox(VertexConsumer lines,
			Matrix4f matrix, HitVolume volume, boolean intersects) {
		Vec3d[] corners = corners(volume);
		float red = intersects ? 1.0F : 0.15F;
		float green = intersects ? 0.12F : 1.0F;
		float blue = intersects ? 0.12F : 0.25F;
		for (int index = 0; index < BOX_EDGES.length; index += 2) {
			line(lines, matrix, corners[BOX_EDGES[index]],
					corners[BOX_EDGES[index + 1]],
					red, green, blue, 1.0F);
		}
	}

	private static Vec3d[] corners(HitVolume volume) {
		Vec3d x = volume.right().multiply(volume.firstExtent());
		Vec3d y = volume.up().multiply(volume.secondExtent());
		Vec3d z = volume.forward().multiply(volume.thirdExtent());
		Vec3d center = volume.center();
		return new Vec3d[]{
				center.subtract(x).subtract(y).subtract(z),
				center.add(x).subtract(y).subtract(z),
				center.add(x).add(y).subtract(z),
				center.subtract(x).add(y).subtract(z),
				center.subtract(x).subtract(y).add(z),
				center.add(x).subtract(y).add(z),
				center.add(x).add(y).add(z),
				center.subtract(x).add(y).add(z)
		};
	}

	private static void drawRadialVolume(VertexConsumer lines,
			Matrix4f matrix, HitVolume volume, boolean intersects) {
		float red = intersects ? 1.0F : 0.15F;
		float green = intersects ? 0.12F : 1.0F;
		float blue = intersects ? 0.12F : 0.25F;
		Vec3d bottom = volume.center().subtract(
				0.0D, volume.secondExtent(), 0.0D);
		Vec3d top = volume.center().add(
				0.0D, volume.secondExtent(), 0.0D);
		Vec3d[] previousBottom = {null};
		Vec3d[] previousTop = {null};
		for (int segment = 0; segment <= 32; segment++) {
			double angle = Math.PI * 2.0D * segment / 32.0D;
			Vec3d radial = volume.right().multiply(Math.cos(angle)
							* volume.firstExtent())
					.add(volume.forward().multiply(Math.sin(angle)
							* volume.firstExtent()));
			Vec3d currentBottom = bottom.add(radial);
			Vec3d currentTop = top.add(radial);
			if (previousBottom[0] != null) {
				line(lines, matrix, previousBottom[0], currentBottom,
						red, green, blue, 1.0F);
				line(lines, matrix, previousTop[0], currentTop,
						red, green, blue, 1.0F);
			}
			if ((segment & 7) == 0) {
				line(lines, matrix, currentBottom, currentTop,
						red, green, blue, 1.0F);
			}
			previousBottom[0] = currentBottom;
			previousTop[0] = currentTop;
		}
	}

	private static void drawSphere(VertexConsumer lines, Matrix4f matrix,
			HitVolume volume, boolean intersects) {
		float red = intersects ? 1.0F : 0.15F;
		float green = intersects ? 0.12F : 1.0F;
		float blue = intersects ? 0.12F : 0.25F;
		double radius = volume.firstExtent();
		Vec3d center = volume.center();
		for (int segment = 0; segment < 32; segment++) {
			double a = Math.PI * 2.0D * segment / 32.0D;
			double b = Math.PI * 2.0D * (segment + 1) / 32.0D;
			Vec3d xyA = center.add(Math.cos(a) * radius, Math.sin(a) * radius,
					0.0D);
			Vec3d xyB = center.add(Math.cos(b) * radius, Math.sin(b) * radius,
					0.0D);
			Vec3d xzA = center.add(Math.cos(a) * radius, 0.0D,
					Math.sin(a) * radius);
			Vec3d xzB = center.add(Math.cos(b) * radius, 0.0D,
					Math.sin(b) * radius);
			Vec3d yzA = center.add(0.0D, Math.cos(a) * radius,
					Math.sin(a) * radius);
			Vec3d yzB = center.add(0.0D, Math.cos(b) * radius,
					Math.sin(b) * radius);
			line(lines, matrix, xyA, xyB, red, green, blue, 1.0F);
			line(lines, matrix, xzA, xzB, red, green, blue, 1.0F);
			line(lines, matrix, yzA, yzB, red, green, blue, 1.0F);
		}
	}

	private static void drawWorldBox(VertexConsumer lines, Matrix4f matrix,
			Box box, float red, float green, float blue, float alpha) {
		Vec3d[] corners = {
				new Vec3d(box.minX, box.minY, box.minZ),
				new Vec3d(box.maxX, box.minY, box.minZ),
				new Vec3d(box.maxX, box.maxY, box.minZ),
				new Vec3d(box.minX, box.maxY, box.minZ),
				new Vec3d(box.minX, box.minY, box.maxZ),
				new Vec3d(box.maxX, box.minY, box.maxZ),
				new Vec3d(box.maxX, box.maxY, box.maxZ),
				new Vec3d(box.minX, box.maxY, box.maxZ)
		};
		for (int index = 0; index < BOX_EDGES.length; index += 2) {
			line(lines, matrix, corners[BOX_EDGES[index]],
					corners[BOX_EDGES[index + 1]],
					red, green, blue, alpha);
		}
	}

	private static void line(VertexConsumer buffer, Matrix4f matrix,
			Vec3d start, Vec3d end, float red, float green,
			float blue, float alpha) {
		float normalX = (float) (end.x - start.x);
		float normalY = (float) (end.y - start.y);
		float normalZ = (float) (end.z - start.z);
		float length = (float) Math.sqrt(normalX * normalX
				+ normalY * normalY + normalZ * normalZ);
		if (length <= 1.0E-5F) {
			normalY = 1.0F;
		} else {
			normalX /= length;
			normalY /= length;
			normalZ /= length;
		}
		vertex(buffer, matrix, start, red, green, blue, alpha,
				normalX, normalY, normalZ);
		vertex(buffer, matrix, end, red, green, blue, alpha,
				normalX, normalY, normalZ);
	}

	private static void vertex(VertexConsumer buffer, Matrix4f matrix,
			Vec3d point, float red, float green, float blue, float alpha,
			float normalX, float normalY, float normalZ) {
		buffer.vertex(matrix, (float) point.x, (float) point.y,
						(float) point.z)
				.color(red, green, blue, alpha)
				.normal(normalX, normalY, normalZ);
	}
}
