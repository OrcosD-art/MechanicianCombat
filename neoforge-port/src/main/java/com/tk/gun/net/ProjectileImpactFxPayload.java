package com.tk.gun.net;

import com.tk.gun.TkGun;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/**
 * One world-fixed, ammo-specific projectile impact flipbook.
 *
 * <p>Normal Minecraft particle packets are distance-limited and can be
 * expensive when an impact emits many particles. The client expands this
 * compact event into the existing authored texture sequence instead.</p>
 */
public record ProjectileImpactFxPayload(Kind kind, double x, double y,
										double z) implements CustomPayload {
	public static final Id<ProjectileImpactFxPayload> ID =
			new Id<>(TkGun.id("projectile_impact_fx"));
	public static final PacketCodec<RegistryByteBuf, ProjectileImpactFxPayload>
			CODEC = PacketCodec.of(
					ProjectileImpactFxPayload::write,
					ProjectileImpactFxPayload::read);

	public enum Kind {
		ENERGY_XPLO(0, "energy_xplo", 6, 10, 1.9F),
		EXPLOSIVE_BOLT_IMPACT(1, "explosive_bolt_impact", 6, 10, 1.9F),
		CUTTING_EXPLO(2, "cutting_explo", 6, 12, 2.0F),
		SONIC_BOOM(3, "sonic_boom", 8, 16, 3.0F),
		GRAPESHOT_IMPACT(4, "grapeshot_explo", 6, 10, 2.0F),
		ROSE_QUARTZ_IMPACT(5, "rose_quartz_explo", 4, 10, 1.2F);

		private final int id;
		private final String textureBase;
		private final int frameCount;
		private final int lifetimeTicks;
		/** Matches SpriteBillboardParticle's quad half-size at the old scale. */
		private final float halfSize;

		Kind(int id, String textureBase, int frameCount,
				int lifetimeTicks, float halfSize) {
			this.id = id;
			this.textureBase = textureBase;
			this.frameCount = frameCount;
			this.lifetimeTicks = lifetimeTicks;
			this.halfSize = halfSize;
		}

		public int id() {
			return id;
		}

		public String textureBase() {
			return textureBase;
		}

		public int frameCount() {
			return frameCount;
		}

		public int lifetimeTicks() {
			return lifetimeTicks;
		}

		public float halfSize() {
			return halfSize;
		}

		public static Kind byId(int id) {
			for (Kind kind : values()) {
				if (kind.id == id) {
					return kind;
				}
			}
			return null;
		}
	}

	private static void write(ProjectileImpactFxPayload payload,
			RegistryByteBuf buffer) {
		buffer.writeVarInt(payload.kind().id());
		buffer.writeDouble(payload.x());
		buffer.writeDouble(payload.y());
		buffer.writeDouble(payload.z());
	}

	private static ProjectileImpactFxPayload read(RegistryByteBuf buffer) {
		int effectId = buffer.readVarInt();
		Kind kind = Kind.byId(effectId);
		if (kind == null) {
			throw new DecoderException(
					"Unknown projectile impact effect: " + effectId);
		}
		return new ProjectileImpactFxPayload(kind,
				buffer.readDouble(), buffer.readDouble(),
				buffer.readDouble());
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
