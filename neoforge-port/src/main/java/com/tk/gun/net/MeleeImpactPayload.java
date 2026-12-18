package com.tk.gun.net;

import com.tk.gun.TkGun;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** Server-authoritative close-combat visual and camera feedback. */
public record MeleeImpactPayload(int attackerId, int[] targetIds,
								 int[] effectIds, int ticks,
								 boolean critical, boolean cameraShake)
		implements CustomPayload {
	private static final int MAX_TARGETS = 128;
	public static final Id<MeleeImpactPayload> ID =
			new Id<>(TkGun.id("melee_impact"));

	public static final PacketCodec<RegistryByteBuf, MeleeImpactPayload> CODEC =
			PacketCodec.of(MeleeImpactPayload::write, MeleeImpactPayload::read);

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
		return new MeleeImpactPayload(attackerId, targetIds, effectIds,
				buffer.readVarInt(), buffer.readBoolean(),
				buffer.readBoolean());
	}

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
