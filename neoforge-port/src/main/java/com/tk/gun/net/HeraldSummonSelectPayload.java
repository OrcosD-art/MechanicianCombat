package com.tk.gun.net;

import com.tk.gun.TkGun;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** Client-to-server selection of the active Herald summon slot from the radial wheel. */
public record HeraldSummonSelectPayload(String summonId)
		implements CustomPayload {
	public static final CustomPayload.Id<HeraldSummonSelectPayload> ID =
			new CustomPayload.Id<>(TkGun.id("herald_summon_select"));

	public static final PacketCodec<RegistryByteBuf, HeraldSummonSelectPayload> CODEC =
			PacketCodec.of(
					(value, buf) -> buf.writeString(
							value.summonId() == null ? "" : value.summonId(), 64),
					buf -> new HeraldSummonSelectPayload(buf.readString(64)));

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
