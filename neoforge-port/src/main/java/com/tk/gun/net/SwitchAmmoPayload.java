package com.tk.gun.net;

import com.tk.gun.TkGun;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;

/** 客户端 -> 服务端：滚轮切换或轮盘直选当前枪械弹仓中的选中槽。 */
public record SwitchAmmoPayload(int direction, int selectSlot) implements CustomPayload {
	public SwitchAmmoPayload(int direction) {
		this(direction, -1);
	}

	public static SwitchAmmoPayload selectSlot(int slot) {
		return new SwitchAmmoPayload(0, slot);
	}

	public static final CustomPayload.Id<SwitchAmmoPayload> ID =
			new CustomPayload.Id<>(TkGun.id("switch_ammo"));

	public static final PacketCodec<RegistryByteBuf, SwitchAmmoPayload> CODEC = PacketCodec.of(
			(value, buf) -> {
				buf.writeVarInt(value.direction());
				buf.writeVarInt(value.selectSlot());
			},
			buf -> new SwitchAmmoPayload(buf.readVarInt(), buf.readVarInt()));

	@Override
	public CustomPayload.Id<? extends CustomPayload> getId() {
		return ID;
	}
}
