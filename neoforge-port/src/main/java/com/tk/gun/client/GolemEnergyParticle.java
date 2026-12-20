package com.tk.gun.client;

import com.tk.gun.entity.MoltenGolemEntity;
import net.minecraft.client.particle.ParticleFactory;
import net.minecraft.client.particle.ParticleTextureSheet;
import net.minecraft.client.particle.SpriteBillboardParticle;
import net.minecraft.client.particle.SpriteProvider;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.SimpleParticleType;
import net.minecraft.util.math.Vec3d;

import java.util.concurrent.ConcurrentHashMap;

/** Energy convergence that follows the golem's animated locator_right bone. */
public final class GolemEnergyParticle extends SpriteBillboardParticle {
	private final SpriteProvider provider;
	private final int ownerEntityId;
	private final int generation;
	private final boolean normalConverge;
	private final float baseAlpha;
	private int attachedPlayerId = -1;
	private String attachedLocator = "effects";
	private int attachedClearGeneration;
	private static volatile SpriteProvider activeProvider;
	private static final ConcurrentHashMap<Integer, Integer>
			CLEAR_GENERATIONS = new ConcurrentHashMap<>();

	private GolemEnergyParticle(ClientWorld world, double x, double y, double z,
								SpriteProvider provider, int ownerEntityId,
								float scale, int generation) {
		this(world, x, y, z, provider, ownerEntityId, scale, generation, 1.0F);
	}

	private GolemEnergyParticle(ClientWorld world, double x, double y, double z,
								SpriteProvider provider, int ownerEntityId,
								float scale, int generation, float baseAlpha) {
		super(world, x, y, z);
		this.provider = provider;
		this.ownerEntityId = ownerEntityId;
		this.generation = generation;
		this.normalConverge = scale < 1.5F;
		this.baseAlpha = Math.max(0.0F, Math.min(1.0F, baseAlpha));
		this.maxAge = 20;
		this.scale = scale;
		this.setAlpha(this.baseAlpha);
		this.velocityX = 0.0D;
		this.velocityY = 0.0D;
		this.velocityZ = 0.0D;
		this.gravityStrength = 0.0F;
		this.collidesWithWorld = false;
		this.setSpriteForAge(provider);
	}

	@Override
	public void tick() {
		if (superseded() || attachedCleared()) {
			markDead();
			return;
		}
		super.tick();
		if (this.age < this.maxAge) {
			updateLocator();
		}
		this.setSpriteForAge(this.provider);
		float life = (float) this.age / (float) this.maxAge;
		this.setAlpha(Math.max(0.0F, this.baseAlpha * (1.0F - life * life)));
	}

	@Override
	protected int getBrightness(float tickDelta) {
		return LightmapTextureManager.MAX_LIGHT_COORDINATE;
	}

	@Override
	public ParticleTextureSheet getType() {
		return ParticleTextureSheet.PARTICLE_SHEET_TRANSLUCENT;
	}

	@Override
	public void buildGeometry(VertexConsumer vertexConsumer, Camera camera, float tickDelta) {
		if (superseded() || attachedCleared()) {
			markDead();
			return;
		}
		updateLocator();
		super.buildGeometry(vertexConsumer, camera, tickDelta);
	}

	private boolean superseded() {
		return this.normalConverge && MoltenGolemEntity.currentConvergeGeneration(
				this.ownerEntityId) != this.generation;
	}

	private boolean attachedCleared() {
		return attachedPlayerId >= 0
				&& CLEAR_GENERATIONS.getOrDefault(attachedPlayerId, 0)
						!= attachedClearGeneration;
	}

	private void updateLocator() {
		Vec3d locator = attachedPlayerId >= 0
				? com.tk.gun.client.rig.BowgunRigRenderer
						.authoredEffectPosition(attachedPlayerId,
								attachedLocator)
				: MoltenGolemEntity.clientLocatorPosition(
						this.ownerEntityId, this.world.getTime());
		if (locator != null) {
			setPos(locator.x, locator.y, locator.z);
		}
	}

	public static boolean spawnAttachedToPlayer(
			net.minecraft.entity.player.PlayerEntity player,
			Vec3d position, String locator, float scale) {
		return spawnAttachedToPlayer(player, position, locator, scale, 1.0F);
	}

	public static boolean spawnAttachedToPlayer(
			net.minecraft.entity.player.PlayerEntity player,
			Vec3d position, String locator, float scale, float alpha) {
		net.minecraft.client.MinecraftClient client =
				net.minecraft.client.MinecraftClient.getInstance();
		SpriteProvider provider = activeProvider;
		if (player == null || position == null || client.world == null
				|| provider == null) {
			return false;
		}
		GolemEnergyParticle particle = new GolemEnergyParticle(
				client.world, position.x, position.y, position.z,
				provider, player.getId(), scale, 0, alpha);
		particle.attachedPlayerId = player.getId();
		particle.attachedLocator = locator == null
				? "effects" : locator;
		particle.attachedClearGeneration =
				CLEAR_GENERATIONS.getOrDefault(player.getId(), 0);
		client.particleManager.addParticle(particle);
		return true;
	}

	public static void clearAttached(int playerId) {
		CLEAR_GENERATIONS.merge(playerId, 1, Integer::sum);
	}

	public static void clearAllAttached() {
		CLEAR_GENERATIONS.clear();
	}

	public record Factory(SpriteProvider provider)
			implements ParticleFactory<SimpleParticleType> {
		public Factory {
			activeProvider = provider;
		}

		@Override
		public GolemEnergyParticle createParticle(SimpleParticleType type,
				ClientWorld world, double x, double y, double z,
				double ownerEntityId, double scale, double generation) {
			return new GolemEnergyParticle(world, x, y, z, provider,
					(int) Math.round(ownerEntityId),
					scale <= 0.0D ? 1.35F : (float) scale,
					(int) Math.round(generation));
		}
	}
}
