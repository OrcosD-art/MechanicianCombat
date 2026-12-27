package com.tk.gun.net;

import com.tk.gun.TkGun;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** Server-authoritative close-combat visual, camera, and attacker hitstop feedback. */
public record MeleeImpactPayload(int attackerId, int[] targetIds,
								 int[] effectIds, int ticks,
								 boolean critical, boolean cameraShake,
								 int hitstopTicks)
		implements CustomPayload {
	private static final int MAX_TARGETS = 128;
	public static final Id<MeleeImpactPayload> ID =
			new Id<>(TkGun.id("melee_impact"));

	public static final PacketCodec<RegistryByteBuf, MeleeImpactPayload> CODEC =
			PacketCodec.of(MeleeImpactPayload::write, MeleeImpactPayload::read);

	public MeleeImpactPayload(int attackerId, int[] targetIds,
			int[] effectIds, int ticks,
			boolean critical, boolean cameraShake) {
		this(attackerId, targetIds, effectIds, ticks, critical, cameraShake, 0);
	}

	private static void write(MeleeImpactPayload payload, RegistryByteBuf buffer) {
		buffer.writeVarInt(payload.attackerId());
		buffer.writeVarInt(payload.targetIds().length);
		for (int index = 0; index < payload.targetIds().length; index++) {
			buffer.writeVarInt(payload.targetIds()[index]);
			buffer.writeVarInt(index < payload.effectIds().length
					? payload.effectIds()[index] : 0);
		}
		buffer.writeVarInt(payload.ticks());
		buffer.writeBoolean(payload.critical());
		buffer.writeBoolean(payload.cameraShake());
		buffer.writeVarInt(Math.max(0, payload.hitstopTicks()));
	}

	private static MeleeImpactPayload read(RegistryByteBuf buffer) {
		int attackerId = buffer.readVarInt();
		int count = buffer.readVarInt();
		if (count < 0 || count > MAX_TARGETS) {
			throw new DecoderException(
					"Invalid melee target count: " + count);
		}
		int[] targetIds = new int[count];
		int[] effectIds = new int[count];
		for (int index = 0; index < count; index++) {
			targetIds[index] = buffer.readVarInt();
			effectIds[index] = buffer.readVarInt();
		}
		int ticks = buffer.readVarInt();
		boolean critical = buffer.readBoolean();
		boolean cameraShake = buffer.readBoolean();
		int hitstopTicks = buffer.readableBytes() > 0 ? buffer.readVarInt() : 0;
		return new MeleeImpactPayload(attackerId, targetIds, effectIds,
				ticks, critical, cameraShake, hitstopTicks);
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
