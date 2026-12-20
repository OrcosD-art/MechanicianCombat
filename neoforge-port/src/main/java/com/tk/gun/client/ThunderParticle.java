package com.tk.gun.client;

import net.minecraft.client.particle.ParticleFactory;
import net.minecraft.client.particle.ParticleTextureSheet;
import net.minecraft.client.particle.SpriteBillboardParticle;
import net.minecraft.client.particle.SpriteProvider;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.SimpleParticleType;

/** Veritas ATK_3 thunder flash using the authored 7-frame sheet. */
public final class ThunderParticle extends SpriteBillboardParticle {
	private static final int FRAME_COUNT = 7;
	private static final int FRAME_STEP_TICKS = 2; // 10 FPS at 20 TPS
	private static final int LIFETIME = 20;
	private static volatile SpriteProvider activeProvider;

	private final SpriteProvider provider;
	private final Sprite[] frames;

	private ThunderParticle(ClientWorld world, double x, double y, double z,
							SpriteProvider provider, Sprite[] frames,
							float scale, float alpha) {
		super(world, x, y, z);
		this.provider = provider;
		this.frames = frames;
		this.maxAge = LIFETIME;
		this.scale = scale;
		this.setAlpha(alpha);
		this.velocityX = 0.0D;
		this.velocityY = 0.0D;
		this.velocityZ = 0.0D;
		this.gravityStrength = 0.0F;
		this.collidesWithWorld = false;
		updateSprite();
	}

	public static boolean spawnCustom(ClientWorld world,
			net.minecraft.util.math.Vec3d pos, float scale, float alpha) {
		SpriteProvider provider = activeProvider;
		net.minecraft.client.MinecraftClient client =
				net.minecraft.client.MinecraftClient.getInstance();
		if (world == null || pos == null || provider == null
				|| client.particleManager == null) {
			return false;
		}
		client.particleManager.addParticle(new ThunderParticle(
				world, pos.x, pos.y, pos.z, provider,
				loadFrames(provider, world.getRandom().nextInt(2)),
				scale, alpha));
		return true;
	}

	private void updateSprite() {
		int frame = Math.min(FRAME_COUNT - 1, this.age / FRAME_STEP_TICKS);
		Sprite sprite = this.frames == null ? null : this.frames[frame];
		this.setSprite(sprite == null
				? this.provider.getSprite(frame, FRAME_COUNT - 1)
				: sprite);
	}

	@Override
	public void tick() {
		super.tick();
		updateSprite();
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

	public record Factory(SpriteProvider provider) implements ParticleFactory<SimpleParticleType> {
		public Factory {
			activeProvider = provider;
		}

		@Override
		public ThunderParticle createParticle(SimpleParticleType type, ClientWorld world,
											  double x, double y, double z,
											  double vx, double vy, double vz) {
			return new ThunderParticle(world, x, y, z, this.provider,
					loadFrames(this.provider,
							world.getRandom().nextInt(2)),
					6.0F, 1.0F);
		}
	}

	private static Sprite[] loadFrames(SpriteProvider provider,
			int variant) {
		Sprite[] result = new Sprite[FRAME_COUNT];
		int base = 7 + variant * FRAME_COUNT;
		for (int frame = 0; frame < FRAME_COUNT; frame++) {
			result[frame] = provider.getSprite(base + frame, 20);
		}
		return result;
	}
}
