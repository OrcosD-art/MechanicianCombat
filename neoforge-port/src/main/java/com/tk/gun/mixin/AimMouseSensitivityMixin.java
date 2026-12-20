package com.tk.gun.mixin;

import com.tk.gun.client.GunCamera;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 瞄准状态下把每帧鼠标位移减半，不改玩家保存的鼠标灵敏度。 */
@Mixin(Mouse.class)
public abstract class AimMouseSensitivityMixin {
	@Shadow
	private double field_1789;
	@Shadow
	private double field_1787;

	@Inject(method = "method_1606", at = @At("HEAD"))
	private void mechaniciancombat$halveAimMouseDelta(double timeDelta, CallbackInfo ci) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.player == null || !GunCamera.aiming(client)) {
			return;
		}
		this.field_1789 *= 0.5D;
		this.field_1787 *= 0.5D;
	}
}
