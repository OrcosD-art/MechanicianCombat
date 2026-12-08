package com.tk.gun.mixin;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Retained for mixin manifest compatibility; on NeoForge the helmet visor GUI
 * overlay is drawn at the end of {@code RenderGuiEvent.Post} so it sits above
 * both the vanilla hotbar and {@code ArmorIntegratedHud}.
 */
@Mixin(InGameHud.class)
public abstract class HelmetScreenHudMixin {
	@Inject(method = "method_1753", at = @At("TAIL"))
	private void mechaniciancombat$renderHelmetScreenOverlay(
			DrawContext context, RenderTickCounter tickCounter,
			CallbackInfo callback) {
		// Handled at the end of NeoForgeClientBootstrap#renderGui.
	}
}
