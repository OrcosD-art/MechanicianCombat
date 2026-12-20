package com.tk.gun.client;

import net.minecraft.client.particle.ParticleFactory;
import net.minecraft.client.particle.ParticleTextureSheet;
import net.minecraft.client.particle.SpriteBillboardParticle;
import net.minecraft.client.particle.SpriteProvider;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.particle.SimpleParticleType;

import java.util.concurrent.ConcurrentHashMap;

/**
 * 机械师素材里那两张"竖条翻页"粒子：**按寿命逐帧播**（`setSpriteForAge`）。
 *
 * <p>{@code particle-muzzle}=枪口能量汇聚（converge，6 帧，短促 0.3s）、
 * {@code particle-hit}=命中能量爆（xplo，6 帧，稍长带淡出）。
 * 两个粒子各有一个 SpriteProvider（帧序列由 `assets/mechaniciancombat/particles/*.json` 定），
 * 所以这里用同一个类、两组参数，各给一个 Factory。
 */
public class EnergyParticle extends SpriteBillboardParticle {
	private final SpriteProvider provider;
	private final boolean fade;
	private final float baseAlpha;
	private int attachedPlayerId = -1;
	private String attachedLocator = "aim";
	private int attachedClearGeneration;
	private static volatile SpriteProvider activeProvider;
	private static final ConcurrentHashMap<Integer, Integer>
			CLEAR_GENERATIONS = new ConcurrentHashMap<>();

	protected EnergyParticle(ClientWorld world, double x, double y, double z,
							 SpriteProvider provider, int maxAge, float scale, boolean fade) {
		this(world, x, y, z, provider, maxAge, scale, fade, 1.0F);
	}

	protected EnergyParticle(ClientWorld world, double x, double y, double z,
							 SpriteProvider provider, int maxAge, float scale,
							 boolean fade, float baseAlpha) {
		super(world, x, y, z);
		this.provider = provider;
		this.maxAge = maxAge;
		this.scale = scale;
		this.fade = fade;
		this.baseAlpha = Math.max(0.0F, Math.min(1.0F, baseAlpha));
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
		if (!updateAttachedPosition()) {
			return;
		}
		super.tick();
		this.setSpriteForAge(this.provider);      // 逐帧翻页（寿命归一化）
		if (this.fade) {
			float life = (float) this.age / (float) this.maxAge;
			this.setAlpha(Math.max(0.0F, this.baseAlpha * (1.0F - life * life)));
		}
	}

	@Override
	public void buildGeometry(net.minecraft.client.render.VertexConsumer vertexConsumer,
			net.minecraft.client.render.Camera camera, float tickDelta) {
		if (!updateAttachedPosition()) {
			return;
		}
		super.buildGeometry(vertexConsumer, camera, tickDelta);
	}

	private boolean updateAttachedPosition() {
		if (attachedPlayerId < 0) {
			return true;
		}
		if (CLEAR_GENERATIONS.getOrDefault(attachedPlayerId, 0)
				!= attachedClearGeneration) {
			markDead();
			return false;
		}
		net.minecraft.util.math.Vec3d locator =
				com.tk.gun.client.rig.BowgunRigRenderer
						.authoredEffectPosition(attachedPlayerId,
								attachedLocator);
		if (locator != null) {
			setPos(locator.x, locator.y, locator.z);
		}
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

	/** 枪口：短促一团能量。 */
	public record MuzzleFactory(SpriteProvider provider) implements ParticleFactory<SimpleParticleType> {
		public MuzzleFactory {
			activeProvider = provider;
		}

		@Override
		public EnergyParticle createParticle(SimpleParticleType type, ClientWorld world,
											 double x, double y, double z,
											 double vx, double vy, double vz) {
			return new EnergyParticle(world, x, y, z, this.provider, 7, 1.1F, false);
		}
	}

	/** Fortress mortar airburst ring (6 frames @ 100 ms/frame = 12 ticks). */
	public record MortarAirburstFactory(SpriteProvider provider)
			implements ParticleFactory<SimpleParticleType> {
		@Override
		public EnergyParticle createParticle(SimpleParticleType type, ClientWorld world,
											 double x, double y, double z,
											 double vx, double vy, double vz) {
			return new EnergyParticle(world, x, y, z, this.provider, 12, 2.4F, false);
		}
	}

	/** Spawn a convergence effect that follows the rendered gun locator. */
	public static boolean spawnAttached(net.minecraft.entity.Entity player,
										net.minecraft.util.math.Vec3d position,
										String locator) {
		return spawnAttached(player, position, locator, 1.25F);
	}

	/** Spawn a size-calibrated convergence effect for a specific weapon. */
	public static boolean spawnAttached(net.minecraft.entity.Entity player,
										net.minecraft.util.math.Vec3d position,
										String locator, float scale) {
		return spawnAttached(player, position, locator, scale, 1.0F);
	}

	/** Spawn a size- and opacity-calibrated convergence effect for a specific weapon. */
	public static boolean spawnAttached(net.minecraft.entity.Entity player,
										net.minecraft.util.math.Vec3d position,
										String locator, float scale, float alpha) {
		net.minecraft.client.MinecraftClient client =
				net.minecraft.client.MinecraftClient.getInstance();
		SpriteProvider provider = activeProvider;
		if (player == null || position == null || client.world == null
				|| provider == null) {
			return false;
		}
		EnergyParticle particle = new EnergyParticle(client.world,
				position.x, position.y, position.z, provider, 10, scale,
				true, alpha);
		particle.attachedPlayerId = player.getId();
		particle.attachedLocator = locator == null ? "locator" : locator;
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

	/** 命中：大一圈、带淡出。 */
	public record HitFactory(SpriteProvider provider) implements ParticleFactory<SimpleParticleType> {
		@Override
		public EnergyParticle createParticle(SimpleParticleType type, ClientWorld world,
											 double x, double y, double z,
											 double vx, double vy, double vz) {
			return new EnergyParticle(world, x, y, z, this.provider, 10, 1.9F, true);
		}
	}

	public record CuttingFactory(SpriteProvider provider) implements ParticleFactory<SimpleParticleType> {
		@Override
		public EnergyParticle createParticle(SimpleParticleType type, ClientWorld world,
											 double x, double y, double z,
											 double vx, double vy, double vz) {
			return new EnergyParticle(world, x, y, z, this.provider, 12, 2.0F, true);
		}
	}

	/** 幽匿弹：8 帧音爆，0.8 秒，铺满 3 格直径。 */
	public record SonicBoomFactory(SpriteProvider provider) implements ParticleFactory<SimpleParticleType> {
		@Override
		public EnergyParticle createParticle(SimpleParticleType type, ClientWorld world,
											 double x, double y, double z,
											 double vx, double vy, double vz) {
			return new EnergyParticle(world, x, y, z, this.provider, 16, 3.0F, true);
		}
	}

	/** One pellet-sized impact puff for each grapeshot projectile. */
	public record GrapeshotImpactFactory(SpriteProvider provider) implements ParticleFactory<SimpleParticleType> {
		@Override
		public EnergyParticle createParticle(SimpleParticleType type, ClientWorld world,
											 double x, double y, double z,
											 double vx, double vy, double vz) {
			return new EnergyParticle(world, x, y, z, this.provider, 10, 2.0F, true);
		}
	}

	/** Authored five-frame melee slash hit, played at 20 FPS as a fallback. */
	public record SlashHitFactory(SpriteProvider provider)
			implements ParticleFactory<SimpleParticleType> {
		@Override
		public EnergyParticle createParticle(SimpleParticleType type, ClientWorld world,
											 double x, double y, double z,
											 double vx, double vy, double vz) {
			return new EnergyParticle(world, x, y, z, this.provider, 5, 1.5F, false);
		}
	}

	/** Authored four-frame kill spark (48x48 px @ 16 px/block = 3.0 blocks full size, 20 FPS). */
	public record KillSparkFactory(SpriteProvider provider)
			implements ParticleFactory<SimpleParticleType> {
		private static final float HALF_EXTENT_BLOCKS = (48.0F / 16.0F) * 0.5F;

		@Override
		public EnergyParticle createParticle(SimpleParticleType type, ClientWorld world,
											 double x, double y, double z,
											 double vx, double vy, double vz) {
			return new EnergyParticle(world, x, y, z, this.provider, 4,
					HALF_EXTENT_BLOCKS, false);
		}
	}

	public record RoseQuartzImpactFactory(SpriteProvider provider) implements ParticleFactory<SimpleParticleType> {
		@Override
		public EnergyParticle createParticle(SimpleParticleType type, ClientWorld world,
											 double x, double y, double z,
											 double vx, double vy, double vz) {
			return new EnergyParticle(world, x, y, z, this.provider, 10, 1.2F, true);
		}
	}
}
