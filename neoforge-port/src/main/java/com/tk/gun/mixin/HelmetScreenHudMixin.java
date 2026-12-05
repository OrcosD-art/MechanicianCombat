package com.tk.gun.mixin;

import com.tk.gun.client.HelmetScreenCoverAnimation;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps the visor effect above the complete in-game HUD stack. */
@Mixin(InGameHud.class)
public abstract class HelmetScreenHudMixin {
	@Inject(method = "method_1753", at = @At("TAIL"))
	private void mechaniciancombat$renderHelmetScreenOverlay(
			DrawContext context, RenderTickCounter tickCounter,
			CallbackInfo callback) {
		MinecraftClient client = MinecraftClient.getInstance();
		if (client.currentScreen == null) {
			HelmetScreenCoverAnimation.render(
					context, tickCounter.getTickDelta(false));
		}
	}
}
