package com.tk.gun.net;

import com.tk.gun.TkGun;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** Server-to-client synchronization of Herald's active summon and per-summon cooldowns. */
public record HeraldStatusPayload(
		String selectedSummonId,
		int golemCooldownTicks,
		int fortressCooldownTicks,
		int antennaBriefCooldownTicks)
		implements CustomPayload {
	public static final CustomPayload.Id<HeraldStatusPayload> ID =
			new CustomPayload.Id<>(TkGun.id("herald_status"));

	public static final PacketCodec<RegistryByteBuf, HeraldStatusPayload> CODEC =
			PacketCodec.of(
					(value, buf) -> {
						buf.writeString(
								value.selectedSummonId() == null
										? "" : value.selectedSummonId(), 64);
						buf.writeVarInt(Math.max(0, value.golemCooldownTicks()));
						buf.writeVarInt(Math.max(0, value.fortressCooldownTicks()));
						buf.writeVarInt(Math.max(0, value.antennaBriefCooldownTicks()));
					},
					buf -> new HeraldStatusPayload(
							buf.readString(64),
							buf.readVarInt(),
							buf.readVarInt(),
							buf.readVarInt()));

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
