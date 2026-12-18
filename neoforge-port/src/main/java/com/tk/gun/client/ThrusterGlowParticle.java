package com.tk.gun.client;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.particle.ParticleFactory;
import net.minecraft.client.particle.ParticleTextureSheet;
import net.minecraft.client.particle.SpriteBillboardParticle;
import net.minecraft.client.particle.SpriteProvider;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.SimpleParticleType;
import net.minecraft.util.math.Vec3d;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Self-illuminated blue plasma thruster nozzle flash modeled after
 * {@link MuzzleGlowParticle} using the official thruster flame palette
 * ({@code #FFFFFF -> #74DAFF -> #399BFA -> #225DDE}).
 *
 * <p>Attached instances stay locked to their live backpack/boot nozzle world
 * coordinates every tick and render frame so flashes pulse continuously on
 * moving thrusters without trailing behind the player.
 */
public class ThrusterGlowParticle extends SpriteBillboardParticle {
	public enum NozzleSlot {
		JET_MAIN(0.50F),
		JET_LEFT(0.30F),
		JET_RIGHT(0.30F),
		BOOT_LEFT(0.30F),
		BOOT_RIGHT(0.30F);

		final float baseScale;

		NozzleSlot(float baseScale) {
			this.baseScale = baseScale;
		}
	}

	private record NozzleKey(int entityId, NozzleSlot slot) {
	}

	private static final class NozzleSample {
		Vec3d worldPos;
		Vec3d entityOffset;
		long worldTick;
		long frameNs;

		NozzleSample(Vec3d worldPos, Vec3d entityOffset, long worldTick, long frameNs) {
			this.worldPos = worldPos;
			this.entityOffset = entityOffset;
			this.worldTick = worldTick;
			this.frameNs = frameNs;
		}
	}

	private static final int DEFAULT_LIFETIME = 3;
	private static final float DEFAULT_SCALE = 0.48F;
	private static final long NOZZLE_STALE_TICKS = 2L;
	private static final long LIVE_FRAME_WINDOW_NS = 25_000_000L;

	private static volatile SpriteProvider activeProvider;
	private static final ConcurrentHashMap<NozzleKey, NozzleSample> ACTIVE_NOZZLES =
			new ConcurrentHashMap<>();

	private final SpriteProvider provider;
	private final int attachedEntityId;
	private final NozzleSlot attachedSlot;
	private final float initialScale;
	private final float peakAlpha;
	private Vec3d lastOffset;

	protected ThrusterGlowParticle(ClientWorld world,
								   double x, double y, double z,
								   double vx, double vy, double vz,
								   SpriteProvider provider) {
		this(world, x, y, z, vx, vy, vz, provider, -1, null, DEFAULT_LIFETIME, DEFAULT_SCALE, 0.92F, null);
	}

	private ThrusterGlowParticle(ClientWorld world,
								 double x, double y, double z,
								 double vx, double vy, double vz,
								 SpriteProvider provider,
								 int attachedEntityId,
								 NozzleSlot attachedSlot,
								 int lifetime,
								 float initialScale,
								 float peakAlpha,
								 Vec3d initialOffset) {
		super(world, x, y, z, vx, vy, vz);
		this.provider = provider;
		this.attachedEntityId = attachedEntityId;
		this.attachedSlot = attachedSlot;
		this.initialScale = initialScale;
		this.peakAlpha = peakAlpha;
		this.lastOffset = initialOffset;
		this.maxAge = Math.max(2, lifetime);
		this.scale = initialScale;
		this.velocityX = attachedEntityId >= 0 ? 0.0D : vx;
		this.velocityY = attachedEntityId >= 0 ? 0.0D : vy;
		this.velocityZ = attachedEntityId >= 0 ? 0.0D : vz;
		this.velocityMultiplier = attachedEntityId >= 0 ? 0.0F : 0.82F;
		// Preserve the baked #FFFFFF -> #74DAFF -> #399BFA -> #225DDE nozzle palette at peak flash.
		this.setColor(1.0F, 1.0F, 1.0F);
		this.setAlpha(peakAlpha);
		this.collidesWithWorld = false;
		this.gravityStrength = 0.0F;
		this.setSpriteForAge(provider);
	}

	public static void recordNozzlePosition(LivingEntity entity,
											NozzleSlot slot,
											Vec3d worldPos,
											float tickDelta) {
		if (entity == null || slot == null || worldPos == null || entity.getWorld() == null) {
			return;
		}
		if (!Double.isFinite(worldPos.x) || !Double.isFinite(worldPos.y)
				|| !Double.isFinite(worldPos.z)) {
			return;
		}
		Vec3d entityPos = entity.getLerpedPos(tickDelta);
		Vec3d offset = worldPos.subtract(entityPos);
		long tick = entity.getWorld().getTime();
		long nowNs = System.nanoTime();
		ACTIVE_NOZZLES.put(new NozzleKey(entity.getId(), slot),
				new NozzleSample(worldPos, offset, tick, nowNs));
	}

	public static void tickActiveNozzles(MinecraftClient client) {
		if (client == null || client.world == null || client.isPaused()) {
			return;
		}
		SpriteProvider provider = activeProvider;
		if (provider == null || ACTIVE_NOZZLES.isEmpty()) {
			return;
		}
		ClientWorld world = client.world;
		long now = world.getTime();
		boolean localFirstPerson = client.player != null
				&& client.options.getPerspective().isFirstPerson();
		int localId = client.player != null ? client.player.getId() : Integer.MIN_VALUE;

		Iterator<Map.Entry<NozzleKey, NozzleSample>> iterator =
				ACTIVE_NOZZLES.entrySet().iterator();
		while (iterator.hasNext()) {
			Map.Entry<NozzleKey, NozzleSample> entry = iterator.next();
			NozzleKey key = entry.getKey();
			NozzleSample sample = entry.getValue();
			Entity entity = world.getEntityById(key.entityId());
			if (entity == null || !entity.isAlive()
					|| now - sample.worldTick > NOZZLE_STALE_TICKS) {
				iterator.remove();
				continue;
			}
			if (localFirstPerson && key.entityId() == localId) {
				continue;
			}
			// Continuous rapid muzzle-flash-like flicker anchored to each active nozzle.
			boolean isMain = key.slot() == NozzleSlot.JET_MAIN;
			if (!isMain && ((now + key.slot().ordinal()) & 1L) != 0L
					&& world.random.nextFloat() < 0.35F) {
				continue;
			}
			Vec3d pos = entity.getPos().add(sample.entityOffset);
			float pulse = 0.78F + world.random.nextFloat() * 0.44F;
			float scale = key.slot().baseScale * pulse;
			float alpha = (isMain ? 0.82F : 0.74F) + world.random.nextFloat() * 0.18F;
			int lifetime = world.random.nextBoolean() ? 2 : 3;
			ThrusterGlowParticle particle = new ThrusterGlowParticle(
					world, pos.x, pos.y, pos.z,
					0.0D, 0.0D, 0.0D,
					provider,
					key.entityId(), key.slot(),
					lifetime, scale, Math.min(1.0F, alpha),
					sample.entityOffset);
			client.particleManager.addParticle(particle);
		}
	}

	public static void clearSession() {
		ACTIVE_NOZZLES.clear();
	}

	@Override
	public void tick() {
		if (this.attachedEntityId >= 0) {
			if (!syncToNozzle(1.0F)) {
				this.markDead();
				return;
			}
		}
		super.tick();
		float t = this.maxAge <= 1 ? 1.0F : (float) this.age / (float) this.maxAge;
		// Cool from crisp white-ice core to deep cobalt blue as each flash pulse decays.
		this.setColor(1.0F - 0.28F * t, 1.0F - 0.14F * t, 1.0F);
		this.setAlpha(this.peakAlpha * (1.0F - t * t));
		this.scale = this.initialScale * (1.0F - 0.24F * t);
		this.setSpriteForAge(this.provider);
	}

	@Override
	public void buildGeometry(VertexConsumer vertexConsumer, Camera camera, float tickDelta) {
		if (this.attachedEntityId >= 0) {
			if (!syncToNozzle(tickDelta)) {
				return;
			}
		}
		super.buildGeometry(vertexConsumer, camera, tickDelta);
	}

	private boolean syncToNozzle(float tickDelta) {
		if (this.attachedSlot == null) {
			return false;
		}
		MinecraftClient client = MinecraftClient.getInstance();
		if (client == null || client.world == null) {
			return false;
		}
		if (client.player != null
				&& this.attachedEntityId == client.player.getId()
				&& client.options.getPerspective().isFirstPerson()) {
			return false;
		}
		Entity entity = client.world.getEntityById(this.attachedEntityId);
		if (entity == null || !entity.isAlive()) {
			return false;
		}
		NozzleSample sample = ACTIVE_NOZZLES.get(
				new NozzleKey(this.attachedEntityId, this.attachedSlot));
		Vec3d target;
		if (sample != null) {
			this.lastOffset = sample.entityOffset;
			long ageNs = System.nanoTime() - sample.frameNs;
			if (ageNs >= 0L && ageNs <= LIVE_FRAME_WINDOW_NS) {
				target = sample.worldPos;
			} else {
				target = entity.getLerpedPos(tickDelta).add(sample.entityOffset);
			}
		} else if (this.lastOffset != null) {
			target = entity.getLerpedPos(tickDelta).add(this.lastOffset);
		} else {
			return false;
		}
		this.prevPosX = target.x;
		this.prevPosY = target.y;
		this.prevPosZ = target.z;
		this.setPos(target.x, target.y, target.z);
		return true;
	}

	@Override
	protected int getBrightness(float tickDelta) {
		return LightmapTextureManager.MAX_LIGHT_COORDINATE;
	}

	@Override
	public ParticleTextureSheet getType() {
		return ParticleTextureSheet.PARTICLE_SHEET_TRANSLUCENT;
	}

	public record Factory(SpriteProvider provider)
			implements ParticleFactory<SimpleParticleType> {
		public Factory {
			activeProvider = provider;
		}

		@Override
		public ThrusterGlowParticle createParticle(SimpleParticleType type,
												   ClientWorld world,
												   double x, double y, double z,
												   double vx, double vy, double vz) {
			return new ThrusterGlowParticle(world, x, y, z, vx, vy, vz, this.provider);
		}
	}
}
