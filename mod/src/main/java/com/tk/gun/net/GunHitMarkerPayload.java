package com.tk.gun.net;

import com.tk.gun.TkGun;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

/**
 * Server-to-attacker hit feedback packet: flashes the reticle hit marker and/or
 * plays a non-positional hit-confirmation sound directly in the attacker's ears
 * so distant targets always give clear audible confirmation.
 */
public record GunHitMarkerPayload(
		boolean showReticle,
		Identifier soundId,
		float volume,
		float pitch) implements CustomPayload {
	public static final CustomPayload.Id<GunHitMarkerPayload> ID =
			new CustomPayload.Id<>(TkGun.id("hit_marker"));

	public static final PacketCodec<RegistryByteBuf, GunHitMarkerPayload> CODEC =
			PacketCodec.of((value, buf) -> {
				buf.writeBoolean(value.showReticle);
				boolean hasSound = value.soundId != null;
				buf.writeBoolean(hasSound);
				if (hasSound) {
					buf.writeIdentifier(value.soundId);
					buf.writeFloat(value.volume);
					buf.writeFloat(value.pitch);
				}
			}, buf -> {
				boolean showReticle = buf.readBoolean();
				if (buf.readBoolean()) {
					Identifier soundId = buf.readIdentifier();
					float volume = buf.readFloat();
					float pitch = buf.readFloat();
					return new GunHitMarkerPayload(showReticle, soundId, volume, pitch);
				}
				return new GunHitMarkerPayload(showReticle, null, 0.0F, 1.0F);
			});

	public static GunHitMarkerPayload reticleOnly() {
		return new GunHitMarkerPayload(true, null, 0.0F, 1.0F);
	}

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
