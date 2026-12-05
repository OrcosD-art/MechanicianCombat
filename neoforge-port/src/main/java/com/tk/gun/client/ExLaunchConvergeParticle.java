package com.tk.gun.client;

import com.tk.gun.TkGun;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.particle.ParticleFactory;
import net.minecraft.client.particle.ParticleTextureSheet;
import net.minecraft.client.particle.SpriteBillboardParticle;
import net.minecraft.client.particle.SpriteProvider;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.particle.SimpleParticleType;
import net.minecraft.util.math.Vec3d;

/**
 * Looping converge marker used by GH-EX launched entities.
 *
 * <p>The particle is client-side visual state only. It follows the target's
 * interpolated center each frame, loops all six authored frames every six
 * ticks, and ends with the launch window or immediately if the target dies.
 */
public final class ExLaunchConvergeParticle
		extends SpriteBillboardParticle {
	private static final int FRAME_COUNT = 6;
	private static final int LIFETIME =
			TkGun.THUNDER_HAMMER_EX_LAUNCH_TICKS;
	private static volatile SpriteProvider activeProvider;

	private final SpriteProvider provider;
	private final int targetEntityId;

	private ExLaunchConvergeParticle(ClientWorld world, Entity target,
			SpriteProvider provider) {
		this(world, target.getX(), centerY(target), target.getZ(),
				target.getId(), provider);
	}

	private ExLaunchConvergeParticle(ClientWorld world, double x, double y,
			double z, int targetEntityId, SpriteProvider provider) {
		super(world, x, y, z);
		this.provider = provider;
		this.targetEntityId = targetEntityId;
		this.maxAge = LIFETIME;
		this.scale = 2.0F;
		this.velocityX = 0.0D;
		this.velocityY = 0.0D;
		this.velocityZ = 0.0D;
		this.gravityStrength = 0.0F;
		this.collidesWithWorld = false;
		updateSprite();
	}

	@Override
	public void tick() {
		super.tick();
		if (!this.dead) {
			updateTargetPosition(0.0F);
			updateSprite();
		}
	}

	@Override
	public void buildGeometry(net.minecraft.client.render.VertexConsumer consumer,
			net.minecraft.client.render.Camera camera, float tickDelta) {
		if (!this.dead && updateTargetPosition(tickDelta)) {
			super.buildGeometry(consumer, camera, tickDelta);
		}
	}

	private boolean updateTargetPosition(float tickDelta) {
		if (targetEntityId < 0 || this.world == null) {
			return true;
		}
		Entity target = this.world.getEntityById(targetEntityId);
		if (target == null || !target.isAlive()) {
			markDead();
			return false;
		}
		Vec3d position = target.getLerpedPos(tickDelta);
		setPos(position.x, position.y + target.getHeight() * 0.5D,
				position.z);
		return true;
	}

	private void updateSprite() {
		int frame = this.age % FRAME_COUNT;
		setSprite(this.provider.getSprite(frame, FRAME_COUNT - 1));
	}

	@Override
	public ParticleTextureSheet getType() {
		return ParticleTextureSheet.PARTICLE_SHEET_TRANSLUCENT;
	}

	@Override
	public Rotator getRotator() {
		return Rotator.Y_AND_W_ONLY;
	}

	@Override
	protected int getBrightness(float tickDelta) {
		return LightmapTextureManager.MAX_LIGHT_COORDINATE;
	}

	/** Attaches the looping marker to a launched entity on this client. */
	public static boolean spawnForEntity(int entityId) {
		MinecraftClient client = MinecraftClient.getInstance();
		SpriteProvider provider = activeProvider;
		if (client.world == null || provider == null) {
			return false;
		}
		Entity target = client.world.getEntityById(entityId);
		if (target == null || !target.isAlive()) {
			return false;
		}
		client.particleManager.addParticle(
				new ExLaunchConvergeParticle(client.world, target, provider));
		return true;
	}

	private static double centerY(Entity entity) {
		return entity.getY() + entity.getHeight() * 0.5D;
	}

	public record Factory(SpriteProvider provider)
			implements ParticleFactory<SimpleParticleType> {
		public Factory {
			activeProvider = provider;
		}

		@Override
		public ExLaunchConvergeParticle createParticle(SimpleParticleType type,
				ClientWorld world, double x, double y, double z,
				double vx, double vy, double vz) {
			return new ExLaunchConvergeParticle(world, x, y, z, -1,
					this.provider);
		}
	}
}
