package com.tk.gun.net;

import com.tk.gun.TkGun;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** Press/release state for weapon jump skills. */
public record GunJumpPayload(boolean held) implements CustomPayload {
	public static final CustomPayload.Id<GunJumpPayload> ID =
			new CustomPayload.Id<>(TkGun.id("skill_jump"));

	public static final PacketCodec<RegistryByteBuf, GunJumpPayload> CODEC =
			PacketCodec.of((value, buf) -> buf.writeBoolean(value.held()),
					buf -> new GunJumpPayload(
							buf.readableBytes() == 0 || buf.readBoolean()));

	public GunJumpPayload() {
		this(true);
	}

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
