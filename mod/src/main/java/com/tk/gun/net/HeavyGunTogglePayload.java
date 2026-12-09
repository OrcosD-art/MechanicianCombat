package com.tk.gun.net;

import com.tk.gun.TkGun;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/**
 * C2S request to activate the offhand heavy cannon (via F) or stow it when
 * switching back to a hotbar slot (via number keys 1-9).
 */
public record HeavyGunTogglePayload(boolean active, int hotbarSlot)
		implements CustomPayload {
	public static final CustomPayload.Id<HeavyGunTogglePayload> ID =
			new CustomPayload.Id<>(TkGun.id("heavy_gun_toggle"));

	public static final PacketCodec<RegistryByteBuf, HeavyGunTogglePayload> CODEC =
			PacketCodec.of(
					(value, buf) -> {
						buf.writeBoolean(value.active());
						buf.writeVarInt(value.hotbarSlot());
					},
					buf -> new HeavyGunTogglePayload(
							buf.readBoolean(),
							buf.readVarInt()));

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
