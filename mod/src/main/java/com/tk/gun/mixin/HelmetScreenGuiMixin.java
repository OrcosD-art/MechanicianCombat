package com.tk.gun.mixin;

import com.tk.gun.client.HelmetScreenCoverAnimation;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the visor effect after container screens and their tooltips. */
@Mixin(Screen.class)
public abstract class HelmetScreenGuiMixin {
	@Inject(method = "method_47413", at = @At("TAIL"))
	private void mechaniciancombat$renderHelmetScreenOverGui(
			DrawContext context, int mouseX, int mouseY, float delta,
			CallbackInfo callback) {
		HelmetScreenCoverAnimation.render(context, delta);
	}
}
