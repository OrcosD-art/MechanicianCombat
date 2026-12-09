package com.tk.gun.mixin;

import com.tk.gun.TkGun;
import com.tk.gun.item.BackpackLauncherRules;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientCommonNetworkHandler;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stops vanilla offhand swap when offhand holds a heavy cannon or main hand holds a melee weapon. */
@Mixin(ClientCommonNetworkHandler.class)
public abstract class OffhandSwapGuardClientMixin {
	@Inject(method = "method_52787", at = @At("HEAD"), cancellable = true)
	private void mechaniciancombat$rejectGunOffhandSwap(Packet<?> packet, CallbackInfo ci) {
		if (packet instanceof PlayerActionC2SPacket action
				&& action.getAction() == PlayerActionC2SPacket.Action.SWAP_ITEM_WITH_OFFHAND) {
			MinecraftClient client = MinecraftClient.getInstance();
			if (client.player != null) {
				var mainHand = client.player.getMainHandStack();
				var offHand = client.player.getOffHandStack();
				if (BackpackLauncherRules.isVirtualBattleBanner(offHand)
						|| TkGun.isHeavyCannon(offHand)
						|| TkGun.isMeleeWeapon(mainHand)) {
					ci.cancel();
				}
			}
		}
	}
}
