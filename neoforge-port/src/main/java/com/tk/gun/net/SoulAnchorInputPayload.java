package com.tk.gun.net;

import com.tk.gun.TkGun;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.math.Vec3d;

/** Client hold/cancel/camera-aim state for the unified Soul Anchor controls. */
public record SoulAnchorInputPayload(
		boolean held,
		boolean cancel,
		boolean sprinting,
		boolean aimUpdate,
		boolean hasCamera,
		double cameraX,
		double cameraY,
		double cameraZ,
		float cameraYaw,
		float cameraPitch)
		implements CustomPayload {
	public static final CustomPayload.Id<SoulAnchorInputPayload> ID =
			new CustomPayload.Id<>(TkGun.id("soul_anchor_input"));
	public static final PacketCodec<RegistryByteBuf, SoulAnchorInputPayload>
			CODEC = PacketCodec.of(
					(value, buf) -> {
						buf.writeBoolean(value.held());
						buf.writeBoolean(value.cancel());
						buf.writeBoolean(value.sprinting());
						buf.writeBoolean(value.aimUpdate());
						buf.writeBoolean(value.hasCamera());
						if (value.hasCamera()) {
							buf.writeDouble(value.cameraX());
							buf.writeDouble(value.cameraY());
							buf.writeDouble(value.cameraZ());
							buf.writeFloat(value.cameraYaw());
							buf.writeFloat(value.cameraPitch());
						}
					},
					buf -> {
						boolean held = buf.readBoolean();
						boolean cancel = buf.readBoolean();
						boolean sprinting = buf.readableBytes() > 0 && buf.readBoolean();
						boolean aimUpdate = buf.readableBytes() > 0 && buf.readBoolean();
						boolean hasCamera = buf.readableBytes() > 0 && buf.readBoolean();
						if (hasCamera && buf.readableBytes() >= 32) {
							return new SoulAnchorInputPayload(
									held, cancel, sprinting, aimUpdate, true,
									buf.readDouble(), buf.readDouble(), buf.readDouble(),
									buf.readFloat(), buf.readFloat());
						}
						return new SoulAnchorInputPayload(
								held, cancel, sprinting, aimUpdate, false,
								0.0D, 0.0D, 0.0D, 0.0F, 0.0F);
					});

	public static SoulAnchorInputPayload cancelInput() {
		return new SoulAnchorInputPayload(
				false, true, false, false, false,
				0.0D, 0.0D, 0.0D, 0.0F, 0.0F);
	}

	public static SoulAnchorInputPayload withCamera(
			boolean held, boolean cancel, boolean sprinting, boolean aimUpdate,
			Vec3d cameraPos, float cameraYaw, float cameraPitch) {
		if (cameraPos == null) {
			return new SoulAnchorInputPayload(
					held, cancel, sprinting, aimUpdate, false,
					0.0D, 0.0D, 0.0D, 0.0F, 0.0F);
		}
		return new SoulAnchorInputPayload(
				held, cancel, sprinting, aimUpdate, true,
				cameraPos.x, cameraPos.y, cameraPos.z,
				cameraYaw, cameraPitch);
	}

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
