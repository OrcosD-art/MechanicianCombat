package com.tk.gun.net;

import com.tk.gun.TkGun;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** Starts a looping converge marker that follows one GH-EX launched entity. */
public record ExLaunchConvergePayload(int entityId) implements CustomPayload {
	public static final Id<ExLaunchConvergePayload> ID =
			new Id<>(TkGun.id("ex_launch_converge"));

	public static final PacketCodec<RegistryByteBuf, ExLaunchConvergePayload> CODEC =
			PacketCodec.of(
					(value, buffer) -> buffer.writeVarInt(value.entityId()),
					buffer -> new ExLaunchConvergePayload(buffer.readVarInt()));

	@Override
	public Id<? extends CustomPayload> getId() {
		return ID;
	}
}
