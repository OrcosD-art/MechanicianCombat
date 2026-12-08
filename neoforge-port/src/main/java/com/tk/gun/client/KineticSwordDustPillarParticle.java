package com.tk.gun.client;

import net.minecraft.client.particle.ParticleFactory;
import net.minecraft.client.particle.ParticleTextureSheet;
import net.minecraft.client.particle.SpriteBillboardParticle;
import net.minecraft.client.particle.SpriteProvider;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.SimpleParticleType;

/**
 * Vanilla {@code DUST_PILLAR} physics tinted with the Kinetic Sword EX pull
 * ring's three signature cyan/mint/ice colors.
 */
public final class KineticSwordDustPillarParticle extends SpriteBillboardParticle {
	private static final float[][] PALETTE = {
			{77.0F / 255.0F, 190.0F / 255.0F, 190.0F / 255.0F},
			{125.0F / 255.0F, 215.0F / 255.0F, 190.0F / 255.0F},
			{216.0F / 255.0F, 237.0F / 255.0F, 237.0F / 255.0F}
	};

	private KineticSwordDustPillarParticle(ClientWorld world, double x, double y,
										   double z, double vy,
										   SpriteProvider provider) {
		super(world, x, y, z);
		this.setSprite(provider);
		this.gravityStrength = 1.0F;
		/** 1 MC pixel square (1/16 block full width = 1/32 block half-extent). */
		this.scale = 1.0F / 32.0F;
		this.collidesWithWorld = true;
		this.velocityX = this.random.nextGaussian() / 30.0D;
		this.velocityY = vy + this.random.nextGaussian() / 2.0D;
		this.velocityZ = this.random.nextGaussian() / 30.0D;
		this.maxAge = 20 + this.random.nextInt(20);
		float[] rgb = PALETTE[this.random.nextInt(PALETTE.length)];
		float shade = 0.94F + this.random.nextFloat() * 0.12F;
		this.red = Math.min(1.0F, rgb[0] * shade);
		this.green = Math.min(1.0F, rgb[1] * shade);
		this.blue = Math.min(1.0F, rgb[2] * shade);
	}

	@Override
	public ParticleTextureSheet getType() {
		return ParticleTextureSheet.PARTICLE_SHEET_OPAQUE;
	}

	@Override
	protected int getBrightness(float tickDelta) {
		return LightmapTextureManager.MAX_LIGHT_COORDINATE;
	}

	public record Factory(SpriteProvider provider)
			implements ParticleFactory<SimpleParticleType> {
		@Override
		public KineticSwordDustPillarParticle createParticle(
				SimpleParticleType type, ClientWorld world,
				double x, double y, double z,
				double vx, double vy, double vz) {
			return new KineticSwordDustPillarParticle(
					world, x, y, z, vy, this.provider);
		}
	}
}
