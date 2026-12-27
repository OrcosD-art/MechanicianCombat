package com.tk.gun.net;

import com.tk.gun.TkGun;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** Client-authored WASD and perspective intent for basic-combat weapons. */
public record KineticSwordMovementPayload(boolean moving, boolean backward,
										  boolean forward, boolean firstPerson)
		implements CustomPayload {
	public static final CustomPayload.Id<KineticSwordMovementPayload> ID =
			new CustomPayload.Id<>(TkGun.id("kinetic_sword_movement"));
	public static final PacketCodec<RegistryByteBuf, KineticSwordMovementPayload> CODEC =
			PacketCodec.of(
					(value, buf) -> {
						buf.writeBoolean(value.moving());
						buf.writeBoolean(value.backward());
						buf.writeBoolean(value.forward());
						buf.writeBoolean(value.firstPerson());
					},
					buf -> new KineticSwordMovementPayload(buf.readBoolean(),
							buf.readBoolean(),
							buf.readableBytes() > 0 && buf.readBoolean(),
							buf.readableBytes() > 0 && buf.readBoolean()));

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
